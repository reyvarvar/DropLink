package droplink.model;

public final class TransferKeluar extends Transfer {
    public TransferKeluar(String name, long total, Runnable disconnect) {
        super(name, total, disconnect);
    }

    @Override
    public String direction() {
        return "Sent";
    }
}
