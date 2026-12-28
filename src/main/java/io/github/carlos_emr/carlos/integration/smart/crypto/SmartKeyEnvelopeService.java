/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.smart.crypto;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import io.github.carlos_emr.carlos.integration.smart.model.SmartSigningKey;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.text.ParseException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * AES-256-GCM credential/signing-key envelope service (#7122) and server JWK manager.
 *
 * <p>Uses CARLOS's {@link EncryptionUtils} AES-GCM envelope in production, or an explicitly
 * supplied {@link SecretKey} in isolated tests. Private keys are never returned in JWKS exports.</p>
 *
 * @since 2026-12-21
 */
public class SmartKeyEnvelopeService {

    private static final String ENVELOPE_PREFIX = "{SMART1}";
    private static final String AES_GCM = "AES/GCM/NoPadding";
    private static final int GCM_IV_BYTES = 12;
    private static final int GCM_TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    /** Signature type of a new key: the one that every SMART server must be able to sign identity tokens with. */
    public static final String DEFAULT_SIGNING_ALGORITHM = "RS256";

    /** Signature types an administrator can choose for a new key. */
    public static final List<String> SIGNING_ALGORITHMS = List.of(DEFAULT_SIGNING_ALGORITHM, "RS384", "ES384");

    private final SecretKey overrideKey;

    /** Default production constructor backed by CARLOS {@link EncryptionUtils}. */
    public SmartKeyEnvelopeService() {
        this(null);
    }

    /**
     * Injectable constructor for isolated offline testing with an ephemeral AES-256 key.
     *
     * @param overrideKey SecretKey optional AES-256 key (nullable to use {@link EncryptionUtils})
     */
    public SmartKeyEnvelopeService(SecretKey overrideKey) {
        this.overrideKey = overrideKey;
    }

    /**
     * Builds the canonical AES-GCM AAD context for a SMART OIDC signing key row.
     *
     * @param kid String JWK key identifier
     * @return String domain-separated AAD context
     */
    public static String signingKeyAad(String kid) {
        if (kid == null || kid.isBlank()) {
            throw new IllegalArgumentException("Signing key kid is required for envelope AAD");
        }
        return "smart_signing_key:" + kid.trim();
    }

    /**
     * Builds the canonical AES-GCM AAD context for an Ontario eReferral credential vault row.
     *
     * @param credentialKey String vault credential key name
     * @return String domain-separated AAD context
     */
    public static String ereferralVaultAad(String credentialKey) {
        if (credentialKey == null || credentialKey.isBlank()) {
            throw new IllegalArgumentException("Vault credential key is required for envelope AAD");
        }
        return "ereferral_vault:" + credentialKey.trim();
    }

    /**
     * Encrypts sensitive UTF-8 material (JWK private keys, OAuth secrets, keystore material) with
     * AES-GCM authenticated encryption.
     *
     * @param plaintext String non-null secret value
     * @return String encrypted envelope string
     */
    public String encrypt(String plaintext) {
        return encrypt(plaintext, null);
    }

    /**
     * Encrypts sensitive UTF-8 material with domain-separated AES-GCM Additional Authenticated Data
     * (AAD) so ciphertexts cannot be substituted across tables or keys.
     *
     * @param plaintext  String non-null secret value
     * @param aadContext String optional context binding (e.g. {@link #signingKeyAad(String)})
     * @return String encrypted envelope string
     */
    public String encrypt(String plaintext, String aadContext) {
        if (plaintext == null || plaintext.isEmpty()) {
            throw new IllegalArgumentException("Secret plaintext must not be empty");
        }
        if (aadContext != null && !aadContext.isBlank()) {
            byte[] aad = buildV3Aad(aadContext);
            if (overrideKey != null) {
                return encryptWithKey(plaintext, overrideKey, ENVELOPE_V3_PREFIX, aad);
            }
            byte[] plainBytes = plaintext.getBytes(StandardCharsets.UTF_8);
            try {
                byte[] cipherBytes = EncryptionUtils.encrypt(plainBytes, aad);
                return ENVELOPE_V3_PREFIX + Base64.getEncoder().encodeToString(cipherBytes);
            } catch (Exception e) {
                throw new IllegalStateException("SMART envelope encryption failed", e);
            } finally {
                Arrays.fill(plainBytes, (byte) 0);
            }
        }
        if (overrideKey != null) {
            return encryptWithKey(plaintext, overrideKey, ENVELOPE_V2_PREFIX, ENVELOPE_V2_AAD);
        }
        try {
            return EncryptionUtils.encrypt(plaintext);
        } catch (Exception e) {
            throw new IllegalStateException("SMART envelope encryption failed", e);
        }
    }

    private static final String ENVELOPE_V2_PREFIX = "SMART_ENV_V2:";
    private static final String ENVELOPE_V3_PREFIX = "SMART_ENV_V3:";
    private static final byte[] ENVELOPE_V2_AAD = "CARLOS_SMART_ENVELOPE_V2".getBytes(StandardCharsets.UTF_8);

    /**
     * Decrypts a previously sealed envelope string without a table-specific AAD context.
     * Context-bound {@code SMART_ENV_V3:} ciphertexts are rejected unless decrypted with their
     * matching expected AAD via {@link #decrypt(String, String)}.
     *
     * @param ciphertext String encrypted envelope string
     * @return String decrypted UTF-8 plaintext
     */
    public String decrypt(String ciphertext) {
        return decrypt(ciphertext, null);
    }

    /**
     * Decrypts a previously sealed envelope string, enforcing AES-GCM AAD verification for
     * context-bound {@code SMART_ENV_V3:} ciphertexts while preserving legacy envelope readability
     * for pre-upgrade rows.
     *
     * @param ciphertext         String encrypted envelope string
     * @param expectedAadContext String optional expected context binding
     * @return String decrypted UTF-8 plaintext
     */
    public String decrypt(String ciphertext, String expectedAadContext) {
        if (ciphertext == null || ciphertext.isBlank()) {
            throw new IllegalArgumentException("Encrypted envelope must not be blank");
        }
        if (ciphertext.startsWith(ENVELOPE_V3_PREFIX)) {
            if (expectedAadContext == null || expectedAadContext.isBlank()) {
                throw new IllegalStateException("Context-bound SMART envelope requires matching AAD");
            }
            byte[] aad = buildV3Aad(expectedAadContext);
            if (overrideKey != null) {
                return decryptWithKey(ciphertext, overrideKey, ENVELOPE_V3_PREFIX, aad);
            }
            byte[] combined = Base64.getDecoder().decode(ciphertext.substring(ENVELOPE_V3_PREFIX.length()));
            if (combined.length <= GCM_IV_BYTES + 16) {
                throw new IllegalStateException("Malformed SMART envelope");
            }
            try {
                byte[] plain = EncryptionUtils.decrypt(combined, aad);
                try {
                    return new String(plain, StandardCharsets.UTF_8);
                } finally {
                    Arrays.fill(plain, (byte) 0);
                }
            } catch (Exception e) {
                throw new IllegalStateException("SMART envelope decryption failed", e);
            }
        }
        if (overrideKey != null) {
            if (ciphertext.startsWith(ENVELOPE_V2_PREFIX)) {
                return decryptWithKey(ciphertext, overrideKey, ENVELOPE_V2_PREFIX, ENVELOPE_V2_AAD);
            }
            if (ciphertext.startsWith(ENVELOPE_PREFIX)) {
                return decryptWithKey(ciphertext, overrideKey, ENVELOPE_PREFIX, null);
            }
            throw new IllegalStateException("Unencrypted or unrecognized SMART envelope rejected");
        }
        if (!EncryptionUtils.isEncrypted(ciphertext)) {
            throw new IllegalStateException("Unencrypted SMART secret envelope rejected");
        }
        try {
            return EncryptionUtils.decrypt(ciphertext);
        } catch (Exception e) {
            throw new IllegalStateException("SMART envelope decryption failed", e);
        }
    }

    private static byte[] buildV3Aad(String aadContext) {
        return ("CARLOS_SMART_ENVELOPE_V3:" + aadContext.trim()).getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Generates a new P-384 ({@code ES384}) or RSA-3072 ({@code RS256}, {@code RS384}) signing key
     * entity with public JWK metadata and encrypted private JWK material.
     *
     * @param algorithm  String one of {@link #SIGNING_ALGORITHMS}, or null for the default
     * @param actorUser  String acting administrator provider number
     * @param now        Instant creation timestamp
     * @return SmartSigningKey ready to persist
     */
    public SmartSigningKey generateSigningKey(String algorithm, String actorUser, Instant now) {
        Objects.requireNonNull(now, "now");
        String alg = algorithm == null ? DEFAULT_SIGNING_ALGORITHM : algorithm.trim();
        String kid = "smart-" + SmartSecretHasher.generateOpaqueToken().substring(0, 16);
        JWK jwk;
        try {
            if ("ES384".equals(alg)) {
                jwk = new ECKeyGenerator(Curve.P_384)
                        .keyID(kid)
                        .keyUse(KeyUse.SIGNATURE)
                        .algorithm(JWSAlgorithm.ES384)
                        .generate();
            } else if (SIGNING_ALGORITHMS.contains(alg)) {
                jwk = new RSAKeyGenerator(3072)
                        .keyID(kid)
                        .keyUse(KeyUse.SIGNATURE)
                        .algorithm(JWSAlgorithm.parse(alg))
                        .generate();
            } else {
                throw new IllegalArgumentException("Unsupported SMART signing algorithm: " + alg);
            }
        } catch (JOSEException e) {
            throw new IllegalStateException("Failed to generate SMART signing key", e);
        }

        SmartSigningKey entity = new SmartSigningKey();
        entity.setKid(kid);
        entity.setAlgorithm(alg);
        entity.setPublicJwkJson(jwk.toPublicJWK().toJSONString());
        entity.setEncryptedPrivateJwk(encrypt(jwk.toJSONString(), signingKeyAad(kid)));
        entity.setActive(true);
        entity.setCreatedAt(now);
        entity.setLastUpdateUser(actorUser);
        entity.setLastUpdateDate(now);
        return entity;
    }

    /**
     * Loads and decrypts the private {@link JWK} for signing OIDC {@code id_token}s.
     *
     * @param entity SmartSigningKey persisted key row
     * @return JWK private EC or RSA JWK
     */
    public JWK decryptPrivateJwk(SmartSigningKey entity) {
        Objects.requireNonNull(entity, "entity");
        String json = decrypt(entity.getEncryptedPrivateJwk(), signingKeyAad(entity.getKid()));
        try {
            JWK parsed = JWK.parse(json);
            if (!(parsed instanceof ECKey) && !(parsed instanceof RSAKey)) {
                throw new IllegalStateException("Unsupported SMART private JWK key type");
            }
            return parsed;
        } catch (ParseException e) {
            throw new IllegalStateException("Corrupt SMART signing key payload", e);
        }
    }

    /**
     * Builds the public JWKS map ({@code {"keys":[...]}}) strictly stripping any private parameters.
     *
     * @param activeKeys List&lt;SmartSigningKey&gt; active public keys
     * @return Map&lt;String, Object&gt; public JWK Set (never containing private material)
     */
    public Map<String, Object> exportPublicJwks(List<SmartSigningKey> activeKeys) {
        List<JWK> publicJwks = new ArrayList<>();
        if (activeKeys != null) {
            for (SmartSigningKey key : activeKeys) {
                if (key == null || !key.isActive() || key.getPublicJwkJson() == null) {
                    continue;
                }
                try {
                    publicJwks.add(JWK.parse(key.getPublicJwkJson()).toPublicJWK());
                } catch (ParseException e) {
                    throw new IllegalStateException("Stored public JWK is malformed", e);
                }
            }
        }
        return new JWKSet(publicJwks).toJSONObject(true);
    }

    private static String encryptWithKey(String plaintext, SecretKey key, String prefix, byte[] aad) {
        byte[] iv = new byte[GCM_IV_BYTES];
        RANDOM.nextBytes(iv);
        byte[] plainBytes = plaintext.getBytes(StandardCharsets.UTF_8);
        try {
            Cipher cipher = Cipher.getInstance(AES_GCM);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
            if (aad != null) {
                cipher.updateAAD(aad);
            }
            byte[] encrypted = cipher.doFinal(plainBytes);
            byte[] combined = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(encrypted, 0, combined, iv.length, encrypted.length);
            return prefix + Base64.getEncoder().encodeToString(combined);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("AES-GCM envelope encryption failed", e);
        } finally {
            Arrays.fill(plainBytes, (byte) 0);
        }
    }

    private static String decryptWithKey(String envelope, SecretKey key, String prefix, byte[] aad) {
        byte[] combined = Base64.getDecoder().decode(envelope.substring(prefix.length()));
        if (combined.length <= GCM_IV_BYTES + 16) {
            throw new IllegalStateException("Malformed SMART envelope");
        }
        byte[] iv = Arrays.copyOfRange(combined, 0, GCM_IV_BYTES);
        byte[] body = Arrays.copyOfRange(combined, GCM_IV_BYTES, combined.length);
        try {
            Cipher cipher = Cipher.getInstance(AES_GCM);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
            if (aad != null) {
                cipher.updateAAD(aad);
            }
            byte[] plain = cipher.doFinal(body);
            try {
                return new String(plain, StandardCharsets.UTF_8);
            } finally {
                Arrays.fill(plain, (byte) 0);
            }
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("AES-GCM envelope decryption failed", e);
        }
    }
}
