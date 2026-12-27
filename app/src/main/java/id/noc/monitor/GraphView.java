package id.noc.monitor;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import java.util.*;

/** Grafik Rx (hijau) dan Tx (biru), 60 sampel terakhir. */
final class GraphView extends View {
    private final ArrayDeque<double[]> data = new ArrayDeque<>();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    GraphView(Context c) { super(c); }

    void add(double rx, double tx) {
        data.addLast(new double[]{rx, tx});
        while (data.size() > 60) data.removeFirst();
        invalidate();
    }

    void reset() { data.clear(); invalidate(); }

    static String rate(double bps) {
        if (bps >= 1e9) return String.format(Locale.US, "%.2f Gbps", bps / 1e9);
        if (bps >= 1e6) return String.format(Locale.US, "%.1f Mbps", bps / 1e6);
        return String.format(Locale.US, "%.0f kbps", bps / 1e3);
    }

    @Override protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight(), d = getResources().getDisplayMetrics().density;
        double max = 1000;
        for (double[] v : data) max = Math.max(max, Math.max(v[0], v[1]));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(d);
        paint.setColor(0x33FFFFFF);
        for (int i = 0; i <= 4; i++) canvas.drawLine(0, h * i / 4, w, h * i / 4, paint);
        int[] colors = {0xFF4CAF50, 0xFF42A5F5};
        for (int s = 0; s < 2; s++) {
            Path path = new Path();
            int i = 60 - data.size();
            boolean first = true;
            for (double[] v : data) {
                float x = w * i++ / 59f;
                float y = (float) (h - v[s] / max * (h - 16 * d));
                if (first) path.moveTo(x, y); else path.lineTo(x, y);
                first = false;
            }
            paint.setColor(colors[s]);
            paint.setStrokeWidth(2 * d);
            canvas.drawPath(path, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.LTGRAY);
        paint.setTextSize(11 * d);
        canvas.drawText(rate(max), 4 * d, 12 * d, paint);
    }
}
