/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportProtectedFiles;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Properties;

/**
 * Store clinic policy only when the installer has enabled administrator-managed settings.
 * A site with a root-owned policy keeps that authority.
 *
 * @since 2026-12-29
 */
public final class CdsExportClinicSettings {
    static final String ROOT = "cds.export.settingsRoot";
    public static final String PASSWORD = "clinic-password";
    public static final String CERTIFICATE = "clinic-certificate";
    public static final String UNPROTECTED = "clinic-unprotected-acknowledged";
    public static final String AUDIT = "clinic";
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    private final String directory;

    CdsExportClinicSettings(Properties properties) {
        this.directory = properties.getProperty(ROOT);
    }

    /**
     * Check the installer option without opening any files.
     *
     * @return boolean true if an administrator-managed directory was configured
     */
    public boolean managed() {
        return directory != null;
    }

    /**
     * Clinic-approved identifiers and delivery options. The certificate is public material.
     *
     * @param enabled boolean allowing chart exports
     * @param namespace String assigning authority for chart identifiers
     * @param clinic String clinic name
     * @param contact String clinic contact information
     * @param audit String disclosure audit instructions
     * @param recipient String recipient label
     * @param certificate String Base64 DER X.509 certificate or the empty string
     * @param allowUnprotected boolean permitting separately acknowledged unprotected downloads
     */
    public record Policy(boolean enabled, String namespace, String clinic, String contact, String audit,
                         String recipient, String certificate, boolean allowUnprotected) {
        @Override public String toString() { return "Policy[protected]"; }

        X509Certificate recipientCertificate() throws IOException {
            if (certificate.isEmpty()) return null;
            try {
                var input = new ByteArrayInputStream(Base64.getDecoder().decode(certificate));
                var parsed = (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(input);
                if (input.available() != 0 || !Base64.getEncoder().encodeToString(parsed.getEncoded()).equals(certificate))
                    throw invalid();
                return parsed;
            } catch (GeneralSecurityException | IllegalArgumentException malformed) {
                throw invalid();
            }
        }

        void validate() throws IOException {
            if (namespace == null || !namespace.matches("[A-Za-z0-9_][A-Za-z0-9_.:-]{0,127}")
                    || !text(clinic, 512) || !text(contact, 4096) || !text(audit, 4096)
                    || !text(recipient, 128) || certificate == null || certificate.length() > 16384) throw invalid();
            recipientCertificate();
        }

        byte[] bytes() throws IOException {
            return JSON.writeValueAsBytes(this);
        }

        private static boolean text(String value, int max) {
            return value != null && !value.isBlank() && value.length() <= max
                    && value.codePoints().noneMatch(Character::isISOControl)
                    && CdsExportNativeFieldAssessments.legal(value, max);
        }
    }

    private Path root() throws IOException {
        if (!managed()) throw invalid();
        return CdsExportProtectedFiles.dataDirectory(CdsExportProtectedFiles.absolute(directory));
    }

    /**
     * Read and validate the protected settings on each call.
     *
     * @return Policy currently saved, or null before the first save
     * @throws IOException if settings are unmanaged, insecure, unreadable or invalid
     */
    public Policy current() throws IOException {
        Path file = root().resolve("clinic.json");
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) return null;
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > 131072
                || !Files.getPosixFilePermissions(file, LinkOption.NOFOLLOW_LINKS)
                        .equals(PosixFilePermissions.fromString("rw-------"))) throw invalid();
        try (var input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            Policy policy = JSON.readValue(input, Policy.class);
            if (policy == null) throw invalid();
            policy.validate();
            return policy;
        } catch (IOException | RuntimeException failure) {
            throw invalid();
        }
    }

    /**
     * Validate the fields and any active recipient certificate before atomically replacing the private policy file.
     *
     * @param policy Policy submitted by the authorized administrator
     * @throws IOException for invalid fields, an unsuitable certificate, unsafe storage or a failed atomic replacement
     */
    public synchronized void save(Policy policy) throws IOException {
        policy.validate();
        X509Certificate certificate = policy.recipientCertificate();
        if (certificate != null && policy.enabled())
            CdsExportDeliveryComposer.validateRecipient(certificate, fingerprint(certificate), Instant.now());
        Path root = root();
        Path temporary = Files.createTempFile(root, ".settings-", ".tmp",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        try {
            Files.write(temporary, policy.bytes(), LinkOption.NOFOLLOW_LINKS);
            Files.move(temporary, root.resolve("clinic.json"), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    static String fingerprint(X509Certificate certificate) throws IOException {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded()));
        } catch (GeneralSecurityException failure) {
            throw invalid();
        }
    }

    private static IOException invalid() {
        return new IOException("CDS_EXPORT_CONFIGURATION_INVALID");
    }
}
