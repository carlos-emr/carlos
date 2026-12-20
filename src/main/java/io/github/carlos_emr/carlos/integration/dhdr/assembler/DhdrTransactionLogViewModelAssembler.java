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

import io.github.carlos_emr.carlos.integration.cms.model.CmsContextLog;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrTransactionLogCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAuditPage;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrTransactionLogPages;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrTransactionLog;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrAvailabilityResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrTransactionLogLoader;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrDisplayDates;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrText;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrAuditFilterValidator;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrAuditFilterValidator.FilterError;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrNotice;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrTransactionLogViewModel;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrTransactionLogViewModel.CmsRow;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrTransactionLogViewModel.Detail;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrTransactionLogViewModel.DhdrRow;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.ResourceBundle;

/**
 * Builds the transaction log page's view model: the DHDR interactions (DHDR15.01) and the
 * Context Management interactions (CM07.01), each with every identifier sent and returned
 * (OAG04.01). Pure: it reads nothing itself.
 *
 * <p>Each list's links keep the filters and the other list's page, so paging one list never
 * moves the other. The filters are carried in the address: none of them is a name.</p>
 *
 * @since 2026-12-08
 */
@Component
@Lazy
public class DhdrTransactionLogViewModelAssembler {

    /** What stopped the log from being shown, when something did. */
    public enum Problem {
        /** The DHDR tables cannot be read. */
        UNREADABLE,
        /** The log could not be read for another reason. */
        FAILED
    }

    private static final String PREFIX = "dhdr.transactionLog.";

    private final ZoneId clinicZone;

    /** Shows times in the server's zone, the clinic's. */
    public DhdrTransactionLogViewModelAssembler() {
        this(ZoneId.systemDefault());
    }

    /**
     * @param clinicZone ZoneId the zone times are shown in
     */
    DhdrTransactionLogViewModelAssembler(ZoneId clinicZone) {
        this.clinicZone = Objects.requireNonNull(clinicZone, "clinicZone");
    }

    /**
     * @param posted  Map&lt;String, String&gt; the filters sent; empty for the unfiltered log
     * @param errors  List&lt;FilterError&gt; the filters that could not be read; empty for none
     * @param command DhdrTransactionLogCommand the filters read, or {@code null} when they could not be
     * @param pages   DhdrTransactionLogPages the two pages read, or {@code null} when none was read
     * @param problem Problem what stopped the log, or {@code null}
     * @param bundle  ResourceBundle the user's messages
     * @return DhdrTransactionLogViewModel the page's model
     */
    public DhdrTransactionLogViewModel assemble(Map<String, String> posted, List<FilterError> errors,
            DhdrTransactionLogCommand command, DhdrTransactionLogPages pages, Problem problem,
            ResourceBundle bundle) {
        List<FilterError> problems = errors == null ? List.of() : errors;
        Map<String, String> filters = DhdrAuditPages.echo(DhdrAuditFilterValidator.LOG_FILTERS, posted);
        Map<String, String> filterErrors = DhdrAuditPages.messages(problems, bundle);
        boolean usable = problem == null && problems.isEmpty() && command != null && pages != null;

        DhdrAuditPage<DhdrTransactionLog> dhdr = usable ? pages.dhdr()
                : DhdrAuditPage.empty(DhdrTransactionLogLoader.PAGE_SIZE);
        DhdrAuditPage<CmsContextLog> cms = usable ? pages.cms()
                : DhdrAuditPage.empty(DhdrTransactionLogLoader.PAGE_SIZE);
        Map<String, String> names = usable ? pages.userNames() : Map.of();

        List<DhdrRow> dhdrRows = new ArrayList<>(dhdr.rows().size());
        for (DhdrTransactionLog row : dhdr.rows()) {
            dhdrRows.add(dhdrRow(row, names, bundle));
        }
        List<CmsRow> cmsRows = new ArrayList<>(cms.rows().size());
        for (CmsContextLog row : cms.rows()) {
            cmsRows.add(cmsRow(row, names, bundle));
        }

        String notice = null;
        if (problem == Problem.UNREADABLE) {
            notice = DhdrText.get(bundle, "dhdr.audit.msg.unreadable", DhdrAvailabilityResolver.MIGRATION);
        } else if (problem == Problem.FAILED) {
            notice = DhdrText.get(bundle, "dhdr.audit.msg.failed");
        } else if (!problems.isEmpty()) {
            notice = DhdrText.get(bundle, "dhdr.audit.msg.filterErrors");
        }
        String outcomeNote = usable && command.outcome() != null
                ? DhdrText.get(bundle, PREFIX + "msg.outcomeDhdrOnly") : "";
        int dhdrPage = dhdr.page();
        int cmsPage = cms.page();
        return new DhdrTransactionLogViewModel(filters, filterErrors,
                notice == null ? null : new DhdrNotice("log", DhdrNotice.DANGER, notice, null, null, null, null,
                        List.of(), List.of()),
                outcomeNote,
                dhdrRows,
                DhdrAuditPages.pager(dhdr, bundle, usable ? target -> query(command, target, cmsPage) : null),
                cmsRows,
                DhdrAuditPages.pager(cms, bundle, usable ? target -> query(command, dhdrPage, target) : null));
    }

    private DhdrRow dhdrRow(DhdrTransactionLog row, Map<String, String> names, ResourceBundle bundle) {
        List<Detail> details = new ArrayList<>();
        detail(details, bundle, "completedAt", DhdrDisplayDates.dateTime(row.getCompletedAt(), clinicZone));
        detail(details, bundle, "gatewayTransactionId", row.getGatewayTransactionId());
        detail(details, bundle, "correlationId", row.getCorrelationId());
        detail(details, bundle, "ehrTransactionId", row.getEhrTransactionId());
        detail(details, bundle, "supportRef", row.getSupportRef());
        detail(details, bundle, "gatewayClientId", row.getGatewayClientId());
        detail(details, bundle, "uao", row.getUao());
        if (row.getSearchMode() != null) {
            detail(details, bundle, "period", DhdrText.get(bundle, PREFIX + "period", row.getSearchMode(),
                    DhdrDisplayDates.date(row.getSearchFrom()), DhdrDisplayDates.date(row.getSearchTo())));
        }
        detail(details, bundle, "bundleId", row.getBundleId());
        detail(details, bundle, "documentIds", row.getDocumentIds());
        detail(details, bundle, "dispenseRefs", row.getDispenseRefs());
        detail(details, bundle, "issues", row.getIssues());
        detail(details, bundle, "emrMessage", row.getEmrMessage());
        return new DhdrRow(
                time(row.getStartedAt()),
                user(row.getProviderNo(), names),
                row.getDemographicNo() == null ? null : row.getDemographicNo().toString(),
                row.getTransactionType(),
                row.getStatus(),
                dhdrLevel(row.getStatus()),
                row.getHttpStatus() == null ? null : row.getHttpStatus().toString(),
                row.getOutcome(),
                row.getResultCount() == null ? null : row.getResultCount().toString(),
                row.getEmrTransactionId(),
                details);
    }

    private CmsRow cmsRow(CmsContextLog row, Map<String, String> names, ResourceBundle bundle) {
        List<Detail> details = new ArrayList<>();
        detail(details, bundle, "service", row.getServiceName());
        detail(details, bundle, "correlationId", row.getXCorrelationId());
        detail(details, bundle, "ehrTransactionId", row.getXLobTxId());
        detail(details, bundle, "supportRef", row.getSupportRef());
        detail(details, bundle, "gatewayClientId", row.getGatewayClientId());
        detail(details, bundle, "errorCodes", row.getErrorCodes());
        detail(details, bundle, "cmsMessage", row.getCmsMessage());
        detail(details, bundle, "emrMessage", row.getEmrMessage());
        return new CmsRow(
                time(row.getCreatedAt()),
                user(row.getProviderNo(), names),
                row.getDemographicNo() == null ? null : row.getDemographicNo().toString(),
                row.getAction(),
                Integer.toString(row.getAttemptNo()),
                row.getStatus(),
                cmsLevel(row.getStatus()),
                row.getHttpStatus() == null ? null : row.getHttpStatus().toString(),
                row.getXRequestId(),
                details);
    }

    private String time(Instant moment) {
        return DhdrDisplayDates.dateTime(moment, clinicZone);
    }

    private static String user(String providerNo, Map<String, String> names) {
        if (providerNo == null) {
            return null;
        }
        String name = names.get(providerNo);
        return name == null ? providerNo : name + " (" + providerNo + ")";
    }

    /** A search the service answered is green, one that failed red, one never sent grey. */
    private static String dhdrLevel(String status) {
        if ("SUCCESS".equals(status)) {
            return "success";
        }
        return "FAILURE".equals(status) ? DhdrNotice.DANGER : "secondary";
    }

    /** An acknowledged or unneeded event is green, one never sent grey, every other ending red. */
    private static String cmsLevel(String status) {
        if ("ACKNOWLEDGED".equals(status) || "NOT_NEEDED".equals(status)) {
            return "success";
        }
        return status == null || "NOT_SENT".equals(status) ? "secondary" : DhdrNotice.DANGER;
    }

    private static void detail(List<Detail> details, ResourceBundle bundle, String name, String value) {
        if (value != null && !value.isBlank()) {
            details.add(new Detail(DhdrText.get(bundle, PREFIX + "detail." + name), value));
        }
    }

    private static String query(DhdrTransactionLogCommand command, int dhdrPage, int cmsPage) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put(DhdrAuditFilterValidator.FROM, DhdrDisplayDates.date(command.from()));
        values.put(DhdrAuditFilterValidator.TO, DhdrDisplayDates.date(command.to()));
        values.put(DhdrAuditFilterValidator.PROVIDER_NO, command.providerNo());
        values.put(DhdrAuditFilterValidator.DEMOGRAPHIC_NO,
                command.demographicNo() == null ? null : command.demographicNo().toString());
        values.put(DhdrAuditFilterValidator.OUTCOME, command.outcome());
        values.put(DhdrAuditFilterValidator.REFERENCE, command.reference());
        values.put(DhdrAuditFilterValidator.DHDR_PAGE, dhdrPage == 0 ? null : Integer.toString(dhdrPage));
        values.put(DhdrAuditFilterValidator.CMS_PAGE, cmsPage == 0 ? null : Integer.toString(cmsPage));
        return DhdrAuditPages.query(values);
    }
}
