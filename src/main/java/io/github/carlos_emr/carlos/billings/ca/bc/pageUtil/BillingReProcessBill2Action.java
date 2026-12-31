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
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;


import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.regex.Pattern;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingNoteDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BillingNotes;
import io.github.carlos_emr.carlos.billings.ca.service.LegacyBillingCorrectionVersion;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import io.github.carlos_emr.Misc;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPBillingNote;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcile;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanClaimFields;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillingDates;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingFormData;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingHistoryDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingNote;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.demographic.data.DemographicData;
import io.github.carlos_emr.carlos.util.LegacyReadResult;
import io.github.carlos_emr.carlos.util.StringUtils;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * BC invoice list, single-bill adjust page and their saves ({@code billing/CA/BC/reprocessBill}).
 * Returns 404 on non-BC deployments before loading or saving BC billing data.
 *
 * <p>One route serves every caller, and the request decides what happens:</p>
 * <ul>
 *   <li>{@code billCheck} (the Bill Status mass edit, POST) reprocesses each checked bill from its
 *       stored values and returns Bill Status ({@code save});</li>
 *   <li>{@code billingmasterNo} (the adjust bill page's own form, POST) saves that bill from the
 *       submitted fields and shows the adjust bill page again ({@code success});</li>
 *   <li>anything else only opens a page: a numeric {@code billingmaster_no} (the Edit links on Bill
 *       Status, the Teleplan remittance reports, the bill receipt and the Teleplan simulation report)
 *       opens the adjust bill page for that bill ({@code success}); no bill (the menu and
 *       invoice-list links, the Bill Status search) opens Bill Status ({@code list}). Both JSPs load
 *       their own data.</li>
 * </ul>
 *
 * <p>A save runs only on POST: any other method that carries either save parameter gets 405, so a
 * crafted link cannot reprocess a bill around CSRF. That is why {@code HttpMethodGuardFilter} no
 * longer blocks this route outright: GET is the way to open both pages.</p>
 */
public class BillingReProcessBill2Action extends ActionSupport {
    /** Result for Bill Status (the invoice list) when no single bill is being opened or saved. */
    static final String LIST = "list";

    /** Bill Status mass edit: one value per checked bill. */
    private static final String BILL_CHECK_PARAM = "billCheck";

    /** Bill Status mass edit: invoice number to message key of each checked bill that was not saved. */
    static final String NOT_SAVED = "billsNotSaved";

    // The adjust bill page's buttons post these fixed values; only their text is translated.
    static final String SUBMIT_REPROCESS = "Reprocess Bill";
    static final String SUBMIT_RESUBMIT = "Resubmit Bill";
    static final String SUBMIT_REPROCESS_AND_RESUBMIT = "Reprocess and Resubmit Bill";
    static final String SUBMIT_SETTLE = "Settle Bill";
    static final String SUBMIT_REVERT_TO_PWE = "Revert to PWE";

    /** A billingmaster number the JSPs can parse as an int. */
    private static final Pattern BILL_NUMBER = Pattern.compile("\\d{1,9}");
    /** A Bill Status checkbox value: {@code <invoice>_<billingmaster number>}. */
    private static final Pattern BILL_CHECK = Pattern.compile("\\d{1,9}_\\d{1,9}");

    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();

    private static final Logger logger = MiscUtils.getLogger();
    private final BillingDao billingDao = SpringUtils.getBean(BillingDao.class);

    private final BillingmasterDAO billingmasterDAO = SpringUtils.getBean(BillingmasterDAO.class);

    //Misc misc = new Misc();
    MSPReconcile msp = new MSPReconcile();

    public String execute() throws IOException, ServletException {        if (request.getSession().getAttribute("user") == null) {
            return "Logout";
        }


        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }

        if (!BcBillingRequestGuards.requireBcProvince(response)) {
            return NONE;
        }

        boolean massEdit = request.getParameter(BILL_CHECK_PARAM) != null;
        // The adjust bill page posts its bill as billingmasterNo; links that only open it send billingmaster_no.
        boolean singleSave = request.getParameter("billingmasterNo") != null;
        if (!massEdit && !singleSave) {
            String opened = request.getParameter("billingmaster_no");
            if (opened == null || !BILL_NUMBER.matcher(opened).matches()) return LIST;
            Integer invoice = billingmasterDAO.invoiceNumberForClaim(Integer.parseInt(opened));
            Billing bill = invoice == null ? null : billingDao.find(invoice.intValue());
            if (bill == null) return LIST;
            PatientRecordAccess.require(securityInfoManager, loggedInInfo,
                    String.valueOf(bill.getDemographicNo()), "_billing", "w");
            request.setAttribute("billingmaster_no", opened);
            return SUCCESS;
        }
        // HTTP method names are case-sensitive (RFC 9110), so only an exact POST may save.
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if ((massEdit && singleSave) || !saveTargetsAreWellFormed(massEdit)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        Map<String, String> notSaved = new LinkedHashMap<>();
        Refusal refusal = new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class)).execute(tx -> {
            Refusal failure = saveSelection(massEdit, notSaved);
            if (failure != null) {
                tx.setRollbackOnly();
            }
            return failure;
        });
        if (refusal != null) {
            if (refusal.messageKey == null) {
                response.sendError(refusal.status, refusal.message);
            } else if (massEdit) {
                request.setAttribute(NOT_SAVED, notSaved);
                return "save";
            } else {
                RefusalNotice.send(request, response, refusal.status, refusal.messageKey, refusal.message);
            }
            return NONE;
        }
        request.setAttribute(NOT_SAVED, notSaved);
        if (!massEdit) {
            request.setAttribute("billingmaster_no", billingmasterNo);
            if (SUBMIT_REPROCESS_AND_RESUBMIT.equals(submit)) {
                request.setAttribute("close", "true");
            }
        }
        return massEdit ? "save" : "success";
    }

    /** Lock before copying any fields. One refusal or exception rolls back every selected line. */
    private Refusal saveSelection(boolean massEdit, Map<String, String> notSaved) {
        if (!massEdit) {
            StoredBill stored = storedBill(billingmasterNo);
            if (stored == null) {
                return Refusal.NO_SUCH_BILL;
            }
            if (!currentVersion(stored).equals(request.getParameter("correctionVersion"))) {
                return Refusal.STALE;
            }
            return saveLine(submittedForm(), stored, false);
        }
        String[] targets = request.getParameterValues(BILL_CHECK_PARAM).clone();
        java.util.Arrays.sort(targets);
        for (String target : targets) {
            String[] ids = target.split("_");
            StoredBill stored = storedBill(ids[1]);
            if (stored == null || !stored.billNumber().equals(ids[0])) {
                return Refusal.NO_SUCH_BILL;
            }
            Refusal refusal = saveLine(massEditForm(stored), stored, true);
            if (refusal != null) {
                notSaved.put(stored.billNumber(), refusal.messageKey);
                return refusal;
            }
        }
        return null;
    }

    private static String currentVersion(StoredBill stored) {
        BillingNoteDao notes = SpringUtils.getBean(BillingNoteDao.class);
        int id = stored.billingmaster().getBillingmasterNo();
        BillingNotes correspondence = notes.lockSingleNote(id, 1);
        BillingNotes message = notes.lockSingleNote(id, BillingNotes.DEFAULT_NOTE_TYPE);
        return LegacyBillingCorrectionVersion.bcAdjustment(stored.bill(), stored.billingmaster(),
                correspondence == null ? "" : correspondence.getNote(), message == null ? "" : message.getNote());
    }

    /** Why a line was not saved. The message key names the text for the user, where there is one. */
    private enum Refusal {
        STALE(HttpServletResponse.SC_CONFLICT, "billing.billingCorrection.refused.stale",
                "This bill changed. Nothing was saved. Reopen the bill before correcting it."),
        NO_SUCH_BILL(HttpServletResponse.SC_NOT_FOUND, null, null),
        SERVICE_DATE(HttpServletResponse.SC_BAD_REQUEST, "billing.billingCorrection.alert.validServiceDate",
                "Enter the billing date as year, month and day."),
        HEALTH_NUMBER(HttpServletResponse.SC_BAD_REQUEST, "error.refusal.healthNumberMissing",
                "The chart names another insurer but has no health number."),
        INSTITUTIONAL_NUMBER(HttpServletResponse.SC_BAD_REQUEST, "billing.billingCorrection.alert.institutionalNumber",
                "An institutional claim needs a registration number. Check the insurer before resubmitting."),
        WORK_SAFE_FORM(HttpServletResponse.SC_BAD_REQUEST, "billing.billingCorrection.alert.wcbForm",
                "The WorkSafeBC claim needs one form of the same patient with the same service code."),
        WORK_SAFE_NUMBER(HttpServletResponse.SC_BAD_REQUEST, "billing.billingCorrection.alert.wcbHealthNumber",
                "The WorkSafeBC claim needs a valid BC health number in the chart and dependent number 00."),
        PHYSICIAN(HttpServletResponse.SC_BAD_REQUEST, null, "Select a physician with billing and practitioner numbers.");

        private final int status;
        private final String messageKey;
        private final String message;

        Refusal(int status, String messageKey, String message) {
            this.status = status;
            this.messageKey = messageKey;
            this.message = message;
        }
    }

    private Refusal saveLine(BillingReProcessBill2Form form, StoredBill stored, boolean massEdit) {
        Billingmaster claim = stored.billingmaster();
        Billing invoice = stored.bill();
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
        Demographic patient = new DemographicData().getDemographic(user, stored.demographicNo());
        LineStatus change = requestedStatus(form);
        boolean sent = isSentNext(change, claim);
        String serviceDate = serviceDate(form.getServiceDate(), claim.getServiceDate());
        if (serviceDate == null || (sent && BcBillingDates.compactOrNull(serviceDate) == null)) {
            return Refusal.SERVICE_DATE;
        }
        Coverage coverage = coverage(patient, form.getInsurerCode(), claim);
        if (sent && !coverage.namesPatient()) {
            return "IN".equals(coverage.insurer()) ? Refusal.INSTITUTIONAL_NUMBER : Refusal.HEALTH_NUMBER;
        }
        form.setServiceDate(serviceDate);
        if (!applyPhysician(form.getProviderNo(), invoice, claim)) {
            return Refusal.PHYSICIAN;
        }

        applyPatient(patient, coverage, claim);
        applyService(form, claim);
        applyFee(form, change.claim(), claim);
        if (BcBillingDates.compactOrNull(serviceDate) != null) {
            invoice.setBillingDate(MyDateFormat.getSysDate(serviceDate));
        }

        // The legacy DAO updates commit independently. Keep all writes on the locked entities.
        if (!StringUtils.isNullOrEmpty(change.claim())) {
            String type = invoice.getBillingtype();
            boolean staysWithInsurer = (MSPReconcile.BILLTYPE_ICBC.equals(type) || MSPReconcile.BILLTYPE_WCB.equals(type))
                    && MSPReconcile.NOTSUBMITTED.equals(change.claim())
                    && !MSPReconcile.NOTSUBMITTED.equals(form.getStatus());
            msp.updateBillingStatus(invoice, change.claim(), claim);
            if (staysWithInsurer) {
                // The status of a waiting MSP claim makes the invoice an MSP one. A waiting ICBC or WorkSafeBC
                // claim shares that status, so only a user who picks "Bill MSP" changes the type.
                invoice.setBillingtype(type);
            }
        }
        if (sent && MSPReconcile.BILLTYPE_WCB.equals(invoice.getBillingtype())) {
            Refusal refusal = openWorkSafeForm(claim, patient);
            if (refusal != null) {
                return refusal;
            }
        }
        archiveLine(form, claim);
        if (change.invoice() != null) {
            invoice.setStatus(change.invoice());
        }
        // Bill Status does not edit notes. Never append stale copies during reprocessing.
        if (!massEdit) {
            saveNotes(form, user);
        }
        return null;
    }

    /**
     * The service date to store. Teleplan and the date filters of the bill list and the reports need yyyyMMdd.
     * An old bill can hold a text that names no certain day. While nobody changes it, the other corrections of
     * that bill still save, and the text stays as it is. Only a claim that is sent needs the day.
     *
     * @return the date, or {@code null} when the typed text has to be corrected first
     */
    private static String serviceDate(String typed, String stored) {
        return typed == null || typed.equals(stored)
                ? Objects.toString(BcBillingDates.storedOrNull(stored), stored)
                : BcBillingDates.typedOrNull(typed);
    }

    /** Retain the original payee and practitioner unless a different physician was selected. */
    private static boolean applyPhysician(String selected, Billing invoice, Billingmaster claim) {
        if (selected == null || selected.isBlank() || selected.equals(invoice.getProviderNo())) {
            return true;
        }
        BillingFormData providers = new BillingFormData();
        String payee = providers.getGroupNo(selected);
        String practitioner = providers.getPracNo(selected);
        if (payee == null || payee.isBlank() || practitioner == null || practitioner.isBlank()) {
            return false;
        }
        invoice.setProviderNo(selected);
        invoice.setProviderOhipNo(practitioner);
        claim.setPayeeNo(payee);
        claim.setPractitionerNo(practitioner);
        return true;
    }

    /** A null invoice status leaves the header unchanged. */
    private record LineStatus(String claim, String invoice) { }

    /** Whether the next Teleplan file takes the claim: BillingmasterDAO#lockTeleplanClaims reads these statuses. */
    private static boolean isSentNext(LineStatus change, Billingmaster claim) {
        return isOpen(StringUtils.isNullOrEmpty(change.claim()) ? claim.getBillingstatus().trim() : change.claim());
    }

    /** The two statuses of a claim that waits for the next file. An open WorkSafeBC form has them too. */
    private static boolean isOpen(String status) {
        return MSPReconcile.NOTSUBMITTED.equals(status) || MSPReconcile.WCB.equals(status);
    }

    /**
     * Opens the form of a WorkSafeBC claim again, as the Teleplan correction page does. The file needs one open form
     * with the claim's service code, no other waiting claim on the invoice, and the health number of the chart. One
     * claim without them stops the whole file.
     *
     * @return why the next file cannot take the claim with its form, or {@code null} when it can
     */
    private Refusal openWorkSafeForm(Billingmaster claim, Demographic patient) {
        boolean anotherWaits = billingmasterDAO.lockClaimLines(claim.getBillingNo()).stream()
                .anyMatch(line -> line.getBillingmasterNo() != claim.getBillingmasterNo() && isOpen(line.getBillingstatus()));
        Integer formId = billingmasterDAO.lockWcbCorrectionFormId(claim.getBillingmasterNo());
        WCB form = formId == null ? null : billingmasterDAO.lockTeleplanForm(claim.getBillingNo(), formId);
        if (anotherWaits || form == null || !TeleplanClaimFields.isForServiceCode(form, claim)) {
            return Refusal.WORK_SAFE_FORM;
        }
        // The chart can hold a corrected number since the form was written. The writer sends that number and stops at
        // another one on the form or the claim, where the version code of the chart would make it another one too.
        String number = Objects.toString(patient.getHin(), "").trim();
        form.setW_phn(number);
        if (claim.getPhn().startsWith(number)) {
            claim.setPhn(number);
        }
        if (!TeleplanClaimFields.namesWorker(patient, claim, form)) {
            return Refusal.WORK_SAFE_NUMBER;
        }
        if (!isOpen(form.getStatus())) {
            form.setStatus(MSPReconcile.NOTSUBMITTED);
        }
        return null;
    }

    private static LineStatus requestedStatus(BillingReProcessBill2Form form) {
        String status = form.getStatus();
        String button = form.getSubmit();
        if (SUBMIT_RESUBMIT.equals(button) || SUBMIT_REPROCESS_AND_RESUBMIT.equals(button)
                || MSPReconcile.NOTSUBMITTED.equals(status) || MSPReconcile.ICBCUNSENT.equals(status)) {
            if (!MSPReconcile.WCB.equals(status)) {
                status = MSPReconcile.NOTSUBMITTED;
            }
            return new LineStatus(status, status);
        }
        if (SUBMIT_SETTLE.equals(button)) {
            return new LineStatus(MSPReconcile.SETTLED, null);
        }
        if (SUBMIT_REVERT_TO_PWE.equals(button)) {
            return new LineStatus(MSPReconcile.PAIDWITHEXP, null);
        }
        return new LineStatus(status, null);
    }

    /** The insurer of a claim (P100) and the registration number to store for P102. */
    private record Coverage(boolean local, String insurer, String registration) {
        boolean namesPatient() {
            return (local && !"IN".equals(insurer)) || TeleplanClaimFields.holdsNumber(registration);
        }
    }

    private static Coverage coverage(Demographic patient, String selected, Billingmaster claim) {
        String bcInsurer = TeleplanClaimFields.insurerForBcPatient(selected);
        String cardType = bcInsurer.isEmpty()
                ? TeleplanClaimFields.billedCardType(patient.getHcType(), patient.getHin(), claim)
                : Objects.toString(patient.getHcType(), "");
        if (TeleplanClaimFields.namesOtherInsurer(cardType, CarlosProperties.getInstance().getProperty("billregion"))) {
            return new Coverage(false, cardType, otherInsurerRegistration(patient, cardType, claim));
        }
        // Teleplan zeroes P14 for IN and cannot derive P102 from the BC PHN as it does for PP and WC.
        // Only an existing institutional registration can be carried forward.
        String registration = "IN".equals(bcInsurer) && bcInsurer.equals(claim.getOinInsurerCode())
                ? claim.getOinRegistrationNo() : "";
        return new Coverage(true, bcInsurer, registration);
    }

    /** Keep the number the claim was billed with when the chart names the same insurer but has lost the number. */
    private static String otherInsurerRegistration(Demographic patient, String cardType, Billingmaster claim) {
        if (TeleplanClaimFields.holdsNumber(patient.getHin())) {
            return patient.getHin() + Objects.toString(patient.getVer(), "");
        }
        return cardType.equals(claim.getOinInsurerCode()) ? claim.getOinRegistrationNo() : "";
    }

    private static void applyPatient(Demographic patient, Coverage coverage, Billingmaster claim) {
        String dob = DemographicData.getDob(patient);
        claim.setBirthDate(dob);
        if (!coverage.namesPatient()) {
            // This claim is not sent. Its own insurer and number say more than the chart does.
            return;
        }
        boolean local = coverage.local();
        if (local) {
            String hin = patient.getHin();
            claim.setPhn(hin == null ? "" : hin.trim() + Objects.toString(patient.getVer(), "").trim());
            claim.setNameVerify(patient.getFirstName(), patient.getLastName());
        } else {
            claim.setPhn("000000000");
            claim.setNameVerify("0000");
        }
        claim.setOinRegistrationNo(coverage.registration());
        claim.setOinInsurerCode(coverage.insurer());
        claim.setOinBirthdate(local ? "" : dob);
        claim.setOinFirstName(local ? "" : patient.getFirstName());
        claim.setOinSecondName("");
        claim.setOinSurname(local ? "" : patient.getLastName());
        claim.setOinSexCode(local ? "" : patient.getSex());
        claim.setOinAddress(local ? "" : patient.getAddress());
        claim.setOinAddress2(local ? "" : patient.getCity());
        claim.setOinAddress3("");
        claim.setOinAddress4("");
        claim.setOinPostalcode(local ? "" : patient.getPostal());
    }

    private void applyService(BillingReProcessBill2Form form, Billingmaster claim) {
        String centre = CarlosProperties.getInstance().getProperty("dataCenterId");
        claim.setDatacenter(centre);
        claim.setDependentNum(form.getDependentNo());
        claim.setBillingUnit(form.getBillingUnit());
        claim.setClarificationCode(form.getLocationVisit().substring(0, 2));
        claim.setAnatomicalArea(form.getAnatomicalArea());
        claim.setAfterHour(form.getAfterHours());
        claim.setNewProgram(form.getNewProgram());
        claim.setPaymentMode(form.getPaymentMode());
        claim.setServiceDate(form.getServiceDate());
        claim.setServiceToDay(form.getServiceToDay());
        claim.setSubmissionCode(form.getSubmissionCode());
        claim.setExtendedSubmissionCode("");
        claim.setDxCode1(form.getDx1());
        claim.setDxCode2(form.getDx2());
        claim.setDxCode3(form.getDx3());
        claim.setDxExpansion("");
        claim.setServiceLocation(form.getServiceLocation());
        claim.setReferralFlag1(TeleplanClaimFields.referralType(form.getReferalPracCD1(), form.getReferalPrac1()));
        claim.setReferralNo1(form.getReferalPrac1());
        claim.setReferralFlag2(TeleplanClaimFields.referralType(form.getReferalPracCD2(), form.getReferalPrac2()));
        claim.setReferralNo2(form.getReferalPrac2());
        claim.setTimeCall(form.getTimeCallRec());
        claim.setServiceStartTime(form.getStartTime());
        claim.setServiceEndTime(form.getFinishTime());
        claim.setCorrespondenceCode(form.getCorrespondenceCode());
        claim.setClaimComment(form.getShortComment());
        claim.setOriginalClaim(originalClaim(form, centre));
        claim.setFacilityNo(form.getFacilityNum());
        claim.setFacilitySubNo(form.getFacilitySubNum());
        // Teleplan takes Y or N here. Anything else leaves the stored code.
        if ("Y".equals(form.getMvaClaim()) || "N".equals(form.getMvaClaim())) {
            claim.setMvaClaimCode(form.getMvaClaim());
        }
        claim.setIcbcClaimNo(form.getIcbcClaim());

        String wcbId = request.getParameter(BILL_CHECK_PARAM) == null ? request.getParameter("WCBid") : null;
        if (wcbId != null && !wcbId.isEmpty()) {
            try {
                claim.setWcbId(Integer.parseInt(wcbId));
            } catch (NumberFormatException invalid) {
                logger.warn("Ignoring an invalid WorkSafeBC form number during billing correction");
            }
        }
    }

    private String originalClaim(BillingReProcessBill2Form form, String centre) {
        if (!"E".equals(form.getSubmissionCode())) {
            return Misc.forwardZero("", 20);
        }
        String date = Objects.toString(form.getDebitRequestDate(), "").trim();
        try {
            Integer.parseInt(date);
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("BC debit request date is malformed ["
                    + LogSafe.sanitizeForDisplay(date) + "]", invalid);
        }
        return constructOriginalMSPNumber(centre, form.getDebitRequestSeqNum(), date);
    }

    /** Only a transition to Bill Patient can replace the submitted fee with a private fee. */
    private void applyFee(BillingReProcessBill2Form form, String status, Billingmaster claim) {
        String previous = claim.getBillingstatus().trim();
        String code = form.getService_code();
        String privateFee = null;
        BigDecimal gst = null;
        if (MSPReconcile.BILLPATIENT.equals(status) && !status.equals(previous)
                && !MSPReconcile.PAIDPRIVATE.equals(previous)) {
            privateFee = getPrivateCodePrice(code);
            if (privateFee != null) {
                code = "A" + code;
                gst = gstPercentFor(code, form.getServiceDate());
            }
        }
        claim.setBillingCode(code);
        claim.setBillAmount(feeAmount(form.getPaymentMode(), privateFee, form.getBillingUnit(), gst,
                request.getParameter(BILL_CHECK_PARAM) == null ? request.getParameter("billingAmount") : null, form.getBillingAmount()));
    }

    private void archiveLine(BillingReProcessBill2Form form, Billingmaster claim) {
        BillingHistoryDAO history = new BillingHistoryDAO();
        String number = form.getBillingmasterNo();
        String adjustment = form.getAdjAmount();
        if (adjustment == null || adjustment.isEmpty()) {
            history.createBillingHistoryArchive(number);
            return;
        }
        double amount;
        try {
            amount = Math.abs(Double.parseDouble(adjustment));
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("Invalid BC billing adjustment", invalid);
        }
        if (!Double.isFinite(amount)) {
            throw new IllegalArgumentException("Invalid BC billing adjustment");
        }
        if ("1".equals(form.getAdjType())) {
            amount = -amount;
        }
        history.createBillingHistoryArchive(number, amount, MSPReconcile.PAYTYPE_IA);
        msp.settleIfBalanced(number, claim::setBillingstatus);
    }

    private static void saveNotes(BillingReProcessBill2Form form, LoggedInInfo user) {
        String number = form.getBillingmasterNo();
        String correspondence = form.getCorrespondenceCode();
        if ("N".equals(correspondence) || "B".equals(correspondence)) {
            new MSPBillingNote().addNote(number, user.getLoggedInProviderNo(), form.getNotes());
        }
        String message = form.getMessageNotes();
        if (message != null) {
            BillingNote notes = new BillingNote();
            if (notes.hasNote(number) || !message.trim().isEmpty()) {
                notes.addNote(number, user.getLoggedInProviderNo(), message);
            }
        }
    }

    /** The bill being saved, with the patient and invoice number it is stored under. */
    record StoredBill(Billingmaster billingmaster, Billing bill, String demographicNo, String billNumber) { }

    /**
     * Loads the bill to save by its billingmaster number alone. The patient and the invoice are
     * always the stored bill's own, as in the mass edit, never the copies the adjust bill page
     * carries in hidden fields.
     *
     * @return the bill, or {@code null} when no BC bill has that number
     */
    StoredBill storedBill(String number) {
        int claimNumber = Integer.parseInt(number);
        Integer invoiceNumber = billingmasterDAO.invoiceNumberForClaim(claimNumber);
        if (invoiceNumber == null) {
            return null;
        }
        // Match export and WorkSafeBC lock order. Recheck membership after waiting for the locks.
        Billing bill = billingDao.findForUpdate(invoiceNumber);
        Billingmaster billingmaster = billingmasterDAO.lockForRemittance(claimNumber);
        if (bill == null || billingmaster == null || billingmaster.getBillingNo() != invoiceNumber) {
            return null;
        }
        PatientRecordAccess.require(securityInfoManager, LoggedInInfo.getLoggedInInfoFromSession(request),
                String.valueOf(bill.getDemographicNo()), "_billing", "w");
        return new StoredBill(billingmaster, bill, String.valueOf(bill.getDemographicNo()),
                String.valueOf(billingmaster.getBillingNo()));
    }

    /** Whether every bill named for saving is a number, so a bad post is a 400, not a 500. */
    private boolean saveTargetsAreWellFormed(boolean massEdit) {
        if (!massEdit) {
            // History and notes use the bound number. It must identify the same row as the POST.
            return request.getParameter("billingmasterNo").equals(billingmasterNo)
                    && BILL_NUMBER.matcher(billingmasterNo).matches();
        }
        java.util.Set<Integer> claims = new java.util.HashSet<>();
        for (String billCheck : request.getParameterValues(BILL_CHECK_PARAM)) {
            if (billCheck == null || !BILL_CHECK.matcher(billCheck).matches()
                    || !claims.add(Integer.valueOf(billCheck.substring(billCheck.indexOf('_') + 1)))) {
                return false;
            }
        }
        return true;
    }

    /**
     * The adjust bill page's fields, as Struts bound them to this action's own setters. That page
     * posts plain names ({@code billingmasterNo}, {@code providerNo}, {@code messageNotes}, ...);
     * nothing posts {@code form.*}. The page's hidden {@code demoNo} and {@code billNumber} are
     * left out on purpose: the save takes both from the stored bill ({@link #storedBill}).
     */
    BillingReProcessBill2Form submittedForm() {
        BillingReProcessBill2Form submitted = new BillingReProcessBill2Form();
        submitted.setBillingmasterNo(billingmasterNo);
        submitted.setInsurerCode(insurerCode);
        submitted.setProviderNo(provider_no);
        submitted.setDependentNo(dependentNo);
        submitted.setAfterHours(afterHours);
        submitted.setStatus(status);
        // A script-driven submit sends no button; the save compares it with the SUBMIT_* values.
        submitted.setSubmit(submit == null ? "" : submit);
        submitted.setLocationVisit(locationVisit);
        submitted.setAnatomicalArea(anatomicalArea);
        submitted.setNewProgram(newProgram);
        submitted.setService_code(service_code);
        submitted.setBilling_unit(billing_unit);
        submitted.setBilling_amount(billing_amount);
        submitted.setBillingUnit(billingUnit);
        submitted.setBillingAmount(billingAmount);
        submitted.setDx1(dx1);
        submitted.setDx2(dx2);
        submitted.setDx3(dx3);
        submitted.setPaymentMode(paymentMode);
        submitted.setSubmissionCode(submissionCode);
        submitted.setServiceDate(serviceDate);
        submitted.setServiceToDay(serviceToDay);
        submitted.setServiceLocation(serviceLocation);
        submitted.setReferalPracCD1(referalPracCD1);
        submitted.setReferalPrac1(referalPrac1);
        submitted.setReferalPracCD2(referalPracCD2);
        submitted.setReferalPrac2(referalPrac2);
        submitted.setTimeCallRec(timeCallRec);
        submitted.setStartTime(startTime);
        submitted.setFinishTime(finishTime);
        submitted.setCorrespondenceCode(correspondenceCode);
        submitted.setMvaClaim(mvaClaim);
        submitted.setShortComment(shortComment);
        submitted.setIcbcClaim(icbcClaim);
        submitted.setFacilityNum(facilityNum);
        submitted.setFacilitySubNum(facilitySubNum);
        submitted.setNotes(notes);
        submitted.setDependent(dependent);
        submitted.setMessageNotes(messageNotes);
        submitted.setDebitRequestSeqNum(debitRequestSeqNum);
        submitted.setDebitRequestDate(debitRequestDate);
        submitted.setAdjAmount(adjAmount);
        submitted.setAdjType(adjType);
        return submitted;
    }


    /**
     * The line amount to store.
     *
     * <p>The submitted amount is the editor's total ({@code adjustBill.jsp} {@code calculateFee}):
     * the unit fee times the units, plus GST when the code carries it. When the bill has just been
     * switched to Bill Patient, that total was worked out from the MSP fee, so the line is worked
     * out again the same way from the private unit fee.</p>
     *
     * @param paymentMode the form's payment mode; {@code E} stores no amount
     * @param privateFee  the private unit fee, or {@code null} to keep the submitted total
     * @param units       the billed units; blank counts as one
     * @param gstPercent  GST to add to a private line, or {@code null} when the code carries none
     * @param submitted   the posted total
     * @param formAmount  the bound form's total, used when nothing was posted
     * @return the amount at two decimal places
     * @throws NumberFormatException if an amount or the units is not a plain decimal
     */
    static String feeAmount(String paymentMode, String privateFee, String units, BigDecimal gstPercent,
                            String submitted, String formAmount) {
        if ("E".equals(paymentMode)) return "0.00";
        if (privateFee != null) {
            BigDecimal line = plainDecimal(privateFee)
                    .multiply(StringUtils.isNullOrEmpty(units) ? BigDecimal.ONE : plainDecimal(units));
            if (gstPercent != null && gstPercent.signum() > 0) {
                line = line.add(line.multiply(gstPercent).movePointLeft(2));
            }
            return line.setScale(2, RoundingMode.HALF_UP).toPlainString();
        }
        String amount = StringUtils.isNullOrEmpty(submitted) ? formAmount : submitted;
        if (StringUtils.isNullOrEmpty(amount)) return "0.00";
        return plainDecimal(amount).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    /** The fee fields are ordinary decimal amounts. Avoid expanding exponent notation. */
    private static BigDecimal plainDecimal(String amount) {
        if (amount.indexOf('E') >= 0 || amount.indexOf('e') >= 0) {
            throw new NumberFormatException("Expected a decimal billing amount");
        }
        return new BigDecimal(amount.trim());
    }

    /**
     * GST for a private code, as the bill editor applies it: the clinic's current rate when the
     * code's fee schedule entry in force on the service date is GST-flagged.
     */
    private BigDecimal gstPercentFor(String privateCode, String serviceDate) {
        java.util.Date date = MyDateFormat.getSysDate(serviceDate);
        if (date == null) return null;
        var dao = SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.BillingServiceDao.class);
        boolean flagged = dao.findGst(privateCode, date).stream()
                .anyMatch(service -> Boolean.TRUE.equals(service.getGstFlag()));
        return flagged ? SpringUtils.getBean(io.github.carlos_emr.carlos.billings.ca.service.GstSettingsService.class)
                .getCurrentPercent() : null;
    }

    private String getPrivateCodePrice(String billingServiceCode) {
        return LegacyReadResult.orNull(() -> SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.BillingServiceDao.class)
                .findFirstPrice("A" + billingServiceCode));
    }

    public String constructOriginalMSPNumber(String dataCenterNum, String seqNum,
                                             String dateRecieved) {
        String retval = "";

        retval = Misc.forwardZero(dataCenterNum, 5) + Misc.forwardZero(seqNum, 7) +
                Misc.forwardZero(dateRecieved, 8);
        return retval;
    }

    public String getDebitRequestSeqNum(String str) {
        return (str == null || str.length() < 12) ? "" : str.substring(5, 12);
    }

    public String getDebitRequestDate(String str) {
        return (str == null || str.length() < 20) ? "" : str.substring(12, 20);
    }

    public BillingReProcessBill2Form createBillingReProcessBillForm(String billingMasterNo, BillingmasterDAO billingmasterDAO, HttpServletRequest request) {
        MSPReconcile msp = new MSPReconcile();
        Properties allFields = msp.getBillingMasterRecord(billingMasterNo);

        Billingmaster billingMaster = billingmasterDAO.getBillingMasterByBillingMasterNo(billingMasterNo);
        Billing bill = billingmasterDAO.getBilling(billingMaster.getBillingNo());

//        boolean reProcessBCP = request.getParameter("hiddenFilterType") != null && request.getParameter("hiddenFilterType").equals("BCP");

        BillingReProcessBill2Form billingReProcessBillForm = new BillingReProcessBill2Form();
        billingReProcessBillForm.setBillingmasterNo(String.valueOf(billingMasterNo));
        billingReProcessBillForm.setInsurerCode(allFields.getProperty("oinInsurerCode"));
        billingReProcessBillForm.setProviderNo(bill.getProviderNo());
        billingReProcessBillForm.setDemoNo(String.valueOf(bill.getDemographicNo()));
        billingReProcessBillForm.setDependentNo(allFields.getProperty("dependentNum"));
        billingReProcessBillForm.setAfterHours(allFields.getProperty("afterHour"));
        billingReProcessBillForm.setService_code(allFields.getProperty("billingCode"));

        billingReProcessBillForm.setStatus("");

        billingReProcessBillForm.setBillNumber(allFields.getProperty("billingNo"));
        billingReProcessBillForm.setAnatomicalArea(allFields.getProperty("anatomicalArea"));
        billingReProcessBillForm.setNewProgram(allFields.getProperty("newProgram"));
        billingReProcessBillForm.setBilling_unit(allFields.getProperty("billingUnit"));
        billingReProcessBillForm.setBillingUnit(allFields.getProperty("billingUnit"));
        billingReProcessBillForm.setBillingAmount(allFields.getProperty("billAmount"));


        billingReProcessBillForm.setDx1(allFields.getProperty("dxCode1"));
        billingReProcessBillForm.setDx2(allFields.getProperty("dxCode2"));
        billingReProcessBillForm.setDx3(allFields.getProperty("dxCode3"));
        billingReProcessBillForm.setPaymentMode(allFields.getProperty("paymentMode"));
        billingReProcessBillForm.setSubmissionCode(allFields.getProperty("submissionCode"));
        billingReProcessBillForm.setServiceDate(allFields.getProperty("serviceDate"));
        billingReProcessBillForm.setServiceToDay(allFields.getProperty("serviceToDay"));
        billingReProcessBillForm.setServiceLocation(allFields.getProperty("serviceLocation"));
        billingReProcessBillForm.setReferalPracCD1(allFields.getProperty("referralFlag1"));
        billingReProcessBillForm.setReferalPrac1(allFields.getProperty("referralNo1"));
        billingReProcessBillForm.setReferalPracCD2(allFields.getProperty("referralFlag2"));
        billingReProcessBillForm.setReferalPrac2(allFields.getProperty("referralNo2"));
        billingReProcessBillForm.setTimeCallRec(allFields.getProperty("timeCall"));
        billingReProcessBillForm.setCorrespondenceCode(allFields.getProperty("correspondenceCode"));
        billingReProcessBillForm.setMvaClaim(allFields.getProperty("mvaClaimCode"));
        billingReProcessBillForm.setIcbcClaim(allFields.getProperty("icbcClaimNo"));

        billingReProcessBillForm.setFacilityNum(billingMaster.getFacilityNo());
        billingReProcessBillForm.setFacilitySubNum(billingMaster.getFacilitySubNo());

        MSPBillingNote billingNote = new MSPBillingNote();
        String corrNote = billingNote.getNote(billingMasterNo);

        billingReProcessBillForm.setNotes(corrNote);

        BillingNote bNote = new BillingNote();
        String messageNotes = bNote.getNote(billingMasterNo);

        billingReProcessBillForm.setMessageNotes(messageNotes);

        billingReProcessBillForm.setStartTime(allFields.getProperty("serviceStartTime"));
        billingReProcessBillForm.setFinishTime(allFields.getProperty("serviceEndTime"));
        billingReProcessBillForm.setSubmit(request.getParameter("submitOperation") != null ? request.getParameter("submitOperation") : "");
        billingReProcessBillForm.setLocationVisit(allFields.getProperty("clarificationCode"));
        billingReProcessBillForm.setService_code(allFields.getProperty("billingCode"));
        billingReProcessBillForm.setBilling_amount(allFields.getProperty("bilAmount"));
        billingReProcessBillForm.setShortComment(allFields.getProperty("claimComment"));

        billingReProcessBillForm.setDependent(null);

        billingReProcessBillForm.setDebitRequestSeqNum(getDebitRequestSeqNum(allFields.getProperty("originalClaim")));
        billingReProcessBillForm.setDebitRequestDate(getDebitRequestDate(allFields.getProperty("originalClaim")));

        billingReProcessBillForm.setAdjAmount("");
        billingReProcessBillForm.setAdjType(null);

        return billingReProcessBillForm;
    }

    BillingReProcessBill2Form massEditForm(StoredBill stored) {
        Billingmaster billingMaster = stored.billingmaster();
        String billingMasterNo = String.valueOf(billingMaster.getBillingmasterNo());
        Properties allFields = MSPReconcile.claimFields(billingMaster);
        Billing bill = stored.bill();

        BillingReProcessBill2Form billingReProcessBillForm = new BillingReProcessBill2Form();
        billingReProcessBillForm.setBillingmasterNo(String.valueOf(billingMasterNo));
        billingReProcessBillForm.setInsurerCode(allFields.getProperty("oinInsurerCode"));
        billingReProcessBillForm.setProviderNo(bill.getProviderNo());
        billingReProcessBillForm.setDemoNo(String.valueOf(bill.getDemographicNo()));
        billingReProcessBillForm.setDependentNo(allFields.getProperty("dependentNum"));
        billingReProcessBillForm.setAfterHours(allFields.getProperty("afterHour"));
        billingReProcessBillForm.setService_code(allFields.getProperty("billingCode"));

        billingReProcessBillForm.setStatus("");

        billingReProcessBillForm.setBillNumber(allFields.getProperty("billingNo"));
        billingReProcessBillForm.setAnatomicalArea(allFields.getProperty("anatomicalArea"));
        billingReProcessBillForm.setNewProgram(allFields.getProperty("newProgram"));
        billingReProcessBillForm.setBilling_unit(allFields.getProperty("billingUnit"));
        billingReProcessBillForm.setBillingUnit(allFields.getProperty("billingUnit"));
        billingReProcessBillForm.setBillingAmount(allFields.getProperty("billAmount"));


        billingReProcessBillForm.setDx1(allFields.getProperty("dxCode1"));
        billingReProcessBillForm.setDx2(allFields.getProperty("dxCode2"));
        billingReProcessBillForm.setDx3(allFields.getProperty("dxCode3"));
        billingReProcessBillForm.setPaymentMode(allFields.getProperty("paymentMode"));
        billingReProcessBillForm.setSubmissionCode(allFields.getProperty("submissionCode"));
        billingReProcessBillForm.setServiceDate(allFields.getProperty("serviceDate"));
        billingReProcessBillForm.setServiceToDay(allFields.getProperty("serviceToDay"));
        billingReProcessBillForm.setServiceLocation(allFields.getProperty("serviceLocation"));
        billingReProcessBillForm.setReferalPracCD1(allFields.getProperty("referralFlag1"));
        billingReProcessBillForm.setReferalPrac1(allFields.getProperty("referralNo1"));
        billingReProcessBillForm.setReferalPracCD2(allFields.getProperty("referralFlag2"));
        billingReProcessBillForm.setReferalPrac2(allFields.getProperty("referralNo2"));
        billingReProcessBillForm.setTimeCallRec(allFields.getProperty("timeCall"));
        billingReProcessBillForm.setCorrespondenceCode(allFields.getProperty("correspondenceCode"));
        billingReProcessBillForm.setMvaClaim(allFields.getProperty("mvaClaimCode"));
        billingReProcessBillForm.setIcbcClaim(allFields.getProperty("icbcClaimNo"));

        billingReProcessBillForm.setFacilityNum(billingMaster.getFacilityNo());
        billingReProcessBillForm.setFacilitySubNum(billingMaster.getFacilitySubNo());

        billingReProcessBillForm.setStartTime(allFields.getProperty("serviceStartTime"));
        billingReProcessBillForm.setFinishTime(allFields.getProperty("serviceEndTime"));
        billingReProcessBillForm.setSubmit(request.getParameter("submitOperation") != null ? request.getParameter("submitOperation") : "");
        billingReProcessBillForm.setLocationVisit(allFields.getProperty("clarificationCode"));
        billingReProcessBillForm.setService_code(allFields.getProperty("billingCode"));
        billingReProcessBillForm.setBilling_amount(allFields.getProperty("bilAmount"));
        billingReProcessBillForm.setShortComment(allFields.getProperty("claimComment"));

        billingReProcessBillForm.setDependent(null);

        billingReProcessBillForm.setDebitRequestSeqNum(getDebitRequestSeqNum(allFields.getProperty("originalClaim")));
        billingReProcessBillForm.setDebitRequestDate(getDebitRequestDate(allFields.getProperty("originalClaim")));

        billingReProcessBillForm.setAdjAmount("");
        billingReProcessBillForm.setAdjType(null);

        return billingReProcessBillForm;
    }

    private String billingmasterNo = null;
    private String insurerCode = null;
    private String provider_no = null;
    private String demoNo = null;
    private String dependentNo = null;
    private String afterHours = null;
    private String status = null;
    private String submit = null;
    private String billNumber = null;

    private String locationVisit = null;
    private String anatomicalArea = null;
    private String newProgram = null;
    private String service_code = null;
    private String billing_unit = null;
    private String billing_amount = null;
    private String billingUnit = null;
    private String billingAmount = null;
    private String dx1 = null;
    private String dx2 = null;
    private String dx3 = null;

    private String paymentMode = null;
    private String submissionCode = null;
    private String serviceDate = null;
    private String serviceToDay = null;
    private String serviceLocation = null;
    private String referalPracCD1 = null;
    private String referalPrac1 = null;
    private String referalPracCD2 = null;
    private String referalPrac2 = null;


    private String timeCallRec = null;
    private String startTime = null;
    private String finishTime = null;
    private String correspondenceCode = null;
    private String mvaClaim = null;
    private String shortComment = null;
    private String icbcClaim = null;
    private String facilityNum = null;
    private String facilitySubNum = null;

    private String notes = null;
    private String dependent = null;

    private String messageNotes = null;

    private String debitRequestSeqNum = null;
    private String debitRequestDate = null;
    private String adjAmount;
    private String adjType;

    public String getBillingmasterNo() {
        return billingmasterNo;
    }

    @StrutsParameter
    public void setBillingmasterNo(String billingmasterNo) {
        this.billingmasterNo = billingmasterNo;
    }

    public String getInsurerCode() {
        return insurerCode;
    }

    @StrutsParameter
    public void setInsurerCode(String insurerCode) {
        this.insurerCode = insurerCode;
    }

    public String getProvider_no() {
        return provider_no;
    }

    @StrutsParameter
    public void setProvider_no(String provider_no) {
        this.provider_no = provider_no;
    }

    /** The adjust bill page's billing physician select is named {@code providerNo}. */
    @StrutsParameter
    public void setProviderNo(String providerNo) {
        this.provider_no = providerNo;
    }

    public String getDemoNo() {
        return demoNo;
    }

    @StrutsParameter
    public void setDemoNo(String demoNo) {
        this.demoNo = demoNo;
    }

    public String getDependentNo() {
        return dependentNo;
    }

    @StrutsParameter
    public void setDependentNo(String dependentNo) {
        this.dependentNo = dependentNo;
    }

    public String getAfterHours() {
        return afterHours;
    }

    @StrutsParameter
    public void setAfterHours(String afterHours) {
        this.afterHours = afterHours;
    }

    public String getStatus() {
        return status;
    }

    @StrutsParameter
    public void setStatus(String status) {
        this.status = status;
    }

    public String getSubmit() {
        return submit;
    }

    @StrutsParameter
    public void setSubmit(String submit) {
        this.submit = submit;
    }

    public String getBillNumber() {
        return billNumber;
    }

    @StrutsParameter
    public void setBillNumber(String billNumber) {
        this.billNumber = billNumber;
    }

    public String getLocationVisit() {
        return locationVisit;
    }

    @StrutsParameter
    public void setLocationVisit(String locationVisit) {
        this.locationVisit = locationVisit;
    }

    public String getAnatomicalArea() {
        return anatomicalArea;
    }

    @StrutsParameter
    public void setAnatomicalArea(String anatomicalArea) {
        this.anatomicalArea = anatomicalArea;
    }

    public String getNewProgram() {
        return newProgram;
    }

    @StrutsParameter
    public void setNewProgram(String newProgram) {
        this.newProgram = newProgram;
    }

    public String getService_code() {
        return service_code;
    }

    @StrutsParameter
    public void setService_code(String service_code) {
        this.service_code = service_code;
    }

    public String getBilling_unit() {
        return billing_unit;
    }

    @StrutsParameter
    public void setBilling_unit(String billing_unit) {
        this.billing_unit = billing_unit;
    }

    public String getBilling_amount() {
        return billing_amount;
    }

    @StrutsParameter
    public void setBilling_amount(String billing_amount) {
        this.billing_amount = billing_amount;
    }

    public String getBillingUnit() {
        return billingUnit;
    }

    @StrutsParameter
    public void setBillingUnit(String billingUnit) {
        this.billingUnit = billingUnit;
    }

    public String getBillingAmount() {
        return billingAmount;
    }

    @StrutsParameter
    public void setBillingAmount(String billingAmount) {
        this.billingAmount = billingAmount;
    }

    public String getDx1() {
        return dx1;
    }

    @StrutsParameter
    public void setDx1(String dx1) {
        this.dx1 = dx1;
    }

    public String getDx2() {
        return dx2;
    }

    @StrutsParameter
    public void setDx2(String dx2) {
        this.dx2 = dx2;
    }

    public String getDx3() {
        return dx3;
    }

    @StrutsParameter
    public void setDx3(String dx3) {
        this.dx3 = dx3;
    }

    public String getPaymentMode() {
        return paymentMode;
    }

    @StrutsParameter
    public void setPaymentMode(String paymentMode) {
        this.paymentMode = paymentMode;
    }

    public String getSubmissionCode() {
        return submissionCode;
    }

    @StrutsParameter
    public void setSubmissionCode(String submissionCode) {
        this.submissionCode = submissionCode;
    }

    public String getServiceDate() {
        return serviceDate;
    }

    @StrutsParameter
    public void setServiceDate(String serviceDate) {
        this.serviceDate = serviceDate;
    }

    public String getServiceToDay() {
        return serviceToDay;
    }

    @StrutsParameter
    public void setServiceToDay(String serviceToDay) {
        this.serviceToDay = serviceToDay;
    }

    public String getServiceLocation() {
        return serviceLocation;
    }

    @StrutsParameter
    public void setServiceLocation(String serviceLocation) {
        this.serviceLocation = serviceLocation;
    }

    public String getReferalPracCD1() {
        return referalPracCD1;
    }

    @StrutsParameter
    public void setReferalPracCD1(String referalPracCD1) {
        this.referalPracCD1 = referalPracCD1;
    }

    public String getReferalPrac1() {
        return referalPrac1;
    }

    @StrutsParameter
    public void setReferalPrac1(String referalPrac1) {
        this.referalPrac1 = referalPrac1;
    }

    public String getReferalPracCD2() {
        return referalPracCD2;
    }

    @StrutsParameter
    public void setReferalPracCD2(String referalPracCD2) {
        this.referalPracCD2 = referalPracCD2;
    }

    public String getReferalPrac2() {
        return referalPrac2;
    }

    @StrutsParameter
    public void setReferalPrac2(String referalPrac2) {
        this.referalPrac2 = referalPrac2;
    }

    public String getTimeCallRec() {
        return timeCallRec;
    }

    @StrutsParameter
    public void setTimeCallRec(String timeCallRec) {
        this.timeCallRec = timeCallRec;
    }

    public String getStartTime() {
        return startTime;
    }

    @StrutsParameter
    public void setStartTime(String startTime) {
        this.startTime = startTime;
    }

    public String getFinishTime() {
        return finishTime;
    }

    @StrutsParameter
    public void setFinishTime(String finishTime) {
        this.finishTime = finishTime;
    }

    public String getCorrespondenceCode() {
        return correspondenceCode;
    }

    @StrutsParameter
    public void setCorrespondenceCode(String correspondenceCode) {
        this.correspondenceCode = correspondenceCode;
    }

    public String getMvaClaim() {
        return mvaClaim;
    }

    @StrutsParameter
    public void setMvaClaim(String mvaClaim) {
        this.mvaClaim = mvaClaim;
    }

    public String getShortComment() {
        return shortComment;
    }

    @StrutsParameter
    public void setShortComment(String shortComment) {
        this.shortComment = shortComment;
    }

    public String getIcbcClaim() {
        return icbcClaim;
    }

    @StrutsParameter
    public void setIcbcClaim(String icbcClaim) {
        this.icbcClaim = icbcClaim;
    }

    public String getFacilityNum() {
        return facilityNum;
    }

    @StrutsParameter
    public void setFacilityNum(String facilityNum) {
        this.facilityNum = facilityNum;
    }

    public String getFacilitySubNum() {
        return facilitySubNum;
    }

    @StrutsParameter
    public void setFacilitySubNum(String facilitySubNum) {
        this.facilitySubNum = facilitySubNum;
    }

    public String getNotes() {
        return notes;
    }

    @StrutsParameter
    public void setNotes(String notes) {
        this.notes = notes;
    }

    public String getDependent() {
        return dependent;
    }

    @StrutsParameter
    public void setDependent(String dependent) {
        this.dependent = dependent;
    }

    public String getMessageNotes() {
        return messageNotes;
    }

    @StrutsParameter
    public void setMessageNotes(String messageNotes) {
        this.messageNotes = messageNotes;
    }

    public String getDebitRequestSeqNum() {
        return debitRequestSeqNum;
    }

    @StrutsParameter
    public void setDebitRequestSeqNum(String debitRequestSeqNum) {
        this.debitRequestSeqNum = debitRequestSeqNum;
    }

    public String getDebitRequestDate() {
        return debitRequestDate;
    }

    @StrutsParameter
    public void setDebitRequestDate(String debitRequestDate) {
        this.debitRequestDate = debitRequestDate;
    }

    public String getAdjAmount() {
        return adjAmount;
    }

    @StrutsParameter
    public void setAdjAmount(String adjAmount) {
        this.adjAmount = adjAmount;
    }

    public String getAdjType() {
        return adjType;
    }

    @StrutsParameter
    public void setAdjType(String adjType) {
        this.adjType = adjType;
    }
}
