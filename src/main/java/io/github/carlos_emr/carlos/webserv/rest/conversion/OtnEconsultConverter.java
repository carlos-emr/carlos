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
package io.github.carlos_emr.carlos.webserv.rest.conversion;

import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.webserv.rest.to.model.OtnEconsult;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Date;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Clean-room converter between {@link OtnEconsult} REST transfer objects and CARLOS
 * {@link Document} entities for Ontario OTN eConsult PDF imports.
 *
 * <p>Computes a deterministic SHA-256 deduplication marker ({@code <otn-import sha256="..."/>})
 * checked by {@code DocumentManagerImpl.addDocument} for idempotent retries, sets
 * {@code doctype = "econsult"}, HTML-encodes {@code docdesc} via
 * {@link SafeEncode#forHtmlContent(String)} bounded by Unicode code points and whole HTML entities
 * to {@link Document#DESCRIPTION_MAX_LENGTH}, sanitizes filenames against path traversal, and uses
 * zero XML parsers (eliminating any XXE surface).</p>
 *
 * @since 2026-12-21
 */
public class OtnEconsultConverter extends AbstractConverter<Document, OtnEconsult> {

    private static final String DEFAULT_CONTENT_TYPE = "application/pdf";
    private static final String SOURCE_OTN = "OTN";

    @Override
    public Document getAsDomainObject(LoggedInInfo loggedInInfo, OtnEconsult transfer) throws ConversionException {
        if (transfer == null) {
            throw new ConversionException("OtnEconsult payload must not be null");
        }
        byte[] bytes = transfer.getContents();
        if (bytes == null || bytes.length == 0) {
            throw new ConversionException("OtnEconsult document contents are required");
        }

        Date importDate = transfer.getImportDate() != null ? transfer.getImportDate() : new Date();
        String safeFileName = sanitizeFileName(transfer.getFileName());
        String contentType = normalizeContentType(transfer.getContentType());
        String description = encodeTruncatedDescription(transfer.getDocDescription());

        String creator = (loggedInInfo != null && loggedInInfo.getLoggedInProviderNo() != null)
                ? loggedInInfo.getLoggedInProviderNo()
                : "";

        String sha256Hex = computeImportDigest(
                transfer.getDemographicNo(), transfer.getConsultId(), safeFileName, bytes);

        Document document = new Document();
        document.setDoctype(OtnEconsult.getDoctype().getName());
        document.setDocdesc(description);
        document.setDocfilename(safeFileName);
        document.setContenttype(contentType);
        document.setBase64Binary(bytes);
        document.setDoccreator(creator);
        document.setResponsible(creator);
        document.setSource(SOURCE_OTN);
        document.setStatus(OtnEconsult.getDoctypecode());
        document.setPublic1(0);
        document.setNumberofpages(0);
        document.setObservationdate(importDate);
        document.setContentdatetime(importDate);
        document.setUpdatedatetime(importDate);
        document.setDocxml("<otn-import sha256=\"" + sha256Hex + "\"/>");
        return document;
    }

    /**
     * HTML-encodes {@code rawDescription} via {@link SafeEncode#forHtmlContent(String)}, defaulting
     * {@code null} or blank input to {@link OtnEconsult#DEFAULT_DOC_DESCRIPTION}, and truncating by
     * whole Unicode code points and whole HTML entities so the encoded output never exceeds
     * {@link Document#DESCRIPTION_MAX_LENGTH} code points and never splits surrogate pairs or
     * HTML character references.
     *
     * @param rawDescription String raw document description (may be {@code null} or blank)
     * @return String HTML-encoded description fitting within {@link Document#DESCRIPTION_MAX_LENGTH} code points
     */
    static String encodeTruncatedDescription(String rawDescription) {
        if (rawDescription == null || rawDescription.isBlank()) {
            return OtnEconsult.DEFAULT_DOC_DESCRIPTION;
        }
        String fullEncoded = SafeEncode.forHtmlContent(rawDescription);
        if (Document.descriptionFits(fullEncoded)) {
            return fullEncoded;
        }
        StringBuilder out = new StringBuilder(Document.DESCRIPTION_MAX_LENGTH);
        int usedCodePoints = 0;
        for (int offset = 0; offset < rawDescription.length(); ) {
            int cp = rawDescription.codePointAt(offset);
            offset += Character.charCount(cp);
            String piece = SafeEncode.forHtmlContent(Character.toString(cp));
            int pieceCodePoints = piece.codePointCount(0, piece.length());
            if (usedCodePoints + pieceCodePoints > Document.DESCRIPTION_MAX_LENGTH) {
                break;
            }
            out.append(piece);
            usedCodePoints += pieceCodePoints;
        }
        return out.toString();
    }

    @Override
    public OtnEconsult getAsTransferObject(LoggedInInfo loggedInInfo, Document domain) throws ConversionException {
        if (domain == null) {
            throw new ConversionException("Document must not be null");
        }
        OtnEconsult transfer = new OtnEconsult();
        transfer.setFileName(domain.getDocfilename());
        transfer.setContentType(domain.getContenttype());
        transfer.setDocDescription(domain.getDocdesc());
        transfer.setImportDate(domain.getObservationdate() != null
                ? domain.getObservationdate() : domain.getContentdatetime());
        if (domain.getBase64Binary() != null) {
            transfer.setContents(domain.getBase64Binary());
        } else if (domain.getDocfilename() != null && !domain.getDocfilename().isBlank()) {
            try {
                transfer.setContents(domain.getDocumentFileContentsAsBytes());
            } catch (IOException ex) {
                throw new ConversionException("Unable to read stored eConsult document bytes", ex);
            }
        }
        return transfer;
    }

    /**
     * Computes a stable lowercase SHA-256 hex digest over patient id, consult id, filename, and raw
     * document bytes so exact retry imports deduplicate cleanly without exposing PHI.
     */
    public static String computeImportDigest(
            Integer demographicNo, Integer consultId, String fileName, byte[] contents) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            ByteArrayOutputStream header = new ByteArrayOutputStream(128);
            String meta = (demographicNo != null ? demographicNo : 0) + "|"
                    + (consultId != null ? consultId : 0) + "|"
                    + (fileName != null ? fileName : "") + "|";
            header.write(meta.getBytes(StandardCharsets.UTF_8));
            md.update(header.toByteArray());
            if (contents != null) {
                md.update(contents);
            }
            return HexFormat.of().formatHex(md.digest());
        } catch (NoSuchAlgorithmException | IOException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private static String sanitizeFileName(String raw) {
        if (raw == null || raw.isBlank()) {
            return "otn-econsult.pdf";
        }
        String base = raw.trim().replace('\\', '/');
        int lastSlash = base.lastIndexOf('/');
        if (lastSlash >= 0) {
            base = base.substring(lastSlash + 1);
        }
        base = base.replaceAll("[^A-Za-z0-9._-]", "_");
        while (base.startsWith(".")) {
            base = base.substring(1);
        }
        if (base.isEmpty()) {
            return "otn-econsult.pdf";
        }
        return base.length() > 120 ? base.substring(0, 120) : base;
    }

    private static String normalizeContentType(String raw) {
        if (raw == null || raw.isBlank()) {
            return DEFAULT_CONTENT_TYPE;
        }
        String media = raw.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        if (media.isEmpty() || !media.matches("^[a-z0-9.+-]+/[a-z0-9.+-]+$")) {
            return DEFAULT_CONTENT_TYPE;
        }
        return media;
    }
}
