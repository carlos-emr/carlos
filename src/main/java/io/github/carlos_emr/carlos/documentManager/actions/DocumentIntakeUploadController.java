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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import java.io.IOException;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.documentManager.upload.DocumentUploadCommand;
import io.github.carlos_emr.carlos.documentManager.upload.DocumentUploadOutcome;
import io.github.carlos_emr.carlos.documentManager.upload.DocumentUploadPreferencesService;
import io.github.carlos_emr.carlos.documentManager.upload.DocumentUploadService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Takes the PDF files of the document uploader, one with each request, and remembers where the user sends them. Every
 * answer to a file is a JSON list with one entry, which has an {@code error} if nothing was stored.
 *
 * @since 2026-12-19
 */
@Controller
public class DocumentIntakeUploadController {
    private final DocumentUploadService uploads;
    private final DocumentUploadPreferencesService preferences;

    public DocumentIntakeUploadController(DocumentUploadService uploads, DocumentUploadPreferencesService preferences) {
        this.uploads = uploads;
        this.preferences = preferences;
    }

    /** @param docFile another name for the same part */
    @PostMapping(value = "/documentManager/documentUpload", params = "!method")
    @RequiresPrivilege(value = "_edoc", level = SecurityInfoManager.WRITE)
    public void upload(@RequestParam(required = false) MultipartFile filedata,
            @RequestParam(required = false) MultipartFile docFile, @ModelAttribute DocumentIntakeUploadForm form,
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) throws IOException {
        DocumentUploadOutcome outcome = uploads.storeUpload(new DocumentUploadCommand(
                filedata != null ? filedata : docFile, form.destination(), form.destFolder(), form.provider(),
                form.queue(), form.source(), request.getRemoteAddr(), request.getLocale(), request.getSession(false),
                user));
        JsonResponseWriter.write(response, outcome.httpStatus(), outcome.toJsonArray());
    }

    /** The answer has the form that the page expects of an upload. Of an error page it could show only the status. */
    @ExceptionHandler
    public void refused(UploadRefusedException refused, PageMessages messages, HttpServletResponse response)
            throws IOException {
        messages.addErrors(refused);
        List<String> errors = messages.errors();
        String message = errors.isEmpty()
                ? messages.text("dms.addDocument.errorZeroSize")
                : String.join(" ", errors);
        DocumentUploadOutcome outcome = new DocumentUploadOutcome.Rejected(message);
        JsonResponseWriter.write(response, outcome.httpStatus(), outcome.toJsonArray());
    }

    @PostMapping("/documentManager/SaveUploadDestination")
    @RequiresPrivilege(value = "_edoc", level = SecurityInfoManager.WRITE)
    public void saveDestination(@RequestParam String destination, LoggedInInfo user, HttpServletResponse response) {
        if (!DocumentUploadPreferencesService.isDestination(destination)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        preferences.chooseDestination(user.getLoggedInProviderNo(), destination);
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    @PostMapping("/documentManager/SaveUploadIncomingFolder")
    @RequiresPrivilege(value = "_edoc", level = SecurityInfoManager.WRITE)
    public void saveIncomingFolder(@RequestParam String destFolder, LoggedInInfo user, HttpServletResponse response) {
        if (!DocumentUploadPreferencesService.isIncomingFolder(destFolder)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        preferences.chooseIncomingFolder(user.getLoggedInProviderNo(), destFolder);
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }
}
