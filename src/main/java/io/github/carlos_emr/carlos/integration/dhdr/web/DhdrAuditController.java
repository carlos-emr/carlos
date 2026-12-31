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
package io.github.carlos_emr.carlos.integration.dhdr.web;

import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince.Province;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrConsentReportViewModelAssembler;
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrTransactionLogViewModelAssembler;
import io.github.carlos_emr.carlos.integration.dhdr.config.DhdrPrivileges;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentReport;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrTransactionLogPages;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrConsentReportLoader;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrTransactionLogLoader;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrAuditFilterValidator;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrConsentReportViewModel;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrTransactionLogViewModel;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

/**
 * What CARLOS recorded about DHDR (plan section 11.5): the messages it exchanged, and the consent decisions of its
 * users. The pages are there whether or not DHDR is switched on. Each reading is written into the access log without the
 * filters, which may name a patient.
 *
 * @since 2026-12-08
 */
@Controller
@OnlyInProvince(Province.ONTARIO)
public class DhdrAuditController {

    private static final Logger LOGGER = LogManager.getLogger(DhdrAuditController.class);

    private final DhdrRequestResolver requests;
    private final DhdrAuditFilterValidator validator;
    private final DhdrTransactionLogViewModelAssembler messagePages;
    private final DhdrConsentReportViewModelAssembler decisionPages;
    // Created on first use, because not every clinic has DHDR: each is asked for by the request that needs it.
    private final ObjectProvider<DhdrTransactionLogLoader> messages;
    private final ObjectProvider<DhdrConsentReportLoader> decisions;

    public DhdrAuditController(DhdrRequestResolver requests, DhdrAuditFilterValidator validator,
            ObjectProvider<DhdrTransactionLogLoader> messages, DhdrTransactionLogViewModelAssembler messagePages,
            ObjectProvider<DhdrConsentReportLoader> decisions, DhdrConsentReportViewModelAssembler decisionPages) {
        this.requests = requests;
        this.validator = validator;
        this.messages = messages;
        this.messagePages = messagePages;
        this.decisions = decisions;
        this.decisionPages = decisionPages;
    }

    /**
     * One list of the messages to DHDR and one of those to Context Management, each with its own pages (DHDR15.01,
     * CM07.01, OAG04.01). They hold no names or health card numbers.
     */
    @GetMapping("/admin/dhdr/transactionLog")
    @RequiresPrivilege(DhdrPrivileges.ADMIN_AUDIT)
    public String showTransactionLog(HttpServletResponse response, @ModelAttribute DhdrTransactionLogForm form,
            LoggedInInfo user, Locale locale, Model model) {
        DhdrWebReplies.applySensitiveHeaders(response);
        model.addAttribute("model", transactionLog(form.values(), user, DhdrRequestResolver.texts(locale)));
        return "admin/dhdr/transactionLog";
    }

    private DhdrTransactionLogViewModel transactionLog(Map<String, String> filters, LoggedInInfo user,
            ResourceBundle texts) {
        if (cannotBeRead()) {
            return messagePages.assemble(filters, List.of(), null, null,
                    DhdrTransactionLogViewModelAssembler.Problem.UNREADABLE, texts);
        }
        var checked = validator.transactionLog(filters);
        if (!checked.isValid()) {
            return messagePages.assemble(filters, checked.errors(), null, null, null, texts);
        }
        DhdrTransactionLogPages pages;
        try {
            pages = messages.getObject().load(checked.command());
        } catch (SecurityException denied) {
            throw denied;
        } catch (RuntimeException unreadable) {
            LOGGER.error("The DHDR transaction log could not be read: {}", LogSafe.exceptionTrace(unreadable));
            return messagePages.assemble(filters, List.of(), checked.command(), null,
                    DhdrTransactionLogViewModelAssembler.Problem.FAILED, texts);
        }
        LogAction.addLog(user, LogConst.READ, LogConst.CON_DHDR, "transactionLog", null,
                "transactionLog dhdrPage=" + pages.dhdr().page() + " cmsPage=" + pages.cms().page());
        return messagePages.assemble(filters, List.of(), checked.command(), pages, null, texts);
    }

    /** The most recent decisions (DHDR13.02). Filters in a link are ignored: a name does not belong in an address. */
    @GetMapping("/admin/dhdr/consentReport")
    @RequiresPrivilege(DhdrPrivileges.ADMIN_AUDIT)
    public String showConsentReport(HttpServletResponse response, LoggedInInfo user, Locale locale, Model model) {
        return consentReport(response, Map.of(), user, locale, model);
    }

    /** The decisions that match the filters. It changes nothing: they are posted so that no address, history or log names a patient. */
    @PostMapping("/admin/dhdr/consentReport")
    @RequiresPrivilege(DhdrPrivileges.ADMIN_AUDIT)
    public String searchConsentReport(HttpServletResponse response, @ModelAttribute DhdrConsentReportForm form,
            LoggedInInfo user, Locale locale, Model model) {
        return consentReport(response, form.values(), user, locale, model);
    }

    private String consentReport(HttpServletResponse response, Map<String, String> filters, LoggedInInfo user,
            Locale locale, Model model) {
        DhdrWebReplies.applySensitiveHeaders(response);
        model.addAttribute("model", consentReport(filters, user, DhdrRequestResolver.texts(locale)));
        return "admin/dhdr/consentReport";
    }

    private DhdrConsentReportViewModel consentReport(Map<String, String> filters, LoggedInInfo user,
            ResourceBundle texts) {
        if (cannotBeRead()) {
            return decisionPages.assemble(filters, List.of(), null,
                    DhdrConsentReportViewModelAssembler.Problem.UNREADABLE, texts);
        }
        var checked = validator.consentReport(filters);
        if (!checked.isValid()) {
            return decisionPages.assemble(filters, checked.errors(), null, null, texts);
        }
        DhdrConsentReport report;
        try {
            report = decisions.getObject().load(checked.command());
        } catch (SecurityException denied) {
            throw denied;
        } catch (RuntimeException unreadable) {
            LOGGER.error("The DHDR consent report could not be read: {}", LogSafe.exceptionTrace(unreadable));
            return decisionPages.assemble(filters, List.of(), null,
                    DhdrConsentReportViewModelAssembler.Problem.FAILED, texts);
        }
        LogAction.addLog(user, LogConst.READ, LogConst.CON_DHDR, "consentReport", null, "consentReport page="
                + report.page().page() + (checked.command().isFiltered() ? " filtered" : ""));
        return decisionPages.assemble(filters, List.of(), report, null, texts);
    }

    private boolean cannotBeRead() {
        return requests.now().state() == DhdrAvailability.State.SCHEMA_NOT_READY;
    }
}
