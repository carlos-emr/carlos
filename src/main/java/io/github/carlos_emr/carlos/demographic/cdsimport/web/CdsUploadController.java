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

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsUploadService;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsUploadException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.CdsImportKeys;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Controller;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The uploads of a CDS import: one is begun, takes the pieces of its file, and is finished or given
 * up. The operator can list the unfinished ones and read how far one has come.
 *
 * <p>Each address answers JSON of the import contract and names the parameters it accepts
 * ({@link CdsWebService#answer}). Raw pieces bypass the replay buffer for multipart requests, not the
 * security filters.</p>
 *
 * @since 2026-10-30
 */
@Controller
@RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
public class CdsUploadController {
    private final CdsWebService web;
    private final CdsUploadService uploads;
    private final SecurityInfoManager security;

    public CdsUploadController(CdsWebService web, CdsUploadService uploads, SecurityInfoManager security) {
        this.web = web;
        this.uploads = uploads;
        this.security = security;
    }

    @PostMapping("/form/cdsUploadBegin")
    public void begin(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
            @ModelAttribute CdsUploadBeginForm form, BindingResult problems) throws IOException {
        CdsWebService.requireImportRight(user, security);
        web.answer(request, response, Set.of("fileName", "expectedBytes"), problems, actor ->
                receipt(uploads.begin(web.operator(actor), form.fileName(), form.expectedBytes())));
    }

    /**
     * Takes one piece of a file as the body of the request.
     *
     * <p>The parameters stand in the query, {@code operation=chunk} among them: the packaged firewall
     * lets {@code application/octet-stream} through to this address only, and only with that word
     * (rules 10131 to 10133). So the address takes pieces and nothing else, and refuses every other
     * operation. Nothing may read the body before {@link CdsUploadService#append}.</p>
     */
    @PostMapping("/form/cdsUpload")
    public void append(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
            @ModelAttribute CdsUploadPieceForm form, BindingResult problems) throws IOException {
        CdsWebService.requireImportRight(user, security);
        web.answer(request, response, Set.of("operation", "uploadId", "offset", "bytes", "sha256"), problems, actor -> {
            if (!"chunk".equals(form.operation())) {
                throw new CdsUploadException("UPLOAD_OPERATION_INVALID", 400);
            }
            if (!declaresRawBody(request)) {
                throw new CdsUploadException("UPLOAD_RAW_BODY_REQUIRED", 415);
            }
            if (request.getContentLengthLong() > uploads.chunkBytes()) {
                throw new CdsUploadException("UPLOAD_CHUNK_TOO_LARGE", 413);
            }
            return receipt(uploads.append(web.operator(actor), form.uploadId(), form.offset(), form.bytes(),
                    form.sha256(), request.getInputStream()));
        });
    }

    @PostMapping("/form/cdsUploadFinish")
    public void finish(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
            @RequestParam(required = false) String uploadId) throws IOException {
        CdsWebService.requireImportRight(user, security);
        web.answer(request, response, Set.of("uploadId"), actor ->
                receipt(uploads.finish(web.operator(actor), uploadId)));
    }

    @PostMapping("/form/cdsUploadAbandon")
    public void abandon(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
            @RequestParam(required = false) String uploadId) throws IOException {
        CdsWebService.requireImportRight(user, security);
        web.answer(request, response, Set.of("uploadId"), actor ->
                receipt(uploads.abandon(web.operator(actor), uploadId)));
    }

    /** The unfinished uploads of this account. */
    @GetMapping("/form/cdsUploadList")
    public void list(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
            @ModelAttribute CdsImportPageForm page, BindingResult problems) throws IOException {
        CdsWebService.requireImportRight(user, security);
        web.answer(request, response, Set.of("afterKey", "limit"), problems, actor -> {
            page.requireBounds();
            return Map.of("ok", true, "rows", uploads.pending(web.operator(actor), page.afterKey(), page.limit()));
        });
    }

    @GetMapping("/form/cdsUploadStatus")
    public void showStatus(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
            @RequestParam(required = false) String uploadId) throws IOException {
        CdsWebService.requireImportRight(user, security);
        web.answer(request, response, Set.of("uploadId"), actor ->
                receipt(uploads.status(web.operator(actor), uploadId)));
    }

    /** The receipts of the pieces of one upload, so that the page can compare them with its file. */
    @GetMapping("/form/cdsUploadListChunks")
    public void listChunks(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
            @ModelAttribute CdsImportPageForm page, BindingResult problems) throws IOException {
        CdsWebService.requireImportRight(user, security);
        web.answer(request, response, Set.of("uploadId", "afterId", "limit"), problems, actor -> {
            page.requireBounds();
            return Map.of("ok", true, "rows",
                    uploads.chunks(web.operator(actor), page.uploadId(), page.afterId(), page.limit()));
        });
    }

    private static Map<String, Object> receipt(Object upload) {
        return Map.of("ok", true, "upload", upload);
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
        return type != null && CdsImportKeys.asciiKeyword("application/octet-stream", type.split(";", 2)[0]);
    }
}
