package droplink.pbo;

public final class OutgoingTransfer extends Transfer {
    public OutgoingTransfer(String name, long total, Runnable disconnect) {
        super(name, total, disconnect);
    }

    @Override
    public String direction() {
        return "Sent";
    }
}
