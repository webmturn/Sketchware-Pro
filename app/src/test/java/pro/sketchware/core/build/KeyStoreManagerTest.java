package pro.sketchware.core.build;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.io.ByteArrayInputStream;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPublicKey;
import java.util.Calendar;
import java.util.Locale;
import org.junit.Test;

public class KeyStoreManagerTest {
    @Test
    public void localizedDigitsDoNotBreakCertificateDates() throws Exception {
        Locale original = Locale.getDefault(Locale.Category.FORMAT);
        try {
            for (String language : new String[] {"ar-EG", "fa-IR"}) {
                Locale locale = Locale.forLanguageTag(language);
                Locale.setDefault(Locale.Category.FORMAT, locale);
                var manager = new KeyStoreManager();
                manager.generateKeyPair("CN=Test", 30, "upload", "test-password");
                var certificate = (X509Certificate) manager.keyStore.getCertificate("upload");
                certificate.checkValidity();
                assertEquals(locale, Locale.getDefault(Locale.Category.FORMAT));
            }
        } finally {
            Locale.setDefault(Locale.Category.FORMAT, original);
        }
    }

    @Test
    public void newJksContainsAnRsa2048Sha256CertificateWithTheRequestedValidity()
            throws Exception {
        String alias = "upload";
        String password = "test-password";
        byte[] encoded =
                new KeyStoreManager()
                        .generateKeyPair(
                                "CN=example,OU=mobile,O=example,L=example,ST=example,C=US",
                                7,
                                alias,
                                password);

        var loaded = new KeyStoreManager();
        loaded.loadKeyStore(new ByteArrayInputStream(encoded), password);
        var certificate = (X509Certificate) loaded.keyStore.getCertificate(alias);
        assertNotNull(certificate);
        assertNotNull(loaded.keyStore.getKey(alias, password.toCharArray()));
        assertEquals(2048, ((RSAPublicKey) certificate.getPublicKey()).getModulus().bitLength());
        assertEquals("SHA256WITHRSA", certificate.getSigAlgName().toUpperCase(Locale.ROOT));
        certificate.verify(certificate.getPublicKey());
        var now = Calendar.getInstance();
        now.setTime(certificate.getNotBefore());
        now.add(Calendar.YEAR, 7);
        assertEquals(now.getTime(), certificate.getNotAfter());
    }
}
