package droplink.gui;

import droplink.jaringan.*;
import droplink.jaringan.ClipboardChannel.*;
import java.awt.datatransfer.*;
import java.io.IOException;
import java.util.Objects;
import java.util.concurrent.*;
import java.util.function.Consumer;
import javax.swing.SwingUtilities;
import static java.nio.charset.StandardCharsets.UTF_8;

public final class ClipboardSync implements AutoCloseable {
    private final Clipboard clipboard;
    private final ClipboardChannel channel;
    private final Consumer<String> failed;
    private final Consumer<Value> received;
    private final ScheduledExecutorService worker=Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread=new Thread(r,"DropLink clipboard");
        thread.setDaemon(true);
        return thread;
    });
    private volatile Value seen;
    private String local;
    private boolean automatic, copyLatest;
    private int failures;
    private volatile boolean closed;

    public ClipboardSync(Clipboard clipboard,ClipboardChannel channel,Consumer<String> failed) throws IOException {
        this(clipboard,channel,true,v -> {},failed);
    }
    public ClipboardSync(Clipboard clipboard,ClipboardChannel channel,boolean automatic,Consumer<Value> received,
                         Consumer<String> failed) throws IOException {
        this.clipboard=clipboard;
        this.channel=channel;
        this.failed=failed;
        this.received=received;
        setAutomatic(automatic);
        worker.execute(this::poll);
    }
    public synchronized void setAutomatic(boolean enabled) throws IOException {
        boolean receiver=seen!=null && seen.mode()==Mode.BROADCAST && channel instanceof DesktopClient;
        local=enabled && !receiver ? readText() : null;
        automatic=enabled;
        copyLatest=enabled;
    }
    private String readText() throws IOException {
        Transferable content=clipboard.getContents(null);
        if(content==null || !content.isDataFlavorSupported(DataFlavor.stringFlavor)) return null;
        try {return (String)content.getTransferData(DataFlavor.stringFlavor);}
        catch(UnsupportedFlavorException e) {return null;}
    }
    private void report(Value value) {
        SwingUtilities.invokeLater(() -> {if(!closed) received.accept(value);});
    }
    private synchronized String apply(Value value) throws IOException {
        if(closed) return null;
        boolean epochChanged=seen!=null && !seen.epoch().equals(value.epoch());
        boolean changed=!value.sameRevision(seen);
        if(epochChanged) {
            // Perubahan arah sinkronisasi memerlukan persetujuan baru.
            automatic=false;copyLatest=false;local=null;
        }
        if(changed) report(value);
        if(!automatic || value.mode()==Mode.DISABLED) {seen=value;return null;}
        if(value.mode()==Mode.BROADCAST && channel instanceof DesktopClient) {
            if((changed || copyLatest) && value.revision()>0)
                clipboard.setContents(new StringSelection(value.text()),null);
            seen=value;copyLatest=false;return null;
        }
        String now=readText();
        String outgoing=null;
        if(!Objects.equals(now,local)) {
            if(now!=null && now.length()<=LocalServer.CLIP_LIMIT && now.getBytes(UTF_8).length<=LocalServer.CLIP_LIMIT)
                outgoing=now;
            if(outgoing==null) local=now;
        } else if(changed && seen!=null && value.revision()>0 && value.mode()==Mode.TWO_WAY) {
            clipboard.setContents(new StringSelection(value.text()),null);
            local=value.text();
        }
        seen=value;copyLatest=false;
        return outgoing;
    }
    private void poll() {
        if(closed) return;
        long delay=500;
        try {
            Value value=channel.pollSync(seen);
            String outgoing=apply(value);
            if(outgoing!=null && !closed) {
                Value sent=channel.writeSync(value.epoch(),outgoing);
                synchronized(this) {if(automatic && !closed) {seen=sent;local=outgoing;}}
            }
            failures=0;
            delay=value.more() ? 5 : value.mode()==Mode.TWO_WAY ? 500 : 1000;
        } catch(IllegalStateException clipboardBusy) {
            delay=500;
        } catch(Exception e) {
            if(++failures>=4 || (e.getMessage()!=null && e.getMessage().startsWith("HTTP 403"))) {
                worker.shutdown();
                SwingUtilities.invokeLater(() -> {if(!closed) failed.accept("Koneksi clipboard terputus. Hubungkan kembali ke sesi.");});
                return;
            }
            delay=500L<<failures;
        }
        synchronized(this) {
            if(!closed) worker.schedule(this::poll,delay+ThreadLocalRandom.current().nextLong(120),TimeUnit.MILLISECONDS);
        }
    }
    @Override public synchronized void close() {closed=true;worker.shutdownNow();}
}
