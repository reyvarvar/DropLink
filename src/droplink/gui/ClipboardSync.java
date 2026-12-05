package droplink.gui;

import droplink.jaringan.ClipboardChannel;
import droplink.jaringan.LocalServer;
import java.awt.datatransfer.*;
import java.io.IOException;
import java.util.Objects;
import java.util.concurrent.*;
import java.util.function.Consumer;
import javax.swing.SwingUtilities;
import static java.nio.charset.StandardCharsets.UTF_8;

/** One worker watches one local clipboard for the lifetime of an opt-in session. */
public final class ClipboardSync implements AutoCloseable {
    private final Clipboard clipboard;
    private final ClipboardChannel channel;
    private final Consumer<String> failed;
    private final ScheduledExecutorService worker=Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread=new Thread(r,"DropLink clipboard");
        thread.setDaemon(true);
        return thread;
    });
    private ClipboardChannel.Value seen;
    private String local;
    private volatile boolean closed;

    public ClipboardSync(Clipboard clipboard,ClipboardChannel channel,Consumer<String> failed) throws IOException {
        this.clipboard=clipboard;
        this.channel=channel;
        this.failed=failed;
        local=readText(); // The clipboard at activation is the baseline, never an outgoing message.
        worker.scheduleWithFixedDelay(this::poll,0,500,TimeUnit.MILLISECONDS);
    }

    private String readText() throws IOException {
        Transferable content=clipboard.getContents(null);
        if(content==null || !content.isDataFlavorSupported(DataFlavor.stringFlavor)) return null;
        try { return (String)content.getTransferData(DataFlavor.stringFlavor); }
        catch(UnsupportedFlavorException e) {return null;}
    }

    private void poll() {
        if(closed) return;
        try {
            var remote=channel.readSync();
            if(closed) return;
            if(seen==null) seen=remote; // Ignore content shared before this laptop joined.
            if(!seen.epoch().equals(remote.epoch())) throw new IOException("Host memulai ulang sinkronisasi.");
            String now=readText();
            if(!Objects.equals(now,local)) {
                if(now!=null && now.length()<=LocalServer.CLIP_LIMIT && now.getBytes(UTF_8).length<=LocalServer.CLIP_LIMIT) {
                    if(closed) return;
                    seen=channel.writeSync(seen.epoch(),now);
                }
                local=now;
            } else if(remote.revision()!=seen.revision()) {
                synchronized(this) {
                    if(closed || !Objects.equals(now,readText())) return;
                    clipboard.setContents(new StringSelection(remote.text()),null);
                    local=remote.text(); // A remote write must not be echoed back.
                    seen=remote;
                }
            }
        } catch(IllegalStateException busyClipboard) {
            // Windows may temporarily lock the clipboard while another application is copying.
        } catch(Exception e) {
            worker.shutdown();
            SwingUtilities.invokeLater(() -> {if(!closed) failed.accept("Sinkronisasi berhenti. "+e.getMessage());});
        }
    }
    @Override public synchronized void close() {
        closed=true;
        worker.shutdownNow();
    }
}
