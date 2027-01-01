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
 * Modifications by CARLOS Contributors, 2026: derived from billTransactions.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.data;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingHistoryDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BcBillingConstants;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BillingHistory;
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.entities.BillHistory;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Builds {@link BillTransactionsViewModel} instances for the BC billing transaction history fragment.
 *
 * @since 2026-12-31
 */
@Service
public class BillTransactionsViewModelAssembler {

    private final SecurityInfoManager securityInfoManager;
    private final BillingHistoryDao billingHistoryDao;
    private final ProviderDao providerDao;

    /**
     * Creates the transaction history view model assembler.
     *
     * @param securityInfoManager SecurityInfoManager used to check {@code _report}, {@code _admin.reporting}, or {@code _admin} read rights
     * @param billingHistoryDao   BillingHistoryDao used to query billing transaction history
     * @param providerDao         ProviderDao used to resolve practitioner initials
     */
    public BillTransactionsViewModelAssembler(SecurityInfoManager securityInfoManager,
                                              BillingHistoryDao billingHistoryDao,
                                              ProviderDao providerDao) {
        this.securityInfoManager = securityInfoManager;
        this.billingHistoryDao = billingHistoryDao;
        this.providerDao = providerDao;
    }

    /**
     * Assembles transaction history across all claim lines belonging to an invoice number.
     *
     * @param billNo String invoice number ({@code billing_no})
     * @param user   LoggedInInfo current signed-in user
     * @return BillTransactionsViewModel transaction history view model
     */
    public BillTransactionsViewModel forBillNo(String billNo, LoggedInInfo user) {
        if (!isAuthorized(user)) {
            return BillTransactionsViewModel.unauthorized();
        }
        if (billNo == null) {
            return new BillTransactionsViewModel(true, List.of());
        }
        List<BillHistory> items = new ArrayList<>();
        for (Object[] row : billingHistoryDao.findBillingHistoryByBillingNo(ConversionUtils.fromIntString(billNo))) {
            items.add(toBillHistory((BillingHistory) row[1], (BillingPaymentType) row[2]));
        }
        return toViewModel(items);
    }

    /**
     * Assembles transaction history for a single claim line number.
     *
     * @param billMasterNo String claim line number ({@code billingmaster_no})
     * @param user         LoggedInInfo current signed-in user
     * @return BillTransactionsViewModel transaction history view model
     */
    public BillTransactionsViewModel forBillMasterNo(String billMasterNo, LoggedInInfo user) {
        if (!isAuthorized(user)) {
            return BillTransactionsViewModel.unauthorized();
        }
        if (billMasterNo == null) {
            return new BillTransactionsViewModel(true, List.of());
        }
        List<BillHistory> items = new ArrayList<>();
        for (Object[] row : billingHistoryDao.findByBillingMasterNo(ConversionUtils.fromIntString(billMasterNo))) {
            items.add(toBillHistory((BillingHistory) row[0], (BillingPaymentType) row[1]));
        }
        return toViewModel(items);
    }

    private boolean isAuthorized(LoggedInInfo user) {
        return user != null && (
                securityInfoManager.hasPrivilege(user, "_report", SecurityInfoManager.READ, null)
                        || securityInfoManager.hasPrivilege(user, "_admin.reporting", SecurityInfoManager.READ, null)
                        || securityInfoManager.hasPrivilege(user, "_admin", SecurityInfoManager.READ, null));
    }

    private BillTransactionsViewModel toViewModel(List<BillHistory> items) {
        NumberFormat currency = NumberFormat.getCurrencyInstance(Locale.CANADA);
        Map<String, String> initialsCache = new HashMap<>();
        List<BillTransactionsViewModel.Row> rows = new ArrayList<>(items.size());
        for (BillHistory item : items) {
            // For display purposes need to negate value so that a positive internal adjustment appears as a "debit".
            if (BcBillingConstants.PAYTYPE_IA.equals(item.getPaymentTypeId())) {
                item.setAmountReceived(item.getAmountReceived() * -1);
            }
            String initials = initialsCache.computeIfAbsent(
                    Objects.toString(item.getPractitioner_no(), ""), this::lookupInitials);
            String amount = item.hasKnownAmount() ? currency.format(item.getAmount()) : "Unknown";
            String archiveDate = item.getArchiveDate() == null ? "" : String.valueOf(item.getArchiveDate());
            rows.add(new BillTransactionsViewModel.Row(
                    statusDescription(item.getBillingStatus()),
                    Objects.toString(item.getSeqNum(), ""),
                    Objects.toString(item.getBillingtype(), ""),
                    initials,
                    amount,
                    Objects.toString(item.getPaymentTypeDesc(), ""),
                    currency.format(item.getAmountReceived()),
                    archiveDate));
        }
        return new BillTransactionsViewModel(true, List.copyOf(rows));
    }

    private String lookupInitials(String providerNo) {
        if (providerNo.isEmpty()) {
            return "";
        }
        Provider provider = providerDao.getProvider(providerNo);
        if (provider == null) {
            return "";
        }
        return initialOf(provider.getFirstName()) + initialOf(provider.getLastName());
    }

    private static String initialOf(String name) {
        if (name == null || name.isEmpty()) {
            return "";
        }
        return name.substring(0, 1);
    }

    private static BillHistory toBillHistory(BillingHistory bh, BillingPaymentType bpt) {
        BillHistory result = new BillHistory();
        result.setId(bh.getId());
        result.setBillingMasterNo(bh.getBillingMasterNo());
        result.setBillingStatus(bh.getStatus());
        result.setArchiveDate(bh.getCreationDate());
        result.setPractitioner_no(bh.getPractitionerNo());
        result.setBillingtype(bh.getBillingType());
        result.setSeqNum(bh.getSeqNum());
        result.setAmountText(bh.getAmount());
        result.setAmountReceived(ConversionUtils.fromDoubleString(bh.getAmountReceived()));
        result.setPaymentTypeId(bpt == null ? Objects.toString(bh.getPaymentTypeId(), "") : Objects.toString(bpt.getId(), ""));
        result.setPaymentTypeDesc(bpt == null ? "" : bpt.getPaymentType());
        return result;
    }

    private static String statusDescription(String status) {
        if (status == null) {
            return "";
        }
        return switch (status) {
            case BcBillingConstants.REJECTED -> "REJ";
            case BcBillingConstants.NOTSUBMITTED -> "NOSUB";
            case BcBillingConstants.SUBMITTED -> "SUB";
            case BcBillingConstants.SETTLED -> "SET";
            case BcBillingConstants.DELETED -> "DEL";
            case BcBillingConstants.HELD -> "HELD";
            case BcBillingConstants.DATACENTERCHANGED -> "DCC";
            case BcBillingConstants.PAIDWITHEXP -> "PWE";
            case BcBillingConstants.REFUSED -> "REF";
            case BcBillingConstants.BADDEBT -> "BAD";
            case BcBillingConstants.WCB -> "WCB";
            case BcBillingConstants.CAPITATED -> "CAP";
            case BcBillingConstants.DONOTBILL -> "DNB";
            case BcBillingConstants.BILLPATIENT -> "BP";
            case BcBillingConstants.COLLECTION -> "COL";
            case BcBillingConstants.PAIDPRIVATE -> "PRIV";
            case BcBillingConstants.ICBCUNSENT -> "UNSENT";
            default -> "";
        };
    }
}
