package droplink.jaringan;

import java.time.Instant;
import java.util.*;

public final class BroadcastHistory {
    public record Entry(Instant time,String text) {}
    private final Deque<Entry> entries=new ArrayDeque<>();
    public synchronized void add(String text) {
        if(!entries.isEmpty() && entries.getFirst().text().equals(text)) return;
        entries.addFirst(new Entry(Instant.now(),text));
        if(entries.size()>20) entries.removeLast();
    }
    public synchronized List<Entry> entries() {return List.copyOf(entries);}
    public synchronized void clear() {entries.clear();}
}
