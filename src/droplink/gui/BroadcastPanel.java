package droplink.gui;

import droplink.jaringan.BroadcastHistory;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import javax.swing.*;

final class BroadcastPanel extends JPanel {
    private static final DateTimeFormatter TIME=DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());
    private final JComboBox<String> previews=new JComboBox<>();
    private List<BroadcastHistory.Entry> entries=List.of();
    BroadcastPanel(Runnable clear) {
        super(new FlowLayout(FlowLayout.LEFT));
        setOpaque(false);
        add(new JLabel("Riwayat broadcast"));
        previews.setPrototypeDisplayValue("00:00:00   Teks broadcast terakhir dalam sesi");
        previews.setRenderer(new DefaultListCellRenderer(){
            @Override public Component getListCellRendererComponent(JList<?> l,Object v,int i,boolean sel,boolean focus){
                putClientProperty("html.disable",true);return super.getListCellRendererComponent(l,v,i,sel,focus);
            }
        });
        add(previews);
        JButton copy=new JButton("Salin pilihan"),erase=new JButton("Hapus riwayat lokal");
        copy.addActionListener(e -> {
            int i=previews.getSelectedIndex();
            if(i>=0) try {Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(entries.get(i).text()),null);}
            catch(IllegalStateException busy){Toolkit.getDefaultToolkit().beep();}
        });
        erase.addActionListener(e -> {clear.run();showEntries(List.of());});
        add(copy);add(erase);
    }
    void showEntries(List<BroadcastHistory.Entry> next) {
        if(entries.equals(next)) return;
        entries=next;previews.removeAllItems();
        for(var entry:entries) {
            String text=entry.text().replace('\n',' ').replace('\r',' ');
            previews.addItem(TIME.format(entry.time())+"   "+text.substring(0,Math.min(48,text.length())));
        }
    }
}
