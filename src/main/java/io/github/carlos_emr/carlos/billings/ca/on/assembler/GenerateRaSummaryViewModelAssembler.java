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

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.on.BillingMoney;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingRaReportService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.GenerateRaSummaryViewModel;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.RaDetailDao;
import io.github.carlos_emr.carlos.commn.dao.RaHeaderDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.RaDetail;
import io.github.carlos_emr.carlos.commn.model.RaHeader;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Shared assembler for {@code genRASummary.jsp} and
 * {@code genRASummaryDetail.jsp}, the OHIP RA payment-summary reports.
 * Both JSPs render the same data shape (RA detail rows classified by
 * Hospital / Local-clinic / Other, with cumulative totals); the only
 * differences in the legacy code were cosmetic. This assembler owns
 * the DAO lookups for RA headers, RA details, providers, and Ontario
 * billing claims.
 *
 * <p>The controller has the computed totals stored after this assembler has built
 * the read-only model.</p>
 *
 * @since 2026-04-26
 */
@org.springframework.stereotype.Service
public class GenerateRaSummaryViewModelAssembler {

    private final RaHeaderDao raHeaderDao;
    private final RaDetailDao raDetailDao;
    private final ProviderDao providerDao;
    private final BillingONCHeader1Dao billingONCHeader1Dao;

    public GenerateRaSummaryViewModelAssembler(RaHeaderDao raHeaderDao,
                              RaDetailDao raDetailDao,
                              ProviderDao providerDao,
                              BillingONCHeader1Dao billingONCHeader1Dao) {
        this.raHeaderDao = raHeaderDao;
        this.raDetailDao = raDetailDao;
        this.providerDao = providerDao;
        this.billingONCHeader1Dao = billingONCHeader1Dao;
    }

    /**
     * Build the RA summary view model.
     *
     * @param request in-flight request — provides {@code rano}, {@code proNo}
     *                (provider OHIP number filter, may be empty/"all")
     * @return populated view model. Returns an empty stub when the RA header
     *         is missing or marked deleted.
     */
    public GenerateRaSummaryViewModel assemble(HttpServletRequest request, LoggedInInfo loggedInInfo) {
        String raNoStr = request.getParameter("rano");
        Integer raNo = parseInt(raNoStr);

        GenerateRaSummaryViewModel.Builder b = GenerateRaSummaryViewModel.builder().raNo(nullToEmpty(raNoStr));
        if (raNo == null) {
            if (raNoStr != null && !raNoStr.trim().isEmpty()) {
                MiscUtils.getLogger().warn("GenerateRaSummary: invalid RA number [{}]", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                        LogSafe.sanitize(raNoStr));
                b.raFileIncomplete(true)
                        .raFileWarning("Invalid RA number; no RA summary file was loaded.");
            }
            return b.build();
        }

        RaHeader rh = raHeaderDao.find(raNo);
        if (rh == null || "D".equals(rh.getStatus())) {
            return b.build();
        }

        // Selected provider OHIP from the dropdown — empty / "all" means show everyone.
        String proNo = request.getParameter("proNo");
        String filterPattern;
        if (proNo == null || proNo.isEmpty() || "all".equals(proNo)) {
            filterPattern = "%";
        } else {
            filterPattern = proNo + "%";
        }
        b.selectedProviderOhipNo(nullToEmpty(proNo));

        b.providerOptions(loadProviderOptions(raNo, proNo));

        // Provider-name lookup keyed on both ohipNo and "no_<providerNo>".
        // Mirrors the legacy `propProvierName` Properties bag used to render
        // demographic-doctor names alongside the bill row.
        Properties providerNames = buildProviderNameLookup();

        Totals totals = new Totals();
        List<GenerateRaSummaryViewModel.ReportRow> rows = new ArrayList<>();
        for (RaDetail rad : raDetailDao.search_rasummary_dt(raNo, filterPattern)) {
            rows.add(buildRow(rad, providerNames, totals));
        }

        BigDecimal localTotal = totals.clinic.add(totals.localHospital);
        b.rows(rows)
                .invoicedTotal(totals.invoiced.toPlainString())
                .paidTotal(totals.paid.toPlainString())
                .clinicPayTotal(totals.clinic.toPlainString())
                .hospitalPayTotal(totals.hospital.toPlainString())
                .obTotal(totals.ob.toPlainString())
                .raHeaderLocalTotal(localTotal.toPlainString())
                .otherPayTotal(totals.other.toPlainString())
                .coTotal(totals.colposcopy.toPlainString());

        return b.build();
    }

    private List<GenerateRaSummaryViewModel.ProviderOption> loadProviderOptions(Integer raNo, String selected) {
        List<GenerateRaSummaryViewModel.ProviderOption> options = new ArrayList<>();
        for (Object[] res : raDetailDao.search_raprovider(raNo)) {
            RaDetail rad = (RaDetail) res[0];
            Provider prov = (Provider) res[1];
            String ohipNo = nullToEmpty(rad.getProviderOhipNo());
            String displayName = nullToEmpty(prov.getLastName()) + "," + nullToEmpty(prov.getFirstName());
            boolean isSelected = ohipNo != null && !ohipNo.isEmpty() && ohipNo.equals(selected);
            options.add(new GenerateRaSummaryViewModel.ProviderOption(ohipNo, displayName, isSelected));
        }
        return options;
    }

    private Properties buildProviderNameLookup() {
        Properties out = new Properties();
        for (Provider p : providerDao.getActiveProviders()) {
            if (p.getOhipNo() == null || p.getOhipNo().isEmpty()) {
                continue;
            }
            String name = nullToEmpty(p.getLastName()) + "," + nullToEmpty(p.getFirstName());
            out.setProperty("no_" + p.getProviderNo(), name);
            out.setProperty(p.getOhipNo(), name);
        }
        return out;
    }

    private GenerateRaSummaryViewModel.ReportRow buildRow(RaDetail rad,
                                                     Properties providerNames,
                                                     Totals totals) {
        String account = String.valueOf(rad.getBillingNo());
        String demoHin = nullToEmpty(rad.getHin());
        // The stored HR4 field includes a two-character version after its
        // twelve-character number; legacy imports may contain only the number.
        if (demoHin.length() > 12) demoHin = demoHin.substring(0, 12);
        demoHin = demoHin.trim();
        String demoName = "";
        String demoDocName = "";
        String location = "";
        String localServiceDate = "";
        BillingONCHeader1 claim = billingONCHeader1Dao.findWithItems(parseIntOrZero(account));
        if (claim != null) {
            demoName = nullToEmpty(claim.getDemographicName());
            String billHin = claim.getHin();
            if (billHin == null || !billHin.startsWith(demoHin)) {
                demoHin = "";
                demoName = "";
            }
            location = nullToEmpty(claim.getVisitType());
            localServiceDate = ConversionUtils.toDateString(claim.getBillingDate()).replaceAll("-*", "");
            demoDocName = providerNames.getProperty("no_" + claim.getProviderNo(), "");
        }

        String providerOhipNo = nullToEmpty(rad.getProviderOhipNo());
        String serviceCode = nullToEmpty(rad.getServiceCode());
        String serviceDate = nullToEmpty(rad.getServiceDate());
        String invoicedAmount = nullToEmpty(rad.getAmountClaim());
        String paidAmount = nullToEmpty(rad.getAmountPay());
        String errorCode = nullToEmpty(rad.getErrorCode());
        if (errorCode.isEmpty()) {
            errorCode = "**";
        }

        BigDecimal invoiced = BillingMoney.parseOptionalNonNegativeAmount(invoicedAmount, "invoicedAmount");
        // Strict on paid because totals.paid feeds RA-header persistence
        // (<xml_total> in RaHeader.content). amountOrZero would silently
        // zero-coalesce a malformed paid amount; the persisted reconciliation
        // would then drift below the source records. The strict variant
        // throws NumberFormatException on a malformed value, so the request
        // fails before the controller calls the persister.
        // Signed: an HR5 recovery carries a negative paid amount (spec: Amount
        // Paid Sign), and OSCAR 19 summed it; rejecting it made the whole RA
        // summary page fail and skipped the totals persister. Still strict on a
        // malformed value (throws), so the persisted reconciliation cannot drift.
        BigDecimal paid = paidAmount == null || paidAmount.trim().isEmpty()
                ? BillingMoney.zeroAmount() : BillingMoney.amount(paidAmount);
        totals.invoiced = totals.invoiced.add(invoiced);
        totals.paid = totals.paid.add(paid);

        boolean linkedClaim = rad.getBillingNo() > 0;
        boolean isOb = linkedClaim && BillingRaReportService.OB_CODES.contains(serviceCode);
        // CO is computed for parity with the legacy code but not exposed
        // in the rendered view; the legacy template never showed a CO column.
        boolean isCo = linkedClaim && BillingRaReportService.COLPOSCOPY_CODES.contains(serviceCode);
        if (isCo) {
            totals.colposcopy = totals.colposcopy.add(paid);
        }
        String obAmount = isOb ? paidAmount : "N/A";
        if (isOb) {
            totals.ob = totals.ob.add(paid);
        }

        GenerateRaSummaryViewModel.Category category;
        if ("02".equals(location)) {
            category = GenerateRaSummaryViewModel.Category.HOSPITAL;
            totals.hospital = totals.hospital.add(paid);
            if (demoHin.length() > 1 && serviceDate.equals(localServiceDate)) {
                totals.localHospital = totals.localHospital.add(paid);
            }
        } else if ("00".equals(location) && wasBilledLocal(claim, localServiceDate, providerOhipNo, serviceDate, serviceCode)) {
            category = GenerateRaSummaryViewModel.Category.LOCAL_CLINIC;
            totals.clinic = totals.clinic.add(paid);
        } else {
            category = GenerateRaSummaryViewModel.Category.OTHER;
            totals.other = totals.other.add(paid);
        }

        return new GenerateRaSummaryViewModel.ReportRow(
                account, demoDocName, demoName, demoHin, serviceDate,
                serviceCode, invoicedAmount, paidAmount, obAmount, errorCode, category);
    }

    private boolean wasBilledLocal(BillingONCHeader1 claim, String localServiceDate,
                                   String providerOhipNo, String serviceDate, String serviceCode) {
        if (claim == null || UtilDateUtilities.getDateFromString(serviceDate, "yyyyMMdd") == null) {
            return false;
        }
        if (!serviceDate.equals(localServiceDate) || !providerOhipNo.equals(claim.getProviderOhipNo())) {
            return false;
        }
        List<BillingONItem> items = claim.getBillingItems();
        if (items == null) {
            return false;
        }
        return items.stream().anyMatch(item ->
                item != null && !BillingONItem.DELETED.equals(item.getStatus()) && serviceCode.equals(item.getServiceCode()));
    }

    private static Integer parseInt(String s) {
        if (s == null) return null;
        try { return Integer.valueOf(s); } catch (NumberFormatException e) { return null; }
    }

    private static int parseIntOrZero(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException | NullPointerException e) {
            MiscUtils.getLogger().warn("GenerateRaSummary: invalid integer [{}]; using 0", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(s), e);
            return 0;
        }
    }

    private static String nullToEmpty(String s) { return s == null ? "" : s; }

    /** Per-category accumulators used while iterating RaDetail rows. */
    private static class Totals {
        BigDecimal invoiced = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal paid = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal clinic = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal hospital = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal localHospital = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal other = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal ob = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal colposcopy = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    }
}
