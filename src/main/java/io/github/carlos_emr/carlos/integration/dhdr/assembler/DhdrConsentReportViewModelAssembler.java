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
package io.github.carlos_emr.carlos.integration.dhdr.assembler;

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAuditPage;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentReport;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentReportEntry;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrConsentOverride;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrTransactionLog;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrAvailabilityResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrConsentReportLoader;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrDisplayDates;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrText;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrAuditFilterValidator;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrAuditFilterValidator.FilterError;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrConsentReportViewModel;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrNotice;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.ResourceBundle;

/**
 * Builds the temporary consent unblock report's view model (OntarioMD DHDR13.02 items a to f,
 * DHDR15.02 items d to f). Pure: it reads nothing itself. Stored codes are shown in words; a
 * code with no words in the user's language is shown as stored.
 *
 * @since 2026-12-08
 */
@Component
@Lazy
public class DhdrConsentReportViewModelAssembler {

    /** What stopped the report from being shown, when something did. */
    public enum Problem {
        /** The DHDR tables cannot be read. */
        UNREADABLE,
        /** The report could not be read for another reason. */
        FAILED
    }

    private static final String PREFIX = "dhdr.consentReport.";

    private final ZoneId clinicZone;

    /** Shows times in the server's zone, the clinic's. */
    public DhdrConsentReportViewModelAssembler() {
        this(ZoneId.systemDefault());
    }

    /**
     * @param clinicZone ZoneId the zone times are shown in
     */
    DhdrConsentReportViewModelAssembler(ZoneId clinicZone) {
        this.clinicZone = Objects.requireNonNull(clinicZone, "clinicZone");
    }

    /**
     * @param posted  Map&lt;String, String&gt; the filters sent; empty for the unfiltered report
     * @param errors  List&lt;FilterError&gt; the filters that could not be read; empty for none
     * @param report  DhdrConsentReport the page read, or {@code null} when none was read
     * @param problem Problem what stopped the report, or {@code null}
     * @param bundle  ResourceBundle the user's messages
     * @return DhdrConsentReportViewModel the page's model
     */
    public DhdrConsentReportViewModel assemble(Map<String, String> posted, List<FilterError> errors,
            DhdrConsentReport report, Problem problem, ResourceBundle bundle) {
        List<FilterError> problems = errors == null ? List.of() : errors;
        Map<String, String> filters = DhdrAuditPages.echo(DhdrAuditFilterValidator.REPORT_FILTERS, posted);
        boolean filtered = filters.values().stream().anyMatch(value -> !value.isEmpty());
        Map<String, String> filterErrors = DhdrAuditPages.messages(problems, bundle);

        DhdrNotice notice = null;
        if (problem == Problem.UNREADABLE) {
            notice = notice(DhdrNotice.DANGER,
                    DhdrText.get(bundle, "dhdr.audit.msg.unreadable", DhdrAvailabilityResolver.MIGRATION));
        } else if (problem == Problem.FAILED) {
            notice = notice(DhdrNotice.DANGER, DhdrText.get(bundle, "dhdr.audit.msg.failed"));
        } else if (!problems.isEmpty()) {
            notice = notice(DhdrNotice.DANGER, DhdrText.get(bundle, "dhdr.audit.msg.filterErrors"));
        } else if (report != null && report.tooManyNames()) {
            notice = notice(DhdrNotice.WARNING, DhdrText.get(bundle, PREFIX + "msg.tooManyNames",
                    Integer.toString(DhdrConsentReportLoader.MAX_NAME_MATCHES)));
        }

        DhdrAuditPage<DhdrConsentReportEntry> page = report == null || problem != null || !problems.isEmpty()
                ? DhdrAuditPage.empty(DhdrConsentReportLoader.PAGE_SIZE)
                : report.page();
        List<DhdrConsentReportViewModel.Row> rows = new ArrayList<>(page.rows().size());
        for (DhdrConsentReportEntry entry : page.rows()) {
            rows.add(row(entry, bundle));
        }
        return new DhdrConsentReportViewModel(filters, filterErrors, notice, filtered, rows,
                DhdrAuditPages.pager(page, bundle, null));
    }

    private DhdrConsentReportViewModel.Row row(DhdrConsentReportEntry entry, ResourceBundle bundle) {
        DhdrConsentOverride decision = entry.decision();
        DhdrTransactionLog search = entry.search();
        String finalOutcome = decision.getFinalOutcome();
        String outcome;
        String level;
        if (finalOutcome != null) {
            outcome = words(bundle, PREFIX + "outcome.", finalOutcome);
            level = level(finalOutcome);
        } else if (entry.lapsed()) {
            outcome = words(bundle, PREFIX + "outcome.", DhdrConsentCodes.FinalOutcome.LAPSED.name());
            level = "warning";
        } else {
            outcome = DhdrText.get(bundle, PREFIX + "outcome.inProgress");
            level = DhdrNotice.INFO;
        }
        return new DhdrConsentReportViewModel.Row(
                DhdrDisplayDates.dateTime(decision.getCreatedAt(), clinicZone),
                entry.userName(),
                decision.getProviderNo(),
                decision.getDemographicNo() == null ? null : decision.getDemographicNo().toString(),
                DhdrAuditPages.name(entry.firstName(), entry.lastName()),
                entry.hin(),
                words(bundle, PREFIX + "choice.", decision.getDecision()),
                decision.getDecision(),
                decision.getReason(),
                outcome,
                level,
                decision.getPatientCloseStatus() == null ? null
                        : words(bundle, PREFIX + "close.", decision.getPatientCloseStatus()),
                search == null ? null : search.getEmrTransactionId(),
                search == null ? null : search.getTransactionType(),
                search == null ? null : search.getStatus(),
                decision.getResubmitOutcome());
    }

    /** The viewlet's success is green; endings that need a look are amber; the rest are grey. */
    private static String level(String finalOutcome) {
        return switch (finalOutcome) {
            case "OVERRIDE_REPORTED" -> "success";
            case "VIEWLET_ERROR", "VIEWLET_NOT_LOADED", "CONTEXT_ABANDONED", "CONNECTION_CHANGED", "NOT_STARTED",
                    "LAPSED" -> "warning";
            default -> "secondary";
        };
    }

    private static String words(ResourceBundle bundle, String prefix, String code) {
        if (code == null) {
            return null;
        }
        String key = prefix + code;
        return bundle != null && bundle.containsKey(key) ? DhdrText.get(bundle, key) : code;
    }

    private static DhdrNotice notice(String level, String text) {
        return new DhdrNotice("report", level, text, null, null, null, null, List.of(), List.of());
    }
}
