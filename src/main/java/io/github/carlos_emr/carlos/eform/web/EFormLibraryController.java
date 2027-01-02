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

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.eform.service.EFormLibraryService;
import io.github.carlos_emr.carlos.eform.viewmodel.EFormUploadViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * Administration &gt; Forms/eForms &gt; Manage eForms: puts forms into the eForm library, takes them out and puts them back.
 *
 * @since 2026-12-31
 */
@Controller
@RequiresPrivilege(value = {"_admin.eform", "_admin"}, level = SecurityInfoManager.WRITE)
public class EFormLibraryController {

    private static final Logger LOG = MiscUtils.getLogger();
    private static final String UPLOAD = "eform/partials/upload";

    private final EFormLibraryService library;
    private final SecRoleDao secRoleDao;

    /**
     * Creates the controller with library and role repositories.
     *
     * @param library    EFormLibraryService library persistence service
     * @param secRoleDao SecRoleDao role repository for the upload form dropdown
     */
    public EFormLibraryController(EFormLibraryService library, SecRoleDao secRoleDao) {
        this.library = library;
        this.secRoleDao = secRoleDao;
    }

    /** Puts an HTML file into the library as a new form, or says why not. */
    @PostMapping("/eform/uploadHtml")
    public String upload(@ModelAttribute EFormUploadForm form, BindingResult problems,
            @RequestParam(required = false) MultipartFile formHtml, PageMessages messages, Model model) {
        messages.addErrors(problems);
        if (StringUtils.isEmpty(form.formName())) {
            messages.addError("eform.errors.form_name.missing.regular");
        }
        if (formHtml == null) {
            messages.addError("eform.errors.file_missing");
        }
        if (!messages.hasErrors()) {
            store(form, formHtml, messages);
        }
        if (!messages.hasErrors()) {
            model.addAttribute("status", "success");
        } else {
            model.addAttribute("uploadForm", form);
        }
        model.addAttribute("page", EFormUploadViewModel.from(secRoleDao));
        return UPLOAD;
    }

    private void store(EFormUploadForm form, MultipartFile formHtml, PageMessages messages) {
        try {
            String fileName = PathValidationUtils.validateStrictFileName(formHtml.getOriginalFilename());
            // Each \n of a script gets a second backslash, as in every form that clinics have uploaded.
            String html = new String(formHtml.getBytes(), StandardCharsets.UTF_8).replace("\\n", "\\\\n");
            if (!library.addUnderNewName(form.template(fileName, html))) {
                messages.addError("eform.errors.form_name.exists", form.formName());
            }
        } catch (FileValidationException _) {
            LOG.warn("An uploaded eForm was refused: the name of its file is not allowed");
            messages.addError("dms.error.invalidFilename");
        } catch (IOException failure) {
            LOG.error("An uploaded eForm could not be read: {}", LogSafe.exceptionTrace(failure));
            messages.addError("eform.errors.upload.failed");
        }
    }

    @ExceptionHandler
    public String refused(UploadRefusedException refused, PageMessages messages, HttpServletRequest request, Model model) {
        messages.addErrors(refused);
        if (request != null) {
            String formName = request.getParameter("formName");
            String formSubject = request.getParameter("formSubject");
            String showLatestFormOnly = request.getParameter("showLatestFormOnly");
            String patientIndependent = request.getParameter("patientIndependent");
            String roleType = request.getParameter("roleType");
            if (formName != null || formSubject != null || showLatestFormOnly != null
                    || patientIndependent != null || roleType != null) {
                model.addAttribute("uploadForm", new EFormUploadForm(formName, formSubject,
                        isChecked(showLatestFormOnly), isChecked(patientIndependent), roleType));
            }
        }
        model.addAttribute("page", EFormUploadViewModel.from(secRoleDao));
        return UPLOAD;
    }

    private static boolean isChecked(String value) {
        return "true".equalsIgnoreCase(value) || "on".equalsIgnoreCase(value);
    }

    @PostMapping("/eform/delEForm")
    public String delete(@RequestParam Integer fid) {
        library.setCurrent(fid, false);
        return "redirect:/eform/efmformmanager";
    }

    @PostMapping("/eform/restoreEForm")
    public String restore(@RequestParam Integer fid) {
        if (fid <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        library.setCurrent(fid, true);
        return "redirect:/eform/efmformmanagerdeleted";
    }
}
