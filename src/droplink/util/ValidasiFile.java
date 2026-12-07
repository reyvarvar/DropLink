package droplink.util;

/** Aturan nama file yang dipakai bersama oleh unggahan, unduhan, dan entri ZIP. */
public final class ValidasiFile {
    private ValidasiFile() {}

    public static String validate(String name) {
        if (name.isBlank() || name.length()>230 || name.matches("(?s).*[/\\\\<>:\"|?*\\p{Cntrl}].*")
                || name.endsWith(".") || name.endsWith(" ") || name.matches("(?i)(CON|PRN|AUX|NUL|COM[1-9¹²³]|LPT[1-9¹²³]) *(\\..*)?"))
            throw new IllegalArgumentException("Nama file tidak valid");
        return name;
    }

    public static String numbered(String name,int i) {
        if (i == 0) return name;
        int dot = name.lastIndexOf('.');
        if (dot < 1) dot = name.length();
        return name.substring(0,dot)+" ("+i+")"+name.substring(dot);
    }
}
