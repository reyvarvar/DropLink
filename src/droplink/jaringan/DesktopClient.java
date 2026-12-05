package droplink.jaringan;

import droplink.koleksi.TransferManager;
import droplink.teks.FileNames;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** One native client connected to one DropLink host. Used off the Swing thread. */
public final class DesktopClient implements ClipboardChannel {
    public record Item(UUID id, String name) {
        @Override public String toString() { return name; }
    }
    public record Session(String device, boolean uploads, boolean clipboard, List<Item> files) {}

    private final URI host;
    private volatile String cookie = "";

    public DesktopClient(String link) {
        host = URI.create(link.strip());
        if (!"http".equalsIgnoreCase(host.getScheme()) || host.getHost()==null || host.getUserInfo()!=null ||
            !(host.getPath().isEmpty() || host.getPath().equals("/")) || host.getQuery()!=null || host.getFragment()!=null)
            throw new IllegalArgumentException("Tempel alamat HTTP dari Home di laptop host.");
    }

    private HttpURLConnection open(String path) throws IOException {
        var c = (HttpURLConnection)host.resolve(path).toURL().openConnection(Proxy.NO_PROXY);
        c.setInstanceFollowRedirects(false);
        c.setUseCaches(false);
        c.setConnectTimeout(5000);
        c.setReadTimeout(30000);
        if (!cookie.isEmpty()) c.setRequestProperty("Cookie",cookie);
        return c;
    }

    private static void require(HttpURLConnection c,int expected) throws IOException {
        int status = c.getResponseCode();
        if (status==expected) return;
        try (var body=c.getErrorStream()) {
            String message = body==null ? "" : new String(body.readNBytes(300),UTF_8);
            throw new IOException("HTTP "+status+" · "+message);
        }
    }

    private static void post(HttpURLConnection c,byte[] bytes) throws IOException {
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setFixedLengthStreamingMode(bytes.length);
        try (var out=c.getOutputStream()) { out.write(bytes); }
    }

    public Session connect(String code) throws IOException {
        if (!code.isEmpty()) {
            if (!code.matches("[0-9]{6}")) throw new IOException("Kode akses harus enam digit.");
            var c=open("/api/auth");
            try {
                post(c,code.getBytes(UTF_8));
                require(c,200);
                String header=c.getHeaderField("Set-Cookie");
                if (header==null || !header.startsWith("dl=")) throw new IOException("Cookie sesi tidak tersedia.");
                cookie=header.split(";",2)[0];
            } finally { c.disconnect(); }
        }
        return refresh();
    }

    public Session refresh() throws IOException {
        var c=open("/api/desktop");
        try {
            require(c,200);
            Properties info=new Properties();
            try (var in=new InputStreamReader(c.getInputStream(),UTF_8)) { info.load(in); }
            if (!info.containsKey("device")) throw new IOException("Alamat ini bukan sesi DropLink yang kompatibel.");
            List<Item> files=new ArrayList<>();
            for (String key:info.stringPropertyNames()) if(key.startsWith("file."))
                files.add(new Item(UUID.fromString(key.substring(5)),info.getProperty(key)));
            files.sort(Comparator.comparing(Item::name));
            return new Session(info.getProperty("device"),Boolean.parseBoolean(info.getProperty("uploads")),
                Boolean.parseBoolean(info.getProperty("clipboard")),List.copyOf(files));
        } finally { c.disconnect(); }
    }

    public void upload(Path path) throws IOException {
        var c=open("/upload");
        try {
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("X-File-Name",URLEncoder.encode(path.getFileName().toString(),UTF_8));
            c.setFixedLengthStreamingMode(Files.size(path));
            try (var out=c.getOutputStream()) { Files.copy(path,out); }
            require(c,201);
        } finally { c.disconnect(); }
    }

    public Path download(Item item, Path folder, TransferManager manager) throws IOException {
        FileNames.validate(item.name());
        Files.createDirectories(folder);
        var c=open("/download?id="+item.id());
        try {
            require(c,200);
            long size=c.getContentLengthLong();
            if(size<0) throw new IOException("Ukuran file tidak tersedia.");
            Path temp=Files.createTempFile(folder.toRealPath(),".droplink-", ".part");
            try {
                try(var in=c.getInputStream(); var out=Files.newOutputStream(temp)) {
                    if(in.transferTo(out)!=size) throw new EOFException("Unduhan terputus");
                }
                return manager.publish(temp,item.name());
            } finally { Files.deleteIfExists(temp); }
        } finally { c.disconnect(); }
    }

    public String clipboard() throws IOException {
        var c=open("/api/clipboard");
        try {
            require(c,200);
            try(var in=c.getInputStream()) {return new String(in.readNBytes(LocalServer.CLIP_LIMIT),UTF_8);}
        } finally { c.disconnect(); }
    }

    public void shareText(String value) throws IOException {
        byte[] bytes=value.getBytes(UTF_8);
        if(bytes.length>LocalServer.CLIP_LIMIT) throw new IOException("Batas clipboard 64 KiB");
        var c=open("/api/clipboard/send");
        try {post(c,bytes);require(c,200);} finally {c.disconnect();}
    }

    @Override public Value readSync() throws IOException {return syncRequest(null,null);}
    @Override public Value writeSync(String epoch,String text) throws IOException {return syncRequest(epoch,text);}
    private Value syncRequest(String epoch,String text) throws IOException {
        var c=open(text==null ? "/api/desktop/clipboard" : "/api/desktop/clipboard/send");
        try {
            if(text!=null) {
                c.setRequestProperty("X-DropLink-Epoch",epoch);
                post(c,text.getBytes(UTF_8));
            }
            require(c,200);
            String generation=c.getHeaderField("X-DropLink-Epoch");
            if(generation==null) throw new IOException("Host tidak mendukung sinkronisasi clipboard.");
            long revision=Long.parseLong(c.getHeaderField("X-DropLink-Revision"));
            if(text==null) try(var in=c.getInputStream()) {
                byte[] data=in.readNBytes(LocalServer.CLIP_LIMIT+1);
                if(data.length>LocalServer.CLIP_LIMIT) throw new IOException("Batas clipboard 64 KiB");
                text=new String(data,UTF_8);
            }
            return new Value(generation,revision,text);
        } finally {c.disconnect();}
    }

    public void disconnect() throws IOException {
        var c=open("/api/logout");
        try {post(c,new byte[0]);require(c,200);} finally {cookie="";c.disconnect();}
    }
}
