/**
 * Copyright (c) 2001-2002. Andromedia. All Rights Reserved.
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
 * This software was written for
 * Andromedia, to be provided as
 * part of the OSCAR McMaster
 * EMR System
 * <p>
 * Modifications by CARLOS Contributors, 2026: rewritten from TeleplanCorrectionWcbController.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.wcb;

import java.sql.Date;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Objects;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.WcbDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Wcb;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcile;
import io.github.carlos_emr.carlos.billings.ca.bc.WcbContactPhone;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingHistoryDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.service.LegacyBillingCorrectionVersion;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.providers.data.ProviderData;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Corrects a claim to WorkSafeBC: the claim, its invoice, its history and its report, all or nothing.
 *
 * @since 2004-03-10
 */
@Service
public class WcbCorrectionService {

    private final BillingDao invoices;
    private final WcbDao reports;
    private final DemographicManager patients;
    private final BillingmasterDAO claims;

    public WcbCorrectionService(@Qualifier("billingBCDaoImpl") BillingDao invoices, WcbDao reports, DemographicManager patients,
            @Qualifier("billingmasterDAO") BillingmasterDAO claims) {
        this.invoices = invoices;
        this.reports = reports;
        this.patients = patients;
        this.claims = claims;
    }

    /** The claim has another report than the page showed, or the page changed the code of another line. */
    public static final class ReportChangedException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        private ReportChangedException() {
            super("The report of the claim is another one");
        }
    }

    /**
     * @param settle whether the claim is settled with this
     * @throws ReportChangedException if the page has to be opened again
     */
    @Transactional
    public void save(WcbCorrectionForm form, boolean settle, LoggedInInfo user) {
        // The generation of claims takes the locks in this order too. The other order could stop both for each other.
        int number = Integer.parseInt(form.invoiceNumber());
        Billing invoice = invoices.findForUpdate(number);
        Billingmaster claim = claims.lockForRemittance(Integer.parseInt(form.claimNumber()));
        if (claim == null || claim.getBillingNo() != number) {
            throw new IllegalStateException("The WorkSafeBC claim no longer belongs to this invoice");
        }
        Wcb report = openedReport(form, claim);
        correctFeeItem(report, claim, form.feeItem(), form.extraFeeItem());
        if (claim.getBillingCode().equals(report.getFeeItem())) {
            report.setBillAmount(claim.getBillAmount());
        }
        boolean statusChanged = changeStatus(claim, settle ? MSPReconcile.SETTLED : form.status());
        statusChanged |= recordHistory(claim, form.adjustment());

        ProviderData physician = new ProviderData(form.physician());
        String payee = StringUtils.stripToEmpty(physician.getBilling_no());
        String practitioner = StringUtils.stripToEmpty(physician.getOhip_no());
        correctClaim(claim, form, StringUtils.defaultIfEmpty(payee, practitioner), practitioner);
        claims.updateWcbCorrectionUnits(form.billingUnit(), number);
        if (invoice != null) {
            correctInvoice(invoice, statusChanged ? claim.getBillingstatus() : null, form.physician(), practitioner);
        }

        copyChart(report, patients.getDemographic(user, Integer.toString(claim.getDemographicNo())));
        fill(report, form);
        if (!form.physician().isEmpty()) {
            report.setProviderNo(form.physician());
            report.setPayeeNo(payee.isEmpty() && !practitioner.isEmpty() ? practitioner : physician.getBilling_no());
            report.setPracNo(physician.getOhip_no());
        }
        reports.merge(report);
    }

    private Wcb openedReport(WcbCorrectionForm form, Billingmaster claim) {
        Integer number = claims.lockWcbCorrectionFormId(claim.getBillingmasterNo());
        if (number == null || (form.openedReport() != null && !form.openedReport().equals(number.toString()))) {
            throw new ReportChangedException();
        }
        Wcb report = reports.findForUpdate(number.intValue());
        if (report == null
                || !LegacyBillingCorrectionVersion.bcWcbCorrection(claim, number.intValue(), report).equals(form.correctionVersion())) {
            throw new ReportChangedException();
        }
        return report;
    }

    /**
     * A report may cover two claims. Only the line of this claim can get another code, and the claim keeps its amount: the
     * fee schedule of today says nothing about it.
     */
    private static void correctFeeItem(Wcb report, Billingmaster claim, String fee, String extra) {
        boolean changePrimary = fee != null && !fee.equals(report.getFeeItem());
        boolean changeExtra = extra != null && !extra.equals(report.getExtraFeeItem());
        if (!changePrimary && !changeExtra) {
            return;
        }
        String oldCode = changePrimary ? report.getFeeItem() : report.getExtraFeeItem();
        String otherCode = changePrimary ? report.getExtraFeeItem() : report.getFeeItem();
        String newCode = changePrimary ? fee : extra;
        if ((changePrimary && changeExtra) || !claim.getBillingCode().equals(oldCode)
                || claim.getBillingCode().equals(otherCode) || newCode.equals(otherCode)) {
            throw new ReportChangedException();
        }
        claim.setBillingCode(newCode);
        if (changePrimary) {
            report.setFeeItem(newCode);
        } else {
            report.setExtraFeeItem(newCode);
        }
    }

    private static boolean changeStatus(Billingmaster claim, String status) {
        if (StringUtils.isEmpty(status)) {
            return false;
        }
        claim.setBillingstatus(MSPReconcile.NOTSUBMITTED.equals(status) ? MSPReconcile.WCB : status);
        return true;
    }

    /** @return whether the adjustment has settled the claim */
    private static boolean recordHistory(Billingmaster claim, Double adjustment) {
        String number = Integer.toString(claim.getBillingmasterNo());
        BillingHistoryDAO history = new BillingHistoryDAO();
        if (adjustment == null) {
            history.createBillingHistoryArchive(number);
            return false;
        }
        history.createBillingHistoryArchive(number, adjustment.doubleValue(), MSPReconcile.PAYTYPE_IA);
        boolean[] settled = {false};
        new MSPReconcile().settleIfBalanced(number, status -> {
            claim.setBillingstatus(status);
            settled[0] = true;
        });
        return settled[0];
    }

    /** The record that goes to WorkSafeBC takes these from the claim. What the page left empty stays as it is. */
    private static void correctClaim(Billingmaster claim, WcbCorrectionForm form, String payee, String practitioner) {
        if (form.serviceDay() != null) {
            claim.setServiceDate(form.serviceDay().format(DateTimeFormatter.BASIC_ISO_DATE));
        }
        if (form.diagnosisCode() != null) {
            claim.setDxCode1(form.diagnosisCode());
        }
        if (form.serviceLocation() != null) {
            claim.setServiceLocation(form.serviceLocation());
        }
        if (!payee.isEmpty()) {
            claim.setPayeeNo(payee);
        }
        if (!practitioner.isEmpty()) {
            claim.setPractitionerNo(practitioner);
        }
    }

    private void correctInvoice(Billing invoice, String status, String physician, String practitioner) {
        boolean changed = false;
        if (StringUtils.isNotEmpty(status)) {
            invoice.setStatus(status);
            changed = true;
        }
        if (!practitioner.isEmpty()) {
            if (!physician.isEmpty() && !physician.equals(invoice.getProviderNo())) {
                invoice.setProviderNo(physician);
                changed = true;
            }
            if (!practitioner.equals(invoice.getProviderOhipNo())) {
                invoice.setProviderOhipNo(practitioner);
                changed = true;
            }
        }
        if (changed) {
            invoices.merge(invoice);
        }
    }

    /** What the page shows for reading only. */
    private static void copyChart(Wcb report, Demographic patient) {
        report.setfName(fitting(patient.getFirstName(), report.getfName(), 12));
        report.setlName(fitting(patient.getLastName(), report.getlName(), 18));
        report.setGender(patient.getSex());
        report.setDob(ConversionUtils.fromDateString(
                patient.getYearOfBirth() + "-" + patient.getMonthOfBirth() + "-" + patient.getDateOfBirth()));
        report.setAddress(fitting(patient.getAddress(), report.getAddress(), 25));
        report.setCity(fitting(patient.getCity(), report.getCity(), 20));
        report.setPostal(fitting(StringUtils.deleteWhitespace(patient.getPostal()), report.getPostal(), 6));
        var phone = WcbContactPhone.read(patient.getPhone2());
        report.setArea(phone.area());
        report.setPhone(phone.number());
        report.setPhn(Objects.toString(patient.getHin(), "").trim());
    }

    /** The text of the chart, or the recorded one if the chart has none or a longer one: a name is never cut. */
    private static String fitting(String chart, String recorded, int width) {
        return StringUtils.isBlank(chart) || chart.codePointCount(0, chart.length()) > width ? recorded : chart;
    }

    private static void fill(Wcb report, WcbCorrectionForm form) {
        report.setFormEdited(new java.util.Date());
        report.setStatus("O");
        report.setmName(form.middleInitial());
        report.setEmpName(form.employerName());
        report.setEmpArea(form.employerArea());
        report.setEmpPhone(form.employerPhone());
        report.setWcbNo(form.wcbClaimNumber());
        report.setOpAddress(form.operationAddress());
        report.setOpCity(form.operationCity());
        report.setrPhysician(form.regularPhysician());
        report.setDuration(form.hasRegularPhysician() ? form.duration() : null);
        report.setProblem(form.problem());
        report.setDiagnosis(form.diagnosis());
        report.setSide(form.side());
        report.setWork(form.disabled());
        report.setWorkDate(ConversionUtils.fromDateString(form.disabledSince()));
        report.setClinicInfo(form.clinicalInformation());
        report.setCapability(form.capable());
        report.setCapReason(form.restrictions());
        report.setEstimate(form.estimate());
        report.setRehab(form.rehabilitation());
        report.setRehabType(form.needsRehabilitation() ? form.rehabilitationType() : null);
        report.setWcbAdbvisor(form.advisor());
        report.setfTreatment(form.firstTreatment());
        report.setToFollow(form.followUp());
        report.setDoi(ConversionUtils.fromDateString(form.dateOfInjury()));
        report.setServiceLocation(form.serviceLocation());
        fillWhatWasSent(report, form);
    }

    private static void fillWhatWasSent(Wcb report, WcbCorrectionForm form) {
        LocalDate day = form.serviceDay();
        if (day != null) {
            report.setServiceDate(Date.valueOf(day));
        }
        if (form.reportType() != null) {
            report.setReportType(form.reportType());
        }
        if (form.diagnosisCode() != null) {
            report.setIcd9(form.diagnosisCode());
        }
        if (form.bodyPart() != null) {
            report.setBp(form.bodyPart());
        }
        if (form.natureOfInjury() != null) {
            report.setNoi(form.natureOfInjury());
        }
        if (form.estimateDate() != null) {
            report.setEstimateDate(ConversionUtils.fromDateString(form.estimateDate()));
        }
    }
}
