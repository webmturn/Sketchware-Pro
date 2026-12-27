package pro.sketchware.graphics;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.util.Log;
import androidx.exifinterface.media.ExifInterface;
import java.io.FileOutputStream;
import java.io.IOException;

public class BitmapUtil {
    private static final int SAVED_IMAGE_SIZE_PX = 512;

    public static int calculateSampleSize(
            BitmapFactory.Options options, int targetWidth, int targetHeight) {
        int imageWidth = options.outWidth;
        int imageHeight = options.outHeight;
        int sampleSize = 1;
        if (imageHeight > targetHeight || imageWidth > targetWidth) {
            int halfHeight = imageHeight / 2;
            int halfWidth = imageWidth / 2;
            while (halfHeight / sampleSize >= targetHeight
                    && halfWidth / sampleSize >= targetWidth) {
                sampleSize *= 2;
            }
        }
        return sampleSize;
    }

    public static Bitmap scaleAndRotateBitmap(
            Bitmap bitmap, int rotationDegrees, int scaleX, int scaleY) {
        if (rotationDegrees == 0 && scaleX == 1 && scaleY == 1) return bitmap;
        Matrix matrix = new Matrix();
        matrix.setScale(scaleX, scaleY);
        matrix.postRotate(rotationDegrees);
        return Bitmap.createBitmap(
                bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, false);
    }

    public static Bitmap decodeWithSampleSize(String filePath, int sampleSize) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sampleSize;
        return BitmapFactory.decodeFile(filePath, options);
    }

    public static Bitmap decodeSampledBitmap(String filePath, int targetWidth, int targetHeight) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(filePath, options);
        options.inSampleSize = calculateSampleSize(options, targetWidth, targetHeight);
        options.inJustDecodeBounds = false;
        return BitmapFactory.decodeFile(filePath, options);
    }

    public static Bitmap decodeUprightBitmap(String path, int targetSize) {
        Bitmap bitmap = decodeSampledBitmap(path, targetSize, targetSize);
        if (bitmap == null) return null;
        try {
            var exif = new ExifInterface(path);
            return scaleAndRotateBitmap(
                    bitmap, exif.getRotationDegrees(), exif.isFlipped() ? -1 : 1, 1);
        } catch (IOException e) {
            Log.w("BitmapUtil", "Could not read image orientation: " + path, e);
            return bitmap;
        }
    }

    public static void processAndSaveBitmap(
            String sourcePath, String destinationPath, int rotationDegrees, int scaleX, int scaleY)
            throws IOException {
        Bitmap bitmap = decodeUprightBitmap(sourcePath, SAVED_IMAGE_SIZE_PX);
        if (bitmap == null) {
            throw new IOException("Failed to decode bitmap: " + sourcePath);
        }
        Bitmap result = scaleAndRotateBitmap(bitmap, rotationDegrees, scaleX, scaleY);
        try (FileOutputStream fos = new FileOutputStream(destinationPath)) {
            if (!result.compress(Bitmap.CompressFormat.PNG, 100, fos)) {
                throw new IOException("Failed to encode bitmap: " + destinationPath);
            }
            fos.flush();
        } finally {
            result.recycle();
        }
    }
}
