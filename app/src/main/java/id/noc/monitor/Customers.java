package id.noc.monitor;

import java.util.*;

/** IP binding aktif + ada di host = online; aktif tapi tidak ada = gangguan; disabled = isolir. */
final class Customers {
    final List<String> online = new ArrayList<>();
    final List<String> down = new ArrayList<>();
    final List<String> isolated = new ArrayList<>();

    static Customers classify(List<Map<String, String>> bindings, List<Map<String, String>> hosts) {
        Set<String> macs = new HashSet<>();
        Set<String> ips = new HashSet<>();
        for (Map<String, String> h : hosts) {
            add(macs, h.get("mac-address"));
            add(ips, h.get("address"));
            add(ips, h.get("to-address"));
        }
        Customers c = new Customers();
        for (Map<String, String> b : bindings) {
            String mac = get(b, "mac-address");
            String ip = get(b, "address");
            if (ip.isEmpty()) ip = get(b, "to-address");
            String name = get(b, "comment");
            if (name.isEmpty()) name = "(tanpa nama)";
            String line = name + "\n" + (ip + "  " + mac).trim();
            if ("true".equals(b.get("disabled"))) c.isolated.add(line);
            // MAC dipakai lebih dulu; IP hanya bila binding tidak punya MAC.
            else if (mac.isEmpty() ? ips.contains(ip) : macs.contains(mac.toUpperCase(Locale.ROOT))) c.online.add(line);
            else c.down.add(line);
        }
        Collections.sort(c.online, String.CASE_INSENSITIVE_ORDER);
        Collections.sort(c.down, String.CASE_INSENSITIVE_ORDER);
        Collections.sort(c.isolated, String.CASE_INSENSITIVE_ORDER);
        return c;
    }

    private static String get(Map<String, String> m, String k) {
        String v = m.get(k);
        return v == null ? "" : v;
    }

    private static void add(Set<String> set, String v) {
        if (v != null && !v.isEmpty()) set.add(v.toUpperCase(Locale.ROOT));
    }
}
