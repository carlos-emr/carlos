/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.io.IOException;
import java.util.List;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Controller;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.wcb.WcbBillHandover;
import io.github.carlos_emr.carlos.billings.ca.bc.decisionSupport.BillingGuidelines;
import io.github.carlos_emr.carlos.decisionSupport.model.DSConsequence;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.RequestNegotiation;

/**
 * BC-only billing setup chained behind {@link
 * io.github.carlos_emr.carlos.billings.ca.pageUtil.BillingController} on the
 * {@code "BC"} result. Opens a new bill ({@link BillingSessionBean}) for the
 * requested patient and appointment, or resumes the bill the request names by
 * its key, runs the BC decision-support {@link BillingGuidelines}, and forwards
 * to {@code billingBC.jsp}. Lives in the BC subpackage on purpose — every
 * symbol it touches is BC-specific.
 *
 * <p>Each bill is staged under its own key ({@link BcBillStaging}). It used to be
 * the single session attribute {@code billingSessionBean}, so a bill opened in a
 * second window replaced the first window's, and a request that opened no bill
 * showed whichever bill was opened last (issue #4673). An XMLHttpRequest, the
 * bill form reloading part of itself in place, is rendered without being staged.</p>
 *
 * <p>Lifted out of the former {@code ca.bc.pageUtil.BillingController}, which
 * conflated cross-province routing with BC bean fill. The cross-province
 * router now lives at {@code ca.pageUtil.BillingController}.</p>
 *
 * @since 2026-04-27
 */
@Controller
@OnlyInProvince(OnlyInProvince.Province.BRITISH_COLUMBIA)
public final class BillingBCSetupController {

    private static final Logger _log = MiscUtils.getLogger();
    private static final String BILLING_VIEW = "billing/CA/BC/billingBC";

    private final SecurityInfoManager securityInfoManager;
    private final BillingmasterDAO billingmasterDAO;
    private final BillingBcFormViewModelAssembler billingBcForms;

    /**
     * Creates the BC billing setup controller.
     *
     * @param securityInfoManager SecurityInfoManager enforcing patient billing privileges
     * @param billingmasterDAO    BillingmasterDAO qualified for BC WCB lookup
     * @param billingBcForms      BillingBcFormViewModelAssembler building the {@code billingBC.jsp} view model
     */
    public BillingBCSetupController(SecurityInfoManager securityInfoManager,
            @Qualifier("billingmasterDAO") BillingmasterDAO billingmasterDAO,
            BillingBcFormViewModelAssembler billingBcForms) {
        this.securityInfoManager = securityInfoManager;
        this.billingmasterDAO = billingmasterDAO;
        this.billingBcForms = billingBcForms;
    }

    /**
     * Opens a new BC bill for the requested patient and appointment or resumes the bill named by
     * {@link BcBillStaging#KEY_PARAMETER}.
     *
     * @param request HttpServletRequest the incoming request
     * @param response HttpServletResponse the response used for error statuses and plain-text refusals
     * @param messages PageMessages message collector published to the billing form view
     * @return String the logical view name {@code "billing/CA/BC/billingBC"}, or {@code null} when an
     *         error response has already been written
     * @throws IOException if writing an error response fails
     * @throws ServletException if request handling fails
     */
    @GetOrPostMapping("/billing/CA/BC/billingSetup")
    @RequiresPrivilege("_billing")
    public String execute(HttpServletRequest request, HttpServletResponse response, PageMessages messages)
            throws IOException, ServletException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (request.getParameter("demographic_no") != null
                && request.getParameter("appointment_no") != null) {
            String demoNo = request.getParameter("demographic_no");
            if (!demoNo.matches("[0-9]{1,9}") || Integer.parseInt(demoNo) == 0) {
                _log.warn("Invalid demographic_no rejected");
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return null;
            }
            String apptNo = request.getParameter("appointment_no");
            if (!apptNo.matches("\\d{1,9}")) {
                _log.warn("Invalid appointment_no rejected");
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return null;
            }
            String newWCBClaim = request.getParameter("newWCBClaim");
            // If newWCBClaim == 1, this action was invoked from the WCB form,
            // so seed the form with the codes/diagnostic the WCB flow handed in.
            if ("1".equals(newWCBClaim)) {
                BillingCreateBilling2Form wcbSeed = new BillingCreateBilling2Form();
                wcbSeed.setXml_billtype("WCB");
                // The original page hands its report over within the request. A link of the form engine names the saved report.
                String reportNo = request.getParameter("WCBFormId");
                if (request.getAttribute("WCBFormId") == null && reportNo != null) {
                    WCB report = savedReport(loggedInInfo, reportNo, Integer.parseInt(demoNo));
                    if (report == null) {
                        response.sendError(HttpServletResponse.SC_NOT_FOUND);
                        return null;
                    }
                    WcbBillHandover.give(request, report);
                }

                List l = (List) request.getAttribute("billingcodes");
                if (l != null && l.size() > 0) {
                    wcbSeed.setXml_other1("" + l.get(0));
                    if (l.size() > 1) {
                        wcbSeed.setXml_other2("" + l.get(1));
                    }
                }

                Object icd9 = request.getAttribute("icd9");
                wcbSeed.setXml_diagnostic_detail1(icd9 == null ? "" : icd9.toString());
                // The bill form builds its own form and never read this action's, so the bill opened
                // as MSP with no codes and no diagnosis (#6938). It applies this seed to the fields.
                request.setAttribute(BillingCreateBilling2Form.WCB_BILL_SEED, wcbSeed);
                request.setAttribute("WCBFormId", request.getAttribute("WCBFormId"));
                request.setAttribute("newWCBClaim", request.getParameter("newWCBClaim"));
                request.setAttribute("loadFromSession", "y");
            }

            BillingSessionBean bean = new BillingSessionBean();
            fillBean(request, bean);
            // fillBean reads patientNo / apptNo from raw request params; overwrite
            // with the regex-validated values so downstream code can trust them.
            bean.setPatientNo(demoNo);
            bean.setApptNo(apptNo);
            if (request.getAttribute("serviceDate") != null) {
                _log.debug("service Date set to the appointment Date {}",
                        LogSafe.sanitize((String) request.getAttribute("serviceDate")));
                bean.setApptDate((String) request.getAttribute("serviceDate"));
            }

            if (RequestNegotiation.isAjax(request)) {
                // The open bill form reloading its patient bar or code table in place after a
                // provider, bill type or form change. It keeps posting the bill it opened with, so
                // this one is only rendered: staging every reload would push that bill, and other
                // windows' bills, out of the session.
                BcBillStaging.render(request, bean);
            } else {
                // This window's own bill; its pages carry the key through review and save.
                BcBillStaging.open(request, bean);
            }

            try {
                _log.debug("Start of billing rules");
                List<DSConsequence> list = BillingGuidelines.getInstance().evaluateAndGetConsequences(
                        loggedInInfo, demoNo, loggedInInfo.getLoggedInProviderNo());

                for (DSConsequence dscon : list) {
                    _log.debug("DSTEXT {}", LogSafe.sanitize(dscon.getText()));
                    messages.addError("message.custom", dscon.getText());
                }
            } catch (Exception e) {
                // Drools rule evaluation is best-effort guidance; failure must not block the
                // billing-setup screen, but it must surface to ops with patient context so a
                // broken ruleset doesn't fail silently for every claim.
                _log.error("BC billing-guideline rules failed for demoNo {}: setup will continue without consequences: {}",
                        LogSafe.sanitize(demoNo), LogSafe.exceptionTrace(e));
            }
        } else {
            BillingSessionBean resumed = BcBillStaging.resume(request);
            if (resumed == null) {
                // No new bill and no open bill named by this request (a validation return, Go Back, or
                // the encounter's save-and-bill forward name theirs). Never another window's bill: the
                // window is told its billing session expired, as the save step tells it.
                BcBillingSessionSupport.rejectExpiredBillingSession(request, response);
                return null;
            }
            showHeldRefusal(request, messages, resumed);
        }
        request.setAttribute("billingBcForm", billingBcForms.assemble(request, loggedInInfo));
        return BILLING_VIEW;
    }

    /** The saved report of this patient; null when there is none with this number, which does not say whether another patient has it. */
    private WCB savedReport(LoggedInInfo loggedInInfo, String number, int demographicNo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "r", demographicNo)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
        return BcBillingSessionSupport.patientsWcbForm(billingmasterDAO, number, demographicNo);
    }

    /**
     * A refused Continue comes back here by redirect, its reasons held on the bill (issue #4864
     * item 10, finding 432). They are shown on this render and cleared, so a reload or a later Go
     * Back does not show them again.
     */
    private void showHeldRefusal(HttpServletRequest request, PageMessages pageMessages, BillingSessionBean bill) {
        List<String> messages = bill.takeRefusalMessages();
        List<String> wcbFormNeeds = bill.takeWcbFormNeeds();
        if (messages.isEmpty() && wcbFormNeeds.isEmpty()) {
            return;
        }
        messages.forEach(pageMessages::addErrorText);
        if (!wcbFormNeeds.isEmpty()) {
            request.setAttribute("WCBFormNeeds", wcbFormNeeds);
        }
        BcBillStaging.save(request, bill);
    }

    private void fillBean(HttpServletRequest request, BillingSessionBean bean) {
        bean.setApptProviderNo(request.getParameter("apptProvider_no"));
        bean.setPatientName(io.github.carlos_emr.carlos.billing.CA.BillingPatientContext.name(request));
        bean.setProviderView(request.getParameter("providerview"));
        bean.setBillRegion(request.getParameter("billRegion"));
        bean.setBillForm(request.getParameter("billForm"));
        bean.setCreator(request.getParameter("user_no"));
        bean.setPatientNo(request.getParameter("demographic_no"));
        bean.setApptNo(request.getParameter("appointment_no"));
        bean.setApptDate(request.getParameter("appointment_date"));
        bean.setApptStart(request.getParameter("start_time"));
        bean.setApptStatus(request.getParameter("status"));
    }
}
