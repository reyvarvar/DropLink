package droplink.ui;

import droplink.model.Transfer;
import droplink.network.*;
import droplink.network.NetworkUtils.Adapter;
import droplink.service.TransferManager;
import droplink.storage.LocalStorage;
import droplink.storage.LocalStorage.*;
import java.awt.*;
import java.awt.datatransfer.*;
import java.awt.event.*;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;

public final class MainFrame extends JFrame {
    private static final Color BG=new Color(0xf5f7fb), INK=new Color(0x1e293b), INDIGO=new Color(0x4f46e5);
    private final LocalStorage storage=new LocalStorage(Path.of(System.getProperty("user.home"),".droplink"));
    private final TransferManager manager=new TransferManager(storage);
    private Settings settings=storage.load();
    private LocalServer server;
    private final CardLayout cards=new CardLayout();
    private final JPanel pages=new JPanel(cards);
    private final JLabel status=new JLabel("Siap"), address=new JLabel(), code=new JLabel(), summary=new JLabel(), receive=new JLabel();
    private final JComboBox<Adapter> adapters=new JComboBox<>();
    private final JTextField device=new JTextField(settings.device(),20), folder=new JTextField(settings.folder().toString(),30);
    private final JSpinner port=number(settings.port(),1,65535), limit=number((int)Math.max(1,settings.limit()>>20),1,1048576),
        slots=number(settings.concurrent(),1,12);
    private final JCheckBox useCode=new JCheckBox("Wajibkan kode akses",settings.code()),
        uploads=new JCheckBox("Izinkan unggah dari perangkat lain",settings.uploads()), downloads=new JCheckBox("Izinkan unduhan",settings.downloads());
    private final JTextArea shared=new JTextArea(5,40), draft=new JTextArea(5,40);
    private final DefaultTableModel choices=table("Nama","Ukuran","Jenis","Status");
    private final JTable files=new JTable(choices);
    private List<TransferManager.Shared> items=List.of();
    private final DefaultTableModel records=table("Nama","Arah","Status","Ukuran","Waktu","Durasi","Rata-rata");
    private final JTable history=new JTable(records);
    private final DefaultTableModel received=table("Nama","Ukuran","Waktu");
    private final JTable incoming=new JTable(received);
    private final List<Entry> visible=new ArrayList<>(), arrivals=new ArrayList<>();
    private List<Entry> entries=List.of();
    private final JTextField search=new JTextField(15);
    private final JComboBox<String> direction=new JComboBox<>(new String[]{"Semua arah","Sent","Received"});
    private final JComboBox<String> state=new JComboBox<>(new String[]{"Semua status","Completed","Failed","Cancelled"});
    private final JPanel active=stack(), homeTransfers=stack(), incomingTransfers=stack();
    private final Map<UUID,TransferPanel> meters=new HashMap<>();
    private long revision=-1;
    private boolean reading;
    private final JButton start=button("Start Sharing",this::start),stop=button("Stop Sharing",this::stop);
    private final javax.swing.Timer timer=new javax.swing.Timer(400,e -> update());
    private String pageName="Home";

    public MainFrame() {
        super("DropLink — Instant Local File Transfer");
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setSize(1100,720); setLocationByPlatform(true);
        JPanel side=stack(); side.setBackground(INK);
        side.setBorder(BorderFactory.createEmptyBorder(24,14,24,14));
        JLabel logo=title("↗  DropLink",26); logo.setForeground(Color.WHITE); side.add(logo); side.add(Box.createVerticalStrut(30));
        for (String name : List.of("Home","Laptop lain","Send Files","Receive Files","Clipboard","History","Settings")) {
            JButton nav=button(name,() -> showPage(name)); nav.setMaximumSize(new Dimension(170,42));
            side.add(nav); side.add(Box.createVerticalStrut(7));
        }
        add(side,BorderLayout.WEST); add(pages);
        status.setBorder(BorderFactory.createEmptyBorder(8,18,8,18)); add(status,BorderLayout.SOUTH);
        networks(); home(); pages.add(new PeerPanel(manager,() -> settings.folder()),"Laptop lain"); send(); receive(); clipboardPage(); history(); settings();
        key("control O",this::choose); key("control L",this::copyLink);
        addWindowListener(new WindowAdapter(){public void windowClosing(WindowEvent e){
            if (stop()) {timer.stop(); dispose();}
        }});
        refreshFiles(); update(); timer.start();
    }
    private static JSpinner number(int value,int min,int max) { return new JSpinner(new SpinnerNumberModel(value,min,max,1)); }
    private static DefaultTableModel table(String... columns) {
        return new DefaultTableModel(columns,0) { public boolean isCellEditable(int r,int c){return false;} };
    }
    private static JPanel stack() {
        JPanel p=new JPanel(); p.setLayout(new BoxLayout(p,BoxLayout.Y_AXIS)); return p;
    }
    private static JLabel title(String s,int size) {
        JLabel l=new JLabel(s); l.setForeground(INK); l.setFont(l.getFont().deriveFont(Font.BOLD,(float)size)); return l;
    }
    private interface Action { void run() throws Exception; }
    private void perform(Action a) { try { a.run(); } catch(Exception e){ message(e.getMessage()); } }
    private void message(String msg) { status.setText(msg==null ? "Operasi gagal" : msg); }
    private JButton button(String name,Action action) {
        JButton b=new JButton(name); b.setFocusPainted(false); b.setBackground(Color.WHITE); b.setForeground(INDIGO);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)); b.setMargin(new Insets(8,12,8,12));
        b.addActionListener(e -> perform(action)); return b;
    }
    private void key(String key,Action a) {
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(key),key);
        getRootPane().getActionMap().put(key,new AbstractAction(){ public void actionPerformed(ActionEvent e){ perform(a); }});
    }
    private JPanel page(String name,String heading,String description) {
        JPanel p=stack(); p.setBackground(BG); p.setBorder(BorderFactory.createEmptyBorder(24,24,24,24));
        row(p,title(heading,30)); row(p,new JLabel(description)); p.add(Box.createVerticalStrut(15));
        JScrollPane scroll=new JScrollPane(p); scroll.setBorder(null); scroll.getVerticalScrollBar().setUnitIncrement(16);
        pages.add(scroll,name); return p;
    }
    private static void row(JPanel p,Component... components) {
        JPanel r=new JPanel(new FlowLayout(FlowLayout.LEFT,8,5)); r.setOpaque(false);
        for(Component c:components) r.add(c);
        r.setMaximumSize(new Dimension(Integer.MAX_VALUE,r.getPreferredSize().height)); p.add(r);
    }
    private void showPage(String name) { pageName=name; cards.show(pages,name); update(); }
    private void home() {
        JPanel p=page("Home","Transfer lokal","Hubungkan HP dan laptop ke Wi-Fi atau hotspot yang sama.");
        address.setFont(address.getFont().deriveFont(Font.BOLD,22f)); row(p,address); row(p,code);
        start.setBackground(INDIGO); start.setForeground(Color.WHITE);
        row(p,start,stop); row(p,button("Salin link",this::copyLink),button("Buka di browser",() -> Desktop.getDesktop().browse(URI.create(url()))));
        row(p,button("Send Files",() -> showPage("Send Files")),button("Receive Files",() -> showPage("Receive Files")));
        row(p,summary); row(p,new JLabel("Transfer aktif")); p.add(homeTransfers);
        row(p,button("Test Local Server",this::selfTest));
        row(p,new JLabel("Jika HP sulit terhubung, periksa IP, izin firewall Java dan isolasi klien Wi-Fi. Coba hotspot."));
        row(p,new JLabel("Gunakan jaringan tepercaya. Transfer memakai HTTP tanpa enkripsi."));
    }
    private void selfTest() throws Exception {
        URI uri=URI.create(url()+"/api/status");
        HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build()
            .sendAsync(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(5)).GET().build(),HttpResponse.BodyHandlers.ofString())
            .whenComplete((r,e) -> SwingUtilities.invokeLater(() -> message(e==null && r.statusCode()==200 ?
                "Tes HTTP lokal berhasil. Uji koneksi HP dengan membuka link." : "Tes HTTP lokal gagal.")));
    }
    private void networks() {
        perform(() -> {
            adapters.removeAllItems();
            for(Adapter a:NetworkUtils.adapters()) {
                adapters.addItem(a);
                if(a.ip().equals(settings.address())) adapters.setSelectedItem(a);
            }
            if(adapters.getItemCount()==0) message("Sambungkan Wi-Fi atau hotspot, lalu segarkan jaringan.");
        });
    }
    private String url() {
        if(server==null) throw new IllegalStateException("Mulai sesi sharing terlebih dahulu.");
        return server.url();
    }
    private void copy(String text) { Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text),null); message("Disalin."); }
    private void copyLink() { copy(url()); }
    private void start() throws IOException {
        if(server!=null) { message("Sesi sudah aktif."); return; }
        Adapter a=(Adapter)adapters.getSelectedItem();
        if(a==null) throw new IOException("Jaringan lokal belum tersedia.");
        Settings s=new Settings(settings.device(),a.ip(),settings.port(),settings.folder(),settings.code(),settings.uploads(),settings.downloads(),settings.limit(),settings.concurrent());
        server=new LocalServer(manager,s); update(); message("Sesi aktif di "+a.name());
    }
    private boolean stop() {
        if(server!=null && !manager.active().isEmpty() && !confirm("Hentikan sesi dan batalkan transfer aktif?")) return false;
        if(server!=null) { server.close(); server=null; shared.setText(""); draft.setText(""); update(); message("Sesi dihentikan."); }
        return true;
    }
    private boolean confirm(String msg) {return JOptionPane.showConfirmDialog(this,msg,"DropLink",JOptionPane.YES_NO_OPTION)==JOptionPane.YES_OPTION;}
    private void send() {
        JPanel p=page("Send Files","Send Files","Pilih file yang boleh diunduh oleh perangkat yang terhubung.");
        JButton drop=button("Tarik file ke sini atau klik untuk memilih",this::choose);
        drop.setPreferredSize(new Dimension(380,76)); row(p,drop);
        TransferHandler handler=new TransferHandler(){
            public boolean canImport(TransferSupport s){return s.isDataFlavorSupported(DataFlavor.javaFileListFlavor);}
            public boolean importData(TransferSupport s){
                if(!canImport(s)) return false;
                try {
                    List<?> list=(List<?>)s.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
                    addFiles(list.stream().filter(File.class::isInstance).map(File.class::cast).toList()); return true;
                } catch(Exception e){message(e.getMessage()); return false;}
            }
        };
        drop.setTransferHandler(handler); files.setTransferHandler(handler);
        row(p,button("Hapus pilihan",() -> {
            for(int i:files.getSelectedRows()) manager.remove(items.get(i).id()); refreshFiles();
        }),button("Kosongkan daftar",() -> {manager.clear();refreshFiles();}),button("Share Files",this::start),button("Salin link",this::copyLink));
        p.add(grid(files));
    }
    private JScrollPane grid(JTable t) {
        t.setRowHeight(32); t.setShowGrid(false); t.setFillsViewportHeight(true);
        t.setDefaultRenderer(Object.class,new javax.swing.table.DefaultTableCellRenderer(){
            protected void setValue(Object value){putClientProperty("html.disable",true);super.setValue(value);}
        });
        JScrollPane scroll=new JScrollPane(t); scroll.setPreferredSize(new Dimension(500,230)); return scroll;
    }
    private void choose() {
        JFileChooser picker=new JFileChooser(); picker.setMultiSelectionEnabled(true);
        if(picker.showOpenDialog(this)==JFileChooser.APPROVE_OPTION) {showPage("Send Files"); addFiles(Arrays.asList(picker.getSelectedFiles()));}
    }
    private void addFiles(List<File> list) {
        new SwingWorker<Void,Void>(){
            protected Void doInBackground() throws IOException { for(File f:list) manager.share(f.toPath()); return null; }
            protected void done(){refreshFiles(); perform(() -> {get();message("Daftar file diperbarui.");});}
        }.execute();
    }
    private void refreshFiles(){
        items=manager.files(); choices.setRowCount(0);
        for(var f:items) choices.addRow(new Object[]{f.name(),TransferPanel.size(f.size()),f.type(),server==null ? "Siap" : settings.downloads() ? "Dibagikan" : "Unduhan nonaktif"});
    }
    private void receive() {
        JPanel p=page("Receive Files","Receive Files","Izinkan unggah, lalu pilih file atau media dari halaman Kirim di HP.");
        row(p,receive); row(p,button("Pengaturan penerimaan",() -> showPage("Settings")),button("Buka folder",() -> {
            Files.createDirectories(settings.folder()); Desktop.getDesktop().open(settings.folder().toFile());
        }),button("Buka file",() -> open(incoming,arrivals,false)));
        p.add(incomingTransfers); p.add(grid(incoming)); row(p,button("Lihat transfer aktif",() -> showPage("Home")));
    }
    private void clipboardPage() {
        JPanel p=page("Clipboard","Clipboard bersama","Teks dibagikan ke perangkat dalam sesi berkode. Batas 64 KiB.");
        shared.setEditable(false); shared.setLineWrap(true); draft.setLineWrap(true);
        row(p,new JLabel("Teks terakhir dalam sesi")); p.add(new JScrollPane(shared));
        row(p,button("Salin ke laptop",() -> {requireClip();copy(shared.getText());}));
        row(p,new JLabel("Teks untuk dibagikan")); p.add(new JScrollPane(draft));
        row(p,button("Tempel dari laptop",() -> draft.setText((String)Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor))),
            button("Bagikan teks",() -> {requireClip();server.shareText(draft.getText());update();message("Teks dibagikan.");}));
    }
    private void requireClip() { if(server==null || !settings.code()) throw new IllegalStateException("Mulai sesi dengan kode akses untuk berbagi teks."); }
    private void history(){
        JPanel p=page("History","Riwayat transfer","Cari file dan lihat hasil transfer di desktop ini.");
        row(p,new JLabel("Cari"),search,direction,state,button("Cari",this::filter));
        search.addActionListener(e -> filter()); direction.addActionListener(e -> filter());state.addActionListener(e -> filter());
        p.add(grid(history)); row(p,button("Buka lokasi",() -> open(history,visible,true)),button("Hapus riwayat",() -> {
            if(confirm("Hapus semua riwayat transfer?")) {storage.clear();revision=-1;update();}
        }));
    }
    private void open(JTable t,List<Entry> list,boolean parent) throws IOException {
        int i=t.getSelectedRow();
        if(i<0 || list.get(i).path().isEmpty()) throw new IOException("Pilih file yang memiliki lokasi tersimpan.");
        Path path=Path.of(list.get(i).path());
        if(!Files.isRegularFile(path)) throw new IOException("File sudah dipindahkan atau dihapus.");
        Desktop.getDesktop().open((parent ? path.getParent() : path).toFile());
    }
    private void filter(){
        records.setRowCount(0); received.setRowCount(0);visible.clear();arrivals.clear();
        for(Entry e:entries){
            String date=DateTimeFormatter.ofPattern("dd MMM HH:mm").withZone(ZoneId.systemDefault()).format(e.time());
            if(e.direction().equals("Received") && e.status().equals("Completed")){
                arrivals.add(e); received.addRow(new Object[]{e.name(),TransferPanel.size(e.bytes()),date});
            }
            if(!e.name().toLowerCase(Locale.ROOT).contains(search.getText().toLowerCase(Locale.ROOT)) ||
                direction.getSelectedIndex()>0 && !e.direction().equals(direction.getSelectedItem()) ||
                state.getSelectedIndex()>0 && !e.status().equals(state.getSelectedItem())) continue;
            visible.add(e);records.addRow(new Object[]{e.name(),e.direction(),e.status(),TransferPanel.size(e.bytes()),date,e.millis()+" ms",TransferPanel.size(e.bytes()*1000.0/Math.max(1,e.millis()))+"/s"});
        }
    }
    private void settings(){
        JPanel p=page("Settings","Settings","Hentikan sesi untuk mengubah pengaturan koneksi dan izin.");
        row(p,new JLabel("Nama perangkat"),device); row(p,new JLabel("Jaringan"),adapters,button("Refresh Network",this::networks));
        row(p,new JLabel("Port pilihan"),port); row(p,new JLabel("Folder penerimaan"),folder,button("Pilih folder",() -> {
            JFileChooser fc=new JFileChooser();fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            if(fc.showOpenDialog(this)==JFileChooser.APPROVE_OPTION) folder.setText(fc.getSelectedFile().getPath());
        }));
        row(p,useCode);row(p,uploads,downloads);
        row(p,new JLabel("Batas file (MiB)"),limit,new JLabel("Transfer bersamaan"),slots);
        row(p,button("Simpan pengaturan",() -> {
            if(server!=null) throw new IOException("Hentikan sesi sebelum menyimpan.");
            if(!useCode.isSelected() && !confirm("Tanpa kode akses, perangkat lain di jaringan dapat menggunakan izin sesi. Lanjutkan?"))return;
            Adapter a=(Adapter)adapters.getSelectedItem();
            Settings next=new Settings(device.getText().trim(),a==null ? "" : a.ip(),(int)port.getValue(),Path.of(folder.getText()),
                useCode.isSelected(),uploads.isSelected(),downloads.isSelected(),((long)(int)limit.getValue())<<20,(int)slots.getValue());
            if(next.uploads()) Files.createDirectories(next.folder());
            storage.save(next);settings=next;update();message("Pengaturan tersimpan.");
        }));
    }
    private void update(){
        boolean live=server!=null;
        if(start.isEnabled()==live){start.setEnabled(!live);stop.setEnabled(live);refreshFiles();}
        stop.setEnabled(live);
        address.setText(live ? server.url() : "Siap memulai sesi");
        code.setText(live ? settings.code() ? "Kode akses   "+server.code() : "Akses terbuka pada jaringan ini" : "Tekan Start Sharing untuk mendapatkan link dan kode.");
        summary.setText(settings.device()+"   ·   "+manager.files().size()+" file dipilih   ·   "+manager.active().size()+" transfer aktif");
        receive.setText((settings.uploads() ? "Unggah diizinkan" : "Unggah nonaktif")+"   ·   "+settings.folder()+(live ? "   ·   "+server.url() : ""));
        if(pageName.equals("Clipboard") && live && !shared.getText().equals(server.clipboard())) shared.setText(server.clipboard());
        boolean receiving=pageName.equals("Receive Files");
        JPanel container=receiving ? incomingTransfers : homeTransfers;
        if(active.getParent()!=container) {container.add(active);container.revalidate();}
        var transfers=manager.active();Set<UUID> ids=new HashSet<>();
        for(Transfer t:transfers){
            if(receiving && !t.direction().equals("Received")) continue;
            ids.add(t.id);TransferPanel meter=meters.computeIfAbsent(t.id,id -> {TransferPanel m=new TransferPanel(t);active.add(m);return m;});meter.update(t);
        }
        meters.entrySet().removeIf(e -> {if(ids.contains(e.getKey())) return false; active.remove(e.getValue());return true;});
        active.revalidate();active.repaint();
        long latest=manager.revision();
        if(!reading && revision!=latest){
            reading=true;
            new SwingWorker<List<Entry>,Void>(){
                protected List<Entry> doInBackground() throws IOException {return storage.history();}
                protected void done(){
                    reading=false;revision=latest;
                    perform(() -> {entries=get();filter();if(!manager.warning().isEmpty()) message(manager.warning());});
                }
            }.execute();
        }
    }
}
