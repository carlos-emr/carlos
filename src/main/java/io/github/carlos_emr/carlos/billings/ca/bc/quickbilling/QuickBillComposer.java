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
 * Original author: Dennis Warren, Company Colcamex Resources, Jun 4, 2012; revised Jun 6, 2012
 * <p>
 * Modifications by CARLOS Contributors, 2026: rewritten from QuickBillingBCHandler.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.quickbilling;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.List;

import org.springframework.stereotype.Component;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanClaimFields;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingBillingManager;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingBillingManager.BillingItem;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingSessionBean;
import io.github.carlos_emr.carlos.billings.ca.service.GstSettingsService;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.entities.Billingmaster;

/**
 * Makes the bill of one line of quick billing, and the rows that store it: the invoice and a claim to MSP for each service.
 *
 * @since 2012-06-04
 */
@Component
public class QuickBillComposer {

    static final String REGION = "BC";
    static final String INTERNAL_COMMENT = "MSP Billing done by quick billing method.";

    private static final String OPEN = "O";
    private static final String NO_APPOINTMENT = "0";
    private static final String ELECTRONIC = "0";
    private static final DateTimeFormatter BILL_DAY = DateTimeFormatter.ofPattern("ddMMuuuu");

    private final GstSettingsService gstSettingsService;
    private final BillingServiceDao billingServiceDao;

    /**
     * Creates a quick-billing composer backed by tax settings and the fee schedule DAO.
     *
     * @param gstSettingsService GstSettingsService used to read the current GST percentage
     * @param billingServiceDao BillingServiceDao used to look up BC service fees
     */
    public QuickBillComposer(GstSettingsService gstSettingsService, BillingServiceDao billingServiceDao) {
        this.gstSettingsService = gstSettingsService;
        this.billingServiceDao = billingServiceDao;
    }

    /**
     * @throws BillingBillingManager.UnreadablePriceException if the fee list has no amount for the service
     */
    BillingSessionBean bill(QuickBillingQueue.Header header, QuickBillForm line, Demographic patient, ProviderData physician,
            String creator) {
        BillingBillingManager amounts = new BillingBillingManager(gstSettingsService, billingServiceDao);
        var services = amounts.getDups2(header.day(), line.billingCode(), "", "", line.units(), "", "");
        BillingSessionBean bill = new BillingSessionBean();
        bill.setBillItem(services);
        bill.setGrandtotal(amounts.getGrandTotal(services));
        bill.setDx1(line.dxCode1());
        bill.setDx2("");
        bill.setDx3("");
        bill.setSubmissionCode("0");
        bill.setPaymentTypeName("ELECTRONIC");
        bill.setPaymentType("6");
        bill.setBillingType("MSP");
        bill.setEncounter(ELECTRONIC);
        bill.setApptNo(NO_APPOINTMENT);
        bill.setBillRegion(REGION);
        bill.setVisitType(header.location());
        // The place of the clinic, whose number is the clarification code as well.
        bill.setVisitLocation(CarlosProperties.getInstance().getProperty("visitlocation"));
        bill.setServiceDate(BILL_DAY.format(header.day()));
        bill.setAdmissionDate("0000-00-00");
        bill.setReferral1("");
        bill.setReferral2("");
        bill.setReferType1("");
        bill.setReferType2("");
        bill.setCorrespondenceCode("0");
        bill.setMva_claim_code("N");
        bill.setMessageNotes(INTERNAL_COMMENT);
        bill.setCreator(creator);
        bill.setBillingProvider(physician.getBillingNo());
        bill.setBillingPracNo(physician.getOhipNo());
        bill.setApptProviderNo(physician.getId());
        setPatient(bill, patient);
        return bill;
    }

    private static void setPatient(BillingSessionBean bill, Demographic patient) {
        bill.setPatientNo(patient.getDemographicNo().toString());
        bill.setPatientLastName(patient.getLastName());
        bill.setPatientFirstName(patient.getFirstName());
        bill.setPatientName(patient.getLastName() + ", " + patient.getFirstName());
        bill.setPatientDoB(patient.getFormattedDob().replace("-", ""));
        bill.setPatientAddress1(patient.getAddress());
        bill.setPatientAddress2(patient.getCity());
        bill.setPatientPostal(patient.getPostal());
        bill.setPatientSex(patient.getSex());
        bill.setPatientPHN(TeleplanClaimFields.patientNumber(patient, REGION));
        bill.setPatientHCType(patient.getHcType());
        bill.setPatientAge(patient.getAge());
        bill.setDependent(TeleplanClaimFields.defaultDependent(patient, REGION));
    }

    Billing invoice(BillingSessionBean bill) {
        Date day = Date.from(dayOf(bill).atStartOfDay(ZoneId.systemDefault()).toInstant());
        Billing invoice = new Billing();
        invoice.setDemographicNo(Integer.parseInt(bill.getPatientNo()));
        invoice.setDemographicName(bill.getPatientName());
        invoice.setHin(bill.getPatientPHN());
        invoice.setDob(bill.getPatientDoB());
        invoice.setProviderNo(bill.getApptProviderNo());
        invoice.setApptProviderNo(bill.getApptProviderNo());
        invoice.setProviderOhipNo(bill.getBillingPracNo());
        invoice.setAppointmentNo(Integer.valueOf(bill.getApptNo()));
        invoice.setUpdateDate(new Date());
        invoice.setBillingDate(day);
        invoice.setVisitDate(day);
        invoice.setVisitType(bill.getVisitType());
        invoice.setTotal(bill.getGrandtotal());
        invoice.setStatus(OPEN);
        invoice.setCreator(bill.getCreator());
        invoice.setBillingtype(bill.getBillingType());
        return invoice;
    }

    List<Billingmaster> claims(BillingSessionBean bill) {
        return bill.getBillItem().stream().map(service -> claim(bill, service)).toList();
    }

    private static Billingmaster claim(BillingSessionBean bill, BillingItem service) {
        Billingmaster claim = new Billingmaster();
        claim.setBillingNo(0);
        claim.setCreatedate(new Date());
        claim.setBillingstatus(OPEN);
        claim.setDemographicNo(Integer.parseInt(bill.getPatientNo()));
        claim.setAppointmentNo(Integer.parseInt(bill.getApptNo()));
        claim.setClaimcode("C02");
        claim.setDatacenter(CarlosProperties.getInstance().getProperty("dataCenterId"));
        claim.setPayeeNo(bill.getBillingProvider());
        claim.setPractitionerNo(bill.getBillingPracNo());
        claim.setClarificationCode(bill.getVisitLocation().substring(0, 2));
        claim.setAnatomicalArea("00");
        claim.setAfterHour("0");
        claim.setNewProgram("00");
        claim.setBillingUnit(String.valueOf(service.getUnit()));
        claim.setBillingCode(service.getServiceCode());
        claim.setBillAmount(service.getDispLineTotal());
        claim.setPaymentMode(ELECTRONIC);
        claim.setPaymentMethod(Integer.parseInt(bill.getPaymentType()));
        claim.setServiceDate(DateTimeFormatter.BASIC_ISO_DATE.format(dayOf(bill)));
        claim.setServiceToDay(bill.getService_to_date());
        claim.setServiceLocation(bill.getVisitType().substring(0, 1));
        claim.setSubmissionCode(bill.getSubmissionCode());
        claim.setExtendedSubmissionCode(" ");
        claim.setDxCode1(bill.getDx1());
        claim.setDxCode2(bill.getDx2());
        claim.setDxCode3(bill.getDx3());
        claim.setDxExpansion(" ");
        claim.setReferralFlag1(bill.getReferType1());
        claim.setReferralNo1(bill.getReferral1());
        claim.setReferralFlag2(bill.getReferType2());
        claim.setReferralNo2(bill.getReferral2());
        claim.setTimeCall(bill.getTimeCall());
        claim.setServiceStartTime(bill.getStartTime());
        claim.setServiceEndTime(bill.getEndTime());
        claim.setOfficeNumber("");
        claim.setCorrespondenceCode(bill.getCorrespondenceCode());
        claim.setClaimComment(bill.getShortClaimNote());
        claim.setMvaClaimCode(bill.getMva_claim_code());
        claim.setIcbcClaimNo(bill.getIcbc_claim_no());
        claim.setFacilityNo(bill.getFacilityNum());
        claim.setFacilitySubNo(bill.getFacilitySubNum());
        if (TeleplanClaimFields.namesOtherInsurer(bill.getPatientHCType(), bill.getBillRegion())) {
            setOtherInsurer(claim, bill);
        } else {
            claim.setPhn(bill.getPatientPHN());
            claim.setNameVerify(bill.getPatientFirstName(), bill.getPatientLastName());
            claim.setDependentNum(bill.getDependent());
            claim.setBirthDate(bill.getPatientDoB());
        }
        return claim;
    }

    /** The plan of another province pays: MSP wants zeros in place of its own number, name and day of birth. */
    private static void setOtherInsurer(Billingmaster claim, BillingSessionBean bill) {
        claim.setPhn("0000000000");
        claim.setNameVerify("0000");
        claim.setDependentNum("00");
        claim.setBirthDate("00000000");
        claim.setOinInsurerCode(bill.getPatientHCType());
        claim.setOinRegistrationNo(bill.getPatientPHN());
        claim.setOinBirthdate(bill.getPatientDoB());
        claim.setOinFirstName(bill.getPatientFirstName());
        claim.setOinSecondName(" ");
        claim.setOinSurname(bill.getPatientLastName());
        claim.setOinSexCode(bill.getPatientSex());
        claim.setOinAddress(bill.getPatientAddress1());
        claim.setOinAddress2(bill.getPatientAddress2());
        claim.setOinAddress3("");
        claim.setOinAddress4("");
        claim.setOinPostalcode(bill.getPatientPostal());
    }

    private static LocalDate dayOf(BillingSessionBean bill) {
        return LocalDate.parse(bill.getServiceDate(), BILL_DAY);
    }
}
