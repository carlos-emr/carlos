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

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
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
 * @since 2026-12-05
 */
public final class OneIdKeyring {

    /** Required AES-256 key length in bytes. */
    public static final int KEY_BYTES = 32;

    private static final String KEY_ALGORITHM = "AES";

    private final int currentKeyId;
    private final SortedMap<Integer, SecretKey> keys;

    /**
     * Constructs an immutable keyring from numbered 32-byte AES keys.
     *
     * @param currentKeyId int positive key id used for sealing new envelopes
     * @param keyMaterial  Map&lt;Integer, byte[]&gt; map of positive key ids to 32-byte AES keys
     * @throws IllegalArgumentException if the map is empty, any key id is non-positive, any key is
     *                                  not 32 bytes, or {@code currentKeyId} is absent
     */
    public OneIdKeyring(int currentKeyId, Map<Integer, byte[]> keyMaterial) {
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
            return new OneIdKeyring(1, Map.of(1, derived));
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
        TreeMap<Integer, byte[]> material = new TreeMap<>();
        try {
            for (Map.Entry<Integer, SecretKey> entry : keys.entrySet()) {
                material.put(entry.getKey(), entry.getValue().getEncoded());
            }
            material.computeIfAbsent(nextKeyId, id -> randomKeyBytes(random));
            return new OneIdKeyring(nextKeyId, material);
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
     * Returns the current AES-256 {@link SecretKey}.
     *
     * @return SecretKey current sealing key
     */
    SecretKey currentKey() {
        return keys.get(currentKeyId);
    }

    /**
     * Looks up a retained key by identifier.
     *
     * @param keyId int positive key identifier from an envelope header
     * @return Optional&lt;SecretKey&gt; matching key if present
     */
    Optional<SecretKey> key(int keyId) {
        return Optional.ofNullable(keys.get(keyId));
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
