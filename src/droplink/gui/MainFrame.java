package droplink.gui;

import droplink.pbo.Transfer;
import droplink.jaringan.*;
import droplink.jaringan.NetworkUtils.Adapter;
import droplink.koleksi.TransferManager;
import droplink.io.LocalStorage;
import droplink.io.LocalStorage.*;
import java.awt.*;
import java.awt.datatransfer.*;
import java.awt.event.*;
import java.io.*;
import java.net.*;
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
    private final Map<String,JButton> navigation=new LinkedHashMap<>();
    private final List<ConnectionCard> connectionCards=new ArrayList<>();
    private final JLabel fileCount=title("File yang dibagikan",17);
    private final JLabel sendResult=new JLabel();
    private String shownResult="";
    private final CardLayout cards=new CardLayout();
    private final JPanel pages=new JPanel(cards);
    private final JLabel status=new JLabel("Siap"), summary=new JLabel(), receive=new JLabel();
    private final JLabel diagnostic=new JLabel("Mulai sesi untuk menguji alamat laptop.");
    private final ClipboardMode clipboardMode=new ClipboardMode();
    private final PeerPanel peer=new PeerPanel(manager,() -> settings.folder(),clipboardMode);
    private final JPanel roleBar=new JPanel(new FlowLayout(FlowLayout.LEFT,8,4));
    private final JToggleButton hostRole=new JToggleButton("Jadi host",true);
    private final JToggleButton guestRole=new JToggleButton("Gabung ke laptop lain");
    private String currentFeature="Kirim";
    private final JComboBox<ClipboardChannel.Mode> hostSync=new JComboBox<>(ClipboardChannel.Mode.values());
    private final JLabel online=new JLabel(), modeHelp=new JLabel();
    private final BroadcastPanel broadcasts=new BroadcastPanel(() -> {if(server!=null) server.history.clear();});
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
    private boolean previouslyLive;
    private final javax.swing.Timer timer=new javax.swing.Timer(400,e -> update());
    private String pageName="Kirim";
    private final JPanel fileDetails=stack();
    private JButton pickFiles;
    private JPanel pickArea;
    private final JButton acceptFiles=button("Terima kiriman dari HP",() -> {
        if(server==null) start();
        server.allowUploads();update();
    });
    private long sessionGeneration;

    public MainFrame() {
        super("DropLink — Local File Transfer & Clipboard Sharing");
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setSize(1100,720); setLocationByPlatform(true);
        JPanel bar=new JPanel(new BorderLayout());bar.setBackground(INK);
        bar.setBorder(BorderFactory.createEmptyBorder(12,24,12,24));
        JLabel logo=title("DropLink",23); logo.setIcon(StudioStyle.logo());logo.setIconTextGap(10);logo.setForeground(Color.WHITE);
        bar.add(logo,BorderLayout.WEST);
        JPanel tabs=new JPanel(new FlowLayout(FlowLayout.RIGHT,6,0));tabs.setOpaque(false);
        for(String name:List.of("Kirim","Clipboard")){
            JButton tab=button(name.equals("Kirim") ? "File Transfer" : "Clipboard Sharing",() -> showPage(name));navigation.put(name,tab);tabs.add(tab);
        }
        JPopupMenu menu=new JPopupMenu();
        for(String name:List.of("Laptop lain","Riwayat","Pengaturan","Status jaringan")){
            JMenuItem item=new JMenuItem(name);item.addActionListener(e -> {
                if(name.equals("Laptop lain")) {guestRole.setSelected(true);showPage(currentFeature);}
                else showPage(name);
            });menu.add(item);
        }
        JButton more=StudioStyle.button("Lainnya");
        more.addActionListener(e -> menu.show(more,0,more.getHeight()));
        navigation.put("Lainnya",more);tabs.add(more);bar.add(tabs,BorderLayout.EAST);
        ButtonGroup roles=new ButtonGroup();roles.add(hostRole);roles.add(guestRole);
        roleBar.setBorder(BorderFactory.createEmptyBorder(2,20,2,20));
        roleBar.add(hostRole);roleBar.add(guestRole);
        hostRole.addActionListener(e -> showPage(currentFeature));
        guestRole.addActionListener(e -> showPage(currentFeature));
        JPanel header=new JPanel(new BorderLayout());
        header.add(bar,BorderLayout.NORTH);header.add(roleBar,BorderLayout.SOUTH);
        add(header,BorderLayout.NORTH);add(pages);
        status.putClientProperty("html.disable",true); status.setOpaque(true); status.setBackground(Color.WHITE);
        status.setForeground(StudioStyle.MUTED);status.setBorder(BorderFactory.createEmptyBorder(8,18,8,18)); add(status,BorderLayout.SOUTH);
        perform(this::networks); home(); pages.add(peer,"Laptop lain"); send(); receive(); clipboardPage(); history(); settings();
        key("control O",this::choose); key("control L",this::copyLink);
        addWindowListener(new WindowAdapter(){public void windowClosing(WindowEvent e){
            if (stop()) {clipboardMode.close();timer.stop(); dispose();}
        }});
        refreshFiles(); showPage("Kirim"); timer.start();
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
        JButton b=StudioStyle.button(name);
        b.addActionListener(e -> perform(action)); return b;
    }
    private void key(String key,Action a) {
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(key),key);
        getRootPane().getActionMap().put(key,new AbstractAction(){ public void actionPerformed(ActionEvent e){ perform(a); }});
    }
    private JPanel page(String name,String heading,String description) {
        JPanel p=new JPanel(){
            @Override protected void addImpl(Component c,Object constraints,int index) {
                if(c instanceof JComponent jc) jc.setAlignmentX(LEFT_ALIGNMENT);
                super.addImpl(c,constraints,index);
            }
        };
        p.setLayout(new BoxLayout(p,BoxLayout.Y_AXIS));p.setBackground(BG); p.setBorder(BorderFactory.createEmptyBorder(24,24,24,24));
        row(p,title(heading,30)); row(p,new JLabel(description)); p.add(Box.createVerticalStrut(15));
        JScrollPane scroll=new JScrollPane(p); scroll.setBorder(null); scroll.getVerticalScrollBar().setUnitIncrement(16);
        pages.add(scroll,name); return p;
    }
    private static void row(JPanel p,Component... components) {
        JPanel r=new JPanel(new FlowLayout(FlowLayout.LEFT,8,5)); r.setOpaque(false);
        for(Component c:components) r.add(c);
        r.setMaximumSize(new Dimension(Integer.MAX_VALUE,r.getPreferredSize().height)); p.add(r);
    }
    private void showPage(String name) {
        String feature=name.equals("Terima") ? "Kirim" : name;
        boolean featurePage=feature.equals("Kirim") || feature.equals("Clipboard");
        roleBar.setVisible(featurePage);
        if(featurePage) currentFeature=feature;
        pageName=name;
        if(featurePage && guestRole.isSelected()) {
            peer.showFeature(feature);
            pageName="Laptop lain";
        }
        cards.show(pages,pageName);
        navigation.forEach((key,b) -> {
            boolean selected=key.equals(featurePage ? feature : "Lainnya");
            b.setBackground(selected ? new Color(0x384866) : INK);
            b.setForeground(selected ? Color.WHITE : new Color(0xcbd5e1));
        });
        update();
    }
    private final class ConnectionCard extends JPanel {
        final JLabel indicator=title("",15), link=title("",21), details=new JLabel(), step=new JLabel(), qr=new JLabel();
        final boolean forSend;
        final JButton toggle=button("Mulai sesi",() -> {if(server==null) start(); else stop();});
        final JButton copy=button("Salin alamat",MainFrame.this::copyLink);
        String encoded="";
        ConnectionCard(boolean forSend) {
            super(new BorderLayout(16,0));this.forSend=forSend;setBackground(Color.WHITE);
            setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(StudioStyle.BORDER),
                BorderFactory.createEmptyBorder(12,16,12,16)));
            JPanel content=stack();content.setOpaque(false);
            JPanel head=new JPanel(new BorderLayout(12,0));head.setOpaque(false);
            head.add(indicator,BorderLayout.WEST);head.add(details,BorderLayout.CENTER);content.add(head);
            content.add(Box.createVerticalStrut(6));content.add(link);content.add(Box.createVerticalStrut(4));content.add(step);
            JPanel buttons=new JPanel(new FlowLayout(FlowLayout.LEFT,4,0));buttons.setOpaque(false);
            buttons.add(toggle);buttons.add(copy);content.add(Box.createVerticalStrut(9));content.add(buttons);
            for(Component c:content.getComponents()) if(c instanceof JComponent jc) jc.setAlignmentX(LEFT_ALIGNMENT);
            add(content);add(qr,BorderLayout.EAST);
            setMaximumSize(new Dimension(Integer.MAX_VALUE,165));
        }
        void refresh() {
            boolean live=server!=null;
            setVisible(forSend ? live || !items.isEmpty() : !pageName.equals("Terima") || live && server.uploadsAllowed());
            if(!isVisible()) return;
            indicator.setText(live ? server.browserStatus() : "Sesi belum dimulai");
            indicator.setForeground(live ? new Color(0x087459) : StudioStyle.MUTED);
            details.setText(live && settings.code() ? "Kode akses   "+server.code() : "");
            link.setText(live ? (forSend ? "Pindai QR dengan kamera HP" : server.url()) : "Hubungkan perangkat");
            step.setText(live ? (forSend ? "Buka tautan, lalu tekan Unduh. Alamat manual: "+server.url() : "Buka alamat ini atau pindai QR dengan perangkat lain.") :
                "Sambungkan ke Wi-Fi yang sama, lalu mulai sesi untuk menampilkan QR.");
            toggle.setText(live ? "Selesai berbagi" : forSend ? "Coba sambungkan lagi" : "Mulai sesi");
            toggle.setBackground(live ? Color.WHITE : StudioStyle.PURPLE);
            toggle.setForeground(live ? INK : Color.WHITE);
            copy.setVisible(live);
            String next=live ? server.url() : "";
            if(!encoded.equals(next)) {
                encoded=next;qr.setIcon(live ? ConnectionQr.icon(next) : null);
                qr.getAccessibleContext().setAccessibleName("QR alamat sesi");
            }
        }
    }
    private void addConnectionCard(JPanel p,boolean forSend) {
        ConnectionCard card=new ConnectionCard(forSend);connectionCards.add(card);p.add(card);
        p.add(Box.createVerticalStrut(12));
    }
    private void home() {
        JPanel p=page("Status jaringan","Status jaringan","Periksa sesi dan jaringan yang digunakan perangkat.");
        addConnectionCard(p,false);
        row(p,button("Buka di browser laptop",() -> Desktop.getDesktop().browse(URI.create(url()))));
        row(p,summary); row(p,new JLabel("Transfer aktif")); p.add(homeTransfers);
        row(p,button("Test Local Server",this::selfTest));row(p,diagnostic);
        row(p,new JLabel("Jika HP sulit terhubung, periksa IP, izin firewall Java dan isolasi klien Wi-Fi. Coba hotspot."));
        row(p,new JLabel("Gunakan jaringan tepercaya. Transfer memakai HTTP tanpa enkripsi."));
    }
    private void selfTest() throws IOException {
        if(server==null) throw new IOException("Mulai sesi terlebih dahulu.");
        LocalServer target=server;
        diagnostic.setText("Menguji "+target.url()+" dari laptop…");
        new SwingWorker<String,Void>(){
            protected String doInBackground() {
                try { return target.testConnection(); }
                catch(IOException e) { return e.getMessage(); }
            }
            protected void done() {
                if(server==target) perform(() -> {String result=get();diagnostic.setText(result);message(result);});
            }
        }.execute();
    }
    private void networks() throws SocketException {
        Adapter previous=(Adapter)adapters.getSelectedItem();
        List<Adapter> current=NetworkUtils.adapters();
        String preferred=previous==null ? settings.address() : previous.ip();
        Adapter selected=NetworkUtils.select(current,preferred,previous==null ? "" : previous.name());
        adapters.removeAllItems();
        for(Adapter adapter:current) adapters.addItem(adapter);
        adapters.setSelectedItem(selected);
        if(selected==null) message("Sambungkan Wi-Fi atau hotspot, lalu segarkan jaringan.");
    }
    private String url() {
        if(server==null) throw new IllegalStateException("Mulai sesi sharing terlebih dahulu.");
        return server.url();
    }
    private void copy(String text) { Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text),null); message("Disalin."); }
    private void copyLink() { copy(url()); }
    private void start() throws IOException {
        if(server!=null) { message("Sesi sudah aktif."); return; }
        networks();
        Adapter a=(Adapter)adapters.getSelectedItem();
        if(a==null) throw new IOException("Jaringan lokal belum tersedia.");
        Settings s=new Settings(settings.device(),a.ip(),settings.port(),settings.folder(),settings.code(),settings.uploads(),settings.downloads(),settings.limit(),settings.concurrent());
        server=new LocalServer(manager,s); update(); message("Sesi aktif di "+a.name()); selfTest();
    }
    private boolean stop() {
        if(server!=null && !manager.active().isEmpty() && !confirm("Hentikan sesi dan batalkan transfer aktif?")) return false;
        sessionGeneration++;
        if(server!=null) { clipboardMode.stopHost();server.close(); server=null; hostSync.setSelectedItem(ClipboardChannel.Mode.DISABLED);broadcasts.showEntries(List.of()); diagnostic.setText("Mulai sesi untuk menguji alamat laptop."); manager.clear(); refreshFiles(); shared.setText(""); draft.setText(""); update(); message("Sesi dihentikan."); }
        return true;
    }
    private boolean confirm(String msg) {return JOptionPane.showConfirmDialog(this,msg,"DropLink",JOptionPane.YES_NO_OPTION)==JOptionPane.YES_OPTION;}
    private void send() {
        JPanel p=page("Kirim","Kirim file ke perangkat lain","Gunakan Wi-Fi yang sama. File pilihanmu langsung tersedia untuk diunduh.");
        row(p,button("Terima file",() -> showPage("Terima")));
        addConnectionCard(p,true);
        pickFiles=button("Pilih file untuk dibagikan",this::choose);
        pickFiles.setFont(pickFiles.getFont().deriveFont(Font.BOLD,17f));
        pickArea=stack();pickArea.setBackground(Color.WHITE);
        pickArea.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createDashedBorder(StudioStyle.BORDER,2,5,3,true),
            BorderFactory.createEmptyBorder(22,12,22,12)));
        pickFiles.setAlignmentX(CENTER_ALIGNMENT);pickArea.add(pickFiles);
        pickArea.add(Box.createVerticalStrut(8));
        JLabel dragHint=new JLabel("atau tarik file ke sini");dragHint.setForeground(StudioStyle.MUTED);
        dragHint.setAlignmentX(CENTER_ALIGNMENT);pickArea.add(dragHint);
        pickArea.setMaximumSize(new Dimension(Integer.MAX_VALUE,pickArea.getPreferredSize().height));p.add(pickArea);
        p.add(Box.createVerticalStrut(10));
        fileDetails.setOpaque(false);p.add(fileDetails);
        JPanel listBar=new JPanel(new BorderLayout(10,0));listBar.setOpaque(false);
        listBar.setMaximumSize(new Dimension(Integer.MAX_VALUE,48));listBar.add(fileCount,BorderLayout.WEST);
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
        pickArea.setTransferHandler(handler);dragHint.setTransferHandler(handler);p.setTransferHandler(handler);pickFiles.setTransferHandler(handler);files.setTransferHandler(handler);
        JPanel tools=new JPanel(new FlowLayout(FlowLayout.RIGHT,6,3));tools.setOpaque(false);
        tools.add(button("Keluarkan dari daftar",() -> {
            for(int i:files.getSelectedRows()) manager.remove(items.get(i).id()); refreshFiles();
        }));
        listBar.add(tools,BorderLayout.EAST);fileDetails.add(listBar);
        fileDetails.add(grid(files)); row(fileDetails,sendResult);
        files.getColumnModel().getColumn(0).setPreferredWidth(240);
        files.getColumnModel().getColumn(1).setPreferredWidth(80);
    }
    private JScrollPane grid(JTable t) {
        t.setRowHeight(40);
        t.setSelectionBackground(StudioStyle.PALE);t.setSelectionForeground(INK);
        t.getTableHeader().setReorderingAllowed(false);t.getTableHeader().setBackground(new Color(0xecf0f5));
        t.getTableHeader().setForeground(StudioStyle.MUTED);t.getTableHeader().setFont(t.getFont().deriveFont(Font.BOLD,13f));
        t.getTableHeader().setPreferredSize(new Dimension(100,34)); t.setShowGrid(false); t.setFillsViewportHeight(true);
        t.setDefaultRenderer(Object.class,new javax.swing.table.DefaultTableCellRenderer(){
            @Override public Component getTableCellRendererComponent(JTable table,Object value,boolean selected,boolean focus,int row,int col){
                putClientProperty("html.disable",true);
                super.getTableCellRendererComponent(table,value,selected,focus,row,col);
                setBorder(BorderFactory.createEmptyBorder(0,10,0,6));
                if(!selected) setBackground(row%2==0 ? Color.WHITE : new Color(0xf8fafc));
                return this;
            }
        });
        JScrollPane scroll=new JScrollPane(t); scroll.setBorder(BorderFactory.createLineBorder(StudioStyle.BORDER)); scroll.setPreferredSize(new Dimension(500,230)); return scroll;
    }
    private void choose() {
        if(!canShare()) return;
        JFileChooser picker=new JFileChooser(); picker.setMultiSelectionEnabled(true);
        if(picker.showOpenDialog(this)==JFileChooser.APPROVE_OPTION) {hostRole.setSelected(true);showPage("Kirim"); addFiles(Arrays.asList(picker.getSelectedFiles()));}
    }
    private boolean canShare() {
        if(settings.downloads()) return true;
        showPage("Pengaturan");
        message("Aktifkan Izinkan unduhan dan simpan sebelum memilih file.");
        return false;
    }
    private void addFiles(List<File> list) {
        if(list.isEmpty() || !canShare()) return;
        long generation=sessionGeneration;
        message("Menyiapkan file…");
        new SwingWorker<List<TransferManager.Shared>,Void>(){
            protected List<TransferManager.Shared> doInBackground() throws IOException {
                List<TransferManager.Shared> selected=new ArrayList<>();
                for(File file:list) selected.add(TransferManager.inspect(file.toPath()));
                return selected;
            }
            protected void done(){
                if(generation!=sessionGeneration || !isDisplayable()) return;
                perform(() -> {
                    for(var item:get()) manager.add(item);
                    refreshFiles();
                    if(server==null) start();
                    message("File siap diunduh.");
                });
            }
        }.execute();
    }
    private void refreshFiles(){
        items=manager.files(); choices.setRowCount(0);
        fileDetails.setVisible(!items.isEmpty());
        boolean empty=items.isEmpty();
        pickFiles.setText(empty ? "Pilih file untuk dibagikan" : "Tambah file");
        pickFiles.setBackground(empty ? StudioStyle.PURPLE : Color.WHITE);
        pickFiles.setForeground(empty ? Color.WHITE : INK);
        fileCount.setText(items.isEmpty() ? "Belum ada file dipilih" : "File pilihan ("+items.size()+")");
        for(var f:items) choices.addRow(new Object[]{f.name(),TransferPanel.size(f.size()),f.type(),server==null ? "Siap" : settings.downloads() ? "Siap diunduh" : "Unduhan nonaktif"});
    }
    private void receive() {
        JPanel p=page("Terima","Terima file dari HP","Izinkan unggah, lalu pilih file atau media dari halaman Kirim di HP.");
        row(p,button("Kirim file",() -> showPage("Kirim")));
        addConnectionCard(p,false);row(p,acceptFiles);row(p,receive); row(p,button("Buka folder",() -> {
            Files.createDirectories(settings.folder()); Desktop.getDesktop().open(settings.folder().toFile());
        }),button("Buka file",() -> open(incoming,arrivals,false)));
        p.add(incomingTransfers); p.add(grid(incoming)); row(p,button("Lihat transfer aktif",() -> showPage("Status jaringan")));
    }
    private void clipboardPage() {
        JPanel p=page("Clipboard","Clipboard bersama","Teks dibagikan ke perangkat dalam sesi berkode. Batas 64 KiB.");
        addConnectionCard(p,false);
        row(p,new JLabel("Mode host"),hostSync,online,button("Perangkat aktif",this::showDevices));
        row(p,modeHelp);
        hostSync.addActionListener(e -> {
            if(server==null || server.mode()==hostSync.getSelectedItem()) return;
            try {
                clipboardMode.startHost(server,(ClipboardChannel.Mode)hostSync.getSelectedItem(),error -> {
                    clipboardMode.stopHost();hostSync.setSelectedItem(ClipboardChannel.Mode.DISABLED);message(error);
                });
            } catch(Exception ex) {hostSync.setSelectedItem(server.mode());message(ex.getMessage());}
        });
        p.add(broadcasts);
        shared.setEditable(false); shared.setLineWrap(true); draft.setLineWrap(true);
        row(p,new JLabel("Teks terakhir dalam sesi")); p.add(new JScrollPane(shared));
        row(p,button("Salin ke laptop",() -> {requireClip();copy(shared.getText());}));
        row(p,new JLabel("Teks untuk dibagikan")); p.add(new JScrollPane(draft));
        row(p,button("Tempel dari laptop",() -> draft.setText((String)Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor))),
            button("Bagikan teks",() -> {requireClip();server.shareText(draft.getText());update();message("Teks dibagikan.");}));
    }
    private void showDevices() {
        if(server==null) {message("Mulai sesi untuk melihat perangkat.");return;}
        var devices=server.activeDevices();
        var rows=table("Nama","IP","Terakhir aktif","Status");
        var clock=DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());
        for(var d:devices) rows.addRow(new Object[]{d.name(),d.ip(),clock.format(Instant.ofEpochMilli(d.lastSeen())),"Aktif"});
        JOptionPane.showMessageDialog(this,grid(new JTable(rows)),"Perangkat aktif ("+devices.size()+")",JOptionPane.PLAIN_MESSAGE);
    }
    private void requireClip() { if(server==null || !settings.code()) throw new IllegalStateException("Mulai sesi dengan kode akses untuk berbagi teks."); }
    private void history(){
        JPanel p=page("Riwayat","Riwayat transfer","Cari file dan lihat hasil transfer di desktop ini.");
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
        JPanel p=page("Pengaturan","Pengaturan","Hentikan sesi untuk mengubah pengaturan koneksi dan izin.");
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
        hostSync.setEnabled(live && settings.code());
        if(pageName.equals("Clipboard")) {
            online.setText((live ? server.activeDevices().size() : 0)+" klien aktif");
            var mode=live ? server.mode() : ClipboardChannel.Mode.DISABLED;
            modeHelp.setText(switch(mode) {
                case DISABLED -> "Mode manual. Pilih Broadcast Mode untuk membagikan setiap teks baru yang Anda salin.";
                case BROADCAST -> "Setiap teks baru yang Anda salin akan dibagikan ke semua penerima di sesi ini.";
                case TWO_WAY -> "Teks yang disalin pada laptop yang ikut sinkronisasi dibagikan ke sesi ini.";
            });
            var entries=live ? server.history.entries() : List.<BroadcastHistory.Entry>of();
            broadcasts.setVisible(mode==ClipboardChannel.Mode.BROADCAST || !entries.isEmpty());
            broadcasts.showEntries(entries);
        }
        if(previouslyLive!=live){previouslyLive=live;refreshFiles();}
        for(ConnectionCard card:connectionCards) card.refresh();
        sendResult.putClientProperty("html.disable",true);
        String result=live ? server.lastSent() : "";
        if(!shownResult.equals(result)) {
            shownResult=result;
            sendResult.setText(result.isEmpty() ? "" : "Terakhir selesai dikirim: "+result);
            if(!result.isEmpty()) message(sendResult.getText());
        }
        summary.setText(settings.device()+"   ·   "+manager.files().size()+" file dipilih   ·   "+manager.active().size()+" transfer aktif");
        acceptFiles.setVisible(!live || !server.uploadsAllowed());
        receive.setText("Folder penerimaan: "+settings.folder());
        if(pageName.equals("Clipboard") && live && !shared.getText().equals(server.displayText())) shared.setText(server.displayText());
        boolean receiving=pageName.equals("Terima");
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
