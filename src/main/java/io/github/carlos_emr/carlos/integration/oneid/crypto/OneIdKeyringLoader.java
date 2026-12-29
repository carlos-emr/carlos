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

import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdSettingException;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.Properties;
import java.util.TreeMap;

/**
 * Loads {@link OneIdKeyring} either from a server-owned external keyring properties file outside
 * the web root (validated through {@link PathValidationUtils}) or via HKDF-SHA256 derivation from
 * {@code encryption.util.secret.key} when no external keyring file is configured.
 *
 * <p>With a key file, the derived key is kept for reading: a clinic can set the file after ONE ID is
 * already in use, and what was saved until then is sealed with the derived key.</p>
 *
 * <h2>External Keyring File Format</h2>
 * <pre>
 * currentKeyId=2
 * key.1=&lt;Base64-encoded 32-byte AES-256 key&gt;
 * key.2=&lt;Base64-encoded 32-byte AES-256 key&gt;
 * </pre>
 *
 * @since 2026-12-05
 */
public final class OneIdKeyringLoader {

    private static final String KEY_PREFIX = "key.";
    private static final String CURRENT_KEY_ID_PROP = "currentKeyId";

    private OneIdKeyringLoader() {
    }

    /**
     * Resolves the {@link OneIdKeyring} of this deployment. A key file that is set but cannot be used
     * is an error, never a reason to seal with the derived key instead.
     *
     * @param trustRoots OneIdDeploymentTrustRoots server-owned settings that name the key file
     * @return OneIdKeyring validated immutable keyring
     * @throws OneIdSettingException if the key file, or without one the application secret, is unusable
     */
    public static OneIdKeyring loadFromCarlosProperties(
            OneIdDeploymentTrustRoots trustRoots) {
        if (trustRoots == null) {
            throw new OneIdEnvelopeException(
                    OneIdEnvelopeException.Reason.KEY_UNAVAILABLE,
                    "ONE ID deployment trust roots must not be null");
        }
        String secretKey = io.github.carlos_emr.CarlosProperties.getInstance()
                .getProperty(EncryptionUtils.SECRET_KEY_ENV_VAR);
        String keyringFile = trustRoots.getKeyringFilePath().orElse(null);
        try {
            return load(keyringFile, trustRoots.getKeyringDir().orElse(null), secretKey);
        } catch (OneIdEnvelopeException | IllegalArgumentException e) {
            throw new OneIdSettingException(keyringFile != null
                    ? OneIdDeploymentTrustRoots.PROP_KEYRING_FILE : EncryptionUtils.SECRET_KEY_ENV_VAR, e);
        }
    }

    /**
     * Resolves a {@link OneIdKeyring} from either an external server-owned keyring file or the
     * derived application secret fallback.
     *
     * @param keyringFilePath      String optional path to an external keyring properties file
     * @param allowedKeyringDir    Path required server-owned base directory when {@code keyringFilePath} is set
     * @param applicationSecretKey String {@code encryption.util.secret.key}: the only key source
     *                             without a key file; with one it is optional and only reads
     * @return OneIdKeyring validated immutable keyring
     * @throws OneIdEnvelopeException if the keyring file cannot be validated/parsed or no key source exists
     */
    public static OneIdKeyring load(
            String keyringFilePath,
            Path allowedKeyringDir,
            String applicationSecretKey) {
        if (keyringFilePath != null && !keyringFilePath.isBlank()) {
            if (allowedKeyringDir == null) {
                throw new OneIdEnvelopeException(
                        OneIdEnvelopeException.Reason.KEY_UNAVAILABLE,
                        "Allowed keyring base directory must be configured when external keyring file is set");
            }
            OneIdKeyring fromFile = loadFromFile(Path.of(keyringFilePath.trim()), allowedKeyringDir);
            return applicationSecretKey == null || applicationSecretKey.isBlank()
                    ? fromFile : fromFile.withDerivedKeyForReading(applicationSecretKey);
        }
        return OneIdKeyring.fromDerivedMasterKey(applicationSecretKey);
    }

    /**
     * Loads and parses a numbered AES-256 keyring file after enforcing {@link PathValidationUtils}
     * containment inside {@code allowedBaseDir}.
     *
     * @param keyringFile    Path path to the keyring properties file
     * @param allowedBaseDir Path server-owned allowed directory containing the keyring file
     * @return OneIdKeyring validated immutable keyring
     * @throws OneIdEnvelopeException if path validation, I/O, or parsing fails
     */
    public static OneIdKeyring loadFromFile(Path keyringFile, Path allowedBaseDir) {
        if (keyringFile == null || allowedBaseDir == null) {
            throw new OneIdEnvelopeException(
                    OneIdEnvelopeException.Reason.KEY_UNAVAILABLE,
                    "ONE ID keyring file and allowed directory must be non-null");
        }
        File validatedFile;
        try {
            validatedFile = PathValidationUtils.validateExistingPath(
                    keyringFile.toFile(), allowedBaseDir.toFile());
        } catch (SecurityException | IllegalArgumentException e) {
            throw new OneIdEnvelopeException(
                    OneIdEnvelopeException.Reason.KEY_UNAVAILABLE,
                    "ONE ID keyring path failed server boundary validation",
                    e);
        }
        if (!validatedFile.isFile() || !validatedFile.canRead()) {
            throw new OneIdEnvelopeException(
                    OneIdEnvelopeException.Reason.KEY_UNAVAILABLE,
                    "ONE ID keyring file does not exist or is not readable");
        }

        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(validatedFile.toPath())) {
            props.load(in);
        } catch (IOException e) {
            throw new OneIdEnvelopeException(
                    OneIdEnvelopeException.Reason.KEY_UNAVAILABLE,
                    "Unable to read ONE ID keyring file",
                    e);
        }
        return parseProperties(props);
    }

    /**
     * Parses keyring entries from loaded {@link Properties}.
     *
     * @param props Properties containing {@code currentKeyId} and {@code key.<id>} entries
     * @return OneIdKeyring validated keyring
     * @throws OneIdEnvelopeException if any entry is malformed or missing
     */
    public static OneIdKeyring parseProperties(Properties props) {
        if (props == null) {
            throw new OneIdEnvelopeException(
                    OneIdEnvelopeException.Reason.KEY_UNAVAILABLE,
                    "ONE ID keyring properties must not be null");
        }
        String currentRaw = props.getProperty(CURRENT_KEY_ID_PROP);
        if (currentRaw == null || currentRaw.isBlank()) {
            throw new OneIdEnvelopeException(
                    OneIdEnvelopeException.Reason.KEY_UNAVAILABLE,
                    "ONE ID keyring is missing currentKeyId");
        }
        int currentKeyId;
        try {
            currentKeyId = Integer.parseInt(currentRaw.trim());
        } catch (NumberFormatException e) {
            throw new OneIdEnvelopeException(
                    OneIdEnvelopeException.Reason.KEY_UNAVAILABLE,
                    "ONE ID keyring currentKeyId is not a valid integer",
                    e);
        }

        TreeMap<Integer, byte[]> material = new TreeMap<>();
        try {
            for (String name : props.stringPropertyNames()) {
                if (!name.startsWith(KEY_PREFIX)) {
                    continue;
                }
                int keyId;
                try {
                    keyId = Integer.parseInt(name.substring(KEY_PREFIX.length()).trim());
                } catch (NumberFormatException e) {
                    throw new OneIdEnvelopeException(
                            OneIdEnvelopeException.Reason.KEY_UNAVAILABLE,
                            "ONE ID keyring contains a non-numeric key id entry",
                            e);
                }
                String encoded = props.getProperty(name);
                if (encoded == null || encoded.isBlank()) {
                    throw new OneIdEnvelopeException(
                            OneIdEnvelopeException.Reason.KEY_UNAVAILABLE,
                            "ONE ID keyring key " + keyId + " value is blank");
                }
                byte[] decoded;
                try {
                    decoded = Base64.getDecoder().decode(encoded.trim());
                } catch (IllegalArgumentException e) {
                    throw new OneIdEnvelopeException(
                            OneIdEnvelopeException.Reason.KEY_UNAVAILABLE,
                            "ONE ID keyring key " + keyId + " is not valid Base64",
                            e);
                }
                material.put(keyId, decoded);
            }
            return new OneIdKeyring(currentKeyId, material);
        } catch (IllegalArgumentException e) {
            throw new OneIdEnvelopeException(
                    OneIdEnvelopeException.Reason.KEY_UNAVAILABLE,
                    "ONE ID keyring configuration is invalid: " + e.getMessage(),
                    e);
        } finally {
            material.values().forEach(bytes -> Arrays.fill(bytes, (byte) 0));
        }
    }
}
