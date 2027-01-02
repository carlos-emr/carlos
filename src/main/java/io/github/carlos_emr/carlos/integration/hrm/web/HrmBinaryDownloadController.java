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

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmAttachmentFormat;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.utility.ContentDispositionHeader;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Locale;
import java.util.Set;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * Sends the file that is attached to a hospital report, found by {@code hrmDocumentId} or by {@code hash}.
 *
 * <p>The browser may show pictures and PDFs itself. HTML, RTF and unknown files are always downloaded: shown inline they
 * could run in the session of the user.</p>
 *
 * @since 2026-12-20
 */
@Controller
public class HrmBinaryDownloadController {

    private static final Set<String> INLINE_ALLOWED_CONTENT_TYPES = Set.of(
            "application/pdf",
            "image/tiff",
            "image/jpeg",
            "image/gif",
            "image/png");

    private static final String ATTACHMENT = "attachment";

    private final HrmAttachmentService attachments;

    public HrmBinaryDownloadController(HrmAttachmentService attachments) {
        this.attachments = attachments;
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
            return ATTACHMENT;
        }
        if (contentType == null) {
            return ATTACHMENT;
        }
        String normalizedType = contentType.trim().toLowerCase(Locale.ROOT);
        int semicolon = normalizedType.indexOf(';');
        if (semicolon >= 0) {
            normalizedType = normalizedType.substring(0, semicolon).trim();
        }
        return INLINE_ALLOWED_CONTENT_TYPES.contains(normalizedType) ? "inline" : ATTACHMENT;
    }

    /**
     * Maps an HRM {@code FileExtensionAndVersion} token to its canonical HTTP MIME content type.
     *
     * @param rawExtension String extension token (e.g., {@code ".pdf"}, {@code "PDF 1.4"}, {@code ".html"})
     * @return String resolved MIME content type
     */
    public static String contentTypeForExtension(String rawExtension) {
        return switch (HrmAttachmentFormat.of(rawExtension)) {
            case PDF -> "application/pdf";
            case TIFF -> "image/tiff";
            case RTF -> "text/enriched";
            case JPEG -> "image/jpeg";
            case GIF -> "image/gif";
            case PNG -> "image/png";
            case HTML -> "text/html";
            case OTHER -> "application/octet-stream";
        };
    }

    /**
     * @param hrmDocumentId the report, or nothing to find it by the hash alone
     * @param disposition   {@code inline} to let the browser show the file
     */
    @GetOrPostMapping("/hospitalReportManager/HRMDownloadFile")
    @RequiresPrivilege("_hrm")
    public void send(@RequestParam(required = false) Integer hrmDocumentId, @RequestParam(required = false) String hash,
            @RequestParam(required = false) String disposition, LoggedInInfo user, HttpServletResponse response)
            throws IOException {
        HRMDocument document = document(user, hrmDocumentId, StringUtils.trimToNull(hash));
        HRMReport report = HRMReportParser.parseReport(user, document.getReportFile());
        byte[] file = report == null || !report.isBinary() ? null : report.getBinaryContent();
        if (file == null || file.length == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        String type = contentTypeForExtension(report.getFileExtension());
        String shown = dispositionFor(disposition, type);
        String ending = normalizedDotExtension(report.getFileExtension());
        String header = ContentDispositionHeader.buildStrict(shown, buildRawFilename(report, ending), "hrm_report" + ending);
        attachments.recordDownload(user, document, shown);

        response.setContentType(type);
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Content-Disposition", header);
        response.setContentLength(file.length);
        // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- streams authorized binary HRM attachment with nosniff, strict inline allowlist (HTML forced to attachment), and RFC 6266 ContentDispositionHeader
        response.getOutputStream().write(file);
        response.getOutputStream().flush();
    }

    private HRMDocument document(LoggedInInfo user, Integer id, String hash) {
        if (id == null ? hash == null : id <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return (id == null ? attachments.find(user, hash) : attachments.find(user, id, hash))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private static String normalizedDotExtension(String rawExtension) {
        String token = HrmAttachmentFormat.extensionOf(rawExtension);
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
}
