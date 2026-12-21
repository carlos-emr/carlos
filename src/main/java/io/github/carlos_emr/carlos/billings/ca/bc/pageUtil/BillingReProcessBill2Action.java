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


import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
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
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import io.github.carlos_emr.Misc;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPBillingNote;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcile;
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
            return opened != null && BILL_NUMBER.matcher(opened).matches() ? SUCCESS : LIST;
        }
        // HTTP method names are case-sensitive (RFC 9110), so only an exact POST may save.
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!saveTargetsAreWellFormed(massEdit)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        List<BillingReProcessBill2Form> billingReProcessBillFormList = new ArrayList<>();
        if (massEdit) {
            String[] billList = request.getParameterValues(BILL_CHECK_PARAM);
            for (String billId : billList) {
                String billingMasterNo = billId.split("_")[1];
                BillingReProcessBill2Form billingReProcessBillForm = createBillingReProcessBill2Form(billingMasterNo, billingmasterDAO, request);
                billingReProcessBillFormList.add(billingReProcessBillForm);
            }
        } else {
            billingReProcessBillFormList.add(submittedForm());
        }

        for (BillingReProcessBill2Form frm : billingReProcessBillFormList) {
            String dataCenterId = CarlosProperties.getInstance().getProperty("dataCenterId");
            String billingmasterNo = frm.getBillingmasterNo();
            logger.debug("RETRIEVING Using {}", LogSafe.sanitize(billingmasterNo));
            StoredBill stored = storedBill(billingmasterNo);
            if (stored == null) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return NONE;
            }
            Billingmaster billingmaster = stored.billingmaster();
            Billing bill = stored.bill();
            String demographicNo = stored.demographicNo();
            String invoiceNo = stored.billNumber();
            DemographicData demoD = new DemographicData();
            Demographic demo = demoD.getDemographic(LoggedInInfo.getLoggedInInfoFromSession(request), demographicNo);


            String billingType = bill.getBillingtype();
            logger.debug("type {}", LogSafe.sanitize(billingType));


            BillingFormData billform = new BillingFormData();

            ///
            String providerNo = frm.getProviderNo(); //f
            boolean preservePhysician = providerNo == null || providerNo.isBlank() || providerNo.equals(bill.getProviderNo());
            if (preservePhysician) providerNo = bill.getProviderNo();
            String demographicFirstName = demo.getFirstName(); //d
            String demographicLastName = demo.getLastName(); //d

            if (demographicLastName.length() < 2) {
                demographicLastName += "   ";
            }
            if (demographicFirstName.length() < 1) {
                demographicFirstName += "   ";
            }

            String name_verify = demographicFirstName.substring(0, 1) + " " + demographicLastName.substring(0, 2); //d
            String billingGroupNo = preservePhysician ? billingmaster.getPayeeNo() : billform.getGroupNo(providerNo);
            String practitionerNo = preservePhysician ? billingmaster.getPractitionerNo() : billform.getPracNo(providerNo);
            if (!preservePhysician && (billingGroupNo == null || billingGroupNo.isBlank()
                    || practitionerNo == null || practitionerNo.isBlank())) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Select a physician with billing and practitioner numbers.");
                return NONE;
            }

    //d
    String hcNo = Objects.nonNull(demo.getHin()) ?
            demo.getHin().trim() + (Objects.nonNull(demo.getVer()) ? demo.getVer().trim() : "")
            : "";
    String dependentNo = frm.getDependentNo(); //f

            String visitLocation = frm.getLocationVisit(); //f
            String clarificationCode = visitLocation.substring(0, 2); //f
            String anatomicalArea = frm.getAnatomicalArea(); //f
            String afterHour = frm.getAfterHours(); //f
            String newProgram = frm.getNewProgram(); //f
            String billingUnit = frm.getBillingUnit(); ///f

            String billingServiceCode = frm.getService_code(); //f
            String privateFee = null;
            BigDecimal privateGstPercent = null;
            String payment_mode = frm.getPaymentMode(); //f
            String serviceDate = frm.getServiceDate(); //f
            String serviceToDate = frm.getServiceToDay(); //f
            String submissionCode = frm.getSubmissionCode(); //f
            String exSubmissionCode = ""; //f
            String dxCode1 = frm.getDx1(); //f
            String dxCode2 = frm.getDx2(); //f
            String dxCode3 = frm.getDx3(); //f
            String dxExpansion = ""; //f
            String serviceLocation = frm.getServiceLocation();
            String referralFlag1 = frm.getReferalPracCD1(); //f
            String referralNo1 = frm.getReferalPrac1(); //f
            String referralFlag2 = frm.getReferalPracCD2(); //f
            String referralNo2 = frm.getReferalPrac2(); //f
            String timeCall = frm.getTimeCallRec(); //f
            String serviceStartTime = frm.getStartTime(); //f
            String serviceEndTime = frm.getFinishTime(); //f
            String birthDate = DemographicData.getDob(demo); //d
            String correspondenceCode = frm.getCorrespondenceCode(); //f
            String claimComment = frm.getShortComment(); //f
            String icbcClaimNo = frm.getIcbcClaim();

            String billingStatus = frm.getStatus(); //f

            String facilityNum = frm.getFacilityNum();
            String facilitySubNum = frm.getFacilitySubNum();

            String originalMSPNumber = Misc.forwardZero("", 20);

            String oinInsurerCode = frm.getInsurerCode(); //f
            String oinRegistrationNo = demo.getHin() + demo.getVer(); //d
            String oinBirthdate = DemographicData.getDob(demo); //d
            String oinFirstName = demo.getFirstName(); //d
            String oinSecondName = ""; //d
            String oinSurname = demo.getLastName(); //d
            String oinSexCode = demo.getSex(); //d
            String oinAddress = demo.getAddress(); //d
            String oinAddress2 = demo.getCity(); //d
            String oinAddress3 = ""; //d
            String oinAddress4 = ""; //d
            String oinPostalcode = demo.getPostal(); //d

            String hcType = demo.getHcType(); //d

            String messageNotes = frm.getMessageNotes();
            String billRegion = CarlosProperties.getInstance().getProperty("billregion");
            String submit = frm.getSubmit();
            String secondSQL = null;

            // If its a ICBC Bill and the status does not need to change, mark the billingStatus as ICBC NO SUB
            billingStatus = StringUtils.isNullOrEmpty(billingStatus) && billingType.equals(MSPReconcile.BILLTYPE_ICBC) ? "I" : billingStatus;
            if ((submit.equals(SUBMIT_RESUBMIT) || submit.equals(SUBMIT_REPROCESS_AND_RESUBMIT)) || billingStatus.equals("O")) {
                if (!"W".equals(billingStatus) && !"I".equals(billingStatus)) {
                    billingStatus = "O";
                }

                secondSQL = "update billing set status = '" + billingStatus + "' where billing_no ='" + invoiceNo + "'";
            } else if (submit.equals(SUBMIT_SETTLE)) {
                billingStatus = "S";
            } else if (submit.equals(SUBMIT_REVERT_TO_PWE)) {
                // Set to PWE
                billingStatus = "E";
            }

            if (hcType.equals(billRegion)) { //if its bc go on
                //oinInsurerCode = "";
                oinRegistrationNo = "";
                oinBirthdate = "";
                oinFirstName = "";
                oinSecondName = "";
                oinSurname = "";
                oinSexCode = "";
                oinAddress = "";
                oinAddress2 = "";
                oinAddress3 = "";
                oinAddress4 = "";
                oinPostalcode = "";

            } else { //other provinces
                oinInsurerCode = hcType;
                hcNo = "000000000";
                name_verify = "0000";
            }

            if (submissionCode.equals("E")) {
                String seqNum = frm.getDebitRequestSeqNum();
                String dateRecieved = frm.getDebitRequestDate();
                try {
                    if (dateRecieved == null || dateRecieved.trim().isEmpty()) {
                        throw new NumberFormatException("missing debit request date");
                    }
                    dateRecieved = dateRecieved.trim();
                    Integer.parseInt(dateRecieved);
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException(
                            "BC debit request date is malformed ["
                                    + LogSafe.sanitizeForDisplay(dateRecieved) + "]",
                            e);
                }

                originalMSPNumber = constructOriginalMSPNumber(dataCenterId, seqNum, dateRecieved);
            }
            /**
             * Check the bill type, if it has been changed by the user
             * we need to ensure that the correct fee code is associated
             * e.g. If bill is changed from MSP to Private, the correct private fee must be retrieved
             *
             */

            String persistedBillType = this.getPersistedBillType(billingmasterNo);
            if (persistedBillType != null) {
                if (!persistedBillType.equals(billingStatus)) {
                    //if the bill status was changed to "Bill Patient
                    //And the persisted bill status is anything but private
                    if (MSPReconcile.BILLPATIENT.equals(billingStatus) &&
                            !MSPReconcile.PAIDPRIVATE.equals(persistedBillType)) {
                        //get the correct the Private code representation
                        //and correct code amount if applicable
                        //yes, this is lame. Private codes are simply the standard msp
                        //code with the letter 'A' prepended. The current db design should really
                        //have a 'fees' associative table
                        //get the private fee data if it exists
                        String[] privateCodeRecord = getServiceCodePrice(billingServiceCode, true);
                        if (privateCodeRecord != null && privateCodeRecord.length == 1) {
                            billingServiceCode = "A" + billingServiceCode;
                            privateFee = privateCodeRecord[0];
                            privateGstPercent = gstPercentFor(billingServiceCode, serviceDate);

                        }
                    }
                }
            } else {
                throw new RuntimeException("BILLING BC - " + new java.util.Date().toString() + " - billingmaster_no " + billingmasterNo + " doesnt't seem to have a type");
            }

            String billingServicePrice = feeAmount(payment_mode, privateFee, billingUnit, privateGstPercent,
                    request.getParameter("billingAmount"), frm.getBillingAmount());
            if (!preservePhysician) bill.setProviderOhipNo(practitionerNo);
            bill.setBillingDate(MyDateFormat.getSysDate(serviceDate));
            billingmaster.setDatacenter(dataCenterId);
            //TODO
            billingmaster.setPayeeNo(billingGroupNo);
            billingmaster.setPractitionerNo(practitionerNo);
            billingmaster.setPhn(hcNo);
            billingmaster.setNameVerify(name_verify);
            billingmaster.setDependentNum(dependentNo);
            billingmaster.setBillingUnit(billingUnit);
            billingmaster.setClarificationCode(clarificationCode);
            billingmaster.setAnatomicalArea(anatomicalArea);
            billingmaster.setAfterHour(afterHour);
            billingmaster.setNewProgram(newProgram);
            billingmaster.setBillingCode(billingServiceCode);
            billingmaster.setBillAmount(billingServicePrice);
            billingmaster.setPaymentMode(payment_mode);
            billingmaster.setServiceDate(convertDate8Char(serviceDate));
            billingmaster.setServiceToDay(serviceToDate);
            billingmaster.setSubmissionCode(submissionCode);
            billingmaster.setExtendedSubmissionCode(exSubmissionCode);
            billingmaster.setDxCode1(dxCode1);
            billingmaster.setDxCode2(dxCode2);
            billingmaster.setDxCode3(dxCode3);
            billingmaster.setDxExpansion(dxExpansion);
            billingmaster.setServiceLocation(serviceLocation);
            billingmaster.setReferralFlag1(referralFlag1);
            billingmaster.setReferralNo1(referralNo1);
            billingmaster.setReferralFlag2(referralFlag2);
            billingmaster.setReferralNo2(referralNo2);
            billingmaster.setTimeCall(timeCall);
            billingmaster.setServiceStartTime(serviceStartTime);
            billingmaster.setServiceEndTime(serviceEndTime);
            billingmaster.setBirthDate(birthDate);
            billingmaster.setCorrespondenceCode(correspondenceCode);
            billingmaster.setClaimComment(claimComment);
            billingmaster.setOriginalClaim(originalMSPNumber);
            billingmaster.setFacilityNo(facilityNum);
            billingmaster.setFacilitySubNo(facilitySubNum);
            billingmaster.setIcbcClaimNo(icbcClaimNo);

            billingmaster.setOinInsurerCode(oinInsurerCode);
            billingmaster.setOinRegistrationNo(oinRegistrationNo);
            billingmaster.setOinBirthdate(oinBirthdate);
            billingmaster.setOinFirstName(oinFirstName);
            billingmaster.setOinSecondName(oinSecondName);
            billingmaster.setOinSurname(oinSurname);
            billingmaster.setOinSexCode(oinSexCode);
            billingmaster.setOinAddress(oinAddress);
            billingmaster.setOinAddress2(oinAddress2);
            billingmaster.setOinAddress3(oinAddress3);
            billingmaster.setOinAddress4(oinAddress4);
            billingmaster.setOinPostalcode(oinPostalcode);
            try {
                String wcbId = request.getParameter("WCBid");
                if (wcbId != null && wcbId.length() > 0) {
                    billingmaster.setWcbId(Integer.parseInt(wcbId));
                }
            } catch (Exception e) {
                MiscUtils.getLogger().warn("warning", e);
            }
            bill.setProviderNo(providerNo);
            logger.debug("WHAT IS BILL <ASTER {}", LogSafe.sanitize(String.valueOf(billingmaster.getBillingmasterNo())));
            billingmasterDAO.update(billingmaster);
            billingmasterDAO.update(bill);

            logger.debug("type 2 {}", LogSafe.sanitize(bill.getBillingtype()));
            logger.debug("WHAT IS BILL <ASTER2 {}", LogSafe.sanitize(String.valueOf(billingmaster.getBillingmasterNo())));


            if (!StringUtils.isNullOrEmpty(billingStatus)) {  //What if billing status is null?? the status just doesn't get updated but everything else does??'
                //Why does this get called??  update billing type based on the billing status.  I guess this is effective when you switch this to bill on
                msp.updateBillingStatus(invoiceNo, billingStatus, billingmasterNo);
            }
            BillingHistoryDAO dao = new BillingHistoryDAO();
            //If the adjustment amount field isn't empty, create an archive of the adjustment
            if (frm.getAdjAmount() != null && !"".equals(frm.getAdjAmount())) {
                double dblAdj = Math.abs(Double.valueOf(frm.getAdjAmount()).doubleValue());
                //if 1 this adjustment is a debit
                if ("1".equals(frm.getAdjType())) {
                    dblAdj = dblAdj * -1.0;
                }
                dao.createBillingHistoryArchive(frm.getBillingmasterNo(), dblAdj, MSPReconcile.PAYTYPE_IA);
                msp.settleIfBalanced(frm.getBillingmasterNo());
            } else {
                dao.createBillingHistoryArchive(billingmasterNo);
            }
            if (secondSQL != null) {
                // If its an No Sub ICBC billing, it needs to be set to set back to status "O"
                billingStatus = billingStatus.equals("I") ? "O" : billingStatus;
                Billing b = billingDao.find(Integer.parseInt(invoiceNo));
                if (b != null) {
                    b.setStatus(billingStatus);
                    billingDao.merge(b);
                }

            }

            if (correspondenceCode.equals("N") || correspondenceCode.equals("B")) {
                MSPBillingNote n = new MSPBillingNote();
                n.addNote(billingmasterNo, LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo(), frm.getNotes());
            }

            if (messageNotes != null) {
                BillingNote n = new BillingNote();
                if (n.hasNote(billingmasterNo) || !messageNotes.trim().equals("")) {
                    n.addNote(billingmasterNo, LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo(), messageNotes);
                }
            }


            request.setAttribute("billingmaster_no", billingmasterNo);
            if (submit.equals(SUBMIT_REPROCESS_AND_RESUBMIT)) {
                request.setAttribute("close", "true");
            }
        }
        return massEdit ? "save" : "success";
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
        Billingmaster billingmaster = billingmasterDAO.getBillingMasterByBillingMasterNo(number);
        Billing bill = billingmaster == null ? null : billingmasterDAO.getBilling(billingmaster.getBillingNo());
        if (bill == null) {
            return null;
        }
        return new StoredBill(billingmaster, bill, String.valueOf(bill.getDemographicNo()),
                String.valueOf(billingmaster.getBillingNo()));
    }

    /** Whether every bill named for saving is a number, so a bad post is a 400, not a 500. */
    private boolean saveTargetsAreWellFormed(boolean massEdit) {
        if (!massEdit) {
            return BILL_NUMBER.matcher(request.getParameter("billingmasterNo")).matches();
        }
        for (String billCheck : request.getParameterValues(BILL_CHECK_PARAM)) {
            if (billCheck == null || !BILL_CHECK.matcher(billCheck).matches()) {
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

    private String[] getServiceCodePrice(String billingServiceCode, boolean usePrefix) {
        String prepend = usePrefix ? "A" : "";
        String price = LegacyReadResult.orNull(() -> SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.BillingServiceDao.class)
                .findFirstPrice(prepend + billingServiceCode));
        return price == null ? null : new String[]{price};
    }

    private String getPersistedBillType(String billingmasterNo) {
        return LegacyReadResult.orNull(() -> SpringUtils.getBean(BillingmasterDAO.class).findBillStatus(billingmasterNo));
    }

    /**
     * @param s String
     * @return String
     * @todo THis belongs in a utility class
     */
    public String convertDate8Char(String s) {
        String sdate = "00000000", syear = "", smonth = "", sday = "";
        logger.debug("s={}", LogSafe.sanitize(s));
        if (s != null) {

            if (s.indexOf("-") != -1) {

                syear = s.substring(0, s.indexOf("-"));
                s = s.substring(s.indexOf("-") + 1);
                smonth = s.substring(0, s.indexOf("-"));
                if (smonth.length() == 1) {
                    smonth = "0" + smonth;
                }
                s = s.substring(s.indexOf("-") + 1);
                sday = s;
                if (sday.length() == 1) {
                    sday = "0" + sday;
                }

                logger.debug("Year{} Month{} Day{}", LogSafe.sanitize(syear), LogSafe.sanitize(smonth), LogSafe.sanitize(sday));
                sdate = syear + smonth + sday;

            } else {
                sdate = s;
            }
            logger.debug("sdate:{}", LogSafe.sanitize(sdate));
        } else {
            sdate = "00000000";

        }
        return sdate;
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

    public BillingReProcessBill2Form createBillingReProcessBill2Form(String billingMasterNo, BillingmasterDAO billingmasterDAO, HttpServletRequest request) {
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
