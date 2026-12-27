package pro.sketchware.util.io;

import android.content.ContentUris;
import android.content.Context;
import android.net.Uri;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.util.Log;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

public final class UriPathResolver {
    private static final int MAX_CACHE_NAME_LENGTH = 80;

    private UriPathResolver() {}

    public static String resolve(Context context, Uri uri) {
        if ("file".equalsIgnoreCase(uri.getScheme())) return uri.getPath();
        String path =
                DocumentsContract.isDocumentUri(context, uri)
                        ? documentPath(context, uri)
                        : queryColumn(context, uri, MediaStore.MediaColumns.DATA);
        if (path != null && new File(path).canRead()) return path;
        return copyUriToCache(context, uri);
    }

    private static String documentPath(Context context, Uri uri) {
        String id = DocumentsContract.getDocumentId(uri);
        String[] parts = id.split(":", 2);
        switch (uri.getAuthority()) {
            case "com.android.externalstorage.documents":
                if (parts.length == 2 && "primary".equalsIgnoreCase(parts[0])) {
                    return new File(Environment.getExternalStorageDirectory(), parts[1]).getPath();
                }
                break;
            case "com.android.providers.downloads.documents":
                if (id.startsWith("raw:")) return parts[1];
                try {
                    Uri download =
                            ContentUris.withAppendedId(
                                    Uri.parse("content://downloads/public_downloads"),
                                    Long.parseLong(id));
                    return queryColumn(context, download, MediaStore.MediaColumns.DATA);
                } catch (NumberFormatException ignored) {
                    // Some providers use opaque document IDs.
                    return null;
                }
            case "com.android.providers.media.documents":
                if (parts.length != 2) return null;
                Uri content =
                        switch (parts[0]) {
                            case "image" -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
                            case "video" -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
                            case "audio" -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
                            default -> null;
                        };
                if (content != null) {
                    return queryColumn(
                            context,
                            content,
                            MediaStore.MediaColumns.DATA,
                            "_id=?",
                            new String[] {parts[1]});
                }
        }
        return null;
    }

    private static String copyUriToCache(Context context, Uri uri) {
        File target = null;
        try (var input = context.getContentResolver().openInputStream(uri)) {
            if (input == null) return null;
            String name = queryColumn(context, uri, OpenableColumns.DISPLAY_NAME);
            if (name == null || name.isBlank()) name = uri.getLastPathSegment();
            if (name == null || name.isBlank() || name.equals(".") || name.equals(".."))
                name = "image";
            if (name.length() > MAX_CACHE_NAME_LENGTH) {
                name = name.substring(name.length() - MAX_CACHE_NAME_LENGTH);
            }
            // Keep the original suffix (including .9.png) even when two documents share a name.
            var folder = Files.createTempDirectory(context.getCacheDir().toPath(), "picked-");
            target = folder.resolve(name.replaceAll("[^a-zA-Z0-9._-]", "_")).toFile();
            Files.copy(input, target.toPath());
            return target.getPath();
        } catch (IOException | RuntimeException e) {
            if (target != null) {
                target.delete();
                target.getParentFile().delete();
            }
            Log.e("UriPathResolver", "Cannot copy " + uri, e);
            return null;
        }
    }

    private static String queryColumn(Context context, Uri uri, String name) {
        return queryColumn(context, uri, name, null, null);
    }

    private static String queryColumn(
            Context context, Uri uri, String name, String selection, String[] args) {
        try (var cursor =
                context.getContentResolver()
                        .query(uri, new String[] {name}, selection, args, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int column = cursor.getColumnIndex(name);
                if (column >= 0) return cursor.getString(column);
            }
        } catch (RuntimeException e) {
            Log.w("UriPathResolver", "Could not read " + name, e);
        }
        return null;
    }
}
