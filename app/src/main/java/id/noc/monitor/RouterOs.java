package id.noc.monitor;

import java.io.*;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Klien kecil API RouterOS (port 8728), login cara RouterOS 6.43+ dan 7. */
final class RouterOs implements Closeable {
    private final Socket socket = new Socket();
    private InputStream in;
    private OutputStream out;

    RouterOs(String host, int port, String user, String pass) throws IOException {
        try {
            socket.connect(new InetSocketAddress(host, port), 8000);
            socket.setSoTimeout(15000);
            in = new BufferedInputStream(socket.getInputStream());
            out = new BufferedOutputStream(socket.getOutputStream());
            talk("/login", "=name=" + user, "=password=" + pass);
        } catch (IOException e) {
            close();
            throw e;
        }
    }

    List<Map<String, String>> talk(String... words) throws IOException {
        for (String w : words) {
            byte[] b = w.getBytes(StandardCharsets.UTF_8);
            writeLength(b.length);
            out.write(b);
        }
        out.write(0);
        out.flush();
        List<Map<String, String>> rows = new ArrayList<>();
        String error = null;
        while (true) {
            String head = readWord();
            Map<String, String> row = new HashMap<>();
            for (String w = readWord(); !w.isEmpty(); w = readWord()) {
                int i = w.indexOf('=', 1);
                if (w.startsWith("=") && i > 0) row.put(w.substring(1, i), w.substring(i + 1));
            }
            if (head.equals("!re")) rows.add(row);
            else if (head.equals("!trap")) error = row.get("message");
            else if (head.equals("!fatal")) throw new IOException("Router menutup koneksi");
            else if (head.equals("!done")) {
                if (error != null) throw new IOException(error);
                return rows;
            }
        }
    }

    private void writeLength(int n) throws IOException {
        if (n < 0x80) out.write(n);
        else if (n < 0x4000) { out.write((n >> 8) | 0x80); out.write(n); }
        else if (n < 0x200000) { out.write((n >> 16) | 0xC0); out.write(n >> 8); out.write(n); }
        else throw new IOException("Kata terlalu panjang");
    }

    private int readByte() throws IOException {
        int b = in.read();
        if (b < 0) throw new EOFException("Koneksi terputus");
        return b;
    }

    private String readWord() throws IOException {
        int n = readByte();
        int extra = 0;
        if ((n & 0x80) == 0) extra = 0;
        else if ((n & 0xC0) == 0x80) { n &= 0x3F; extra = 1; }
        else if ((n & 0xE0) == 0xC0) { n &= 0x1F; extra = 2; }
        else if ((n & 0xF0) == 0xE0) { n &= 0x0F; extra = 3; }
        else throw new IOException("Data API tidak dikenali");
        for (int i = 0; i < extra; i++) n = (n << 8) | readByte();
        if (n > 1_000_000) throw new IOException("Data API terlalu besar");
        byte[] b = new byte[n];
        for (int off = 0; off < n; ) {
            int r = in.read(b, off, n - off);
            if (r < 0) throw new EOFException("Koneksi terputus");
            off += r;
        }
        return new String(b, StandardCharsets.UTF_8);
    }

    @Override public void close() {
        try { socket.close(); } catch (IOException ignored) { }
    }
}
