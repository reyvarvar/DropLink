import droplink.pbo.*;
import droplink.jaringan.LocalServer;
import droplink.jaringan.NetworkUtils;
import droplink.jaringan.DesktopClient;
import droplink.gui.ClipboardSync;
import java.awt.datatransfer.*;
import java.util.concurrent.atomic.AtomicReference;
import droplink.koleksi.TransferManager;
import droplink.io.LocalStorage;
import droplink.io.LocalStorage.Settings;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;
import static java.net.http.HttpRequest.BodyPublishers.*;
import static java.nio.charset.StandardCharsets.UTF_8;

public final class DropLinkTest {
    private final HttpClient client=HttpClient.newHttpClient();
    private LocalServer server;
    private String cookie="";
    private int count;
    private Path root, dest;
    private TransferManager manager;
    private LocalStorage storage;
    private void check(String label,boolean ok) {
        assert ok : label;
        count++;
        System.out.println("PASS "+label);
    }
    private Settings settings(int port,boolean up,boolean down,long limit) {
        return new Settings("Desktop uji","127.0.0.1",port,dest,true,up,down,limit,3);
    }
    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create(server.url()+path)).timeout(java.time.Duration.ofSeconds(15)).header("Cookie",cookie);
    }
    private HttpResponse<String> send(HttpRequest r) throws Exception {
        return client.send(r,HttpResponse.BodyHandlers.ofString());
    }
    private HttpResponse<String> get(String path) throws Exception {return send(request(path).GET().build());}
    private HttpResponse<String> post(String path,String body) throws Exception {return send(request(path).POST(ofString(body)).build());}
    private HttpRequest upload(String name,HttpRequest.BodyPublisher body) {
        return request("/upload").header("X-File-Name",URLEncoder.encode(name,UTF_8)).POST(body).build();
    }
    private void login() throws Exception {
        var r=post("/api/auth",server.code());
        check("kode benar",r.statusCode()==200);
        cookie=r.headers().firstValue("Set-Cookie").orElseThrow().split(";")[0];
    }
    private static byte[] hash(Path file) throws Exception {
        var hash=MessageDigest.getInstance("SHA-256");
        try(var in=Files.newInputStream(file);var out=new java.security.DigestOutputStream(OutputStream.nullOutputStream(),hash)){
            in.transferTo(out);
        }
        return hash.digest();
    }
    private void run() throws Exception {
        root=Files.createTempDirectory("droplink-test");dest=root.resolve("received");
        storage=new LocalStorage(root.resolve("data"));manager=new TransferManager(storage);
        try {
            persistence();offlineLan();network();files();desktopClient();autoClipboard(); interruption(); permissions();
            System.out.println(count+" lulus, 0 gagal");
        } finally {
            if(server!=null) server.close();
            try(var paths=Files.walk(root)){ for(Path p:paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p); }
        }
    }
    private void persistence() throws Exception {
        check("riwayat kosong",storage.history().isEmpty());
        Settings s=settings(0,true,true,32L<<20);
        storage.save(s);check("pengaturan tersimpan",s.equals(storage.load()));
        Files.writeString(root.resolve("data/history.tsv"),"broken\n");
        check("abaikan riwayat rusak",storage.history().isEmpty());
        try(ServerSocket used=new ServerSocket(0,1,InetAddress.getLoopbackAddress())){
            server=new LocalServer(manager,settings(used.getLocalPort(),true,true,s.limit()));
            check("port alternatif",URI.create(server.url()).getPort()!=used.getLocalPort());
        }
        check("folder tujuan",Files.isDirectory(dest));
    }
    private void offlineLan() throws Exception {
        var wifi=new NetworkUtils.Adapter("Wi-Fi","192.168.1.17");
        var ethernet=new NetworkUtils.Adapter("Ethernet","10.0.0.2");
        var adapters=List.of(ethernet,wifi);
        check("ikuti IPv4 baru pada Wi-Fi yang dipilih",NetworkUtils.select(adapters,"10.213.6.24","Wi-Fi").equals(wifi));
        check("pertahankan IPv4 yang dipilih",NetworkUtils.select(adapters,wifi.ip(),"").equals(wifi));
        check("tidak ada adapter setelah jaringan dilepas",NetworkUtils.select(List.of(),wifi.ip(),"Wi-Fi")==null);
        ProxySelector saved=ProxySelector.getDefault();
        try {
            ProxySelector.setDefault(new ProxySelector(){
                public List<Proxy> select(URI uri) { throw new AssertionError("Self-test LAN memakai proksi"); }
                public void connectFailed(URI uri,SocketAddress sa,IOException failure) { throw new AssertionError(failure); }
            });
            check("tes HTTP lokal langsung saat proksi tidak tersedia",server.testConnection().startsWith("Tes lokal berhasil"));
        } finally {ProxySelector.setDefault(saved);}
    }
    private void network() throws Exception {
        check("HTML lokal",get("/").body().contains("DropLink"));
        check("pemilih galeri",get("/").body().contains("accept=\"image/*,video/*\""));
        check("aset lokal",get("/style.css").statusCode()==200 && get("/app.js").statusCode()==200);
        check("status lokal",get("/api/status").body().contains("Desktop uji"));
        check("self-test lokal tidak menandai browser terhubung",server.browserStatus().equals("Menunggu browser"));
        send(request("/api/status").header("X-DropLink-Browser","1").GET().build());
        check("browser belum masuk",server.browserStatus().equals("Browser menunggu kode"));
        check("daftar wajib autentikasi",get("/api/files").statusCode()==401);
        check("clipboard wajib autentikasi",get("/api/clipboard").statusCode()==403 && post("/api/clipboard/send","secret").statusCode()==403);
        check("unduh wajib autentikasi",get("/download-all").statusCode()==401);
        check("unggah wajib autentikasi",send(upload("x",ofString("x"))).statusCode()==401);
        check("kode salah",post("/api/auth","wrong").statusCode()==401);
        login();
        send(request("/api/status").header("X-DropLink-Browser","1").GET().build());
        check("browser terhubung setelah kode diterima",server.browserStatus().equals("Browser terhubung"));
        check("tolak origin asing",send(request("/api/clipboard/send").header("Origin","http://other.invalid").POST(ofString("x")).build()).statusCode()==403);
        String text="Baris 1\n📱 → laptop";
        check("clipboard HP ke laptop",post("/api/clipboard/send",text).statusCode()==200 && server.clipboard().equals(text));
        server.shareText("Laptop → HP");
        check("clipboard laptop ke HP",get("/api/clipboard").body().equals("Laptop → HP"));
        check("batas clipboard",post("/api/clipboard/send","x".repeat(65537)).statusCode()==413 && server.clipboard().equals("Laptop → HP"));
        check("metode invalid",get("/upload").statusCode()==405);
        check("ID tidak dibagikan",get("/download?id=unknown").statusCode()==404);
        for(String name:List.of("../../x","/x","C:\\Windows\\x","nul.txt","a\nb","..","akhir.")){
            check("nama tidak valid "+count,send(upload(name,noBody())).statusCode()==400);
        }
    }
    private void files() throws Exception {
        Path a=Files.writeString(root.resolve("laporan, 日本.txt"),"Halo, DropLink!");
        Path b=Files.createDirectories(root.resolve("lain")).resolve(a.getFileName());
        Files.writeString(b,"Isi lainnya");
        Path blank=Files.createFile(root.resolve("EMPTY"));
        Path image=root.resolve("uji.png");
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(3,3,1),"png",image.toFile());
        Path big=root.resolve("besar.bin");
        byte[] buffer=new byte[65536];new Random(21).nextBytes(buffer);
        try(var out=Files.newOutputStream(big)){for(int i=0;i<256;i++)out.write(buffer);}
        for(Path file:List.of(a,b,blank,image,big)){
            var id=manager.share(file).id();
            var r=send(upload(file.getFileName().toString(),ofFile(file)));
            check("unggah identik "+Files.size(file)+" B",r.statusCode()==201 && Arrays.equals(hash(file),hash(dest.resolve(r.body()))));
            Path copy=Files.createTempFile(root,"unduh",".tmp");
            var result=client.send(request("/download?id="+id).build(),HttpResponse.BodyHandlers.ofFile(copy));
            check("unduh identik "+Files.size(file)+" B",result.statusCode()==200 && Arrays.equals(hash(file),hash(copy)));
        }
        check("daftar file Unicode",get("/api/files").body().contains(a.getFileName().toString()));
        var zip=client.send(request("/download-all").build(),HttpResponse.BodyHandlers.ofFile(root.resolve("test.zip")));
        try(var archive=new ZipFile(zip.body().toFile())){
            check("ZIP lima entri",archive.size()==5);
            check("nama ZIP unik",archive.getEntry("laporan, 日本 (1).txt")!=null);
            try(var in=archive.getInputStream(archive.getEntry("besar.bin"));var out=Files.newOutputStream(root.resolve("unzipped"))){in.transferTo(out);}
            check("integritas ZIP",Arrays.equals(hash(big),hash(root.resolve("unzipped"))));
        }
        var first=client.sendAsync(upload("parallel",ofFile(big)),HttpResponse.BodyHandlers.ofString());
        var second=client.sendAsync(upload("parallel",ofFile(big)),HttpResponse.BodyHandlers.ofString());
        var x=first.get();var y=second.get();
        check("dua transfer paralel tanpa overwrite",x.statusCode()==201 && y.statusCode()==201 && !x.body().equals(y.body()) &&
            Arrays.equals(hash(big),hash(dest.resolve(x.body()))) && Arrays.equals(hash(big),hash(dest.resolve(y.body()))));
    }
    private void desktopClient() throws Exception {
        DesktopClient guest=new DesktopClient(server.url());
        check("daftar laptop dengan sesi valid",get("/api/desktop").statusCode()==200);
        try { guest.connect(""); throw new AssertionError("sesi tamu tanpa kode"); }
        catch(IOException expected) {check("laptop tanpa kode ditolak",expected.getMessage().contains("401"));}
        var session=guest.connect(server.code());
        check("laptop kedua terhubung",session.device().equals("Desktop uji") && session.uploads() && session.clipboard());
        var file=session.files().stream().filter(f -> f.name().equals("besar.bin")).findFirst().orElseThrow();
        Path downloads=root.resolve("guest");
        Path first=guest.download(file,downloads,manager);
        Path second=guest.download(file,downloads,manager);
        check("unduh native 16 MiB",Arrays.equals(hash(first),hash(root.resolve("besar.bin"))));
        check("nama duplikat di laptop kedua",!first.equals(second));
        Path upload=Files.writeString(root.resolve("tamu 日本.txt"),"Berkas dari laptop tamu");
        guest.upload(upload);
        check("unggah native Unicode",Arrays.equals(hash(upload),hash(dest.resolve(upload.getFileName()))));
        guest.shareText("dari laptop kedua");
        check("clipboard dari klien Java",server.clipboard().equals("dari laptop kedua"));
        server.shareText("dari host");
        check("clipboard ke klien Java",guest.clipboard().equals("dari host"));
        guest.disconnect();
        try { guest.refresh(); throw new AssertionError("cookie masih aktif"); }
        catch(IOException expected) { check("logout laptop",expected.getMessage().contains("401")); }
    }
    private static String clipboardText(Clipboard clipboard) throws Exception {
        return (String)clipboard.getData(DataFlavor.stringFlavor);
    }
    private static void awaitClipboard(Clipboard clipboard,String expected) throws Exception {
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(6);
        while(!expected.equals(clipboardText(clipboard)) && System.nanoTime()<deadline) Thread.sleep(40);
    }
    private void autoClipboard() throws Exception {
        var peer=new DesktopClient(server.url());
        peer.connect(server.code());
        try {peer.readSync();throw new AssertionError("Mode host seharusnya nonaktif");}
        catch(IOException e){check("sinkronisasi default nonaktif",e.getMessage().contains("409"));}
        server.enableSync();
        try {new DesktopClient(server.url()).readSync();throw new AssertionError("Perlu autentikasi");}
        catch(IOException e){check("sinkronisasi memerlukan autentikasi",e.getMessage().contains("403"));}
        Clipboard hostBoard=new Clipboard("host test"), peerBoard=new Clipboard("guest test");
        hostBoard.setContents(new StringSelection("salinan lama host"),null);
        peerBoard.setContents(new StringSelection("salinan lama tamu"),null);
        AtomicReference<String> error=new AtomicReference<>();
        String manual=server.clipboard();
        String epoch=server.readSync().epoch();
        try(var hostWatch=new ClipboardSync(hostBoard,server,error::set);
            var peerWatch=new ClipboardSync(peerBoard,peer,error::set)) {
            Thread.sleep(1100);
            check("abaikan isi awal kedua laptop",server.readSync().revision()==0 &&
                clipboardText(hostBoard).equals("salinan lama host") && clipboardText(peerBoard).equals("salinan lama tamu"));
            hostBoard.setContents(new StringSelection("dari host → tamu"),null);
            awaitClipboard(peerBoard,"dari host → tamu");
            check("salinan host otomatis ke clipboard tamu",clipboardText(peerBoard).equals("dari host → tamu"));
            peerBoard.setContents(new StringSelection("balasan\ndari tamu"),null);
            awaitClipboard(hostBoard,"balasan\ndari tamu");
            check("salinan tamu otomatis ke clipboard host",clipboardText(hostBoard).equals("balasan\ndari tamu"));
            Thread.sleep(1100);
            check("tidak ada pengiriman balik",server.readSync().revision()==2 && error.get()==null);
            check("clipboard browser terpisah",server.clipboard().equals(manual));
            peerBoard.setContents(new StringSelection("x".repeat(65537)),null);
            Thread.sleep(1100);
            check("salinan terlalu besar dilewati",server.readSync().revision()==2);
        }
        peerBoard.setContents(new StringSelection("setelah dimatikan"),null);
        Thread.sleep(650);
        check("berhenti memantau setelah dimatikan",server.readSync().revision()==2);
        server.disableSync();server.enableSync();
        try {peer.writeSync(epoch,"terlambat");throw new AssertionError("Penulisan dari sesi lama");}
        catch(IOException e){check("mode baru menolak kiriman lama",e.getMessage().contains("409") && server.readSync().revision()==0);}
        server.disableSync();peer.disconnect();
    }
    private void interruption() throws Exception {
        for(boolean cancel:List.of(true,false)){
            try(Socket socket=new Socket("127.0.0.1",URI.create(server.url()).getPort())){
                String headers="POST /upload HTTP/1.1\r\nHost: "+server.url().substring(7)+"\r\nCookie: "+cookie+
                    "\r\nX-File-Name: unfinished\r\nContent-Length: 1000000\r\n\r\n";
                socket.getOutputStream().write(headers.getBytes(UTF_8));
                socket.getOutputStream().write(new byte[65536]);
                Transfer t=null;
                for(int i=0;i<100 && t==null;i++){Thread.sleep(15);t=manager.active().stream().filter(v -> v.name.equals("unfinished") && v.bytes()>0).findFirst().orElse(null);}
                check("progres aktual",t!=null && t.bytes()<=65536);
                if(cancel){Transfer selected=t;CompletableFuture.runAsync(selected::cancel);
                    for(int i=0;i<50 && t.status()!=Transfer.Status.Cancelled;i++)Thread.sleep(10);}
            }
            awaitIdle();
            check(cancel ? "pembatalan" : "koneksi terputus",storage.history().get(0).status().equals(cancel ? "Cancelled" : "Failed"));
            try(var paths=Files.list(dest)){check("file parsial dibersihkan",paths.noneMatch(p -> p.toString().endsWith(".part") || p.endsWith("unfinished")));}
        }
    }
    private void awaitIdle() throws Exception {for(int i=0;i<200 && !manager.active().isEmpty();i++)Thread.sleep(20);}
    private void permissions() throws Exception {
        check("riwayat Unicode",storage.history().stream().anyMatch(e -> e.name().equals("laporan, 日本.txt") && e.bytes()>0));
        check("logout",post("/api/logout","").statusCode()==200 && get("/api/files").statusCode()==401);
        for(int i=0;i<5;i++)post("/api/auth","wrong");
        check("batas percobaan kode",post("/api/auth",server.code()).statusCode()==429);
        server.close();
        check("clipboard dibersihkan",server.clipboard().isEmpty());
        boolean closed=false;
        try{get("/api/status");}catch(IOException e){closed=true;}
        check("server berhenti",closed);
        server=new LocalServer(manager,settings(0,false,false,2));
        check("token sesi lama",get("/api/files").statusCode()==401);
        login();
        check("izin unggah",send(upload("x",ofString("1"))).statusCode()==403);
        check("izin unduh",get("/download-all").statusCode()==403);
        server.allowUploads();
        check("izin penerimaan sesi berlaku langsung",send(upload("sesi.txt",ofString("1"))).statusCode()==201);
        check("izin unduh terpisah dari penerimaan",get("/download-all").statusCode()==403);
        server.close();server=new LocalServer(manager,settings(0,true,true,2));login();
        check("batas Content-Length",send(upload("x",ofString("123"))).statusCode()==413);
        check("batas streaming",send(upload("x",ofInputStream(() -> new ByteArrayInputStream(new byte[3])))).statusCode()==413);
        awaitIdle(); storage.clear();check("hapus riwayat",storage.history().isEmpty());
    }
    public static void main(String[] args) throws Exception {
        if(!DropLinkTest.class.desiredAssertionStatus()) throw new IllegalStateException("Gunakan java -ea");
        new DropLinkTest().run();
    }
}
