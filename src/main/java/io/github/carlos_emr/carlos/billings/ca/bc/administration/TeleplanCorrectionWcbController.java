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

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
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
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.WcbDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Wcb;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@PageController
public class TeleplanCorrectionWcbController extends PageSupport {
    /** The correction page's Settle button posts this fixed value as {@code submit}. */
    static final String SUBMIT_SETTLE = "Settle Bill";

    /** A billingmaster or billing number the correction page and the save parse as an int. */
    private static final Pattern BILL_NUMBER = Pattern.compile("\\d{1,9}");
    private static final Pattern FEE_ITEM = Pattern.compile("[0-9]{5}");

    private final SecurityInfoManager securityInfoManager;

    static Logger log = MiscUtils.getLogger();

    private final BillingDao billingDao;
    private final WcbDao wcbDao;
    private final DemographicManager demographicManager;
    private final PlatformTransactionManager platformTransactionManager;
    private final BillingmasterDAO billingmasterDAO;

    public TeleplanCorrectionWcbController(SecurityInfoManager securityInfoManager,
            @Qualifier("billingBCDaoImpl") BillingDao billingDao, WcbDao wcbDao, DemographicManager demographicManager,
            PlatformTransactionManager platformTransactionManager,
            @Qualifier("billingmasterDAO") BillingmasterDAO billingmasterDAO) {
        this.securityInfoManager = securityInfoManager;
        this.billingDao = billingDao;
        this.wcbDao = wcbDao;
        this.demographicManager = demographicManager;
        this.platformTransactionManager = platformTransactionManager;
        this.billingmasterDAO = billingmasterDAO;
    }

    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @RequestMapping(path = "/billing/CA/BC/billingTeleplanCorrectionWCB",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/BC/billingTeleplanCorrectionWCB.jsp")
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String execute(HttpServletRequest request, HttpServletResponse response, @ModelAttribute TeleplanCorrectionWcbForm form)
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
        form.setId(Integer.toString(savedBillId));
        form.setBillingNo(Integer.toString(Integer.parseInt(savedBillingNo)));

        if (exceedsWidth(form.getW_diagnosis(), 120) || exceedsWidth(form.getW_problem(), 160)
                || exceedsWidth(form.getW_capreason(), 240) || exceedsWidth(form.getW_ftreatment(), 25)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST,
                    "Check the WCB character limits for diagnosis (120), prior problems (160), "
                            + "capability reason (240) and first treatment (25).");
            return NONE;
        }

        LocalDate serviceDate;
        try {
            serviceDate = StringUtils.isNullOrEmpty(form.getW_servicedate()) ? null : LocalDate.parse(form.getW_servicedate());
        } catch (DateTimeParseException invalid) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Check the WorkSafeBC service date.");
            return NONE;
        }
        String icd9 = form.getW_icd9() == null ? "" : form.getW_icd9().strip();
        if (icd9.length() > 5) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Check the five-character WorkSafeBC ICD-9 code.");
            return NONE;
        }
        // WorkSafeBC asks for these two answers only after a Yes. A settled claim is not sent again.
        if (!SUBMIT_SETTLE.equals(request.getParameter("submit"))) {
            if ("Y".equals(form.getW_rphysician()) && answer(form.getW_duration()) == null) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST,
                        "Choose a duration, or answer No for the regular physician.");
                return NONE;
            }
            if ("Y".equals(form.getW_rehab()) && answer(form.getW_rehabtype()) == null) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Choose a rehabilitation type, or answer No for rehab.");
                return NONE;
            }
        }
        Integer parsedDuration = null;
        String rawDuration = answer(form.getW_duration());
        if (rawDuration != null) {
            try {
                parsedDuration = Integer.valueOf(rawDuration.strip());
            } catch (NumberFormatException _) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Check the WorkSafeBC duration value.");
                return NONE;
            }
        }
        Double signedAdjustment = null;
        String rawAdjAmount = form.getAdjAmount();
        if (rawAdjAmount != null && !rawAdjAmount.isBlank()) {
            try {
                double dblAdj = Math.abs(Double.parseDouble(rawAdjAmount.strip()));
                // if 1 this adjustment is a debit
                if ("1".equals(form.getAdjType())) {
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
        String fee = postedFee(request, "w_feeitem", form.getW_feeitem());
        String extra = postedFee(request, "w_extrafeeitem", form.getW_extrafeeitem());
        if ((fee != null && !FEE_ITEM.matcher(fee).matches()) || (extra != null && !FEE_ITEM.matcher(extra).matches())) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Check the five-digit WorkSafeBC fee item.");
            return NONE;
        }

        final Integer validatedDuration = parsedDuration;
        final Double validatedAdjustment = signedAdjustment;
        try {
            // The claim, invoice, history and form must all commit before a successful redirect.
            new TransactionTemplate(platformTransactionManager)
                    .executeWithoutResult(transaction ->
                            saveCorrection(request,
                                    form, serviceDate, icd9, fee, extra, validatedAdjustment, validatedDuration));
        } catch (FormChanged ex) {
            response.sendError(HttpServletResponse.SC_CONFLICT,
                    "Check the WorkSafeBC form and reopen the claim for the fee item you want to correct.");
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

    private String postedFee(HttpServletRequest request, String field, String value) {
        String code = value == null ? "" : value.strip();
        return code.isEmpty() && request.getParameter(field) == null ? null : code;
    }

    private void saveCorrection(HttpServletRequest request,
            TeleplanCorrectionWcbForm form, LocalDate serviceDate, String icd9, String fee, String extra,
                                Double validatedAdjustment, Integer validatedDuration) {
        // The generic status writer commits independently. Change the managed claim under
        // the same row lock used by remittances, so a failed form save rolls it back too.
        // Take locks in the same order as generation to avoid a correction/export deadlock.
        int invoice = Integer.parseInt(form.getBillingNo());
        Billing billing = billingDao.findForUpdate(invoice);
        var claim = billingmasterDAO.lockForRemittance(Integer.parseInt(form.getId()));
        if (claim == null || claim.getBillingNo() != invoice) {
            throw new IllegalStateException("The WorkSafeBC claim no longer belongs to this invoice");
        }
        Integer formId = billingmasterDAO.lockWcbCorrectionFormId(claim.getBillingmasterNo());
        String opened = request.getParameter("correctionFormId");
        // An already-open pre-upgrade page lacks the form ID. It still requires a unique match.
        if (formId == null || (opened != null && !opened.equals(formId.toString()))) {
            throw new FormChanged();
        }
        Wcb w = wcbDao.find(formId.intValue());
        correctFeeItem(w, claim, fee, extra);
        if (claim.getBillingCode().equals(w.getFeeItem())) {
            w.setBillAmount(claim.getBillAmount());
        }
        String status = form.getStatus();

        log.debug("adj amount " + form.getAdjAmount());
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
            dao.createBillingHistoryArchive(form.getId(), validatedAdjustment.doubleValue(), MSPReconcile.PAYTYPE_IA);
            boolean[] settled = {false};
            new MSPReconcile().settleIfBalanced(form.getId(), nextStatus -> {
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
            dao.createBillingHistoryArchive(form.getId());
        }
        // C02 uses the selected claim's P06, P08, P30, P36 and P40. Keep these in step with
        // the form without clearing existing values on a legacy submission that omitted a field.
        if (serviceDate != null) claim.setServiceDate(serviceDate.format(DateTimeFormatter.BASIC_ISO_DATE));
        if (!icd9.isEmpty()) claim.setDxCode1(icd9);
        String serviceLocation = form.getServiceLocation() == null ? "" : form.getServiceLocation().strip();
        if (!serviceLocation.isEmpty()) claim.setServiceLocation(serviceLocation);

        String submittedProvider = form.getProviderNo() == null ? "" : form.getProviderNo().strip();
        ProviderData provider = new ProviderData(submittedProvider);
        String payeeNo = provider.getBilling_no() == null ? "" : provider.getBilling_no().strip();
        String pracNo = provider.getOhip_no() == null ? "" : provider.getOhip_no().strip();
        String effectivePayeeNo = !payeeNo.isEmpty() ? payeeNo : pracNo;
        if (!effectivePayeeNo.isEmpty()) claim.setPayeeNo(effectivePayeeNo);
        if (!pracNo.isEmpty()) claim.setPractitionerNo(pracNo);

        billingmasterDAO.updateWcbCorrectionUnits(form.getBillingUnit(), invoice);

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
        if (form.getW_reporttype() != null) w.setReportType(form.getW_reporttype());
        w.setfName(chartValueForForm(d.getFirstName(), w.getfName(), 12));
        w.setlName(chartValueForForm(d.getLastName(), w.getlName(), 18));
        w.setmName(form.getW_mname());
        w.setGender(d.getSex());
        w.setDob(ConversionUtils.fromDateString(d.getYearOfBirth() + "-" + d.getMonthOfBirth() + "-" + d.getDateOfBirth()));
        w.setAddress(chartValueForForm(d.getAddress(), w.getAddress(), 25));
        w.setCity(chartValueForForm(d.getCity(), w.getCity(), 20));
        String chartPostal = d.getPostal() == null ? null : d.getPostal().replaceAll("\\s+", "");
        w.setPostal(chartValueForForm(chartPostal, w.getPostal(), 6));
        var phone = WcbContactPhone.read(d.getPhone2());
        w.setArea(phone.area());
        w.setPhone(phone.number());
        w.setPhn(java.util.Objects.toString(d.getHin(), "") + java.util.Objects.toString(d.getVer(), ""));
        w.setEmpName(form.getW_empname());
        w.setEmpArea(form.getW_emparea());
        w.setEmpPhone(form.getW_empphone());
        w.setWcbNo(form.getW_wcbno());
        w.setOpAddress(form.getW_opaddress());
        w.setOpCity(form.getW_opcity());
        w.setrPhysician(answer(form.getW_rphysician()));
        w.setDuration("Y".equals(form.getW_rphysician()) ? validatedDuration : null);
        w.setProblem(form.getW_problem());
        if (serviceDate != null) w.setServiceDate(java.sql.Date.valueOf(serviceDate));
        w.setDiagnosis(form.getW_diagnosis());
        if (!icd9.isEmpty()) w.setIcd9(icd9);
        if (form.getW_bp() != null) w.setBp(form.getW_bp());
        w.setSide(answer(form.getW_side()));
        if (form.getW_noi() != null) w.setNoi(form.getW_noi());
        w.setWork(answer(form.getW_work()));
        w.setWorkDate(ConversionUtils.fromDateString(form.getW_workdate()));
        w.setClinicInfo(form.getW_clinicinfo());
        w.setCapability(answer(form.getW_capability()));
        w.setCapReason(form.getW_capreason());
        w.setEstimate(answer(form.getW_estimate()));
        w.setRehab(answer(form.getW_rehab()));
        w.setRehabType("Y".equals(form.getW_rehab()) ? answer(form.getW_rehabtype()) : null);
        w.setWcbAdbvisor(answer(form.getW_wcbadvisor()));
        w.setfTreatment(form.getW_ftreatment());
        if (form.getW_estimatedate() != null) w.setEstimateDate(ConversionUtils.fromDateString(form.getW_estimatedate()));
        w.setToFollow(answer(form.getW_tofollow()));
        w.setDoi(ConversionUtils.fromDateString(form.getW_doi()));
        w.setServiceLocation(answer(form.getServiceLocation()));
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
}
