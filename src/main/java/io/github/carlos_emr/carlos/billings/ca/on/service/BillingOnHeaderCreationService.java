/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billing.CA.dao.GstControlDao;
import io.github.carlos_emr.carlos.billing.CA.model.GstControl;
import io.github.carlos_emr.carlos.billings.ca.on.BillingMoney;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingOnConstants;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingDemographicSummary;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingPercLimitDao;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingPercLimit;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.utility.LogSafe;

/**
 * Builds and persists Ontario billing claim headers ({@link BillingONCHeader1})
 * for one or more demographics. Owns the cross-DAO orchestration that used to
 * sit on {@code BillingONCHeader1DaoImpl} (provider lookup, demographic
 * lookup, service-code resolution, GST percent application) so the DAO can
 * stay a pure data-access component.
 *
 * <p>Persistence still flows through {@link BillingONCHeader1Dao#persist} —
 * this service only orchestrates; it does not bypass the entity manager.</p>
 *
 * @since 2026-04-27
 */
@Service
@Transactional
public class BillingOnHeaderCreationService {

    private final BillingONCHeader1Dao headerDao;
    private final ProviderDao providerDao;
    private final DemographicDao demographicDao;
    private final BillingServiceDao billingServiceDao;
    private final GstControlDao gstControlDao;
    private final BillingPercLimitDao billingPercLimitDao;

    public BillingOnHeaderCreationService(BillingONCHeader1Dao headerDao,
                                          ProviderDao providerDao,
                                          DemographicDao demographicDao,
                                          BillingServiceDao billingServiceDao,
                                          GstControlDao gstControlDao,
                                          BillingPercLimitDao billingPercLimitDao) {
        this.headerDao = headerDao;
        this.providerDao = providerDao;
        this.demographicDao = demographicDao;
        this.billingServiceDao = billingServiceDao;
        this.gstControlDao = gstControlDao;
        this.billingPercLimitDao = billingPercLimitDao;
    }

    /** Create a single-line bill (no dx). Returns the dollar total as a string. */
    public String createBill(String provider, Integer demographic, String code,
                             String clinicRefCode, Date serviceDate, String curUser) {
        return createBillInternal(provider, demographic, List.of(code), List.of(),
                clinicRefCode, serviceDate, curUser);
    }

    /** Create a single-line bill with a dx. Returns the dollar total as a string. */
    public String createBill(String provider, Integer demographic, String code, String dxCode,
                             String clinicRefCode, Date serviceDate, String curUser) {
        return createBillInternal(provider, demographic, List.of(code), List.of(dxCode),
                clinicRefCode, serviceDate, curUser);
    }

    /**
     * Batch create — same provider + service codes + dx codes applied to every
     * supplied demographic. Returns the per-claim dollar total (the same value
     * for every demographic, since the codes/dx/date are shared).
     */
    public String createBills(String provider, List<String> demographicNos,
                              List<String> codes, List<String> dxcodes,
                              String clinicRefCode, Date serviceDate, String curUser) {
        Provider prov = providerDao.getProvider(provider);
        CarlosProperties properties = CarlosProperties.getInstance();
        List<Integer> parsedDemographicNos = demographicNos.stream()
                .map(Integer::parseInt)
                .toList();
        for (Integer demographicNo : parsedDemographicNos) {
            requireBillableDemographic(demographicNo);
        }
        BatchBillAmounts amounts = calcAmounts(codes, serviceDate);
        String total = amounts.total().toString();

        for (Integer demographic : parsedDemographicNos) {
            BillingONCHeader1 header1 = assembleHeader1(
                    prov, demographic, clinicRefCode, serviceDate,
                    total, curUser, properties);
            addItems(header1, codes, dxcodes, serviceDate, amounts.lineFees());
            headerDao.persist(header1);
        }
        return total;
    }

    /**
     * Tells whether a demographic can be billed, before a batch starts writing any claim headers.
     *
     * <p>This asks and does not throw: a {@code BillingValidationException} thrown through this service's
     * transactional proxy marks the caller's shared transaction rollback-only even when the caller catches
     * it, and the caller's commit then fails with an unexpected rollback.
     *
     * @param demographicNo the patient number; may be null
     * @return false when the number is null or no such patient record exists
     */
    public boolean isBillableDemographic(Integer demographicNo) {
        return demographicNo != null && demographicDao.getDemographicById(demographicNo) != null;
    }

    private String createBillInternal(String provider, Integer demographic,
                                      List<String> codes, List<String> dxCodes,
                                      String clinicRefCode, Date serviceDate, String curUser) {
        Provider prov = providerDao.getProvider(provider);
        CarlosProperties properties = CarlosProperties.getInstance();
        BatchBillAmounts amounts = calcAmounts(codes, serviceDate);
        String total = amounts.total().toString();

        BillingONCHeader1 header1 = assembleHeader1(
                prov, demographic, clinicRefCode, serviceDate, total, curUser, properties);
        addItems(header1, codes, dxCodes, serviceDate, amounts.lineFees());
        headerDao.persist(header1);
        return total;
    }

    private BillingONCHeader1 assembleHeader1(Provider prov, Integer demographic, String clinicRefCode,
                                              Date serviceDate, String total, String curUser,
                                              CarlosProperties properties) {
        Demographic demo = requireBillableDemographic(demographic);
        // The bill-entry page stores yyyyMMdd, "1"/"2", and a two-letter province; so must a batch bill.
        BillingDemographicSummary summary = BillingDemographicSummary.fromDemographic(demo);

        BillingONCHeader1 header1 = new BillingONCHeader1();
        header1.setTranscId(BillingOnConstants.CLAIMHEADER1_TRANSACTIONIDENTIFIER);
        header1.setRecId(BillingOnConstants.CLAIMHEADER1_REORDIDENTIFICATION);
        header1.setHeaderId(0);
        header1.setHin(demo.getHin());
        header1.setVer(demo.getVer());
        header1.setDob(summary.dob());
        header1.setPayProgram("ON".equals(summary.hcType()) ? "HCP" : "RMB");
        header1.setPayee(BillingOnConstants.CLAIMHEADER1_PAYEE);
        header1.setRefNum("");
        header1.setFaciltyNum(clinicRefCode);
        header1.setRefLabNum("");
        header1.setManReview("");
        header1.setLocation(properties.getProperty("clinic_no", ""));
        header1.setDemographicNo(demographic);
        header1.setProviderNo(prov.getProviderNo());
        header1.setAppointmentNo(0);
        header1.setDemographicName(demo.getLastName() + "," + demo.getFirstName());
        header1.setSex(demo.getSex() != null && demo.getSex().startsWith("F") ? "2" : "1");
        header1.setProvince(summary.hcType());
        header1.setBillingDate(serviceDate);
        header1.setBillingTime(serviceDate);
        header1.setPaid(new BigDecimal("0.00"));
        header1.setStatusStrict("O");
        header1.setComment("");
        header1.setVisitType("00");
        header1.setProviderOhipNo(prov.getOhipNo());
        header1.setProviderRmaNo(prov.getRmaNo());
        header1.setApptProviderNo("");
        header1.setAsstProviderNo("");
        header1.setCreator(curUser);
        header1.setTotal(io.github.carlos_emr.carlos.billings.ca.on.BillingMoney
                .parseNonNegativeAmount(total, "total"));
        return header1;
    }

    private Demographic requireBillableDemographic(Integer demographicNo) {
        if (demographicNo == null) {
            throw new BillingValidationException("Cannot create batch bill: demographicNo is missing");
        }
        Demographic demo = demographicDao.getDemographicById(demographicNo);
        if (demo == null) {
            throw new BillingValidationException(
                    "Cannot create batch bill: demographic not found for demographicNo=" + demographicNo);
        }
        return demo;
    }

    private void addItems(BillingONCHeader1 h1, List<String> codes, List<String> dxcodes, Date serviceDate,
                          List<BigDecimal> lineFees) {
        for (int i = 0; i < codes.size(); i++) {
            String code = codes.get(i);
            BillingONItem item = new BillingONItem();
            item.setTranscId(BillingOnConstants.ITEM_TRANSACTIONIDENTIFIER);
            item.setRecId(BillingOnConstants.ITEM_REORDIDENTIFICATION);
            item.setServiceCode(code);

            item.setFee(lineFees.get(i).setScale(2, RoundingMode.HALF_UP).toPlainString());
            item.setServiceCount("1");
            item.setServiceDate(serviceDate);
            item.setStatusStrict("O");

            // Up to 3 dx codes spread across dx / dx1 / dx2; remaining slots blank.
            item.setDx(dxcodes.size() >= 1 ? dxcodes.get(0) : "");
            item.setDx1(dxcodes.size() >= 2 ? dxcodes.get(1) : "");
            item.setDx2(dxcodes.size() >= 3 ? dxcodes.get(2) : "");

            h1.addBillingItem(item);
        }
    }

    /**
     * Calculates the per-code fees and dollar total for a list of service codes on a given date,
     * applying the GST percent (when the code is GST-flagged) and any
     * percentage-based codes, each clamped to the code's {@link BillingPercLimit}
     * in effect on the service date.
     *
     * <p>Until issue #5307 the clamp read {@code BillingService.getBillingPercLimit()}, a
     * mapping that joined limits to the fee row's numeric id instead of its code, so a
     * configured limit was never applied here. The limit is now loaded by code and
     * service date, the rule {@code BillingOnClaimLoader} uses for the interactive bill.</p>
     */
    private BatchBillAmounts calcAmounts(List<String> codes, Date serviceDate) {
        GstControl gstControl = gstControlDao.find(Integer.valueOf(1));
        BigDecimal total = BigDecimal.ZERO;
        // One fee per code, in code order, so each stored item fee is what the total counted for it.
        List<BigDecimal> lineFees = new ArrayList<>(codes.size());
        List<BillingService> percentCodes = new ArrayList<>();
        List<Integer> percentLineIndexes = new ArrayList<>();

        for (String code : codes) {
            BillingService bs = requireBillingService(code, serviceDate);

            if (bs.getPercentage() != null && !bs.getPercentage().isEmpty()) {
                percentCodes.add(bs);
                percentLineIndexes.add(lineFees.size());
                lineFees.add(BillingMoney.zeroAmount());
                continue;
            }

            BigDecimal value = BillingMoney.amount(cleanMoney(bs.getValue()));
            BigDecimal lineFee = value;
            if (bs.getGstFlag()) {
                BigDecimal gst = gstControl.getGstPercent()
                        .divide(new BigDecimal("100"), 8, RoundingMode.HALF_UP)
                        .multiply(value);
                lineFee = value.add(gst.setScale(2, RoundingMode.HALF_UP));
            }
            lineFees.add(lineFee);
            total = total.add(lineFee);
        }

        BigDecimal percBase = total;
        for (int p = 0; p < percentCodes.size(); p++) {
            BillingService percentcode = percentCodes.get(p);
            BigDecimal percent = BillingMoney.amount(percentcode.getPercentage());
            BigDecimal percentCalc = percBase.multiply(percent).setScale(2, RoundingMode.HALF_UP);
            String code = percentcode.getServiceCode();
            BillingPercLimit limit = percLimitInEffect(code, serviceDate);
            if (limit != null) {
                BigDecimal max = limitAmount(limit.getMax(), "maximum", code);
                BigDecimal min = limitAmount(limit.getMin(), "minimum", code);
                if (min.compareTo(max) > 0) {
                    // Clamping to an inverted range would bill the minimum, above the configured maximum.
                    throw new BillingValidationException("Cannot create batch bill: the percentage limit for service code="
                            + LogSafe.sanitizeForDisplay(code) + " has a minimum above its maximum");
                }
                percentCalc = percentCalc.min(max).max(min);
            }
            lineFees.set(percentLineIndexes.get(p), percentCalc);
            total = total.add(percentCalc);
        }
        return new BatchBillAmounts(lineFees, total);
    }

    /**
     * The fee of each requested code, in request order, and their total. The item fees stored on a
     * claim therefore sum to the claim's total, GST and percentage lines included.
     */
    private record BatchBillAmounts(List<BigDecimal> lineFees, BigDecimal total) {
    }

    /**
     * The code's percentage limit with the latest effective date on or before the service
     * date, or {@code null} when none is configured. Two rows on that date should not
     * exist (ServiceCodePersister updates the row for a date in place); if they do, the
     * most recently added one wins so the total does not depend on row order.
     */
    private BillingPercLimit percLimitInEffect(String serviceCode, Date serviceDate) {
        return billingPercLimitDao.findByServiceCodeAndLatestDate(serviceCode, serviceDate).stream()
                .max(Comparator.comparing(BillingPercLimit::getId))
                .orElse(null);
    }

    /**
     * Parses one bound of a configured percentage limit.
     *
     * @throws BillingValidationException naming the code when the bound is blank, not a number,
     *         or negative
     */
    private static BigDecimal limitAmount(String raw, String bound, String serviceCode) {
        BigDecimal amount;
        try {
            amount = BillingMoney.amount(raw);
        } catch (BillingValidationException | NumberFormatException e) {
            // A configured limit that is not an amount must stop the batch, not be skipped:
            // skipping it would bill the percentage code unclamped.
            throw new BillingValidationException("Cannot create batch bill: the " + bound
                    + " percentage limit for service code=" + LogSafe.sanitizeForDisplay(serviceCode)
                    + " is not an amount", e);
        }
        if (amount.signum() < 0) {
            // A negative bound would silently lower the claim, or make the total negative.
            throw new BillingValidationException("Cannot create batch bill: the " + bound
                    + " percentage limit for service code=" + LogSafe.sanitizeForDisplay(serviceCode)
                    + " is negative");
        }
        return amount;
    }

    private static String cleanMoney(String raw) {
        return raw == null || raw.trim().isEmpty() ? "0.00" : raw.trim();
    }

    private BillingService requireBillingService(String code, Date serviceDate) {
        BillingService billingService = billingServiceDao.findLatestFee(code, "ON", serviceDate);
        if (billingService == null) {
            throw new BillingValidationException(
                    "Cannot create batch bill: service code not found for code="
                            + LogSafe.sanitizeForDisplay(code));
        }
        // Match the interactive submission's exclusive termination date. Only the latest
        // effective fee is eligible, even if an older row still has an open-ended date.
        Date termination = billingService.getTerminationDate();
        // FeeScheduleImportService.storedTermination also treats a legacy null as open-ended.
        if (termination != null && !termination.after(serviceDate)) {
            throw new BillingValidationException("Cannot create batch bill: service code not active on service date for code="
                    + LogSafe.sanitizeForDisplay(code));
        }
        return billingService;
    }
}
