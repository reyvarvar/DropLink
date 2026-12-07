package droplink.gui;

import droplink.jaringan.*;
import droplink.jaringan.ClipboardChannel.Mode;
import java.awt.Toolkit;
import java.io.IOException;
import java.util.function.Consumer;

// Satu clipboard sistem hanya boleh tersambung otomatis ke satu sesi.
final class ClipboardMode {
    private ClipboardSync hostWorker,peerWorker;
    private LocalServer host;
    private boolean automaticPeer;

    void startHost(LocalServer server,Mode mode,Consumer<String> failure) throws IOException {
        stopHost();
        if(mode==Mode.DISABLED) return;
        if(automaticPeer) throw new IOException("Matikan sinkronisasi pada sesi laptop lain terlebih dahulu.");
        host=server;
        try {
            host.setMode(mode);
            hostWorker=new ClipboardSync(Toolkit.getDefaultToolkit().getSystemClipboard(),server,failure);
        } catch(IOException | RuntimeException e) {stopHost();throw e;}
    }
    void stopHost() {
        if(hostWorker!=null) hostWorker.close();
        if(host!=null) host.disableSync();
        hostWorker=null;host=null;
    }
    void watch(DesktopClient client,Consumer<ClipboardChannel.Value> received,Consumer<String> failure) throws IOException {
        stopPeer();
        peerWorker=new ClipboardSync(Toolkit.getDefaultToolkit().getSystemClipboard(),client,false,received,failure);
    }
    void automatic(boolean enabled) throws IOException {
        if(enabled && host!=null) throw new IOException("Matikan sinkronisasi host di laptop ini terlebih dahulu.");
        if(peerWorker!=null) peerWorker.setAutomatic(enabled);
        automaticPeer=enabled && peerWorker!=null;
    }
    void stopPeer() {
        if(peerWorker!=null) peerWorker.close();
        peerWorker=null;automaticPeer=false;
    }
    void close() {stopPeer();stopHost();}
}
