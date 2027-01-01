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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026: derived from billReceipt.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.StringTokenizer;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingHistoryDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BcBillingConstants;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BillingHistory;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillViewModel;
import io.github.carlos_emr.carlos.billings.ca.bc.privateBilling.BcPayeeAndClinicDisplayResolver;
import io.github.carlos_emr.carlos.commn.ISO36612;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.demographic.data.DemographicData;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.UtilMisc;

/**
 * Assembles {@link BcBillReceiptViewModel} from a loaded {@link BcBillViewModel} without
 * scriptlets or {@code SpringUtils.getBean} lookups.
 *
 * @since 2027-01-01
 */
@Service
public class BcBillReceiptViewModelAssembler {

    private final BillingHistoryDao billingHistoryDao;
    private final ClinicDAO clinicDao;
    private final BcPayeeAndClinicDisplayResolver payeeAndClinicResolver;

    /**
     * Constructs the assembler with its persistence and display resolver collaborators.
     *
     * @param billingHistoryDao      BillingHistoryDao used to read payments, refunds, and adjustments
     * @param clinicDao              ClinicDAO used to load clinic header and contact details
     * @param payeeAndClinicResolver BcPayeeAndClinicDisplayResolver for payee clinic display blocks
     */
    public BcBillReceiptViewModelAssembler(
            BillingHistoryDao billingHistoryDao,
            ClinicDAO clinicDao,
            BcPayeeAndClinicDisplayResolver payeeAndClinicResolver) {
        this.billingHistoryDao = Objects.requireNonNull(billingHistoryDao);
        this.clinicDao = Objects.requireNonNull(clinicDao);
        this.payeeAndClinicResolver = Objects.requireNonNull(payeeAndClinicResolver);
    }

    /**
     * Builds the receipt view model for the given stored BC bill.
     *
     * @param bill BcBillViewModel loaded for this request
     * @return BcBillReceiptViewModel with formatted currency, clinic block, and history rows
     */
    @Transactional(readOnly = true)
    public BcBillReceiptViewModel assemble(BcBillViewModel bill) {
        Clinic clinic = clinicDao.getClinic();
        ClinicDataSnapshot clinicSnapshot = new ClinicDataSnapshot(clinic);
        String clinicPhone = firstDelimitedValue(
                clinic == null ? null : clinic.getClinicDelimPhone(),
                clinic == null ? null : clinic.getClinicPhone());
        String clinicFax = firstDelimitedValue(
                clinic == null ? null : clinic.getClinicDelimFax(),
                clinic == null ? null : clinic.getClinicFax());

        String providerNo = bill.invoice() == null ? null : bill.invoice().getProviderNo();
        boolean showClinicInfo = payeeAndClinicResolver.shouldDisplayClinicInfo(providerNo);
        BcPayeeAndClinicDisplayResolver.ClinicDisplayBlock clinicBlock = showClinicInfo
                ? payeeAndClinicResolver.resolveClinicDisplay(clinicSnapshot)
                : null;

        double totalPayments = 0;
        double totalRefunds = 0;
        double totalAdjustments = 0;
        boolean hasAdjustments = false;

        List<BcBillReceiptViewModel.ReceiptLine> receiptLines = new ArrayList<>();
        List<BcBillViewModel.Line> billLines = bill.lines() == null ? List.of() : bill.lines();
        for (BcBillViewModel.Line line : billLines) {
            List<BcBillReceiptViewModel.ReceiptTransaction> transactions = new ArrayList<>();
            List<Object[]> historyRows = billingHistoryDao.findByBillingMasterNo(line.claim());
            if (historyRows != null) {
                for (Object[] row : historyRows) {
                    if (row == null || row.length == 0 || !(row[0] instanceof BillingHistory bh)) {
                        continue;
                    }
                    BillingPaymentType bpt = row.length > 1 && row[1] instanceof BillingPaymentType pt ? pt : null;
                    double amtReceived = ConversionUtils.fromDoubleString(bh.getAmountReceived());
                    if (amtReceived == 0) {
                        continue;
                    }
                    String paymentTypeId = bpt == null
                            ? Objects.toString(bh.getPaymentTypeId(), "")
                            : Objects.toString(bpt.getId(), "");
                    String paymentTypeDesc = bpt == null ? "" : Objects.toString(bpt.getPaymentType(), "");
                    // An internal adjustment changes what is owed, like Bill Status counts it, without being paid.
                    boolean adjustment = BcBillingConstants.PAYTYPE_IA.equals(paymentTypeId);
                    String label = "";
                    if (adjustment) {
                        hasAdjustments = true;
                        totalAdjustments += amtReceived;
                    } else if (amtReceived < 0) {
                        label = "Refund";
                        totalRefunds += amtReceived;
                    } else {
                        label = "Payment";
                        totalPayments += amtReceived;
                    }
                    transactions.add(new BcBillReceiptViewModel.ReceiptTransaction(
                            adjustment,
                            label,
                            paymentTypeDesc,
                            Objects.toString(bh.getCreationDate(), ""),
                            formatCanada(amtReceived * -1.0)));
                }
            }
            receiptLines.add(new BcBillReceiptViewModel.ReceiptLine(
                    line.claim(),
                    line.invoice(),
                    Objects.toString(line.description(), ""),
                    Objects.toString(line.serviceCode(), ""),
                    line.units(),
                    formatCanada(line.price()),
                    formatCanada(line.amount()),
                    transactions));
        }

        double total = bill.total();
        double balance = UtilMisc.toCurrencyDouble(total - totalPayments - totalRefunds - totalAdjustments);
        Demographic demo = bill.patient();
        String formattedDate = new SimpleDateFormat("MMM d, yyyy 'at' h:mm aaa", Locale.ENGLISH).format(new Date());

        return new BcBillReceiptViewModel(
                formattedDate,
                clinicSnapshot.getClinicName(),
                Objects.toString(clinicSnapshot.getClinicAddress(), ""),
                Objects.toString(clinicSnapshot.getClinicCity(), ""),
                Objects.toString(clinicSnapshot.getClinicProvince(), ""),
                Objects.toString(clinicSnapshot.getClinicPostal(), ""),
                Objects.toString(clinicPhone, ""),
                Objects.toString(clinicFax, ""),
                demo == null ? "" : Objects.toString(demo.getAddress(), ""),
                demo == null ? "" : Objects.toString(demo.getCity(), ""),
                demo == null ? "" : Objects.toString(ISO36612.forAddress(demo.getProvince()), ""),
                demo == null ? "" : Objects.toString(demo.getPostal(), ""),
                demo == null ? "" : Objects.toString(demo.getSex(), ""),
                demo == null ? "" : Objects.toString(DemographicData.getDob(demo, "-"), ""),
                receiptLines,
                formatCanada(total),
                formatCanada(total),
                formatCanada(totalPayments),
                formatCanada(totalRefunds),
                formatCanada(totalAdjustments),
                hasAdjustments,
                formatCanada(balance),
                hasAdjustments ? 7 : 6,
                showClinicInfo && clinicBlock != null,
                clinicBlock != null && clinicBlock.custom(),
                clinicBlock == null ? "" : Objects.toString(clinicBlock.customText(), ""),
                clinicBlock == null ? "" : Objects.toString(clinicBlock.clinicName(), ""),
                clinicBlock == null ? "" : Objects.toString(clinicBlock.addressLine(), ""),
                clinicBlock == null ? "" : Objects.toString(clinicBlock.phone(), ""),
                clinicBlock == null ? "" : Objects.toString(clinicBlock.fax(), ""),
                bill.claim() == null ? "" : String.valueOf(bill.claim().getBillingmasterNo()));
    }

    private static String firstDelimitedValue(String delimited, String fallback) {
        if (delimited != null) {
            StringTokenizer tokenizer = new StringTokenizer(delimited, "|");
            if (tokenizer.hasMoreTokens()) {
                return tokenizer.nextToken();
            }
        }
        return fallback;
    }

    private static String formatCanada(double amount) {
        return NumberFormat.getCurrencyInstance(Locale.CANADA).format(amount).replace('$', ' ');
    }
}
