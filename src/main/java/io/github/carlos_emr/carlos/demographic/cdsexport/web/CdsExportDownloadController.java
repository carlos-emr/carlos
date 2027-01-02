/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.demographic.cdsexport.web;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportArtifactService;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** POST-only, CSRF-protected retrieval of a fixed recipient-encrypted artifact. */
@Controller
public final class CdsExportDownloadController {
    private final SecurityInfoManager securityInfoManager;
    private final CdsExportWebService web;
    private final CdsExportService exports;
    private final CdsExportArtifactService artifacts;

    public CdsExportDownloadController(
            CdsExportWebService web,
            CdsExportService exports,
            CdsExportArtifactService artifacts,
            SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
        this.web = web;
        this.exports = exports;
        this.artifacts = artifacts;
    }

    @PostMapping("/form/cdsExportDownload")
    @RequiresSignIn("answers a missing _demographic or _cds_export right with JSON")
    public void execute(HttpServletRequest request, HttpServletResponse response,
            @RequestParam(required = false) String runId,
            @RequestParam(required = false) String artifact) throws Exception {
        try {
            var viewer = web.authorize(request, securityInfoManager);
            web.parameters(request, Set.of("runId", "artifact"), false);
            var actor = exports.downloadActor(viewer, runId);
            boolean password = "password".equals(artifact);
            try (var download = artifacts.open(actor, runId, password ? "package" : artifact)) {
                if (password) {
                    char[] secret = download.password();
                    writePassword(response, secret);
                    return;
                }
                response.setStatus(200);
                // A package larger than one AES-GCM message is a tar archive of CMS parts.
                response.setContentType(
                        download.zip() ? "application/zip" : download.parts() ? "application/x-tar" : "application/pkcs7-mime");
                response.setHeader(
                        "Content-Disposition",
                        download.zip() ? "attachment; filename=\"cds-export.zip\"" : download.parts()
                                ? "attachment; filename=\"cds-export-parts.tar\""
                                : "attachment; filename=\"cds-export.p7m\"");
                response.setHeader("Cache-Control", "no-store");
                response.setHeader("X-Content-Type-Options", "nosniff");
                response.setHeader(CdsExportWebService.API_HEADER,
                        Integer.toString(CdsExportWebService.API_VERSION));
                response.setContentLengthLong(download.bytes());
                download.writeTo(response.getOutputStream());
                response.flushBuffer();
                download.complete();
            }
        } catch (Exception failed) {
            web.navigationFailure(request, response, failed);
        }
    }

    /** The issued password is 16 bytes displayed as 32 lower-case hexadecimal characters. */
    private static void writePassword(HttpServletResponse response, char[] secret) throws IOException {
        byte[] ascii = new byte[32];
        try {
            if (secret.length != ascii.length) throw new IOException("CDS_EXPORT_PASSWORD_UNAVAILABLE");
            for (int i = 0; i < ascii.length; i++) {
                char digit = secret[i];
                if (!(digit >= '0' && digit <= '9' || digit >= 'a' && digit <= 'f'))
                    throw new IOException("CDS_EXPORT_PASSWORD_UNAVAILABLE");
                ascii[i] = (byte) digit;
            }
            response.setHeader("Cache-Control", "no-store");
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setContentType("text/plain;charset=UTF-8");
            response.setContentLength(ascii.length);
            response.getOutputStream().write(ascii);
        } finally {
            java.util.Arrays.fill(ascii, (byte) 0);
            java.util.Arrays.fill(secret, (char) 0);
        }
    }
}
