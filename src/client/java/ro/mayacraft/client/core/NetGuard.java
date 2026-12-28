package ro.mayacraft.client.core;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.Proxy;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLConnection;
import java.util.Locale;
import java.util.Map;

/** Un server de pe internet nu are voie sa trimita jocul sa descarce de pe calculatorul sau din reteaua jucatorului. */
public final class NetGuard {
    private static volatile boolean localServer;

    private NetGuard() {}

    /** Adresa serverului care cere descarcarea; null = lume locala. */
    public static void serverIs(String address) {
        localServer = address == null || literalLocal(host(address));
    }

    public static boolean localServer() {
        return localServer;
    }

    /** Ruleaza pe firul de descarcare, pentru ca poate intreba DNS-ul. */
    public static void check(URL url) throws IOException {
        if (localServer) return;
        String h = url.getHost();
        if (literalLocal(h)) throw new IOException("Descarcare din reteaua locala blocata");
        for (InetAddress a : InetAddress.getAllByName(h)) {
            if (local(a)) throw new IOException("Descarcare din reteaua locala blocata");
        }
    }

    /** Ca url.openConnection, dar verifica fiecare redirectionare inainte sa o urmeze. */
    public static URLConnection open(URL url, Proxy proxy, Map<String, String> headers) throws IOException {
        if (localServer) return url.openConnection(proxy);
        for (int i = 0; i < 6; i++) {
            check(url);
            if (!(url.openConnection(proxy) instanceof HttpURLConnection probe)) throw new IOException("Adresa nepermisa");
            probe.setInstanceFollowRedirects(false);
            probe.setConnectTimeout(15000);
            probe.setReadTimeout(15000);
            headers.forEach(probe::setRequestProperty);
            String next;
            try {
                int code = probe.getResponseCode();
                next = code >= 300 && code < 400 && code != 304 ? probe.getHeaderField("Location") : null;
            } finally {
                probe.disconnect();
            }
            if (next == null) {
                HttpURLConnection c = (HttpURLConnection) url.openConnection(proxy);
                c.setInstanceFollowRedirects(false);
                return c;
            }
            URL to;
            try {
                to = url.toURI().resolve(next).toURL();
            } catch (URISyntaxException | IllegalArgumentException e) {
                throw new IOException("Redirectionare nevalida");
            }
            if (!to.getProtocol().equals(url.getProtocol()) && !to.getProtocol().equals("https")) throw new IOException("Redirectionare nesigura blocata");
            url = to;
        }
        throw new IOException("Prea multe redirectionari");
    }

    static String host(String address) {
        String a = address.strip();
        if (a.startsWith("[")) return a.substring(1, Math.max(1, a.indexOf(']')));
        int colon = a.lastIndexOf(':');
        return colon > 0 && a.indexOf(':') == colon ? a.substring(0, colon) : a;
    }

    static boolean literalLocal(String host) {
        String h = host.toLowerCase(Locale.ROOT);
        if (h.startsWith("[") && h.endsWith("]")) h = h.substring(1, h.length() - 1);
        if (h.equals("localhost") || h.endsWith(".localhost")) return true;
        if (!h.matches("[0-9.]+") && !h.contains(":")) return false;
        try {
            return local(InetAddress.getByName(h));
        } catch (IOException e) {
            return false;
        }
    }

    static boolean local(InetAddress a) {
        if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress()) return true;
        byte[] b = a.getAddress();
        if (a instanceof Inet4Address) return b[0] == 0 || (b[0] & 0xFF) == 100 && (b[1] & 0xC0) == 64;
        return a instanceof Inet6Address && (b[0] & 0xFE) == 0xFC;
    }
}
