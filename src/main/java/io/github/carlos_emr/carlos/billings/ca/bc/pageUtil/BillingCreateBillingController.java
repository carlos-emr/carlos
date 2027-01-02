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

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanClaimFields;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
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
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcFeeResolver;
import io.github.carlos_emr.carlos.billings.ca.bc.service.ServiceCodeAssociationService;
import io.github.carlos_emr.carlos.billings.ca.service.GstSettingsService;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingBillingManager.BillingItem;
import io.github.carlos_emr.carlos.demographic.data.DemographicData;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.*;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Validates a posted BC bill form and prepares its staged review page ({@code billingCreated.jsp}).
 *
 * <p>All per-request validation state ({@link ServiceCodeValidationLogic}, patient diagnosis codes,
 * time rules, and condition rules) lives in a request-local {@link ValidationContext} so concurrent
 * requests never share mutable state on the singleton controller.</p>
 *
 * @since 2026-04-27
 */
@Controller
@OnlyInProvince(OnlyInProvince.Province.BRITISH_COLUMBIA)
public class BillingCreateBillingController {

    /** Validation-failure redirect target — the entry for the billing form. */
    private static final String BILLING_REDIRECT = "/billing";
    private static final String CREATED_VIEW = "billing/CA/BC/billingCreated";

    /** A billing form (service type) code as the bill form posts it. */
    private static final Pattern BILL_FORM_CODE = Pattern.compile("[A-Za-z0-9_-]{1,20}");

    private static final Logger log = MiscUtils.getLogger();

    private final BillingServiceDao billingServiceDao;
    private final BillingmasterDAO billingmasterDAO;
    private final ServiceCodeAssociationService associations;
    private final GstSettingsService gstSettingsService;
    private final BillingCreatedViewModelAssembler createdViewModel;

    /**
     * Per-request state shared across the validation helpers for a single Continue submission.
     */
    private static final class ValidationContext {
        private final ServiceCodeValidationLogic validator = new ServiceCodeValidationLogic();
        private List<String> patientDx = List.of();
        private List<BillingServiceDao.TimeRule> timeRules;
        private List<BillingServiceDao.ConditionRule> conditionRules;
    }

    public BillingCreateBillingController(BillingServiceDao billingServiceDao,
            @Qualifier("billingmasterDAO") BillingmasterDAO billingmasterDAO, ServiceCodeAssociationService associations,
            GstSettingsService gstSettingsService, BillingCreatedViewModelAssembler createdViewModel) {
        this.billingServiceDao = billingServiceDao;
        this.billingmasterDAO = billingmasterDAO;
        this.associations = associations;
        this.gstSettingsService = gstSettingsService;
        this.createdViewModel = createdViewModel;
    }

    /**
     * Validates the submitted BC bill form and stages the review page, or redirects back to the
     * bill form with held refusal messages.
     *
     * @param request HttpServletRequest the incoming POST request
     * @param response HttpServletResponse the response used for redirects and plain-text refusals
     * @param form CreateBillingForm the submitted BC bill form fields
     * @param messages PageMessages collector for warnings and refusal messages
     * @return String the logical view name {@code "billing/CA/BC/billingCreated"}, or {@code null}
     *         after a redirect or plain-text refusal has been written
     * @throws IOException if writing a redirect or error body fails
     * @throws ServletException if request handling fails
     */
    @PostMapping("/billing/CA/BC/CreateBilling")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String execute(HttpServletRequest request, HttpServletResponse response, @ModelAttribute CreateBillingForm form,
            PageMessages messages)
            throws IOException, ServletException {
        ValidationContext context = new ValidationContext();
        List<String> errors = new ArrayList<>();
        BillingBillingManager bmanager = new BillingBillingManager(gstSettingsService, billingServiceDao);

        bmanager.setBillTtype(form.getXml_billtype());

        String other_service1 = StringUtils.trimToEmpty(form.getXml_other1());
        String other_service2 = StringUtils.trimToEmpty(form.getXml_other2());
        String other_service3 = StringUtils.trimToEmpty(form.getXml_other3());
        String other_service1_unit = form.getXml_other1_unit();
        String other_service2_unit = form.getXml_other2_unit();
        String other_service3_unit = form.getXml_other3_unit();

        // The bill this window's form belongs to, named by its key (issue #4673). It used to be the
        // login-wide session bill, i.e. whichever bill another window opened last.
        BillingSessionBean bean = BcBillStaging.resume(request);
        if (bean == null) {
            // Its bill was dropped for newer ones, or the form names none: told, as the save step
            // tells it, that its billing session expired.
            BcBillingSessionSupport.rejectExpiredBillingSession(request, response);
            return null;
        }
        Demographic demo = new DemographicData().getDemographic(LoggedInInfo.getLoggedInInfoFromSession(request), bean.getPatientNo());
        context.patientDx = context.validator.getPatientDxCodes(demo.getDemographicNo().toString());
        ArrayList<BillingItem> billItem;
        String codeWithoutPrice = null;
        try {
            billItem = bmanager.getDups2(BcFeeResolver.dayOf(form.getXml_appointment_date()), other_service1,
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
        keepChosenBillForm(form, bean, billform);
        String payMeth = form.getXml_encounter();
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
        bean.setBillingType(form.getXml_billtype());
        bean.setPaymentType(payMeth);

        if (payMeth.equals("8")) {
            bean.setEncounter("E");
        } else {
            bean.setEncounter("O");
        }

        bean.setWcbId(request.getParameter("WCBid"));
        bean.setVisitType(form.getXml_visittype());
        bean.setVisitLocation(form.getXml_location());
        bean.setServiceDate(form.getXml_appointment_date());
        bean.setStartTimeHr(form.getXml_starttime_hr());
        bean.setStartTimeMin(form.getXml_starttime_min());
        bean.setEndTimeHr(form.getXml_endtime_hr());
        bean.setEndTimeMin(form.getXml_endtime_min());

        bean.setAdmissionDate(form.getXml_vdate());
        bean.setBillingProvider(form.getXml_provider());
        bean.setBillingPracNo(billform.getPracNo(form.getXml_provider()));
        bean.setBillingGroupNo(billform.getGroupNo(form.getXml_provider()));
        bean.setDx1(form.getXml_diagnostic_detail1());
        bean.setDx2(form.getXml_diagnostic_detail2());
        bean.setDx3(form.getXml_diagnostic_detail3());
        bean.setReferral1(form.getXml_refer1());
        bean.setReferral2(form.getXml_refer2());
        bean.setReferType1(form.getRefertype1());
        bean.setReferType2(form.getRefertype2());
        bean.setBillItem(billItem);
        bean.setCorrespondenceCode(form.getCorrespondenceCode());
        bean.setNotes(form.getNotes());
        bean.setDependent(StringUtils.isBlank(form.getDependent())
                ? TeleplanClaimFields.defaultDependent(demo, bean.getBillRegion()) : form.getDependent());
        bean.setAfterHours(form.getAfterHours());
        bean.setTimeCall(form.getTimeCall());
        bean.setSubmissionCode(form.getSubmissionCode());
        bean.setShortClaimNote(form.getShortClaimNote());
        bean.setService_to_date(form.getService_to_date());
        bean.setIcbc_claim_no(form.getIcbc_claim_no());
        bean.setMessageNotes(form.getMessageNotes());
        bean.setMva_claim_code(form.getMva_claim_code());
        bean.setFacilityNum(form.getFacilityNum());
        bean.setFacilitySubNum(form.getFacilitySubNum());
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
        BcBillStaging.save(request, bean);
        if (codeWithoutPrice != null) {
            // Not a warning that ignoreWarn may override: the bill has no amount.
            messages.addError("oscar.billing.CA.BC.billingBC.error.codeWithoutPrice", codeWithoutPrice);
            return refuse(request, response, messages, bean, null);
        }
        log.debug("Ignore warnings ? {}", LogSafe.sanitize(request.getParameter("ignoreWarn")));
        // Database availability is never a business warning that ignoreWarn may override.
        try {
            context.timeRules = billingServiceDao.findTimeRules();
            context.conditionRules = billingServiceDao.findAllConditionRules();
            if (context.timeRules == null || context.conditionRules == null) {
                throw new org.springframework.dao.DataRetrievalFailureException("Billing rules are unavailable");
            }
        } catch (jakarta.persistence.PersistenceException | org.springframework.dao.DataAccessException
                | org.springframework.transaction.TransactionException failure) {
            messages.addError("oscarMDS.patientSearch.errorDatabase");
            return refuse(request, response, messages, bean, null);
        }
        if (request.getParameter("ignoreWarn") == null) {
            validateServiceCodeList(context, messages, billItem, demo, errors);
            validateDxCodeList(messages, bean, errors);
            validateServiceCodeTimes(context.timeRules, form, messages, billItem, errors);

            for (Iterator<BillingItem> iter = billItem.iterator(); iter.hasNext(); ) {
                BillingItem item = iter.next();
                validateCDMCodeConditions(context, messages, errors, demo.getDemographicNo().toString(),
                        item.getServiceCode());
            }

            if (!errors.isEmpty()) {
                validateCodeLastBilled(context, messages, errors, demo.getDemographicNo().toString());
                return refuse(request, response, messages, bean, null);
            }
            validate00120(context, messages, errors, demo, billItem, bean.getServiceDate());
            if (!errors.isEmpty()) {
                validateCodeLastBilled(context, messages, errors, demo.getDemographicNo().toString());
                return refuse(request, response, messages, bean, null);
            }
            validatePatientManagementCodes(context, messages, errors, demo, billItem,
                    bean.getServiceDate());
            if (!errors.isEmpty()) {
                validateCodeLastBilled(context, messages, errors, demo.getDemographicNo().toString());
                return refuse(request, response, messages, bean, null);
            }
        }

        // Checked here as well as in the browser: for a patient without a WCB form the page has no choice of
        // forms, so its own rule never runs. Save refuses the bill too, but cannot say that the form is missing.
        if ("WCB".equals(bean.getBillingType()) && StringUtils.isBlank(request.getParameter("WCBid"))) {
            messages.addError("oscar.billing.CA.BC.billingBC.wcb.error.formRequired");
            return refuse(request, response, messages, bean, null);
        }

        if (request.getParameter("WCBid") != null) {
            log.debug("WCB id is not null {}", LogSafe.sanitize(request.getParameter("WCBid")));
            List<String> errs = null;
            WCB wcbForm = BcBillingSessionSupport.patientsWcbForm(billingmasterDAO, request.getParameter("WCBid"), demo.getDemographicNo());
            if (wcbForm == null) {
                // Only a crafted post names another patient's form: answered as plainly as the
                // expired-bill refusal, without billing anything.
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                BcBillingSessionSupport.preparePlainTextRejection(response);
                BcBillingSessionSupport.writeBody(request, response, "This WCB form is not this patient's.");
                return null;
            }

            for (Iterator<BillingItem> iter = billItem.iterator(); iter.hasNext(); ) {
                BillingItem item = iter.next();
                String sc = item.getServiceCode();
                boolean formNeeded = WCBCodes.getInstance().isFormNeeded(sc);
                log.debug("code:{} form needed {}", LogSafe.sanitize(sc), formNeeded);
                if (formNeeded) {
                    log.debug("Setting form needed 1");
                    errs = wcbForm.verifyEverythingOnForm();
                    if (errs != null && errs.size() > 0) {
                        return refuse(request, response, messages, bean, errs);
                    }
                } else {
                    errs = wcbForm.verifyFormNotNeeded();
                }
            }
            if (errs != null && errs.size() > 0) {
                log.debug("Setting form needed 2");
                return refuse(request, response, messages, bean, errs);
            }
        }

        //We want this alert to show up regardless
        //However we don't necessarily want it to force the user to enter a bill
        validateCodeLastBilled(context, messages, errors, demo.getDemographicNo().toString());

        request.setAttribute("createdPage", createdViewModel.assemble(bean));
        HttpSession session = request.getSession(false);
        String billKey = (String) request.getAttribute("billKey");
        request.setAttribute("formSubmissionToken", session == null ? ""
                : FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.BILLING_BC_SAVE, billKey));
        request.setAttribute("billRevision", BcBillStaging.revision(request));

        return CREATED_VIEW;
    }

    /**
     * Records on the bill the billing form the window shows now. Choosing another form reloads the
     * code table in place without changing the staged bill, so without this a validation return
     * or Go Back would show the code table of the form the bill was opened with. Only a known
     * billing form is taken; anything else leaves the bill's form as it was.
     */
    void keepChosenBillForm(CreateBillingForm form, BillingSessionBean bean, BillingFormData billform) {
        if (form.getBillForm() != null && BILL_FORM_CODE.matcher(form.getBillForm()).matches() && billform.serviceExists(form.getBillForm())) {
            bean.setBillForm(form.getBillForm());
        }
    }

    /**
     * Sends a refused Continue back to its bill form with the reasons held on the bill, so the
     * form shows them on its next render (issue #4864 item 10, finding 432). They used to be set as
     * request attributes, which the redirect drops, so the form came back without saying why.
     *
     * @param bean the bill being continued
     * @param wcbFormNeeds the bundle keys of what the chosen WCB form lacks, or null
     * @return {@code null}, the redirect having been sent
     */
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    String refuse(HttpServletRequest request, HttpServletResponse response,
            PageMessages messages, BillingSessionBean bean, List<String> wcbFormNeeds) throws IOException {
        bean.holdRefusal(messages.errors(), wcbFormNeeds);
        BcBillStaging.save(request, bean);
        response.sendRedirect(billingRedirect(request));
        return null;
    }

    private String billingRedirect(HttpServletRequest request) {
        return request.getContextPath() + BILLING_REDIRECT + "?" + BcBillStaging.KEY_PARAMETER + "="
                + request.getAttribute(BcBillStaging.KEY_ATTRIBUTE);
    }

    /**
     * Validates start and end time rules for the submitted service codes.
     *
     * @param timeRules List<BillingServiceDao.TimeRule> loaded mandatory time rules
     * @param form CreateBillingForm posted billing form
     * @param messages PageMessages collector for rendered messages
     * @param billItems ArrayList<BillingItem> billed items
     * @param errors List<String> blocking error keys
     */
    void validateServiceCodeTimes(List<BillingServiceDao.TimeRule> timeRules,
            CreateBillingForm form,
            PageMessages messages,
            ArrayList<BillingItem> billItems,
            List<String> errors) {
        List<BillingServiceDao.TimeRule> results = java.util.Objects.requireNonNull(
                timeRules, "Mandatory time rules must be loaded");

        for (int i = 0; i < billItems.size(); i++) {
            BillingItem item = billItems.get(i);
            boolean noStartHour = form.getXml_starttime_hr() == null ||
                    "".equals(form.getXml_starttime_hr());
            boolean noStartMinute = (form.getXml_starttime_min() == null ||
                    "".equals(form.getXml_starttime_min()));
            boolean noStartTime = noStartHour && noStartMinute;

            boolean noEndHour = form.getXml_endtime_hr() == null ||
                    "".equals(form.getXml_endtime_hr());
            boolean noEndMinute = (form.getXml_endtime_min() == null ||
                    "".equals(form.getXml_endtime_min()));
            boolean noEndTime = noEndHour && noEndMinute;
            String svcCode = item.getServiceCode();
            for (BillingServiceDao.TimeRule rule : results) {
                String codeToCompare = rule.serviceCode();
                if (codeToCompare.equals(svcCode)) {
                    //if the specified code requires a start time
                    if ("0".equals(rule.timeRange())) {
                        if (noStartTime) {
                            errors.add("oscar.billing.CA.BC.billingBC.error.startTimeNeeded");
                            messages.addError("oscar.billing.CA.BC.billingBC.error.startTimeNeeded", item.getServiceCode());
                        }
                    } else if ("1".equals(rule.timeRange())) {
                        if (noStartTime || noEndTime) {
                            errors.add("oscar.billing.CA.BC.billingBC.error.startTimeandEndNeeded");
                            messages.addError("oscar.billing.CA.BC.billingBC.error.startTimeandEndNeeded", item.getServiceCode());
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
    void validateDxCodeList(PageMessages messages, BillingSessionBean bean,
                                    List<String> errors) {
        String[] dxcodes = {bean.getDx1(), bean.getDx2(), bean.getDx3()};

        // this code only applies to the special MSP Dx code table when billing MSP.
        // The bill type the clinician chose is stored with setBillingType above. getBillType() holds only
        // the form's "Pri" default (billingBC.jsp), so reading it skipped this check for every bill.
        String billType = bean.getBillingType();
        for (int i = 0; i < dxcodes.length; i++) {
            String code = dxcodes[i];
            if (("MSP".equalsIgnoreCase(billType) || "ICBC".equalsIgnoreCase(billType) || "WCB".equalsIgnoreCase(billType))
                    && (code != null && !code.equals("") && !associations.diagnosisExists(code))) {
                errors.add("oscar.billing.CA.BC.billingBC.error.invaliddxcode");
                messages.addError("oscar.billing.CA.BC.billingBC.error.invaliddxcode", code);

            }
        }
    }

    /**
     * Validates a String array of service codes and adds an error message
     * for any of the codes that don't validate successfully.
     *
     * @param context ValidationContext per-request validation state
     * @param messages PageMessages collector for rendered messages
     * @param billItems ArrayList<BillingItem> billed items
     * @param demo Demographic the billed patient
     * @param errors List<String> blocking error keys
     */
    private void validateServiceCodeList(ValidationContext context, PageMessages messages,
                                         ArrayList<BillingItem> billItems,
                                         Demographic demo,
                                         List<String> errors) {
        for (int i = 0; i < billItems.size(); i++) {
            BillingItem item = billItems.get(i);
            if (associations.serviceCodeExists(item.
                    getServiceCode())) {
                AgeValidator age = (AgeValidator) context.validator.getAgeValidator(item.
                        getServiceCode(), demo);
                SexValidator sex = (SexValidator) context.validator.getSexValidator(item.
                        getServiceCode(), demo);
                if (!age.isValid()) {
                    errors.add("oscar.billing.CA.BC.billingBC.error.invalidAge");
                    messages.addError("oscar.billing.CA.BC.billingBC.error.invalidAge", item.getServiceCode(),
                            String.valueOf(demo.getAgeInYears()),
                            age.getDescription());
                }
                if (!sex.isValid()) {
                    errors.add("oscar.billing.CA.BC.billingBC.error.invalidSex");
                    messages.addError("oscar.billing.CA.BC.billingBC.error.invalidSex", item.getServiceCode(), demo.getSex(), sex.getGender());
                }
            } else {
                errors.add("oscar.billing.CA.BC.billingBC.error.invalidsvccode");
                messages.addError("oscar.billing.CA.BC.billingBC.error.invalidsvccode", item.getServiceCode());
            }

        }
    }

    private void validate00120(ValidationContext context, PageMessages messages, List<String> errors,
                               Demographic demo,
                               ArrayList<BillingItem> billItem, String serviceDate) {
        for (Iterator<BillingItem> iter = billItem.iterator(); iter.hasNext(); ) {
            BillingItem item = iter.next();
            String[] cnlsCodes = CarlosProperties.getInstance().getProperty(
                    "COUNSELING_CODES", "").split(",");
            Vector vCodes = new Vector(Arrays.asList(cnlsCodes));
            if (vCodes.contains(item.getServiceCode())) {
                if (!context.validator.hasMore00120Codes(demo.getDemographicNo().toString(),
                        item.getServiceCode(), serviceDate)) {
                    errors.add("oscar.billing.CA.BC.billingBC.error.noMore00120");
                    messages.addError("oscar.billing.CA.BC.billingBC.error.noMore00120");
                }
                break;
            }
        }
    }

    /**
     * The rules for the 14015/14016 codes are as follows:
     * A maximum of 6 units may be billed per calendar year
     * A maximum of 4 units may be billed on any given day
     *
     * @param context ValidationContext per-request validation state
     * @param messages PageMessages warning message collector
     * @param errors List<String> blocking error keys (intentionally not populated by this warning check)
     * @param demo Demographic the billed patient
     * @param billItem ArrayList<BillingItem> billed items
     * @param serviceDate String the date of service
     */
    private void validatePatientManagementCodes(ValidationContext context, PageMessages messages, List<String> errors,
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
                Map<String, Double> availableUnits = context.validator.getCountAvailablePatientManagementUnits(demo.
                        getDemographicNo().toString(), key, serviceDate);
                double dailyAvail = (availableUnits.get(ServiceCodeValidationLogic.
                        DAILY_AVAILABLE_UNITS)).doubleValue();
                double yearAvail = (availableUnits.get(ServiceCodeValidationLogic.
                        ANNUAL_AVAILABLE_UNITS)).doubleValue();

                if ((count > dailyAvail)) {
                    messages.addError("oscar.billing.CA.BC.billingBC.error.patientManagementCodesDayUsed",
                            key, String.valueOf(count), String.valueOf(dailyAvail));
                } else if (count > yearAvail) {
                    messages.addError("oscar.billing.CA.BC.billingBC.error.patientManagementCodesYearUsed",
                            key, String.valueOf(count), String.valueOf(yearAvail));
                }
            }
        }
    }

    private void validateCDMCodeConditions(ValidationContext context, PageMessages messages, List<String> errors, String demoNo,
                                           String serviceCode) {
        List<BillingServiceDao.ConditionRule> cdmRules = java.util.Objects.requireNonNull(
                context.conditionRules, "Mandatory condition rules must be loaded");
        List<String[]> cdmSvcCodes = context.validator.getCDMCodes();
        for (String[] item : cdmSvcCodes) {
            if (context.patientDx.contains(item[0])) {
                if (serviceCode.equals(item[1])) {
                    validateCDMCodeConditionsHlp(context, messages, errors, demoNo, cdmRules, item[1]);
                }
            }
        }
    }

    private void validateCDMCodeConditionsHlp(ValidationContext context, PageMessages messages, List<String> errors, String demoNo,
                                              List<BillingServiceDao.ConditionRule> cdmRules, String code) {
        for (BillingServiceDao.ConditionRule item : cdmRules) {
            if (code.equals(item.serviceCode())) {
                int days = context.validator.daysSinceCodeLastBilled(demoNo, item.conditionCode());
                if (days >= 0 && days < 365) {
                    messages.addError("oscar.billing.CA.BC.billingBC.error.codeCond", item.serviceCode(), item.conditionCode());
                }
            }
        }
    }

    private void validateCodeLastBilled(ValidationContext context,
                                        PageMessages messages, List<String> errors, String demoNo) {
        List<String[]> cdmSvcCodes = context.validator.getCDMCodes();
        for (Iterator<String[]> iter = cdmSvcCodes.iterator(); iter.hasNext(); ) {
            String[] item = iter.next();
            if (context.patientDx.contains(item[0])) {
                validateCodeLastBilledHlp(context, messages, errors, demoNo, item[1]);
            }
        }
    }

    private void validateCodeLastBilledHlp(ValidationContext context, PageMessages messages, List<String> errors,
                                           String demoNo, String code) {
        int codeLastBilled = -1;
        List<BillingServiceDao.ConditionRule> conditions = context.conditionRules.stream()
                .filter(rule -> code.equals(rule.serviceCode())).toList();
        for (BillingServiceDao.ConditionRule row : conditions) {
            codeLastBilled = context.validator.daysSinceCodeLastBilled(demoNo, row.conditionCode());
            if (codeLastBilled < 365 && codeLastBilled > -1) {
                break;
            }
        }
        if (codeLastBilled > 365) {
            errors.add("oscar.billing.CA.BC.billingBC.error.codeLastBilled");
            messages.addError("oscar.billing.CA.BC.billingBC.error.codeLastBilled", String.valueOf(codeLastBilled), code);

        } else if (codeLastBilled == -1) {
            errors.add("oscar.billing.CA.BC.billingBC.error.codeNeverBilled");
            messages.addError("oscar.billing.CA.BC.billingBC.error.codeNeverBilled", code);

        }
    }
}
