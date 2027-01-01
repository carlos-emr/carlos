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
 * Modifications by CARLOS Contributors, 2027: derived from billing/CA/BC/billStatus.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.adjust;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingHistoryDao;
import io.github.carlos_emr.carlos.billing.CA.BillingPatientContext;
import io.github.carlos_emr.carlos.billing.CA.BillingPatientNameLoader;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcile;
import io.github.carlos_emr.carlos.billings.ca.bc.adjust.BillStatusViewModel.BillRow;
import io.github.carlos_emr.carlos.billings.ca.bc.adjust.BillStatusViewModel.BillTypeOption;
import io.github.carlos_emr.carlos.billings.ca.bc.adjust.BillStatusViewModel.ProviderOption;
import io.github.carlos_emr.carlos.billings.ca.bc.adjust.BillStatusViewModel.RejectionLink;
import io.github.carlos_emr.carlos.commn.dao.ReportProviderDao;
import io.github.carlos_emr.carlos.commn.dao.projection.ReporterRow;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.DateUtils;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.TableSortValues;

/**
 * Assembles {@link BillStatusViewModel} for BC Bill Status ({@code billStatus.jsp}).
 *
 * @since 2027-01-01
 */
@Service
public class BillStatusViewModelAssembler {

    private static final String UNKNOWN = "Unknown";

    private final ReportProviderDao reportProviderDao;
    private final BillingPatientNameLoader patientNameLoader;
    private final SecurityInfoManager securityInfoManager;

    /**
     * Constructs the assembler with report-provider, patient-name, and privilege collaborators.
     *
     * @param reportProviderDao   ReportProviderDao provider filter list DAO
     * @param patientNameLoader   BillingPatientNameLoader patient name loader
     * @param securityInfoManager SecurityInfoManager privilege checker
     */
    public BillStatusViewModelAssembler(ReportProviderDao reportProviderDao,
                                        BillingPatientNameLoader patientNameLoader,
                                        SecurityInfoManager securityInfoManager) {
        this.reportProviderDao = reportProviderDao;
        this.patientNameLoader = patientNameLoader;
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Builds the view model for the current BC Bill Status request.
     *
     * @param request HttpServletRequest holding filter parameters
     * @param user    LoggedInInfo current signed-in user (may be null when unavailable)
     * @return BillStatusViewModel populated page view model
     */
    public BillStatusViewModel assemble(HttpServletRequest request, LoggedInInfo user) {
        // Always format dollars in Canada locale regardless of server default locale.
        NumberFormat currency = NumberFormat.getCurrencyInstance(Locale.CANADA);
        String providerView = request.getParameter("providerview") == null ? "ALL" : request.getParameter("providerview");
        String xmlVdate = request.getParameter("xml_vdate") == null ? "" : request.getParameter("xml_vdate");
        String xmlAppointmentDate = request.getParameter("xml_appointment_date") == null ? "" : request.getParameter("xml_appointment_date");
        String demographicNo = request.getParameter("demographicNo") == null ? "" : request.getParameter("demographicNo");

        boolean defaultShow = request.getParameter("submitted") == null;
        boolean showMsp = request.getParameter("showMSP") == null ? defaultShow : !defaultShow;
        boolean showWcb = request.getParameter("showWCB") == null ? defaultShow : !defaultShow;
        boolean showPriv = request.getParameter("showPRIV") == null ? defaultShow : !defaultShow;
        boolean showIcbc = request.getParameter("showICBC") == null ? defaultShow : !defaultShow;

        String readonly = request.getParameter("filterPatient");
        boolean filterPatient = "true".equals(readonly);
        String patientLastName = "";
        String patientFirstName = "";
        if (filterPatient && !demographicNo.isBlank() && user != null) {
            try {
                BillingPatientContext.Names names = patientNameLoader.names(request, demographicNo);
                patientLastName = names.last();
                patientFirstName = names.first();
            } catch (IllegalArgumentException unavailablePatient) {
                // Keep an empty filter label; never substitute a caller-supplied patient name.
            }
        }

        String rawBillTypes = request.getParameter("billTypes");
        String billTypes = rawBillTypes;
        if (filterPatient) {
            // The Master Record's Invoice List opens on all of the patient's bills, and a blank
            // status keeps All; a status picked from the radios then filters them.
            if (billTypes == null || billTypes.isBlank()) {
                billTypes = "%";
            }
        } else if (billTypes == null) {
            billTypes = MSPReconcile.REJECTED;
        }

        boolean adminAccess = user != null
                && (securityInfoManager.hasPrivilege(user, "_admin", SecurityInfoManager.READ, null)
                || securityInfoManager.hasPrivilege(user, "_admin.billing", SecurityInfoManager.READ, null));

        List<ProviderOption> providers = new ArrayList<>();
        List<ReporterRow> reporterRows = reportProviderDao.search_reportprovider("billingreport");
        if (reporterRows != null) {
            for (ReporterRow result : reporterRows) {
                providers.add(new ProviderOption(
                        result.providerNo(),
                        result.lastName(),
                        result.firstName(),
                        providerView.equals(result.providerNo())));
            }
        }

        MSPReconcile msp = new MSPReconcile();
        MSPReconcile.BillSearch search = msp.getBills(billTypes, providerView,
                request.getParameter("xml_vdate"), request.getParameter("xml_appointment_date"),
                request.getParameter("demographicNo"), !showWcb, !showMsp, !showPriv, !showIcbc);

        boolean listsUnsentClaims = false;
        for (Object billObj : search.list) {
            listsUnsentClaims |= MSPReconcile.ICBCUNSENT.equals(((MSPReconcile.Bill) billObj).reason);
        }

        Map<Integer, BillingHistoryDao.PaymentTotals> paymentTotals = msp.getPaymentHistoryTotals(search);
        Properties currentErrors = search.getCurrentErrorMessages();
        Properties currentC12 = msp.currentC12Records();

        BigDecimal total = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal paidTotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal owedTotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        boolean incompleteTotals = false;

        List<BillRow> rows = new ArrayList<>(search.list.size());
        for (Object billObj : search.list) {
            MSPReconcile.Bill bill = (MSPReconcile.Bill) billObj;
            BillingHistoryDao.PaymentTotals historyTotals = paymentTotals.getOrDefault(
                    Integer.valueOf(bill.billMasterNo), BillingHistoryDao.PaymentTotals.ZERO);

            boolean incorrectVal = false;
            BigDecimal amountValue = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            try {
                amountValue = new BigDecimal(bill.amount).setScale(2, RoundingMode.HALF_UP);
            } catch (NumberFormatException | NullPointerException badValueException) {
                incorrectVal = true;
            }
            total = total.add(amountValue);

            boolean paidIncorrectVal = false;
            BigDecimal paidValue = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            try {
                double paidAmount = msp.getAmountPaid(bill.billMasterNo, bill.billingtype, historyTotals);
                paidValue = BigDecimal.valueOf(paidAmount).setScale(2, RoundingMode.HALF_UP);
            } catch (NumberFormatException badValueException) {
                paidIncorrectVal = true;
            }
            paidTotal = paidTotal.add(paidValue);

            BigDecimal owedValue = null;
            try {
                if (!incorrectVal) {
                    owedValue = BigDecimal.valueOf(msp.getAmountOwing(bill.billMasterNo, bill.amount, bill.billingtype, historyTotals))
                            .setScale(2, RoundingMode.HALF_UP);
                    owedTotal = owedTotal.add(owedValue);
                }
            } catch (NumberFormatException badValueException) {
                // An unreadable amount remains unknown; query failures still propagate.
            }

            boolean unknownBalance = incorrectVal || paidIncorrectVal || owedValue == null;
            incompleteTotals |= unknownBalance;

            List<RejectionLink> rejectionLinks = new ArrayList<>(2);
            addRejectionLink(rejectionLinks, bill.billMasterNo, currentC12);
            addRejectionLink(rejectionLinks, bill.billMasterNo, currentErrors);

            rows.add(new BillRow(
                    StringUtils.noNull(bill.getBilling_no()),
                    StringUtils.noNull(bill.billMasterNo),
                    StringUtils.noNull(bill.getBilling_no()) + "_" + StringUtils.noNull(bill.getBillMasterNo()),
                    unknownBalance,
                    StringUtils.noNull(bill.seqNum),
                    StringUtils.noNull(bill.apptDate),
                    StringUtils.noNull(TableSortValues.dateValue(bill.apptDate)),
                    StringUtils.noNull(bill.billingtype),
                    StringUtils.noNull(bill.demoNo),
                    StringUtils.noNull(bill.demoName),
                    StringUtils.noNull(bill.providerLastName),
                    StringUtils.noNull(bill.providerFirstName),
                    msp.getStatusDesc(bill.reason),
                    StringUtils.noNull(bill.code),
                    StringUtils.noNull(bill.quantity),
                    incorrectVal ? UNKNOWN : currency.format(amountValue),
                    incorrectVal ? "" : amountValue.toPlainString(),
                    incorrectVal,
                    paidIncorrectVal ? UNKNOWN : currency.format(paidValue),
                    paidIncorrectVal ? "" : paidValue.toPlainString(),
                    paidIncorrectVal,
                    owedValue == null ? UNKNOWN : currency.format(owedValue),
                    owedValue == null ? "" : owedValue.toPlainString(),
                    owedValue == null,
                    StringUtils.noNull(bill.dx1),
                    "Pri".equals(bill.billingtype),
                    List.copyOf(rejectionLinks)));
        }

        return new BillStatusViewModel(
                DateUtils.sumDate("yyyy-M-d", "0"),
                DateUtils.sumDate("yyyy-MM-dd", "-30"),
                DateUtils.sumDate("yyyy-MM-dd", "-60"),
                DateUtils.sumDate("yyyy-MM-dd", "-90"),
                filterPatient,
                StringUtils.noNull(readonly),
                patientLastName,
                patientFirstName,
                demographicNo,
                showMsp,
                showWcb,
                showPriv,
                showIcbc,
                providerView,
                List.copyOf(providers),
                xmlVdate,
                xmlAppointmentDate,
                billTypes,
                StringUtils.noNull(rawBillTypes),
                billTypeOptions(billTypes),
                adminAccess,
                listsUnsentClaims,
                List.copyOf(rows),
                rows.size(),
                incompleteTotals,
                currency.format(total.doubleValue()),
                currency.format(paidTotal.doubleValue()),
                currency.format(owedTotal.doubleValue()));
    }

    private static void addRejectionLink(List<RejectionLink> target, String billMasterNo, Properties records) {
        if (billMasterNo != null && records != null && records.containsKey(billMasterNo)) {
            target.add(new RejectionLink(StringUtils.noNull(records.getProperty(billMasterNo)), billMasterNo));
        }
    }

    private static List<BillTypeOption> billTypeOptions(String selected) {
        return List.of(
                option(MSPReconcile.REJECTED, "Rejected", "", selected),
                option(MSPReconcile.NOTSUBMITTED, "Not Submitted", "", selected),
                option(MSPReconcile.SUBMITTED, "Submitted", "", selected),
                option(MSPReconcile.SETTLED, "Settled", "", selected),
                option(MSPReconcile.DELETED, "Deleted", "", selected),
                option(MSPReconcile.HELD, "Held", "", selected),
                option(MSPReconcile.DATACENTERCHANGED, "DCC", "Data Center Changed", selected),
                option(MSPReconcile.PAIDWITHEXP, "PwE", "Paid with Explanation", selected),
                option(MSPReconcile.BADDEBT, "Bad Debt", "", selected),
                option(MSPReconcile.REFUSED, "Refused", "", selected),
                option(MSPReconcile.CAPITATED, "Cap", "Capitated", selected),
                option(MSPReconcile.DONOTBILL, "DNBill", "Do Not Bill", selected),
                option(MSPReconcile.BILLPATIENT, "Bill Patient", "", selected),
                option(MSPReconcile.PAIDPRIVATE, "Private", "Paid Private", selected),
                option(MSPReconcile.COLLECTION, "Collection", "Transfered to Collection", selected),
                option("%", "All", "", selected),
                option("?", "Fixable Receivables", "", selected),
                option("$", "Paid Bills", "", selected));
    }

    private static BillTypeOption option(String code, String label, String title, String selected) {
        return new BillTypeOption(code, label, title, code.equals(selected));
    }
}
