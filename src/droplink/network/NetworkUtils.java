package droplink.network;

import java.net.*;
import java.util.*;

public final class NetworkUtils {
    private NetworkUtils() {}
    public record Adapter(String name,String ip) {
        public String toString() { return name+" · "+ip; }
    }
    public static List<Adapter> adapters() throws SocketException {
        List<Adapter> result = new ArrayList<>();
        for (var nic : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (!nic.isUp() || nic.isLoopback()) continue;
            for (var ip : Collections.list(nic.getInetAddresses()))
                if (ip instanceof Inet4Address && !ip.isLinkLocalAddress())
                    result.add(new Adapter(nic.getDisplayName(),ip.getHostAddress()));
        }
        result.sort(Comparator.comparing(a -> !(a.ip.startsWith("192.168.") || a.ip.startsWith("10.") || a.ip.matches("172\\.(1[6-9]|2[0-9]|3[01])\\..*"))));
        return result;
    }
}
