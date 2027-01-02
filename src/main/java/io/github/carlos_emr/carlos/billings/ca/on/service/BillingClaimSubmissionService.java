/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.ArrayList;
import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.billing.CA.BillingPatientNameLoader;
import io.github.carlos_emr.carlos.billings.ca.on.BillingDates;
import io.github.carlos_emr.carlos.billings.ca.on.BillingMoney;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingClaimHeaderDto;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingOnConstants;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingServiceLine;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingClaimItemDto;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingReviewServiceParam;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
/**
 * Orchestrates the save side of OHIP claim entry: turns a request payload into
 * a {@code BillingONCHeader1} + {@code BillingONItem} graph, persists it via
 * {@link BillingOnClaimPersister}, optionally creates a private-bill
 * {@code BillingONExt} payment record, and updates the source appointment's
 * billing status. {@link #addBillingRecord(BillingClaimSubmission)} is the typed entry point
 * and returns {@link SaveResult} so the caller can distinguish "saved with id"
 * from "rejected".
 *
 * <p>This service does not check rights: it trusts the controller to have done so.
 *
 * @since 2006-12-24
 */
@org.springframework.stereotype.Service
@org.springframework.transaction.annotation.Transactional
public class BillingClaimSubmissionService {

    private static final String SERVICE_DATE_PARAMETER = "service_date";
    private static final String BILL_TYPE_PARAMETER = "xml_billtype";
    private static final String HEALTH_CARD_TYPE_PARAMETER = "hc_type";
    private static final String LOCATION_PARAMETER = "xml_location";
    private static final String VISIT_DATE_PARAMETER = "xml_vdate";
    private static final String SLI_CODE_PARAMETER = "xml_slicode";
    private static final String PATIENT_PARAMETER = "demographic_no";
    private static final String PROVIDER_PARAMETER = "xml_provider";
    private static final String START_TIME_PARAMETER = "start_time";
    private static final String COMMENT_PARAMETER = "comment";
    private static final String VISIT_TYPE_PARAMETER = "xml_visittype";
    private static final String REFUND_PARAMETER = "refund";

    private static final String PAYMENT_METHOD_PARAMETER = "payMethod";
    private static final String DISCOUNT_PARAMETER = "discount";
    private static final String TOTAL_PAYMENT_PARAMETER = "total_payment";
    private static final String TOTAL_DISCOUNT_PARAMETER = "total_discount";
    private static final String TOTAL_PARAMETER = "total";

    private static final Logger _logger = MiscUtils.getLogger();
    private final BillingOnClaimPersister claimPersister;
    private final BillingOnLookupService lookupService;
    private final BillingServiceDao billingServiceDao;
    private final BillingPatientNameLoader patientNames;

    BillingClaimSubmissionService(BillingOnClaimPersister claimPersister, BillingOnLookupService lookupService,
                                  BillingServiceDao billingServiceDao, BillingPatientNameLoader patientNames) {
        this.claimPersister = claimPersister;
        this.lookupService = lookupService;
        this.billingServiceDao = billingServiceDao;
        this.patientNames = patientNames;
    }

    public record SaveResult(boolean saved, int billingId) {}

    /** What is paid of a bill when it is saved from the review page. */
    public enum Payment {
        /** The amounts that the user has typed. */
        AS_ENTERED,
        /** The whole third-party bill after its discounts; the amounts come from its items. */
        IN_FULL
    }

    /**
     * Typed wrapper around the {@code [BillingClaimHeaderDto, List<BillingClaimItemDto>]}
     * 2-tuple this service has historically passed around as {@code ArrayList}. Defends
     * the invariants the loose tuple did not: non-null header, defensively-copied items.
     *
     * <p>The legacy {@code ArrayList}-shaped methods remain on this service for
     * back-compat with existing callers; new code should construct a
     * {@code BillingClaimSubmission} directly via
     * {@link #getSubmission(HttpServletRequest, Payment)} and call the
     * record-typed overloads.</p>
     */
    public record BillingClaimSubmission(BillingClaimHeaderDto header,
                                         List<BillingClaimItemDto> items) {
        public BillingClaimSubmission {
            java.util.Objects.requireNonNull(header, "header");
            items = items == null ? List.of() : List.copyOf(items);
        }

        /** Convert to the legacy ArrayList shape consumed by the deeper persister. */
        @SuppressWarnings({"rawtypes", "unchecked"})
        public ArrayList toLegacyArrayList() {
            ArrayList legacy = new ArrayList();
            legacy.add(header);
            legacy.add(new ArrayList<>(items));
            return legacy;
        }

        /** Lift the legacy ArrayList shape into the typed record. */
        @SuppressWarnings({"rawtypes", "unchecked"})
        public static BillingClaimSubmission fromLegacy(ArrayList claimEnvelope) {
            return new BillingClaimSubmission(
                    (BillingClaimHeaderDto) claimEnvelope.get(0),
                    claimEnvelope.size() > 1 ? (List<BillingClaimItemDto>) claimEnvelope.get(1) : List.of());
        }
    }

    /** Typed-record alternative to {@link #getBillingClaimObj}; preferred for new code. */
    public BillingClaimSubmission getSubmission(HttpServletRequest requestData, Payment payment) {
        return BillingClaimSubmission.fromLegacy(getBillingClaimObj(requestData, payment));
    }

    /** Typed-record alternative to {@link #getBillingClaimHospObj}; preferred for new code. */
    public BillingClaimSubmission getHospitalSubmission(HttpServletRequest requestData,
                                                        String serviceDate,
                                                        String total,
                                                        List<BillingServiceLine> lines) {
        return BillingClaimSubmission.fromLegacy(
                getBillingClaimHospObj(requestData, serviceDate, total, lines));
    }

    /**
     * Persists one typed claim header and its item rows.
     */
    public SaveResult addBillingRecord(BillingClaimSubmission submission) {
        return addABillingRecord(submission.toLegacyArrayList());
    }

    /**
     * Persists one claim header and its item rows.
     *
     * @param val legacy envelope containing {@link BillingClaimHeaderDto} at
     *            index 0 and a {@code List<BillingClaimItemDto>} at index 1
     * @return save status and generated billing id
     */
    @SuppressWarnings("rawtypes")
    SaveResult addABillingRecord(ArrayList val) {
        BillingClaimHeaderDto claim1Obj = (BillingClaimHeaderDto) val.get(0);
        // Review-page validation can be bypassed by a stale or crafted final save request.
        // Recheck private codes before any header, item or payment is written.
        BillingClaimSubmission submission = BillingClaimSubmission.fromLegacy(val);
        validatePrivateCodes(submission);
        validateMinistryServiceCounts(submission);
        int billingNo = claimPersister.addOneClaimHeaderRecord(claim1Obj);
        if (billingNo == 0) {
            _logger.error("addABillingRecord failed: claim header persist returned billingNo=0");
            return new SaveResult(false, 0);
        }
        // Downstream transaction/ext writers still read the generated id back
        // out of the legacy envelope, so the header object at index 0 must be
        // replaced before any later save step runs.
        claim1Obj = claim1Obj.withId(Integer.toString(billingNo));
        val.set(0, claim1Obj);
        if (val.size() > 1) {
            claimPersister.addItemRecord((List) val.get(1), billingNo);
            return new SaveResult(true, billingNo);
        }

        throw new BillingValidationException(
                "No billing item envelope for billing # " + billingNo);
    }

    static final String MINISTRY_UNIT_SAVE_REJECTED =
            "Save rejected: service units for OHIP, WCB and bonus claims must be a whole number from 1 to 99. Return to edit the bill.";

    /** Backstop for a stale or crafted final save: Ministry claims never carry a bad unit count. */
    private void validateMinistryServiceCounts(BillingClaimSubmission submission) {
        String program = submission.header().payProgram();
        if (program == null || !program.matches("HCP|RMB|WCB")) {
            return;
        }
        for (BillingClaimItemDto item : submission.items()) {
            if (!BillingReviewServiceParam.isMinistryServiceCount(item.serviceNumber())) {
                throw new BillingValidationException(MINISTRY_UNIT_SAVE_REJECTED);
            }
        }
    }

    private void validatePrivateCodes(BillingClaimSubmission submission) {
        for (BillingClaimItemDto item : submission.items()) {
            String code = item.serviceCode();
            if (code == null || !code.trim().startsWith("_")) {
                continue;
            }
            String program = submission.header().payProgram();
            if (program == null || !program.matches(BillingOnConstants.BILLINGMATCHSTRING_3RDPARTY)) {
                throw new BillingValidationException("Save rejected: private service codes require a private billing program.");
            }
            String serviceDate = normalizeRequiredDateParam(item.serviceDate(), SERVICE_DATE_PARAMETER);
            if (billingServiceDao.findBillingCodesByCodeAndTerminationDate(
                    code.trim(), java.sql.Date.valueOf(serviceDate)).isEmpty()) {
                throw new BillingValidationException("Save rejected: a private service code is not active on the service date. Return to edit the bill.");
            }
        }
    }

    /**
     * Persists the third-party/private-bill extension row for an existing
     * billing record using request parameters as the source.
     */
    public boolean addPrivateBillExtRecord(HttpServletRequest requestData, int billingId) {
        boolean ret = false;
        Map<String, String> val = getPrivateBillExtObj(requestData);
        ret = claimPersister.add3rdBillExt(val, billingId);
        if (!ret) {
            _logger.error("addPrivateBillExtRecord failed for billingId={} using request-derived third-party extension data",
                    billingId);
        }

        return ret;
    }

    /**
     * Persists the third-party/private-bill extension row and updates the
     * claim envelope with private billing values required by downstream
     * callers.
     */
    boolean addPrivateBillExtRecord(HttpServletRequest requestData, ArrayList claimEnvelope, int billingId,
                                    Payment payment) {
        boolean ret = false;

        Map<String, String> val = getPrivateBillExtObj(requestData);
        if (payment == Payment.IN_FULL) {
            BillingClaimSubmission submission = BillingClaimSubmission.fromLegacy(claimEnvelope);
            BigDecimal discount = submission.items().stream()
                    .map(item -> BillingMoney.parseNonNegativeAmount(item.discount(), DISCOUNT_PARAMETER))
                    .reduce(BillingMoney.zeroAmount(), BigDecimal::add);
            // Use the same derived amounts as the header/items, not the review's
            // hidden totals (which may still be zero when Settle & Print is clicked).
            val.put(TOTAL_PAYMENT_PARAMETER, submission.header().paid());
            val.put(TOTAL_DISCOUNT_PARAMETER, BillingMoney.format(discount));
            val.put(TOTAL_PARAMETER, submission.header().total());
        }
        ret = claimPersister.add3rdBillExt(val, billingId, claimEnvelope);
        if (!ret) {
            _logger.error("addPrivateBillExtRecord failed for billingId={} while updating claim envelope",
                    billingId);
        }

        return ret;
    }


    /** Creates the OHIP invoice transaction row for a saved claim envelope. */
    @SuppressWarnings("unchecked")
    void addOhipInvoiceTrans(ArrayList claimEnvelope) {
        claimPersister.addCreateOhipInvoiceTrans((BillingClaimHeaderDto) claimEnvelope.get(0), (List<BillingClaimItemDto>) claimEnvelope.get(1));
    }

    /**
     * Record-typed atomic save of header, items, third-party/OHIP transaction,
     * and payee extension data. Preferred for new callers because it defends
     * the header/items envelope invariants before delegating to the legacy
     * envelope overload.
     */
    public SaveResult saveBillingWithExtAndPayee(BillingClaimSubmission submission,
                                                 HttpServletRequest requestData,
                                                 String xmlBillType,
                                                 String payeeValue,
                                                 Payment payment) {
        return saveBillingWithExtAndPayee(submission.toLegacyArrayList(),
                requestData, xmlBillType, payeeValue, payment);
    }

    /**
     * Atomic save of header, items, third-party/OHIP transaction, and payee ext.
     * All four writes run inside one Spring transaction; any throw rolls
     * the entire save back, preventing orphan {@code billing_on_cheader1}
     * rows with missing payee keys.
     *
     * @param claimEnvelope      header + items pre-built via {@link #getBillingClaimObj}
     * @param requestData live request — needed by the third-party-ext path
     * @param xmlBillType raw {@code xml_billtype} param; selects 3rd-party vs OHIP path
     * @param payeeValue  user-entered payee name (may be empty)
     * @param payment     what the third-party record says about the payment
     * @return SaveResult mirroring {@link #addABillingRecord}'s contract
     * @throws BillingValidationException if any sub-write fails — entire tx rolls back
     */
    @SuppressWarnings("rawtypes")
    SaveResult saveBillingWithExtAndPayee(ArrayList claimEnvelope,
                                          HttpServletRequest requestData,
                                          String xmlBillType,
                                          String payeeValue,
                                          Payment payment) {
        SaveResult headerResult = addABillingRecord(claimEnvelope);
        if (!headerResult.saved()) {
            return headerResult;
        }
        int billingNo = headerResult.billingId();

        if (xmlBillType != null
                && xmlBillType.length() >= 3
                && xmlBillType.substring(0, 3).matches(BillingOnConstants.BILLINGMATCHSTRING_3RDPARTY)) {
            boolean extOk = addPrivateBillExtRecord(requestData, claimEnvelope, billingNo, payment);
            if (!extOk) {
                throw new io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException(
                        "Save rejected: third-party ext write failed; transaction rolled back");
            }
        } else {
            addOhipInvoiceTrans(claimEnvelope);
        }

        if (payeeValue != null) {
            boolean payeeOk = claimPersister.persistPayeeExt(billingNo, payeeValue);
            if (!payeeOk) {
                throw new io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException(
                        "Save rejected: payee ext write failed; transaction rolled back");
            }
        }

        return headerResult;
    }

    /** Updates the source appointment's billing status after claim save/delete work. */
    public boolean updateApptStatus(String apptNo, String status, String userNo) {
        return lookupService.updateApptStatus(apptNo, status, userNo);
    }

    /**
     * Locks appointment {@code apptNo}'s row for the caller's transaction, before a claim for it
     * is saved; see {@link BillingOnLookupService#lockAppointment(String)}.
     *
     * @param apptNo the appointment number
     */
    @org.springframework.transaction.annotation.Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void lockAppointment(String apptNo) {
        lookupService.lockAppointment(apptNo);
    }

    // get appt status
    public String getApptStatus(String apptNo) {
        return lookupService.getApptStatus(apptNo);
    }

    // ret - ArrayList claimheader1data, itemdata
    ArrayList getBillingClaimObj(HttpServletRequest requestData, Payment payment) {
        BillingClaimHeaderDto claim1Header = getClaimHeader1Obj(requestData);
        BillingClaimItemDto[] itemData = getItemObj(requestData);
        BillingClaimSubmission submission = new BillingClaimSubmission(claim1Header, List.of(itemData));
        if (payment == Payment.IN_FULL) {
            submission = settlePrivateInvoice(submission);
        }
        return submission.toLegacyArrayList();
    }

    /** Derive full settlement from the reviewed item amounts before any writes occur. */
    private BillingClaimSubmission settlePrivateInvoice(BillingClaimSubmission submission) {
        if (!submission.header().payProgram().matches(BillingOnConstants.BILLINGMATCHSTRING_3RDPARTY)) {
            throw new BillingValidationException("Settle & Print requires a private billing program.");
        }
        BigDecimal total = BillingMoney.zeroAmount();
        BigDecimal paid = BillingMoney.zeroAmount();
        List<BillingClaimItemDto> settledItems = new ArrayList<>();
        for (BillingClaimItemDto item : submission.items()) {
            BigDecimal fee = BillingMoney.parseNonNegativeAmount(item.fee(), "fee");
            BigDecimal discount = BillingMoney.parseNonNegativeAmount(item.discount(), DISCOUNT_PARAMETER);
            if (discount.compareTo(fee) > 0) {
                throw new BillingValidationException("The discount cannot exceed the service fee. Return to edit the bill.");
            }
            BigDecimal itemPaid = fee.subtract(discount);
            total = total.add(fee);
            paid = paid.add(itemPaid);
            settledItems.add(item.withPaid(BillingMoney.format(itemPaid)));
        }
        if (total.compareTo(BillingMoney.parseNonNegativeAmount(submission.header().total(), TOTAL_PARAMETER)) != 0) {
            throw new BillingValidationException("The invoice total must match the service fees. Return to edit the bill.");
        }
        return new BillingClaimSubmission(submission.header().withStatus("S").withPaid(BillingMoney.format(paid)),
                settledItems);
    }

    // ret - ArrayList claimheader1data, itemdata
    ArrayList getBillingClaimHospObj(HttpServletRequest requestData, String service_date, String total,
                                     List<BillingServiceLine> lines) {
        ArrayList ret = new ArrayList();
        String normalizedServiceDate = normalizeRequiredDateParam(service_date, SERVICE_DATE_PARAMETER);
        BillingClaimHeaderDto claim1Header = getClaimHeader1HospObj(requestData, normalizedServiceDate, total);
        ret.add(claim1Header);
        BillingClaimItemDto[] itemData = getItemHospObj(requestData, lines, normalizedServiceDate);

        List aL = new ArrayList();
        for (int i = 0; i < itemData.length; i++) {
            aL.add(itemData[i]);
        }
        ret.add(aL);
        return ret;
    }


    private BillingClaimHeaderDto getClaimHeader1Obj(HttpServletRequest val) {
        String billtype = requiredParam(val, BILL_TYPE_PARAMETER);

        BillingClaimHeaderDto claim1Header = new BillingClaimHeaderDto();

        claim1Header = claim1Header.withTransactionId(BillingOnConstants.CLAIMHEADER1_TRANSACTIONIDENTIFIER);
        claim1Header = claim1Header.withRecordId(BillingOnConstants.CLAIMHEADER1_REORDIDENTIFICATION);

        if (!prefix(billtype, BILL_TYPE_PARAMETER, 3).equals("BON")) {
            claim1Header = claim1Header.withHin(val.getParameter("hin"));
            claim1Header = claim1Header.withVer(val.getParameter("ver"));
            claim1Header = claim1Header.withDob(val.getParameter("demographic_dob"));
            claim1Header = claim1Header.withAppointmentNo(val.getParameter("appointment_no"));
            String patientName = patientNames.requiredName(val);
            claim1Header = claim1Header.withDemographicName(patientName);
            String[] temp = getPatientLF(patientName);
            claim1Header = claim1Header.withLastName(temp[0]);
            claim1Header = claim1Header.withFirstName(temp[1]);
            claim1Header = claim1Header.withSex(val.getParameter("sex"));
            claim1Header = claim1Header.withProvince(val.getParameter(HEALTH_CARD_TYPE_PARAMETER));
        } else {
            claim1Header = claim1Header.withHin("");
            claim1Header = claim1Header.withVer("");
            claim1Header = claim1Header.withDob("");
            claim1Header = claim1Header.withAppointmentNo("");
            claim1Header = claim1Header.withDemographicName("");
            claim1Header = claim1Header.withLastName("");
            claim1Header = claim1Header.withFirstName("");
            claim1Header = claim1Header.withSex("");
            claim1Header = claim1Header.withProvince("ON");
        }

        // acc_num - billing no
        claim1Header = claim1Header.withPayProgram(getPayProgram(val.getParameter(BILL_TYPE_PARAMETER), val.getParameter(HEALTH_CARD_TYPE_PARAMETER)));
        // Claim payee is the MOH recipient code; payment-method IDs belong to payment/ext records.
        claim1Header = claim1Header.withPayee(BillingOnConstants.CLAIMHEADER1_PAYEE);
        claim1Header = claim1Header.withReferralNumber(val.getParameter("referralCode"));

        claim1Header = claim1Header.withFacilityNumber(prefix(requiredParam(val, LOCATION_PARAMETER), LOCATION_PARAMETER, 4));
        claim1Header = claim1Header.withAdmissionDate(
                normalizeOptionalDateParam(val.getParameter(VISIT_DATE_PARAMETER), VISIT_DATE_PARAMETER));

        claim1Header = claim1Header.withReferringLabNumber("");
        claim1Header = claim1Header.withManualReview(val.getParameter("m_review") != null ? val.getParameter("m_review") : "");

        if (val.getParameter(SLI_CODE_PARAMETER) != null) {
            claim1Header = claim1Header.withLocation(val.getParameter(SLI_CODE_PARAMETER).trim());
        }

        claim1Header = claim1Header.withDemographicNo(val.getParameter(PATIENT_PARAMETER));
        claim1Header = claim1Header.withProviderNo(beforePipe(requiredParam(val, PROVIDER_PARAMETER), PROVIDER_PARAMETER));

        String serviceDate = normalizeRequiredDateParam(val.getParameter(SERVICE_DATE_PARAMETER), SERVICE_DATE_PARAMETER);
        claim1Header = claim1Header.withBillingDate(serviceDate);
        claim1Header = claim1Header.withBillingTime(
                normalizeOptionalTimeParam(val.getParameter(START_TIME_PARAMETER), START_TIME_PARAMETER));
        claim1Header = claim1Header.withUpdateDateTime(UtilDateUtilities.getToday("yyyy-MM-dd HH:mm:ss"));
        claim1Header = claim1Header.withTotal(val.getParameter(TOTAL_PARAMETER));
        // The amount that the row for the payment records as well (#7028).
        claim1Header = claim1Header.withPaid(val.getParameter(TOTAL_PAYMENT_PARAMETER));
        claim1Header = claim1Header.withStatus(getStatus(val.getParameter(BILL_TYPE_PARAMETER)));
        claim1Header = claim1Header.withComment(val.getParameter(COMMENT_PARAMETER) != null ? val.getParameter(COMMENT_PARAMETER) : "");
        claim1Header = claim1Header.withVisitType(prefix(requiredParam(val, VISIT_TYPE_PARAMETER), VISIT_TYPE_PARAMETER, 2));
        claim1Header = claim1Header.withProviderOhipNo(afterPipe(requiredParam(val, PROVIDER_PARAMETER), PROVIDER_PARAMETER));
        claim1Header = claim1Header.withProviderRmaNo("");
        claim1Header = claim1Header.withAppointmentProviderNo(val.getParameter("apptProvider_no"));
        claim1Header = claim1Header.withAssistantProviderNo("");
        claim1Header = claim1Header.withCreator((String) val.getSession().getAttribute("user")); // nosemgrep: java.servlets.security.tainted-session-from-http-request.tainted-session-from-http-request -- reads authenticated user from existing session; does not write request data into session

        claim1Header = claim1Header.withClinic(val.getParameter("site"));

        return claim1Header;
    }

    /**
     * Builds the claim item lines from the posted service rows. The percentage line fee is the
     * posted {@code percCodeSubtotal_i}. The review page rounds it half-up to cents
     * ({@code percentSubtotal}), and it is stored as posted because the field is editable.
     */
    private BillingClaimItemDto[] getItemObj(HttpServletRequest val) {
        int itemNum = parseRequiredIntParam(val, "totalItem");
        BillingClaimItemDto[] claimItem = new BillingClaimItemDto[itemNum];
        String serviceDate = normalizeRequiredDateParam(val.getParameter(SERVICE_DATE_PARAMETER), SERVICE_DATE_PARAMETER);
        String billtype = requiredParam(val, BILL_TYPE_PARAMETER);
        // _logger.info("No billing item for billing # " + itemNum);

        for (int i = 0; i < itemNum; i++) {
            claimItem[i] = new BillingClaimItemDto();
            claimItem[i] = claimItem[i].withTransactionId(BillingOnConstants.ITEM_TRANSACTIONIDENTIFIER);
            claimItem[i] = claimItem[i].withRecordId(BillingOnConstants.ITEM_REORDIDENTIFICATION);
            claimItem[i] = claimItem[i].withServiceCode(val.getParameter("xserviceCode_" + i));
            if (val.getParameter("xsliCode_" + i) != null) {
                claimItem[i] = claimItem[i].withLocation(val.getParameter("xsliCode_" + i));
            }
            claimItem[i] = claimItem[i].withFee(val.getParameter("percCodeSubtotal_" + i));
            claimItem[i] = claimItem[i].withServiceNumber(getDefaultUnit(val.getParameter("xserviceUnit_" + i)));
            claimItem[i] = claimItem[i].withServiceDate(serviceDate);
            claimItem[i] = claimItem[i].withDx(val.getParameter("dxCode"));
            claimItem[i] = claimItem[i].withDx1(val.getParameter("dxCode1"));
            claimItem[i] = claimItem[i].withDx2(val.getParameter("dxCode2"));
            if (val.getParameter("paid_" + i) != null) {
                claimItem[i] = claimItem[i].withPaid(val.getParameter("paid_" + i));
            } else {
                claimItem[i] = claimItem[i].withPaid("0.00");
            }
            //claimItem[i] = claimItem[i].withRefund(val.getParameter("refund"));
            if (val.getParameter("discount_" + i) != null) {
                claimItem[i] = claimItem[i].withDiscount(val.getParameter("discount_" + i));
            } else {
                claimItem[i] = claimItem[i].withDiscount("0.00");
            }
            if (prefix(billtype, BILL_TYPE_PARAMETER, 3).matches(BillingOnConstants.BILLINGMATCHSTRING_3RDPARTY)) {
                claimItem[i] = claimItem[i].withStatus("P");
            } else {
                claimItem[i] = claimItem[i].withStatus("O");
            }
        }

        return claimItem;
    }

    private BillingClaimHeaderDto getClaimHeader1HospObj(HttpServletRequest val, String service_date, String total) {
        BillingClaimHeaderDto claim1Header = new BillingClaimHeaderDto();

        claim1Header = claim1Header.withTransactionId(BillingOnConstants.CLAIMHEADER1_TRANSACTIONIDENTIFIER);
        claim1Header = claim1Header.withRecordId(BillingOnConstants.CLAIMHEADER1_REORDIDENTIFICATION);
        String hin = getHinVer(val.getParameter("hin"))[0];
        String ver = getHinVer(val.getParameter("hin"))[1];
        claim1Header = claim1Header.withHin(hin);
        claim1Header = claim1Header.withVer(ver);

        claim1Header = claim1Header.withDob(val.getParameter("demographic_dob"));
        // acc_num - billing no
        claim1Header = claim1Header.withPayProgram(getPayProgram(val.getParameter(BILL_TYPE_PARAMETER), val.getParameter(HEALTH_CARD_TYPE_PARAMETER)));
        // Claim payee is the MOH recipient code; payment-method IDs belong to payment/ext records.
        claim1Header = claim1Header.withPayee(BillingOnConstants.CLAIMHEADER1_PAYEE);
        claim1Header = claim1Header.withReferralNumber(val.getParameter("referralCode"));

        claim1Header = claim1Header.withFacilityNumber(prefix(requiredParam(val, LOCATION_PARAMETER), LOCATION_PARAMETER, 4));
        claim1Header = claim1Header.withAdmissionDate(
                normalizeOptionalDateParam(val.getParameter(VISIT_DATE_PARAMETER), VISIT_DATE_PARAMETER));

        claim1Header = claim1Header.withReferringLabNumber("");
        claim1Header = claim1Header.withManualReview("");

        claim1Header = claim1Header.withLocation(requiredParam(val, SLI_CODE_PARAMETER).trim());

        claim1Header = claim1Header.withDemographicNo(val.getParameter(PATIENT_PARAMETER));
        if (IsPropertiesOn.isMultisitesEnable()) {
            claim1Header = claim1Header.withProviderNo(providerNoFromSelection(requiredParam(val, PROVIDER_PARAMETER)));
        } else {
            claim1Header = claim1Header.withProviderNo(requiredParam(val, PROVIDER_PARAMETER));
        }

        claim1Header = claim1Header.withAppointmentNo(val.getParameter("appointment_no"));
        String patientName = patientNames.requiredName(val);
        claim1Header = claim1Header.withDemographicName(patientName);
        String[] temp = getPatientLF(patientName);
        claim1Header = claim1Header.withLastName(temp[0]);
        claim1Header = claim1Header.withFirstName(temp[1]);
        claim1Header = claim1Header.withSex(val.getParameter("sex"));
        claim1Header = claim1Header.withProvince(val.getParameter(HEALTH_CARD_TYPE_PARAMETER));

        claim1Header = claim1Header.withBillingDate(service_date);
        claim1Header = claim1Header.withBillingTime(
                normalizeOptionalTimeParam(val.getParameter(START_TIME_PARAMETER), START_TIME_PARAMETER));
        claim1Header = claim1Header.withUpdateDateTime(UtilDateUtilities.getToday("yyyy-MM-dd HH:mm:ss"));
        claim1Header = claim1Header.withTotal(total);
        claim1Header = claim1Header.withPaid("");
        claim1Header = claim1Header.withStatus(getStatus(val.getParameter(BILL_TYPE_PARAMETER)));
        claim1Header = claim1Header.withComment(val.getParameter(COMMENT_PARAMETER) != null ? val.getParameter(COMMENT_PARAMETER) : "");
        claim1Header = claim1Header.withVisitType(prefix(requiredParam(val, VISIT_TYPE_PARAMETER), VISIT_TYPE_PARAMETER, 2));
        claim1Header = claim1Header.withProviderOhipNo(val.getParameter("proOHIPNO"));
        claim1Header = claim1Header.withProviderRmaNo("");
        claim1Header = claim1Header.withAppointmentProviderNo(val.getParameter("apptProvider_no"));
        claim1Header = claim1Header.withAssistantProviderNo("");
        claim1Header = claim1Header.withCreator((String) val.getSession().getAttribute("user")); // nosemgrep: java.servlets.security.tainted-session-from-http-request.tainted-session-from-http-request -- reads authenticated user from existing session; does not write request data into session
        claim1Header = claim1Header.withClinic(val.getParameter("site"));

        return claim1Header;
    }

    private BillingClaimItemDto[] getItemHospObj(HttpServletRequest val, List<BillingServiceLine> lines,
                                             String serviceDate) {
        BillingClaimItemDto[] claimItem = new BillingClaimItemDto[lines.size()];

        for (int i = 0; i < lines.size(); i++) { // recordCount
            BillingServiceLine line = lines.get(i);
            BigDecimal bdEachPrice = BillingMoney.parseOptionalNonNegativeAmount(line.price(), "price");
            BigDecimal bdEachUnit = BillingMoney.parseOptionalNonNegativeAmount(line.unit(), "unit");
            BigDecimal bdEachTotal = bdEachPrice.multiply(bdEachUnit).setScale(2, RoundingMode.HALF_UP);

            claimItem[i] = new BillingClaimItemDto();
            claimItem[i] = claimItem[i].withTransactionId(BillingOnConstants.ITEM_TRANSACTIONIDENTIFIER);
            claimItem[i] = claimItem[i].withRecordId(BillingOnConstants.ITEM_REORDIDENTIFICATION);

            claimItem[i] = claimItem[i].withServiceCode(line.code());
            claimItem[i] = claimItem[i].withFee("" + bdEachTotal);
            claimItem[i] = claimItem[i].withServiceNumber(getDefaultUnit(line.unit()));
            claimItem[i] = claimItem[i].withServiceDate(serviceDate);
            claimItem[i] = claimItem[i].withDx(getDefaultSpace(val.getParameter("dxCode")));
            claimItem[i] = claimItem[i].withDx1(getDefaultSpace(val.getParameter("dxCode1")));
            claimItem[i] = claimItem[i].withDx2(getDefaultSpace(val.getParameter("dxCode2")));
            claimItem[i] = claimItem[i].withPaid(getDefaultSpace(val.getParameter("payment")));
            claimItem[i] = claimItem[i].withRefund(getDefaultSpace(val.getParameter(REFUND_PARAMETER)));
            claimItem[i] = claimItem[i].withDiscount(getDefaultSpace(val.getParameter(DISCOUNT_PARAMETER)));
            claimItem[i] = claimItem[i].withStatus("O");
        }
        return claimItem;
    }

    private Map getPrivateBillExtObj(HttpServletRequest val) {
        Map<String, String> valsMap = new HashMap<String, String>();
        valsMap.put(PATIENT_PARAMETER, val.getParameter(PATIENT_PARAMETER));
        valsMap.put("billTo", val.getParameter("billto"));
        valsMap.put(TOTAL_DISCOUNT_PARAMETER, val.getParameter(TOTAL_DISCOUNT_PARAMETER));
        valsMap.put("remitTo", val.getParameter("remitto"));
        valsMap.put(TOTAL_PARAMETER, val.getParameter("gstBilledTotal"));
        valsMap.put(TOTAL_PAYMENT_PARAMETER, val.getParameter(TOTAL_PAYMENT_PARAMETER));
        valsMap.put(REFUND_PARAMETER, val.getParameter(REFUND_PARAMETER));
        valsMap.put("provider_no", val.getParameter("provider_no"));
        valsMap.put("gst", val.getParameter("gst"));

        if (val.getParameter(PAYMENT_METHOD_PARAMETER) != null) {
            valsMap.put(PAYMENT_METHOD_PARAMETER, val.getParameter(PAYMENT_METHOD_PARAMETER));
        } else {
            valsMap.put(PAYMENT_METHOD_PARAMETER, "1");
        }
        return valsMap;
    }

    private String normalizeRequiredDateParam(String raw, String fieldName) {
        try {
            return BillingDates.normalizeIsoDateText(raw, fieldName);
        } catch (IllegalArgumentException e) {
            throw new BillingValidationException(
                    "Billing claim submission: malformed " + fieldName + " ["
                            + LogSafe.sanitizeForDisplay(raw) + "]", e);
        }
    }

    private String normalizeOptionalDateParam(String raw, String fieldName) {
        try {
            return BillingDates.normalizeOptionalIsoDateText(raw, fieldName);
        } catch (IllegalArgumentException e) {
            throw new BillingValidationException(
                    "Billing claim submission: malformed " + fieldName + " ["
                            + LogSafe.sanitizeForDisplay(raw) + "]", e);
        }
    }

    private String normalizeOptionalTimeParam(String raw, String fieldName) {
        try {
            return BillingDates.normalizeOptionalIsoTimeText(raw, fieldName);
        } catch (IllegalArgumentException e) {
            throw new BillingValidationException(
                    "Billing claim submission: malformed " + fieldName + " ["
                            + LogSafe.sanitizeForDisplay(raw) + "]", e);
        }
    }

    // HCP/WCB/RMB/NOT/PAT/...
    // hcType comes straight off the request and is absent whenever the patient
    // has no health-card province on file, so it is compared constant-first: an
    // ODP claim for such a patient used to NPE here and fail the save with a
    // bare 500 instead of the out-of-province (RMB) routing the null implies.
    private String getPayProgram(String val, String hcType) {
        String ret = prefix(requiredValue(val, BILL_TYPE_PARAMETER), BILL_TYPE_PARAMETER, 3);
        if (val.startsWith("PAT")) {
            ret = BillingOnConstants.CLAIMHEADER1_PAYMENTPROGRAM_PRIVATE;
        } else if (val.startsWith("ODP")) {
            ret = "ON".equals(hcType) ? "HCP" : "RMB";
        } else if (val.startsWith("BON")) {
            ret = "HCP";
        }
        return ret;
    }

    private String getStatus(String payProg) {
        payProg = getDefaultSpace(payProg);
        String ret = "O";
        if (payProg.startsWith("NOT")) {
            ret = "N";
        } else if (payProg.startsWith("BON")) {
            ret = "I";
        } else if (payProg.startsWith("PAT")) {
            ret = "P";
        } else if (payProg.startsWith("WCB")) {
            ret = "W";
        }
        return ret;
    }

    // 1-last name 9, 2-first name 5
    private String[] getPatientLF(String val) {
        String[] ret = {"", ""};
        if (val == null || val.isBlank()) {
            return ret;
        }
        if (val.indexOf(",") >= 0) {
            String[] parts = val.split(",", 2);
            ret[0] = cleanPatientNamePart(parts[0], 9);
            ret[1] = parts.length > 1 ? cleanPatientNamePart(parts[1], 5) : "";
        } else {
            ret[0] = cleanPatientNamePart(val, 9);
        }

        return ret;
    }

    private String cleanPatientNamePart(String val, int maxLength) {
        String ret = getDefaultSpace(val).replaceAll("\\W", "");
        return ret.length() > maxLength ? ret.substring(0, maxLength) : ret;
    }

    // 1-default
    private String getDefaultUnit(String val) {
        return val == null || val.isBlank() ? "1" : val.trim();
    }

    private int parseRequiredIntParam(HttpServletRequest request, String fieldName) {
        String raw = requiredParam(request, fieldName);
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            throw new BillingValidationException(
                    "Billing claim submission: malformed " + fieldName + " ["
                            + LogSafe.sanitizeForDisplay(raw) + "]", e);
        }
    }

    private String requiredParam(HttpServletRequest request, String fieldName) {
        return requiredValue(request.getParameter(fieldName), fieldName);
    }

    private String requiredValue(String raw, String fieldName) {
        if (raw == null || raw.isBlank()) {
            throw new BillingValidationException(
                    "Billing claim submission: missing required field [" + fieldName + "]");
        }
        return raw;
    }

    private String prefix(String raw, String fieldName, int length) {
        if (raw.length() < length) {
            throw new BillingValidationException(
                    "Billing claim submission: malformed " + fieldName + " ["
                            + LogSafe.sanitizeForDisplay(raw) + "]");
        }
        return raw.substring(0, length);
    }

    /**
     * Provider number from the shortcut's page-1 provider selection. With multisites on, page 1 posts
     * the bare provider number, while the other billing forms post "number|ohipNo"; both are accepted.
     * A selection that starts with a pipe has no provider number and is refused.
     */
    private String providerNoFromSelection(String raw) {
        if (raw.indexOf('|') < 0) {
            return raw;
        }
        return beforePipe(raw, PROVIDER_PARAMETER);
    }

    private String beforePipe(String raw, String fieldName) {
        int pipe = raw.indexOf("|");
        if (pipe <= 0) {
            throw new BillingValidationException(
                    "Billing claim submission: malformed " + fieldName + " ["
                            + LogSafe.sanitizeForDisplay(raw) + "]");
        }
        return raw.substring(0, pipe);
    }

    private String afterPipe(String raw, String fieldName) {
        int pipe = raw.indexOf("|");
        if (pipe < 0 || pipe == raw.length() - 1) {
            throw new BillingValidationException(
                    "Billing claim submission: malformed " + fieldName + " ["
                            + LogSafe.sanitizeForDisplay(raw) + "]");
        }
        return raw.substring(pipe + 1);
    }

    // ""-default
    private String getDefaultSpace(String val) {
        String ret = val == null ? "" : val;
        return ret;
    }

    // 1-hin 2-ver
    private String[] getHinVer(String val) {
        String[] ret = {"", ""};
        if (val != null) {
            for (int i = 0; i < val.length(); i++) {
                if (("" + val.charAt(i)).matches("\\d")) {
                    ret[0] += val.charAt(i);
                } else {
                    ret[1] += val.charAt(i);
                }
            }
        }
        return ret;
    }

}
