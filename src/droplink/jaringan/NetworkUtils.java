package droplink.jaringan;

import java.net.*;
import java.util.*;

public final class NetworkUtils {
    private NetworkUtils() {}
    public record Adapter(String name,String ip) {
        public String toString() { return name+" · "+ip; }
    }
    private static int virtualPenalty(Adapter a) {
        String name=a.name().toLowerCase(Locale.ROOT);
        if(name.contains("virtual") || name.contains("vethernet") || name.contains("vmware") ||
            name.contains("vbox") || name.contains("docker") || name.contains("tailscale")) return 1;
        return 0;
    }
    public static Adapter select(List<Adapter> current,String ip,String name) {
        for(Adapter a:current) if(a.ip().equals(ip)) return a;
        for(Adapter a:current) if(a.name().equals(name)) return a;
        return current.isEmpty() ? null : current.get(0);
    }
    private static boolean wireless(Adapter a) {
        String name=a.name().toLowerCase(Locale.ROOT);
        return name.contains("wi-fi") || name.contains("wifi") || name.contains("wireless") || name.startsWith("wl");
    }
    public static List<Adapter> adapters() throws SocketException {
        List<Adapter> result = new ArrayList<>();
        for (var nic : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (!nic.isUp() || nic.isLoopback()) continue;
            for (var ip : Collections.list(nic.getInetAddresses()))
                if (ip instanceof Inet4Address && !ip.isLinkLocalAddress())
                    result.add(new Adapter(nic.getDisplayName(),ip.getHostAddress()));
        }
        result.sort(Comparator.comparingInt(NetworkUtils::virtualPenalty).thenComparing(a -> !wireless(a)).thenComparing(a -> !(a.ip.startsWith("192.168.") || a.ip.startsWith("10.") || a.ip.matches("172\\.(1[6-9]|2[0-9]|3[01])\\..*"))));
        return result;
    }
}
