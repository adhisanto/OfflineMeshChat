package id.noc.monitor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.os.*;
import android.text.InputType;
import android.view.View;
import android.widget.*;
import java.util.*;

public class MainActivity extends Activity {
    private SharedPreferences prefs;
    private LinearLayout root;
    private TextView status, speed;
    private Spinner picker;
    private GraphView graph;
    private final Button[] cards = new Button[3];
    private Customers customers = new Customers();
    private final List<String> names = new ArrayList<>();
    private volatile String selected = "";
    private volatile Thread worker;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("router", MODE_PRIVATE);
        selected = prefs.getString("iface", "");
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFitsSystemWindows(true);
        int pad = (int) (12 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);
        status = text("Belum terhubung", 14);
        Button settings = new Button(this);
        settings.setText("Pengaturan router");
        settings.setOnClickListener(v -> showSettings());
        root.addView(settings);
        picker = new Spinner(this);
        root.addView(picker);
        speed = text("Rx -   Tx -", 16);
        graph = new GraphView(this);
        root.addView(graph, new LinearLayout.LayoutParams(-1, 0, 1f));
        for (int i = 0; i < 3; i++) {
            final int kind = i;
            cards[i] = new Button(this);
            cards[i].setAllCaps(false);
            cards[i].setOnClickListener(v -> showList(kind));
            root.addView(cards[i]);
        }
        updateCards(false);
        picker.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> a, View v, int pos, long id) {
                if (!names.get(pos).equals(selected)) {
                    selected = names.get(pos);
                    prefs.edit().putString("iface", selected).apply();
                    graph.reset();
                }
            }
            @Override public void onNothingSelected(AdapterView<?> a) { }
        });
        setContentView(root);
        if (prefs.getString("host", "").isEmpty()) showSettings();
    }

    private TextView text(String value, int size) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        root.addView(t);
        return t;
    }

    private void updateCards(boolean loaded) {
        cards[0].setText("Online: " + (loaded ? customers.online.size() : "-"));
        cards[1].setText("Gangguan: " + (loaded ? customers.down.size() : "-"));
        cards[2].setText("Isolir: " + (loaded ? customers.isolated.size() : "-"));
        cards[0].setTextColor(0xFF4CAF50);
        cards[1].setTextColor(0xFFFF5252);
        cards[2].setTextColor(0xFFFFC107);
    }

    private void showList(int kind) {
        List<String> list = kind == 0 ? customers.online : kind == 1 ? customers.down : customers.isolated;
        String title = (kind == 0 ? "Online" : kind == 1 ? "Gangguan" : "Isolir") + " (" + list.size() + ")";
        new AlertDialog.Builder(this).setTitle(title)
            .setItems(list.toArray(new String[0]), null)
            .setPositiveButton("Tutup", null).show();
    }

    private EditText field(LinearLayout box, String hint, String key, String def, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(type);
        e.setText(prefs.getString(key, def));
        box.addView(e);
        return e;
    }

    private void showSettings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(48, 16, 48, 0);
        int plain = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        EditText host = field(box, "IP router", "host", "", plain);
        EditText port = field(box, "Port API", "port", "8728", InputType.TYPE_CLASS_NUMBER);
        EditText user = field(box, "Username", "user", "", plain);
        EditText pass = field(box, "Password", "pass", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new AlertDialog.Builder(this).setTitle("Router MikroTik").setView(box)
            .setPositiveButton("Simpan", (d, w) -> {
                prefs.edit().putString("host", host.getText().toString().trim())
                    .putString("port", port.getText().toString().trim())
                    .putString("user", user.getText().toString().trim())
                    .putString("pass", pass.getText().toString()).apply();
                stop();
                customers = new Customers();
                updateCards(false);
                graph.reset();
                start();
            })
            .setNegativeButton("Batal", null).show();
    }

    @Override protected void onStart() { super.onStart(); start(); }
    @Override protected void onStop() { stop(); super.onStop(); }

    private void stop() {
        Thread t = worker;
        worker = null;
        if (t != null) t.interrupt();
    }

    private void start() {
        final String host = prefs.getString("host", "");
        if (host.isEmpty() || worker != null) return;
        status.setText("Menghubungkan ke " + host + "...");
        worker = new Thread(() -> poll(host));
        worker.start();
    }

    /** Trafik dibaca tiap 2 detik, pelanggan tiap 10 detik. */
    private void poll(String host) {
        Thread me = Thread.currentThread();
        while (worker == me) {
            try (RouterOs api = new RouterOs(host, Integer.parseInt(prefs.getString("port", "8728")),
                    prefs.getString("user", ""), prefs.getString("pass", ""))) {
                String last = "";
                long rx = 0, tx = 0, time = 0;
                for (int n = 0; worker == me; n++) {
                    List<Map<String, String>> ifaces = api.talk("/interface/print",
                        "=.proplist=name,rx-byte,tx-byte");
                    long now = SystemClock.elapsedRealtime();
                    List<String> found = new ArrayList<>();
                    for (Map<String, String> i : ifaces) found.add(i.get("name"));
                    String want = found.contains(selected) || found.isEmpty() ? selected : found.get(0);
                    for (Map<String, String> i : ifaces) {
                        if (!want.equals(i.get("name"))) continue;
                        long r = Long.parseLong(i.get("rx-byte")), t = Long.parseLong(i.get("tx-byte"));
                        if (want.equals(last) && now > time && r >= rx && t >= tx) {
                            double down = (r - rx) * 8000.0 / (now - time), up = (t - tx) * 8000.0 / (now - time);
                            post(me, () -> {
                                if (!want.equals(selected)) return;
                                graph.add(down, up);
                                speed.setText("Rx " + GraphView.rate(down) + " (hijau)   Tx " + GraphView.rate(up) + " (biru)");
                            });
                        }
                        last = want; rx = r; tx = t; time = now;
                    }
                    post(me, () -> setInterfaces(found, want));
                    if (n % 5 == 0) {
                        Customers c = Customers.classify(
                            api.talk("/ip/hotspot/ip-binding/print", "=.proplist=mac-address,address,to-address,comment,disabled"),
                            api.talk("/ip/hotspot/host/print", "=.proplist=mac-address,address,to-address"));
                        post(me, () -> {
                            customers = c;
                            updateCards(true);
                            status.setText("Terhubung ke " + host);
                        });
                    }
                    Thread.sleep(2000);
                }
            } catch (InterruptedException e) {
                return;
            } catch (Exception e) {
                post(me, () -> status.setText("Gagal: " + e.getMessage() + " (mencoba lagi)"));
                try { Thread.sleep(5000); } catch (InterruptedException x) { return; }
            }
        }
    }

    private void post(Thread from, Runnable r) {
        runOnUiThread(() -> { if (worker == from) r.run(); });
    }

    private void setInterfaces(List<String> found, String want) {
        if (!found.equals(names)) {
            names.clear();
            names.addAll(found);
            ArrayAdapter<String> a = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, new ArrayList<>(found));
            a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            selected = want;
            picker.setAdapter(a);
            picker.setSelection(Math.max(0, found.indexOf(want)));
        }
    }
}
