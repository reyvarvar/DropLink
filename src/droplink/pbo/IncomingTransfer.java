package droplink.pbo;

public final class IncomingTransfer extends Transfer {
    public IncomingTransfer(String name, long total, Runnable disconnect) {
        super(name, total, disconnect);
    }

    @Override
    public String direction() {
        return "Received";
    }
}
