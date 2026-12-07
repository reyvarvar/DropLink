package droplink.gui;

import droplink.model.Transfer;
import java.awt.*;
import javax.swing.*;

final class PanelTransfer extends JPanel {
    private final JLabel text = new JLabel();
    private final JProgressBar progress = new JProgressBar();
    PanelTransfer(Transfer t) {
        super(new BorderLayout(8,4));
        setOpaque(false);
        add(text,BorderLayout.NORTH);
        add(progress);
        JButton cancel = new JButton("Batalkan");
        cancel.addActionListener(e -> { cancel.setEnabled(false); new SwingWorker<Void,Void>() {
            protected Void doInBackground() { t.cancel(); return null; }
        }.execute(); });
        add(cancel,BorderLayout.EAST);
        update(t);
    }
    static String size(double n) {
        if (n<1024) return String.format("%.0f B",n);
        if (n<1048576) return String.format("%.1f KiB",n/1024);
        return String.format("%.1f MiB",n/1048576);
    }
    void update(Transfer t) {
        double speed = t.speed();
        String eta = speed>0 && t.total>=0 ? " · "+(long)Math.ceil(Math.max(0,t.total-t.bytes())/speed)+" dtk tersisa" : "";
        text.putClientProperty("html.disable",true);
        text.setText(t.name+" · "+t.direction()+" · "+size(t.bytes())+" / "+(t.total<0 ? "?" : size(t.total))+" · "+size(speed)+"/s"+eta);
        progress.setIndeterminate(t.total<0);
        progress.setValue(t.total<=0 ? 0 : (int)(100.0*t.bytes()/t.total));
    }
}
