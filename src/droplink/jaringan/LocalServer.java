package droplink.jaringan;

import com.sun.net.httpserver.*;
import droplink.pbo.*;
import droplink.koleksi.TransferManager;
import droplink.teks.FileNames;
import droplink.koleksi.TransferManager.Shared;
import droplink.io.LocalStorage.Settings;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;
import java.util.zip.*;
import static java.nio.charset.StandardCharsets.UTF_8;

public final class LocalServer implements AutoCloseable, ClipboardChannel {
    private final TransferManager manager;
    private final Settings settings;
    private final HttpServer server;
    private final ExecutorService workers;
    private final Semaphore slots;
    private final SecureRandom random = new SecureRandom();
    private final String code;
    private final Set<String> sessions = ConcurrentHashMap.newKeySet();
    private final Map<InetAddress,Attempt> attempts = new HashMap<>();
    private record Attempt(int count,long until) {}
    public static final int CLIP_LIMIT = 65536;
    private volatile String clipboard = "";
    public String clipboard() { return clipboard; }
    public synchronized void shareText(String text) {
        if (!running || !settings.code()) throw new IllegalStateException("Clipboard memerlukan sesi dengan kode akses");
        if (text.getBytes(UTF_8).length>CLIP_LIMIT) throw new IllegalArgumentException("Batas clipboard 64 KiB");
        clipboard = text;
    }
    private Value sync;
    public synchronized void enableSync() {
        if(!running || !settings.code()) throw new IllegalStateException("Sinkronisasi memerlukan sesi berkode.");
        sync=new Value(UUID.randomUUID().toString(),0,"");
    }
    public synchronized void disableSync() { sync=null; }
    @Override public synchronized Value readSync() throws IOException {
        if(sync==null) throw new Problem(409,"Aktifkan sinkronisasi di menu Clipboard laptop host.");
        return sync;
    }
    @Override public synchronized Value writeSync(String epoch,String text) throws IOException {
        Value current=readSync();
        if(!current.epoch().equals(epoch)) throw new Problem(409,"Mode clipboard telah dimulai ulang.");
        if(text.getBytes(UTF_8).length>CLIP_LIMIT) throw new Problem(413,"Batas clipboard 64 KiB");
        sync=new Value(epoch,current.revision()+1,text);
        return sync;
    }

    private volatile long browserSeen, pairedBrowserSeen;
    private volatile String lastSent="";
    public String lastSent() { return lastSent; }
    public String browserStatus() {
        long now=System.nanoTime(), window=TimeUnit.SECONDS.toNanos(12);
        if(pairedBrowserSeen!=0 && now-pairedBrowserSeen<window) return "Browser terhubung";
        if(browserSeen!=0 && now-browserSeen<window) return "Browser menunggu kode";
        return "Menunggu browser";
    }
    private volatile boolean uploadsAllowed;
    public boolean uploadsAllowed() { return uploadsAllowed; }
    public void allowUploads() throws IOException {
        Files.createDirectories(settings.folder());
        uploadsAllowed=true;
    }
    private volatile boolean running = true;

    public LocalServer(TransferManager manager, Settings settings) throws IOException {
        this.manager = manager;
        this.settings = settings;
        if (settings.uploads()) allowUploads();
        InetAddress ip = InetAddress.getByName(settings.address());
        HttpServer bound;
        try { bound = HttpServer.create(new InetSocketAddress(ip,settings.port()),32); }
        catch (BindException e) { bound = HttpServer.create(new InetSocketAddress(ip,0),32); }
        server = bound;
        code = String.format(Locale.ROOT,"%06d",random.nextInt(1000000));
        slots = new Semaphore(settings.concurrent());
        int count = settings.concurrent()+3;
        workers = new ThreadPoolExecutor(count,count,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(48),
            new ThreadPoolExecutor.CallerRunsPolicy());
        server.setExecutor(workers);
        server.createContext("/",this::handle);
        server.start();
    }
    public String code() { return code; }
    public String url() { return "http://"+server.getAddress().getAddress().getHostAddress()+":"+server.getAddress().getPort(); }
    /** Probe the actual advertised LAN listener directly, including on networks without a gateway. */
    public String testConnection() throws IOException {
        InetAddress ip=server.getAddress().getAddress();
        NetworkInterface nic=NetworkInterface.getByInetAddress(ip);
        if(nic==null || !nic.isUp())
            throw new IOException("Alamat "+ip.getHostAddress()+" sudah tidak aktif. Akhiri sesi dan pilih file kembali setelah tersambung ke Wi-Fi router.");
        var connection=(HttpURLConnection) URI.create(url()+"/api/status").toURL().openConnection(Proxy.NO_PROXY);
        connection.setInstanceFollowRedirects(false);
        connection.setUseCaches(false);
        connection.setConnectTimeout(3000);
        connection.setReadTimeout(3000);
        try {
            int status=connection.getResponseCode();
            if(status!=200 || !"DropLink".equals(connection.getHeaderField("X-DropLink-Server")))
                throw new IOException("Respons dari "+url()+" tidak sesuai (HTTP "+status+"). Periksa alamat jaringan.");
            return "Tes lokal berhasil di "+nic.getDisplayName()+" ("+ip.getHostAddress()+").";
        } catch(SocketTimeoutException | ConnectException e) {
            throw new IOException("Laptop gagal menghubungi "+url()+". Periksa IPv4 Wi-Fi di Pengaturan, lalu mulai ulang sesi.",e);
        } finally {connection.disconnect();}
    }
    public void close() {
        synchronized (this) { running = false; clipboard = ""; disableSync(); }
        sessions.clear();
        for (Transfer t : manager.active()) t.markCancelled();
        server.stop(0);
        workers.shutdownNow();
    }
    private static class Problem extends IOException {
        final int status;
        Problem(int status,String message) { super(message); this.status = status; }
    }
    private void handle(HttpExchange x) {
        try {
            var headers = x.getResponseHeaders();
            headers.set("Cache-Control","no-store");
            headers.set("X-Content-Type-Options","nosniff");
            headers.set("Referrer-Policy","no-referrer");
            headers.set("Content-Security-Policy","default-src 'self'; object-src 'none'; frame-ancestors 'none'; base-uri 'none'");
            route(x);
        } catch (Exception e) {
            int status = e instanceof Problem p ? p.status : e instanceof IllegalArgumentException ? 400 : 500;
            String msg = e instanceof Problem || status==400 ? e.getMessage() : "Transfer gagal. Periksa file, ruang disk, dan koneksi.";
            if (x.getResponseCode()<0) try { reply(x,status,"text/plain",msg); } catch (IOException ignored) { /* Disconnected. */ }
        } finally { x.close(); }
    }
    private void route(HttpExchange x) throws IOException {
        if (!running) throw new Problem(503,"Sesi berakhir");
        String authority=x.getRequestHeaders().getFirst("Host");
        if (!(url().substring(7).equals(authority) || (server.getAddress().getPort()==80 && server.getAddress().getAddress().getHostAddress().equals(authority)))) throw new Problem(403,"Alamat host tidak sesuai");
        String path = x.getRequestURI().getPath();
        boolean post = Set.of("/api/auth","/api/logout","/upload","/api/clipboard/send","/api/desktop/clipboard/send").contains(path);
        if (!x.getRequestMethod().equals(post ? "POST" : "GET")) throw new Problem(405,"Metode tidak sesuai");
        String origin = x.getRequestHeaders().getFirst("Origin");
        if (post && origin != null && !origin.equals(url()) && !(server.getAddress().getPort()==80 && origin.equals("http://"+server.getAddress().getAddress().getHostAddress()))) throw new Problem(403,"Origin tidak sesuai");
        String cookie = cookie(x);
        boolean allowed = !settings.code() || sessions.contains(cookie);
        switch (path) {
            case "/", "/style.css", "/app.js" -> asset(x,path);
            case "/api/auth" -> authenticate(x);
            case "/api/desktop/clipboard", "/api/desktop/clipboard/send" -> {
                if(!settings.code() || !allowed) throw new Problem(403,"Sinkronisasi memerlukan sesi berkode.");
                Value value;
                if(post) {
                    byte[] data=x.getRequestBody().readNBytes(CLIP_LIMIT+1);
                    if(data.length>CLIP_LIMIT) throw new Problem(413,"Batas clipboard 64 KiB");
                    value=writeSync(x.getRequestHeaders().getFirst("X-DropLink-Epoch"),new String(data,UTF_8));
                } else value=readSync();
                x.getResponseHeaders().set("X-DropLink-Epoch",value.epoch());
                x.getResponseHeaders().set("X-DropLink-Revision",Long.toString(value.revision()));
                reply(x,200,"text/plain",post ? "" : value.text());
            }
            case "/api/clipboard", "/api/clipboard/send" -> {
                if (!settings.code() || !allowed) throw new Problem(403,"Clipboard memerlukan sesi dengan kode akses");
                if (post) {
                    byte[] data = x.getRequestBody().readNBytes(CLIP_LIMIT+1);
                    if (data.length>CLIP_LIMIT) throw new Problem(413,"Batas clipboard 64 KiB");
                    shareText(new String(data,UTF_8));
                }
                reply(x,200,"text/plain",post ? "OK" : clipboard());
            }
            case "/api/logout" -> {
                sessions.remove(cookie);
                x.getResponseHeaders().set("Set-Cookie","dl=; Path=/; Max-Age=0; HttpOnly; SameSite=Strict");
                reply(x,200,"text/plain","OK");
            }
            case "/api/desktop" -> {
                if (!allowed) throw new Problem(401,"Masukkan kode akses dari laptop host");
                Properties info = new Properties();
                info.setProperty("device",settings.device());
                info.setProperty("uploads",Boolean.toString(uploadsAllowed));
                info.setProperty("clipboard",Boolean.toString(settings.code()));
                if (settings.downloads()) for (Shared file : manager.files())
                    info.setProperty("file."+file.id(),file.name());
                StringWriter body = new StringWriter();
                info.store(body,null);
                reply(x,200,"text/plain",body.toString());
            }
            case "/api/status" -> {
                x.getResponseHeaders().set("X-DropLink-Server","DropLink");
                if ("1".equals(x.getRequestHeaders().getFirst("X-DropLink-Browser"))) {
                    browserSeen=System.nanoTime();
                    if(allowed) pairedBrowserSeen=browserSeen;
                }
                reply(x,200,"application/json","{\"device\":"+json(settings.device())+
                ",\"clipboard\":"+settings.code()+",\"authenticated\":"+allowed+",\"uploads\":"+uploadsAllowed+",\"downloads\":"+settings.downloads()+"}");
            }
            case "/api/files","/download","/download-all","/upload" -> {
                if (!allowed) throw new Problem(401,"Masukkan kode akses dari desktop");
                if (path.equals("/upload") ? !uploadsAllowed : !settings.downloads()) throw new Problem(403,"Izin transfer dinonaktifkan");
                if (path.equals("/api/files")) {
                    String list = manager.files().stream().map(f -> "{\"id\":"+json(f.id().toString())+",\"name\":"+json(f.name())+
                        ",\"size\":"+f.size()+"}").collect(Collectors.joining(",","[","]"));
                    reply(x,200,"application/json",list);
                } else {
                    if (!slots.tryAcquire()) throw new Problem(429,"Semua slot transfer sedang dipakai. Coba lagi.");
                    try {
                        if (post) upload(x); else download(x,path.equals("/download-all"));
                    } finally { slots.release(); }
                }
            }
            default -> throw new Problem(404,"Halaman tidak ditemukan");
        }
    }
    private static String cookie(HttpExchange x) {
        for (String value : x.getRequestHeaders().getOrDefault("Cookie",List.of()))
            for (String part : value.split(";")) if (part.trim().startsWith("dl=")) return part.trim().substring(3);
        return "";
    }
    private void authenticate(HttpExchange x) throws IOException {
        var ip = x.getRemoteAddress().getAddress();
        String supplied = new String(x.getRequestBody().readNBytes(8),UTF_8);
        synchronized (attempts) {
            long now = System.currentTimeMillis();
            attempts.values().removeIf(a -> a.until<=now);
            Attempt a = attempts.getOrDefault(ip,new Attempt(0,now+60000));
            if (a.count>=5) throw new Problem(429,"Tunggu satu menit sebelum mencoba lagi");
            if (!code.equals(supplied)) {
                attempts.put(ip,new Attempt(a.count+1,a.until));
                throw new Problem(401,"Kode akses salah");
            }
            attempts.remove(ip);
        }
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        sessions.add(token);
        x.getResponseHeaders().set("Set-Cookie","dl="+token+"; Path=/; HttpOnly; SameSite=Strict");
        reply(x,200,"text/plain","OK");
    }
    private static String json(String value) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : value.toCharArray()) {
            if (c=='"' || c=='\\') b.append('\\');
            if (c<32) b.append(String.format("\\u%04x",(int)c)); else b.append(c);
        }
        return b.append('"').toString();
    }
    private static void asset(HttpExchange x,String path) throws IOException {
        String file = path.equals("/") ? "/index.html" : path;
        String type = file.endsWith(".html") ? "text/html" : file.endsWith(".css") ? "text/css" : "text/javascript";
        try (var in = LocalServer.class.getResourceAsStream("/web"+file)) {
            if (in == null) throw new Problem(500,"Resource web tidak ditemukan");
            reply(x,200,type,new String(in.readAllBytes(),UTF_8));
        }
    }
    private static void reply(HttpExchange x,int status,String type,String body) throws IOException {
        byte[] data = body.getBytes(UTF_8);
        x.getResponseHeaders().set("Content-Type",type+"; charset=utf-8");
        x.sendResponseHeaders(status,data.length);
        x.getResponseBody().write(data);
    }
    private void upload(HttpExchange x) throws IOException {
        String raw = x.getRequestHeaders().getFirst("X-File-Name");
        if (raw == null) throw new Problem(400,"Nama file diperlukan");
        String name = FileNames.validate(URLDecoder.decode(raw,UTF_8));
        String header = x.getRequestHeaders().getFirst("Content-Length");
        long length = header==null ? -1 : Long.parseLong(header);
        if (length>settings.limit()) throw new Problem(413,"File melebihi batas ukuran");
        Path folder = settings.folder().toRealPath();
        if (length>Files.getFileStore(folder).getUsableSpace()) throw new Problem(507,"Ruang disk tidak cukup");
        Transfer t = new IncomingTransfer(name,length,x::close);
        manager.track(t);
        Path temp = null;
        try {
            t.begin();
            temp = Files.createTempFile(folder,".droplink-", ".part");
            try (var out = Files.newOutputStream(temp); var in = x.getRequestBody()) {
                t.copy(in,out,length,settings.limit());
            }
            synchronized (t) {
                t.check();
                t.complete(manager.publish(temp,name));
            }
            reply(x,201,"text/plain",t.path().getFileName().toString());
        } catch (IOException | RuntimeException e) {
            t.fail(e);
            if ("Batas ukuran terlampaui".equals(e.getMessage())) throw new Problem(413,e.getMessage());
            throw e;
        } finally {
            try { if (temp!=null) Files.deleteIfExists(temp); } finally { manager.finish(t); }
        }
    }
    private void download(HttpExchange x, boolean archive) throws IOException {
        List<Shared> files = manager.files();
        if (!archive) {
            String query = x.getRequestURI().getRawQuery();
            files = files.stream().filter(f -> ("id="+f.id()).equals(query)).toList();
        }
        if (files.isEmpty()) throw new Problem(404,"File tidak tersedia");
        long total = 0;
        for (Shared f : files) { f.verify(); total += f.size(); }
        String name = archive ? "DropLink-"+LocalDate.now()+".zip" : files.get(0).name();
        Transfer t = new OutgoingTransfer(name,total,x::close);
        manager.track(t);
        try {
            t.begin();
            var headers = x.getResponseHeaders();
            headers.set("Content-Type",archive ? "application/zip" : "application/octet-stream");
            headers.set("Content-Disposition","attachment; filename*=UTF-8''"+URLEncoder.encode(name,UTF_8).replace("+","%20"));
            if (!archive && total==0) headers.set("Content-Length","0");
            x.sendResponseHeaders(200,archive ? 0 : total==0 ? -1 : total);
            try (var out = x.getResponseBody()) {
                if (archive) zip(files,t,out);
                else if (total>0) stream(files.get(0),t,out);
            }
            t.complete(archive ? null : files.get(0).path());
            lastSent=name;
        } catch (IOException | RuntimeException e) { t.fail(e); throw e; }
        finally { manager.finish(t); }
    }
    private static void stream(Shared f,Transfer t,OutputStream out) throws IOException {
        f.verify();
        try (var in = Files.newInputStream(f.path(), LinkOption.NOFOLLOW_LINKS)) { t.copy(in,out,f.size(),f.size()); }
        f.verify();
    }
    private static void zip(List<Shared> files,Transfer t,OutputStream out) throws IOException {
        Set<String> names = new HashSet<>();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            try {
                for (Shared f : files) {
                    String base = f.name().replaceAll("[\\\\/:\\p{Cntrl}]","_");
                    String entry = base;
                    for (int i=1; !names.add(entry.toLowerCase(Locale.ROOT)); i++) entry = FileNames.numbered(base,i);
                    zip.putNextEntry(new ZipEntry(entry));
                    stream(f,t,zip);
                    zip.closeEntry();
                }
            } catch (IOException e) { out.close(); throw e; }
        }
    }
}
