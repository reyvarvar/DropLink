package droplink.service;

import droplink.model.*;
import droplink.storage.LocalStorage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class TransferManager {
    public record Shared(UUID id, Path path, long size, String type, long modified) {
        public String name() { return path.getFileName().toString(); }
        public void verify() throws IOException {
            if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path)!=size ||
                Files.getLastModifiedTime(path).toMillis()!=modified) throw new IOException("File berubah. Pilih kembali file tersebut.");
        }
    }
    private final Map<UUID,Shared> shared = new LinkedHashMap<>();
    private final Map<UUID,Transfer> active = new ConcurrentHashMap<>();
    public final LocalStorage storage;
    private volatile long revision;
    private volatile String warning = "";
    public TransferManager(LocalStorage storage) { this.storage = storage; }
    public static Shared inspect(Path file) throws IOException {
        Path path = file.toRealPath();
        if (!Files.isRegularFile(path) || !Files.isReadable(path)) throw new IOException("Pilih file yang dapat dibaca");
        String type = Files.probeContentType(path);
        return new Shared(UUID.randomUUID(),path,Files.size(path),type == null ? "File" : type, Files.getLastModifiedTime(path).toMillis());
    }
    public Shared share(Path file) throws IOException { return add(inspect(file)); }
    public synchronized Shared add(Shared item) {
        for (Shared existing : shared.values()) if (existing.path.equals(item.path)) return existing;
        shared.put(item.id,item);
        return item;
    }
    public synchronized List<Shared> files() { return List.copyOf(shared.values()); }
    public synchronized void remove(UUID id) { shared.remove(id); }
    public synchronized void clear() { shared.clear(); }
    public List<Transfer> active() { return List.copyOf(active.values()); }
    public void track(Transfer t) { active.put(t.id,t); }
    public synchronized void finish(Transfer t) {
        try { storage.record(t); }
        catch (IOException e) { warning = "Riwayat gagal disimpan: "+e.getMessage(); }
        active.remove(t.id);
        revision++;
    }
    public long revision() { return revision; }
    public String warning() { return warning; }

    public static String validate(String name) {
        if (name.isBlank() || name.length()>230 || name.matches("(?s).*[/\\\\<>:\"|?*\\p{Cntrl}].*")
                || name.endsWith(".") || name.endsWith(" ") || name.matches("(?i)(CON|PRN|AUX|NUL|COM[1-9¹²³]|LPT[1-9¹²³]) *(\\..*)?"))
            throw new IllegalArgumentException("Nama file tidak valid");
        return name;
    }
    public static String numbered(String name,int i) {
        if (i == 0) return name;
        int dot = name.lastIndexOf('.');
        if (dot < 1) dot = name.length();
        return name.substring(0,dot)+" ("+i+")"+name.substring(dot);
    }
    public synchronized Path publish(Path temp,String name) throws IOException {
        Path folder = temp.getParent();
        validate(name);
        for (int i=0;;i++) {
            Path target = folder.resolve(numbered(name,i)).normalize();
            if (!target.getParent().equals(folder)) throw new IOException("Folder tujuan tidak valid");
            try { return Files.move(temp,target); }
            catch (FileAlreadyExistsException e) { /* Preserve both files. */ }
        }
    }
}
