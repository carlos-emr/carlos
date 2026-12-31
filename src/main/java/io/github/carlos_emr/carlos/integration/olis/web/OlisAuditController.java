/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.integration.olis.web;

import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince.Province;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisTransactionLogDao;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The two reports of the administration about the use of OLIS: overrides of consent blocks, and transactions. Each
 * reading is written into the access log, without the filters: they can be the name of a patient.
 *
 * @since 2026-12-20
 */
@Controller
@OnlyInProvince(Province.ONTARIO)
public class OlisAuditController {

    private static final int DEFAULT_PAGE_SIZE = 50;
    private static final int MAX_PAGE_SIZE = 500;

    // Created on first use, because not every clinic has OLIS: each is asked for by the request that needs it.
    private final ObjectProvider<OlisConsentReportLoader> consentReport;
    private final ObjectProvider<OlisTransactionLogDao> transactions;

    public OlisAuditController(ObjectProvider<OlisConsentReportLoader> consentReport,
            ObjectProvider<OlisTransactionLogDao> transactions) {
        this.consentReport = consentReport;
        this.transactions = transactions;
    }

    /** @param demographicNo the patient whose entries are wanted, as typed into the page; blank for all */
    @GetMapping("/admin/olis/consentReport")
    @RequiresPrivilege(OlisPrivileges.ADMIN_OLIS)
    public String showConsentReport(HttpServletResponse response, LoggedInInfo user,
            @RequestParam(defaultValue = "") String demographicNo, @RequestParam(required = false) Integer limit,
            Model model) {
        return consentReport(response, user, demographicNo, null, limit, model);
    }

    /** The same report by the last name of a patient. It changes nothing: a name is only ever posted. */
    @PostMapping("/admin/olis/consentReport")
    @RequiresPrivilege(OlisPrivileges.ADMIN_OLIS)
    public String searchConsentReport(HttpServletResponse response, LoggedInInfo user,
            @RequestParam(defaultValue = "") String demographicNo, @RequestParam(required = false) Integer limit,
            @RequestParam(required = false) String patientLastName, Model model) {
        return consentReport(response, user, demographicNo, StringUtils.trimToNull(patientLastName), limit, model);
    }

    private String consentReport(HttpServletResponse response, LoggedInInfo user, String demographicNo,
            String lastName, Integer limit, Model model) {
        int rows = pageSize(limit);
        OlisWebReplies.applySensitiveHeaders(response);
        model.addAttribute("olisLimit", rows);
        model.addAttribute("olisLastNameFilter", StringUtils.defaultString(lastName));
        if (isUsable(demographicNo, model)) {
            Integer patient = patientNumber(demographicNo);
            model.addAttribute("olisConsentRows", consentReport.getObject().find(patient, lastName, rows));
            logReading(user, "consentReport", patient != null || lastName != null);
        }
        return "admin/olis/consentReport";
    }

    @GetMapping("/admin/olis/transactionLog")
    @RequiresPrivilege(OlisPrivileges.ADMIN_OLIS)
    public String showTransactionLog(HttpServletResponse response, LoggedInInfo user,
            @RequestParam(defaultValue = "") String demographicNo, @RequestParam(required = false) Integer limit,
            Model model) {
        int rows = pageSize(limit);
        OlisWebReplies.applySensitiveHeaders(response);
        model.addAttribute("olisLimit", rows);
        if (isUsable(demographicNo, model)) {
            Integer patient = patientNumber(demographicNo);
            model.addAttribute("olisTransactions", patient != null
                    ? transactions.getObject().findByDemographicNo(patient, rows)
                    : transactions.getObject().findRecent(rows));
            logReading(user, "transactionLog", patient != null);
        }
        return "admin/olis/transactionLog";
    }

    /** Everybody's entries under a filter that was not understood could be taken for those of the patient. */
    private static boolean isUsable(String demographicNo, Model model) {
        boolean usable = demographicNo.isBlank() || patientNumber(demographicNo) != null;
        model.addAttribute("olisDemoFilter", demographicNo.trim());
        model.addAttribute("olisDemoFilterInvalid", !usable);
        return usable;
    }

    /** The number of a patient, or {@code null} for anything else. */
    private static Integer patientNumber(String text) {
        try {
            return positive(Integer.valueOf(text.trim()));
        } catch (NumberFormatException _) {
            return null;
        }
    }

    private static void logReading(LoggedInInfo user, String report, boolean filtered) {
        LogAction.addLog(user, LogConst.READ, LogConst.CON_OLIS, report, null,
                filtered ? report + " filtered" : report);
    }

    private static Integer positive(Integer number) {
        return number != null && number > 0 ? number : null;
    }

    private static int pageSize(Integer limit) {
        return positive(limit) == null ? DEFAULT_PAGE_SIZE : Math.min(limit, MAX_PAGE_SIZE);
    }
}
