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

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.eform.service.EFormLibraryService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;

/**
 * Administration &gt; Forms/eForms &gt; Manage eForms &gt; the editor: the HTML of a form of the eForm library, with its name
 * and the other things that the list shows of it.
 *
 * @since 2026-12-31
 */
@Controller
@RequiresPrivilege(value = {"_admin.eform", "_admin"}, level = SecurityInfoManager.WRITE)
public class EFormEditorController {

    private static final String EDITOR = "eform/efmformmanageredit";
    /** It has the status 200, because the Administration panel does not show any other answer. */
    private static final String REFUSED = "common/uploadRejected";
    private static final String NO_DATE = "--";

    private final EFormLibraryService library;
    private final EFormLibraryViewModelAssembler assembler;

    public EFormEditorController(EFormLibraryService library, EFormLibraryViewModelAssembler assembler) {
        this.library = library;
        this.assembler = assembler;
    }

    /** Stores the form of the editor, or shows it again and says why not. */
    @PostMapping("/eform/editForm")
    public String edit(
            @ModelAttribute EFormEditorForm form, PageMessages messages, Model model, HttpServletRequest request) {
        Map<String, String> errors = new HashMap<>();
        if (StringUtils.isEmpty(form.formName())) {
            errors.put("formNameMissing", "eform.errors.form_name.missing.regular");
        } else if (form.fid() != null && library.isNameUsedByAnother(form.formName(), form.fid())) {
            errors.put("formNameExists", "eform.errors.form_name.exists.regular");
        }
        Optional<EForm> stored;
        boolean saved = false;
        if (!errors.isEmpty()) {
            stored = form.fid() == null ? Optional.empty() : library.find(form.fid());
        } else {
            stored = form.fid() == null ? Optional.of(library.add(form.template())) : library.update(form.fid(), form.template());
            if (stored.isPresent()) {
                model.addAttribute("success", "true");
                saved = true;
            } else {
                messages.addError("eform.errors.form_gone");
            }
        }
        Map<String, Object> submitted = submitted(form, stored);
        model.addAttribute("errors", errors);
        model.addAttribute("submitted", submitted);
        model.addAttribute("page", assembler.assembleEditorFromSubmission(submitted, errors, saved, request));
        return EDITOR;
    }

    /** What the editor shows after a form was sent: what was sent, with the number and the time of the stored form. */
    private static Map<String, Object> submitted(EFormEditorForm form, Optional<EForm> stored) {
        Map<String, Object> shown = new HashMap<>();
        shown.put("fid", stored.map(EForm::getId).or(() -> Optional.ofNullable(form.fid())).map(String::valueOf).orElse(""));
        shown.put("formName", form.formName());
        shown.put("formSubject", form.formSubject());
        shown.put("formFileName", StringUtils.isNotEmpty(form.formFileName()) ? form.formFileName()
                : stored.map(EForm::getFileName).orElse(form.formFileName()));
        shown.put("formHtml", form.formHtml());
        shown.put("showLatestFormOnly", form.showLatestFormOnly());
        shown.put("patientIndependent", form.patientIndependent());
        shown.put("roleType", form.roleType());
        shown.put("formDate", stored.map(EForm::getFormDate).map(date -> ConversionUtils.toDateString(date)).orElse(NO_DATE));
        shown.put("formTime", stored.map(EForm::getFormTime).map(time -> ConversionUtils.toTimeString(time)).orElse(NO_DATE));
        return shown;
    }

    @ExceptionHandler
    public String refused(UploadRefusedException refused, PageMessages messages) {
        messages.addErrors(refused);
        return REFUSED;
    }
}
