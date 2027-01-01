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
 * Modifications by CARLOS Contributors, 2026: extracted single-transaction BC bill persistence from
 * BillingSaveBillingController into a dedicated Spring service.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.appt.ApptStatusData;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingNoteDao;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPBillingNote;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcile;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanClaimFields;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingHistoryDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingNote;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Persists a reviewed BC bill inside a single transaction: registers the submission claim's
 * storage start, locks and updates the linked appointment first (matching
 * {@code BcClaimUnbillService}), and then writes each service line's invoice header, claim row,
 * history archive row, and correspondence/internal notes.
 *
 * @since 2026-12-31
 */
@Service
public class BcBillSaveService {

    private static final Logger log = MiscUtils.getLogger();

    private final AppointmentArchiveDao appointmentArchiveDao;
    private final OscarAppointmentDao appointmentDao;
    private final BillingmasterDAO billingmasterDAO;
    private final BillingNoteDao billingNoteDao;
    private final TransactionTemplate transaction;

    /**
     * Creates the BC bill save service.
     *
     * @param appointmentArchiveDao AppointmentArchiveDao used to archive the appointment before status change
     * @param appointmentDao OscarAppointmentDao used to lock and update the linked appointment
     * @param billingmasterDAO BillingmasterDAO used to persist invoice headers and claim lines
     * @param billingNoteDao BillingNoteDao used to persist correspondence and internal billing notes
     * @param platformTransactionManager PlatformTransactionManager used to execute the single save transaction
     */
    public BcBillSaveService(AppointmentArchiveDao appointmentArchiveDao,
            OscarAppointmentDao appointmentDao,
            @Qualifier("billingmasterDAO") BillingmasterDAO billingmasterDAO,
            BillingNoteDao billingNoteDao,
            PlatformTransactionManager platformTransactionManager) {
        this.appointmentArchiveDao = appointmentArchiveDao;
        this.appointmentDao = appointmentDao;
        this.billingmasterDAO = billingmasterDAO;
        this.billingNoteDao = billingNoteDao;
        this.transaction = new TransactionTemplate(platformTransactionManager);
    }

    /**
     * Persists the appointment update and all service lines in one transaction so a failure
     * part-way rolls back every write and allows the review to be retried safely.
     *
     * @param bean BillingSessionBean the staged bill copy being saved
     * @param billItem List<BillingBillingManager.BillingItem> the service lines to write
     * @param appointmentNo int the parsed appointment number, or {@code 0} when unlinked
     * @param paymentMethod int the parsed payment method id
     * @param wcbId Integer the parsed WCB form id for WCB bills, or {@code null} otherwise
     * @param priceOverrides Map<String, Double> validated per-code display-price overrides
     * @param claim FormSubmissionGuard.Claim the review submission claim notified when storage starts
     * @return List<String> the newly saved invoice numbers, in line order
     */
    public List<String> save(BillingSessionBean bean,
            List<BillingBillingManager.BillingItem> billItem,
            int appointmentNo,
            int paymentMethod,
            Integer wcbId,
            Map<String, Double> priceOverrides,
            FormSubmissionGuard.Claim claim) {
        return transaction.execute(status -> {
            claim.storageStarted();
            updateAppointmentStatus(bean, appointmentNo);
            return writeLines(bean, billItem, appointmentNo, paymentMethod, wcbId, priceOverrides);
        });
    }

    /**
     * Converts a {@code yyyy-M-d} date string to an 8-character {@code yyyyMMdd} string, preserving
     * non-hyphenated values and returning {@code "00000000"} for {@code null}.
     *
     * @param s String input date string
     * @return String 8-character date string
     */
    static String convertDate8Char(String s) {
        String sdate = "00000000";
        if (s != null) {
            if (s.indexOf("-") != -1) {
                String syear = s.substring(0, s.indexOf("-"));
                s = s.substring(s.indexOf("-") + 1);
                String smonth = s.substring(0, s.indexOf("-"));
                if (smonth.length() == 1) {
                    smonth = "0" + smonth;
                }
                s = s.substring(s.indexOf("-") + 1);
                String sday = s;
                if (sday.length() == 1) {
                    sday = "0" + sday;
                }
                sdate = syear + smonth + sday;
            } else {
                sdate = s;
            }
        }
        return sdate;
    }

    /**
     * Locks the linked appointment before any claim is inserted (matching {@code BcClaimUnbillService}
     * and Ontario billing save), archives it, and marks it billed.
     */
    private void updateAppointmentStatus(BillingSessionBean bean, int apptNo) {
        if (apptNo == 0) {
            return;
        }

        Appointment appt = appointmentDao.findForUpdate(apptNo);
        if (appt == null) {
            log.warn("BC billing save could not update linked appointment because it was not found");
            return;
        }

        String billStatus = new ApptStatusData().billStatus(appt.getStatus());
        log.debug("BC billing save updating linked appointment status");

        appointmentArchiveDao.archiveAppointment(appt);
        appt.setStatus(billStatus);
        appt.setLastUpdateUser(bean.getCreator());
        appointmentDao.merge(appt);
    }

    private List<String> writeLines(BillingSessionBean bean,
            List<BillingBillingManager.BillingItem> billItem,
            int appointmentNo,
            int paymentMethod,
            Integer wcbId,
            Map<String, Double> priceOverrides) {
        Date curDate = new Date();
        String dataCenterId = CarlosProperties.getInstance().getProperty("dataCenterId");
        char billingAccountStatus = getBillingAccountStatus(bean);
        char paymentMode = (bean.getEncounter().equals("E")
                && !bean.getBillingType().equals("ICBC")
                && !bean.getBillingType().equals("Pri")
                && !bean.getBillingType().equals("WCB")) ? 'E' : '0';
        List<String> savedBillingIds = new ArrayList<>();

        for (BillingBillingManager.BillingItem bItem : billItem) {
            Billing billing = getBillingObj(bean, curDate, billingAccountStatus, appointmentNo);
            if (priceOverrides.containsKey(bItem.getServiceCode())) {
                Double updatedPrice = priceOverrides.get(bItem.getServiceCode());
                log.debug("Applying BC billing price override for serviceCode={}",
                        LogSafe.sanitize(bItem.getServiceCode()));
                bItem.price = updatedPrice;
                bItem.getLineTotal();
            }

            billingmasterDAO.save(billing);
            String billingid = "" + billing.getId();

            savedBillingIds.add(billingid);
            String billedAmount = paymentMode == 'E' ? "0.00" : bItem.getDispLineTotal();

            Billingmaster billingmaster = buildClaim(billingid, "" + billingAccountStatus, dataCenterId,
                    billedAmount, "" + paymentMode, bean, bItem, appointmentNo, paymentMethod);

            if (bean.getBillingType().equals("WCB")) {
                billingmaster.setWcbId(wcbId);
            }
            billingmasterDAO.save(billingmaster);
            String billingMasterId = "" + billingmaster.getBillingmasterNo();
            createBillArchive(billingMasterId);

            if (bean.getCorrespondenceCode().equals("N") || bean.getCorrespondenceCode().equals("B")) {
                MSPBillingNote n = new MSPBillingNote(billingNoteDao);
                n.addNote(billingMasterId, bean.getCreator(), bean.getNotes());
            }
            if (bean.getMessageNotes() != null && !bean.getMessageNotes().trim().equals("")) {
                BillingNote n = new BillingNote(billingNoteDao, billingmasterDAO);
                n.addNote(billingMasterId, bean.getCreator(), bean.getMessageNotes());
            }
        }
        if ("WCB".equals(bean.getBillingType())) {
            log.debug("BC billing save includes WCB linkage");
        }
        return savedBillingIds;
    }

    private void createBillArchive(String billingMasterNo) {
        BillingHistoryDAO dao = new BillingHistoryDAO();
        dao.createBillingHistoryArchive(billingMasterNo);
    }

    private Billing getBillingObj(final BillingSessionBean bean, final Date curDate,
            final char billingAccountStatus, final int appointmentNo) {
        Billing bill = new Billing();
        bill.setDemographicNo(Integer.parseInt(bean.getPatientNo()));
        bill.setProviderNo(bean.getBillingProvider());
        bill.setAppointmentNo(appointmentNo);
        bill.setDemographicName(bean.getPatientName());
        bill.setHin(bean.getPatientPHN());
        bill.setUpdateDate(curDate);
        bill.setBillingDate(MyDateFormat.getSysDate(bean.getServiceDate()));
        bill.setTotal(bean.getGrandtotal());
        bill.setStatus("" + billingAccountStatus);
        bill.setDob(bean.getPatientDoB());
        bill.setVisitDate(MyDateFormat.getSysDate(bean.getAdmissionDate()));
        bill.setVisitType(bean.getVisitType());
        bill.setProviderOhipNo(bean.getBillingPracNo());
        bill.setApptProviderNo(bean.getApptProviderNo());
        bill.setCreator(bean.getCreator());
        bill.setBillingtype(bean.getBillingType());
        return bill;
    }

    private char getBillingAccountStatus(BillingSessionBean bean) {
        char billingAccountStatus = 'O';
        if ("DONOTBILL".equals(bean.getBillingType())) {
            billingAccountStatus = 'N';
        } else if ("WCB".equals(bean.getBillingType())) {
            billingAccountStatus = 'O';
        } else if (MSPReconcile.BILLTYPE_PRI.equals(bean.getBillingType())) {
            billingAccountStatus = 'P';
        }
        return billingAccountStatus;
    }

    private Billingmaster buildClaim(String billingid, String billingAccountStatus, String dataCenterId,
            String billedAmount, String paymentMode, BillingSessionBean bean,
            BillingBillingManager.BillingItem billItem, int appointmentNo, int paymentMethod) {
        Billingmaster bill = new Billingmaster();

        String timeCall = bean.getTimeCall();
        String startTime = bean.getStartTime();
        String endTime = bean.getEndTime();

        if (timeCall != null && timeCall.contains(":")) {
            timeCall = timeCall.replace(":", "");
        }
        if (startTime != null && startTime.contains(":")) {
            startTime = startTime.replace(":", "");
        }
        if (endTime != null && endTime.contains(":")) {
            endTime = endTime.replace(":", "");
        }

        bill.setBillingNo(Integer.parseInt(billingid));
        bill.setCreatedate(new Date());
        bill.setBillingstatus(billingAccountStatus);
        bill.setDemographicNo(Integer.parseInt(bean.getPatientNo()));
        bill.setAppointmentNo(appointmentNo);
        bill.setClaimcode("C02");
        bill.setDatacenter(dataCenterId);
        bill.setPayeeNo(bean.getBillingGroupNo());
        bill.setPractitionerNo(bean.getBillingPracNo());
        bill.setPhn(bean.getPatientPHN());

        bill.setNameVerify(bean.getPatientFirstName(), bean.getPatientLastName());
        bill.setDependentNum(bean.getDependent());
        bill.setBillingUnit("" + billItem.getUnit());
        bill.setClarificationCode(bean.getVisitLocation().substring(0, 2));

        bill.setAnatomicalArea("00");
        bill.setAfterHour(bean.getAfterHours());
        bill.setNewProgram("00");
        bill.setBillingCode("" + billItem.getServiceCode());
        bill.setBillAmount(billedAmount);
        bill.setPaymentMode(paymentMode);
        bill.setServiceDate(convertDate8Char(bean.getServiceDate()));
        bill.setServiceToDay(bean.getService_to_date());
        bill.setSubmissionCode(bean.getSubmissionCode());
        bill.setExtendedSubmissionCode(" ");
        bill.setDxCode1(bean.getDx1());
        bill.setDxCode2(bean.getDx2());
        bill.setDxCode3(bean.getDx3());
        bill.setDxExpansion(" ");

        bill.setServiceLocation(bean.getVisitType().substring(0, 1));
        bill.setReferralFlag1(TeleplanClaimFields.referralType(bean.getReferType1(), bean.getReferral1()));
        bill.setReferralNo1(bean.getReferral1());
        bill.setReferralFlag2(TeleplanClaimFields.referralType(bean.getReferType2(), bean.getReferral2()));
        bill.setReferralNo2(bean.getReferral2());

        bill.setTimeCall(timeCall);
        bill.setServiceStartTime(startTime);
        bill.setServiceEndTime(endTime);

        bill.setBirthDate(convertDate8Char(bean.getPatientDoB()));
        bill.setOfficeNumber("");
        bill.setCorrespondenceCode(bean.getCorrespondenceCode());
        bill.setClaimComment(bean.getShortClaimNote());
        bill.setMvaClaimCode(bean.getMva_claim_code());
        bill.setIcbcClaimNo(bean.getIcbc_claim_no());
        bill.setFacilityNo(bean.getFacilityNum());
        bill.setFacilitySubNo(bean.getFacilitySubNum());
        bill.setPaymentMethod(paymentMethod);

        if (TeleplanClaimFields.namesOtherInsurer(bean.getPatientHCType(), bean.getBillRegion())) {
            bill.setOinInsurerCode(bean.getPatientHCType());
            bill.setOinRegistrationNo(bean.getPatientPHN());
            bill.setOinBirthdate(convertDate8Char(bean.getPatientDoB()));
            bill.setOinFirstName(bean.getPatientFirstName());
            bill.setOinSecondName(" ");
            bill.setOinSurname(bean.getPatientLastName());
            bill.setOinSexCode(bean.getPatientSex());
            bill.setOinAddress(bean.getPatientAddress1());
            bill.setOinAddress2(bean.getPatientAddress2());
            bill.setOinAddress3("");
            bill.setOinAddress4("");
            bill.setOinPostalcode(bean.getPatientPostal());

            bill.setPhn("0000000000");
            bill.setNameVerify("0000");
            bill.setDependentNum("00");
            bill.setBirthDate("00000000");
        }
        log.debug("Prepared BC billing row for serviceCode={}", LogSafe.sanitize(bill.getBillingCode()));
        return bill;
    }
}
