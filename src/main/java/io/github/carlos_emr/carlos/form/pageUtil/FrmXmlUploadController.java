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
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.form.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.form.service.FormArchiveImportService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;

/** Administration, Import Form Data: takes an archive with exported eForms, or with records of the forms of patients. */
@Controller
@RequiresPrivilege(value = {"_admin.eform", "_admin"}, level = SecurityInfoManager.WRITE)
public class FrmXmlUploadController {

    private static final String PAGE = "form/formXmlUpload";

    private final FormArchiveImportService archives;

    public FrmXmlUploadController(FormArchiveImportService archives) {
        this.archives = archives;
    }

    @GetMapping("/form/formXmlUpload")
    public String show() {
        return PAGE;
    }

    @PostMapping("/form/xmlUpload")
    public String importArchive(@RequestParam(name = "file1", required = false) MultipartFile archive,
            PageMessages messages) throws IOException {
        if (archive == null) {
            messages.addError(FormArchiveImportService.UNREADABLE);
            return PAGE;
        }
        try {
            PathValidationUtils.validateStrictFileName(archive.getOriginalFilename());
        } catch (FileValidationException _) {
            messages.addErrorText(PathValidationUtils.INVALID_FILENAME_MESSAGE);
            return PAGE;
        }
        try (InputStream content = archive.getInputStream()) {
            for (FormArchiveImportService.Problem problem : archives.importArchive(content)) {
                if (problem.key() == null) {
                    messages.addErrorText(problem.text());
                } else if (problem.text() == null) {
                    messages.addError(problem.key());
                } else {
                    messages.addError(problem.key(), problem.text());
                }
            }
        }
        return messages.hasErrors() ? PAGE : "form/formXmlUploadSuccess";
    }

    @ExceptionHandler
    public String refused(UploadRefusedException refused, PageMessages messages, HttpServletResponse response) {
        messages.addErrors(refused);
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        return PAGE;
    }
}
