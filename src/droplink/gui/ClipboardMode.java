package droplink.gui;

import droplink.jaringan.ClipboardChannel;
import droplink.jaringan.LocalServer;
import java.awt.Toolkit;
import java.io.IOException;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.JCheckBox;

/** Only one session can monitor the system clipboard in this window. Accessed on the EDT. */
final class ClipboardMode {
    private ClipboardSync sync;
    private JCheckBox owner;
    private LocalServer host;

    JCheckBox toggle(Supplier<ClipboardChannel> session,Consumer<String> notice) {
        JCheckBox box=new JCheckBox("Sinkronkan teks yang saya salin selama sesi ini");
        box.setOpaque(false);
        box.addActionListener(e -> {
            if(!box.isSelected()) {stop(box);return;}
            if(owner!=null) {
                box.setSelected(false);
                notice.accept("Matikan sinkronisasi pada sesi laptop lain terlebih dahulu.");
                return;
            }
            ClipboardChannel channel=session.get();
            owner=box;
            try {
                if(channel instanceof LocalServer server) {
                    host=server;
                    server.enableSync();
                }
                sync=new ClipboardSync(Toolkit.getDefaultToolkit().getSystemClipboard(),channel,error -> {
                    stop(box);notice.accept(error);
                });
            } catch(IOException | RuntimeException ex) {
                stop(box);notice.accept("Clipboard belum tersedia. "+ex.getMessage());
            }
        });
        return box;
    }

    void stop(JCheckBox box) {if(owner==box) close();}
    void close() {
        if(sync!=null) sync.close();
        if(host!=null) host.disableSync();
        if(owner!=null) owner.setSelected(false);
        sync=null;host=null;owner=null;
    }
}
