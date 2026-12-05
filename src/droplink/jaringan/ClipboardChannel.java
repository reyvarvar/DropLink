package droplink.jaringan;

import java.io.IOException;

/** Nilai terakhir pada kanal otomatis untuk satu sesi laptop. */
public interface ClipboardChannel {
    record Value(String epoch,long revision,String text) {}
    Value readSync() throws IOException;
    Value writeSync(String epoch,String text) throws IOException;
}
