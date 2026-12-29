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
package io.github.carlos_emr.carlos.integration.hrm.ingest;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * Computes OSCAR 19-compatible MD5 deduplication digests and SHA-256 operational audit
 * hashes for validated OntarioMD HRM XML payloads.
 *
 * <p>MD5 is used exclusively for backward compatibility with existing {@code HRMDocument}
 * deduplication lookup columns ({@code reportHash}, {@code reportLessTransactionInfoHash},
 * {@code reportLessDemographicInfoHash}). Security/integrity auditing uses SHA-256.</p>
 *
 * <p>OntarioMD gives every message its own Message Unique ID, also when a hospital sends the same
 * report again (HRM 4.3, section 2.8.1), so its value is left out of every deduplication digest.
 * The SHA-256 digest covers the bytes as received.</p>
 *
 * @since 2026-12-20
 */
public final class HrmDigestCalculator {

    private static final Pattern TRANSACTION_INFO_BLOCK = Pattern.compile(
            "<(?:[A-Za-z_][\\w.-]*:)?TransactionInformation\\b[^>]*>.*?</(?:[A-Za-z_][\\w.-]*:)?TransactionInformation>"
                    + "|<(?:[A-Za-z_][\\w.-]*:)?TransactionInformation\\b[^>]*/>",
            Pattern.DOTALL);

    private static final Pattern DEMOGRAPHICS_BLOCK = Pattern.compile(
            "<(?:[A-Za-z_][\\w.-]*:)?Demographics\\b[^>]*>.*?</(?:[A-Za-z_][\\w.-]*:)?Demographics>"
                    + "|<(?:[A-Za-z_][\\w.-]*:)?Demographics\\b[^>]*/>",
            Pattern.DOTALL);

    private static final Pattern MESSAGE_UNIQUE_ID_VALUE = elementContent("MessageUniqueID");
    private static final Pattern TRANSACTION_INFO_CONTENT = elementContent("TransactionInformation");
    private static final Pattern DEMOGRAPHICS_CONTENT = elementContent("Demographics");

    private HrmDigestCalculator() {
    }

    /**
     * Computes all three OSCAR 19 MD5 digests plus the SHA-256 payload digest.
     *
     * @param xmlBytes byte[] validated UTF-8 HRM XML document bytes
     * @return HrmReportDigests computed digest bundle
     */
    public static HrmReportDigests compute(byte[] xmlBytes) {
        if (xmlBytes == null || xmlBytes.length == 0) {
            throw new IllegalArgumentException("HRM XML bytes must not be empty");
        }
        String xmlText = new String(xmlBytes, StandardCharsets.UTF_8);
        String withoutMessageId = emptied(MESSAGE_UNIQUE_ID_VALUE, xmlText);
        String withoutTransaction = TRANSACTION_INFO_BLOCK.matcher(xmlText).replaceAll("");
        String withoutDemographics = DEMOGRAPHICS_BLOCK.matcher(withoutMessageId).replaceAll("");

        return new HrmReportDigests(
                md5Hex(withoutMessageId.getBytes(StandardCharsets.UTF_8)),
                md5Hex(withoutTransaction.getBytes(StandardCharsets.UTF_8)),
                md5Hex(withoutDemographics.getBytes(StandardCharsets.UTF_8)),
                sha256Hex(xmlBytes));
    }

    /**
     * Computes the digests in the form the former importer stored them, in which the changing
     * elements were emptied and their tags kept. Used only to find reports that were brought over
     * from OSCAR 19; new reports are stored with {@link #compute(byte[])}.
     *
     * @param xmlBytes byte[] validated UTF-8 HRM XML document bytes
     * @return HrmReportDigests digest bundle to look migrated reports up with
     */
    static HrmReportDigests computeFormerImporterStyle(byte[] xmlBytes) {
        String xmlText = new String(xmlBytes, StandardCharsets.UTF_8);
        String withoutMessageId = emptied(MESSAGE_UNIQUE_ID_VALUE, xmlText);
        return new HrmReportDigests(
                md5Hex(withoutMessageId.getBytes(StandardCharsets.UTF_8)),
                md5Hex(emptied(TRANSACTION_INFO_CONTENT, xmlText).getBytes(StandardCharsets.UTF_8)),
                md5Hex(emptied(DEMOGRAPHICS_CONTENT, withoutMessageId).getBytes(StandardCharsets.UTF_8)),
                sha256Hex(xmlBytes));
    }

    private static Pattern elementContent(String localName) {
        return Pattern.compile(
                "(<(?:[A-Za-z_][\\w.-]*:)?" + localName + "\\b[^>]*(?<!/)>).*?(</(?:[A-Za-z_][\\w.-]*:)?"
                        + localName + ">)",
                Pattern.DOTALL);
    }

    private static String emptied(Pattern elementContent, String xmlText) {
        return elementContent.matcher(xmlText).replaceAll("$1$2");
    }

    @SuppressFBWarnings(
            value = "WEAK_MESSAGE_DIGEST_MD5",
            justification = "OSCAR 19 HRMDocument deduplication columns require MD5 hex digests for compatibility with historical records; operational auditing uses SHA-256")
    static String md5Hex(byte[] data) {
        try {
            // nosemgrep: java.lang.security.audit.crypto.use-of-md5.use-of-md5 -- OSCAR 19 HRMDocument deduplication schema contract (non-cryptographic); audit digest uses SHA-256
            MessageDigest md = MessageDigest.getInstance("MD5"); // NOSONAR java:S4790 OSCAR 19 HRMDocument dedup schema requires MD5
            return HexFormat.of().formatHex(md.digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("MD5 algorithm unavailable", e);
        }
    }

    static String sha256Hex(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }
    }
}
