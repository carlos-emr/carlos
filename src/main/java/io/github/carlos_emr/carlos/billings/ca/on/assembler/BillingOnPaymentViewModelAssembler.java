/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.math.BigDecimal;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.on.BillingPaymentLedger;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingDataLoadException;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnPaymentViewModel;
import io.github.carlos_emr.carlos.commn.dao.BillingOnItemPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPremiumDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.RaDetailDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.commn.model.BillingOnItemPayment;
import io.github.carlos_emr.carlos.commn.model.BillingONPayment;
import io.github.carlos_emr.carlos.commn.model.BillingONPremium;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.RaDetail;
import io.github.carlos_emr.carlos.util.DateUtils;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.billings.ca.on.web.BillingOnPayment2Action;

/**
 * Assembles {@link BillingOnPaymentViewModel} for {@code billingONPayment.jsp}.
 * Owns the 9 inline {@code SpringUtils.getBean} lookups the JSP used to perform
 * across its scriptlet body, exposing structured records (RA rows, premium rows,
 * 3rd-party bill rows with nested item + payment lists) instead of raw entities.
 *
 * <p>Pure read: privilege flags + DAO lookups → DTO. Instantiated by
 * {@link BillingOnPayment2Action} on each request.</p>
 *
 * <p>The assembler is intentionally large (≈300 lines) because the
 * report aggregates 5 separate result sets and computes per-row
 * derived state (alternating row colors, "first row of bill" flags,
 * outstanding balances). Keeping that off the JSP is the entire goal
 * of this round.</p>
 *
 * @since 2026-04-26
 */
@org.springframework.stereotype.Service
public class BillingOnPaymentViewModelAssembler {

    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private final SecurityInfoManager security;
    private final ProviderDao providerDao;
    private final RaDetailDao raDetailDao;
    private final BillingONCHeader1Dao bCh1Dao;
    private final BillingONPremiumDao bPremiumDao;
    private final BillingONPaymentDao bPaymentDao;
    private final BillingOnItemPaymentDao bItemPaymentDao;
    private final DemographicDao demographicDao;

    public BillingOnPaymentViewModelAssembler(ProviderDao providerDao,
                                  RaDetailDao raDetailDao,
                                  BillingONCHeader1Dao bCh1Dao,
                                  BillingONPremiumDao bPremiumDao,
                                  BillingONPaymentDao bPaymentDao,
                                  BillingOnItemPaymentDao bItemPaymentDao,
                                  DemographicDao demographicDao, SecurityInfoManager security) {
        this.security = security;
        this.providerDao = providerDao;
        this.raDetailDao = raDetailDao;
        this.bCh1Dao = bCh1Dao;
        this.bPremiumDao = bPremiumDao;
        this.bPaymentDao = bPaymentDao;
        this.bItemPaymentDao = bItemPaymentDao;
        this.demographicDao = demographicDao;
    }

    /**
     * Build the payment-report view model for the given request.
     *
     * @param request in-flight request (provides locale + filter params)
     * @param loggedInInfo logged-in provider context (contains provider ID)
     * @param isThisProviderOnly true when {@code _admin.invoices} grants
     *                           but {@code _admin}/{@code _admin.billing} don't
     *                           — restricts the dropdown to just the user
     * @param isTeamBillingOnly true when {@code _team_billing_only} grants
     *                          — restricts to billable providers on the team
     * @return populated view model. {@link BillingOnPaymentViewModel#isReportRendered()}
     *         is false when the form has no provider selected yet, in which
     *         case all three reports stay empty.
     * @throws SecurityException when {@code isThisProviderOnly} is set but
     *         the logged-in provider has no OHIP number — the JSP-era code
     *         redirected to {@code /noRights.html}; tests/callers must
     *         translate this exception as needed
     */
    public BillingOnPaymentViewModel assemble(HttpServletRequest request,
                                              LoggedInInfo loggedInInfo,
                                              boolean isThisProviderOnly,
                                              boolean isTeamBillingOnly) {
        String curProviderNo = loggedInInfo == null ? null : loggedInInfo.getLoggedInProviderNo();
        if (curProviderNo == null || curProviderNo.isBlank()) throw new SecurityException("Missing provider");
        Locale locale = request.getLocale();
        Calendar cal = Calendar.getInstance();
        String today = DateUtils.formatDate(cal, locale);

        String startDateStr = request.getParameter("startDateText");
        if (startDateStr == null || startDateStr.isEmpty()) {
            cal.add(Calendar.MONTH, -1);
            startDateStr = DateUtils.formatDate(cal, locale);
        }
        String endDateStr = request.getParameter("endDateText");
        if (endDateStr == null || endDateStr.isEmpty()) {
            endDateStr = today;
        }

        String errorMsg = "";
        Date startDate = null;
        Date endDate = null;
        boolean dateParseFailed = false;
        try {
            startDate = DateUtils.parseDate(startDateStr, locale);
        } catch (ParseException e) {
            dateParseFailed = true;
            MiscUtils.getLogger().warn("Invalid billing payment start date [{}]",
                    LogSafe.sanitize(startDateStr), e);
            errorMsg = LocaleUtils.getMessage(locale, "oscar.billing.paymentReceived.errorOnDate");
        }
        try {
            endDate = DateUtils.parseDate(endDateStr, locale);
        } catch (ParseException e) {
            dateParseFailed = true;
            MiscUtils.getLogger().warn("Invalid billing payment end date [{}]",
                    LogSafe.sanitize(endDateStr), e);
            errorMsg = LocaleUtils.getMessage(locale, "oscar.billing.paymentReceived.errorOnDate");
        }
        if (!dateParseFailed && DateUtils.calculateDayDifference(startDate, endDate) < 0) {
            errorMsg = LocaleUtils.getMessage(locale, "oscar.billing.paymentReceived.errorEndDateGreater");
        }

        Provider currentProvider = providerDao.getProvider(curProviderNo);
        List<Provider> pList = resolveProviderDropdown(currentProvider, isThisProviderOnly, isTeamBillingOnly);

        var providerScope = ReportCohortAccessResolver.withSecurityManager(security)
                .resolveAllowedProviderNos(loggedInInfo);
        if (providerScope.isPresent()) {
            pList = pList.stream().filter(provider -> providerScope.get().contains(provider.getProviderNo())).toList();
        }
        List<BillingOnPaymentViewModel.ProviderEntry> providerOptions = new ArrayList<>();
        for (Provider p : pList) {
            providerOptions.add(new BillingOnPaymentViewModel.ProviderEntry(
                    nullToEmpty(p.getProviderNo()),
                    nullToEmpty(p.getLastName()) + ", " + nullToEmpty(p.getFirstName())));
        }

        // Reformat dates back through the same formatter so the rendered
        // input value comes from the parsed Date (not raw user input). When
        // parse failed, fall back to the raw strings so the form still
        // round-trips what the user typed.
        String startDateRender = startDate == null ? startDateStr : DateUtils.formatDate(startDate, locale);
        String endDateRender = endDate == null ? endDateStr : DateUtils.formatDate(endDate, locale);

        String providerNo = request.getParameter("providerList");
        BillingOnPaymentViewModel.Builder b = BillingOnPaymentViewModel.builder()
                .providerOptions(providerOptions)
                .allProvidersOption(!isTeamBillingOnly && !isThisProviderOnly && pList.size() > 1)
                .selectedProviderNo(providerNo)
                .startDateStr(startDateRender)
                .endDateStr(endDateRender)
                .today(today)
                .errorMsg(errorMsg)
                .isThisProviderOnly(isThisProviderOnly);

        if (!errorMsg.isEmpty() || providerNo == null) {
            return b.reportRendered(false).build();
        }

        if (providerNo.isBlank() && (isThisProviderOnly || isTeamBillingOnly || providerScope.isPresent())) {
            throw new SecurityException("Select an authorized provider");
        }
        b.reportRendered(true);

        // RA pulls "the last month" relative to endDate (not the raw filter).
        Calendar raStart = Calendar.getInstance();
        Calendar raEnd = Calendar.getInstance();
        raStart.setTime(endDate);
        raEnd.setTime(endDate);
        raStart.set(Calendar.DATE, raStart.getActualMinimum(Calendar.DATE));
        raEnd.set(Calendar.DATE, raEnd.getActualMaximum(Calendar.DATE));

        List<RaDetail> raList;
        List<BillingONCHeader1> ptList;
        List<BillingONPremium> premiumList;
        if (providerNo.isEmpty()) {
            raList = raDetailDao.getRaDetailByDate(raStart.getTime(), raEnd.getTime(), locale);
            ptList = bCh1Dao.get3rdPartyInvoiceByDate(startDate, endDate, locale);
            premiumList = bPremiumDao.getActiveRAPremiumsByPayDate(startDate, endDate, locale);
        } else {
            Provider p = pList.stream().filter(candidate -> providerNo.equals(candidate.getProviderNo()))
                    .findFirst().orElseThrow(() -> new SecurityException("Provider outside invoice scope"));
            raList = raDetailDao.getRaDetailByDate(p, raStart.getTime(), raEnd.getTime(), locale);
            ptList = bCh1Dao.get3rdPartyInvoiceByProvider(p, startDate, endDate, locale);
            premiumList = bPremiumDao.getActiveRAPremiumsByProvider(p, startDate, endDate, locale);
        }

        if (ptList != null) ptList = visibleInvoices(ptList, providerNo, loggedInInfo);
        buildRaReport(b, raList, providerNo, loggedInInfo);
        boolean premiumPartial = buildPremiumReport(b, premiumList, locale);
        boolean thirdPartyPartial = buildThirdPartyReport(b, ptList, startDate, endDate, locale);
        b.paymentsPartial(premiumPartial || thirdPartyPartial);

        BigDecimal raPaidTotal = new BigDecimal(b.build().getRaPaidTotal());
        BigDecimal threePaid = new BigDecimal(b.build().getThirdPartyPaidTotal());
        BigDecimal threeRefund = new BigDecimal(b.build().getThirdPartyRefundedTotal());
        BigDecimal premiumTotal = new BigDecimal(b.build().getPremiumTotal());
        BigDecimal finalAmt = raPaidTotal.add(threePaid).subtract(threeRefund).add(premiumTotal);
        b.finalTotal(finalAmt.toPlainString());

        return b.build();
    }

    private List<Provider> resolveProviderDropdown(Provider currentProvider,
                                                   boolean isThisProviderOnly,
                                                   boolean isTeamBillingOnly) {
        if (isThisProviderOnly) {
            // _admin.invoices grants access to *only* the user's own
            // invoices. The pre-refactor JSP redirected to /noRights.html
            // when the logged-in provider had no OHIP number — preserved
            // here as an exception so the action layer can translate.
            if (currentProvider == null
                    || currentProvider.getOhipNo() == null
                    || currentProvider.getOhipNo().isEmpty()) {
                throw new SecurityException("Provider has no OHIP number; cannot view invoices");
            }
            List<Provider> only = new ArrayList<>();
            only.add(currentProvider);
            return only;
        }
        if (isTeamBillingOnly) {
            if (currentProvider == null) throw new SecurityException("Missing team provider");
            return providerDao.getBillableProvidersOnTeam(currentProvider);
        }
        return providerDao.getBillableProviders();
    }

    // Scope invoices before looking up line items and names or computing totals.
    private List<BillingONCHeader1> visibleInvoices(List<BillingONCHeader1> invoices, String providerNo,
                                                    LoggedInInfo actor) {
        var sites = ReportCohortAccessResolver.withSecurityManager(security).resolveAllowedSiteNames(actor);
        var scoped = invoices.stream()
                .filter(header -> sites.isEmpty() || (header.getClinic() != null && sites.get().contains(header.getClinic())))
                .filter(header -> providerNo.isEmpty() || providerNo.equals(header.getProviderNo()))
                .toList();
        var allowed = PatientRecordAccess.unlockedPatients(security, actor,
                scoped.stream().map(BillingONCHeader1::getDemographicNo).toList());
        return scoped.stream().filter(header -> allowed.contains(header.getDemographicNo())).toList();
    }

    private void buildRaReport(BillingOnPaymentViewModel.Builder b,
                               List<RaDetail> raList,
                               String providerNo, LoggedInInfo loggedInInfo) {
        BigDecimal feeTotal = ZERO;
        BigDecimal claimTotal = ZERO;
        BigDecimal paidTotal = ZERO;
        BigDecimal adjTotal = ZERO;
        int numItems = 0;

        List<BillingOnPaymentViewModel.RaReportRow> rows = new ArrayList<>();
        if (raList == null) {
            b.raRows(rows).raItemCount(0)
                    .raFeeTotal(feeTotal.toPlainString())
                    .raClaimTotal(claimTotal.toPlainString())
                    .raPaidTotal(paidTotal.toPlainString())
                    .raAdjTotal(adjTotal.toPlainString());
            return;
        }

        String rowColor = "myWhite";
        int curBillingNo = 0;
        BillingONItem prevItem = null;

        List<Integer> billingNos = raList.stream()
                .map(RaDetail::getBillingNo)
                .filter(billingNo -> billingNo != null)
                .distinct()
                .toList();
        var headers = visibleInvoices(bCh1Dao.getInvoicesByIds(billingNos), providerNo, loggedInInfo);
        Map<Integer, BillingONCHeader1> headersByBillingNo = headers.stream()
                .collect(Collectors.toMap(BillingONCHeader1::getId, header -> header, (left, right) -> left));
        Map<String, BillingONItem> itemsByInvoiceAndService = new HashMap<>();
        var visibleNos = billingNos.stream().filter(headersByBillingNo::containsKey).toList();
        for (BillingONItem item : bCh1Dao.findItemsByInvoiceNos(visibleNos)) {
            String key = invoiceServiceKey(item.getCh1Id(), item.getServiceCode());
            itemsByInvoiceAndService.putIfAbsent(key, item);
        }
        Set<Integer> demographicNos = headersByBillingNo.values().stream()
                .map(BillingONCHeader1::getDemographicNo)
                .filter(demoNo -> demoNo != null)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Map<Integer, Demographic> demographicsByNo = demographicNos.isEmpty()
                ? Map.of()
                : demographicDao.getDemographics(new ArrayList<>(demographicNos)).stream()
                        .collect(Collectors.toMap(Demographic::getDemographicNo, demographic -> demographic, (left, right) -> left));

        for (RaDetail rad : raList) {
            BillingONCHeader1 bCh1 = headersByBillingNo.get(rad.getBillingNo());
            if (bCh1 == null) {
                continue;
            }
            numItems++;

            int lastBillingNo = curBillingNo;
            curBillingNo = rad.getBillingNo();

            String serviceCode = rad.getServiceCode();
            BillingONItem bItem = itemsByInvoiceAndService.get(invoiceServiceKey(bCh1.getId(), serviceCode));

            String dxCode = "";
            String claimAmtStr = rad.getAmountClaim();
            String bItemFee = "D";
            if (bItem != null) {
                dxCode = nullToEmpty(bItem.getDx());
                if (bItem.isActive()) {
                    bItemFee = nullToEmpty(bItem.getFee());
                }
                if (bItem.equals(prevItem)) {
                    serviceCode = "";
                    dxCode = "";
                    bItemFee = "";
                }
            }
            prevItem = bItem;

            Integer demoNo = bCh1.getDemographicNo();
            Demographic d = demoNo == null ? null : demographicsByNo.get(demoNo);
            String demographicName = "";
            String billStatus = "";
            String serviceDate = "";
            boolean firstRowForBill = false;

            if (lastBillingNo != curBillingNo) {
                firstRowForBill = true;
                serviceDate = nullToEmpty(rad.getServiceDate());
                demographicName = d == null ? "" : d.getFormattedName();
                billStatus = nullToEmpty(bCh1.getStatus());
                rowColor = "myWhite".equals(rowColor) ? "myPurple" : "myWhite";
            }

            BigDecimal feeAmt = ZERO;
            if (!bItemFee.isEmpty() && !"D".equals(bItemFee)) {
                feeAmt = new BigDecimal(bItemFee);
            }
            BigDecimal claimAmt = parseMoneyOrZeroForBlank(claimAmtStr, "RA claim amount", rad.getBillingNo());
            BigDecimal paidAmt = parseMoneyOrZeroForBlank(rad.getAmountPay(), "RA payment amount", rad.getBillingNo());
            BigDecimal adjAmt = claimAmt.subtract(paidAmt);

            feeTotal = feeTotal.add(feeAmt);
            claimTotal = claimTotal.add(claimAmt);
            paidTotal = paidTotal.add(paidAmt);
            adjTotal = adjTotal.add(adjAmt);

            // Highlight rows where claimed != paid, OR a deleted bill still
            // has a non-zero paid amount (the "ghost-payment" warning case).
            if (feeAmt.compareTo(paidAmt) != 0
                    || (BillingONCHeader1.DELETED.equals(billStatus)
                        && paidAmt.compareTo(ZERO) != 0)) {
                rowColor = "myPink";
            }

            rows.add(new BillingOnPaymentViewModel.RaReportRow(
                    String.valueOf(curBillingNo), billStatus, serviceDate,
                    demoNo == null ? "" : demoNo.toString(), demographicName,
                    dxCode, serviceCode, nullToEmpty(rad.getServiceCount()),
                    bItemFee, claimAmtStr, paidAmt.toPlainString(), adjAmt.toPlainString(),
                    nullToEmpty(rad.getBillType()), nullToEmpty(rad.getClaimNo()),
                    nullToEmpty(rad.getErrorCode()),
                    firstRowForBill, rowColor));
        }

        b.raRows(rows).raItemCount(numItems)
                .raFeeTotal(feeTotal.toPlainString())
                .raClaimTotal(claimTotal.toPlainString())
                .raPaidTotal(paidTotal.toPlainString())
                .raAdjTotal(adjTotal.toPlainString());
    }

    private static BigDecimal parseMoneyOrZeroForBlank(String value, String field, Integer billingNo) {
        // Legacy RA extracts leave optional monetary columns blank instead of
        // emitting 0.00; keep that display contract, but surface any non-blank
        // malformed token as a data-load error with billing context.
        if (value == null || value.isBlank()) {
            return ZERO;
        }
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException e) {
            throw new BillingDataLoadException(
                    "Malformed " + field,
                    e,
                    BillingDataLoadException.Phase.DAO_QUERY,
                    Map.of("billingNo", String.valueOf(billingNo), "field", field));
        }
    }

    private boolean buildPremiumReport(BillingOnPaymentViewModel.Builder b,
                                       List<BillingONPremium> premiumList,
                                       Locale locale) {
        BigDecimal totalPremiums = ZERO;
        int numItems = 0;
        boolean paymentsPartial = false;
        List<BillingOnPaymentViewModel.PremiumRow> rows = new ArrayList<>();

        if (premiumList == null) {
            b.premiumRows(rows).premiumItemCount(0).premiumTotal(totalPremiums.toPlainString());
            return false;
        }

        String rowColor = "myWhite";
        for (BillingONPremium bPremium : premiumList) {
            numItems++;
            rowColor = "myWhite".equals(rowColor) ? "myPurple" : "myWhite";

            // Read-side default — neither nullToEmpty nor isEmpty() can
            // throw, so the legacy NumberFormatException catch here was
            // dead code (the actual NFE risk is on the BigDecimal.add call
            // below, which is already guarded).
            String amountPaid = nullToEmpty(bPremium.getAmountPay());
            if (amountPaid.isEmpty()) {
                amountPaid = "0.00";
            }

            String providerName = "";
            String premProviderNo = bPremium.getProviderNo();
            if (premProviderNo != null) {
                Provider p = providerDao.getProvider(premProviderNo);
                if (p != null) {
                    providerName = p.getFormattedName();
                }
            }
            String payDateStr = DateUtils.formatDate(bPremium.getPayDate(), locale);

            rows.add(new BillingOnPaymentViewModel.PremiumRow(
                    providerName, payDateStr, amountPaid, rowColor));
            try {
                totalPremiums = totalPremiums.add(new BigDecimal(amountPaid));
            } catch (NumberFormatException e) {
                paymentsPartial = true;
                MiscUtils.getLogger().warn("Premium Amount Paid not a number on tally", e);
            }
        }
        b.premiumRows(rows).premiumItemCount(numItems).premiumTotal(totalPremiums.toPlainString());
        return paymentsPartial;
    }

    private boolean buildThirdPartyReport(BillingOnPaymentViewModel.Builder b,
                                          List<BillingONCHeader1> ptList,
                                          Date startDate, Date endDate,
                                          Locale locale) {
        BigDecimal total3rdPaid = ZERO;
        BigDecimal total3rdRefunded = ZERO;
        BigDecimal total3rdBilled = ZERO;
        int num3rdItems = 0;
        boolean paymentsPartial = false;
        List<BillingOnPaymentViewModel.ThirdPartyBillRow> rows = new ArrayList<>();

        if (ptList == null) {
            b.thirdPartyRows(rows).thirdPartyItemCount(0)
                    .thirdPartyBilledTotal(total3rdBilled.toPlainString())
                    .thirdPartyPaidTotal(total3rdPaid.toPlainString())
                    .thirdPartyRefundedTotal(total3rdRefunded.toPlainString());
            return false;
        }

        List<Integer> billingNos = ptList.stream()
                .map(BillingONCHeader1::getId)
                .filter(id -> id != null)
                .distinct()
                .toList();
        Map<Integer, List<BillingONPayment>> paymentsByBillingNo =
                bPaymentDao.find3rdPartyPayRecordsByBills(billingNos, startDate, endDate).stream()
                        .collect(Collectors.groupingBy(BillingONPayment::getBillingNo));
        Map<Integer, List<BillingONItem>> activeItemsByBillingNo =
                bCh1Dao.findActiveItemsByInvoiceNos(billingNos).stream()
                        .collect(Collectors.groupingBy(BillingONItem::getCh1Id));
        // An item's paid and refunded columns show only what the window's payments put on it, so
        // an earlier payment on the same item is not reported again.
        Set<Integer> windowPaymentIds = paymentsByBillingNo.values().stream()
                .flatMap(List::stream)
                .map(BillingONPayment::getId)
                .collect(Collectors.toSet());
        Map<String, List<BillingOnItemPayment>> itemPaymentsByInvoiceAndItem =
                bItemPaymentDao.findByBillingNos(billingNos).stream()
                        .filter(payment -> windowPaymentIds.contains(payment.getBillingOnPaymentId()))
                        .collect(Collectors.groupingBy(payment ->
                                invoiceItemKey(payment.getCh1Id(), payment.getBillingOnItemId())));
        Set<Integer> demographicNos = ptList.stream()
                .map(BillingONCHeader1::getDemographicNo)
                .filter(demoNo -> demoNo != null)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Map<Integer, Demographic> demographicsByNo = demographicNos.isEmpty()
                ? Map.of()
                : demographicDao.getDemographics(new ArrayList<>(demographicNos)).stream()
                        .collect(Collectors.toMap(Demographic::getDemographicNo, demographic -> demographic, (left, right) -> left));

        Map<Integer, BillingPaymentLedger> fullLedgers = fullLedgers(ptList, paymentsByBillingNo);

        String rowColor = "myWhite";
        for (BillingONCHeader1 bCh1 : ptList) {
            BillingPaymentLedger fullLedger = fullLedgers.get(bCh1.getId());
            if (fullLedger == null) {
                // No payment in the window: the row would be skipped as having no activity.
                continue;
            }
            List<BillingPaymentLedger.Entry> bPayList = paymentsInWindow(bCh1,
                    paymentsByBillingNo.getOrDefault(bCh1.getId(), List.of()), fullLedger);
            BigDecimal totalPaid = bPayList.stream().map(BillingPaymentLedger.Entry::paid).reduce(ZERO, BigDecimal::add);
            BigDecimal totalRefunded = bPayList.stream().map(BillingPaymentLedger.Entry::refund).reduce(ZERO, BigDecimal::add);

            // Skip bills with no payment activity in the date window — same
            // gate the legacy JSP applied before incrementing num3rdItems.
            if (totalPaid.compareTo(ZERO) == 0 && totalRefunded.compareTo(ZERO) == 0) {
                continue;
            }
            num3rdItems++;
            rowColor = "myWhite".equals(rowColor) ? "myPurple" : "myWhite";

            String billingDateStr = DateUtils.formatDate(bCh1.getBillingDate(), locale);
            Integer demoNo = bCh1.getDemographicNo();
            Demographic d = demoNo == null ? null : demographicsByNo.get(demoNo);
            String demographicName = d == null ? "" : d.getFormattedName();
            String billingNo = String.valueOf(bCh1.getId());

            // Per-item rows: each BillingONItem becomes one item row, with
            // its own payment/refund totals from the per-item payment table.
            BigDecimal totalBilled = ZERO;
            List<BillingOnPaymentViewModel.ThirdPartyItemRow> itemRows = new ArrayList<>();
            for (BillingONItem bItem : activeItemsByBillingNo.getOrDefault(bCh1.getId(), List.of())) {
                String amtBilled = nullToEmpty(bItem.getFee());
                try {
                    if (!amtBilled.isEmpty()) {
                        totalBilled = totalBilled.add(new BigDecimal(amtBilled));
                    }
                } catch (NumberFormatException e) {
                    paymentsPartial = true;
                    MiscUtils.getLogger().warn("BillItem fee is not a valid amount: {}", amtBilled, e);
                }

                List<BillingOnItemPayment> bItemPayList =
                        itemPaymentsByInvoiceAndItem.getOrDefault(invoiceItemKey(bCh1.getId(), bItem.getId()), List.of());
                BigDecimal amtPaid = BillingOnItemPaymentDao.calculateItemPaymentTotal(bItemPayList);
                BigDecimal amtRefund = BillingOnItemPaymentDao.calculateItemRefundTotal(bItemPayList);

                itemRows.add(new BillingOnPaymentViewModel.ThirdPartyItemRow(
                        nullToEmpty(bItem.getDx()),
                        nullToEmpty(bItem.getServiceCode()),
                        nullToEmpty(bItem.getServiceCount()),
                        amtBilled,
                        amtPaid.toPlainString(),
                        amtRefund.toPlainString()));
            }

            // Per-payment rows: only payments with non-zero pay or refund
            // get rendered, matching the legacy JSP's filter.
            List<BillingOnPaymentViewModel.ThirdPartyPaymentRow> paymentRows = new ArrayList<>();
            for (BillingPaymentLedger.Entry entry : bPayList) {
                BillingONPayment bPay = entry.payment();
                BigDecimal payAmt = entry.paid();
                BigDecimal refundAmt = entry.refund();
                if (payAmt.compareTo(ZERO) == 0 && refundAmt.compareTo(ZERO) == 0) {
                    continue;
                }
                paymentRows.add(new BillingOnPaymentViewModel.ThirdPartyPaymentRow(
                        payAmt.toPlainString(),
                        refundAmt.toPlainString(),
                        DateUtils.formatDate(bPay.getPaymentDate(), locale)));
                total3rdPaid = total3rdPaid.add(payAmt);
                total3rdRefunded = total3rdRefunded.add(refundAmt);
            }

            // Outstanding balance only renders for non-HCP/RMB/WCB and
            // non-DELETED bills — same gate the legacy JSP applied.
            String payProgram = nullToEmpty(bCh1.getPayProgram());
            String status = nullToEmpty(bCh1.getStatus());
            boolean hasOutstanding = !"HCP".equals(payProgram)
                    && !"WCB".equals(payProgram)
                    && !"RMB".equals(payProgram)
                    && !BillingONCHeader1.DELETED.equals(status);
            String outstandingAmt = "";
            boolean outstandingBold = false;
            if (hasOutstanding) {
                // Bill-wide, not limited to the window: every payment, refund, discount and credit.
                BigDecimal outstanding = fullLedger.balance(totalBilled);
                outstandingAmt = outstanding.toPlainString();
                outstandingBold = outstanding.compareTo(ZERO) != 0;
            }

            total3rdBilled = total3rdBilled.add(totalBilled);

            rows.add(new BillingOnPaymentViewModel.ThirdPartyBillRow(
                    billingNo, billingDateStr,
                    demoNo == null ? "" : demoNo.toString(), demographicName,
                    rowColor,
                    itemRows, totalBilled.toPlainString(),
                    paymentRows,
                    hasOutstanding, outstandingAmt, outstandingBold));
        }

        b.thirdPartyRows(rows).thirdPartyItemCount(num3rdItems)
                .thirdPartyBilledTotal(total3rdBilled.toPlainString())
                .thirdPartyPaidTotal(total3rdPaid.toPlainString())
                .thirdPartyRefundedTotal(total3rdRefunded.toPlainString());
        return paymentsPartial;
    }

    private static String nullToEmpty(String s) { return s == null ? "" : s; }

    private static String invoiceServiceKey(Integer invoiceNo, String serviceCode) {
        return String.valueOf(invoiceNo) + "\u0001" + String.valueOf(serviceCode);
    }

    private static String invoiceItemKey(Integer invoiceNo, Integer itemId) {
        return String.valueOf(invoiceNo) + "\u0001" + String.valueOf(itemId);
    }

    /**
     * The ledger of every invoice with at least one payment in the window, read in one query.
     * The ledger holds all of the invoice's payments, so the window's amounts (a payment OSCAR
     * 19's correction page recorded keeps its amount on a linked ext row, and the ledger needs
     * every payment to check it) and the bill-wide outstanding balance come from one rule.
     */
    private Map<Integer, BillingPaymentLedger> fullLedgers(List<BillingONCHeader1> invoices,
                                                           Map<Integer, List<BillingONPayment>> paymentsByBillingNo) {
        Map<Integer, BillingONCHeader1> needFullLedger = new LinkedHashMap<>();
        for (BillingONCHeader1 invoice : invoices) {
            Integer id = invoice.getId();
            if (id != null && !paymentsByBillingNo.getOrDefault(id, List.of()).isEmpty()) {
                needFullLedger.putIfAbsent(id, invoice);
            }
        }
        if (needFullLedger.isEmpty()) {
            return Map.of();
        }
        Map<Integer, List<BillingONPayment>> allPayments =
                bPaymentDao.find3rdPartyPaymentsByBillingNosWithExtItems(new ArrayList<>(needFullLedger.keySet()))
                        .stream()
                        .collect(Collectors.groupingBy(BillingONPayment::getBillingNo));
        Map<Integer, BillingPaymentLedger> ledgers = new HashMap<>();
        needFullLedger.forEach((id, invoice) ->
                ledgers.put(id, BillingPaymentLedger.of(invoice, allPayments.getOrDefault(id, List.of()))));
        return ledgers;
    }

    /** The amounts of an invoice's payments in the report window, read from its full ledger. */
    private static List<BillingPaymentLedger.Entry> paymentsInWindow(BillingONCHeader1 bCh1,
                                                                     List<BillingONPayment> inWindow,
                                                                     BillingPaymentLedger fullLedger) {
        List<BillingPaymentLedger.Entry> entries = new ArrayList<>(inWindow.size());
        for (BillingONPayment row : inWindow) {
            BillingPaymentLedger.Entry entry = fullLedger.entry(row.getId());
            // A window row the full read lacks (deleted between the two queries) counts alone.
            entries.add(entry != null ? entry : BillingPaymentLedger.of(bCh1, List.of(row)).entries().get(0));
        }
        return entries;
    }
}
