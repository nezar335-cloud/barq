package com.nezar.barq;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.wifi.WifiManager;
import android.util.Size;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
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
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.MimeTypeMap;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;

public class MainActivity extends Activity {
    private static final int PORT = 8989, FIND_PORT = 8990, PICK = 1;
    private static final int BG = 0xFF0B1016, CARD = 0xFF151E2A, GREEN = 0xFF2FD3A3,
            BLUE = 0xFF4C8DFF, DARK = 0xFF04241A, MUTED = 0xFF8B9BAD;
    private static final String[] AZKAR = {"سبحان الله", "الحمد لله", "لا إله إلا الله", "الله أكبر",
            "أستغفر الله", "سبحان الله وبحمده", "اللهم صلِّ وسلم على نبينا محمد"};

    private static class Item {
        String name; long size; Uri uri; File file; Drawable icon; String[] splits;
    }

    private final List<Item> items = new ArrayList<>();
    private LinearLayout thumbs;
    private Object reservation;
    private final List<Item> apps = new ArrayList<>();
    private final TextView[] tabs = new TextView[5];
    private GridView grid;
    private LinearLayout filePage, panel;
    private View fileScroll;
    private Button chooseButton;
    private TextView summary;
    private String tabType = "";
    private ImageView qrView;
    private AlertDialog askDialog;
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
        getWindow().setStatusBarColor(0xFF12315C);
        getWindow().setNavigationBarColor(CARD);
        LinearLayout root = column();
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(BG);

        LinearLayout head = new LinearLayout(this);
        head.setPadding(dp(20), dp(18), dp(12), dp(22));
        GradientDrawable sky = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF12315C, 0xFF0F6B55});
        float r = dp(28);
        sky.setCornerRadii(new float[]{0, 0, 0, 0, r, r, r, r});
        head.setBackground(sky);
        LinearLayout titles = column();
        text(titles, "⚡ برق", 30).setTextColor(Color.WHITE);
        text(titles, "أسرع طريقة تشارك بها", 13).setTextColor(0xFFCFEEE5);
        head.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        pill(head, "🕘 السجل", () -> new AlertDialog.Builder(this).setTitle("السجل")
                .setMessage(getPreferences(MODE_PRIVATE).getString("history", "لا يوجد شيء بعد"))
                .setPositiveButton("إغلاق", null).show());
        root.addView(head);

        LinearLayout tabBar = new LinearLayout(this);
        tabBar.setPadding(dp(8), dp(10), dp(8), dp(4));
        String[] names = {"تطبيقات", "صور", "فيديو", "صوت", "ملفات"};
        for (int n = 0; n < names.length; n++) {
            final int index = n;
            TextView t = new TextView(this);
            t.setText(names[n]);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(10), 0, dp(10));
            t.setOnClickListener(v -> showTab(index));
            tabs[n] = t;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            lp.setMargins(dp(3), 0, dp(3), 0);
            tabBar.addView(t, lp);
        }
        root.addView(tabBar);

        FrameLayout content = new FrameLayout(this);
        grid = new GridView(this);
        grid.setNumColumns(4);
        grid.setVerticalSpacing(dp(8));
        grid.setPadding(dp(8), dp(8), dp(8), dp(8));
        grid.setAdapter(appAdapter);
        grid.setOnItemClickListener((parent, view, position, id) -> {
            if (busy) return;
            Item app = apps.get(position);
            if (!items.remove(app)) items.add(app);
            showSelected();
        });
        content.addView(grid);

        filePage = column();
        filePage.setPadding(dp(16), dp(12), dp(16), dp(12));
        chooseButton = button(filePage, "", () -> pick(tabType));
        selected = text(filePage, "", 15);
        thumbs = column();
        filePage.addView(thumbs);
        selected.setTextColor(Color.WHITE);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(filePage);
        fileScroll = scroll;
        content.addView(scroll);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));

        panel = column();
        panel.setPadding(dp(16), dp(8), dp(16), dp(8));
        panel.setBackground(shape(CARD));
        status = text(panel, "", 16);
        status.setTextColor(Color.WHITE);
        status.setGravity(Gravity.CENTER);
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setProgressTintList(ColorStateList.valueOf(GREEN));
        panel.addView(bar);
        zikr = text(panel, "", 20);
        zikr.setTextColor(GREEN);
        zikr.setGravity(Gravity.CENTER);
        cancelButton = button(panel, "إلغاء", () -> { if (busy) cancel(); else panel.setVisibility(View.GONE); });
        panel.setVisibility(View.GONE);
        root.addView(panel);

        summary = text(root, "", 13);
        summary.setTextColor(MUTED);
        summary.setGravity(Gravity.CENTER);
        summary.setOnClickListener(v -> { if (!busy) { items.clear(); showSelected(); } });

        LinearLayout bottom = new LinearLayout(this);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setPadding(dp(8), dp(8), dp(8), dp(10));
        bottom.setBackgroundColor(CARD);
        receiveButton = nav(bottom, "⬇\nاستقبال", this::receiveChoice);
        sendButton = nav(bottom, "⬆\nإرسال", this::chooseReceiver);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(GREEN);
        sendButton.setBackground(circle);
        sendButton.setTextColor(DARK);
        LinearLayout.LayoutParams round = new LinearLayout.LayoutParams(dp(84), dp(84));
        round.setMargins(dp(12), 0, dp(12), 0);
        sendButton.setLayoutParams(round);
        nav(bottom, "📷\nتصوير عن بعد", this::camera);
        root.addView(bottom);

        setContentView(root);
        showTab(0);
        showSelected();
        loadApps();
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private void pill(LinearLayout parent, String label, Runnable action) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(Color.WHITE);
        t.setPadding(dp(14), dp(8), dp(14), dp(8));
        t.setBackground(shape(0x33FFFFFF));
        t.setOnClickListener(v -> action.run());
        parent.addView(t, new LinearLayout.LayoutParams(-2, -2));
    }

    private Button nav(LinearLayout parent, String label, Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setTextColor(Color.WHITE);
        b.setBackground(shape(CARD));
        b.setStateListAnimator(null);
        b.setOnClickListener(v -> action.run());
        parent.addView(b, new LinearLayout.LayoutParams(0, dp(68), 1));
        return b;
    }

    private void showTab(int index) {
        String[] types = {"", "image/*", "video/*", "audio/*", "*/*"};
        String[] labels = {"", "＋ اختر صوراً", "＋ اختر فيديو", "＋ اختر صوتاً", "＋ اختر ملفات"};
        tabType = types[index];
        chooseButton.setText(labels[index]);
        grid.setVisibility(index == 0 ? View.VISIBLE : View.GONE);
        fileScroll.setVisibility(index == 0 ? View.GONE : View.VISIBLE);
        for (int n = 0; n < tabs.length; n++) {
            tabs[n].setTextColor(n == index ? DARK : MUTED);
            tabs[n].setBackground(shape(n == index ? GREEN : CARD));
        }
    }

    private void camera() {
        if (busy) return;
        new AlertDialog.Builder(this).setTitle("التصوير عن بعد")
                .setItems(new String[]{"📷 هذا الجوال يصوّر", "👁 هذا الجوال يشاهد ويتحكم"}, (d, which) ->
                        startActivity(new Intent(this, which == 0 ? CameraActivity.class : ViewerActivity.class)))
                .show();
    }

    private void loadApps() {
        new Thread(() -> {
            Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<Item> found = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (ResolveInfo info : getPackageManager().queryIntentActivities(launcher, 0)) {
                ApplicationInfo a = info.activityInfo.applicationInfo;
                if (!seen.add(a.packageName) || (a.flags & ApplicationInfo.FLAG_SYSTEM) != 0) continue;
                Item i = new Item();
                i.file = new File(a.sourceDir);
                i.name = a.loadLabel(getPackageManager()) + ".apk";
                i.size = i.file.length();
                if (a.splitSourceDirs != null) {
                    i.splits = a.splitSourceDirs;
                    for (String path : i.splits) i.size += new File(path).length();
                }
                i.icon = a.loadIcon(getPackageManager());
                found.add(i);
            }
            ui.post(() -> {
                apps.addAll(found);
                appAdapter.notifyDataSetChanged();
            });
        }).start();
    }

    private final BaseAdapter appAdapter = new BaseAdapter() {
        @Override public int getCount() { return apps.size(); }
        @Override public Object getItem(int position) { return apps.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override public View getView(int position, View old, ViewGroup parent) {
            Item app = apps.get(position);
            boolean on = items.contains(app);
            LinearLayout cell = column();
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(dp(4), dp(8), dp(4), dp(8));
            cell.setBackground(shape(on ? 0xFF174A3E : BG));
            ImageView icon = new ImageView(MainActivity.this);
            icon.setImageDrawable(app.icon);
            cell.addView(icon, new LinearLayout.LayoutParams(dp(52), dp(52)));
            TextView name = text(cell, (on ? "✓ " : "") + app.name.substring(0, app.name.length() - 4), 12);
            name.setTextColor(Color.WHITE);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setGravity(Gravity.CENTER);
            name.setPadding(0, dp(4), 0, 0);
            TextView size = text(cell, mb(app.size), 11);
            size.setTextColor(MUTED);
            size.setGravity(Gravity.CENTER);
            size.setPadding(0, 0, 0, 0);
            return cell;
        }
    };

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable shape(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(20));
        return d;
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
        showPreviews();
        long total = 0;
        StringBuilder s = new StringBuilder();
        for (Item i : items) {
            total += i.size;
        }
        selected.setText(s);
        summary.setText(items.isEmpty() ? "اختر ما تريد إرساله"
                : "المحدد: " + items.size() + " — " + mb(total) + "   ✕ مسح");
        appAdapter.notifyDataSetChanged();
    }

    private void showPreviews() {
        if (thumbs == null) return;
        thumbs.removeAllViews();
        for (Item item : items) {
            if (item.uri == null) continue;
            LinearLayout line = new LinearLayout(this);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPadding(0, dp(4), 0, dp(4));
            ImageView image = new ImageView(this);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setBackground(shape(CARD));
            line.addView(image, new LinearLayout.LayoutParams(dp(64), dp(64)));
            TextView label = new TextView(this);
            label.setText(item.name + "\n" + mb(item.size));
            label.setTextColor(Color.WHITE);
            label.setPadding(dp(12), 0, dp(12), 0);
            line.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
            thumbs.addView(line);
            if (Build.VERSION.SDK_INT >= 29) {
                new Thread(() -> {
                    try {
                        Bitmap b = getContentResolver().loadThumbnail(item.uri, new Size(200, 200), null);
                        ui.post(() -> image.setImageBitmap(b));
                    } catch (Exception ignored) {
                    }
                }).start();
            }
        }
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
        String[] scanned = Qr.result(request, result, data);
        if (scanned != null) {
            if (askDialog != null) askDialog.dismiss();
            send(scanned[0], scanned[1]);
            return;
        }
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

    private void start(String message) {
        busy = true;
        panel.setVisibility(View.VISIBLE);
        cancelButton.setText("إلغاء");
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
            stopHotspot();
            if (qrView != null) { panel.removeView(qrView); qrView = null; }
            status.setText(message);
            ui.removeCallbacks(nextZikr);
            zikr.setText("الحمد لله");
            sendButton.setEnabled(true);
            receiveButton.setEnabled(true);
            cancelButton.setText("إغلاق");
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
        stopHotspot();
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

    private void receiveChoice() {
        if (busy) return;
        new AlertDialog.Builder(this).setTitle("الاستقبال")
                .setItems(new String[]{"📶 الجوالين على نفس الشبكة", "📡 بدون شبكة (هذا الجوال يفتح نقطة اتصال)"},
                        (d, which) -> { if (which == 0) receive(); else hotspot(); })
                .show();
    }

    private String[] hotspotPermissions() {
        return Build.VERSION.SDK_INT >= 33 ? new String[]{"android.permission.NEARBY_WIFI_DEVICES"}
                : new String[]{"android.permission.ACCESS_FINE_LOCATION"};
    }

    private void hotspot() {
        if (Build.VERSION.SDK_INT < 26) {
            toast("افتح نقطة الاتصال من الإعدادات ثم استقبل");
            return;
        }
        if (checkSelfPermission(hotspotPermissions()[0]) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(hotspotPermissions(), 7);
            return;
        }
        stopHotspot();
        try {
            ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE))
                    .startLocalOnlyHotspot(new WifiManager.LocalOnlyHotspotCallback() {
                @Override
                @SuppressWarnings("deprecation")
                public void onStarted(WifiManager.LocalOnlyHotspotReservation r) {
                    reservation = r;
                    String name, password;
                    if (Build.VERSION.SDK_INT >= 30) {
                        name = r.getSoftApConfiguration().getSsid();
                        password = r.getSoftApConfiguration().getPassphrase();
                    } else {
                        name = r.getWifiConfiguration().SSID;
                        password = r.getWifiConfiguration().preSharedKey;
                    }
                    String net = "من الجوال الآخر اتصل بالواي فاي:\n" + name + "\nكلمة السر: " + password;
                    ui.postDelayed(() -> {
                        receive();
                        status.setText(net + "\n\n" + status.getText());
                    }, 1500);
                }

                @Override public void onFailed(int reason) {
                    toast("تعذر فتح نقطة الاتصال. أطفئ نقطة اتصال الجوال وحاول");
                }
            }, ui);
        } catch (Exception e) {
            toast("تعذر فتح نقطة الاتصال. شغّل الموقع (GPS) وحاول");
        }
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        if (request == 7 && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) hotspot();
    }

    private void stopHotspot() {
        if (Build.VERSION.SDK_INT >= 26 && reservation != null) {
            ((WifiManager.LocalOnlyHotspotReservation) reservation).close();
            reservation = null;
        }
    }

    private void receive() {
        if (busy) return;
        String code = String.valueOf(100000 + new SecureRandom().nextInt(900000));
        start("الرمز: " + code + "\nالعنوان: " + addresses() + "\nبانتظار المرسل…");
        try {
            server = new ServerSocket(PORT);
            finder = new DatagramSocket(FIND_PORT);
        } catch (IOException e) {
            cancel();
            finishWork("تعذر بدء الاستقبال");
            return;
        }
        qrView = Qr.image(this, code);
        panel.addView(qrView, 1);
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
            Map<String, List<File>> bundles = new LinkedHashMap<>();
            try {
                int wrong = 0;
                while (wrong < 5) {
                    try (Socket s = tcp.accept()) {
                        socket = s;
                        s.setSoTimeout(30000);
                        Secure.Link link = Secure.server(s, code);
                        if (link == null) { wrong++; continue; }
                        int count = link.in.readInt();
                        for (int n = 0; n < count; n++) receiveOne(link, (n + 1) + "/" + count, bundles);
                        link.out.writeBoolean(true);
                        link.out.flush();
                        result = "✅ تم الاستقبال. تجد الملفات في "
                                + (Build.VERSION.SDK_INT >= 29 ? "Download/Barq" : "Android/data/com.nezar.barq/files/Download");
                        break;
                    }
                }
                if (wrong >= 5) result = "محاولات رمز خاطئة كثيرة";
            } catch (Exception e) {
                result = "انقطع النقل. أعد الإرسال وسيكمل من حيث وقف";
            }
            cancel();
            finishWork(result);
            if (result.startsWith("✅") && !bundles.isEmpty()) ui.post(() -> offerInstall(bundles));
        }).start();
    }

    private static String clean(String name) {
        String s = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_");
        return s.isEmpty() || s.equals(".") || s.equals("..") ? "file" : s;
    }

    /** Name "App.apks/part.apk" is one part of a split app. */
    private void receiveOne(Secure.Link link, String number, Map<String, List<File>> bundles) throws Exception {
        String name = link.in.readUTF(), id = link.in.readUTF();
        long size = link.in.readLong();
        int slash = name.indexOf(".apks/");
        String bundle = slash < 0 ? null : clean(name.substring(0, slash));
        String file = clean(slash < 0 ? name : name.substring(slash + 6));
        StringBuilder key = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(id.getBytes(StandardCharsets.UTF_8))) {
            key.append(String.format(Locale.US, "%02x", b));
        }
        File part = new File(getExternalFilesDir("partial"), key.toString());
        long have = part.exists() && part.length() <= size ? part.length() : 0;
        link.out.writeLong(have);
        link.out.flush();
        try (OutputStream out = new FileOutputStream(part, have > 0)) {
            copy(link.in, out, size - have, number + " " + file);
        }
        if (bundle != null) {
            File dir = new File(new File(getCacheDir(), "apks"), bundle);
            dir.mkdirs();
            File target = new File(dir, file);
            try (InputStream in = new FileInputStream(part); OutputStream out = new FileOutputStream(target)) {
                copy(in, out, size, "تجهيز " + bundle);
            }
            if (!bundles.containsKey(bundle)) bundles.put(bundle, new ArrayList<>());
            bundles.get(bundle).add(target);
        } else {
            try (InputStream in = new FileInputStream(part)) {
                save(in, file, size, "حفظ " + file);
            }
        }
        part.delete();
        addHistory("استقبال: " + file + " — " + mb(size));
    }

    private void offerInstall(Map<String, List<File>> bundles) {
        for (Map.Entry<String, List<File>> e : bundles.entrySet()) {
            new AlertDialog.Builder(this).setTitle("تثبيت " + e.getKey())
                    .setMessage("ثبّت فقط ما وصلك من شخص تثق به")
                    .setPositiveButton("ثبّت", (d, w) -> install(e.getValue()))
                    .setNegativeButton("لاحقاً", null).show();
        }
    }

    private void install(List<File> parts) {
        new Thread(() -> {
            try {
                PackageInstaller installer = getPackageManager().getPackageInstaller();
                int id = installer.createSession(new PackageInstaller.SessionParams(
                        PackageInstaller.SessionParams.MODE_FULL_INSTALL));
                try (PackageInstaller.Session session = installer.openSession(id)) {
                    for (File f : parts) {
                        try (InputStream in = new FileInputStream(f);
                             OutputStream out = session.openWrite(f.getName(), 0, f.length())) {
                            copy(in, out, f.length(), "تثبيت");
                            session.fsync(out);
                        }
                    }
                    Intent back = new Intent(this, MainActivity.class).setAction("barq.INSTALL");
                    PendingIntent done = PendingIntent.getActivity(this, id, back,
                            Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                    session.commit(done.getIntentSender());
                }
            } catch (Exception e) {
                ui.post(() -> toast("تعذر التثبيت"));
            }
        }).start();
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (!"barq.INSTALL".equals(intent.getAction())) return;
        int state = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999);
        if (state == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) startActivity(confirm);
        } else {
            toast(state == PackageInstaller.STATUS_SUCCESS ? "✅ تم التثبيت" : "لم يتم التثبيت");
        }
    }

    private void chooseReceiver() {
        if (items.isEmpty()) {
            toast("اختر ملفاً أولاً");
            return;
        }
        panel.setVisibility(View.VISIBLE);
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
        panel.setVisibility(View.GONE);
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
        button(box, "📷 امسح رمز QR من المستقبل", () -> Qr.scan(this));
        box.addView(host);
        box.addView(code);
        askDialog = new AlertDialog.Builder(this).setTitle(found.isEmpty() ? "اكتب العنوان يدوياً" : "اختر المستلم")
                .setView(box)
                .setPositiveButton("إرسال", (d, w) -> send(host.getText().toString().trim(), code.getText().toString().trim()))
                .setNegativeButton("إلغاء", null).show();
    }

    private static class Part {
        String name, id; long size; Uri uri; File file;
    }

    private static List<Part> parts(List<Item> list) {
        List<Part> out = new ArrayList<>();
        for (Item item : list) {
            if (item.splits == null) {
                Part p = new Part();
                p.name = item.name;
                p.size = item.size;
                p.uri = item.uri;
                p.file = item.file;
                p.id = p.name + "|" + p.size + "|" + (p.file != null ? p.file.lastModified() : p.uri.toString());
                out.add(p);
                continue;
            }
            List<File> files = new ArrayList<>();
            files.add(item.file);
            for (String path : item.splits) files.add(new File(path));
            String app = item.name.substring(0, item.name.length() - 4).replace('/', '_');
            for (File f : files) {
                Part p = new Part();
                p.name = app + ".apks/" + f.getName();
                p.size = f.length();
                p.file = f;
                p.id = p.name + "|" + p.size + "|" + f.lastModified();
                out.add(p);
            }
        }
        return out;
    }

    private void send(String host, String code) {
        if (busy || host.isEmpty()) return;
        if (items.isEmpty()) {
            toast("اختر ملفاً أولاً");
            return;
        }
        start("جاري الاتصال…");
        List<Item> list = new ArrayList<>(items);
        new Thread(() -> {
            String result;
            try (Socket s = new Socket()) {
                socket = s;
                s.connect(new InetSocketAddress(host, PORT), 5000);
                s.setSoTimeout(120000);
                Secure.Link link = Secure.client(s, code);
                if (link == null) {
                    result = "الرمز خاطئ";
                } else {
                    List<Part> all = parts(list);
                    link.out.writeInt(all.size());
                    for (int n = 0; n < all.size(); n++) {
                        Part part = all.get(n);
                        link.out.writeUTF(part.name);
                        link.out.writeUTF(part.id);
                        link.out.writeLong(part.size);
                        link.out.flush();
                        long have = link.in.readLong();
                        if (have < 0 || have > part.size) throw new IOException("bad offset");
                        try (InputStream source = part.file != null ? new FileInputStream(part.file)
                                : getContentResolver().openInputStream(part.uri)) {
                            byte[] skip = new byte[65536];
                            for (long left = have; left > 0; ) {
                                int r = source.read(skip, 0, (int) Math.min(skip.length, left));
                                if (r < 0) throw new EOFException();
                                left -= r;
                            }
                            copy(source, link.out, part.size - have, (n + 1) + "/" + all.size() + " " + part.name);
                        }
                        link.out.flush();
                    }
                    if (!link.in.readBoolean()) throw new IOException("not confirmed");
                    for (Item item : list) addHistory("إرسال: " + item.name + " — " + mb(item.size));
                    result = "✅ تم الإرسال";
                }
            } catch (Exception e) {
                result = "انقطع النقل. اضغط إرسال مرة ثانية ليكمل";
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
