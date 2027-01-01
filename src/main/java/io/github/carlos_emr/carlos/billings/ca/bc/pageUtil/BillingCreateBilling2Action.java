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

import io.github.carlos_emr.carlos.billings.ca.bc.service.BcFeeResolver;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanClaimFields;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.entities.PaymentType;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.AgeValidator;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.ServiceCodeValidationLogic;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.SexValidator;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.WCBCodes;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingFormData;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingBillingManager.BillingItem;
import io.github.carlos_emr.carlos.demographic.data.DemographicData;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;

import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class BillingCreateBilling2Action extends ActionSupport {
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);


    /** Validation-failure redirect target — the Struts entry for the billing form. */
    private static final String BILLING_REDIRECT = "/billing";

    /** A billing form (service type) code as the bill form posts it. */
    private static final Pattern BILL_FORM_CODE = Pattern.compile("[A-Za-z0-9_-]{1,20}");

    /** The line break a BC billing message ends in ({@code <br/>} or {@code <br />}). */
    private static final Pattern TRAILING_BREAK = Pattern.compile("\\s*<br\\s*/?>\\s*$", Pattern.CASE_INSENSITIVE);

    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();

    private static final Logger log = MiscUtils.getLogger();

    private ServiceCodeValidationLogic vldt = new ServiceCodeValidationLogic();
    private ArrayList<String> patientDX = new ArrayList<String>(); //List of disease codes for current patient

    public String execute() throws IOException, ServletException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }

        List<String> errors = new ArrayList<>();
        BillingBillingManager bmanager = new BillingBillingManager();

        bmanager.setBillTtype(this.getXml_billtype());

        /**
         * This service list is not necessary
         */
        String[] service = new String[0]; //this.getService();
        String other_service1 = StringUtils.trimToEmpty(this.getXml_other1());
        String other_service2 = StringUtils.trimToEmpty(this.getXml_other2());
        String other_service3 = StringUtils.trimToEmpty(this.getXml_other3());
        String other_service1_unit = this.getXml_other1_unit();
        String other_service2_unit = this.getXml_other2_unit();
        String other_service3_unit = this.getXml_other3_unit();

        // The bill this window's form belongs to, named by its key (issue #4673). It used to be the
        // login-wide session bill, i.e. whichever bill another window opened last.
        BillingSessionBean bean = BcBillStaging.resume(request);
        if (bean == null) {
            // Its bill was dropped for newer ones, or the form names none: told, as the save step
            // tells it, that its billing session expired.
            BillingSaveBilling2Action.rejectExpiredBillingSession(request, response);
            return NONE;
        }
        // A change of bill type does not change the patient whose chart Continue reads.
        int patient = billingPatientId(bean.getPatientNo());
        PatientRecordAccess.require(securityInfoManager, loggedInInfo, Integer.toString(patient), "_billing", "r");
        Demographic demo = new DemographicData().getDemographic(loggedInInfo, bean.getPatientNo());
        this.patientDX = vldt.getPatientDxCodes(demo.getDemographicNo().toString());
        ArrayList<BillingItem> billItem;
        String codeWithoutPrice = null;
        try {
            billItem = bmanager.getDups2(BcFeeResolver.dayOf(getXml_appointment_date()), service, other_service1,
                    other_service2, other_service3,
                    other_service1_unit,
                    other_service2_unit,
                    other_service3_unit);
        } catch (BillingBillingManager.UnreadablePriceException noPrice) {
            // Refused below, once the bill holds what the form shows again.
            billItem = new ArrayList<>();
            codeWithoutPrice = noPrice.getServiceCode();
        }
        BillingFormData billform = new BillingFormData();
        keepChosenBillForm(bean, billform);
        String payMeth = this.getXml_encounter();
        bean.setGrandtotal(bmanager.getGrandTotal(billItem));
        bean.setPatientLastName(demo.getLastName());
        bean.setPatientFirstName(demo.getFirstName());
        bean.setPatientDoB(DemographicData.getDob(demo));
        bean.setPatientAddress1(demo.getAddress());
        bean.setPatientAddress2(demo.getCity());
        bean.setPatientPostal(demo.getPostal());
        bean.setPatientSex(demo.getSex());
        bean.setPatientPHN(TeleplanClaimFields.patientNumber(demo, bean.getBillRegion()));
        bean.setPatientHCType(demo.getHcType());
        bean.setPatientAge(demo.getAge());
        bean.setBillingType(this.getXml_billtype());
        bean.setPaymentType(payMeth);

        if (payMeth.equals("8")) {
            bean.setEncounter("E");
        } else {
            bean.setEncounter("O");
        }

        bean.setWcbId(request.getParameter("WCBid"));
        bean.setVisitType(this.getXml_visittype());
        bean.setVisitLocation(this.getXml_location());
        bean.setServiceDate(this.getXml_appointment_date());
        bean.setStartTimeHr(this.getXml_starttime_hr());
        bean.setStartTimeMin(this.getXml_starttime_min());
        bean.setEndTimeHr(this.getXml_endtime_hr());
        bean.setEndTimeMin(this.getXml_endtime_min());

        bean.setAdmissionDate(this.getXml_vdate());
        bean.setBillingProvider(this.getXml_provider());
        bean.setBillingPracNo(billform.getPracNo(this.getXml_provider()));
        bean.setBillingGroupNo(billform.getGroupNo(this.getXml_provider()));
        bean.setDx1(this.getXml_diagnostic_detail1());
        bean.setDx2(this.getXml_diagnostic_detail2());
        bean.setDx3(this.getXml_diagnostic_detail3());
        bean.setReferral1(this.getXml_refer1());
        bean.setReferral2(this.getXml_refer2());
        bean.setReferType1(this.getRefertype1());
        bean.setReferType2(this.getRefertype2());
        bean.setBillItem(billItem);
        bean.setCorrespondenceCode(this.getCorrespondenceCode());
        bean.setNotes(this.getNotes());
        bean.setDependent(StringUtils.isBlank(getDependent())
                ? TeleplanClaimFields.defaultDependent(demo, bean.getBillRegion()) : getDependent());
        bean.setAfterHours(this.getAfterHours());
        bean.setTimeCall(this.getTimeCall());
        bean.setSubmissionCode(this.getSubmissionCode());
        bean.setShortClaimNote(this.getShortClaimNote());
        bean.setService_to_date(this.getService_to_date());
        bean.setIcbc_claim_no(this.getIcbc_claim_no());
        bean.setMessageNotes(this.getMessageNotes());
        bean.setMva_claim_code(this.getMva_claim_code());
        bean.setFacilityNum(this.getFacilityNum());
        bean.setFacilitySubNum(this.getFacilitySubNum());
        ArrayList<PaymentType> lst = billform.getPaymentTypes();
        for (int i = 0; i < lst.size(); i++) {
            PaymentType tp = lst.get(i);
            if (tp.getId().equals(payMeth)) {
                bean.setPaymentTypeName(tp.getPaymentType());
                break;
            }

        }
        // Store the updated bill again under its key (a mutated session value is not seen by a
        // container that persists or replicates sessions).
        if (!BcBillStaging.saveEditor(request, bean)) {
            return refuseStaleEditor();
        }
        if (codeWithoutPrice != null) {
            // Not a warning that ignoreWarn may override: the bill has no amount.
            addActionError(getText("oscar.billing.CA.BC.billingBC.error.codeWithoutPrice", new String[]{codeWithoutPrice}));
            return refuse(bean, null);
        }
        log.debug("Ignore warnings ? {}", LogSafe.sanitize(request.getParameter("ignoreWarn")));
        // Database availability is never a business warning that ignoreWarn may override.
        BillingServiceDao rules = SpringUtils.getBean(BillingServiceDao.class);
        try {
            timeRules = rules.findTimeRules();
            conditionRules = rules.findAllConditionRules();
            if (timeRules == null || conditionRules == null) throw new org.springframework.dao.DataRetrievalFailureException("Billing rules are unavailable");
        } catch (jakarta.persistence.PersistenceException | org.springframework.dao.DataAccessException
                | org.springframework.transaction.TransactionException failure) {
            addActionError(getText("oscarMDS.patientSearch.errorDatabase"));
            return refuse(bean, null);
        }
        if (request.getParameter("ignoreWarn") == null) {
            validateServiceCodeList(billItem, demo, errors);
            validateDxCodeList(bean, errors);
            validateServiceCodeTimes(billItem, errors);

            for (Iterator<BillingItem> iter = billItem.iterator(); iter.hasNext(); ) {
                BillingItem item = iter.next();
                validateCDMCodeConditions(errors, demo.getDemographicNo().toString(),
                        item.getServiceCode());
            }

            if (!errors.isEmpty()) {
                validateCodeLastBilled(request, errors, demo.getDemographicNo().toString());
                return refuse(bean, null);
            }
            validate00120(errors, demo, billItem, bean.getServiceDate());
            if (!errors.isEmpty()) {
                validateCodeLastBilled(request, errors, demo.getDemographicNo().toString());
                return refuse(bean, null);
            }
            this.validatePatientManagementCodes(errors, demo, billItem,
                    bean.getServiceDate());
            if (!errors.isEmpty()) {
                validateCodeLastBilled(request, errors, demo.getDemographicNo().toString());
                return refuse(bean, null);
            }
        }

        // Checked here as well as in the browser: for a patient without a WCB form the page has no choice of
        // forms, so its own rule never runs. Save refuses the bill too, but cannot say that the form is missing.
        if ("WCB".equals(bean.getBillingType()) && StringUtils.isBlank(request.getParameter("WCBid"))) {
            addActionError(getText("oscar.billing.CA.BC.billingBC.wcb.error.formRequired"));
            return refuse(bean, null);
        }

        if (request.getParameter("WCBid") != null) {
            MiscUtils.getLogger().debug("WCB id is not null {}", LogSafe.sanitize(request.getParameter("WCBid")));
            List<String> errs = null;
            // By its bean name, as every other caller finds it: the context holds two beans of this
            // type (the scanned billingmasterDAO and applicationContext.xml's BillingmasterDAO), so a
            // lookup by type alone failed and every WCB Continue answered HTTP 500.
            BillingmasterDAO billingmasterDAO = SpringUtils.getBean(BillingmasterDAO.class);
            WCB wcbForm = patientsWcbForm(billingmasterDAO, request.getParameter("WCBid"), demo.getDemographicNo());
            if (wcbForm == null) {
                // Only a crafted post names another patient's form: answered as plainly as the
                // expired-bill refusal, without billing anything.
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                response.setContentType("text/plain;charset=UTF-8");
                response.setHeader("X-Content-Type-Options", "nosniff");
                response.getWriter().write("This WCB form is not this patient's.");
                return NONE;
            }

            for (Iterator<BillingItem> iter = billItem.iterator(); iter.hasNext(); ) {
                BillingItem item = iter.next();
                String sc = item.getServiceCode();
                boolean formNeeded = WCBCodes.getInstance().isFormNeeded(sc);
                MiscUtils.getLogger().debug("code:" + sc + " form needed " + formNeeded);
                if (formNeeded) {
                    MiscUtils.getLogger().debug("Setting form needed 1");
                    errs = wcbForm.verifyEverythingOnForm();
                    if (errs != null && errs.size() > 0) {
                        return refuse(bean, errs);
                    }
                } else {
                    errs = wcbForm.verifyFormNotNeeded();
                }
            }
            if (errs != null && errs.size() > 0) {
                MiscUtils.getLogger().debug("Setting form needed 2");
                return refuse(bean, errs);
            }
        }

        //We want this alert to show up regardless
        //However we don't necessarily want it to force the user to enter a bill
        validateCodeLastBilled(request, errors, demo.getDemographicNo().toString());


        //if fromBilling is true set forward to WCB Form
////    if ("true".equals(fromBilling)) {
////      if (this.getXml_billtype().equalsIgnoreCase("WCB")) {
////        WCBForm wcbForm = new WCBForm();
////        wcbForm.Set(bean);
////        request.setAttribute("WCBForm", wcbForm);
////        wcbForm.setFormNeeded("1");
////        wcbForm.setProviderNo(bean.getApptProviderNo());
////        wcbForm.setDoValidate(true);
////
////        return "WCB";
////      }
////    }
        return SUCCESS;
    }

    /**
     * Records on the bill the billing form the window shows now. Choosing another form reloads the
     * code table in place without changing the staged bill, so without this a validation return
     * or Go Back would show the code table of the form the bill was opened with. Only a known
     * billing form is taken; anything else leaves the bill's form as it was.
     */
    void keepChosenBillForm(BillingSessionBean bean, BillingFormData billform) {
        if (billForm != null && BILL_FORM_CODE.matcher(billForm).matches() && billform.serviceExists(billForm)) {
            bean.setBillForm(billForm);
        }
    }

    /** BC billing accepts short, zero-padded legacy patient numbers as well as canonical IDs. */
    static int billingPatientId(String raw) {
        return raw != null && raw.matches("[0-9]{1,9}") ? Integer.parseInt(raw) : positiveId(raw);
    }

    /** Canonical positive INT as stored for a WCB report or its patient, or zero if invalid. */
    static int positiveId(String value) {
        try {
            int id = Integer.parseInt(value);
            return id > 0 && Integer.toString(id).equals(value) ? id : 0;
        } catch (NumberFormatException _) {
            return 0;
        }
    }

    /**
     * The WCB form a WCB bill names, when it is one of the bill's own patient's forms. The bill form
     * lists only that patient's forms; a form of another patient would be billed, and its report
     * sent to WorkSafeBC, for this patient.
     *
     * @return the form, or null for a malformed id, a form that does not exist or another
     *         patient's form
     */
    static WCB patientsWcbForm(BillingmasterDAO dao, String wcbId, Integer patient) {
        if (positiveId(wcbId) == 0) {
            return null;
        }
        WCB form = dao.getWCBForm(wcbId);
        return form != null && Integer.valueOf(form.getDemographic_no()).equals(patient) ? form : null;
    }

    /**
     * Sends a refused Continue back to its bill form with the reasons held on the bill, so the
     * form shows them on its next render (issue #4864 item 10, finding 432). They used to be set as
     * request attributes, which the redirect drops, so the form came back without saying why.
     *
     * @param bean the bill being continued
     * @param wcbFormNeeds the bundle keys of what the chosen WCB form lacks, or null
     * @return {@code NONE}, the redirect having been sent
     */
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    String refuse(BillingSessionBean bean, List<String> wcbFormNeeds) throws IOException {
        List<String> messages = new ArrayList<>();
        for (String message : getActionErrors()) {
            // Each bundle message ends in a <br/> that laid them out in one block; the form lists them.
            messages.add(TRAILING_BREAK.matcher(message).replaceFirst(""));
        }
        bean.holdRefusal(messages, wcbFormNeeds);
        if (!BcBillStaging.saveCurrent(request, bean)) {
            return refuseStaleEditor();
        }
        response.sendRedirect(billingRedirect());
        return NONE;
    }

    private String refuseStaleEditor() throws IOException {
        RefusalNotice.send(request, response, HttpServletResponse.SC_CONFLICT,
                FormSubmissionGuard.messageKey(FormSubmissionGuard.Verdict.STALE), "The billing editor is out of date");
        return NONE;
    }

    private String billingRedirect() {
        return request.getContextPath() + BILLING_REDIRECT + "?" + BcBillStaging.KEY_PARAMETER + "="
                + request.getAttribute(BcBillStaging.KEY_ATTRIBUTE);
    }

    /**
     * validateServiceCodeTimes
     *
     * @param errors ActionMessages
     */
    private transient List<BillingServiceDao.TimeRule> timeRules;
    private transient List<BillingServiceDao.ConditionRule> conditionRules;

    private void validateServiceCodeTimes(ArrayList<BillingItem> billItems,
                                          List<String> errors) {
        List<BillingServiceDao.TimeRule> results = timeRules;
        java.util.Objects.requireNonNull(results, "Mandatory time rules must be loaded");

        for (int i = 0; i < billItems.size(); i++) {
            BillingItem item = billItems.get(i);
            boolean noStartHour = this.getXml_starttime_hr() == null ||
                    "".equals(this.getXml_starttime_hr());
            boolean noStartMinute = (this.getXml_starttime_min() == null ||
                    "".equals(this.getXml_starttime_min()));
            boolean noStartTime = noStartHour && noStartMinute;

            boolean noEndHour = this.getXml_endtime_hr() == null ||
                    "".equals(this.getXml_endtime_hr());
            boolean noEndMinute = (this.getXml_endtime_min() == null ||
                    "".equals(this.getXml_endtime_min()));
            boolean noEndTime = noEndHour && noEndMinute;
            String svcCode = item.getServiceCode();
            for (BillingServiceDao.TimeRule rule : results) {
                String codeToCompare = rule.serviceCode();
                if (codeToCompare.equals(svcCode)) {
                    //if the specified code requires a start time
                    if ("0".equals(rule.timeRange())) {
                        if (noStartTime) {
                            errors.add("oscar.billing.CA.BC.billingBC.error.startTimeNeeded");
                            addActionError(getText("oscar.billing.CA.BC.billingBC.error.startTimeNeeded", new String[]{item.getServiceCode()}));
                        }
                    } else if ("1".equals(rule.timeRange())) {
                        if (noStartTime || noEndTime) {
                            errors.add("oscar.billing.CA.BC.billingBC.error.startTimeandEndNeeded");
                            addActionError(getText("oscar.billing.CA.BC.billingBC.error.startTimeandEndNeeded", new String[]{item.getServiceCode()}));
                        }
                    }
                }
            }
        }
    }

    /**
     * Validates a String array of diagnostic codes and adds an ActionMessage
     * to the ActionMessages object, for any of the codes that don't validate
     * successfully
     *
     * @param errors ActionMessages
     */

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private void validateDxCodeList(BillingSessionBean bean,
                                    List<String> errors) {
        BillingAssociationPersistence per = new BillingAssociationPersistence();
        String[] dxcodes = {bean.getDx1(), bean.getDx2(), bean.getDx3()};

        // this code only applies to the special MSP Dx code table when billing MSP.
        // The bill type the clinician chose is stored with setBillingType above. getBillType() holds only
        // the form's "Pri" default (billingBC.jsp), so reading it skipped this check for every bill.
        String billType = bean.getBillingType();
        for (int i = 0; i < dxcodes.length; i++) {
            String code = dxcodes[i];
            if (("MSP".equalsIgnoreCase(billType) || "ICBC".equalsIgnoreCase(billType) || "WCB".equalsIgnoreCase(billType))
                    && (code != null && !code.equals("") && !per.dxcodeExists(code))) {
                errors.add("oscar.billing.CA.BC.billingBC.error.invaliddxcode");
                addActionError(getText("oscar.billing.CA.BC.billingBC.error.invaliddxcode", new String[]{code}));

            }
        }
    }

    /**
     * Validates a String array of service codes and adds and ActionMessage
     * to the ActionMessages object, for any of the codes that don't validate
     * successfully
     *
     * @param demo   Demographic
     * @param errors ActionMessages
     */
    private void validateServiceCodeList(ArrayList<BillingItem> billItems,
                                         Demographic demo,
                                         List<String> errors) {
        BillingAssociationPersistence per = new BillingAssociationPersistence();
        for (int i = 0; i < billItems.size(); i++) {
            BillingItem item = billItems.get(i);
            if (per.serviceCodeExists(item.
                    getServiceCode())) {
                AgeValidator age = (AgeValidator) vldt.getAgeValidator(item.
                        getServiceCode(), demo);
                SexValidator sex = (SexValidator) vldt.getSexValidator(item.
                        getServiceCode(), demo);
                if (!age.isValid()) {
                    errors.add("oscar.billing.CA.BC.billingBC.error.invalidAge");
                    addActionError(getText("oscar.billing.CA.BC.billingBC.error.invalidAge", new String[]{item.getServiceCode(),
                            String.valueOf(demo.getAgeInYears()),
                            age.getDescription()}));
                }
                if (!sex.isValid()) {
                    errors.add("oscar.billing.CA.BC.billingBC.error.invalidSex");
                    addActionError(getText("oscar.billing.CA.BC.billingBC.error.invalidSex", new String[]{item.getServiceCode(), demo.getSex(), sex.getGender()}));
                }
            } else {
                errors.add("oscar.billing.CA.BC.billingBC.error.invalidsvccode");
                addActionError(getText("oscar.billing.CA.BC.billingBC.error.invalidsvccode", new String[]{item.getServiceCode()}));
            }

        }
    }

    private void validate00120(List<String> errors,
                               Demographic demo,
                               ArrayList<BillingItem> billItem, String serviceDate) {
        for (Iterator<BillingItem> iter = billItem.iterator(); iter.hasNext(); ) {
            BillingItem item = iter.next();
            String[] cnlsCodes = CarlosProperties.getInstance().getProperty(
                    "COUNSELING_CODES", "").split(",");
            Vector vCodes = new Vector(Arrays.asList(cnlsCodes));
            if (vCodes.contains(item.getServiceCode())) {
                if (!vldt.hasMore00120Codes(demo.getDemographicNo().toString(),
                        item.getServiceCode(), serviceDate)) {
                    errors.add("oscar.billing.CA.BC.billingBC.error.noMore00120");
                    addActionError(getText("oscar.billing.CA.BC.billingBC.error.noMore00120"));
                }
                break;
            }
        }
    }

    /**
     * The rules for the 145015  code are as follows:
     * A maximum of 6 units may be billed per calendar year
     * A maximum of 4 units may be billed on any given day
     *
     * @param serviceDate String - The date of service
     * @return boolean -  true if the specified service is billable
     */
    private void validatePatientManagementCodes(List<String> errors,
                                                Demographic demo,
                                                ArrayList<BillingItem> billItem,
                                                String serviceDate) {
        HashMap<String, Double> mgmCodeCount = new HashMap<String, Double>();
        mgmCodeCount.put("14015", Double.valueOf(0));
        mgmCodeCount.put("14016", Double.valueOf(0));
        for (Iterator<BillingItem> iter = billItem.iterator(); iter.hasNext(); ) {
            BillingItem item = iter.next();
            if (mgmCodeCount.containsKey(item.getServiceCode())) {
                //Increments the service code count by the number of units for
                //the current bill item
                Double svcCodeUnitCount = Double.valueOf(item.getUnit());
                Double unitCount = mgmCodeCount.get(item.getServiceCode());
                unitCount = Double.valueOf(unitCount.doubleValue() +
                        svcCodeUnitCount.doubleValue());
                mgmCodeCount.remove(item.getServiceCode());
                mgmCodeCount.put(item.getServiceCode(), unitCount);
            }
        }
        for (Iterator<String> iter = mgmCodeCount.keySet().iterator(); iter.hasNext(); ) {
            String key = iter.next();
            double count = (mgmCodeCount.get(key)).doubleValue();
            if (count > 0) {
                Map<String, Double> availableUnits = vldt.getCountAvailablePatientManagementUnits(demo.
                        getDemographicNo().toString(), key, serviceDate);
                double dailyAvail = (availableUnits.get(ServiceCodeValidationLogic.
                        DAILY_AVAILABLE_UNITS)).doubleValue();
                double yearAvail = (availableUnits.get(ServiceCodeValidationLogic.
                        ANNUAL_AVAILABLE_UNITS)).doubleValue();

                if ((count > dailyAvail)) {
                    addActionError(getText("oscar.billing.CA.BC.billingBC.error.patientManagementCodesDayUsed",
                            new String[]{key, String.valueOf(count), String.valueOf(dailyAvail)}));
                } else if (count > yearAvail) {
                    addActionError(getText("oscar.billing.CA.BC.billingBC.error.patientManagementCodesYearUsed",
                            new String[]{key, String.valueOf(count), String.valueOf(yearAvail)}));
                }
            }
        }
    }

    private void validateCDMCodeConditions(List<String> errors, String demoNo,
                                           String serviceCode) {
        List<BillingServiceDao.ConditionRule> cdmRules = conditionRules;
        java.util.Objects.requireNonNull(cdmRules, "Mandatory condition rules must be loaded");
        List<String[]> cdmSvcCodes = vldt.getCDMCodes();
        for (String[] item : cdmSvcCodes) {
            if (patientDX.contains(item[0])) {
                if (serviceCode.equals(item[1])) {
                    validateCDMCodeConditionsHlp(errors, demoNo, cdmRules, item[1]);
                }
            }
        }
    }

    private void validateCDMCodeConditionsHlp(List<String> errors, String demoNo,
                                              List<BillingServiceDao.ConditionRule> cdmRules, String code) {
        for (BillingServiceDao.ConditionRule item : cdmRules) {
            if (code.equals(item.serviceCode())) {
                int days = vldt.daysSinceCodeLastBilled(demoNo, item.conditionCode());
                if (days >= 0 && days < 365) {
                    addActionError(getText("oscar.billing.CA.BC.billingBC.error.codeCond", new String[]{item.serviceCode(), item.conditionCode()}));
                }
            }
        }
    }

    /**
     * @param errors ActionMessages
     * @todo Document Me
     */
    private void validateCodeLastBilled(HttpServletRequest request,
                                        List<String> errors, String demoNo) {
        List<String[]> cdmSvcCodes = vldt.getCDMCodes();
        for (Iterator<String[]> iter = cdmSvcCodes.iterator(); iter.hasNext(); ) {
            String[] item = iter.next();
            if (patientDX.contains(item[0])) {
                validateCodeLastBilledHlp(errors, demoNo, item[1]);
            }
        }
    }

    private void validateCodeLastBilledHlp(List<String> errors,
                                           String demoNo, String code) {
        int codeLastBilled = -1;
        List<BillingServiceDao.ConditionRule> conditions = conditionRules.stream().filter(rule -> code.equals(rule.serviceCode())).toList();
        for (BillingServiceDao.ConditionRule row : conditions) {
            codeLastBilled = vldt.daysSinceCodeLastBilled(demoNo, row.conditionCode());
            if (codeLastBilled < 365 && codeLastBilled > -1) {
                break;
            }
        }
        if (codeLastBilled > 365) {
            errors.add("oscar.billing.CA.BC.billingBC.error.codeLastBilled");
            addActionError(getText("oscar.billing.CA.BC.billingBC.error.codeLastBilled", new String[]{String.valueOf(codeLastBilled), code}));

        } else if (codeLastBilled == -1) {
            errors.add("oscar.billing.CA.BC.billingBC.error.codeNeverBilled");
            addActionError(getText("oscar.billing.CA.BC.billingBC.error.codeNeverBilled", new String[]{code}));

        }
    }


    private String[] service;
    private String billForm;
    private String xml_provider, xml_location, xml_billtype;
    private String xml_appointment_date;
    private String xml_visittype, xml_vdate;
    private String xml_other1, xml_other2, xml_other3;
    private String xml_other1_unit, xml_other2_unit, xml_other3_unit;
    private String xml_refer1 = "", xml_refer2 = "", refertype1, refertype2;
    private String xml_diagnostic_detail1, xml_diagnostic_detail2,
            xml_diagnostic_detail3;
    private String xml_encounter = "9";
    private String notes = "", icbc_claim_no;
    private String correspondenceCode;
    private String dependent = null;
    private String afterHours = null;
    private String timeCall = null;
    private String submissionCode = null;
    private String service_to_date = null;
    private String shortClaimNote = null;
    private String messageNotes = null;
    private String mva_claim_code = null;
    private String facilityNum = null;
    private String facilitySubNum = null;
    private String mode;
    private String xml_endtime_hr = "";
    private String xml_endtime_min = "";
    private String xml_starttime_hr = "";
    private String xml_starttime_min = "";
    String requestId;

    public String[] getService() {
        return service;
    }

    @StrutsParameter
    public void setService(String[] service) {
        this.service = service;
    }

    /** @return the billing form (service type) the bill form showed when it was submitted */
    public String getBillForm() {
        return billForm;
    }

    /** @param billForm the billing form (service type) the bill form shows, as posted */
    @StrutsParameter
    public void setBillForm(String billForm) {
        this.billForm = billForm;
    }

    public String getXml_provider() {
        return xml_provider;
    }

    @StrutsParameter
    public void setXml_provider(String xml_provider) {
        this.xml_provider = xml_provider;
    }

    public String getXml_location() {
        return xml_location;
    }

    @StrutsParameter
    public void setXml_location(String xml_location) {
        this.xml_location = xml_location;
    }

    public String getXml_billtype() {
        return xml_billtype;
    }

    @StrutsParameter
    public void setXml_billtype(String xml_billtype) {
        this.xml_billtype = xml_billtype;
    }

    public String getXml_appointment_date() {
        return xml_appointment_date;
    }

    @StrutsParameter
    public void setXml_appointment_date(String xml_appointment_date) {
        this.xml_appointment_date = xml_appointment_date;
    }

    public String getXml_visittype() {
        return xml_visittype;
    }

    @StrutsParameter
    public void setXml_visittype(String xml_visittype) {
        this.xml_visittype = xml_visittype;
    }

    public String getXml_vdate() {
        return xml_vdate;
    }

    @StrutsParameter
    public void setXml_vdate(String xml_vdate) {
        this.xml_vdate = xml_vdate;
    }

    public String getXml_other1() {
        return xml_other1;
    }

    @StrutsParameter
    public void setXml_other1(String xml_other1) {
        this.xml_other1 = xml_other1;
    }

    public String getXml_other2() {
        return xml_other2;
    }

    @StrutsParameter
    public void setXml_other2(String xml_other2) {
        this.xml_other2 = xml_other2;
    }

    public String getXml_other3() {
        return xml_other3;
    }

    @StrutsParameter
    public void setXml_other3(String xml_other3) {
        this.xml_other3 = xml_other3;
    }

    public String getXml_other1_unit() {
        return xml_other1_unit;
    }

    @StrutsParameter
    public void setXml_other1_unit(String xml_other1_unit) {
        this.xml_other1_unit = xml_other1_unit;
    }

    public String getXml_other2_unit() {
        return xml_other2_unit;
    }

    @StrutsParameter
    public void setXml_other2_unit(String xml_other2_unit) {
        this.xml_other2_unit = xml_other2_unit;
    }

    public String getXml_other3_unit() {
        return xml_other3_unit;
    }

    @StrutsParameter
    public void setXml_other3_unit(String xml_other3_unit) {
        this.xml_other3_unit = xml_other3_unit;
    }

    public String getXml_refer1() {
        return xml_refer1;
    }

    @StrutsParameter
    public void setXml_refer1(String xml_refer1) {
        this.xml_refer1 = xml_refer1;
    }

    public String getXml_refer2() {
        return xml_refer2;
    }

    @StrutsParameter
    public void setXml_refer2(String xml_refer2) {
        this.xml_refer2 = xml_refer2;
    }

    public String getRefertype1() {
        return refertype1;
    }

    @StrutsParameter
    public void setRefertype1(String refertype1) {
        this.refertype1 = refertype1;
    }

    public String getRefertype2() {
        return refertype2;
    }

    @StrutsParameter
    public void setRefertype2(String refertype2) {
        this.refertype2 = refertype2;
    }

    public String getXml_diagnostic_detail1() {
        return xml_diagnostic_detail1;
    }

    @StrutsParameter
    public void setXml_diagnostic_detail1(String xml_diagnostic_detail1) {
        this.xml_diagnostic_detail1 = xml_diagnostic_detail1;
    }

    public String getXml_diagnostic_detail2() {
        return xml_diagnostic_detail2;
    }

    @StrutsParameter
    public void setXml_diagnostic_detail2(String xml_diagnostic_detail2) {
        this.xml_diagnostic_detail2 = xml_diagnostic_detail2;
    }

    public String getXml_diagnostic_detail3() {
        return xml_diagnostic_detail3;
    }

    @StrutsParameter
    public void setXml_diagnostic_detail3(String xml_diagnostic_detail3) {
        this.xml_diagnostic_detail3 = xml_diagnostic_detail3;
    }

    public String getXml_encounter() {
        return xml_encounter;
    }

    @StrutsParameter
    public void setXml_encounter(String xml_encounter) {
        this.xml_encounter = xml_encounter;
    }

    public String getNotes() {
        return notes;
    }

    @StrutsParameter
    public void setNotes(String notes) {
        this.notes = notes;
    }

    public String getIcbc_claim_no() {
        return icbc_claim_no;
    }

    @StrutsParameter
    public void setIcbc_claim_no(String icbc_claim_no) {
        this.icbc_claim_no = icbc_claim_no;
    }

    public String getCorrespondenceCode() {
        return correspondenceCode;
    }

    @StrutsParameter
    public void setCorrespondenceCode(String correspondenceCode) {
        this.correspondenceCode = correspondenceCode;
    }

    public String getDependent() {
        return dependent;
    }

    @StrutsParameter
    public void setDependent(String dependent) {
        this.dependent = dependent;
    }

    public String getAfterHours() {
        return afterHours;
    }

    @StrutsParameter
    public void setAfterHours(String afterHours) {
        this.afterHours = afterHours;
    }

    public String getTimeCall() {
        return timeCall;
    }

    @StrutsParameter
    public void setTimeCall(String timeCall) {
        this.timeCall = timeCall;
    }

    public String getSubmissionCode() {
        return submissionCode;
    }

    @StrutsParameter
    public void setSubmissionCode(String submissionCode) {
        this.submissionCode = submissionCode;
    }

    public String getService_to_date() {
        return service_to_date;
    }

    @StrutsParameter
    public void setService_to_date(String service_to_date) {
        this.service_to_date = service_to_date;
    }

    public String getShortClaimNote() {
        return shortClaimNote;
    }

    @StrutsParameter
    public void setShortClaimNote(String shortClaimNote) {
        this.shortClaimNote = shortClaimNote;
    }

    public String getMessageNotes() {
        return messageNotes;
    }

    @StrutsParameter
    public void setMessageNotes(String messageNotes) {
        this.messageNotes = messageNotes;
    }

    public String getMva_claim_code() {
        return mva_claim_code;
    }

    @StrutsParameter
    public void setMva_claim_code(String mva_claim_code) {
        this.mva_claim_code = mva_claim_code;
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

    public String getMode() {
        return mode;
    }

    @StrutsParameter
    public void setMode(String mode) {
        this.mode = mode;
    }

    public String getXml_endtime_hr() {
        return xml_endtime_hr;
    }

    @StrutsParameter
    public void setXml_endtime_hr(String xml_endtime_hr) {
        this.xml_endtime_hr = xml_endtime_hr;
    }

    public String getXml_endtime_min() {
        return xml_endtime_min;
    }

    @StrutsParameter
    public void setXml_endtime_min(String xml_endtime_min) {
        this.xml_endtime_min = xml_endtime_min;
    }

    public String getXml_starttime_hr() {
        return xml_starttime_hr;
    }

    @StrutsParameter
    public void setXml_starttime_hr(String xml_starttime_hr) {
        this.xml_starttime_hr = xml_starttime_hr;
    }

    public String getXml_starttime_min() {
        return xml_starttime_min;
    }

    @StrutsParameter
    public void setXml_starttime_min(String xml_starttime_min) {
        this.xml_starttime_min = xml_starttime_min;
    }

    public String getRequestId() {
        return requestId;
    }

    @StrutsParameter
    public void setRequestId(String requestId) {
        this.requestId = requestId;
    }
}
