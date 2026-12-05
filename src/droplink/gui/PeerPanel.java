package droplink.gui;

import droplink.jaringan.DesktopClient;
import droplink.jaringan.DesktopClient.Item;
import droplink.jaringan.DesktopClient.Session;
import droplink.koleksi.TransferManager;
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

final class PeerPanel extends JPanel {
    private final JTextField link=new JTextField(27);
    private final JPasswordField code=new JPasswordField(7);
    private final JButton connect=new JButton("Hubungkan"), disconnect=new JButton("Putuskan");
    private final JButton refresh=new JButton("Segarkan daftar"), upload=new JButton("Kirim file…");
    private final JButton download=new JButton("Ambil file"), sendText=new JButton("Kirim teks salinan");
    private final JButton copyText=new JButton("Salin teks dari sesi");
    private final JLabel status=new JLabel("Mulai Start Sharing di laptop host, lalu masukkan alamat dan kodenya.");
    private final JList<Item> files=new JList<>();
    private final Supplier<Path> folder;
    private final TransferManager manager;
    private DesktopClient client;
    private Session session;
    private boolean busy;
    private final JCheckBox peerSync;

    PeerPanel(TransferManager manager,Supplier<Path> folder,ClipboardMode clipboardMode) {
        super(new BorderLayout(8,8));
        this.manager=manager;
        this.folder=folder;
        peerSync=clipboardMode.toggle(() -> client,status::setText);
        setBorder(BorderFactory.createEmptyBorder(24,24,24,24));
        status.putClientProperty("html.disable",true);
        JLabel title=new JLabel("Hubungkan ke laptop");
        title.setFont(title.getFont().deriveFont(Font.BOLD,28f));
        JPanel top=new JPanel(new GridLayout(0,1));
        top.add(line(title));
        top.add(line(new JLabel("Alamat host"),link));
        top.add(line(new JLabel("Kode sesi"),code,connect,disconnect));
        top.add(line(status));
        top.add(line(new JLabel("File dari host"),refresh));
        add(top,BorderLayout.NORTH);
        files.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        files.setCellRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list,Object value,int index,boolean selected,boolean focus) {
                putClientProperty("html.disable",true);
                return super.getListCellRendererComponent(list,value,index,selected,focus);
            }
        });
        add(new JScrollPane(files));
        JPanel actions=new JPanel(new GridLayout(0,1));
        actions.add(line(download,upload));
        actions.add(line(sendText,copyText));
        actions.add(line(peerSync));
        add(actions,BorderLayout.SOUTH);
        connect.addActionListener(e -> connect());
        code.addActionListener(e -> connect.doClick());
        disconnect.addActionListener(e -> {
            clipboardMode.stop(peerSync);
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

    private static JPanel line(Component... parts) {
        JPanel p=new JPanel(new FlowLayout(FlowLayout.LEFT));
        for(Component part:parts) p.add(part);
        return p;
    }

    private void connect() {
        DesktopClient next;
        try { next=new DesktopClient(link.getText()); }
        catch(IllegalArgumentException ex) {status.setText("Masukkan alamat HTTP dari laptop host.");return;}
        String access=new String(code.getPassword());
        code.setText("");
        work("Menghubungkan…",() -> next.connect(access),s -> {client=next;display(s);});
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
        sendText.setEnabled(live && session.clipboard());
        copyText.setEnabled(sendText.isEnabled());
        peerSync.setEnabled(peerSync.isSelected() || (live && session.clipboard()));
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
