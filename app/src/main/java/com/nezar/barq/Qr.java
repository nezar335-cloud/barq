package com.nezar.barq;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.widget.ImageView;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.integration.android.IntentIntegrator;
import com.google.zxing.integration.android.IntentResult;
import com.journeyapps.barcodescanner.BarcodeEncoder;
import java.util.List;

/** QR holds "BARQ|address,address|code". */
final class Qr {
    static ImageView image(Activity activity, String code) {
        ImageView view = new ImageView(activity);
        try {
            String text = "BARQ|" + String.join(",", Net.addresses()) + "|" + code;
            Bitmap b = new BarcodeEncoder().encodeBitmap(text, BarcodeFormat.QR_CODE, 600, 600);
            view.setImageBitmap(b);
        } catch (Exception ignored) {
        }
        view.setAdjustViewBounds(true);
        view.setMaxHeight(Math.round(200 * activity.getResources().getDisplayMetrics().density));
        return view;
    }

    static void scan(Activity activity) {
        new IntentIntegrator(activity)
                .setDesiredBarcodeFormats(IntentIntegrator.QR_CODE)
                .setPrompt("وجّه الكاميرا على رمز الجوال الآخر")
                .setBeepEnabled(false)
                .initiateScan();
    }

    /** Returns {address, code}, or null when this is not a scan result of ours. */
    static String[] result(int request, int result, Intent data) {
        IntentResult r = IntentIntegrator.parseActivityResult(request, result, data);
        if (r == null || r.getContents() == null) return null;
        String[] parts = r.getContents().split("\\|");
        if (parts.length != 3 || !parts[0].equals("BARQ") || parts[1].isEmpty()) return null;
        String[] hosts = parts[1].split(",");
        String host = hosts[0];
        List<String> mine = Net.addresses();
        for (String h : hosts) {
            for (String m : mine) {
                if (h.substring(0, h.lastIndexOf('.') + 1).equals(m.substring(0, m.lastIndexOf('.') + 1))) host = h;
            }
        }
        return new String[]{host, parts[2]};
    }
}
