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
package io.github.carlos_emr.carlos.integration.oneid.crypto;

import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Immutable numbered AES-256 keyring for {@code {ONEID1}} authenticated encryption envelopes.
 *
 * <p>Historical keys are retained by positive integer {@code keyId} so ciphertexts sealed prior to
 * routine key rotation or backup restoration remain readable while newly sealed records always use
 * {@link #currentKeyId()}. {@link #toString()} reports only key identifiers and never exposes raw
 * key material.</p>
 *
 * <p>A clinic that starts with the derived key and sets a key file later has data sealed under the
 * derived key {@code 1}. {@link #withDerivedKeyForReading} keeps that key for reading, beside a key
 * {@code 1} of the file's own.</p>
 *
 * @since 2026-12-05
 */
public final class OneIdKeyring {

    /** Required AES-256 key length in bytes. */
    public static final int KEY_BYTES = 32;

    private static final String KEY_ALGORITHM = "AES";
    private static final String LAUNCH_NONCE_DOMAIN = "ONEID-LAUNCH-NONCE-V1";
    private static final long MAX_CLOCK_SKEW_SECONDS = 60L;
    private static final SecureRandom NONCE_RANDOM = new SecureRandom();
    private static final HexFormat LOWER_HEX = HexFormat.of();

    /** The identifier of the key derived from the application secret. */
    private static final int DERIVED_KEY_ID = 1;

    private final int currentKeyId;
    private final SortedMap<Integer, SecretKey> keys;
    /** The derived key {@code 1} of the time before the key file; {@code null} when there is none. */
    private final SecretKey derivedKeyForReading;

    /**
     * Constructs an immutable keyring from numbered 32-byte AES keys.
     *
     * @param currentKeyId int positive key id used for sealing new envelopes
     * @param keyMaterial  Map&lt;Integer, byte[]&gt; map of positive key ids to 32-byte AES keys
     * @throws IllegalArgumentException if the map is empty, any key id is non-positive, any key is
     *                                  not 32 bytes, or {@code currentKeyId} is absent
     */
    public OneIdKeyring(int currentKeyId, Map<Integer, byte[]> keyMaterial) {
        this(currentKeyId, keyMaterial, null);
    }

    private OneIdKeyring(int currentKeyId, Map<Integer, byte[]> keyMaterial, SecretKey derivedKeyForReading) {
        if (keyMaterial == null || keyMaterial.isEmpty()) {
            throw new IllegalArgumentException("ONE ID keyring must contain at least one key");
        }
        TreeMap<Integer, SecretKey> copy = new TreeMap<>();
        for (Map.Entry<Integer, byte[]> entry : keyMaterial.entrySet()) {
            Integer keyId = entry.getKey();
            if (keyId == null || keyId <= 0) {
                throw new IllegalArgumentException("ONE ID key ids must be positive integers");
            }
            byte[] raw = entry.getValue();
            if (raw == null || raw.length != KEY_BYTES) {
                throw new IllegalArgumentException(
                        "ONE ID key " + keyId + " must be exactly " + KEY_BYTES + " bytes");
            }
            copy.put(keyId, new SecretKeySpec(Arrays.copyOf(raw, raw.length), KEY_ALGORITHM));
        }
        if (!copy.containsKey(currentKeyId)) {
            throw new IllegalArgumentException(
                    "Current ONE ID key id " + currentKeyId + " is not present in keyring");
        }
        this.currentKeyId = currentKeyId;
        this.keys = Collections.unmodifiableSortedMap(copy);
        this.derivedKeyForReading = derivedKeyForReading;
    }

    /**
     * Creates a single-key keyring holding key {@code 1} derived via HKDF-SHA256 from
     * {@code encryption.util.secret.key}.
     *
     * @param applicationSecretKey String value of {@code encryption.util.secret.key}
     * @return OneIdKeyring keyring containing derived key id {@code 1}
     */
    public static OneIdKeyring fromDerivedMasterKey(String applicationSecretKey) {
        byte[] derived = OneIdKeyDerivation.deriveDefaultKey1(applicationSecretKey);
        try {
            return new OneIdKeyring(DERIVED_KEY_ID, Map.of(DERIVED_KEY_ID, derived));
        } finally {
            Arrays.fill(derived, (byte) 0);
        }
    }

    /**
     * Returns this keyring with the key derived from {@code encryption.util.secret.key} added for
     * reading what was sealed before the key file was set. It never seals, and it is not one of
     * {@link #keyIds()}.
     *
     * @param applicationSecretKey String value of {@code encryption.util.secret.key}
     * @return OneIdKeyring the same numbered keys, and the derived key for reading
     */
    OneIdKeyring withDerivedKeyForReading(String applicationSecretKey) {
        byte[] derived = OneIdKeyDerivation.deriveDefaultKey1(applicationSecretKey);
        try {
            return copyWith(currentKeyId, new SecretKeySpec(derived, KEY_ALGORITHM), null);
        } finally {
            Arrays.fill(derived, (byte) 0);
        }
    }

    /**
     * Generates a fresh single-key keyring using the supplied {@link SecureRandom}.
     *
     * @param keyId  int positive key identifier
     * @param random SecureRandom cryptographically strong RNG
     * @return OneIdKeyring newly generated keyring
     */
    public static OneIdKeyring generate(int keyId, SecureRandom random) {
        byte[] raw = randomKeyBytes(random);
        try {
            return new OneIdKeyring(keyId, Map.of(keyId, raw));
        } finally {
            Arrays.fill(raw, (byte) 0);
        }
    }

    /**
     * Returns a new keyring with {@code nextKeyId} active while retaining every previous key.
     *
     * @param nextKeyId int positive key id to activate (generated if not already present)
     * @param random    SecureRandom cryptographically strong RNG
     * @return OneIdKeyring rotated keyring
     */
    public OneIdKeyring withRotatedCurrentKey(int nextKeyId, SecureRandom random) {
        return copyWith(nextKeyId, derivedKeyForReading, random);
    }

    /** These numbered keys, with a new one from {@code random} when {@code nextKeyId} is not among them. */
    private OneIdKeyring copyWith(int nextKeyId, SecretKey derivedKey, SecureRandom random) {
        TreeMap<Integer, byte[]> material = new TreeMap<>();
        try {
            for (Map.Entry<Integer, SecretKey> entry : keys.entrySet()) {
                material.put(entry.getKey(), entry.getValue().getEncoded());
            }
            material.computeIfAbsent(nextKeyId, id -> randomKeyBytes(random));
            return new OneIdKeyring(nextKeyId, material, derivedKey);
        } finally {
            material.values().forEach(bytes -> Arrays.fill(bytes, (byte) 0));
        }
    }

    /**
     * Returns the positive key id used when sealing new envelopes.
     *
     * @return int current key identifier
     */
    public int currentKeyId() {
        return currentKeyId;
    }

    /**
     * Returns all retained key identifiers in ascending order.
     *
     * @return SortedSet&lt;Integer&gt; immutable ascending set of key identifiers
     */
    public SortedSet<Integer> keyIds() {
        return Collections.unmodifiableSortedSet(new TreeSet<>(keys.keySet()));
    }

    /**
     * Mints a stateless, cluster-verifiable HMAC-SHA256 launch nonce for {@code POST /oneId/login}
     * without creating an {@code HttpSession}.
     *
     * @param deploymentId String server-owned ONE ID deployment identifier
     * @param now          Instant current UTC instant
     * @return String dot-delimited {@code keyId.epochSeconds.randomHex.hmacHex} token
     */
    public String mintLaunchNonce(String deploymentId, Instant now) {
        if (deploymentId == null || deploymentId.isBlank() || now == null) {
            throw new IllegalArgumentException("deploymentId and now are required");
        }
        byte[] randomBytes = new byte[12];
        NONCE_RANDOM.nextBytes(randomBytes);
        String randHex = LOWER_HEX.formatHex(randomBytes);
        long epochSec = now.getEpochSecond();
        String payload = currentKeyId + "." + epochSec + "." + randHex;
        String macHex = computeLaunchNonceMac(currentKey(), deploymentId, payload);
        return payload + "." + macHex;
    }

    /**
     * Verification outcome for a stateless ONE ID launch nonce.
     */
    public enum LaunchNonceCheck {
        /** Format, HMAC signature, deployment binding, and age window all verified. */
        VALID,
        /** Format, deployment binding, and HMAC signature verified, but token exceeded maxAge. */
        EXPIRED,
        /** Missing, malformed, future-skewed, unknown key, or invalid HMAC signature. */
        INVALID
    }

    /**
     * Verifies a stateless HMAC-SHA256 launch nonce minted by any cluster node sharing this keyring.
     *
     * @param deploymentId String server-owned ONE ID deployment identifier
     * @param token        String submitted launch nonce token
     * @param now          Instant current UTC instant
     * @param maxAge       Duration maximum permitted token age
     * @return boolean {@code true} only when format, key id, age window, and HMAC all verify
     */
    public boolean verifyLaunchNonce(String deploymentId, String token, Instant now, Duration maxAge) {
        return checkLaunchNonce(deploymentId, token, now, maxAge) == LaunchNonceCheck.VALID;
    }

    /**
     * Checks a stateless HMAC-SHA256 launch nonce, distinguishing a validly signed but expired
     * login-page nonce from a malformed or forged token.
     *
     * @param deploymentId String server-owned ONE ID deployment identifier
     * @param token        String submitted launch nonce token
     * @param now          Instant current UTC instant
     * @param maxAge       Duration maximum permitted token age
     * @return LaunchNonceCheck {@code VALID}, {@code EXPIRED}, or {@code INVALID}
     */
    public LaunchNonceCheck checkLaunchNonce(String deploymentId, String token, Instant now, Duration maxAge) {
        if (deploymentId == null || deploymentId.isBlank() || token == null || token.isBlank()
                || now == null || maxAge == null || token.length() > 256) {
            return LaunchNonceCheck.INVALID;
        }
        String[] parts = token.split("\\.", -1);
        if (parts.length != 4 || parts[2].length() != 24 || parts[3].length() != 64) {
            return LaunchNonceCheck.INVALID;
        }
        int keyId;
        long issuedEpochSec;
        try {
            keyId = Integer.parseInt(parts[0]);
            issuedEpochSec = Long.parseLong(parts[1]);
        } catch (NumberFormatException e) {
            return LaunchNonceCheck.INVALID;
        }
        SecretKey key = keys.get(keyId);
        if (key == null) {
            return LaunchNonceCheck.INVALID;
        }
        String payload = parts[0] + "." + parts[1] + "." + parts[2];
        String expectedMac = computeLaunchNonceMac(key, deploymentId, payload);
        if (!MessageDigest.isEqual(
                expectedMac.getBytes(StandardCharsets.US_ASCII),
                parts[3].getBytes(StandardCharsets.US_ASCII))) {
            return LaunchNonceCheck.INVALID;
        }
        long nowSec = now.getEpochSecond();
        if (issuedEpochSec > nowSec + MAX_CLOCK_SKEW_SECONDS) {
            return LaunchNonceCheck.INVALID;
        }
        if (nowSec - issuedEpochSec > maxAge.toSeconds()) {
            return LaunchNonceCheck.EXPIRED;
        }
        return LaunchNonceCheck.VALID;
    }

    private static String computeLaunchNonceMac(SecretKey key, String deploymentId, String payload) {
        byte[] rawKey = key.getEncoded();
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(rawKey, "HmacSHA256"));
            byte[] input = (LAUNCH_NONCE_DOMAIN + "|" + deploymentId + "|" + payload)
                    .getBytes(StandardCharsets.UTF_8);
            return LOWER_HEX.formatHex(mac.doFinal(input));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 unavailable for ONE ID launch nonce", e);
        } finally {
            Arrays.fill(rawKey, (byte) 0);
        }
    }

    /**
     * Returns the current AES-256 {@link SecretKey}.
     *
     * @return SecretKey current sealing key
     */
    SecretKey currentKey() {
        return keys.get(currentKeyId);
    }

    /**
     * Returns the keys an envelope with this identifier can have been sealed with, in the order to
     * try them. Only identifier {@code 1} can have two: the key file's own and the derived one.
     *
     * @param keyId int positive key identifier from an envelope header
     * @return List&lt;SecretKey&gt; the keys to try; empty when the identifier is unknown
     */
    List<SecretKey> keysToRead(int keyId) {
        List<SecretKey> candidates = new ArrayList<>(2);
        if (keys.containsKey(keyId)) {
            candidates.add(keys.get(keyId));
        }
        if (keyId == DERIVED_KEY_ID && derivedKeyForReading != null) {
            candidates.add(derivedKeyForReading);
        }
        return candidates;
    }

    private static byte[] randomKeyBytes(SecureRandom random) {
        byte[] raw = new byte[KEY_BYTES];
        random.nextBytes(raw);
        return raw;
    }

    @Override
    public String toString() {
        return "OneIdKeyring[currentKeyId=" + currentKeyId + ", keyIds=" + keys.keySet() + "]";
    }
}
