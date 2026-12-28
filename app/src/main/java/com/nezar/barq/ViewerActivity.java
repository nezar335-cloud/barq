package com.nezar.barq;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.graphics.*;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;

/** The phone that watches and controls. */
public class ViewerActivity extends Activity {
    private ImageView screen;
    private TextView info;
    private AlertDialog dialog;
    private volatile Socket socket;
    private volatile DataOutputStream out;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        info = new TextView(this);
        info.setTextColor(Color.WHITE);
        info.setGravity(Gravity.CENTER);
        info.setPadding(20, 50, 20, 20);
        root.addView(info);
        screen = new ImageView(this);
        root.addView(screen, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout bar = new LinearLayout(this);
        control(bar, "🔄 تبديل", 2);
        control(bar, "📸 التقط", 1);
        control(bar, "🔦 الفلاش", 3);
        root.addView(bar);
        setContentView(root);
        ask();
    }

    private void control(LinearLayout bar, String label, int command) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(v -> {
            DataOutputStream o = out;
            if (o == null) return;
            new Thread(() -> {
                try {
                    o.writeByte(command);
                    o.flush();
                } catch (IOException ignored) {
                }
            }).start();
        });
        bar.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private void ask() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        EditText host = new EditText(this);
        host.setHint("عنوان جوال الكاميرا");
        EditText code = new EditText(this);
        code.setHint("الرمز");
        code.setInputType(InputType.TYPE_CLASS_NUMBER);
        Button scan = new Button(this);
        scan.setText("📷 امسح رمز QR");
        scan.setOnClickListener(v -> Qr.scan(this));
        box.addView(scan);
        box.addView(host);
        box.addView(code);
        new Thread(() -> {
            String found = Net.find(CameraActivity.FIND_PORT);
            runOnUiThread(() -> { if (host.length() == 0) host.setText(found); });
        }).start();
        dialog = new AlertDialog.Builder(this).setTitle("الاتصال بالكاميرا").setView(box).setCancelable(false)
                .setPositiveButton("اتصل", (d, w) -> watch(host.getText().toString().trim(), code.getText().toString().trim()))
                .setNegativeButton("رجوع", (d, w) -> finish()).show();
    }

    @Override
    protected void onActivityResult(int request, int result, android.content.Intent data) {
        super.onActivityResult(request, result, data);
        String[] scanned = Qr.result(request, result, data);
        if (scanned == null) return;
        if (dialog != null) dialog.dismiss();
        watch(scanned[0], scanned[1]);
    }

    private void watch(String host, String code) {
        info.setText("جاري الاتصال…");
        new Thread(() -> {
            String end = "انقطع الاتصال";
            try (Socket s = new Socket()) {
                socket = s;
                s.connect(new InetSocketAddress(host, CameraActivity.PORT), 5000);
                DataOutputStream o = new DataOutputStream(s.getOutputStream());
                DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
                o.writeUTF(code);
                o.flush();
                if (!in.readBoolean()) {
                    end = "الرمز خاطئ";
                } else {
                    out = o;
                    s.setSoTimeout(20000);
                    runOnUiThread(() -> info.setText("🔴 مباشر"));
                    while (true) {
                        int type = in.readByte();
                        int turn = in.readInt();
                        int length = in.readInt();
                        if (length <= 0 || length > 30000000) throw new IOException("bad size");
                        byte[] data = new byte[length];
                        in.readFully(data);
                        Bitmap b = BitmapFactory.decodeByteArray(data, 0, length);
                        if (b == null) continue;
                        Matrix m = new Matrix();
                        m.postRotate(turn);
                        Bitmap upright = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
                        if (type == 2) save(upright);
                        else runOnUiThread(() -> screen.setImageBitmap(upright));
                    }
                }
            } catch (Exception ignored) {
            }
            out = null;
            String message = end;
            runOnUiThread(() -> info.setText(message));
        }).start();
    }

    private void save(Bitmap b) {
        String name = "barq_" + System.currentTimeMillis() + ".jpg";
        String message = "✅ حفظت الصورة";
        try {
            OutputStream o;
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg");
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Barq");
                Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                o = getContentResolver().openOutputStream(uri);
            } else {
                o = new FileOutputStream(new File(getExternalFilesDir(Environment.DIRECTORY_PICTURES), name));
            }
            try (OutputStream stream = o) {
                b.compress(Bitmap.CompressFormat.JPEG, 95, stream);
            }
        } catch (Exception e) {
            message = "تعذر حفظ الصورة";
        }
        String text = message;
        runOnUiThread(() -> Toast.makeText(this, text, Toast.LENGTH_SHORT).show());
    }

    @Override
    protected void onDestroy() {
        try { if (socket != null) socket.close(); } catch (IOException ignored) { }
        super.onDestroy();
    }
}
