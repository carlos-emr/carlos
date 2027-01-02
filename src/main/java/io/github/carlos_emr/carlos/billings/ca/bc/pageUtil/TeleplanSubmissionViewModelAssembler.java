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
 * Modifications by CARLOS Contributors, 2026: derived from TeleplanSubmission.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillActivity;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillActivityDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcTeleplanAccessValidator;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchSendService;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanScopeResolver;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.entities.Billactivity;
import io.github.carlos_emr.carlos.providers.data.ProviderData;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles {@link TeleplanSubmissionViewModel} for {@code TeleplanSubmission.jsp},
 * enforcing the exact read, generate, download, and send scopes resolved for the caller.
 *
 * @since 2027-01-01
 */
@Service
public class TeleplanSubmissionViewModelAssembler {

    private static final String RECENT_ROW_COLOR = "#E6F0F7";
    private static final String[] YEAR_COLORS = {"#B1D3EF", "#BBBBBB", "#CCCCCC", "#DDDDDD", "#EEEEEE"};
    private static final BcTeleplanAccessValidator.Scope NO_SCOPE =
            new BcTeleplanAccessValidator.Scope(false, Set.of(), Set.of());
    private static final DateTimeFormatter UNCONFIRMED_TIME = DateTimeFormatter
            .ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    private final BillActivityDao billActivityDao;
    private final ProviderDataDao providerDataDao;
    private final TeleplanBatchSendService batchSendService;
    private final TeleplanScopeResolver scopes;

    /**
     * Creates the assembler backed by Teleplan DAOs and scope services.
     *
     * @param billActivityDao  BillActivityDao used to load activity batches and check file scopes
     * @param providerDataDao  ProviderDataDao used to list active billing practitioners
     * @param batchSendService TeleplanBatchSendService used to read unconfirmed/in-progress uploads
     * @param scopes           TeleplanScopeResolver used to resolve caller billing scopes
     */
    public TeleplanSubmissionViewModelAssembler(
            BillActivityDao billActivityDao,
            ProviderDataDao providerDataDao,
            TeleplanBatchSendService batchSendService,
            TeleplanScopeResolver scopes) {
        this.billActivityDao = Objects.requireNonNull(billActivityDao);
        this.providerDataDao = Objects.requireNonNull(providerDataDao);
        this.batchSendService = Objects.requireNonNull(batchSendService);
        this.scopes = Objects.requireNonNull(scopes);
    }

    /**
     * Assembles the view model for the current caller by resolving their scopes.
     *
     * @param requestedYear String optional 4-digit archive year requested by query/form parameter
     * @param user          LoggedInInfo current authenticated user
     * @param error         String error message to display, or {@code null}
     * @param moreInvoices  boolean {@code true} when more eligible invoices remain after batch truncation
     * @return TeleplanSubmissionViewModel ready for rendering
     */
    @Transactional(readOnly = true)
    public TeleplanSubmissionViewModel assemble(String requestedYear, LoggedInInfo user, String error,
            boolean moreInvoices) {
        return assemble(requestedYear, scopes.readable(user), scopes.billable(user),
                scopes.mayBillEveryone(user), error, moreInvoices);
    }

    /**
     * Assembles the view model using explicit resolved scopes (used by JSP integration tests as well).
     *
     * @param requestedYear  String optional 4-digit archive year requested by query/form parameter
     * @param readScope      BcTeleplanAccessValidator.Scope caller read/download scope, or {@code null}
     * @param generateScope  BcTeleplanAccessValidator.Scope caller generate/send scope, or {@code null}
     * @param canGenerateAll boolean whether the caller may generate clinic-wide {@code all} batches
     * @param error          String error message to display, or {@code null}
     * @param moreInvoices   boolean {@code true} when more eligible invoices remain after batch truncation
     * @return TeleplanSubmissionViewModel ready for rendering
     */
    @Transactional(readOnly = true)
    public TeleplanSubmissionViewModel assemble(
            String requestedYear,
            BcTeleplanAccessValidator.Scope readScope,
            BcTeleplanAccessValidator.Scope generateScope,
            boolean canGenerateAll,
            String error,
            boolean moreInvoices) {
        GregorianCalendar now = new GregorianCalendar();
        int curYear = now.get(Calendar.YEAR);
        now.add(Calendar.DAY_OF_YEAR, -1);
        Date yesterday = now.getTime();

        String thisYear = (requestedYear != null && requestedYear.matches("\\d{4}"))
                ? requestedYear
                : String.valueOf(curYear);

        List<String> years = new ArrayList<>(5);
        String yearColor = "";
        for (int i = 0; i < 5; i++) {
            String yearValue = String.valueOf(curYear - i);
            years.add(yearValue);
            if (thisYear.equals(yearValue)) {
                yearColor = YEAR_COLORS[i];
            }
        }

        BcTeleplanAccessValidator.Scope effectiveRead = readScope == null ? NO_SCOPE : readScope;
        BcTeleplanAccessValidator.Scope effectiveGenerate = generateScope == null ? NO_SCOPE : generateScope;
        boolean canGenerate = effectiveGenerate.unrestricted() || !effectiveGenerate.allowedOhipNos().isEmpty();

        List<TeleplanSubmissionViewModel.ProviderOption> providers = new ArrayList<>();
        if (canGenerate) {
            for (ProviderData provider : TeleplanSubmissionPage.selectedProviders(providerDataDao, "all")) {
                if (effectiveGenerate.permitsOhipNo(provider.getOhip_no())) {
                    providers.add(new TeleplanSubmissionViewModel.ProviderOption(
                            provider.getOhip_no(), provider.getLast_name(), provider.getFirst_name()));
                }
            }
        }

        Map<Integer, TeleplanBatchSendService.UnconfirmedSend> unconfirmed = batchSendService.unconfirmedSends();
        List<?> billList = new BillActivityDAO(billActivityDao).getBillactivityByYear(Integer.parseInt(thisYear));
        Map<String, List<BillActivity>> currentByFilename = new HashMap<>();
        Function<String, List<BillActivity>> currentBatches =
                name -> currentByFilename.computeIfAbsent(name, billActivityDao::findCurrentByFilename);

        List<TeleplanSubmissionViewModel.BatchRow> rows = new ArrayList<>();
        for (Object row : billList) {
            Billactivity batch = (Billactivity) row;
            String mspFile = batch.getOhipfilename();
            String htmlFile = batch.getHtmlfilename();
            boolean mspPermitted = BcTeleplanAccessValidator.permitsListedDownload(
                    mspFile, BcTeleplanAccessValidator.ReportType.MSP, currentBatches, effectiveRead);
            boolean htmlPermitted = BcTeleplanAccessValidator.permitsListedDownload(
                    htmlFile, BcTeleplanAccessValidator.ReportType.HTML, currentBatches, effectiveRead);
            if (!mspPermitted && !htmlPermitted) {
                continue;
            }
            boolean sendable = effectiveGenerate.unrestricted() || BcTeleplanAccessValidator.permitsListedDownload(
                    mspFile, BcTeleplanAccessValidator.ReportType.MSP, currentBatches, effectiveGenerate);

            TeleplanBatchSendService.UnconfirmedSend state = unconfirmed.get(batch.getId());
            String sendState;
            String unconfirmedAttempt = null;
            String unconfirmedAt = null;
            if (!"A".equals(batch.getStatus())) {
                sendState = "SENT";
            } else if (!sendable) {
                sendState = "OUT_OF_SCOPE";
            } else if (state != null && state.ended()) {
                sendState = "SEND_AGAIN";
                unconfirmedAttempt = String.valueOf(state.attempt());
                unconfirmedAt = UNCONFIRMED_TIME.format(state.at());
            } else if (state != null) {
                sendState = "IN_PROGRESS";
                unconfirmedAt = UNCONFIRMED_TIME.format(state.at());
            } else {
                sendState = "SEND";
            }

            boolean recent = batch.getUpdatedatetime() != null && batch.getUpdatedatetime().after(yesterday);
            String rowColor = recent ? RECENT_ROW_COLOR : yearColor;
            String formattedDate = batch.getUpdatedatetime() == null ? "" : String.valueOf(batch.getUpdatedatetime());

            rows.add(new TeleplanSubmissionViewModel.BatchRow(
                    batch.getId(),
                    rowColor,
                    batch.getProviderohipno(),
                    batch.getGroupno(),
                    formattedDate,
                    batch.getClaimrecord(),
                    sendState,
                    unconfirmedAttempt,
                    unconfirmedAt,
                    mspPermitted,
                    mspFile,
                    htmlPermitted,
                    htmlFile));
        }

        return new TeleplanSubmissionViewModel(
                thisYear, yearColor, years, canGenerate, canGenerateAll, providers, rows, error, moreInvoices);
    }
}
