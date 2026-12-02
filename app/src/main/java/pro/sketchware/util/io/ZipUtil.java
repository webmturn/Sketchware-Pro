package pro.sketchware.util.io;

import android.content.Context;
import android.util.Log;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public class ZipUtil {
    public static void extractAssetZip(Context context, String assetPath, String destinationPath) {
        byte[] buffer = new byte[1024];
        String destinationDir = destinationPath;
        if (!destinationDir.endsWith(File.separator)) {
            destinationDir = destinationDir + File.separator;
        }
        File dir = new File(destinationDir);
        if (!dir.exists()) {
            if (!dir.mkdirs()) dir.mkdir();
        }
        try (BufferedInputStream bis =
                        new BufferedInputStream(context.getAssets().open(assetPath));
                ZipInputStream zis = new ZipInputStream(bis)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String filePath = destinationDir + entry.getName();
                File file = new File(filePath);
                if (entry.isDirectory()) {
                    if (!file.isDirectory()) file.mkdirs();
                } else {
                    File parent = file.getParentFile();
                    if (parent != null && !parent.isDirectory()) parent.mkdirs();
                    try (FileOutputStream fos = new FileOutputStream(file, false)) {
                        int len;
                        while ((len = zis.read(buffer, 0, buffer.length)) > 0) {
                            fos.write(buffer, 0, len);
                        }
                        zis.closeEntry();
                        fos.flush();
                    } catch (IOException | RuntimeException e) {
                        Log.w("ZipUtil", "Failed to extract entry: " + entry.getName(), e);
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            Log.e("ZipUtil", "Failed to extract asset zip: " + assetPath, e);
            throw new RuntimeException(e);
        }
    }

    public void extractZipStream(InputStream inputStream, String destinationPath) {
        byte[] buffer = new byte[1024];
        String destinationDir = destinationPath;
        if (!destinationDir.endsWith(File.separator)) {
            destinationDir = destinationDir + File.separator;
        }
        File dir = new File(destinationDir);
        if (!dir.exists()) dir.mkdirs();
        try (BufferedInputStream bis = new BufferedInputStream(inputStream);
                ZipInputStream zis = new ZipInputStream(bis)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String filePath = destinationDir + entry.getName();
                File file = new File(filePath);
                if (entry.isDirectory()) {
                    if (!file.isDirectory()) file.mkdirs();
                } else {
                    File parent = file.getParentFile();
                    if (parent != null && !parent.isDirectory()) parent.mkdirs();
                    try (FileOutputStream fos = new FileOutputStream(file, false)) {
                        int len;
                        while ((len = zis.read(buffer, 0, buffer.length)) > 0) {
                            fos.write(buffer, 0, len);
                        }
                        zis.closeEntry();
                        fos.flush();
                    } catch (IOException | RuntimeException e) {
                        Log.w("ZipUtil", "Failed to extract entry: " + entry.getName(), e);
                    }
                }
            }
        } catch (IOException e) {
            Log.w("ZipUtil", "Failed to extract zip stream", e);
        }
    }

    public void extractZipFile(String zipFilePath, String destinationPath)
            throws FileNotFoundException {
        extractZipStream(new FileInputStream(zipFilePath), destinationPath);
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
