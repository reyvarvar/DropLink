package droplink.pbo;

import java.io.*;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;

/** Satu objek menyimpan progres dan status satu pengiriman atau penerimaan file. */
public abstract class Transfer {
    public enum Status { Pending, Connecting, Transferring, Completed, Failed, Cancelled }
    public final UUID id = UUID.randomUUID();
    public final String name;
    public final long total;
    public final Instant start = Instant.now();
    private volatile long bytes;
    private volatile Status status = Status.Pending;
    private volatile long end;
    private volatile Path path;
    private volatile String detail = "";
    private final Runnable disconnect;

    protected Transfer(String name, long total, Runnable disconnect) {
        this.name = name;
        this.total = total;
        this.disconnect = disconnect;
    }

    // Subclass menentukan arah yang ditampilkan di GUI dan disimpan ke riwayat.
    public abstract String direction();
    public long bytes() { return bytes; }
    public Status status() { return status; }
    public Path path() { return path; }
    public String detail() { return detail; }
    public long millis() { return Math.max(1, (end == 0 ? System.currentTimeMillis() : end) - start.toEpochMilli()); }
    public double speed() { return bytes * 1000.0 / millis(); }
    public void check() throws IOException {
        if (status == Status.Cancelled) throw new InterruptedIOException("Transfer dibatalkan");
    }
    public synchronized void begin() throws IOException {
        check();
        status = Status.Connecting;
    }
    public void copy(InputStream in, OutputStream out, long expected, long limit) throws IOException {
        synchronized (this) {
            check();
            status = Status.Transferring;
        }
        byte[] buffer = new byte[65536];
        long count = 0;
        int n;
        while ((n = in.read(buffer)) != -1) {
            check();
            if (n > limit - count) throw new IOException("Batas ukuran terlampaui");
            count += n;
            out.write(buffer, 0, n);
            bytes += n;
        }
        check();
        if (expected >= 0 && count != expected) throw new EOFException("Ukuran file berubah atau koneksi terputus");
    }
    public synchronized void complete(Path location) throws IOException {
        check();
        path = location;
        end = System.currentTimeMillis();
        status = Status.Completed;
    }
    public synchronized void fail(Exception e) {
        if (status == Status.Cancelled || status == Status.Completed) return;
        end = System.currentTimeMillis();
        detail = e.getMessage();
        status = Status.Failed;
    }
    public synchronized boolean markCancelled() {
        if (end != 0) return false;
        status = Status.Cancelled;
        end = System.currentTimeMillis();
        return true;
    }
    public void cancel() {
        if (markCancelled()) disconnect.run();
    }
}
