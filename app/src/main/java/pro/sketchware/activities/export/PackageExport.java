package pro.sketchware.activities.export;

import android.util.Log;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.Security;
import java.util.function.BooleanSupplier;
import org.spongycastle.jce.provider.BouncyCastleProvider;
import pro.sketchware.activities.export.GetKeyStoreCredentialsDialog.Credentials;
import pro.sketchware.core.build.ProjectFilePaths.ExportType;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.third_party.kellinwood.security.zipsigner.ZipSigner;
import pro.sketchware.third_party.kellinwood.security.zipsigner.optional.CustomKeySigner;
import pro.sketchware.util.apk.TestkeySignBridge;

final class PackageExport {
    final ExportType type;
    private final Credentials credentials;

    PackageExport(ExportType type, Credentials credentials) {
        this.type = type;
        this.credentials = credentials;
    }

    Path write(Path input, String projectName, BooleanSupplier canceled) throws Exception {
        boolean bundle = type == ExportType.AAB;
        Path directory =
                Paths.get(
                        bundle
                                ? SketchwarePaths.getSignedAabPath()
                                : SketchwarePaths.getSignedApkPath());
        String suffix = credentials == null ? ".unsigned" : "";
        String name = projectName + (bundle ? suffix + ".aab" : "_release" + suffix + ".apk");
        Path target = directory.resolve(name);
        if (!directory.equals(target.getParent())) {
            throw new IOException("Invalid export filename: " + name);
        }
        Files.createDirectories(directory);
        Path pending = Files.createTempFile(directory, ".export-", bundle ? ".aab" : ".apk");
        Path signature = Paths.get(pending + ".idsig");
        try {
            if (credentials == null) {
                Files.copy(input, pending, StandardCopyOption.REPLACE_EXISTING);
            } else {
                sign(input.toString(), pending.toString());
            }
            if (canceled.getAsBoolean()) return null;
            Files.move(
                    pending,
                    target,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
            if (!bundle) {
                // Only the APK test key signer produces a separate v4 signature.
                Path sidecar = Paths.get(target + ".idsig");
                try {
                    Files.deleteIfExists(sidecar);
                    if (Files.exists(signature)) Files.move(signature, sidecar);
                } catch (IOException e) {
                    Log.w("AppExporter", "Could not update APK signature " + sidecar, e);
                }
            }
            return target;
        } finally {
            for (Path file : new Path[] {pending, signature}) {
                try {
                    Files.deleteIfExists(file);
                } catch (IOException e) {
                    Log.w("AppExporter", "Cannot clean up " + file, e);
                }
            }
        }
    }

    private void sign(String input, String output) throws Exception {
        if (credentials.isForSigningWithTestkey()) {
            if (type == ExportType.AAB) {
                ZipSigner signer = new ZipSigner();
                signer.setKeymode(ZipSigner.KEY_TESTKEY);
                signer.signZip(input, output);
            } else {
                TestkeySignBridge.signWithTestkey(input, output);
            }
            return;
        }

        Security.addProvider(new BouncyCastleProvider());
        CustomKeySigner.signZip(
                new ZipSigner(),
                SketchwarePaths.getKeystoreFilePath(),
                credentials.getKeyStorePassword().toCharArray(),
                credentials.getKeyAlias(),
                credentials.getKeyPassword().toCharArray(),
                credentials.getSigningAlgorithm(),
                input,
                output);
    }
}
