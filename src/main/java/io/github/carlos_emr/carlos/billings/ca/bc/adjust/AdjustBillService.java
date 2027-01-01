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
 * Modifications by CARLOS Contributors, 2026: rewritten from BillingReProcessBillController.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.adjust;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingNoteDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BillingNotes;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPBillingNote;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcile;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanClaimFields;
import io.github.carlos_emr.carlos.billings.ca.bc.adjust.BillNotSavedException.Reason;
import io.github.carlos_emr.carlos.billings.ca.bc.adjust.BillOperation.StatusChange;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillingDates;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingFormData;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingHistoryDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingNote;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcFeeResolver;
import io.github.carlos_emr.carlos.billings.ca.service.GstSettingsService;
import io.github.carlos_emr.carlos.billings.ca.service.LegacyBillingCorrectionVersion;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/**
 * Corrects claims of BC, one with what was typed on Adjust Bill or several from Bill Status with what they hold. One
 * transaction holds all of a save. It locks a claim before it reads it, and one refused claim undoes the others.
 *
 * @since 2003-03-14
 */
@Service
public class AdjustBillService {

    private static final Logger LOG = MiscUtils.getLogger();
    /** The type of the note that goes to MSP; the note of the clinic has the default type. */
    private static final Integer CORRESPONDENCE = 1;

    private final BillingDao invoices;
    private final BillingmasterDAO claims;
    private final BillingNoteDao notes;
    private final DemographicManager patients;
    private final BcFeeResolver fees;
    private final GstSettingsService taxes;
    private final SecurityInfoManager rights;

    public AdjustBillService(@Qualifier("billingBCDaoImpl") BillingDao invoices, @Qualifier("billingmasterDAO") BillingmasterDAO claims,
            BillingNoteDao notes, DemographicManager patients, BcFeeResolver fees, GstSettingsService taxes, SecurityInfoManager rights) {
        this.invoices = invoices;
        this.claims = claims;
        this.notes = notes;
        this.patients = patients;
        this.fees = fees;
        this.taxes = taxes;
        this.rights = rights;
    }

    /** A claim and its invoice, both locked. */
    private record Line(Billingmaster claim, Billing invoice) {

        String number() {
            return Integer.toString(claim.getBillingmasterNo());
        }

        BillNotSavedException notSaved(Reason reason) {
            return new BillNotSavedException(reason, claim.getBillingNo());
        }
    }

    /**
     * Saves what was typed on Adjust Bill.
     *
     * @throws BillNotSavedException if the claim changed since it was opened, or cannot be stored like this
     */
    @Transactional
    public void save(AdjustBillForm form, BillOperation operation, LoggedInInfo user) {
        Line line = lock(form.claim(), user).orElseThrow(() -> new BillNotSavedException(Reason.NO_SUCH_BILL, 0));
        if (!currentVersion(line).equals(form.correctionVersion())) {
            throw line.notSaved(Reason.STALE);
        }
        StatusChange change = operation.changeFor(form.status());
        correct(line, change, form.insurerCode(), form.serviceDate(), user, () -> enter(form, change, line));
        archive(form.adjustment(), line);
        changeInvoiceStatus(line, change);
        saveNotes(form, line, user);
    }

    /**
     * Resubmits or settles the claims that were ticked on Bill Status, all or none.
     *
     * @throws BillNotSavedException with the invoice that stopped the save
     */
    @Transactional
    public void saveSelected(SelectedBillsForm form, BillOperation operation, LoggedInInfo user) {
        StatusChange change = operation.changeFor("");
        for (SelectedBillsForm.Selected selected : form.claims()) {
            Line line = lock(selected.claim(), user).filter(found -> found.claim().getBillingNo() == selected.invoice())
                    .orElseThrow(() -> new BillNotSavedException(Reason.NO_SUCH_BILL, selected.invoice()));
            Billingmaster claim = line.claim();
            correct(line, change, claim.getOinInsurerCode(), claim.getServiceDate(), user, () -> {
                enterReference(claim.getSubmissionCode(), DebitReference.of(claim.getOriginalClaim()), line);
                enterAmount(line, claim.getBillAmount());
            });
            // Bill Status shows no notes, so nothing is written about them here.
            archive(null, line);
            changeInvoiceStatus(line, change);
        }
    }

    private Optional<Line> lock(int number, LoggedInInfo user) {
        Integer invoiceNumber = claims.invoiceNumberForClaim(number);
        if (invoiceNumber == null) {
            return Optional.empty();
        }
        // The export and the WorkSafeBC pages lock in this order too. The claim can have moved while this waited.
        Billing invoice = invoices.findForUpdate(invoiceNumber);
        Billingmaster claim = claims.lockForRemittance(number);
        if (invoice == null || claim == null || claim.getBillingNo() != invoiceNumber) {
            return Optional.empty();
        }
        PatientRecordAccess.require(rights, user, String.valueOf(invoice.getDemographicNo()), "_billing", "w");
        return Optional.of(new Line(claim, invoice));
    }

    private String currentVersion(Line line) {
        Integer number = Integer.valueOf(line.claim().getBillingmasterNo());
        return LegacyBillingCorrectionVersion.bcAdjustment(line.invoice(), line.claim(),
                text(notes.lockSingleNote(number, CORRESPONDENCE)), text(notes.lockSingleNote(number, BillingNotes.DEFAULT_NOTE_TYPE)));
    }

    private static String text(BillingNotes note) {
        return note == null ? "" : note.getNote();
    }

    /**
     * What both pages do with a claim.
     *
     * @param insurer the insurer that was chosen, or the stored one
     * @param day     the day of the service as it was typed, or the stored one
     * @param typed   enters the rest, before the status of the claim changes
     */
    private void correct(Line line, StatusChange change, String insurer, String day, LoggedInInfo user, Runnable typed) {
        Billingmaster claim = line.claim();
        Billing invoice = line.invoice();
        Demographic patient = patients.getDemographic(user, String.valueOf(invoice.getDemographicNo()));
        // The next Teleplan file takes the claim: BillingmasterDAO#lockTeleplanClaims reads these statuses.
        boolean sent = isOpen(StringUtils.isEmpty(change.claim()) ? claim.getBillingstatus().trim() : change.claim());
        String serviceDate = serviceDate(day, claim.getServiceDate());
        boolean namesOneDay = serviceDate != null && BcBillingDates.compactOrNull(serviceDate) != null;
        if (serviceDate == null || (sent && !namesOneDay)) {
            throw line.notSaved(Reason.SERVICE_DATE);
        }
        ClaimCoverage coverage = ClaimCoverage.of(patient, insurer, claim);
        if (sent && !coverage.namesPatient()) {
            throw line.notSaved(coverage.isInstitutional() ? Reason.INSTITUTIONAL_NUMBER : Reason.HEALTH_NUMBER);
        }

        claim.setServiceDate(serviceDate);
        typed.run();
        coverage.enter(patient, claim);
        claim.setDatacenter(dataCentre());
        claim.setExtendedSubmissionCode("");
        claim.setDxExpansion("");
        claim.setReferralFlag1(TeleplanClaimFields.referralType(claim.getReferralFlag1(), claim.getReferralNo1()));
        claim.setReferralFlag2(TeleplanClaimFields.referralType(claim.getReferralFlag2(), claim.getReferralNo2()));
        if (namesOneDay) {
            invoice.setBillingDate(MyDateFormat.getSysDate(serviceDate));
        }
        changeClaimStatus(line, change);
        if (sent && MSPReconcile.BILLTYPE_WCB.equals(invoice.getBillingtype())) {
            openWorkSafeForm(line, patient);
        }
    }

    private static String dataCentre() {
        return CarlosProperties.getInstance().getProperty("dataCenterId");
    }

    /** The two statuses of a claim that waits for the next file. An open WorkSafeBC form has them too. */
    private static boolean isOpen(String status) {
        return MSPReconcile.NOTSUBMITTED.equals(status) || MSPReconcile.WCB.equals(status);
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

    private static void changeClaimStatus(Line line, StatusChange change) {
        if (StringUtils.isEmpty(change.claim())) {
            return;
        }
        Billing invoice = line.invoice();
        String type = invoice.getBillingtype();
        new MSPReconcile().updateBillingStatus(invoice, change.claim(), line.claim());
        // The status of a waiting MSP claim makes the invoice an MSP one. A waiting ICBC or WorkSafeBC claim shares
        // that status, so only a user who picks "Bill MSP" changes the type.
        if ((MSPReconcile.BILLTYPE_ICBC.equals(type) || MSPReconcile.BILLTYPE_WCB.equals(type))
                && MSPReconcile.NOTSUBMITTED.equals(change.claim()) && !change.choosesMsp()) {
            invoice.setBillingtype(type);
        }
    }

    private static void changeInvoiceStatus(Line line, StatusChange change) {
        if (change.invoice() != null) {
            line.invoice().setStatus(change.invoice());
        }
    }

    /**
     * Opens the form of a WorkSafeBC claim again, as the Teleplan correction page does. The file needs one open form
     * with the claim's service code, no other waiting claim on the invoice, and the health number of the chart. One
     * claim without them stops the whole file.
     */
    private void openWorkSafeForm(Line line, Demographic patient) {
        Billingmaster claim = line.claim();
        boolean anotherWaits = claims.lockClaimLines(claim.getBillingNo()).stream()
                .anyMatch(other -> other.getBillingmasterNo() != claim.getBillingmasterNo() && isOpen(other.getBillingstatus()));
        Integer formId = claims.lockWcbCorrectionFormId(claim.getBillingmasterNo());
        WCB form = formId == null ? null : claims.lockTeleplanForm(claim.getBillingNo(), formId);
        if (anotherWaits || form == null || !TeleplanClaimFields.isForServiceCode(form, claim)) {
            throw line.notSaved(Reason.WORK_SAFE_FORM);
        }
        // The chart can hold a corrected number since the form was written. The writer sends that number and stops at
        // another one on the form or the claim, where the version code of the chart would make it another one too.
        String number = Objects.toString(patient.getHin(), "").trim();
        form.setW_phn(number);
        if (claim.getPhn().startsWith(number)) {
            claim.setPhn(number);
        }
        if (!TeleplanClaimFields.namesWorker(patient, claim, form)) {
            throw line.notSaved(Reason.WORK_SAFE_NUMBER);
        }
        if (!isOpen(form.getStatus())) {
            form.setStatus(MSPReconcile.NOTSUBMITTED);
        }
    }

    private void enter(AdjustBillForm form, StatusChange change, Line line) {
        choosePhysician(form.physician(), line);
        Billingmaster claim = line.claim();
        claim.setDependentNum(form.dependentNo());
        claim.setBillingUnit(form.billingUnit());
        claim.setClarificationCode(form.clarificationCode().substring(0, 2));
        claim.setAnatomicalArea(form.anatomicalArea());
        claim.setAfterHour(form.afterHours());
        claim.setNewProgram(form.newProgram());
        claim.setPaymentMode(form.paymentMode());
        claim.setServiceToDay(form.serviceToDay());
        claim.setSubmissionCode(form.submissionCode());
        claim.setDxCode1(form.dx1());
        claim.setDxCode2(form.dx2());
        claim.setDxCode3(form.dx3());
        claim.setServiceLocation(form.serviceLocation());
        claim.setReferralFlag1(form.referralType1());
        claim.setReferralNo1(form.referralNumber1());
        claim.setReferralFlag2(form.referralType2());
        claim.setReferralNo2(form.referralNumber2());
        claim.setTimeCall(form.timeCalled());
        claim.setServiceStartTime(form.startTime());
        claim.setServiceEndTime(form.finishTime());
        claim.setCorrespondenceCode(form.correspondenceCode());
        claim.setClaimComment(form.claimComment());
        claim.setFacilityNo(form.facilityNumber());
        claim.setFacilitySubNo(form.facilitySubNumber());
        // Teleplan takes Y or N here. Anything else leaves the stored code.
        if ("Y".equals(form.mvaClaim()) || "N".equals(form.mvaClaim())) {
            claim.setMvaClaimCode(form.mvaClaim());
        }
        claim.setIcbcClaimNo(form.icbcClaim());
        chooseWorkSafeForm(form.workSafeForm(), claim);
        enterReference(form.submissionCode(), form.debit(), line);
        enterFee(form, change, line);
    }

    /** The claim keeps its payee and practitioner unless the user chose somebody else. */
    private static void choosePhysician(String chosen, Line line) {
        if (StringUtils.isBlank(chosen) || chosen.equals(line.invoice().getProviderNo())) {
            return;
        }
        var physicians = new BillingFormData();
        String payee = physicians.getGroupNo(chosen);
        String practitioner = physicians.getPracNo(chosen);
        if (StringUtils.isAnyBlank(payee, practitioner)) {
            throw line.notSaved(Reason.PHYSICIAN);
        }
        line.invoice().setProviderNo(chosen);
        line.invoice().setProviderOhipNo(practitioner);
        line.claim().setPayeeNo(payee);
        line.claim().setPractitionerNo(practitioner);
    }

    private static void chooseWorkSafeForm(String chosen, Billingmaster claim) {
        if (StringUtils.isEmpty(chosen)) {
            return;
        }
        try {
            claim.setWcbId(Integer.parseInt(chosen));
        } catch (NumberFormatException _) {
            LOG.warn("Ignoring an invalid WorkSafeBC form number during billing correction");
        }
    }

    private static void enterReference(String submissionCode, DebitReference debit, Line line) {
        if (DebitReference.isNeededFor(submissionCode) && !debit.hasDay()) {
            throw line.notSaved(Reason.VALUES);
        }
        line.claim().setOriginalClaim(debit.numberFor(submissionCode, dataCentre()));
    }

    /** Only a claim that becomes one for the patient to pay gets another fee than the page sent: the private one. */
    private void enterFee(AdjustBillForm form, StatusChange change, Line line) {
        Billingmaster claim = line.claim();
        claim.setBillingCode(form.serviceCode());
        String previous = claim.getBillingstatus().trim();
        boolean becomesPrivate = MSPReconcile.BILLPATIENT.equals(change.claim())
                && !List.of(MSPReconcile.BILLPATIENT, MSPReconcile.PAIDPRIVATE).contains(previous);
        Optional<BillingService> fee = becomesPrivate
                ? fees.privateFeeOn(form.serviceCode(), BcFeeResolver.dayOf(claim.getServiceDate())) : Optional.empty();
        if (fee.isEmpty()) {
            enterAmount(line, form.billingAmount());
            return;
        }
        BigDecimal tax = Boolean.TRUE.equals(fee.get().getGstFlag()) ? taxes.getCurrentPercent() : null;
        claim.setBillingCode("A" + form.serviceCode());
        try {
            claim.setBillAmount(LineAmount.ofPrivateFee(form.paymentMode(), Objects.toString(fee.get().getValue(), ""),
                    form.billingUnit(), tax));
        } catch (NumberFormatException _) {
            throw line.notSaved(Reason.VALUES);
        }
    }

    private static void enterAmount(Line line, String total) {
        try {
            line.claim().setBillAmount(LineAmount.entered(line.claim().getPaymentMode(), total));
        } catch (NumberFormatException _) {
            throw line.notSaved(Reason.VALUES);
        }
    }

    /** @param adjustment an internal adjustment, which can settle the claim; {@code null} for none */
    private void archive(Double adjustment, Line line) {
        // BillingHistoryDAO reads the snapshot with native SQL, which does not trigger a JPA flush.
        invoices.flush();
        BillingHistoryDAO history = new BillingHistoryDAO();
        if (adjustment == null) {
            history.createBillingHistoryArchive(line.number());
            return;
        }
        history.createBillingHistoryArchive(line.number(), adjustment.doubleValue(), MSPReconcile.PAYTYPE_IA);
        new MSPReconcile().settleIfBalanced(line.number(), line.claim()::setBillingstatus);
    }

    private void saveNotes(AdjustBillForm form, Line line, LoggedInInfo user) {
        String author = user.getLoggedInProviderNo();
        if ("N".equals(form.correspondenceCode()) || "B".equals(form.correspondenceCode())) {
            new MSPBillingNote(notes).addNote(line.number(), author, form.correspondenceNote());
        }
        String message = form.messageNotes();
        if (message != null) {
            BillingNote clinic = new BillingNote(notes, claims);
            // A blank text only empties a note that is there.
            if (clinic.hasNote(line.number()) || !message.isBlank()) {
                clinic.addNote(line.number(), author, message);
            }
        }
    }
}
