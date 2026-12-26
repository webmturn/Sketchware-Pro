package pro.sketchware.util.io;

import android.content.Context;
import android.util.Log;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import pro.sketchware.util.FileUtil;

public class ZipUtil {
    public static void extractAssetZip(Context context, String assetPath, String destinationPath) {
        try {
            extractZipStream(context.getAssets().open(assetPath), new File(destinationPath));
        } catch (IOException e) {
            throw new RuntimeException("Failed to extract " + assetPath, e);
        }
    }

    public static void extractZipFile(File archive, File destination) throws IOException {
        // ZipInputStream alone accepts a truncated archive with no central directory.
        try (var zip = new ZipFile(archive)) {
            int count = extractZipStream(new FileInputStream(archive), destination);
            if (count != zip.size()) {
                throw new IOException("Incomplete ZIP: " + archive);
            }
        }
    }

    private static int extractZipStream(InputStream input, File destination) throws IOException {
        try (var zip = new ZipInputStream(new BufferedInputStream(input))) {
            Files.createDirectories(destination.toPath());
            String root = destination.getCanonicalPath() + File.separator;
            int count = 0;
            boolean hasFiles = false;
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                File target = new File(destination, entry.getName());
                if (!target.getCanonicalPath().startsWith(root)) {
                    throw new IOException("ZIP entry outside destination: " + entry.getName());
                }
                File parent = entry.isDirectory() ? target : target.getParentFile();
                if (!parent.isDirectory()) Files.createDirectories(parent.toPath());
                if (!entry.isDirectory()) {
                    FileUtil.extractFileFromZip(zip, target);
                    hasFiles = true;
                }
                zip.closeEntry();
                count++;
            }
            if (!hasFiles) throw new IOException("ZIP contains no files");
            return count;
        }
    }

    public static void zipDirectory(Path source, Path destination) throws IOException {
        Path directory = source.toAbsolutePath().normalize();
        Path target = destination.toAbsolutePath().normalize();
        if (!Files.isDirectory(directory) || target.startsWith(directory)) {
            throw new IOException("Invalid directory for ZIP export: " + directory);
        }
        Path outputDirectory = target.getParent();
        Files.createDirectories(outputDirectory);
        Path pending = Files.createTempFile(outputDirectory, ".export-", ".zip.tmp");
        try {
            try (var zip =
                    new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(pending)))) {
                Files.walkFileTree(
                        directory,
                        new SimpleFileVisitor<>() {
                            @Override
                            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs)
                                    throws IOException {
                                if (!attrs.isRegularFile()) {
                                    throw new IOException(
                                            "Cannot include non-regular file in export: " + file);
                                }
                                Path relative = directory.relativize(file);
                                String name = relative.toString().replace(File.separatorChar, '/');
                                zip.putNextEntry(new ZipEntry(name));
                                Files.copy(file, zip);
                                zip.closeEntry();
                                return FileVisitResult.CONTINUE;
                            }
                        });
            }
            Files.move(
                    pending,
                    target,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(pending);
        }
    }

    public byte[] readFileToBytes(String filePath) {
        try (FileInputStream fis = new FileInputStream(new File(filePath));
                ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[1024];
            int len;
            while ((len = fis.read(buffer)) > 0) {
                baos.write(buffer, 0, len);
            }
            return baos.toByteArray();
        } catch (IOException | RuntimeException e) {
            Log.w("ZipUtil", "Failed to read file to bytes: " + filePath, e);
        }
        return null;
    }
}
