/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Modifications by CARLOS Contributors, 2027: derived from viewReconcileReports.jsp, genTAS00.jsp,
 * genTAS01.jsp, genTAS22.jsp, and genTAS00ByOfficeNo.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import jakarta.persistence.PersistenceException;

import org.apache.logging.log4j.Logger;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;

import io.github.carlos_emr.Misc;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS00Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS21Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS22Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS23Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS25Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanAmount;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS00;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS21;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS22;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS23;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS25;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.RemittanceViewModel.AdjustmentRow;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.RemittanceViewModel.ClaimDetailRow;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.RemittanceViewModel.ClaimHistoryView;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.RemittanceViewModel.ClaimListView;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.RemittanceViewModel.MessageRow;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.RemittanceViewModel.PractitionerTotalRow;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.RemittanceViewModel.ProviderOption;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.RemittanceViewModel.ReconcileReportListView;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.RemittanceViewModel.ReconcileReportRow;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.RemittanceViewModel.SummaryView;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Assembles view models for BC MSP Teleplan remittance reports and detail pages.
 *
 * @since 2027-01-01
 */
@Service
public class RemittanceViewModelAssembler {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final String RECORD_TYPE_PAID = "S01";
    private static final String RECORD_TYPE_TRANSFERRED = "S00";
    private static final String ALL_PROVIDERS = "all";

    private final TeleplanS21Dao s21Dao;
    private final TeleplanS00Dao s00Dao;
    private final TeleplanS22Dao s22Dao;
    private final TeleplanS23Dao s23Dao;
    private final TeleplanS25Dao s25Dao;

    /**
     * Constructs the assembler with Teleplan remittance DAOs.
     *
     * @param s21Dao TeleplanS21Dao header DAO
     * @param s00Dao TeleplanS00Dao claim detail DAO
     * @param s22Dao TeleplanS22Dao practitioner total DAO
     * @param s23Dao TeleplanS23Dao adjustment DAO
     * @param s25Dao TeleplanS25Dao message DAO
     */
    public RemittanceViewModelAssembler(TeleplanS21Dao s21Dao, TeleplanS00Dao s00Dao,
                                        TeleplanS22Dao s22Dao, TeleplanS23Dao s23Dao,
                                        TeleplanS25Dao s25Dao) {
        this.s21Dao = s21Dao;
        this.s00Dao = s00Dao;
        this.s22Dao = s22Dao;
        this.s23Dao = s23Dao;
        this.s25Dao = s25Dao;
    }

    /**
     * Builds the remittance header list view for {@code viewReconcileReports.jsp}.
     *
     * @return ReconcileReportListView populated reconciliation list
     */
    public ReconcileReportListView reconcileReports() {
        List<ReconcileReportRow> rows = new ArrayList<>();
        try {
            for (TeleplanS21 result : s21Dao.search_all_tahd("D")) {
                rows.add(new ReconcileReportRow(
                        Objects.toString(result.getId(), ""),
                        StringUtils.noNull(result.getPayment()),
                        StringUtils.noNull(result.getPayeeName()),
                        TeleplanAmount.plain(result.getAmountBilled()),
                        StringUtils.noNull(result.getPayeeNo()),
                        TeleplanAmount.plain(result.getAmountPaid()),
                        TeleplanAmount.plain(result.getBalanceForward()),
                        TeleplanAmount.plain(result.getCheque()),
                        TeleplanAmount.plain(result.getNewBalance()),
                        String.valueOf(result.getStatus())));
            }
        } catch (DataAccessException | PersistenceException | TransactionException failure) {
            LOGGER.error("Unable to load BC reconciliation reports {}", LogSafe.exceptionTrace(failure));
        }
        return new ReconcileReportListView(List.copyOf(rows));
    }

    /**
     * Builds the view model for explained, refused, held, or moved claims ({@code genTAS00.jsp}).
     *
     * @param raNo  int remittance header ID
     * @param proNo String selected practitioner filter (blank or {@code "all"} for all providers)
     * @return ClaimListView populated view model
     */
    public ClaimListView explainedClaims(int raNo, String proNo) {
        String selected = StringUtils.noNull(proNo);
        String queryProNo = queryFilter(selected);
        List<ProviderOption> providers = providerOptions(raNo, selected);
        List<ClaimDetailRow> rows = new ArrayList<>();
        for (TeleplanS00 result : s00Dao.search_taS00(raNo, RECORD_TYPE_PAID, queryProNo)) {
            rows.add(toClaimDetailRow(result, false));
        }
        return new ClaimListView(String.valueOf(raNo), selected, ALL_PROVIDERS.equals(selected),
                providers, List.copyOf(rows));
    }

    /**
     * Builds the view model for claims paid as billed ({@code genTAS01.jsp}).
     *
     * @param raNo  int remittance header ID
     * @param proNo String selected practitioner filter (blank or {@code "all"} for all providers)
     * @return ClaimListView populated view model
     */
    public ClaimListView paidAsBilledClaims(int raNo, String proNo) {
        String selected = StringUtils.noNull(proNo);
        String queryProNo = queryFilter(selected);
        List<ProviderOption> providers = providerOptions(raNo, selected);
        List<ClaimDetailRow> rows = new ArrayList<>();
        for (TeleplanS00 result : s00Dao.search_taS01(raNo, RECORD_TYPE_PAID, queryProNo)) {
            rows.add(toClaimDetailRow(result, false));
        }
        return new ClaimListView(String.valueOf(raNo), selected, ALL_PROVIDERS.equals(selected),
                providers, List.copyOf(rows));
    }

    /**
     * Builds the remittance summary view model ({@code genTAS22.jsp}).
     *
     * @param raNo  int remittance header ID
     * @param proNo String selected practitioner filter (blank or {@code "all"} for all providers)
     * @return SummaryView populated summary view model
     */
    public SummaryView summary(int raNo, String proNo) {
        String selected = StringUtils.noNull(proNo);
        String queryProNo = queryFilter(selected);
        List<ProviderOption> providers = providerOptions(raNo, selected);

        List<PractitionerTotalRow> totals = new ArrayList<>();
        for (TeleplanS22 result : s22Dao.search_taS22(raNo, RECORD_TYPE_PAID, queryProNo)) {
            String statusLabel = "Y".equals(String.valueOf(result.getLineCode()))
                    ? "Practitioner Totals within Payee" : "";
            totals.add(new PractitionerTotalRow(
                    StringUtils.noNull(result.getPayment()),
                    StringUtils.noNull(result.getPractitionerNo()),
                    StringUtils.noNull(result.getPractitionerName()),
                    TeleplanAmount.plain(result.getAmountBilled()),
                    TeleplanAmount.plain(result.getAmountPaid()),
                    statusLabel));
        }

        List<AdjustmentRow> adjustments = new ArrayList<>();
        for (TeleplanS23 result : s23Dao.search_taS23(raNo, RECORD_TYPE_PAID, queryProNo)) {
            adjustments.add(new AdjustmentRow(
                    StringUtils.noNull(result.getPayment()),
                    StringUtils.noNull(result.getPayeeNo()),
                    StringUtils.noNull(result.getAjc()),
                    StringUtils.noNull(result.getAji()),
                    StringUtils.noNull(result.getAjm()),
                    StringUtils.noNull(result.getCalcMethod()),
                    TeleplanAmount.plain(result.getrPercent()),
                    TeleplanAmount.plain(result.getoPercent()),
                    TeleplanAmount.plain(result.getgAmount()),
                    TeleplanAmount.plain(result.getrAmount()),
                    TeleplanAmount.plain(result.getoAmount()),
                    TeleplanAmount.plain(result.getBalanceForward()),
                    TeleplanAmount.plain(result.getAdjMade()),
                    TeleplanAmount.plain(result.getAdjOutstanding())));
        }

        List<MessageRow> messages = new ArrayList<>();
        for (TeleplanS25 result : s25Dao.search_taS25(raNo, RECORD_TYPE_PAID, queryProNo)) {
            messages.add(new MessageRow(
                    StringUtils.noNull(result.getPayment()),
                    StringUtils.noNull(result.getPayeeNo()),
                    StringUtils.noNull(result.getPractitionerNo()),
                    StringUtils.noNull(result.getMessage())));
        }

        return new SummaryView(String.valueOf(raNo), selected, ALL_PROVIDERS.equals(selected),
                providers, List.copyOf(totals), List.copyOf(adjustments), List.copyOf(messages));
    }

    /**
     * Builds the remittance line history for one office folio number ({@code genTAS00ByOfficeNo.jsp}).
     *
     * @param officeNo String office folio number
     * @return ClaimHistoryView matching remittance lines and count
     */
    public ClaimHistoryView claimHistory(String officeNo) {
        String safeOfficeNo = StringUtils.noNull(officeNo);
        String paddedOfficeNo = Misc.forwardZero(safeOfficeNo, 7);
        List<ClaimDetailRow> rows = new ArrayList<>();
        for (TeleplanS00 result : s00Dao.findByOfficeNumbers(List.of(paddedOfficeNo))) {
            rows.add(toClaimDetailRow(result, true));
        }
        return new ClaimHistoryView(safeOfficeNo, List.copyOf(rows), rows.size());
    }

    private List<ProviderOption> providerOptions(int raNo, String selected) {
        List<ProviderOption> options = new ArrayList<>();
        for (Object[] result : s00Dao.search_taprovider(raNo)) {
            String practitionerNo = StringUtils.noNull((String) result[0]);
            String lastName = StringUtils.noNull((String) result[1]);
            String firstName = StringUtils.noNull((String) result[2]);
            options.add(new ProviderOption(practitionerNo, lastName, firstName, selected.equals(practitionerNo)));
        }
        return List.copyOf(options);
    }

    private static String queryFilter(String selected) {
        return selected.isEmpty() || ALL_PROVIDERS.equals(selected) ? "%" : selected;
    }

    private static ClaimDetailRow toClaimDetailRow(TeleplanS00 result, boolean allowTransferredLink) {
        String officeNo = StringUtils.noNull(result.getOfficeNo());
        String s00Type = StringUtils.noNull(result.getS00Type());
        // A transferred S00 folio belongs to the previous data centre on remittance lists, even when numeric.
        boolean numeric = result.getOfficeNo() != null && result.getOfficeNo().matches("\\d+");
        boolean officeNoLinked = numeric && (allowTransferredLink || !RECORD_TYPE_TRANSFERRED.equals(s00Type));
        String lineCode = String.valueOf(result.getLineCode());
        String lineStatusLabel = "P".equals(lineCode) ? "Paid as billed"
                : "R".equals(lineCode) ? "Refusal"
                : "H".equals(lineCode) ? "Recycle" : "";
        return new ClaimDetailRow(
                officeNo,
                officeNoLinked,
                StringUtils.noNull(result.getPractitionerNo()),
                StringUtils.noNull(result.getBillFeeSchedule()),
                StringUtils.noNull(result.getPayment()),
                TeleplanAmount.plain(result.getBillAmount()),
                TeleplanAmount.plain(result.getPaidAmount()),
                StringUtils.noNull(result.getExp1()),
                StringUtils.noNull(result.getExp2()),
                StringUtils.noNull(result.getExp3()),
                StringUtils.noNull(result.getAjc1()),
                TeleplanAmount.plain(result.getAja1()),
                StringUtils.noNull(result.getAjc2()),
                TeleplanAmount.plain(result.getAja2()),
                StringUtils.noNull(result.getAjc3()),
                TeleplanAmount.plain(result.getAja3()),
                StringUtils.noNull(result.getAjc4()),
                TeleplanAmount.plain(result.getAja4()),
                StringUtils.noNull(result.getAjc5()),
                TeleplanAmount.plain(result.getAja5()),
                StringUtils.noNull(result.getAjc6()),
                TeleplanAmount.plain(result.getAja6()),
                StringUtils.noNull(result.getAjc7()),
                TeleplanAmount.plain(result.getAja7()),
                s00Type,
                lineStatusLabel);
    }
}
