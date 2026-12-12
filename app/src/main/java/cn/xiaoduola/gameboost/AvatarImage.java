package cn.xiaoduola.gameboost;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.util.Base64;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/** Bounded, oriented input and metadata-free avatar output. */
final class AvatarImage {
    static Bitmap read(ContentResolver resolver, Uri uri) throws Exception {
        if (uri == null || !"content".equals(uri.getScheme())) throw new IllegalArgumentException("请选择相册中的图片");
        byte[] raw;
        try (InputStream input = resolver.openInputStream(uri); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            if (input == null) throw new IllegalArgumentException("无法读取这张图片");
            byte[] block = new byte[8192]; int count;
            while ((count = input.read(block)) != -1) {
                if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException();
                if (bytes.size() + count > 10 * 1024 * 1024) throw new IllegalArgumentException("图片过大，请选择10MB以内的图片");
                bytes.write(block, 0, count);
            }
            raw = bytes.toByteArray();
        } catch (SecurityException e) {
            throw new IllegalArgumentException("照片授权已失效，请返回相册重新选择", e);
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options(); bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(raw, 0, raw.length, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || bounds.outWidth > 30000 || bounds.outHeight > 30000)
            throw new IllegalArgumentException("图片格式或尺寸无效");
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / options.inSampleSize > 1536) options.inSampleSize *= 2;
        Bitmap decoded = BitmapFactory.decodeByteArray(raw, 0, raw.length, options);
        if (decoded == null) throw new IllegalArgumentException("无法解码这张图片");
        try {
            Matrix matrix = new Matrix();
            try {
                ExifInterface exif = new ExifInterface(new ByteArrayInputStream(raw));
                int orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                switch (orientation) {
                    case ExifInterface.ORIENTATION_ROTATE_90: matrix.postRotate(90); break;
                    case ExifInterface.ORIENTATION_ROTATE_180: matrix.postRotate(180); break;
                    case ExifInterface.ORIENTATION_ROTATE_270: matrix.postRotate(270); break;
                    case ExifInterface.ORIENTATION_FLIP_HORIZONTAL: matrix.postScale(-1, 1); break;
                    case ExifInterface.ORIENTATION_FLIP_VERTICAL: matrix.postScale(1, -1); break;
                    case ExifInterface.ORIENTATION_TRANSPOSE: matrix.postRotate(90); matrix.postScale(-1, 1); break;
                    case ExifInterface.ORIENTATION_TRANSVERSE: matrix.postRotate(270); matrix.postScale(-1, 1); break;
                    default: break;
                }
            } catch (java.io.IOException ignored) { }
            if (matrix.isIdentity()) return decoded;
            Bitmap oriented = Bitmap.createBitmap(decoded, 0, 0, decoded.getWidth(), decoded.getHeight(), matrix, true);
            if (oriented != decoded) decoded.recycle();
            return oriented;
        } catch (Exception e) { decoded.recycle(); throw e; }
    }

    static String encode(Bitmap cropped) {
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        cropped.compress(Bitmap.CompressFormat.JPEG, 80, jpeg);
        String encoded = "data:image/jpeg;base64," + Base64.encodeToString(jpeg.toByteArray(), Base64.NO_WRAP);
        if (encoded.length() > 96 * 1024) throw new IllegalArgumentException("图片压缩后仍过大，请选择其他图片");
        return encoded;
    }

    private AvatarImage() { }
}
