package droplink.jaringan;

import java.io.IOException;

public interface ClipboardChannel {
    enum Mode {
        DISABLED("Disabled"), TWO_WAY("Two-Way Sync"), BROADCAST("Broadcast Mode");
        private final String label;
        Mode(String label) {this.label=label;}
        public String toString() {return label;}
    }
    record Value(String epoch,long revision,String text,Mode mode,boolean more) {
        public Value(String epoch,long revision,String text,Mode mode) {this(epoch,revision,text,mode,false);}
        public Value(String epoch,long revision,String text) {this(epoch,revision,text,Mode.TWO_WAY);}
        public boolean sameRevision(Value other) {
            return other!=null && epoch.equals(other.epoch) && revision==other.revision;
        }
    }
    Value readSync() throws IOException;
    default Value pollSync(Value previous) throws IOException {
        Value latest=readSync();
        return latest.sameRevision(previous) ? previous : latest;
    }
    Value writeSync(String epoch,String text) throws IOException;
}
