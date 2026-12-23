package pro.sketchware.core.build;

import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.PrivateKey;
import java.security.Provider;
import java.security.SecureRandom;
import java.security.Security;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Calendar;
import java.util.Date;
import java.util.Enumeration;
import java.util.Locale;
import org.spongycastle.jce.X509Principal;
import org.spongycastle.jce.provider.BouncyCastleProvider;
import org.spongycastle.x509.X509V3CertificateGenerator;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.third_party.kellinwood.security.zipsigner.ZipSigner;
import pro.sketchware.third_party.kellinwood.security.zipsigner.optional.JksKeyStore;
import pro.sketchware.third_party.kellinwood.security.zipsigner.optional.LoadKeystoreException;
import pro.sketchware.util.io.EncryptedFileUtil;

public class KeyStoreManager {
    public KeyStore keyStore;

    public KeyStoreManager() {
        Security.addProvider((Provider) new BouncyCastleProvider());
        keyStore = (KeyStore) new JksKeyStore();
    }

    public String getFirstAlias() throws KeyStoreException {
        Enumeration<String> enumeration = keyStore.aliases();
        return enumeration.hasMoreElements() ? enumeration.nextElement() : "";
    }

    public void loadKeyStore(InputStream inputStream, String password)
            throws IOException, GeneralSecurityException {
        if (inputStream == null) return;
        try (InputStream closeableInputStream = inputStream) {
            keyStore.load(closeableInputStream, password.toCharArray());
        } catch (IOException | GeneralSecurityException exception) {
            Log.w("KeyStoreManager", "Failed to load keystore", exception);
            throw exception;
        }
    }

    public void loadKeyStoreFromFile(String keyStorePath, String password)
            throws IOException, GeneralSecurityException {
        loadKeyStore(new FileInputStream(new File(keyStorePath)), password);
    }

    public void generateAndSaveKeyStore(
            String keyStorePath,
            String distinguishedName,
            int validityYears,
            String alias,
            String password)
            throws IOException, GeneralSecurityException {
        byte[] keyStoreBytes = generateKeyPair(distinguishedName, validityYears, alias, password);
        File keystoreDir = new File(SketchwarePaths.getKeystoreDirPath());
        if (!keystoreDir.exists() && !keystoreDir.mkdirs())
            throw new IOException(
                    "Failed to create keystore directory: " + keystoreDir.getAbsolutePath());
        boolean saved = (new EncryptedFileUtil()).writeBytes(keyStorePath, keyStoreBytes);
        if (!saved) throw new IOException("Failed to write keystore: " + keyStorePath);
    }

    public final byte[] exportKeyStore(String password)
            throws IOException, GeneralSecurityException {
        if (keyStore == null) return null;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        keyStore.store(output, password.toCharArray());
        return output.toByteArray();
    }

    public byte[] generateKeyPair(
            String distinguishedName, int validityYears, String alias, String password)
            throws IOException, GeneralSecurityException {
        try {
            KeyPairGenerator keyPairGenerator = KeyPairGenerator.getInstance("RSA");
            SecureRandom secureRandom = new SecureRandom();
            keyPairGenerator.initialize(2048, secureRandom);
            KeyPair keyPair = keyPairGenerator.generateKeyPair();
            X509V3CertificateGenerator x509V3CertificateGenerator =
                    new X509V3CertificateGenerator();
            X509Principal x509Principal = new X509Principal(distinguishedName);
            x509V3CertificateGenerator.setSerialNumber(
                    new BigInteger(128, secureRandom).add(BigInteger.ONE));
            x509V3CertificateGenerator.setIssuerDN(x509Principal);
            Calendar validity = Calendar.getInstance(Locale.US);
            if (validityYears <= 0 || validityYears > 9999 - validity.get(Calendar.YEAR)) {
                throw new GeneralSecurityException(
                        "Invalid certificate validity: " + validityYears);
            }
            Date start = validity.getTime();
            validity.add(Calendar.YEAR, validityYears);
            setValidity(x509V3CertificateGenerator, start, validity.getTime());
            x509V3CertificateGenerator.setSubjectDN(x509Principal);
            x509V3CertificateGenerator.setPublicKey(keyPair.getPublic());
            x509V3CertificateGenerator.setSignatureAlgorithm("SHA256withRSA");
            X509Certificate x509Certificate =
                    x509V3CertificateGenerator.generateX509Certificate(keyPair.getPrivate());
            JksKeyStore jksKeyStore = new JksKeyStore();
            keyStore = (KeyStore) jksKeyStore;
            keyStore.load(null, password.toCharArray());
            keyStore.setKeyEntry(
                    alias,
                    keyPair.getPrivate(),
                    password.toCharArray(),
                    new Certificate[] {x509Certificate});
            return exportKeyStore(password);
        } catch (LoadKeystoreException loadKeystoreException) {
            Log.e("KeyStoreManager", "Failed to access keystore", loadKeystoreException);
            throw loadKeystoreException;
        }
    }

    public static synchronized void setValidity(
            X509V3CertificateGenerator cert, Date start, Date end) {
        // SpongyCastle 1.47 formats ASN.1 dates with the default calendar and digits.
        Locale previous = Locale.getDefault(Locale.Category.FORMAT);
        try {
            Locale.setDefault(Locale.Category.FORMAT, Locale.US);
            cert.setNotBefore(start);
            cert.setNotAfter(end);
        } finally {
            Locale.setDefault(Locale.Category.FORMAT, previous);
        }
    }

    public ZipSigner createZipSigner(String unused)
            throws GeneralSecurityException,
                    ClassNotFoundException,
                    IllegalAccessException,
                    InstantiationException {
        ZipSigner zipSigner = new ZipSigner();
        zipSigner.issueLoadingCertAndKeysProgressEvent();
        String alias = getFirstAlias();
        zipSigner.setKeys(
                "custom",
                (X509Certificate) keyStore.getCertificate(alias),
                (PrivateKey) keyStore.getKey(alias, alias.toCharArray()),
                "SHA1WITHRSA",
                null);
        return zipSigner;
    }
}
