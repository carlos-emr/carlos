/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.ereferral.web;

import java.util.List;
import java.util.Locale;

import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince.Province;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * The log of who used eReferral and the SMART applications. Administrators of either may read it.
 *
 * @since 2026-12-21
 */
@Controller
@OnlyInProvince(Province.ONTARIO)
public class EReferralAuditLogController {

    // Created on first use, because not every clinic has eReferral.
    private final ObjectProvider<EReferralAuditLogLoader> auditLog;

    public EReferralAuditLogController(ObjectProvider<EReferralAuditLogLoader> auditLog) {
        this.auditLog = auditLog;
    }

    /**
     * @param demographicNo the patient whose entries are wanted, as typed into the page; blank for all
     * @param after         id of the last entry of the page before
     */
    @GetMapping("/admin/ereferral/viewAuditLog")
    @RequiresPrivilege({SmartPrivileges.EREFERRAL_ADMIN, SmartPrivileges.SMART_ADMIN})
    public String showAuditLog(@RequestParam(required = false) String demographicNo,
            @RequestParam(required = false) Long after, LoggedInInfo user, Locale locale, Model model,
            HttpServletResponse response) {
        if (after != null && after <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        response.setHeader("Cache-Control", "no-store");
        String wanted = StringUtils.trimToEmpty(demographicNo);
        model.addAttribute("ereferralLocale", locale);
        model.addAttribute("auditDemographicNo", wanted);
        model.addAttribute("auditContinued", after != null);
        Integer patient = patientNumber(wanted);
        if (patient == null && !wanted.isEmpty()) {
            // Everybody's entries under a filter that was not understood could be taken for those of the patient.
            model.addAttribute("auditFilterInvalid", true);
            model.addAttribute("auditEntries", List.of());
        } else {
            EReferralAuditLogLoader.Page page = auditLog.getObject().load(patient, after);
            model.addAttribute("auditEntries", page.entries());
            model.addAttribute("auditNextAfter", page.nextAfter());
            LogAction.addLog(user, LogConst.READ, LogConst.CON_EREFERRAL, "auditLog",
                    patient == null ? null : patient.toString(), null);
        }
        return "integration/ereferral/auditLog";
    }

    /** The number of a patient, or {@code null} for anything else. */
    private static Integer patientNumber(String text) {
        if (!text.matches("\\d{1,10}")) {
            return null;
        }
        long number = Long.parseLong(text);
        return number > 0 && number <= Integer.MAX_VALUE ? (int) number : null;
    }
}
