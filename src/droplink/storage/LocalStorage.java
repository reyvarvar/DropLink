package droplink.storage;

import droplink.model.Transfer;
import java.io.*;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

public final class LocalStorage {
    private final Path dir;
    public LocalStorage(Path dir) { this.dir = dir; }

    public record Settings(String device, String address, int port, Path folder, boolean code,
                           boolean uploads, boolean downloads, long limit, int concurrent) {
        public Settings {
            if (device.isBlank() || port < 0 || port > 65535 || limit < 1 || concurrent < 1 || concurrent > 12)
                throw new IllegalArgumentException("Periksa nama, port, batas ukuran dan jumlah transfer.");
            folder = folder.toAbsolutePath().normalize();
        }
    }
    public Settings load() {
        Path home = Path.of(System.getProperty("user.home"));
        Path downloads = home.resolve("Downloads");
        Path folder = (Files.isDirectory(downloads) ? downloads : home).resolve("DropLink");
        String host;
        try { host = java.net.InetAddress.getLocalHost().getHostName(); }
        catch (IOException e) { host = "Desktop"; }
        Settings defaults = new Settings(host, "", 8080, folder, true, false, true, 1024L << 20, 3);
        Properties p = new Properties();
        try (var in = Files.newInputStream(dir.resolve("settings.properties"))) {
            p.load(in);
            return new Settings(p.getProperty("device",host), p.getProperty("address",""),
                Integer.parseInt(p.getProperty("port","8080")), Path.of(p.getProperty("folder",folder.toString())),
                Boolean.parseBoolean(p.getProperty("code","true")), Boolean.parseBoolean(p.getProperty("uploads","false")),
                Boolean.parseBoolean(p.getProperty("downloads","true")), Long.parseLong(p.getProperty("limit")),
                Integer.parseInt(p.getProperty("concurrent","3")));
        } catch (IOException | IllegalArgumentException e) { return defaults; }
    }
    public void save(Settings s) throws IOException {
        Properties p = new Properties();
        p.setProperty("device",s.device()); p.setProperty("address",s.address());
        p.setProperty("port",""+s.port()); p.setProperty("folder",s.folder().toString());
        p.setProperty("code",""+s.code()); p.setProperty("uploads",""+s.uploads());
        p.setProperty("downloads",""+s.downloads()); p.setProperty("limit",""+s.limit());
        p.setProperty("concurrent",""+s.concurrent());
        Files.createDirectories(dir);
        Path temp = Files.createTempFile(dir,"settings",".tmp");
        try {
            try (var out = Files.newOutputStream(temp)) { p.store(out,"DropLink"); }
            Files.move(temp,dir.resolve("settings.properties"), StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temp); }
    }
    public record Entry(String name, String direction, String status, long bytes, long millis, Instant time, String path) {}
    private static String encode(String s) { return Base64.getEncoder().encodeToString(s.getBytes(UTF_8)); }
    private static String decode(String s) { return new String(Base64.getDecoder().decode(s),UTF_8); }
    public synchronized void record(Transfer t) throws IOException {
        Files.createDirectories(dir);
        String line = String.join("\t",encode(t.name),t.direction(),t.status().name(),""+t.bytes(),
            ""+t.millis(),t.start.toString(),encode(t.path()==null ? "" : t.path().toString()));
        Files.writeString(dir.resolve("history.tsv"),line+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
    }
    public synchronized List<Entry> history() throws IOException {
        List<Entry> rows = new ArrayList<>();
        Path file = dir.resolve("history.tsv");
        if (Files.exists(file)) try (var reader = new BufferedReader(new InputStreamReader(Files.newInputStream(file),UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String[] a = line.split("\t",-1);
                try {
                    if (a.length == 7) rows.add(new Entry(decode(a[0]),a[1],a[2],Long.parseLong(a[3]),Long.parseLong(a[4]),Instant.parse(a[5]),decode(a[6])));
                } catch (RuntimeException ignored) { /* Skip damaged records individually. */ }
            }
        }
        Collections.reverse(rows);
        return rows;
    }
    public synchronized void clear() throws IOException { Files.deleteIfExists(dir.resolve("history.tsv")); }
}
