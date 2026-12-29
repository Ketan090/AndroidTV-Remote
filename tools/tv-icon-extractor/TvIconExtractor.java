package com.smarttvremote.iconx;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Looper;

import java.lang.reflect.Method;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.FileOutputStream;

/**
 * Tiny shell-side helper pushed to the TV's /data/local/tmp and run with
 * app_process (the same technique scrcpy uses for its server). It asks the
 * TV's own PackageManager for each app's launcher icon, renders it to a small
 * PNG and writes all icons into one bundle file that the phone pulls in a
 * single small ADB transfer.
 *
 * This file is compiled once with javac + d8 and committed as
 * app/src/main/assets/tv_icon_extractor.dex. Nothing is installed on the TV.
 *
 * Bundle format (big-endian):
 *   "STVI"                     4 bytes magic
 *   repeated records until EOF:
 *     int32  package name length
 *     bytes  package name (UTF-8)
 *     int32  PNG length
 *     bytes  PNG data
 */
public final class TvIconExtractor {

    private static final int MAGIC = 0x53545649; // STVI

    public static void main(String[] args) {
        if (args.length < 3) {
            System.err.println("usage: TvIconExtractor <out> <size> <package>...");
            System.exit(2);
        }
        String outPath = args[0];
        int size = 96;
        try {
            size = Integer.parseInt(args[1]);
        } catch (NumberFormatException ignored) {
            // keep default
        }
        if (size < 16 || size > 256) size = 96;

        int ok = 0;
        int total = args.length - 2;
        try {
            Looper.prepareMainLooper();
            // Hidden framework API, reached with reflection so this compiles
            // against the public android.jar stubs. Works on Android 8-14.
            Class<?> activityThread = Class.forName("android.app.ActivityThread");
            Method systemMain = activityThread.getMethod("systemMain");
            Object thread = systemMain.invoke(null);
            Context context = (Context) activityThread.getMethod("getSystemContext").invoke(thread);
            PackageManager pm = context.getPackageManager();

            DataOutputStream out = new DataOutputStream(
                    new BufferedOutputStream(new FileOutputStream(outPath)));
            out.writeInt(MAGIC);
            for (int i = 2; i < args.length; i++) {
                String pkg = args[i];
                try {
                    Drawable drawable = pm.getApplicationIcon(pkg);
                    if (drawable == null) {
                        System.out.println("FAIL " + pkg + " no icon");
                        continue;
                    }
                    Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                    Canvas canvas = new Canvas(bitmap);
                    drawable.setBounds(0, 0, size, size);
                    drawable.draw(canvas);
                    ByteArrayOutputStream png = new ByteArrayOutputStream();
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, png);
                    bitmap.recycle();

                    byte[] name = pkg.getBytes("UTF-8");
                    byte[] bytes = png.toByteArray();
                    out.writeInt(name.length);
                    out.write(name);
                    out.writeInt(bytes.length);
                    out.write(bytes);
                    ok++;
                    System.out.println("OK " + pkg);
                } catch (Throwable t) {
                    System.out.println("FAIL " + pkg + " " + t.getClass().getSimpleName());
                }
            }
            out.flush();
            out.close();
            System.out.println("DONE " + ok + "/" + total);
            System.out.flush();
        } catch (Throwable t) {
            System.err.println("FATAL " + t);
            System.exit(1);
        }
        System.exit(0);
    }
}
