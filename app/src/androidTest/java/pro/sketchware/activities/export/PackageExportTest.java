package pro.sketchware.activities.export;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.activities.export.GetKeyStoreCredentialsDialog.Credentials;
import pro.sketchware.core.build.ProjectFilePaths.ExportType;
import pro.sketchware.core.project.SketchwarePaths;

@RunWith(AndroidJUnit4.class)
public class PackageExportTest {
    @Test
    public void corruptProjectMetadataStopsExport() throws Exception {
        String id = "export_" + UUID.randomUUID();
        var directory = Files.createDirectories(Paths.get(SketchwarePaths.getDataPath(id)));
        byte[] broken = "missing section header".getBytes(StandardCharsets.UTF_8);
        try {
            for (String name : new String[] {"logic", "view", "file", "library", "resource"}) {
                var file = Files.write(directory.resolve(name), broken);
                try {
                    var error =
                            assertThrows(
                                    IOException.class,
                                    () -> new ExportProjectActivity.ExportData(id));
                    assertTrue(error.getMessage(), error.getMessage().contains(name));
                    assertArrayEquals(broken, Files.readAllBytes(file));
                } finally {
                    Files.deleteIfExists(file);
                }
            }
        } finally {
            Files.deleteIfExists(directory);
        }
    }

    @Test
    public void exportingBundlesDoesNotDeleteTheReleaseApk() throws Exception {
        String name = "test_release_" + UUID.randomUUID();
        var apkDir = Files.createDirectories(Paths.get(SketchwarePaths.getSignedApkPath()));
        var apk = apkDir.resolve(name + "_release.apk");
        var bundle = Paths.get(SketchwarePaths.getSignedAabPath(), name + ".aab");
        var unsigned = bundle.resolveSibling(name + ".unsigned.aab");
        try {
            try (var zip = new ZipOutputStream(Files.newOutputStream(apk))) {
                zip.putNextEntry(new ZipEntry("classes.dex"));
                zip.write(1);
            }
            byte[] original = Files.readAllBytes(apk);
            var plain = new PackageExport(ExportType.AAB, null);
            assertEquals(unsigned, plain.write(apk, name, () -> false));
            assertArrayEquals(original, Files.readAllBytes(unsigned));
            var signed = new PackageExport(ExportType.AAB, new Credentials("SHA256withRSA"));
            assertEquals(bundle, signed.write(apk, name, () -> false));
            try (ZipFile zip = new ZipFile(bundle.toFile())) {
                assertTrue(zip.size() > 1);
            }
            assertArrayEquals(original, Files.readAllBytes(apk));
        } finally {
            Files.deleteIfExists(apk);
            Files.deleteIfExists(bundle);
            Files.deleteIfExists(unsigned);
        }
    }

    @Test
    public void failedOrCancelledExportsLeaveTheLastApkIntact() throws Exception {
        String name = "test_release_" + UUID.randomUUID();
        var dir = Files.createDirectories(Paths.get(SketchwarePaths.getSignedApkPath()));
        var target = dir.resolve(name + "_release.unsigned.apk");
        var input = dir.resolve(name + ".tmp");
        var export = new PackageExport(ExportType.SIGN_APP, null);
        byte[] previous = {1};
        Files.write(target, previous);
        try {
            assertThrows(IOException.class, () -> export.write(input, name, () -> false));
            assertArrayEquals(previous, Files.readAllBytes(target));
            Files.write(input, new byte[] {2});
            assertNull(export.write(input, name, () -> true));
            assertArrayEquals(previous, Files.readAllBytes(target));
            assertEquals(target, export.write(input, name, () -> false));
            assertArrayEquals(new byte[] {2}, Files.readAllBytes(target));
        } finally {
            Files.deleteIfExists(input);
            Files.deleteIfExists(target);
        }
    }
}
