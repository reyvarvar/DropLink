package droplink.model;

public final class TransferMasuk extends Transfer {
    public TransferMasuk(String name, long total, Runnable disconnect) {
        super(name, total, disconnect);
    }

    @Override
    public String direction() {
        return "Received";
    }
}
