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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.billings.ca.bc.administration;

import io.github.carlos_emr.carlos.billings.ca.bc.WcbContactPhone;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Date;
import java.util.regex.Pattern;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import io.github.carlos_emr.Misc;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.WcbDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Wcb;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcile;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingHistoryDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.providers.data.ProviderData;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.StringUtils;

/*
 * @author Jef King
 * For The Oscar McMaster Project
 * Developed By Andromedia
 * www.andromedia.ca
 */
/*
 * Created on Mar 10, 2004
 */

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class TeleplanCorrectionActionWCB2Action extends ActionSupport {
    /** The correction page's Settle button posts this fixed value as {@code submit}. */
    static final String SUBMIT_SETTLE = "Settle Bill";

    /** A billingmaster or billing number the correction page and the save parse as an int. */
    private static final Pattern BILL_NUMBER = Pattern.compile("\\d{1,9}");
    private static final Pattern FEE_ITEM = Pattern.compile("[0-9]{5}");

    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();

    static Logger log = MiscUtils.getLogger();

    private BillingDao billingDao = SpringUtils.getBean(BillingDao.class);
    private WcbDao wcbDao = SpringUtils.getBean(WcbDao.class);
    private DemographicManager demographicManager = SpringUtils.getBean(DemographicManager.class);

    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String execute()
            throws IOException, ServletException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)) {
            throw new SecurityException("missing required sec object (_admin.billing)");
        }

        // A GET opens the correction page, as the simulation's claim links do; Submit and Settle Bill post it
        // (the reprocessBill model, #4343). The page posts its bill as id and billingNo, and its buttons as submit.
        boolean save = request.getParameter("id") != null || request.getParameter("billingNo") != null
                || request.getParameter("submit") != null;
        if (!save) {
            // The page loads its own data from billing_no.
            String opened = request.getParameter("billing_no");
            if (opened != null && BILL_NUMBER.matcher(opened).matches()) {
                return SUCCESS;
            }
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        // HTTP method names are case-sensitive (RFC 9110), so only an exact POST may save.
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        String savedId = request.getParameter("id");
        String savedBillingNo = request.getParameter("billingNo");
        if (savedId == null || !BILL_NUMBER.matcher(savedId).matches()
                || request.getParameterValues("id").length != 1
                || savedBillingNo == null || !BILL_NUMBER.matcher(savedBillingNo).matches()
                || request.getParameterValues("billingNo").length != 1) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        // Use the same canonical numeric values for persistence and redirect. Struts can otherwise
        // bind repeated parameters differently from HttpServletRequest.getParameter's first value.
        int savedBillId = Integer.parseInt(savedId);
        setId(Integer.toString(savedBillId));
        setBillingNo(Integer.toString(Integer.parseInt(savedBillingNo)));

        if (exceedsWidth(getW_diagnosis(), 120) || exceedsWidth(getW_problem(), 160)
                || exceedsWidth(getW_capreason(), 240) || exceedsWidth(getW_ftreatment(), 25)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST,
                    "Check the WCB character limits for diagnosis (120), prior problems (160), "
                            + "capability reason (240) and first treatment (25).");
            return NONE;
        }

        LocalDate serviceDate;
        try {
            serviceDate = StringUtils.isNullOrEmpty(getW_servicedate()) ? null : LocalDate.parse(getW_servicedate());
        } catch (DateTimeParseException invalid) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Check the WorkSafeBC service date.");
            return NONE;
        }
        String icd9 = getW_icd9() == null ? "" : getW_icd9().strip();
        if (icd9.length() > 5) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Check the five-character WorkSafeBC ICD-9 code.");
            return NONE;
        }
        // WorkSafeBC asks for these two answers only after a Yes. A settled claim is not sent again.
        if (!SUBMIT_SETTLE.equals(request.getParameter("submit"))) {
            if ("Y".equals(getW_rphysician()) && answer(getW_duration()) == null) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST,
                        "Choose a duration, or answer No for the regular physician.");
                return NONE;
            }
            if ("Y".equals(getW_rehab()) && answer(getW_rehabtype()) == null) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Choose a rehabilitation type, or answer No for rehab.");
                return NONE;
            }
        }
        Integer parsedDuration = null;
        String rawDuration = answer(getW_duration());
        if (rawDuration != null) {
            try {
                parsedDuration = Integer.valueOf(rawDuration.strip());
            } catch (NumberFormatException _) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Check the WorkSafeBC duration value.");
                return NONE;
            }
        }
        Double signedAdjustment = null;
        String rawAdjAmount = getAdjAmount();
        if (rawAdjAmount != null && !rawAdjAmount.isBlank()) {
            try {
                double dblAdj = Math.abs(Double.parseDouble(rawAdjAmount.strip()));
                // if 1 this adjustment is a debit
                if ("1".equals(getAdjType())) {
                    dblAdj = -dblAdj;
                }
                BillingHistoryDAO.amountReceivedText(dblAdj);
                signedAdjustment = dblAdj;
            } catch (IllegalArgumentException _) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Check the WorkSafeBC adjustment amount.");
                return NONE;
            }
        }
        // Older clients can omit a field. A posted blank must not clear a claim's fee.
        String fee = postedFee("w_feeitem", getW_feeitem());
        String extra = postedFee("w_extrafeeitem", getW_extrafeeitem());
        if ((fee != null && !FEE_ITEM.matcher(fee).matches()) || (extra != null && !FEE_ITEM.matcher(extra).matches())) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Check the five-digit WorkSafeBC fee item.");
            return NONE;
        }

        final Integer validatedDuration = parsedDuration;
        final Double validatedAdjustment = signedAdjustment;
        try {
            // The claim, invoice, history and form must all commit before a successful redirect.
            new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class))
                    .executeWithoutResult(transaction ->
                            saveCorrection(serviceDate, icd9, fee, extra, validatedAdjustment, validatedDuration));
        } catch (FormChanged ex) {
            response.sendError(HttpServletResponse.SC_CONFLICT,
                    "The WorkSafeBC claim or report may have changed. Reopen the claim and review it before saving.");
            return NONE;
        } catch (Exception ex) {
            log.error("WCB Teleplan Correction Query Error", ex);
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return NONE;
        }

        response.sendRedirect(request.getContextPath() + "/billing/CA/BC/billingTeleplanCorrectionWCB?billing_no=" + savedBillId);
        return NONE;
    }

    private static final class FormChanged extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    private String postedFee(String field, String value) {
        String code = value == null ? "" : value.strip();
        return code.isEmpty() && request.getParameter(field) == null ? null : code;
    }

    private void saveCorrection(LocalDate serviceDate, String icd9, String fee, String extra,
                                Double validatedAdjustment, Integer validatedDuration) {
        // The generic status writer commits independently. Change the managed claim under
        // the same row lock used by remittances, so a failed form save rolls it back too.
        BillingmasterDAO masters = SpringUtils.getBean(BillingmasterDAO.class);
        // Take locks in the same order as generation to avoid a correction/export deadlock.
        int invoice = Integer.parseInt(getBillingNo());
        Billing billing = billingDao.findForUpdate(invoice);
        var claim = masters.lockForRemittance(Integer.parseInt(getId()));
        if (claim == null || claim.getBillingNo() != invoice) {
            throw new FormChanged();
        }
        var current = masters.lockWcbCorrection(claim.getBillingmasterNo());
        String opened = request.getParameter("correctionFormId");
        String[] versions = request.getParameterValues("correctionVersion");
        if (current == null || (opened != null && !opened.equals(Integer.toString(current.formId())))
                || versions == null || versions.length != 1 || !current.version().equals(versions[0])) {
            throw new FormChanged();
        }
        Wcb w = wcbDao.find(current.formId());
        if (w == null) {
            throw new FormChanged();
        }
        correctFeeItem(w, claim, fee, extra);
        if (claim.getBillingCode().equals(w.getFeeItem())) {
            w.setBillAmount(claim.getBillAmount());
        }
        String status = this.getStatus();

        log.debug("adj amount " + this.getAdjAmount());
        if (SUBMIT_SETTLE.equals(request.getParameter("submit"))) {
            status = "S";
        }

        boolean statusChanged = false;
        if (!StringUtils.isNullOrEmpty(status)) {
            status = MSPReconcile.NOTSUBMITTED.equals(status) ? MSPReconcile.WCB : status;
            claim.setBillingstatus(status);
            statusChanged = true;
        }
        BillingHistoryDAO dao = new BillingHistoryDAO();
        // If the adjustment amount field isn't empty, create an archive of the adjustment
        if (validatedAdjustment != null) {
            dao.createBillingHistoryArchive(this.getId(), validatedAdjustment.doubleValue(), MSPReconcile.PAYTYPE_IA);
            boolean[] settled = {false};
            new MSPReconcile().settleIfBalanced(getId(), nextStatus -> {
                claim.setBillingstatus(nextStatus);
                settled[0] = true;
            });
            if (settled[0]) {
                statusChanged = true;
            }
        } else {
            /**
             * Ensure that an audit of the currently modified bill is captured
             */
            dao.createBillingHistoryArchive(this.getId());
        }
        // C02 uses the selected claim's P06, P08, P30, P36 and P40. Keep these in step with
        // the form without clearing existing values on a legacy submission that omitted a field.
        if (serviceDate != null) claim.setServiceDate(serviceDate.format(DateTimeFormatter.BASIC_ISO_DATE));
        if (!icd9.isEmpty()) claim.setDxCode1(icd9);
        String serviceLocation = getServiceLocation() == null ? "" : getServiceLocation().strip();
        if (!serviceLocation.isEmpty()) claim.setServiceLocation(serviceLocation);

        String submittedProvider = getProviderNo() == null ? "" : getProviderNo().strip();
        ProviderData provider = new ProviderData(submittedProvider);
        String payeeNo = provider.getBilling_no() == null ? "" : provider.getBilling_no().strip();
        String pracNo = provider.getOhip_no() == null ? "" : provider.getOhip_no().strip();
        String effectivePayeeNo = !payeeNo.isEmpty() ? payeeNo : pracNo;
        if (!effectivePayeeNo.isEmpty()) claim.setPayeeNo(effectivePayeeNo);
        if (!pracNo.isEmpty()) claim.setPractitionerNo(pracNo);

        // The page displays only this line's units. Other claims on the invoice may have their own edits.
        claim.setBillingUnit(getBillingUnit());

        if (billing != null) {
            boolean billingChanged = false;
            if (statusChanged && !StringUtils.isNullOrEmpty(claim.getBillingstatus())) {
                billing.setStatus(claim.getBillingstatus());
                billingChanged = true;
            }
            if (!pracNo.isEmpty()) {
                if (!submittedProvider.isEmpty() && !submittedProvider.equals(billing.getProviderNo())) {
                    billing.setProviderNo(submittedProvider);
                    billingChanged = true;
                }
                if (!pracNo.equals(billing.getProviderOhipNo())) {
                    billing.setProviderOhipNo(pracNo);
                    billingChanged = true;
                }
            }
            if (billingChanged) {
                billingDao.merge(billing);
            }
        }

        Demographic d = demographicManager.getDemographic(LoggedInInfo.getLoggedInInfoFromSession(request),
                Integer.toString(claim.getDemographicNo()));
        w.setFormEdited(new Date());
        w.setStatus("O");
        if (getW_reporttype() != null) w.setReportType(getW_reporttype());
        w.setfName(chartValueForForm(d.getFirstName(), w.getfName(), 12));
        w.setlName(chartValueForForm(d.getLastName(), w.getlName(), 18));
        w.setmName(this.getW_mname());
        w.setGender(d.getSex());
        w.setDob(ConversionUtils.fromDateString(d.getYearOfBirth() + "-" + d.getMonthOfBirth() + "-" + d.getDateOfBirth()));
        w.setAddress(chartValueForForm(d.getAddress(), w.getAddress(), 25));
        w.setCity(chartValueForForm(d.getCity(), w.getCity(), 20));
        String chartPostal = d.getPostal() == null ? null : d.getPostal().replaceAll("\\s+", "");
        w.setPostal(chartValueForForm(chartPostal, w.getPostal(), 6));
        var phone = WcbContactPhone.read(d.getPhone2());
        w.setArea(phone.area());
        w.setPhone(phone.number());
        w.setPhn(java.util.Objects.toString(d.getHin(), "").trim());
        w.setEmpName(this.getW_empname());
        w.setEmpArea(this.getW_emparea());
        w.setEmpPhone(this.getW_empphone());
        w.setWcbNo(this.getW_wcbno());
        w.setOpAddress(this.getW_opaddress());
        w.setOpCity(this.getW_opcity());
        w.setrPhysician(answer(this.getW_rphysician()));
        w.setDuration("Y".equals(this.getW_rphysician()) ? validatedDuration : null);
        w.setProblem(this.getW_problem());
        if (serviceDate != null) w.setServiceDate(java.sql.Date.valueOf(serviceDate));
        w.setDiagnosis(this.getW_diagnosis());
        if (!icd9.isEmpty()) w.setIcd9(icd9);
        if (getW_bp() != null) w.setBp(getW_bp());
        w.setSide(answer(this.getW_side()));
        if (getW_noi() != null) w.setNoi(getW_noi());
        w.setWork(answer(this.getW_work()));
        w.setWorkDate(ConversionUtils.fromDateString(this.getW_workdate()));
        w.setClinicInfo(this.getW_clinicinfo());
        w.setCapability(answer(this.getW_capability()));
        w.setCapReason(this.getW_capreason());
        w.setEstimate(answer(this.getW_estimate()));
        w.setRehab(answer(this.getW_rehab()));
        w.setRehabType("Y".equals(this.getW_rehab()) ? answer(this.getW_rehabtype()) : null);
        w.setWcbAdbvisor(answer(this.getW_wcbadvisor()));
        w.setfTreatment(this.getW_ftreatment());
        if (getW_estimatedate() != null) w.setEstimateDate(ConversionUtils.fromDateString(getW_estimatedate()));
        w.setToFollow(answer(this.getW_tofollow()));
        w.setDoi(ConversionUtils.fromDateString(this.getW_doi()));
        w.setServiceLocation(answer(this.getServiceLocation()));
        if (!submittedProvider.isEmpty()) {
            w.setProviderNo(submittedProvider);
            w.setPayeeNo(!payeeNo.isEmpty() ? provider.getBilling_no() : (!pracNo.isEmpty() ? pracNo : provider.getBilling_no()));
            w.setPracNo(provider.getOhip_no());
        }
        wcbDao.merge(w);
    }

    /** The answer of a list box, or null for the blank choice: the columns hold null for "not answered". */
    private static String answer(String posted) {
        return posted == null || posted.isBlank() ? null : posted;
    }

    private static boolean exceedsWidth(String value, int width) {
        return value != null && value.codePointCount(0, value.length()) > width;
    }

    // The chart can omit the city (required on the form) or exceed the WCB column widths.
    // Keep the recorded worker details in those cases. Never shorten a name or address to fit.
    private static String chartValueForForm(String chart, String recorded, int width) {
        if (chart == null || chart.isBlank() || exceedsWidth(chart, width)) {
            return recorded;
        }
        return chart;
    }


    // A form may cover two claims. Only the selected line can be recoded, and changing
    // its code must not reprice a historical claim using today's fee schedule.
    private static void correctFeeItem(Wcb form, Billingmaster claim, String fee, String extra) {
        boolean changePrimary = fee != null && !fee.equals(form.getFeeItem());
        boolean changeExtra = extra != null && !extra.equals(form.getExtraFeeItem());
        if (!changePrimary && !changeExtra) return;

        String oldCode = changePrimary ? form.getFeeItem() : form.getExtraFeeItem();
        String otherCode = changePrimary ? form.getExtraFeeItem() : form.getFeeItem();
        String newCode = changePrimary ? fee : extra;
        if ((changePrimary && changeExtra) || !claim.getBillingCode().equals(oldCode)
                || claim.getBillingCode().equals(otherCode) || newCode.equals(otherCode)) {
            throw new FormChanged();
        }
        claim.setBillingCode(newCode);
        if (changePrimary) {
            form.setFeeItem(newCode);
        } else {
            form.setExtraFeeItem(newCode);
        }
    }

    private String id = "", demographicNumber = "", lastName = "", firstName = "", yearOfBirth = "", monthOfBirth = "", dayOfBirth = "", address = "", city = "", province = "", postal = "", hin = "", practitioner = "", billingUnit = "", billingCode = "", billingAmount = "", serviceLocation = "", date = "", billingNo = "", dataSeqNo = "", w_mname = "", w_gender = "", w_doi = "", w_area = "", w_phone = "", w_empname = "", w_emparea = "", w_empphone = "", w_wcbno = "", w_opaddress = "", w_opcity = "", w_rphysician = "", w_duration = "", w_ftreatment = "", w_problem = "", w_servicedate = "", w_diagnosis = "", w_side = "", w_work = "", w_workdate = "", w_clinicinfo = "", w_capability = "", w_capreason = "", w_estimate = "", w_rehab = "", w_rehabtype = "", w_tofollow = "", w_wcbadvisor = "", w_feeitem = "", status = "", formNeeded = "", providerNo = "", w_payeeno = "", w_pracno = "";
    // The earlier JSP omitted unchecked code fields. Keep omitted values, while accepting an
    // explicit edit (including clearing a text field).
    private String legacyReportType;
    private String w_reporttype, w_icd9, w_bp, w_noi, w_extrafeeitem, w_estimatedate;
    private String xml_status;
    private String adjType;
    private String adjAmount;

    public String getId() {
        return id;
    }

    @StrutsParameter
    public void setId(String id) {
        this.id = id;
    }

    public String getDemographicNumber() {
        return demographicNumber;
    }

    @StrutsParameter
    public void setDemographicNumber(String demographicNumber) {
        this.demographicNumber = demographicNumber;
    }

    public String getLastName() {
        return lastName;
    }

    @StrutsParameter
    public void setLastName(String lastName) {
        this.lastName = lastName;
    }

    public String getFirstName() {
        return firstName;
    }

    @StrutsParameter
    public void setFirstName(String firstName) {
        this.firstName = firstName;
    }

    public String getYearOfBirth() {
        return yearOfBirth;
    }

    @StrutsParameter
    public void setYearOfBirth(String yearOfBirth) {
        this.yearOfBirth = yearOfBirth;
    }

    public String getMonthOfBirth() {
        return monthOfBirth;
    }

    @StrutsParameter
    public void setMonthOfBirth(String monthOfBirth) {
        this.monthOfBirth = monthOfBirth;
    }

    public String getDayOfBirth() {
        return dayOfBirth;
    }

    @StrutsParameter
    public void setDayOfBirth(String dayOfBirth) {
        this.dayOfBirth = dayOfBirth;
    }

    public String getAddress() {
        return address;
    }

    @StrutsParameter
    public void setAddress(String address) {
        this.address = address;
    }

    public String getCity() {
        return city;
    }

    @StrutsParameter
    public void setCity(String city) {
        this.city = city;
    }

    public String getProvince() {
        return province;
    }

    @StrutsParameter
    public void setProvince(String province) {
        this.province = province;
    }

    public String getPostal() {
        return postal;
    }

    @StrutsParameter
    public void setPostal(String postal) {
        this.postal = postal;
    }

    public String getHin() {
        return hin;
    }

    @StrutsParameter
    public void setHin(String hin) {
        this.hin = hin;
    }

    public String getPractitioner() {
        return practitioner;
    }

    @StrutsParameter
    public void setPractitioner(String practitioner) {
        this.practitioner = practitioner;
    }

    public String getBillingUnit() {
        return billingUnit;
    }

    @StrutsParameter
    public void setBillingUnit(String billingUnit) {
        this.billingUnit = billingUnit;
    }

    public String getBillingCode() {
        return billingCode;
    }

    @StrutsParameter
    public void setBillingCode(String billingCode) {
        this.billingCode = billingCode;
    }

    public String getBillingAmount() {
        return billingAmount;
    }

    @StrutsParameter
    public void setBillingAmount(String billingAmount) {
        this.billingAmount = billingAmount;
    }

    public String getServiceLocation() {
        return serviceLocation;
    }

    @StrutsParameter
    public void setServiceLocation(String serviceLocation) {
        this.serviceLocation = serviceLocation;
    }

    public String getDate() {
        return date;
    }

    @StrutsParameter
    public void setDate(String date) {
        this.date = date;
    }

    public String getBillingNo() {
        return billingNo;
    }

    @StrutsParameter
    public void setBillingNo(String billingNo) {
        this.billingNo = billingNo;
    }

    public String getDataSeqNo() {
        return dataSeqNo;
    }

    @StrutsParameter
    public void setDataSeqNo(String dataSeqNo) {
        this.dataSeqNo = dataSeqNo;
    }

    // Older correction callers use the original one-t property. Always prefer the
    // current form field, including an explicit clear, regardless of binding order.
    public String getW_reportype() {
        return getW_reporttype();
    }

    @StrutsParameter
    public void setW_reportype(String value) {
        legacyReportType = value;
    }

    public String getW_reporttype() {
        return w_reporttype != null ? w_reporttype : legacyReportType;
    }

    @StrutsParameter
    public void setW_reporttype(String w_reporttype) {
        this.w_reporttype = w_reporttype;
    }

    public String getW_mname() {
        return w_mname;
    }

    @StrutsParameter
    public void setW_mname(String w_mname) {
        this.w_mname = w_mname;
    }

    public String getW_gender() {
        return w_gender;
    }

    @StrutsParameter
    public void setW_gender(String w_gender) {
        this.w_gender = w_gender;
    }

    public String getW_doi() {
        return w_doi;
    }

    @StrutsParameter
    public void setW_doi(String w_doi) {
        this.w_doi = w_doi;
    }

    public String getW_area() {
        return w_area;
    }

    @StrutsParameter
    public void setW_area(String w_area) {
        this.w_area = w_area;
    }

    public String getW_phone() {
        return w_phone;
    }

    @StrutsParameter
    public void setW_phone(String w_phone) {
        this.w_phone = w_phone;
    }

    public String getW_empname() {
        return w_empname;
    }

    @StrutsParameter
    public void setW_empname(String w_empname) {
        this.w_empname = w_empname;
    }

    public String getW_emparea() {
        return w_emparea;
    }

    @StrutsParameter
    public void setW_emparea(String w_emparea) {
        this.w_emparea = w_emparea;
    }

    public String getW_empphone() {
        return w_empphone;
    }

    @StrutsParameter
    public void setW_empphone(String w_empphone) {
        this.w_empphone = w_empphone;
    }

    public String getW_wcbno() {
        return w_wcbno;
    }

    @StrutsParameter
    public void setW_wcbno(String w_wcbno) {
        this.w_wcbno = w_wcbno;
    }

    public String getW_opaddress() {
        return w_opaddress;
    }

    @StrutsParameter
    public void setW_opaddress(String w_opaddress) {
        this.w_opaddress = w_opaddress;
    }

    public String getW_opcity() {
        return w_opcity;
    }

    @StrutsParameter
    public void setW_opcity(String w_opcity) {
        this.w_opcity = w_opcity;
    }

    public String getW_rphysician() {
        return w_rphysician;
    }

    @StrutsParameter
    public void setW_rphysician(String w_rphysician) {
        this.w_rphysician = w_rphysician;
    }

    public String getW_duration() {
        return w_duration;
    }

    @StrutsParameter
    public void setW_duration(String w_duration) {
        this.w_duration = w_duration;
    }

    public String getW_ftreatment() {
        return w_ftreatment;
    }

    @StrutsParameter
    public void setW_ftreatment(String w_ftreatment) {
        this.w_ftreatment = Misc.stripLineBreaks(w_ftreatment);
    }

    public String getW_problem() {
        return w_problem;
    }

    @StrutsParameter
    public void setW_problem(String w_problem) {
        this.w_problem = Misc.stripLineBreaks(w_problem);
    }

    public String getW_servicedate() {
        return w_servicedate;
    }

    @StrutsParameter
    public void setW_servicedate(String w_servicedate) {
        this.w_servicedate = w_servicedate;
    }

    public String getW_diagnosis() {
        return w_diagnosis;
    }

    @StrutsParameter
    public void setW_diagnosis(String w_diagnosis) {
        this.w_diagnosis = Misc.stripLineBreaks(w_diagnosis);
    }

    public String getW_icd9() {
        return w_icd9;
    }

    @StrutsParameter
    public void setW_icd9(String w_icd9) {
        this.w_icd9 = w_icd9;
    }

    public String getW_bp() {
        return w_bp;
    }

    @StrutsParameter
    public void setW_bp(String w_bp) {
        this.w_bp = w_bp;
    }

    public String getW_side() {
        return w_side;
    }

    @StrutsParameter
    public void setW_side(String w_side) {
        this.w_side = w_side;
    }

    public String getW_noi() {
        return w_noi;
    }

    @StrutsParameter
    public void setW_noi(String w_noi) {
        this.w_noi = w_noi;
    }

    public String getW_work() {
        return w_work;
    }

    @StrutsParameter
    public void setW_work(String w_work) {
        this.w_work = w_work;
    }

    public String getW_workdate() {
        return w_workdate;
    }

    @StrutsParameter
    public void setW_workdate(String w_workdate) {
        this.w_workdate = w_workdate;
    }

    public String getW_clinicinfo() {
        return w_clinicinfo;
    }

    @StrutsParameter
    public void setW_clinicinfo(String w_clinicinfo) {
        this.w_clinicinfo = Misc.stripLineBreaks(w_clinicinfo);
    }

    public String getW_capability() {
        return w_capability;
    }

    @StrutsParameter
    public void setW_capability(String w_capability) {
        this.w_capability = w_capability;
    }

    public String getW_capreason() {
        return w_capreason;
    }

    @StrutsParameter
    public void setW_capreason(String w_capreason) {
        this.w_capreason = Misc.stripLineBreaks(w_capreason);
    }

    public String getW_estimate() {
        return w_estimate;
    }

    @StrutsParameter
    public void setW_estimate(String w_estimate) {
        this.w_estimate = w_estimate;
    }

    public String getW_rehab() {
        return w_rehab;
    }

    @StrutsParameter
    public void setW_rehab(String w_rehab) {
        this.w_rehab = w_rehab;
    }

    public String getW_rehabtype() {
        return w_rehabtype;
    }

    @StrutsParameter
    public void setW_rehabtype(String w_rehabtype) {
        this.w_rehabtype = w_rehabtype;
    }

    public String getW_estimatedate() {
        return w_estimatedate;
    }

    @StrutsParameter
    public void setW_estimatedate(String w_estimatedate) {
        this.w_estimatedate = w_estimatedate;
    }

    public String getW_tofollow() {
        return w_tofollow;
    }

    @StrutsParameter
    public void setW_tofollow(String w_tofollow) {
        this.w_tofollow = w_tofollow;
    }

    public String getW_wcbadvisor() {
        return w_wcbadvisor;
    }

    @StrutsParameter
    public void setW_wcbadvisor(String w_wcbadvisor) {
        this.w_wcbadvisor = w_wcbadvisor;
    }

    public String getW_feeitem() {
        return w_feeitem;
    }

    @StrutsParameter
    public void setW_feeitem(String w_feeitem) {
        this.w_feeitem = w_feeitem;
    }

    public String getW_extrafeeitem() {
        return w_extrafeeitem;
    }

    @StrutsParameter
    public void setW_extrafeeitem(String w_extrafeeitem) {
        this.w_extrafeeitem = w_extrafeeitem;
    }

    public String getStatus() {
        return status;
    }

    @StrutsParameter
    public void setStatus(String status) {
        this.status = status;
    }

    public String getFormNeeded() {
        return formNeeded;
    }

    @StrutsParameter
    public void setFormNeeded(String formNeeded) {
        this.formNeeded = formNeeded;
    }

    public String getProviderNo() {
        return providerNo;
    }

    @StrutsParameter
    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    public String getW_payeeno() {
        return w_payeeno;
    }

    @StrutsParameter
    public void setW_payeeno(String w_payeeno) {
        this.w_payeeno = w_payeeno;
    }

    public String getW_pracno() {
        return w_pracno;
    }

    @StrutsParameter
    public void setW_pracno(String w_pracno) {
        this.w_pracno = w_pracno;
    }

    public String getXml_status() {
        return xml_status;
    }

    @StrutsParameter
    public void setXml_status(String xml_status) {
        this.xml_status = xml_status;
    }

    public String getAdjType() {
        return adjType;
    }

    @StrutsParameter
    public void setAdjType(String adjType) {
        this.adjType = adjType;
    }

    public String getAdjAmount() {
        return adjAmount;
    }

    @StrutsParameter
    public void setAdjAmount(String adjAmount) {
        this.adjAmount = adjAmount;
    }
}
