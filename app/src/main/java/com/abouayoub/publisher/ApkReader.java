package com.abouayoub.publisher;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;

public class ApkReader {
    public static class ApkMetadata {
        public final File apkFile;
        public final String packageName;
        public final String appName;
        public final String versionName;
        public final int versionCode;
        public final long sizeBytes;
        public final String sizeFormatted;
        public final String suggestedId;
        public final String suggestedTag;
        public final Bitmap iconBitmap;

        public ApkMetadata(
                File apkFile,
                String packageName,
                String appName,
                String versionName,
                int versionCode,
                long sizeBytes,
                String sizeFormatted,
                String suggestedId,
                String suggestedTag,
                Bitmap iconBitmap
        ) {
            this.apkFile = apkFile;
            this.packageName = packageName;
            this.appName = appName;
            this.versionName = versionName;
            this.versionCode = versionCode;
            this.sizeBytes = sizeBytes;
            this.sizeFormatted = sizeFormatted;
            this.suggestedId = suggestedId;
            this.suggestedTag = suggestedTag;
            this.iconBitmap = iconBitmap;
        }
    }

    public static ApkMetadata readApk(Context context, Uri uri) throws IOException {
        File outFile = new File(context.getCacheDir(), "selected_upload.apk");
        try (InputStream is = context.getContentResolver().openInputStream(uri);
             FileOutputStream fos = new FileOutputStream(outFile)) {
            if (is == null) {
                throw new IOException("تعذر فتح ملف APK المحدد");
            }
            byte[] buf = new byte[32 * 1024];
            int n;
            while ((n = is.read(buf)) != -1) {
                fos.write(buf, 0, n);
            }
            fos.flush();
        }

        PackageManager pm = context.getPackageManager();
        PackageInfo info;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            info = pm.getPackageArchiveInfo(outFile.getAbsolutePath(), PackageManager.PackageInfoFlags.of(0));
        } else {
            info = pm.getPackageArchiveInfo(outFile.getAbsolutePath(), 0);
        }
        if (info == null || info.applicationInfo == null) {
            throw new IOException("الملف المختار ليس ملف APK صالحاً");
        }

        ApplicationInfo appInfo = info.applicationInfo;
        appInfo.sourceDir = outFile.getAbsolutePath();
        appInfo.publicSourceDir = outFile.getAbsolutePath();

        CharSequence labelSeq = pm.getApplicationLabel(appInfo);
        String appName = labelSeq != null ? labelSeq.toString().trim() : info.packageName;
        String versionName = info.versionName != null && !info.versionName.isEmpty() ? info.versionName : "1.0";
        long longVer = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ? info.getLongVersionCode()
                : info.versionCode;
        int versionCode = (int) Math.max(1, longVer);

        Drawable iconDrawable = null;
        try {
            iconDrawable = pm.getApplicationIcon(appInfo);
        } catch (Exception ignored) { }
        Bitmap iconBitmap = drawableToBitmap(iconDrawable, 192);

        long sizeBytes = outFile.length();
        String sizeFormatted = formatSize(sizeBytes);
        String suggestedId = buildSuggestedId(info.packageName);
        String safeVer = versionName.replaceAll("[^a-zA-Z0-9._-]", "_");
        String suggestedTag = suggestedId + "-v" + safeVer;

        return new ApkMetadata(
                outFile,
                info.packageName,
                appName,
                versionName,
                versionCode,
                sizeBytes,
                sizeFormatted,
                suggestedId,
                suggestedTag,
                iconBitmap
        );
    }

    public static Bitmap decodeCustomIcon(Context context, Uri uri) throws IOException {
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is == null) {
                throw new IOException("تعذر فتح الصورة المحددة");
            }
            Bitmap decoded = BitmapFactory.decodeStream(is);
            if (decoded == null) {
                throw new IOException("تعذر قراءة الصورة المختارة");
            }
            int size = 256;
            if (decoded.getWidth() > size || decoded.getHeight() > size) {
                float scale = Math.min((float) size / decoded.getWidth(), (float) size / decoded.getHeight());
                int w = Math.max(1, Math.round(decoded.getWidth() * scale));
                int h = Math.max(1, Math.round(decoded.getHeight() * scale));
                Bitmap scaled = Bitmap.createScaledBitmap(decoded, w, h, true);
                if (scaled != decoded) {
                    decoded.recycle();
                }
                return scaled;
            }
            return decoded;
        }
    }

    public static byte[] bitmapToPngBytes(Bitmap bitmap) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        return out.toByteArray();
    }

    public static String formatSize(long bytes) {
        double mb = bytes / (1024.0 * 1024.0);
        if (mb >= 1.0) {
            return String.format(Locale.US, "%.1f MB", mb);
        }
        double kb = bytes / 1024.0;
        return String.format(Locale.US, "%.0f KB", Math.max(1.0, kb));
    }

    public static String sanitizeId(String raw) {
        String s = raw == null ? "" : raw.trim().toLowerCase(Locale.US);
        s = s.replaceAll("[^a-z0-9_-]", "_").replaceAll("_+", "_");
        s = s.replaceAll("^_+|_+$", "");
        return s.isEmpty() ? "app" : s;
    }

    private static String buildSuggestedId(String packageName) {
        if (packageName == null || packageName.isEmpty()) {
            return "app";
        }
        String[] parts = packageName.split("\\.");
        return sanitizeId(parts[parts.length - 1]);
    }

    private static Bitmap drawableToBitmap(Drawable drawable, int targetSize) {
        if (drawable == null) {
            return null;
        }
        if (drawable instanceof BitmapDrawable) {
            Bitmap bm = ((BitmapDrawable) drawable).getBitmap();
            if (bm != null) {
                return Bitmap.createScaledBitmap(bm, targetSize, targetSize, true);
            }
        }
        Bitmap bitmap = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        drawable.setBounds(0, 0, canvas.getWidth(), canvas.getHeight());
        drawable.draw(canvas);
        return bitmap;
    }
}
