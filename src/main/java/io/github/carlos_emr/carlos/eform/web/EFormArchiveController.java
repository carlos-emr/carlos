/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.eform.web;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.eform.EFormImportHtmlMissingException;
import io.github.carlos_emr.carlos.eform.service.EFormArchiveService;
import io.github.carlos_emr.carlos.eform.service.EFormLibraryService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Administration &gt; Forms/eForms &gt; Manage eForms: forms of the eForm library as ZIP archives.
 *
 * @since 2026-12-31
 */
@Controller
@RequiresPrivilege(value = {"_admin.eform", "_admin"}, level = SecurityInfoManager.WRITE)
public class EFormArchiveController {

    private static final Logger LOG = MiscUtils.getLogger();
    private static final String IMPORT = "eform/partials/import";

    private final EFormLibraryService library;
    private final EFormArchiveService archives;

    public EFormArchiveController(EFormLibraryService library, EFormArchiveService archives) {
        this.library = library;
        this.archives = archives;
    }

    @GetMapping("/eform/exportEForm")
    @RequiresPrivilege("_eform")
    public void export(@RequestParam Integer fid, HttpServletResponse response) throws IOException {
        if (library.find(fid).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        ByteArrayOutputStream archive = new ByteArrayOutputStream();
        String fileName = archives.export(fid, archive);
        response.setContentType("application/zip");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.attachment().filename(fileName, StandardCharsets.UTF_8).build().toString());
        archive.writeTo(response.getOutputStream());
    }

    /** Puts the forms of an archive into the library, and says which of them were left out. */
    @PostMapping("/eform/importEForm")
    public String importForms(@RequestParam(required = false) MultipartFile zippedForm, PageMessages messages, Model model) {
        if (zippedForm == null) {
            messages.addError("eform.errors.file_missing");
            return IMPORT;
        }
        List<String> leftOut;
        try (InputStream archive = zippedForm.getInputStream()) {
            leftOut = archives.importForms(archive);
        } catch (EFormImportHtmlMissingException missing) {
            LOG.warn("An archive of eForms was refused: it names an HTML file that it does not hold");
            leftOut = List.of(messages.text("eform.importHtmlMissing", missing.getFormName(), missing.getHtmlFileName()));
        } catch (IOException failure) {
            LOG.warn("An archive of eForms could not be read: {}", LogSafe.exceptionTrace(failure));
            leftOut = List.of(messages.text("eform.importReadFailed"));
        }
        if (leftOut.isEmpty()) {
            model.addAttribute("status", "success");
        } else {
            model.addAttribute("importErrors", leftOut);
        }
        return IMPORT;
    }

    @ExceptionHandler
    public String refused(UploadRefusedException refused, PageMessages messages) {
        messages.addErrors(refused);
        return IMPORT;
    }
}
