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
package io.github.carlos_emr.carlos.integration.hrm.web;

import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.ContentDispositionHeader;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * Clean-room Struts 7 action replacing {@code /hospitalReportManager/HRMDownloadFile} for
 * authorized streaming of binary HRM report attachments.
 *
 * <p>Enforces authentication, {@code _hrm} read privilege, and {@link HRMReportAccess}
 * patient-lockout authorization before reading document metadata or XML payloads from disk.
 * Resolves either {@code hrmDocumentId} or {@code hash} deterministically (handling historic
 * duplicate-hash imports without HTTP 500), always emits {@code X-Content-Type-Options: nosniff},
 * builds headers via {@link ContentDispositionHeader#buildStrict}, and enforces a strict inline
 * content-type allowlist so HTML, RTF, and unknown binary payloads are never rendered inline.</p>
 *
 * @since 2026-12-20
 */
public class HrmBinaryDownload2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;

    private static final Set<String> INLINE_ALLOWED_CONTENT_TYPES = Set.of(
            "application/pdf",
            "image/tiff",
            "image/jpeg",
            "image/gif",
            "image/png");

    private final transient SecurityInfoManager securityInfoManager;
    private final transient HRMDocumentDao hrmDocumentDao;
    private final transient HRMDocumentToDemographicDao hrmDocumentToDemographicDao;

    /**
     * Public no-argument constructor resolving Spring-managed collaborators lazily.
     */
    public HrmBinaryDownload2Action() {
        this(
                SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(HRMDocumentDao.class),
                SpringUtils.getBean(HRMDocumentToDemographicDao.class));
    }

    /**
     * Explicit constructor for dependency injection and unit testing.
     *
     * @param securityInfoManager         SecurityInfoManager privilege evaluator
     * @param hrmDocumentDao              HRMDocumentDao HRM report DAO
     * @param hrmDocumentToDemographicDao HRMDocumentToDemographicDao patient link DAO
     */
    public HrmBinaryDownload2Action(
            SecurityInfoManager securityInfoManager,
            HRMDocumentDao hrmDocumentDao,
            HRMDocumentToDemographicDao hrmDocumentToDemographicDao) {
        this.securityInfoManager = securityInfoManager;
        this.hrmDocumentDao = hrmDocumentDao;
        this.hrmDocumentToDemographicDao = hrmDocumentToDemographicDao;
    }

    /**
     * Enforces the strict inline content-disposition allowlist. Returns {@code "inline"} ONLY
     * when {@code "inline"} is explicitly requested AND {@code contentType} is one of
     * {@code application/pdf}, {@code image/tiff}, {@code image/jpeg}, {@code image/gif}, or
     * {@code image/png}. All other types (including {@code text/html}, {@code text/enriched},
     * and {@code application/octet-stream}) are forced to {@code "attachment"}.
     *
     * @param requested   String requested disposition parameter (may be {@code null})
     * @param contentType String resolved MIME content type (may be {@code null})
     * @return String {@code "inline"} or {@code "attachment"}
     */
    public static String dispositionFor(String requested, String contentType) {
        if (requested == null || !"inline".equalsIgnoreCase(requested.trim())) {
            return "attachment";
        }
        if (contentType == null) {
            return "attachment";
        }
        String normalizedType = contentType.trim().toLowerCase(Locale.ROOT);
        int semicolon = normalizedType.indexOf(';');
        if (semicolon >= 0) {
            normalizedType = normalizedType.substring(0, semicolon).trim();
        }
        return INLINE_ALLOWED_CONTENT_TYPES.contains(normalizedType) ? "inline" : "attachment";
    }

    /**
     * Maps an HRM {@code FileExtensionAndVersion} token to its canonical HTTP MIME content type.
     *
     * @param rawExtension String extension token (e.g., {@code ".pdf"}, {@code "PDF 1.4"}, {@code ".html"})
     * @return String resolved MIME content type
     */
    public static String contentTypeForExtension(String rawExtension) {
        String ext = extractPrimaryExtensionToken(rawExtension);
        return switch (ext) {
            case "pdf" -> "application/pdf";
            case "tif", "tiff" -> "image/tiff";
            case "rtf" -> "text/enriched";
            case "jpg", "jpeg" -> "image/jpeg";
            case "gif" -> "image/gif";
            case "png" -> "image/png";
            case "htm", "html" -> "text/html";
            default -> "application/octet-stream";
        };
    }

    @Override
    public String execute() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return NONE;
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_hrm)");
        }

        String rawDocId = trimToNull(request.getParameter("hrmDocumentId"));
        String rawHash = trimToNull(request.getParameter("hash"));
        if (rawDocId == null && rawHash == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        HRMDocument document;
        if (rawDocId != null) {
            Integer docId = parsePositiveInt(rawDocId);
            if (docId == null) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            // Enforce patient-lockout access BEFORE reading document row or XML file from disk.
            HRMReportAccess.requireReport(
                    securityInfoManager, hrmDocumentToDemographicDao, loggedInInfo, docId);

            document = hrmDocumentDao.find(docId.intValue());
            if (document == null) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return NONE;
            }
            String storedHash = document.getReportHash();
            if (rawHash != null && (storedHash == null || !MessageDigest.isEqual(
                    rawHash.getBytes(StandardCharsets.UTF_8),
                    storedHash.getBytes(StandardCharsets.UTF_8)))) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return NONE;
            }
        } else {
            List<Integer> candidateIds = hrmDocumentDao.findByHash(rawHash);
            if (candidateIds == null || candidateIds.isEmpty()) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return NONE;
            }
            Integer chosenId = selectCanonicalAccessibleId(loggedInInfo, candidateIds);
            if (chosenId == null) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return NONE;
            }
            document = hrmDocumentDao.find(chosenId.intValue());
            if (document == null) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return NONE;
            }
        }

        HRMReport parsed = HRMReportParser.parseReport(loggedInInfo, document.getReportFile());
        if (parsed == null || !parsed.isBinary()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        byte[] payload = parsed.getBinaryContent();
        if (payload == null || payload.length == 0) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        String rawExtension = parsed.getFileExtension();
        String contentType = contentTypeForExtension(rawExtension);
        String disposition = dispositionFor(request.getParameter("disposition"), contentType);
        String normalizedDotExt = normalizedDotExtension(rawExtension);
        String rawFilename = buildRawFilename(parsed, normalizedDotExt);
        String contentDisposition = ContentDispositionHeader.buildStrict(
                disposition, rawFilename, "hrm_report" + normalizedDotExt);

        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType(contentType);
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Content-Disposition", contentDisposition);
        response.setContentLength(payload.length);
        // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- streams authorized binary HRM attachment with nosniff, strict inline allowlist (HTML forced to attachment), and RFC 6266 ContentDispositionHeader
        response.getOutputStream().write(payload);
        response.getOutputStream().flush();

        LogAction.addLogSynchronous(
                loggedInInfo,
                LogConst.READ,
                LogConst.CON_HRM,
                document.getId() == null ? "" : String.valueOf(document.getId()),
                null,
                "download:" + disposition);
        return NONE;
    }

    /**
     * Deterministically selects the lowest accessible document ID from duplicate-hash matches.
     * If at least one valid ID exists but the caller is locked out of all matching documents,
     * refuses via {@link HRMReportAccess#requireReport}.
     */
    private Integer selectCanonicalAccessibleId(LoggedInInfo loggedInInfo, List<Integer> rawIds) {
        List<Integer> sorted = new ArrayList<>();
        for (Integer id : rawIds) {
            if (id != null && id.intValue() > 0 && !sorted.contains(id)) {
                sorted.add(id);
            }
        }
        if (sorted.isEmpty()) {
            return null;
        }
        Collections.sort(sorted);
        for (Integer candidateId : sorted) {
            if (HRMReportAccess.mayReadReport(
                    securityInfoManager, hrmDocumentToDemographicDao, loggedInInfo, candidateId)) {
                return candidateId;
            }
        }
        // None accessible: enforce standard HRMReportAccess refusal without revealing existence of other IDs.
        HRMReportAccess.requireReport(
                securityInfoManager, hrmDocumentToDemographicDao, loggedInInfo, sorted.get(0));
        return null;
    }

    private static String extractPrimaryExtensionToken(String rawExtension) {
        if (rawExtension == null || rawExtension.isBlank()) {
            return "";
        }
        String normalized = rawExtension.trim().toLowerCase(Locale.ROOT);
        while (normalized.startsWith(".")) {
            normalized = normalized.substring(1).trim();
        }
        if (normalized.isEmpty()) {
            return "";
        }
        int sep = -1;
        for (int i = 0; i < normalized.length(); i++) {
            char c = normalized.charAt(i);
            if (Character.isWhitespace(c) || c == '/' || c == '-') {
                sep = i;
                break;
            }
        }
        return sep >= 0 ? normalized.substring(0, sep) : normalized;
    }

    private static String normalizedDotExtension(String rawExtension) {
        String token = extractPrimaryExtensionToken(rawExtension);
        if (token.isEmpty()) {
            return ".bin";
        }
        StringBuilder cleaned = new StringBuilder(".");
        for (int i = 0; i < token.length(); i++) {
            char c = token.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
                cleaned.append(c);
            }
        }
        return cleaned.length() > 1 ? cleaned.toString() : ".bin";
    }

    private static String buildRawFilename(HRMReport report, String dotExtension) {
        StringBuilder name = new StringBuilder();
        appendPart(name, report.getLegalLastName());
        appendPart(name, report.getLegalFirstName());
        appendPart(name, report.getFirstReportClass());
        if (name.isEmpty()) {
            name.append("hrm_report");
        }
        name.append(dotExtension);
        return name.toString();
    }

    private static void appendPart(StringBuilder target, String part) {
        if (part == null || part.isBlank()) {
            return;
        }
        if (!target.isEmpty()) {
            target.append('_');
        }
        target.append(part.trim());
    }

    private static Integer parsePositiveInt(String raw) {
        try {
            int parsed = Integer.parseInt(raw.trim());
            return parsed > 0 ? Integer.valueOf(parsed) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
