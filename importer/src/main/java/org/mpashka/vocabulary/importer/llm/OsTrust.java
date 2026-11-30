package org.mpashka.vocabulary.importer.llm;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;

/**
 * Доверие тем же корневым сертификатам, что и у ОС, а не только встроенным в JDK. Без этого
 * Java не проходит там, где curl проходит: в сети, которая проверяет TLS своим корнем,
 * установленным в ОС (YandexInternalRootCA на рабочей машине) — docs/implementation/llm.md.
 */
// @tag:llm
final class OsTrust {

    /** Набор корневых сертификатов Debian и Ubuntu: его ведёт {@code update-ca-certificates}. */
    private static final Path OS_BUNDLE = Path.of("/etc/ssl/certs/ca-certificates.crt");

    private OsTrust() {
    }

    /** Встроенное доверие JDK, если набора ОС на машине нет. */
    static SSLContext sslContext() {
        try {
            if (!Files.isReadable(OS_BUNDLE)) {
                return SSLContext.getDefault();
            }
            KeyStore roots = KeyStore.getInstance(KeyStore.getDefaultType());
            roots.load(null, null);
            try (InputStream bundle = Files.newInputStream(OS_BUNDLE)) {
                int index = 0;
                for (Certificate certificate : CertificateFactory.getInstance("X.509").generateCertificates(bundle)) {
                    roots.setCertificateEntry("os-" + index++, certificate);
                }
            }
            TrustManagerFactory trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            trust.init(roots);
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, trust.getTrustManagers(), null);
            return context;
        } catch (IOException e) {
            throw new UncheckedIOException("Не читается " + OS_BUNDLE, e);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Корневые сертификаты ОС из " + OS_BUNDLE + " не загрузились", e);
        }
    }
}
