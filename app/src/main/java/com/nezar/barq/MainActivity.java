package com.nezar.barq;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.webkit.MimeTypeMap;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;

public class MainActivity extends Activity {
    private static final int PORT = 8989, FIND_PORT = 8990, PICK = 1;
    private static final int BG = 0xFF0B1016, CARD = 0xFF151E2A, GREEN = 0xFF2FD3A3,
            BLUE = 0xFF4C8DFF, DARK = 0xFF04241A, MUTED = 0xFF8B9BAD;
    private static final String[] AZKAR = {"سبحان الله", "الحمد لله", "لا إله إلا الله", "الله أكبر",
            "أستغفر الله", "سبحان الله وبحمده", "اللهم صلِّ وسلم على نبينا محمد"};

    private static class Item {
        String name; long size; Uri uri; File file;
    }

    private final List<Item> items = new ArrayList<>();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private TextView selected, status, zikr;
    private ProgressBar bar;
    private Button sendButton, receiveButton, cancelButton;
    private volatile ServerSocket server;
    private volatile Socket socket;
    private volatile DatagramSocket finder;
    private volatile boolean busy;
    private int zikrIndex;

    private final Runnable nextZikr = new Runnable() {
        @Override public void run() {
            zikr.setText(AZKAR[zikrIndex++ % AZKAR.length]);
            ui.postDelayed(this, 60000);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(dp(16), dp(20), dp(16), dp(24));

        text(root, "⚡ برق", 32).setTextColor(Color.WHITE);
        text(root, "شارك ملفاتك بدون إنترنت", 14).setTextColor(MUTED);

        LinearLayout main = row(root);
        sendButton = tile(main, "⬆\nإرسال", GREEN, DARK, 22, 130, this::chooseReceiver);
        receiveButton = tile(main, "⬇\nاستقبال", BLUE, Color.WHITE, 22, 130, this::receive);

        LinearLayout one = row(root);
        tile(one, "📱\nالتطبيقات", CARD, Color.WHITE, 15, 96, this::pickApps);
        tile(one, "🖼\nالصور", CARD, Color.WHITE, 15, 96, () -> pick("image/*"));
        tile(one, "🎬\nالفيديو", CARD, Color.WHITE, 15, 96, () -> pick("video/*"));
        LinearLayout two = row(root);
        tile(two, "🎵\nالصوت", CARD, Color.WHITE, 15, 96, () -> pick("audio/*"));
        tile(two, "📁\nالملفات", CARD, Color.WHITE, 15, 96, () -> pick("*/*"));
        tile(two, "🕘\nالسجل", CARD, Color.WHITE, 15, 96, () -> new AlertDialog.Builder(this).setTitle("السجل")
                .setMessage(getPreferences(MODE_PRIVATE).getString("history", "لا يوجد شيء بعد"))
                .setPositiveButton("إغلاق", null).show());

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(12), dp(16), dp(12));
        card.setBackground(shape(CARD));
        LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(-1, -2);
        wide.setMargins(dp(4), dp(10), dp(4), dp(10));
        root.addView(card, wide);
        selected = text(card, "", 16);
        selected.setTextColor(Color.WHITE);
        button(card, "مسح التحديد", () -> { if (!busy) { items.clear(); showSelected(); } });

        status = text(root, "", 20);
        status.setTextColor(Color.WHITE);
        status.setGravity(Gravity.CENTER);
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setProgressTintList(ColorStateList.valueOf(GREEN));
        root.addView(bar);
        zikr = text(root, "", 22);
        zikr.setTextColor(GREEN);
        zikr.setGravity(Gravity.CENTER);
        cancelButton = button(root, "إلغاء", this::cancel);
        cancelButton.setEnabled(false);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);
        scroll.addView(root);
        setContentView(scroll);
        showSelected();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable shape(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(20));
        return d;
    }

    private LinearLayout row(LinearLayout root) {
        LinearLayout r = new LinearLayout(this);
        root.addView(r);
        return r;
    }

    private Button tile(LinearLayout row, String s, int color, int textColor, int size, int height, Runnable action) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(size);
        b.setTextColor(textColor);
        b.setBackground(shape(color));
        b.setStateListAnimator(null);
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(height), 1);
        p.setMargins(dp(4), dp(4), dp(4), dp(4));
        row.addView(b, p);
        return b;
    }

    private TextView text(LinearLayout root, String s, int size) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setPadding(0, 12, 0, 12);
        root.addView(t);
        return t;
    }

    private Button button(LinearLayout root, String s, Runnable action) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setBackground(shape(0xFF243142));
        b.setStateListAnimator(null);
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(48));
        p.setMargins(dp(4), dp(6), dp(4), dp(6));
        root.addView(b, p);
        return b;
    }

    private void showSelected() {
        long total = 0;
        StringBuilder s = new StringBuilder();
        for (Item i : items) {
            total += i.size;
            s.append("\n• ").append(i.name);
        }
        selected.setText("المحدد: " + items.size() + " — " + mb(total) + s);
    }

    private static String mb(long bytes) {
        return String.format(Locale.US, "%.1f MB", bytes / 1048576.0);
    }

    private void pick(String type) {
        if (busy) return;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(type).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(i, PICK);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK || result != RESULT_OK || data == null) return;
        if (data.getClipData() != null) {
            for (int n = 0; n < data.getClipData().getItemCount(); n++) addUri(data.getClipData().getItemAt(n).getUri());
        } else if (data.getData() != null) {
            addUri(data.getData());
        }
        showSelected();
    }

    private void addUri(Uri uri) {
        Item item = new Item();
        item.uri = uri;
        item.size = -1;
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int name = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int size = c.getColumnIndex(OpenableColumns.SIZE);
                if (name >= 0) item.name = c.getString(name);
                if (size >= 0 && !c.isNull(size)) item.size = c.getLong(size);
            }
        } catch (Exception ignored) {
        }
        if (item.name == null) item.name = "file";
        if (item.size < 0) toast("ما قدرت أعرف حجم: " + item.name);
        else items.add(item);
    }

    private void pickApps() {
        if (busy) return;
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<Item> apps = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ResolveInfo r : getPackageManager().queryIntentActivities(launcher, 0)) {
            ApplicationInfo a = r.activityInfo.applicationInfo;
            // split APK apps cannot be installed from the base file alone
            if (!seen.add(a.packageName) || a.splitSourceDirs != null
                    || (a.flags & ApplicationInfo.FLAG_SYSTEM) != 0) continue;
            Item i = new Item();
            i.file = new File(a.sourceDir);
            i.name = a.loadLabel(getPackageManager()) + ".apk";
            i.size = i.file.length();
            apps.add(i);
        }
        String[] names = new String[apps.size()];
        for (int n = 0; n < names.length; n++) names[n] = apps.get(n).name + " — " + mb(apps.get(n).size);
        boolean[] on = new boolean[names.length];
        new AlertDialog.Builder(this).setTitle("اختر التطبيقات")
                .setMultiChoiceItems(names, on, (d, which, checked) -> on[which] = checked)
                .setPositiveButton("أضف", (d, w) -> {
                    for (int n = 0; n < on.length; n++) if (on[n]) items.add(apps.get(n));
                    showSelected();
                })
                .setNegativeButton("إلغاء", null).show();
    }

    private void start(String message) {
        busy = true;
        status.setText(message);
        bar.setProgress(0);
        sendButton.setEnabled(false);
        receiveButton.setEnabled(false);
        cancelButton.setEnabled(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        ui.removeCallbacks(nextZikr);
        zikr.setText("اذكر الله حتى ينتهي النقل 🤍");
        ui.postDelayed(nextZikr, 60000);
    }

    private void finishWork(String message) {
        ui.post(() -> {
            busy = false;
            status.setText(message);
            ui.removeCallbacks(nextZikr);
            zikr.setText("الحمد لله");
            sendButton.setEnabled(true);
            receiveButton.setEnabled(true);
            cancelButton.setEnabled(false);
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        });
    }

    private void cancel() {
        try { if (server != null) server.close(); } catch (IOException ignored) { }
        try { if (socket != null) socket.close(); } catch (IOException ignored) { }
        if (finder != null) finder.close();
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacks(nextZikr);
        cancel();
        super.onDestroy();
    }

    private List<String> addresses() {
        List<String> out = new ArrayList<>();
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback()) continue;
                for (InetAddress a : Collections.list(n.getInetAddresses())) {
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) out.add(a.getHostAddress());
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private void receive() {
        String code = String.valueOf(1000 + new SecureRandom().nextInt(9000));
        start("الرمز: " + code + "\nالعنوان: " + addresses() + "\nبانتظار المرسل…");
        try {
            server = new ServerSocket(PORT);
            finder = new DatagramSocket(FIND_PORT);
        } catch (IOException e) {
            cancel();
            finishWork("تعذر بدء الاستقبال");
            return;
        }
        DatagramSocket udp = finder;
        ServerSocket tcp = server;
        new Thread(() -> {
            byte[] buf = new byte[64];
            byte[] reply = ("BARQ:" + Build.MODEL).getBytes(StandardCharsets.UTF_8);
            while (!udp.isClosed()) {
                try {
                    DatagramPacket p = new DatagramPacket(buf, buf.length);
                    udp.receive(p);
                    if (new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8).equals("BARQ?")) {
                        udp.send(new DatagramPacket(reply, reply.length, p.getAddress(), p.getPort()));
                    }
                } catch (IOException ignored) {
                }
            }
        }).start();
        new Thread(() -> {
            String result = "توقف الاستقبال";
            try {
                int wrong = 0;
                while (wrong < 5) {
                    try (Socket s = tcp.accept()) {
                        socket = s;
                        s.setSoTimeout(30000);
                        DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
                        DataOutputStream out = new DataOutputStream(s.getOutputStream());
                        boolean ok = in.readUTF().equals(code);
                        out.writeBoolean(ok);
                        if (!ok) { wrong++; continue; }
                        int count = in.readInt();
                        for (int n = 0; n < count; n++) {
                            String name = in.readUTF().replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_");
                            long size = in.readLong();
                            save(in, name, size, (n + 1) + "/" + count + " " + name);
                            addHistory("استقبال: " + name + " — " + mb(size));
                        }
                        out.writeBoolean(true);
                        result = "✅ تم الاستقبال. تجد الملفات في "
                                + (Build.VERSION.SDK_INT >= 29 ? "Download/Barq" : "Android/data/com.nezar.barq/files/Download");
                        break;
                    }
                }
                if (wrong >= 5) result = "محاولات رمز خاطئة كثيرة";
            } catch (Exception e) {
                result = "توقف الاستقبال أو انقطع الاتصال";
            }
            cancel();
            finishWork(result);
        }).start();
    }

    private void save(InputStream in, String name, long size, String label) throws IOException {
        if (Build.VERSION.SDK_INT >= 29) {
            int dot = name.lastIndexOf('.');
            String ext = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
            String mime = ext.equals("apk") ? "application/vnd.android.package-archive"
                    : MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, mime == null ? "application/octet-stream" : mime);
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Barq");
            v.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (uri == null) throw new IOException("no file");
            boolean done = false;
            try {
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    copy(in, out, size, label);
                }
                ContentValues ready = new ContentValues();
                ready.put(MediaStore.MediaColumns.IS_PENDING, 0);
                getContentResolver().update(uri, ready, null, null);
                done = true;
            } finally {
                if (!done) getContentResolver().delete(uri, null, null);
            }
        } else {
            File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            File f = new File(dir, name);
            if (f.exists()) f = new File(dir, System.currentTimeMillis() + "_" + name);
            boolean done = false;
            try {
                try (OutputStream out = new FileOutputStream(f)) {
                    copy(in, out, size, label);
                }
                done = true;
            } finally {
                if (!done) f.delete();
            }
        }
    }

    private void copy(InputStream in, OutputStream out, long size, String label) throws IOException {
        byte[] buf = new byte[65536];
        long done = 0, shown = 0, began = System.currentTimeMillis();
        while (done < size) {
            int n = in.read(buf, 0, (int) Math.min(buf.length, size - done));
            if (n < 0) throw new EOFException();
            out.write(buf, 0, n);
            done += n;
            long now = System.currentTimeMillis();
            if (now - shown > 200 || done == size) {
                shown = now;
                int progress = (int) (done * 1000 / size);
                String speed = mb(done * 1000 / Math.max(1, now - began)) + "/s";
                ui.post(() -> {
                    bar.setProgress(progress);
                    status.setText(label + "\n" + speed);
                });
            }
        }
    }

    private void chooseReceiver() {
        if (items.isEmpty()) {
            toast("اختر ملفاً أولاً");
            return;
        }
        status.setText("جاري البحث…");
        sendButton.setEnabled(false);
        new Thread(() -> {
            Map<String, String> found = new LinkedHashMap<>();
            try (DatagramSocket udp = new DatagramSocket()) {
                udp.setBroadcast(true);
                udp.setSoTimeout(500);
                byte[] ask = "BARQ?".getBytes(StandardCharsets.UTF_8);
                List<InetAddress> targets = new ArrayList<>();
                targets.add(InetAddress.getByName("255.255.255.255"));
                for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                    for (InterfaceAddress a : n.getInterfaceAddresses()) {
                        if (a.getBroadcast() != null) targets.add(a.getBroadcast());
                    }
                }
                for (InetAddress t : targets) {
                    try { udp.send(new DatagramPacket(ask, ask.length, t, FIND_PORT)); } catch (IOException ignored) { }
                }
                long end = System.currentTimeMillis() + 2500;
                byte[] buf = new byte[128];
                while (System.currentTimeMillis() < end) {
                    try {
                        DatagramPacket p = new DatagramPacket(buf, buf.length);
                        udp.receive(p);
                        String s = new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8);
                        if (s.startsWith("BARQ:")) found.put(p.getAddress().getHostAddress(), s.substring(5));
                    } catch (SocketTimeoutException ignored) {
                    }
                }
            } catch (Exception ignored) {
            }
            ui.post(() -> askCode(found));
        }).start();
    }

    private void askCode(Map<String, String> found) {
        sendButton.setEnabled(true);
        if (isFinishing() || busy) return;
        status.setText("");
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        EditText host = new EditText(this);
        host.setHint("عنوان المستقبل");
        for (Map.Entry<String, String> e : found.entrySet()) {
            button(box, "📱 " + e.getValue() + " " + e.getKey(), () -> host.setText(e.getKey()));
        }
        EditText code = new EditText(this);
        code.setHint("الرمز الظاهر عند المستقبل");
        code.setInputType(InputType.TYPE_CLASS_NUMBER);
        box.addView(host);
        box.addView(code);
        new AlertDialog.Builder(this).setTitle(found.isEmpty() ? "اكتب العنوان يدوياً" : "اختر المستلم")
                .setView(box)
                .setPositiveButton("إرسال", (d, w) -> send(host.getText().toString().trim(), code.getText().toString().trim()))
                .setNegativeButton("إلغاء", null).show();
    }

    private void send(String host, String code) {
        if (busy || host.isEmpty()) return;
        start("جاري الاتصال…");
        List<Item> list = new ArrayList<>(items);
        new Thread(() -> {
            String result;
            try (Socket s = new Socket()) {
                socket = s;
                s.connect(new InetSocketAddress(host, PORT), 5000);
                s.setSoTimeout(30000);
                DataOutputStream out = new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));
                DataInputStream in = new DataInputStream(s.getInputStream());
                out.writeUTF(code);
                out.flush();
                if (!in.readBoolean()) {
                    result = "الرمز خاطئ";
                } else {
                    out.writeInt(list.size());
                    for (int n = 0; n < list.size(); n++) {
                        Item item = list.get(n);
                        out.writeUTF(item.name);
                        out.writeLong(item.size);
                        try (InputStream source = item.file != null ? new FileInputStream(item.file)
                                : getContentResolver().openInputStream(item.uri)) {
                            copy(source, out, item.size, (n + 1) + "/" + list.size() + " " + item.name);
                        }
                    }
                    out.flush();
                    if (!in.readBoolean()) throw new IOException("not confirmed");
                    for (Item item : list) addHistory("إرسال: " + item.name + " — " + mb(item.size));
                    result = "✅ تم الإرسال";
                }
            } catch (Exception e) {
                result = "فشل الإرسال. تأكد أن الجوالين على نفس الشبكة";
            }
            finishWork(result);
        }).start();
    }

    private synchronized void addHistory(String line) {
        String old = getPreferences(MODE_PRIVATE).getString("history", "");
        String all = line + "\n" + old;
        if (all.length() > 3000) all = all.substring(0, 3000);
        getPreferences(MODE_PRIVATE).edit().putString("history", all).apply();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }
}
