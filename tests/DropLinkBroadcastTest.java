import droplink.gui.ClipboardSync;
import droplink.io.LocalStorage;
import droplink.jaringan.*;
import droplink.jaringan.ClipboardChannel.Mode;
import droplink.jaringan.ClipboardChannel.Value;
import droplink.koleksi.TransferManager;
import java.awt.datatransfer.*;
import java.nio.file.*;
import java.util.Comparator;
import java.util.concurrent.atomic.AtomicReference;

public final class DropLinkBroadcastTest {
    private static int passed;
    private interface Check {boolean ok() throws Exception;}
    private static void expect(String name,Check check) throws Exception {
        for(int i=0;i<120;i++) {
            if(check.ok()) {System.out.println("OK "+name);passed++;return;}
            Thread.sleep(50);
        }
        throw new AssertionError(name);
    }
    private static void put(Clipboard clipboard,String text) {
        clipboard.setContents(new StringSelection(text),null);
    }
    private static String text(Clipboard clipboard) throws Exception {
        return (String)clipboard.getData(DataFlavor.stringFlavor);
    }
    public static void main(String[] args) throws Exception {
        Path root=Files.createTempDirectory("droplink-broadcast");
        try {
            var manager=new TransferManager(new LocalStorage(root));
            var settings=new LocalStorage.Settings("Host","127.0.0.1",0,root,true,false,true,1048576,3);
            try(var server=new LocalServer(manager,settings)) {
                var peer=new DesktopClient(server.url());
                peer.connect(server.code());
                expect("clipboard dapat dimulai tanpa file",()->peer.refresh().files().isEmpty());
                server.setMode(Mode.BROADCAST);
                var hostClip=new Clipboard("host");
                var guestClip=new Clipboard("guest");
                put(hostClip,"awal host");put(guestClip,"awal klien");
                var observed=new AtomicReference<Value>();
                var error=new AtomicReference<String>();
                try(var host=new ClipboardSync(hostClip,server,error::set);
                    var guest=new ClipboardSync(guestClip,peer,false,observed::set,error::set)) {
                    expect("mode diterima tanpa opt-in",()->observed.get()!=null && observed.get().mode()==Mode.BROADCAST);
                    String code="if (siap) {\n\tput(\"hé 👋\");\n}\n";
                    put(hostClip,code);
                    expect("perubahan host sampai utuh di pratinjau",()->code.equals(observed.get().text()));
                    expect("pratinjau menjaga clipboard lokal",()->text(guestClip).equals("awal klien"));
                    guest.setAutomatic(true);
                    expect("opt-in menyalin teks terakhir",()->text(guestClip).equals(code));
                    put(guestClip,"milik klien");Thread.sleep(2350);
                    expect("poll kosong menjaga salinan pribadi",()->text(guestClip).equals("milik klien"));
                    expect("clipboard klien tidak dipublikasikan",()->server.readSync().revision()==1 && text(hostClip).equals(code));
                    put(hostClip,"kedua");
                    expect("revisi baru disalin",()->text(guestClip).equals("kedua"));
                    server.setMode(Mode.TWO_WAY);
                    expect("perubahan mode terdeteksi",()->observed.get().mode()==Mode.TWO_WAY);
                    String epoch=server.readSync().epoch();
                    server.writeSync(epoch,"dua arah");
                    expect("teks revisi baru terlihat",()->observed.get().text().equals("dua arah"));
                    expect("perubahan mode memerlukan opt-in ulang",()->text(guestClip).equals("kedua"));
                    expect("worker sehat",()->error.get()==null);
                }
                server.setMode(Mode.BROADCAST);
                Value cursor=peer.pollSync(null);
                for(int i=0;i<24;i++) server.shareText("r"+i);
                server.shareText("r23");
                expect("riwayat dibatasi 20 dan deduplikasi",()->server.history.entries().size()==20 &&
                    server.history.entries().get(19).text().equals("r4") && server.readSync().revision()==24);
                for(int i=4;i<24;i++) {
                    cursor=peer.pollSync(cursor);
                    if(!cursor.text().equals("r"+i) || cursor.more()!=(i<23)) throw new AssertionError("urutan revisi");
                }
                expect("revisi tertinggal diterima berurutan",()->peer.pollSync(null).revision()==24);
                server.history.clear();
                expect("hapus lokal menjaga publikasi terbaru",()->server.history.entries().isEmpty() && peer.clipboard().equals("r23"));
                peer.disconnect();
                expect("logout menghapus perangkat",()->server.activeDevices().isEmpty());
                server.shareText("akhir");
                server.close();
                expect("riwayat bersih saat sesi selesai",()->server.history.entries().isEmpty());
            }
            System.out.println(passed+" lulus, 0 gagal");
        } finally {
            try(var paths=Files.walk(root)) {for(var p:paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);}
        }
    }
}
