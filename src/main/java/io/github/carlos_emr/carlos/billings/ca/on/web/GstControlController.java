/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
/*
 * GstControlController.java
 *
 * Created on July 18, 2007, 12:08 PM
 *
 * To change this template, choose Tools | Template Manager
 * and open the template in the editor.
 */

package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.math.BigDecimal;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.billings.ca.service.GstSettingsService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.GstControlViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
/**
 * Admin form gate for the GST percent setting: GET renders the current
 * percent (via {@link GstControlViewModel}), POST parses the submitted
 * percent and persists it through {@link GstSettingsService}. Requires
 * {@code _admin.billing w}.
 */
@PageController
public class GstControlController extends PageSupport {
    private final HttpServletRequest request = CurrentRequest.getRequest();

    private static final String NOT_SAVED_MESSAGE =
            "Enter the GST percent as a whole number, for example 5 or 13. Nothing was saved.";

    /** ASCII digits only: a whole-number rate. The 0 to 100 bound is checked after the match. */
    private static final Pattern WHOLE_PERCENT = Pattern.compile("\\d{1,3}");

    private final SecurityInfoManager securityInfoManager;
    private final GstSettingsService gstSettingsService;

    public GstControlController(SecurityInfoManager securityInfoManager,
                             GstSettingsService gstSettingsService) {
        this.securityInfoManager = securityInfoManager;
        this.gstSettingsService = gstSettingsService;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @RequestMapping(path = "/admin/GstControl", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/admin/gstControl.jsp")
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute() {
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_admin.billing", "w", null)) {
            throw new SecurityException("missing required sec object (_admin.billing)");
        }

        String submittedPercent = this.getGstPercent();
        if (submittedPercent != null) {
            submittedPercent = submittedPercent.trim();
        }
        if ("POST".equalsIgnoreCase(request.getMethod())) {
            if (submittedPercent == null || submittedPercent.isEmpty()) {
                addActionError(NOT_SAVED_MESSAGE);
            } else if (!WHOLE_PERCENT.matcher(submittedPercent).matches()
                    || Integer.parseInt(submittedPercent) > 100) {
                // Refused as typed (5.5, -1, 101, 1e2): never saved as a different number.
                addActionError(NOT_SAVED_MESSAGE);
            } else {
                gstSettingsService.setCurrentPercent(new BigDecimal(submittedPercent));
            }
        }

        // Always re-read the persisted value so the JSP renders the source-of-
        // truth (post-save value when this came in as a POST, or the existing
        // value on a fresh GET).
        BigDecimal current = gstSettingsService.getCurrentPercent();
        String currentPercent = current == null ? "" : current.toPlainString();
        request.setAttribute("gstControlModel", new GstControlViewModel(currentPercent));

        return SUCCESS;
    }

    @FormField
    String gstPercent;

    public String getGstPercent() {
        return gstPercent;
    }

    public void setGstPercent(String gstPercent) {
        this.gstPercent = gstPercent;
    }
}
