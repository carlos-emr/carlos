/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.io.IOException;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billing.CA.dao.BillingDetailDao;
import io.github.carlos_emr.carlos.billing.CA.dao.BillingInrDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillingDetail;
import io.github.carlos_emr.carlos.billing.CA.model.BillingInr;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingInrReportViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrBatchBillingService;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Generates legacy {@link Billing}/{@link BillingDetail} rows from accepted
 * INR billing entries (the non-OHIP-claim path). Replaces the former
 * {@code billing/CA/ON/inr/genINRbilling.jsp} controller-in-a-JSP.
 *
 * <p>POST-only. For each {@code inrbilling<id>} request parameter, looks
 * up the matching {@link BillingInr}/{@link Demographic} pair via
 * {@link BillingInrDao#search_inrbilling_dt_billno}, persists a
 * {@link Billing} header through {@link BillingDao#persist}, marks the
 * INR row {@code A}ccepted, and persists a single {@link BillingDetail}
 * line. Closes the popup window via a {@code self.close()} script — the
 * legacy contract callers expect.</p>
 *
 * <p>#7154 A8 (shared with the Ontario claim generator through
 * {@link InrBatchBillingService}): the batch is one transaction. Each rendering of the INR Batch
 * Billing page carries a {@link FormSubmissionGuard.Scope#INR_BATCH} token, so a
 * double click, a reload or a second post of the same page bills nothing more
 * and closes the window as the first post did; a post without a token is
 * refused as stale. Under the source row locks, an accepted Last Bill Date or a stored
 * source/date receipt matching the request refuses the whole batch with an HTTP 409 banner.
 * A previously unbilled date remains available.</p>
 *
 * @since 2026-04-26
 */
@PageController
public class ViewInrBillingGenerationController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;
    private final BillingInrDao billingInrDao;
    private final BillingDao billingDao;
    private final BillingDetailDao billingDetailDao;
    private final InrBatchBillingService batches;

    public ViewInrBillingGenerationController(SecurityInfoManager securityInfoManager,
                                BillingInrDao billingInrDao,
                                BillingDao billingDao,
                                BillingDetailDao billingDetailDao,
                                BillingInrReportViewModelAssembler assembler,
                                PlatformTransactionManager transactionManager) {
        this.securityInfoManager = securityInfoManager;
        this.billingInrDao = billingInrDao;
        this.billingDao = billingDao;
        this.billingDetailDao = billingDetailDao;
        this.batches = new InrBatchBillingService(billingInrDao, assembler, transactionManager);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @RequestMapping(path = "/billing/CA/ON/ViewInrGenINRbilling", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "submissionRefused", view = "/WEB-INF/jsp/common/formSubmissionRefused.jsp")
    @Outcome(name = "refused", view = "/WEB-INF/jsp/billing/CA/ON/inr/reportINR.jsp")
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute() {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (loggedInInfo == null) {
            throw new SecurityException("missing session");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }

        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.setHeader("Allow", "POST");
            try {
                response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            } catch (IOException ignore) {
                // Container is shutting down or response already committed.
            }
            return NONE;
        }

        String clinicNo = request.getParameter("clinic_no");
        String clinicRefCode = request.getParameter("xml_location");
        String creator = loggedInInfo.getLoggedInProviderNo();
        String curDate = request.getParameter("curDate");

        SimpleDateFormat timeFormatter = new SimpleDateFormat("HH:mm");

        // The token, the row locks, the same-day check and the transaction are shared with the
        // Ontario claim generator; only the bills written for each row are this action's.
        return batches.generate(request, response, loggedInInfo, (rows, serviceDate) -> {
            String appointmentDate = serviceDate.toString();
            int clinicNoValue = parseRequiredInt(clinicNo, "clinic_no");
            for (var row : rows) {
                persistOneBilling(row.billing(), row.demographic(), row.billing().getId(), clinicNoValue,
                        clinicRefCode, creator, curDate, appointmentDate, timeFormatter);
            }
        }, () -> closeWindow(response));
    }

    /** Ends the popup the legacy way: a {@code self.close()} script and no Struts result. */
    private static String closeWindow(HttpServletResponse response) {
        response.setContentType("text/html");
        response.setCharacterEncoding("UTF-8");
        try {
            response.getWriter().print("<script>self.close();</script>");
        } catch (IOException e) {
            MiscUtils.getLogger().warn("Failed to write window-close response", e);
        }
        return NONE;
    }

    private void persistOneBilling(BillingInr inr, Demographic demo, int billingInrNo,
                                   int clinicNo, String clinicRefCode,
                                   String creator, String curDate, String appointmentDate,
                                   SimpleDateFormat timeFormatter) {
        Integer demographicNo = inr.getDemographicNo();
        if (demographicNo == null) {
            throw new BillingValidationException("INR billing row has no demographic number");
        }
        String demoNo = String.valueOf(demographicNo);
        String demoName = inr.getDemographicName();
        String demoHin = Objects.toString(demo.getHin(), "") + Objects.toString(demo.getVer(), "");
        String demoDob = demo.getYearOfBirth() + demo.getMonthOfBirth() + demo.getDateOfBirth();
        String providerNo = String.valueOf(inr.getProviderNo());
        String providerOhipNo = inr.getProviderOhipNo();
        String providerRmaNo = inr.getProviderRmaNo();
        String diagnosticCode = inr.getDiagnosticCode();
        String serviceCode = inr.getServiceCode();
        String serviceDesc = inr.getServiceDesc();
        String billingAmount = stripDecimalPoint(inr.getBillingAmount());
        String billingUnit = inr.getBillingUnit();

        Billing billing = new Billing();
        billing.setClinicNo(clinicNo);
        billing.setDemographicNo(demographicNo);
        billing.setProviderNo(providerNo);
        billing.setAppointmentNo(0);
        billing.setOrganizationSpecCode("V03");
        billing.setDemographicName(demoName);
        billing.setHin(demoHin);
        billing.setUpdateDate(MyDateFormat.getSysDate(curDate));
        try {
            billing.setUpdateTime(timeFormatter.parse("00:00"));
            billing.setBillingTime(timeFormatter.parse("00:00"));
        } catch (ParseException e) {
            // "00:00" is hard-coded; this should never throw.
            throw new IllegalStateException("Unparseable hard-coded time", e);
        }
        billing.setBillingDate(MyDateFormat.getSysDate(appointmentDate));
        billing.setClinicRefCode(clinicRefCode);
        billing.setContent("");
        billing.setTotal(billingAmount);
        billing.setStatus("O");
        billing.setDob(demoDob);
        billing.setVisitDate(MyDateFormat.getSysDate(appointmentDate));
        billing.setVisitType("00");
        billing.setProviderOhipNo(providerOhipNo);
        billing.setProviderRmaNo(providerRmaNo);
        billing.setApptProviderNo("");
        billing.setAsstProviderNo("");
        billing.setCreator(creator);

        billingDao.persist(billing);

        // The persisted bill's own identity key; a lookup by (demographic, appointment 0) can return
        // another appointment-0 bill of the same patient (#7154 A19).
        Integer billNo = billing.getId();
        if (billNo == null) {
            throw new BillingValidationException("Unable to resolve generated INR billing number");
        }

        BillingInr inrToUpdate = billingInrDao.find(billingInrNo);
        if (inrToUpdate != null && !"D".equals(inrToUpdate.getStatus())) {
            inrToUpdate.setStatus("A");
            inrToUpdate.setCreateDateTime(ConversionUtils.fromDateString(appointmentDate));
            billingInrDao.merge(inrToUpdate);
        }

        BillingDetail detail = new BillingDetail();
        detail.setBillingNo(billNo);
        detail.setServiceCode(serviceCode);
        detail.setServiceDesc(serviceDesc);
        detail.setBillingAmount(billingAmount);
        detail.setDiagnosticCode(diagnosticCode);
        detail.setAppointmentDate(MyDateFormat.getSysDate(appointmentDate));
        detail.setStatus("O");
        detail.setBillingUnit(billingUnit);
        billingDetailDao.persist(detail);
    }

    /**
     * Removes the decimal point from a dollar amount, e.g. {@code "33.70"}
     * → {@code "3370"}. Matches the legacy JSP's wire format for
     * {@link Billing#setTotal(String)}.
     */
    private static String stripDecimalPoint(String amount) {
        int dot = amount.indexOf('.');
        if (dot < 0) {
            return amount;
        }
        return amount.substring(0, dot) + amount.substring(dot + 1);
    }

    private static int parseRequiredInt(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new BillingValidationException("Missing required numeric field: " + fieldName);
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException nfe) {
            throw new BillingValidationException("Invalid numeric field: " + fieldName, nfe);
        }
    }
}
