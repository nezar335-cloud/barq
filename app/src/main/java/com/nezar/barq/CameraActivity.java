package com.nezar.barq;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.graphics.YuvImage;
import android.hardware.Camera;
import android.os.Build;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.security.SecureRandom;
import java.util.concurrent.atomic.AtomicBoolean;

/** The phone that films. It streams only while this screen is open and visible. */
@SuppressWarnings("deprecation")
public class CameraActivity extends Activity implements SurfaceHolder.Callback {
    static final int PORT = 8991, FIND_PORT = 8992;

    private final String code = String.valueOf(100000 + new SecureRandom().nextInt(900000));
    private final AtomicBoolean sending = new AtomicBoolean();
    private SurfaceHolder holder;
    private TextView info;
    private View qr;
    private Camera camera;
    private int cameraId;
    private volatile int rotation;
    private volatile DataOutputStream out;
    private volatile Socket client;
    private ServerSocket server;
    private DatagramSocket finder;
    private boolean surfaceReady;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        SurfaceView preview = new SurfaceView(this);
        holder = preview.getHolder();
        holder.addCallback(this);
        root.addView(preview, new FrameLayout.LayoutParams(-1, -1));
        info = new TextView(this);
        info.setTextColor(Color.WHITE);
        info.setTextSize(18);
        info.setGravity(Gravity.CENTER);
        info.setPadding(30, 60, 30, 30);
        info.setBackgroundColor(0x99000000);
        root.addView(info, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
        root.addView(Qr.image(this, code), new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        qr = root.getChildAt(root.getChildCount() - 1);
        setContentView(root);
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, 1);
        }
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) open();
        else finish();
    }

    @Override public void surfaceCreated(SurfaceHolder h) { surfaceReady = true; open(); }
    @Override public void surfaceChanged(SurfaceHolder h, int f, int w, int height) { }
    @Override public void surfaceDestroyed(SurfaceHolder h) { surfaceReady = false; release(); }

    @Override
    protected void onStart() {
        super.onStart();
        try {
            server = new ServerSocket(PORT);
            finder = new DatagramSocket(FIND_PORT);
        } catch (IOException e) {
            Toast.makeText(this, "تعذر بدء الكاميرا", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        Net.answer(finder, Build.MODEL);
        ServerSocket s = server;
        new Thread(() -> serve(s)).start();
        waiting();
    }

    @Override
    protected void onStop() {
        super.onStop();
        release();
        try { if (server != null) server.close(); } catch (IOException ignored) { }
        try { if (client != null) client.close(); } catch (IOException ignored) { }
        if (finder != null) finder.close();
    }

    private void waiting() {
        qr.setVisibility(View.VISIBLE);
        info.setText("📷 هذا الجوال يصوّر\nالرمز: " + code + "\nالعنوان: " + Net.addresses());
    }

    private void serve(ServerSocket s) {
        int wrong = 0;
        while (!s.isClosed() && wrong < 5) {
            try (Socket c = s.accept()) {
                c.setSoTimeout(15000);
                DataInputStream in = new DataInputStream(c.getInputStream());
                DataOutputStream o = new DataOutputStream(new BufferedOutputStream(c.getOutputStream()));
                boolean ok = in.readUTF().equals(code);
                o.writeBoolean(ok);
                o.flush();
                if (!ok) { wrong++; continue; }
                c.setSoTimeout(0);
                client = c;
                out = o;
                runOnUiThread(() -> { qr.setVisibility(View.GONE); info.setText("🔴 البث يعمل، الطرف الآخر يشاهد الآن"); });
                while (true) {
                    int command = in.readByte();
                    runOnUiThread(() -> handle(command));
                }
            } catch (IOException ignored) {
            }
            out = null;
            client = null;
            if (!s.isClosed()) runOnUiThread(this::waiting);
        }
    }

    private void handle(int command) {
        if (camera == null) return;
        try {
            if (command == 1) {
                camera.takePicture(null, null, (data, cam) -> {
                    int turn = rotation;
                    new Thread(() -> write(2, turn, data)).start();
                    cam.startPreview();
                });
            } else if (command == 2 && Camera.getNumberOfCameras() > 1) {
                release();
                cameraId = (cameraId + 1) % Camera.getNumberOfCameras();
                open();
            } else if (command == 3) {
                Camera.Parameters p = camera.getParameters();
                if (p.getSupportedFlashModes() != null && p.getSupportedFlashModes().contains("torch")) {
                    p.setFlashMode("torch".equals(p.getFlashMode()) ? "off" : "torch");
                    camera.setParameters(p);
                }
            }
        } catch (RuntimeException e) {
            Toast.makeText(this, "الكاميرا لم تستجب", Toast.LENGTH_SHORT).show();
        }
    }

    private void write(int type, int turn, byte[] data) {
        DataOutputStream o = out;
        if (o == null) return;
        try {
            synchronized (o) {
                o.writeByte(type);
                o.writeInt(turn);
                o.writeInt(data.length);
                o.write(data);
                o.flush();
            }
        } catch (IOException ignored) {
        }
    }

    private void open() {
        if (camera != null || !surfaceReady
                || checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return;
        try {
            camera = Camera.open(cameraId);
            Camera.CameraInfo ci = new Camera.CameraInfo();
            Camera.getCameraInfo(cameraId, ci);
            rotation = ci.orientation;
            camera.setDisplayOrientation(ci.facing == Camera.CameraInfo.CAMERA_FACING_FRONT
                    ? (360 - ci.orientation) % 360 : ci.orientation);
            Camera.Parameters p = camera.getParameters();
            Camera.Size live = best(p.getSupportedPreviewSizes(), 1280);
            Camera.Size photo = best(p.getSupportedPictureSizes(), 2600);
            p.setPreviewSize(live.width, live.height);
            p.setPictureSize(photo.width, photo.height);
            p.setPreviewFormat(ImageFormat.NV21);
            p.setJpegQuality(95);
            if (p.getSupportedFocusModes().contains("continuous-picture")) p.setFocusMode("continuous-picture");
            camera.setParameters(p);
            int size = live.width * live.height * 3 / 2;
            camera.addCallbackBuffer(new byte[size]);
            camera.addCallbackBuffer(new byte[size]);
            final int width = live.width, height = live.height;
            camera.setPreviewCallbackWithBuffer((data, cam) -> {
                if (out != null && sending.compareAndSet(false, true)) {
                    byte[] frame = data.clone();
                    int turn = rotation;
                    new Thread(() -> {
                        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
                        new YuvImage(frame, ImageFormat.NV21, width, height, null)
                                .compressToJpeg(new Rect(0, 0, width, height), 75, jpeg);
                        write(1, turn, jpeg.toByteArray());
                        sending.set(false);
                    }).start();
                }
                cam.addCallbackBuffer(data);
            });
            camera.setPreviewDisplay(holder);
            camera.startPreview();
        } catch (Exception e) {
            release();
            Toast.makeText(this, "تعذر فتح الكاميرا", Toast.LENGTH_LONG).show();
        }
    }

    private static Camera.Size best(java.util.List<Camera.Size> sizes, int maxWidth) {
        Camera.Size pick = null, small = sizes.get(0);
        for (Camera.Size s : sizes) {
            if (s.width * s.height < small.width * small.height) small = s;
            if (s.width <= maxWidth && (pick == null || s.width * s.height > pick.width * pick.height)) pick = s;
        }
        return pick != null ? pick : small;
    }

    private void release() {
        if (camera == null) return;
        camera.setPreviewCallbackWithBuffer(null);
        camera.stopPreview();
        camera.release();
        camera = null;
    }
}
