package droplink.gui;

import droplink.model.RiwayatPesan;

import droplink.koneksi.*;
import droplink.koneksi.ClientLaptop.Item;
import droplink.koneksi.ClientLaptop.Session;
import droplink.model.DaftarTransfer;
import java.awt.*;
import java.awt.datatransfer.*;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.*;

final class PanelPerangkat extends JPanel {
    private final CardLayout featureLayout=new CardLayout();
    private final JPanel features=new JPanel(featureLayout);
    private final JTextField link=new JTextField(27);
    private final JPasswordField code=new JPasswordField(7);
    private final JButton connect=new JButton("Hubungkan"), disconnect=new JButton("Putuskan");
    private final JButton refresh=new JButton("Segarkan daftar"), upload=new JButton("Kirim file…");
    private final JButton download=new JButton("Ambil file"), sendText=new JButton("Kirim teks salinan");
    private final JButton copyText=new JButton("Salin teks dari sesi");
    private final JLabel status=new JLabel("Masukkan alamat dan kode sesi dari laptop host.");
    private final JList<Item> files=new JList<>();
    private final Supplier<Path> folder;
    private final DaftarTransfer manager;
    private ClientLaptop client;
    private Session session;
    private boolean busy;
    private final JCheckBox peerSync=new JCheckBox("Otomatis salin teks sesi ke clipboard");
    private final JLabel modeLabel=new JLabel("Clipboard: belum terhubung");
    private final JTextArea latest=new JTextArea(2,42);
    private final RiwayatPesan history=new RiwayatPesan();
    private final PanelRiwayat previews=new PanelRiwayat(history::clear);
    private DataClipboard.Value last;
    private final ModeClipboard clipboardMode;
    private final JButton copyLatest=new JButton("Salin teks terakhir");

    PanelPerangkat(DaftarTransfer manager,Supplier<Path> folder,ModeClipboard clipboardMode) {
        super(new BorderLayout(8,8));
        this.manager=manager;
        this.folder=folder;
        this.clipboardMode=clipboardMode;
        peerSync.addActionListener(e -> {
            try {clipboardMode.automatic(peerSync.isSelected());}
            catch(Exception ex){peerSync.setSelected(false);status.setText(ex.getMessage());}
        });
        latest.setEditable(false);latest.setLineWrap(true);
        copyLatest.addActionListener(e -> {
            try {Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(latest.getText()),null);}
            catch(IllegalStateException ex){status.setText("Clipboard perangkat sedang dipakai.");}
        });
        setBorder(BorderFactory.createEmptyBorder(24,24,24,24));
        status.putClientProperty("html.disable",true);
        JLabel title=new JLabel("Hubungkan ke laptop");
        title.setFont(title.getFont().deriveFont(Font.BOLD,28f));
        JPanel top=new JPanel(new GridLayout(0,1));
        top.add(line(title));
        top.add(line(new JLabel("Alamat host"),link));
        top.add(line(new JLabel("Kode sesi"),code,connect,disconnect));
        top.add(line(status));

        add(top,BorderLayout.NORTH);
        files.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        files.setCellRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list,Object value,int index,boolean selected,boolean focus) {
                putClientProperty("html.disable",true);
                return super.getListCellRendererComponent(list,value,index,selected,focus);
            }
        });
        JPanel filePanel=new JPanel(new BorderLayout());
        filePanel.add(line(new JLabel("File dari host"),refresh),BorderLayout.NORTH);
        filePanel.add(new JScrollPane(files));filePanel.add(line(download,upload),BorderLayout.SOUTH);
        JPanel clipPanel=new JPanel();clipPanel.setLayout(new BoxLayout(clipPanel,BoxLayout.Y_AXIS));
        clipPanel.add(line(modeLabel,peerSync));
        clipPanel.add(new JScrollPane(latest));clipPanel.add(line(copyLatest,sendText,copyText));clipPanel.add(previews);
        features.add(filePanel,"Kirim");features.add(clipPanel,"Clipboard");add(features);
        connect.addActionListener(e -> connect());
        code.addActionListener(e -> connect.doClick());
        disconnect.addActionListener(e -> {
            resetClipboard();
            work("Memutuskan sesi…",() -> {
            try { client.disconnect(); return "Sesi diputuskan."; }
            catch(IOException ex) {return "Koneksi lokal ditutup. Host tidak merespons.";}
        },message -> {client=null; session=null; files.setListData(new Item[0]);status.setText(message);});
        });
        refresh.addActionListener(e -> work("Mengambil daftar…",client::refresh,this::display));
        files.addListSelectionListener(e -> controls());
        upload.addActionListener(e -> chooseUpload());
        download.addActionListener(e -> {
            Item item=files.getSelectedValue();
            Path destination=folder.get();
            work("Mengambil "+item.name(),() -> client.download(item,destination,manager),p -> status.setText("Tersimpan di "+p));
        });
        sendText.addActionListener(e -> sendClipboard());
        copyText.addActionListener(e -> work("Mengambil teks…",client::clipboard,text -> {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text),null);
            status.setText("Teks sesi disalin ke laptop ini.");
        }));
        controls();
    }

    void showFeature(String feature) {featureLayout.show(features,feature);}

    private static JPanel line(Component... parts) {
        JPanel p=new JPanel(new FlowLayout(FlowLayout.LEFT));
        for(Component part:parts) p.add(part);
        return p;
    }

    private void connect() {
        ClientLaptop next;
        try { next=new ClientLaptop(link.getText()); }
        catch(IllegalArgumentException ex) {status.setText("Masukkan alamat HTTP dari laptop host.");return;}
        String access=new String(code.getPassword());
        code.setText("");
        work("Menghubungkan…",() -> next.connect(access),s -> {
            client=next;display(s);
            try {clipboardMode.watch(next,this::received,error -> {
                resetClipboard();status.setText(error);controls();
            });} catch(IOException ex){status.setText(ex.getMessage());}
        });
    }

    private void received(DataClipboard.Value value) {
        if(last!=null && !last.epoch().equals(value.epoch())) {
            peerSync.setSelected(false);
            try {clipboardMode.automatic(false);} catch(IOException ignored) {}
        }
        last=value;
        modeLabel.setText("Mode host: "+value.mode());
        latest.setText(value.text());
        if(value.mode()==DataClipboard.Mode.BROADCAST && value.revision()>0) {
            history.add(value.text());previews.showEntries(history.entries());
        }
        controls();
    }
    private void resetClipboard() {
        clipboardMode.stopPeer();last=null;peerSync.setSelected(false);latest.setText("");
        history.clear();previews.showEntries(history.entries());modeLabel.setText("Clipboard terputus");
    }
    private void display(Session s) {
        session=s;
        files.setListData(s.files().toArray(Item[]::new));
        status.setText("Terhubung ke "+s.device()+" · "+s.files().size()+" file tersedia");
    }

    private void controls() {
        boolean live=session!=null && !busy;
        boolean idle=session==null && !busy;
        link.setEnabled(idle);code.setEnabled(idle);connect.setEnabled(idle);
        refresh.setEnabled(live);disconnect.setEnabled(live);
        upload.setEnabled(live && session.uploads());
        download.setEnabled(live && files.getSelectedValue()!=null);
        boolean broadcast=last!=null && last.mode()==DataClipboard.Mode.BROADCAST;
        sendText.setEnabled(live && session.clipboard() && !broadcast);
        copyText.setEnabled(live && session.clipboard());
        copyLatest.setEnabled(last!=null && last.revision()>0);
        peerSync.setEnabled(last!=null && last.mode()!=DataClipboard.Mode.DISABLED);
        peerSync.setText(broadcast ? "Otomatis salin broadcast" : "Sinkronkan clipboard dua arah");
        copyLatest.setVisible(broadcast);
        copyText.setVisible(!broadcast);sendText.setVisible(!broadcast);
        previews.setVisible(broadcast || !history.entries().isEmpty());
    }

    private void chooseUpload() {
        JFileChooser fc=new JFileChooser();
        fc.setMultiSelectionEnabled(true);
        if(fc.showOpenDialog(this)!=JFileChooser.APPROVE_OPTION) return;
        File[] selected=fc.getSelectedFiles();
        work("Mengirim "+selected.length+" file…",() -> {
            int done=0;
            for(File f:selected) {
                try {client.upload(f.toPath());done++;}
                catch(IOException e){throw new IOException(done+" file terkirim. "+f.getName()+" gagal: "+e.getMessage(),e);}
            }
            return done;
        },count -> status.setText(count+" file tersimpan di host."));
    }

    private void sendClipboard() {
        try {
            String text=(String)Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
            work("Mengirim teks…",() -> {client.shareText(text);return "Teks dibagikan ke sesi.";},status::setText);
        } catch(Exception ex) {status.setText("Salin teks di laptop ini terlebih dahulu.");}
    }

    private <T> void work(String message,Callable<T> task,Consumer<T> success) {
        busy=true;controls();status.setText(message);
        new SwingWorker<T,Void>() {
            protected T doInBackground() throws Exception {return task.call();}
            protected void done() {
                try {success.accept(get());}
                catch(ExecutionException ex) {status.setText("Gagal · "+ex.getCause().getMessage());}
                catch(InterruptedException ex) {Thread.currentThread().interrupt();}
                catch(RuntimeException ex) {status.setText("Gagal · "+ex.getMessage());}
                finally {busy=false;controls();}
            }
        }.execute();
    }
}
