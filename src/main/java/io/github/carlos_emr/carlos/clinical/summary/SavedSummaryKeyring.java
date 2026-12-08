/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.clinical.summary;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

/**
 * The AES-256 keys that seal saved document summaries: one current key for sealing, and every older key kept for
 * opening rows sealed before a rotation.
 *
 * <p>This is the summaries' own keyring, never the outbound email archive's or myCarlos's: a leak of one never opens
 * the others, and each can be rotated on its own schedule. The file format is the one
 * {@link SavedSummaryKeyringParser} reads.</p>
 *
 * <p>Key material never leaves this package: only {@link SavedSummaryEnvelope} asks for a key, and
 * {@link #toString()} names key ids only.</p>
 *
 * @since 2026-12-03
 */
public final class SavedSummaryKeyring {
    /** Bytes in one AES-256 key. */
    public static final int KEY_BYTES = 32;

    private final int currentKeyId;
    private final Map<Integer, SecretKey> keys;

    /**
     * @param currentKeyId the key new rows are sealed with; must be in {@code keyMaterial}
     * @param keyMaterial key id to exactly {@link #KEY_BYTES} raw bytes; copied, so the caller may wipe its arrays
     * @throws IllegalArgumentException when the keyring is empty, an id is not positive, a key has the wrong length,
     *     or the current id names no key
     */
    public SavedSummaryKeyring(int currentKeyId, Map<Integer, byte[]> keyMaterial) {
        if (keyMaterial == null || keyMaterial.isEmpty()) {
            throw new IllegalArgumentException("The summary keyring holds no keys");
        }
        TreeMap<Integer, SecretKey> copy = new TreeMap<>();
        for (Map.Entry<Integer, byte[]> entry : keyMaterial.entrySet()) {
            if (entry.getKey() == null || entry.getKey() <= 0) {
                throw new IllegalArgumentException("A summary key id is not a positive number");
            }
            byte[] material = entry.getValue();
            if (material == null || material.length != KEY_BYTES) {
                throw new IllegalArgumentException("Summary key " + entry.getKey() + " is not " + KEY_BYTES + " bytes");
            }
            byte[] own = Arrays.copyOf(material, KEY_BYTES);
            copy.put(entry.getKey(), new SecretKeySpec(own, "AES"));
            Arrays.fill(own, (byte) 0);
        }
        if (!copy.containsKey(currentKeyId)) {
            throw new IllegalArgumentException("The current summary key " + currentKeyId + " is not in the keyring");
        }
        this.currentKeyId = currentKeyId;
        this.keys = Collections.unmodifiableMap(copy);
    }

    /** @return the id new rows are sealed with */
    public int currentKeyId() {
        return currentKeyId;
    }

    /** @return every key id this keyring can open, in order */
    public SortedSet<Integer> keyIds() {
        return Collections.unmodifiableSortedSet(new TreeSet<>(keys.keySet()));
    }

    SecretKey currentKey() {
        return keys.get(currentKeyId);
    }

    Optional<SecretKey> key(int keyId) {
        return Optional.ofNullable(keys.get(keyId));
    }

    /** Key ids only: never key material. */
    @Override
    public String toString() {
        return "SavedSummaryKeyring[current=" + currentKeyId + ", keys=" + keys.keySet() + "]";
    }
}
