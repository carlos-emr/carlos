/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.eform.web;

import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.eform.EFormPdfPages;
import io.github.carlos_emr.carlos.eform.viewmodel.VisualEFormEditorViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Administration &gt; Forms/eForms &gt; Visual eForm Editor.
 *
 * <p>The page opens blank for a new form, or with the form of the library whose Edit button was pressed. It loads that form
 * through the REST service, which asks for the right to read eForms, so this page asks for it as well.
 *
 * @since 2026-10-22
 */
@Controller
public class VisualEFormEditorController {

    /** The number of the form that the page loads. The page never gets the text of the request. */
    static final String INITIAL_FID_ATTRIBUTE = "visualEditorInitialFid";

    // At most ten digits; the comparison below refuses what an int cannot hold.
    private static final Pattern FID = Pattern.compile("[1-9][0-9]{0,9}");

    private final EFormDao forms;
    private final SecurityInfoManager rights;

    public VisualEFormEditorController(EFormDao forms, SecurityInfoManager rights) {
        this.forms = forms;
        this.rights = rights;
    }

    @GetMapping("/eform/visualEformEditor")
    @RequiresPrivilege(value = {"_admin.eform", "_admin"}, level = SecurityInfoManager.WRITE)
    public String show(@RequestParam(required = false) String fid, LoggedInInfo user,
            HttpServletRequest request, Model model) {
        int initialFid = 0;
        if (StringUtils.isNotEmpty(fid)) {
            Integer validated = existing(fid, user);
            model.addAttribute(INITIAL_FID_ATTRIBUTE, validated);
            initialFid = validated;
        }
        boolean pdfImportEnabled = EFormPdfPages.enabled();
        String pdfPageDate = pdfImportEnabled ? EFormPdfPages.currentPageDate() : "";
        model.addAttribute("page", VisualEFormEditorViewModel.of(
                initialFid,
                pdfImportEnabled,
                pdfPageDate,
                request.getContextPath(),
                LocaleUtils.resolveBundleLocale(request)));
        return "eform/visualEformEditor";
    }

    private Integer existing(String fid, LoggedInInfo user) {
        if (!FID.matcher(fid).matches() || Long.parseLong(fid) > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (!rights.hasPrivilege(user, "_eform", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_eform)");
        }
        Integer id = Integer.valueOf(fid);
        EForm form = forms.findById(id);
        if (form == null || !form.isCurrent()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return id;
    }
}
