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
package io.github.carlos_emr.carlos.demographic.cdsimport.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsUploadService;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsUploadException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import java.util.Set;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/** CSRF-protected POST ingress; raw chunks bypass the multipart replay buffer, not security filters. */
@PageController
public class CdsUploadController extends PageSupport {
    private final transient SecurityInfoManager securityInfoManager;
    private final transient CdsWebService web;
    private final transient CdsUploadService uploads;
    @FormField
    private String operation, uploadId, fileName, sha256;
    @FormField
    private long expectedBytes, offset;
    @FormField
    private int bytes;

    public CdsUploadController(
            CdsWebService web, CdsUploadService uploads, SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
        this.web = web;
        this.uploads = uploads;
    }

    @RequestMapping(path = "/form/cdsUpload", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "input", status = 400)
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        LoggedInInfo loggedInInfo =
                request.getSession(false) == null
                        ? null
                        : LoggedInInfo.getLoggedInInfoFromSession(request.getSession(false));
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", (String) null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", (String) null)
                && !securityInfoManager.hasPrivilege(
                        loggedInInfo, "_cds_import", "w", (String) null)) {
            throw new SecurityException("missing required sec object (_cds_import)");
        }
        try {
            String operator = web.operator(web.authorize(request));
            web.parameters(
                    request,
                    Set.of(
                            "operation",
                            "uploadId",
                            "fileName",
                            "expectedBytes",
                            "offset",
                            "bytes",
                            "sha256"));
            Object receipt;
            if ("begin".equals(operation))
                receipt = uploads.begin(operator, fileName, expectedBytes);
            else if ("chunk".equals(operation)) {
                if (!declaresRawBody(request)) {
                    throw new CdsUploadException("UPLOAD_RAW_BODY_REQUIRED", 415);
                }
                if (request.getContentLengthLong() > uploads.chunkBytes())
                    throw new CdsUploadException("UPLOAD_CHUNK_TOO_LARGE", 413);
                receipt =
                        uploads.append(
                                operator,
                                uploadId,
                                offset,
                                bytes,
                                sha256,
                                request.getInputStream());
            } else if ("finish".equals(operation)) receipt = uploads.finish(operator, uploadId);
            else if ("abandon".equals(operation)) receipt = uploads.abandon(operator, uploadId);
            else throw new CdsUploadException("UPLOAD_OPERATION_INVALID", 400);
            web.json(response, 200, Map.of("ok", true, "upload", receipt));
        } catch (Exception failure) {
            web.failure(response, failure);
        }
        return NONE;
    }

    /**
     * Whether the request declares an application/octet-stream body. The media type is compared
     * over ASCII letters only, so its answer does not depend on a locale or on letters that
     * merely fold to ASCII ones.
     */
    // FindSecBugs SERVLET_CONTENT_TYPE: The client's Content-Type is only compared with application/octet-stream to refuse any other body; it is never trusted for anything else, stored or echoed.
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "SERVLET_CONTENT_TYPE", justification = "the client's Content-Type is only compared with application/octet-stream to refuse any other body; it is never trusted for anything else, stored or echoed")
    private static boolean declaresRawBody(HttpServletRequest request) {
        String type = request.getContentType();
        return type != null
                && io.github.carlos_emr.carlos.utility.CdsImportKeys.asciiKeyword(
                        "application/octet-stream", type.split(";", 2)[0]);
    }

    public void setOperation(String value) {
        operation = value;
    }

    public void setUploadId(String value) {
        uploadId = value;
    }

    public void setFileName(String value) {
        fileName = value;
    }

    public void setExpectedBytes(long value) {
        expectedBytes = value;
    }

    public void setOffset(long value) {
        offset = value;
    }

    public void setBytes(int value) {
        bytes = value;
    }

    public void setSha256(String value) {
        sha256 = value;
    }
}
