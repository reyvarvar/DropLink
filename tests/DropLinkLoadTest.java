import droplink.jaringan.ClipboardChannel.Mode;
import droplink.jaringan.LocalServer;
import droplink.koleksi.TransferManager;
import droplink.io.LocalStorage;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Uji pada loopback. Semua klien memiliki cookie dan posisi revisi sendiri. */
public final class DropLinkLoadTest {
    private static final HttpClient HTTP=HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(Duration.ofSeconds(5)).build();
    private static final byte[] FILE=new byte[256*1024];
    private static final class Peer {
        final String name;
        volatile String cookie="",epoch="",revision="";
        volatile long arrival;
        Peer(int id){name="Laptop-"+id;}
    }
    private final List<Long> latency=Collections.synchronizedList(new ArrayList<>());
    private final AtomicInteger unexpected=new AtomicInteger(), expectedRejections=new AtomicInteger(), unchanged=new AtomicInteger();
    private final AtomicReference<Throwable> error=new AtomicReference<>();
    private final ScheduledExecutorService clients=Executors.newScheduledThreadPool(32);
    private final List<Peer> peers=new ArrayList<>();
    private volatile String broadcast="";
    private volatile boolean monitoring;
    private final LongAccumulator heap=new LongAccumulator(Long::max,0);
    private final URI base;
    private final LocalServer server;
    private final TransferManager manager;
    private final Path folder;
    private final int slots;
    private long worstDistribution;
    DropLinkLoadTest(Path root,int n,int slots) throws IOException {
        this.slots=slots;folder=root.resolve("received");
        manager=new TransferManager(new LocalStorage(root));
        server=new LocalServer(manager,new LocalStorage.Settings("Host","127.0.0.1",0,folder,true,true,true,1048576,slots));
        base=URI.create(server.url());
        for(int i=0;i<n;i++) peers.add(new Peer(i));
    }
    private static void verify(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    private HttpRequest.Builder request(Peer peer,String path){
        return HttpRequest.newBuilder(base.resolve(path)).timeout(Duration.ofSeconds(10))
            .header("X-DropLink-Name",peer.name).header("Cookie",peer.cookie);
    }
    private HttpResponse<byte[]> send(HttpRequest.Builder b,int... accepted) throws Exception {
        long start=System.nanoTime();
        try {
            var r=HTTP.send(b.build(),HttpResponse.BodyHandlers.ofByteArray());
            for(int code:accepted) if(r.statusCode()==code) {
                if(code>=400) expectedRejections.incrementAndGet();
                return r;
            }
            throw new IOException("HTTP "+r.statusCode()+" "+b.build().uri().getPath());
        } catch(Exception e){unexpected.incrementAndGet();throw e;}
        finally {latency.add(System.nanoTime()-start);}
    }
    private void login(Peer p)throws Exception{
        var r=send(request(p,"/api/auth").POST(HttpRequest.BodyPublishers.ofString(server.code())),200);
        p.cookie=r.headers().firstValue("Set-Cookie").orElseThrow().split(";",2)[0];p.epoch="";p.revision="";
    }
    private void poll(Peer p)throws Exception {
        var b=request(p,"/api/desktop/clipboard").header("X-DropLink-Poll","1")
            .header("X-DropLink-Epoch",p.epoch).header("X-DropLink-Revision",p.revision);
        var r=send(b,200,204);
        if(r.statusCode()==204) {
            verify(r.body().length==0,"204 harus kosong");unchanged.incrementAndGet();return;
        }
        p.epoch=r.headers().firstValue("X-DropLink-Epoch").orElseThrow();
        p.revision=r.headers().firstValue("X-DropLink-Revision").orElseThrow();
        if(!"0".equals(p.revision)){
            verify(Arrays.equals(r.body(),broadcast.getBytes(UTF_8)),"Teks broadcast berbeda");
            p.arrival=System.nanoTime();
        }
    }
    private void schedule(Peer p,long delay) {
        clients.schedule(()->{
            if(!monitoring)return;
            try {poll(p);sampleHeap();}
            catch(Throwable e){error.compareAndSet(null,e);return;}
            if(monitoring)schedule(p,950+ThreadLocalRandom.current().nextInt(101));
        },delay,TimeUnit.MILLISECONDS);
    }
    private void sampleHeap(){
        Runtime r=Runtime.getRuntime();heap.accumulate(r.totalMemory()-r.freeMemory());
    }
    private interface Task {void run(Peer p)throws Exception;}
    private void parallel(Task task)throws Exception {
        List<Future<?>> futures=new ArrayList<>();
        for(Peer p:peers) futures.add(clients.submit(()->{task.run(p);return null;}));
        for(var f:futures)f.get(20,TimeUnit.SECONDS);
    }
    private void distribute(String text)throws Exception {
        broadcast=text;
        long start=System.nanoTime();
        server.writeSync(server.readSync().epoch(),text);
        while(peers.stream().anyMatch(p->p.arrival<start)) {
            if(error.get()!=null)throw new AssertionError(error.get());
            verify(System.nanoTime()-start<TimeUnit.SECONDS.toNanos(10),"Distribusi melewati 10 detik");
            Thread.sleep(10);
        }
        long last=peers.stream().mapToLong(p->p.arrival).max().orElseThrow();
        worstDistribution=Math.max(worstDistribution,last-start);
    }
    private void filesUnderLoad()throws Exception{
        // Request sah ditahan setelah byte pertama agar semua slot terisi saat broadcast.
        List<Socket> sockets=new ArrayList<>();
        try{
            for(int i=0;i<slots;i++){
                Socket s=new Socket(base.getHost(),base.getPort());s.setSoTimeout(8000);sockets.add(s);
                String header="POST /upload HTTP/1.1\r\nHost: "+base.getAuthority()+"\r\nCookie: "+peers.get(i).cookie+
                    "\r\nConnection: close\r\nX-File-Name: file-"+i+"\r\nContent-Length: "+FILE.length+"\r\n\r\n";
                s.getOutputStream().write(header.getBytes(UTF_8));s.getOutputStream().write(FILE,0,1);
            }
            for(int attempt=0;manager.active().size()<slots && attempt<200;attempt++)Thread.sleep(10);
            verify(manager.active().size()==slots,"Slot harus penuh");
            send(request(peers.get(0),"/upload").header("X-File-Name","overflow").POST(HttpRequest.BodyPublishers.ofString("x")),429);
            distribute("Contoh 2\n    return \"é — 日本\";\n");
            for(Socket s:sockets)s.getOutputStream().write(FILE,1,FILE.length-1);
            for(int i=0;i<slots;i++){
                String response=new String(sockets.get(i).getInputStream().readAllBytes(),UTF_8);
                verify(response.startsWith("HTTP/1.1 201"),"Unggah gagal");
                verify(Arrays.equals(FILE,Files.readAllBytes(folder.resolve("file-"+i))),"File berbeda");
                // Soket unggahan terbuka sepanjang distribusi, di luar metrik request HTTP Client.
            }
        }finally{for(Socket s:sockets)s.close();}
    }
    private void run()throws Exception{
        int n=peers.size();long start=System.nanoTime();
        try{
            parallel(this::login);
            verify(peers.stream().map(p->p.cookie).distinct().count()==n && server.activeDevices().size()==n,"Identitas klien");
            Peer first=peers.get(0);
            send(request(first,"/api/logout").POST(HttpRequest.BodyPublishers.noBody()),200);
            send(request(first,"/api/desktop"),401);
            verify(server.activeDevices().size()==n-1,"Logout menghapus perangkat");
            login(first);
            server.enableSync();
            parallel(this::poll);
            server.setMode(Mode.BROADCAST);
            parallel(this::poll);
            String epoch=server.readSync().epoch();
            parallel(p->send(request(p,"/api/desktop/clipboard/send").header("X-DropLink-Epoch",epoch)
                .POST(HttpRequest.BodyPublishers.ofString("lokal")),403));
            send(request(first,"/api/clipboard/send").POST(HttpRequest.BodyPublishers.ofString("manual")),403);
            verify(server.readSync().revision()==0,"Host satu-satunya penulis");
            monitoring=true;
            for(Peer p:peers)schedule(p,ThreadLocalRandom.current().nextInt(1001));
            distribute("Contoh 1\n\tSystem.out.println(\"Halo 👋\");\n");
            Thread.sleep(1300);
            filesUnderLoad();
            Thread.sleep(1200);
            verify(unchanged.get()>=n && error.get()==null,"Polling stabil");
            int threads=server.workerCount();
            verify(server.activeDevices().size()==n,"Klien masih aktif saat sesi ditutup");
            monitoring=false;
            List<CompletableFuture<Boolean>> closing=new ArrayList<>();
            for(Peer p:peers) closing.add(HTTP.sendAsync(request(p,"/api/status").GET().build(),HttpResponse.BodyHandlers.discarding())
                .handle((r,e)->e!=null || r.statusCode()==200 || r.statusCode()==503));
            server.close();
            for(var f:closing)verify(f.get(12,TimeUnit.SECONDS),"Respons saat berhenti");
            clients.shutdown();verify(clients.awaitTermination(12,TimeUnit.SECONDS),"Worker klien masih aktif");
            try{HTTP.send(request(first,"/api/status").build(),HttpResponse.BodyHandlers.discarding());throw new AssertionError("Server masih terbuka");}
            catch(IOException expected){/* Sesi telah ditutup. */}
            sampleHeap();Collections.sort(latency);
            double sec=(System.nanoTime()-start)/1e9;
            System.out.printf(Locale.ROOT,"%d,%d,%d,%d,%d,%d,%.1f,%.1f,%.1f,%.0f,%.1f,%d,%d%n",
                n,slots,n,latency.size()-unexpected.get(),unexpected.get(),expectedRejections.get(),latency.size()/sec,
                latency.stream().mapToLong(v->v).average().orElseThrow()/1e6,latency.get((int)Math.ceil(latency.size()*.95)-1)/1e6,
                worstDistribution/1e6,heap.get()/1048576.0,threads,unchanged.get());
        }finally{monitoring=false;clients.shutdownNow();server.close();}
    }
    public static void main(String[]args)throws Exception{
        new Random(739).nextBytes(FILE);
        System.out.println("clients,slots,connected,expected_responses,unexpected_errors,expected_refusals,rps,mean_ms,p95_ms,delivery_ms,heap_MiB,workers,empty_polls");
        for(int[] trial:new int[][]{{20,3},{30,3},{50,3},{50,5},{50,8},{50,10},{75,3},{100,3}}){
            Path dir=Files.createTempDirectory("droplink-load");
            try{new DropLinkLoadTest(dir,trial[0],trial[1]).run();}
            finally{try(var paths=Files.walk(dir)){for(var p:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}}
        }
    }
}
