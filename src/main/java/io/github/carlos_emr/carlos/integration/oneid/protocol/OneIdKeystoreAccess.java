/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.protocol;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdJweMode;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * Loads server-owned PKCS#12 keystores strictly within {@link OneIdDeploymentTrustRoots#getKeystoreDir()},
 * validates RSA key length (&gt;= 2048 bits) and X.509 certificate expiry, builds mTLS
 * {@link SSLContext} instances, and exports public-only client {@link JWKSet} views for
 * {@code /oneId/jwks}.
 *
 * @since 2026-12-05
 */
public class OneIdKeystoreAccess {

    /** Minimum permitted RSA modulus bit length for OIDC signing, decryption, and mTLS keys. */
    public static final int MIN_RSA_KEY_BITS = 2048;

    private static final Logger logger = MiscUtils.getLogger();
    private static final Duration PUBLIC_JWKS_CACHE_TTL = Duration.ofSeconds(20);
    private static final Duration KEYSTORE_MATERIAL_CACHE_TTL = Duration.ofMinutes(5);

    private final OneIdDeploymentTrustRoots trustRoots;
    private final Clock clock;

    private record KeystoreMaterialCacheKey(
            String deploymentId,
            long profileGeneration,
            String keystorePath,
            long fileLastModifiedMillis,
            long fileSize,
            String selector) {
    }

    private record CachedPublicJwksSnapshot(
            boolean published,
            String jwksJson,
            String keystorePath,
            long fileLastModifiedMillis,
            long fileSize) {
    }

    private final AtomicLong publicJwksGeneration = new AtomicLong();
    private final Cache<Long, CachedPublicJwksSnapshot> publicJwksCache = Caffeine.newBuilder()
            .expireAfterWrite(PUBLIC_JWKS_CACHE_TTL)
            .maximumSize(4)
            .build();

    private final Cache<KeystoreMaterialCacheKey, Map<String, RSAPrivateKey>> decryptionKeyCache = Caffeine.newBuilder()
            .expireAfterWrite(KEYSTORE_MATERIAL_CACHE_TTL)
            .maximumSize(16)
            .build();

    private final Cache<KeystoreMaterialCacheKey, SSLContext> mtlsSslContextCache = Caffeine.newBuilder()
            .expireAfterWrite(KEYSTORE_MATERIAL_CACHE_TTL)
            .maximumSize(16)
            .build();

    /**
     * Constructs keystore access bound to server trust roots and an injectable clock.
     *
     * @param trustRoots OneIdDeploymentTrustRoots immutable server trust roots
     * @param clock      Clock injectable UTC clock
     */
    public OneIdKeystoreAccess(OneIdDeploymentTrustRoots trustRoots, Clock clock) {
        this.trustRoots = Objects.requireNonNull(trustRoots, "trustRoots");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Loaded RSA private/public key material paired with its X.509 certificate metadata.
     *
     * @param alias       String keystore alias / JWK {@code kid}
     * @param privateKey  RSAPrivateKey private signing or decryption key
     * @param publicKey   RSAPublicKey corresponding public key
     * @param certificate X509Certificate optional X.509 certificate
     */
    public record LoadedRsaKeyEntry(
            String alias,
            RSAPrivateKey privateKey,
            RSAPublicKey publicKey,
            X509Certificate certificate) {
    }

    /** A key whose certificate has expired or is not valid yet. */
    private static final class CertificateNotValidException extends IllegalStateException {
        private static final long serialVersionUID = 1L;

        private CertificateNotValidException(String message) {
            super(message);
        }
    }

    /**
     * Full days until the certificate of a key expires.
     *
     * @param keyStore KeyStore loaded keystore
     * @param alias    String key alias
     * @return long days left, negative once the certificate has expired
     * @throws IllegalStateException when the keystore has no certificate for the alias
     */
    public long daysToExpiry(KeyStore keyStore, String alias) {
        try {
            if (keyStore.getCertificate(alias) instanceof X509Certificate certificate) {
                return Math.floorDiv(Duration.between(clock.instant(), certificate.getNotAfter().toInstant()).toSeconds(),
                        Duration.ofDays(1).toSeconds());
            }
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Unable to read a ONE ID certificate", e);
        }
        throw new IllegalStateException("The ONE ID keystore holds no certificate for this alias");
    }

    /**
     * Loads the keys that decrypt what ONE ID sends: the one in use and the earlier ones the profile keeps. An
     * earlier key whose certificate has expired is passed over, because the key in use does not depend on it.
     *
     * @param profile          OneIdRegistrationProfile profile that names the keystore and the aliases
     * @param keystorePassword char[] keystore password
     * @param keyPassword      char[] key password
     * @return Map&lt;String, RSAPrivateKey&gt; private keys by alias
     */
    public Map<String, RSAPrivateKey> loadDecryptionKeys(
            OneIdRegistrationProfile profile, char[] keystorePassword, char[] keyPassword) {
        KeyStore keyStore = loadPkcs12(profile.getDecryptionKeystorePath(), keystorePassword);
        Map<String, RSAPrivateKey> keys = new LinkedHashMap<>();
        String active = profile.getActiveDecryptionKeyAlias();
        if (active != null && !active.isBlank()) {
            keys.put(active, extractValidatedRsaKey(keyStore, active, keyPassword).privateKey());
        }
        for (String previous : profile.getPreviousDecryptionKeyAliases()) {
            if (previous == null || previous.isBlank() || keys.containsKey(previous)) {
                continue;
            }
            try {
                keys.put(previous, extractValidatedRsaKey(keyStore, previous, keyPassword).privateKey());
            } catch (CertificateNotValidException e) {
                logger.warn("An earlier ONE ID decryption key is not used: its certificate has expired or is not valid yet");
            }
        }
        return keys;
    }

    /**
     * Evicts all locally cached public JWKS snapshots, decryption keys, and mTLS {@link SSLContext}
     * instances (called upon admin profile save, activation, mode update, or keystore install).
     */
    public void invalidateCachedMaterials() {
        // A load already in progress can only populate the previous generation.
        publicJwksGeneration.incrementAndGet();
        decryptionKeyCache.invalidateAll();
        mtlsSslContextCache.invalidateAll();
    }

    /**
     * Returns the cached serialized public client JWKS JSON for {@code GET/HEAD /oneId/jwks}
     * without hitting the database or PKCS#12 keystore on warm cache hits, while refreshing
     * automatically after {@link #PUBLIC_JWKS_CACHE_TTL}, on file mtime/size change, or on explicit
     * invalidation. Other nodes can reuse a snapshot for 20 seconds after loading it.
     *
     * @param loader OneIdProfileRuntimeLoader active profile loader
     * @return Optional&lt;String&gt; serialized JWK Set JSON when active and publishing is enabled
     */
    public Optional<String> getOrLoadPublishedJwksJson(OneIdProfileRuntimeLoader loader) {
        long generation = publicJwksGeneration.get();
        CachedPublicJwksSnapshot cached = publicJwksCache.getIfPresent(generation);
        if (cached != null && isFileMetadataUnchanged(cached.keystorePath(), cached.fileLastModifiedMillis(), cached.fileSize())) {
            return cached.published() ? Optional.of(cached.jwksJson()) : Optional.empty();
        }
        Optional<OneIdProfileRuntimeLoader.LoadedProfile> loadedOpt = loader.loadActiveProfile();
        if (loadedOpt.isEmpty() || !loadedOpt.get().profile().isPublishClientJwks()) {
            publicJwksCache.put(generation, new CachedPublicJwksSnapshot(false, "", null, -1L, -1L));
            return Optional.empty();
        }
        OneIdRegistrationProfile profile = loadedOpt.get().profile();
        OneIdProfileRuntimeLoader.ProfileSecrets secrets = loader.decryptSecrets(loadedOpt.get().config());
        char[] ksPass = secrets.signingKeystorePassword() != null
                ? secrets.signingKeystorePassword().toCharArray() : new char[0];
        try {
            long[] meta = readFileMetadata(profile.getSigningKeystorePath());
            KeyStore ks = loadPkcs12(profile.getSigningKeystorePath(), ksPass);
            JWKSet publicJwks = buildPublicSigningJwkSet(
                    ks, profile.getActiveSigningKeyAlias(), profile.getPreviousPublicKeyAliases());
            String body = publicJwks.toString(true);
            publicJwksCache.put(generation,
                    new CachedPublicJwksSnapshot(true, body, profile.getSigningKeystorePath(), meta[0], meta[1]));
            return Optional.of(body);
        } finally {
            Arrays.fill(ksPass, '\0');
        }
    }

    /**
     * Loads and caches optional JWE decryption RSA private keys keyed by deployment, profile
     * generation, keystore path, file mtime, file size, and active/overlap aliases so in-place
     * keystore overwrites never serve stale key material.
     *
     * @param deploymentId      String deployment identifier
     * @param profileGeneration long active profile generation
     * @param profile           OneIdRegistrationProfile active profile
     * @param secretsSupplier   Supplier&lt;ProfileSecrets&gt; lazy decrypted profile secrets
     * @return Map&lt;String, RSAPrivateKey&gt; immutable map of alias to decryption key
     */
    public Map<String, RSAPrivateKey> loadCachedDecryptionKeys(
            String deploymentId,
            long profileGeneration,
            OneIdRegistrationProfile profile,
            Supplier<OneIdProfileRuntimeLoader.ProfileSecrets> secretsSupplier) {
        if (profile.getJweMode() != OneIdJweMode.REQUIRED) {
            return Map.of();
        }
        String path = profile.getDecryptionKeystorePath();
        long[] meta = readFileMetadata(path);
        String selector = String.valueOf(profile.getActiveDecryptionKeyAlias()) + "|"
                + String.join(",", profile.getPreviousDecryptionKeyAliases());
        KeystoreMaterialCacheKey cacheKey = new KeystoreMaterialCacheKey(
                deploymentId, profileGeneration, path, meta[0], meta[1], selector);
        return decryptionKeyCache.get(cacheKey, k -> {
            OneIdProfileRuntimeLoader.ProfileSecrets secrets = secretsSupplier.get();
            char[] ksPass = secrets.decryptionKeystorePassword() != null
                    ? secrets.decryptionKeystorePassword().toCharArray() : new char[0];
            char[] keyPass = secrets.decryptionKeyPassword() != null
                    ? secrets.decryptionKeyPassword().toCharArray() : Arrays.copyOf(ksPass, ksPass.length);
            try {
                return Collections.unmodifiableMap(loadDecryptionKeys(profile, ksPass, keyPass));
            } finally {
                Arrays.fill(ksPass, '\0');
                Arrays.fill(keyPass, '\0');
            }
        });
    }

    /**
     * Loads and caches an optional OIDC mTLS {@link SSLContext} keyed by deployment, profile
     * generation, keystore path, file mtime, file size, and alias.
     *
     * @param deploymentId      String deployment identifier
     * @param profileGeneration long active profile generation
     * @param profile           OneIdRegistrationProfile active profile
     * @param secretsSupplier   Supplier&lt;ProfileSecrets&gt; lazy decrypted profile secrets
     * @return SSLContext cached mTLS context, or {@code null} when OIDC mTLS is disabled
     */
    public SSLContext loadCachedOidcMtls(
            String deploymentId,
            long profileGeneration,
            OneIdRegistrationProfile profile,
            Supplier<OneIdProfileRuntimeLoader.ProfileSecrets> secretsSupplier) {
        if (!profile.isOidcMtlsEnabled()) {
            return null;
        }
        String path = profile.getOidcMtlsKeystorePath();
        long[] meta = readFileMetadata(path);
        KeystoreMaterialCacheKey cacheKey = new KeystoreMaterialCacheKey(
                deploymentId, profileGeneration, path, meta[0], meta[1], String.valueOf(profile.getOidcMtlsKeyAlias()));
        return mtlsSslContextCache.get(cacheKey, k -> {
            OneIdProfileRuntimeLoader.ProfileSecrets secrets = secretsSupplier.get();
            char[] ksPass = secrets.oidcMtlsKeystorePassword() != null
                    ? secrets.oidcMtlsKeystorePassword().toCharArray() : new char[0];
            try {
                return buildMtlsSslContext(path, ksPass, profile.getOidcMtlsKeyAlias(), null);
            } finally {
                Arrays.fill(ksPass, '\0');
            }
        });
    }

    private long[] readFileMetadata(String keystorePath) {
        if (keystorePath == null || keystorePath.isBlank()) {
            return new long[]{-1L, -1L};
        }
        try {
            File validated = trustRoots.resolveValidatedKeystoreFile(keystorePath);
            Path path = validated.toPath();
            return new long[]{Files.getLastModifiedTime(path).toMillis(), Files.size(path)};
        } catch (IOException | RuntimeException e) {
            return new long[]{-1L, -1L};
        }
    }

    private boolean isFileMetadataUnchanged(String keystorePath, long expectedMtime, long expectedSize) {
        if (keystorePath == null) {
            return true;
        }
        long[] current = readFileMetadata(keystorePath);
        return current[0] == expectedMtime && current[1] == expectedSize;
    }

    /**
     * Loads a PKCS#12 keystore from a {@code PathValidationUtils}-verified path inside
     * {@code oneid.keystore.dir}.
     *
     * @param keystorePath String filename or absolute path within {@code oneid.keystore.dir}
     * @param password     char[] keystore password
     * @return KeyStore loaded PKCS#12 keystore
     */
    public KeyStore loadPkcs12(String keystorePath, char[] password) {
        File validated = trustRoots.resolveValidatedKeystoreFile(keystorePath);
        try (InputStream in = Files.newInputStream(validated.toPath())) {
            KeyStore ks = KeyStore.getInstance("PKCS12");
            ks.load(in, password);
            return ks;
        } catch (IOException | GeneralSecurityException e) {
            throw new IllegalStateException("Failed to load ONE ID PKCS#12 keystore", e);
        }
    }

    /**
     * Loads and validates an RSA key entry (&gt;= 2048 bits, non-expired X.509 certificate if present).
     *
     * @param keystorePath     String keystore path inside {@code oneid.keystore.dir}
     * @param keystorePassword char[] keystore password
     * @param keyPassword      char[] key entry password (defaults to keystorePassword if null)
     * @param alias            String key alias
     * @return LoadedRsaKeyEntry validated RSA key pair
     */
    public LoadedRsaKeyEntry loadValidatedRsaKey(
            String keystorePath, char[] keystorePassword, char[] keyPassword, String alias) {
        KeyStore ks = loadPkcs12(keystorePath, keystorePassword);
        return extractValidatedRsaKey(ks, alias, keyPassword != null ? keyPassword : keystorePassword);
    }

    /**
     * Extracts and validates an RSA key entry from an already-loaded {@link KeyStore}.
     *
     * @param keyStore    KeyStore loaded keystore
     * @param alias       String key alias
     * @param keyPassword char[] key password
     * @return LoadedRsaKeyEntry validated RSA key entry
     */
    public LoadedRsaKeyEntry extractValidatedRsaKey(KeyStore keyStore, String alias, char[] keyPassword) {
        if (alias == null || alias.isBlank()) {
            throw new IllegalArgumentException("Key alias must not be blank");
        }
        try {
            Key key = keyStore.getKey(alias, keyPassword);
            if (!(key instanceof RSAPrivateKey rsaPrivate)) {
                throw new IllegalStateException("Key alias '" + alias + "' is not an RSA private key");
            }
            Certificate cert = keyStore.getCertificate(alias);
            if (cert == null || !(cert.getPublicKey() instanceof RSAPublicKey rsaPublic)) {
                throw new IllegalStateException("Key alias '" + alias + "' lacks an RSA public certificate");
            }
            if (rsaPrivate.getModulus().bitLength() < MIN_RSA_KEY_BITS
                    || rsaPublic.getModulus().bitLength() < MIN_RSA_KEY_BITS
                    || !rsaPrivate.getModulus().equals(rsaPublic.getModulus())) {
                throw new IllegalStateException(
                        "RSA key '" + alias + "' is below mandatory minimum of " + MIN_RSA_KEY_BITS
                                + " bits or does not match its certificate modulus");
            }
            X509Certificate x509 = cert instanceof X509Certificate x ? x : null;
            if (x509 != null) {
                Instant now = clock.instant();
                if (now.isBefore(x509.getNotBefore().toInstant())
                        || now.isAfter(x509.getNotAfter().toInstant())) {
                    throw new CertificateNotValidException("X.509 certificate for alias '" + alias + "' is expired or not yet valid");
                }
            }
            return new LoadedRsaKeyEntry(alias, rsaPrivate, rsaPublic, x509);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Unable to extract validated RSA key for alias '" + alias + "'", e);
        }
    }

    /**
     * Exports public-only RSA signing JWKs for the active alias plus bounded overlap aliases
     * (never exporting private key parameters).
     *
     * @param keyStore        KeyStore loaded signing keystore
     * @param activeAlias     String active signing key alias
     * @param previousAliases List&lt;String&gt; bounded overlap public key aliases
     * @return JWKSet public-only JWK set safe to publish on {@code GET /oneId/jwks}
     */
    public JWKSet buildPublicSigningJwkSet(
            KeyStore keyStore, String activeAlias, List<String> previousAliases) {
        List<String> aliases = new ArrayList<>();
        if (activeAlias != null && !activeAlias.isBlank()) {
            aliases.add(activeAlias);
        }
        if (previousAliases != null) {
            for (String prev : previousAliases) {
                if (prev != null && !prev.isBlank() && !aliases.contains(prev)) {
                    aliases.add(prev);
                }
            }
        }
        List<JWK> publicJwks = new ArrayList<>();
        for (String alias : aliases) {
            try {
                Certificate cert = keyStore.getCertificate(alias);
                if (cert == null || !(cert.getPublicKey() instanceof RSAPublicKey rsaPublic)) {
                    throw new IllegalStateException("Public RSA certificate missing for alias '" + alias + "'");
                }
                if (rsaPublic.getModulus().bitLength() < MIN_RSA_KEY_BITS) {
                    throw new IllegalStateException("Public RSA key '" + alias + "' is smaller than 2048 bits");
                }
                RSAKey jwk = new RSAKey.Builder(rsaPublic)
                        .keyID(alias)
                        .keyUse(KeyUse.SIGNATURE)
                        .algorithm(JWSAlgorithm.RS256)
                        .build()
                        .toPublicJWK();
                publicJwks.add(jwk);
            } catch (GeneralSecurityException e) {
                throw new IllegalStateException("Failed exporting public JWK for alias '" + alias + "'", e);
            }
        }
        return new JWKSet(publicJwks);
    }

    /**
     * Builds an mTLS {@link SSLContext} using a dedicated validated PKCS#12 client keystore.
     *
     * @param keystorePath     String mTLS keystore path inside {@code oneid.keystore.dir}
     * @param keystorePassword char[] keystore password
     * @param alias            String required client certificate alias (verified present and non-expired)
     * @param trustManagers    TrustManager[] optional trust managers (null uses platform default CAs)
     * @return SSLContext TLS 1.2/1.3 mTLS SSL context
     */
    public SSLContext buildMtlsSslContext(
            String keystorePath,
            char[] keystorePassword,
            String alias,
            TrustManager[] trustManagers) {
        KeyStore ks = loadPkcs12(keystorePath, keystorePassword);
        return buildMtlsSslContext(ks, keystorePassword, alias, trustManagers);
    }

    /**
     * Builds an mTLS {@link SSLContext} from an already-loaded {@link KeyStore}, restricting client
     * certificate selection strictly to the single validated {@code alias}.
     *
     * @param keyStore      KeyStore loaded client certificate keystore
     * @param keyPassword   char[] key password
     * @param alias         String required client alias
     * @param trustManagers TrustManager[] optional custom trust managers
     * @return SSLContext configured mTLS context
     */
    public SSLContext buildMtlsSslContext(
            KeyStore keyStore,
            char[] keyPassword,
            String alias,
            TrustManager[] trustManagers) {
        LoadedRsaKeyEntry validated = extractValidatedRsaKey(keyStore, alias, keyPassword);
        try {
            Certificate[] chain = keyStore.getCertificateChain(alias);
            if (chain == null || chain.length == 0) {
                Certificate leaf = keyStore.getCertificate(alias);
                chain = leaf != null ? new Certificate[] {leaf} : new Certificate[0];
            }
            // Isolate ONLY the configured alias into an ephemeral in-memory keystore so JSSE
            // cannot select any other certificate present in a rotated/multi-key PKCS#12 file.
            KeyStore singleEntryStore = KeyStore.getInstance("PKCS12");
            singleEntryStore.load(null, null);
            char[] ephemeralPass = keyPassword != null ? keyPassword : new char[0];
            singleEntryStore.setKeyEntry(alias, validated.privateKey(), ephemeralPass, chain);

            KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            kmf.init(singleEntryStore, ephemeralPass);
            SSLContext sslContext = SSLContext.getInstance("TLS");
            sslContext.init(kmf.getKeyManagers(), trustManagers, new SecureRandom());
            return sslContext;
        } catch (GeneralSecurityException | IOException e) {
            throw new IllegalStateException("Failed initializing mTLS SSLContext for alias '" + alias + "'", e);
        }
    }
}
