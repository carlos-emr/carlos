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

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.access.SignedInUser;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billing.CA.dao.BillingInrDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillingInr;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingClaimHeaderDto;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingOnConstants;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingClaimItemDto;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnClaimPersister;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrBatchBillingService;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.PostMapping;

/**
 * Generates Ontario MOH claims from accepted INR billing rows. Replaces the
 * former {@code billing/CA/ON/inr/onGenINRbilling.jsp} controller-in-a-JSP.
 *
 * <p>POST-only. For each {@code inrbilling<id>} request parameter, looks up
 * the matching {@link BillingInr}/{@link Demographic} pair via
 * {@link BillingInrDao#search_inrbilling_dt_billno}, builds a claim header,
 * persists it through {@link BillingOnClaimPersister}, marks the
 * INR row {@code A}ccepted, and persists a single billing item line.
 * Redirects to the INR report on completion.</p>
 *
 * <p>#7154 A8 (shared with the legacy generator through
 * {@link InrBatchBillingService}): the batch is one transaction. Each rendering of the INR Batch
 * Billing page carries a {@code FormSubmissionGuard.Scope.INR_BATCH} token, so a
 * double click, a reload or a second post of the same page bills nothing more
 * and redirects as the first post did; a post without a token is refused as
 * stale. Under the source row locks, an accepted Last Bill Date or a stored source/date receipt
 * matching the request refuses the whole batch with an HTTP 409 banner. A previously unbilled
 * date remains available.</p>
 *
 * @since 2026-04-26
 */
@PageController
public class ViewOnInrBillingGenerationController extends PageSupport {

    private static final DateTimeFormatter UPDATE_TS_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final BillingInrDao billingInrDao;
    private final BillingOnClaimPersister persistenceService;
    private final InrBatchBillingService batches;

    public ViewOnInrBillingGenerationController(BillingInrDao billingInrDao,
                                  BillingOnClaimPersister persistenceService,
                                  InrBatchBillingService batches) {
        this.billingInrDao = billingInrDao;
        this.persistenceService = persistenceService;
        this.batches = batches;
    }

    @PostMapping("/billing/CA/ON/ViewInrOnGenINRbilling")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    @Outcome(redirect = "/billing/CA/ON/ViewInrReportINR?provider_no=all")
    @Outcome(name = "submissionRefused", view = "/WEB-INF/jsp/common/formSubmissionRefused.jsp")
    @Outcome(name = "refused", view = "/WEB-INF/jsp/billing/CA/ON/inr/reportINR.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) {
        LoggedInInfo loggedInInfo = SignedInUser.require(request);

        String clinicNo = request.getParameter("clinic_no");
        String clinicRefCode = request.getParameter("xml_location");
        String creator = loggedInInfo.getLoggedInProviderNo();

        // The token, the row locks, the same-day check and the transaction are shared with the
        // legacy generator; only the claims written for each row are this action's.
        return batches.generate(request, response, loggedInInfo, (rows, serviceDate) -> {
            String appointmentDate = serviceDate.toString();
            for (var row : rows) {
                persistOneClaim(row.billing(), row.demographic(), row.billing().getId(), clinicNo,
                        clinicRefCode, creator, appointmentDate);
            }
        }, () -> SUCCESS);
    }

    private void persistOneClaim(BillingInr inr, Demographic demo, int billingInrNo,
                                 String clinicNo, String clinicRefCode,
                                 String creator, String appointmentDate) {
        String demoNo = demo.getDemographicNo().toString();
        String demoName = inr.getDemographicName();
        String demoDob = demo.getYearOfBirth() + demo.getMonthOfBirth() + demo.getDateOfBirth();
        String providerNo = String.valueOf(inr.getProviderNo());
        String providerOhipNo = inr.getProviderOhipNo();
        String providerRmaNo = inr.getProviderRmaNo();
        String diagnosticCode = inr.getDiagnosticCode();
        String serviceCode = inr.getServiceCode();
        String billingAmount = inr.getBillingAmount();
        String billingUnit = inr.getBillingUnit();
        String hcType = demo.getHcType();
        String sex = demo.getSex();

        BillingClaimHeaderDto header = new BillingClaimHeaderDto();
        header = header.withTransactionId(BillingOnConstants.CLAIMHEADER1_TRANSACTIONIDENTIFIER);
        header = header.withRecordId(BillingOnConstants.CLAIMHEADER1_REORDIDENTIFICATION);
        header = header.withHin(demo.getHin());
        header = header.withVer(demo.getVer());
        header = header.withDob(demoDob);
        header = header.withPayProgram("ON".equals(hcType) ? "HCP" : "RMB");
        header = header.withPayee(BillingOnConstants.CLAIMHEADER1_PAYEE);
        header = header.withReferralNumber("");
        header = header.withFacilityNumber(clinicRefCode);
        header = header.withAdmissionDate("");
        header = header.withReferringLabNumber("");
        header = header.withManualReview("");
        header = header.withLocation(clinicNo);
        header = header.withDemographicNo(demoNo);
        header = header.withProviderNo(providerNo);
        header = header.withAppointmentNo("0");
        header = header.withDemographicName(demoName);
        header = header.withSex(sex);
        header = header.withProvince(hcType);
        header = header.withBillingDate(appointmentDate);
        header = header.withBillingTime("00:00:00");
        header = header.withUpdateDateTime(LocalDateTime.now().format(UPDATE_TS_FMT));
        header = header.withTotal(billingAmount);
        header = header.withPaid("");
        header = header.withStatus("O");
        header = header.withComment("");
        header = header.withVisitType("00");
        header = header.withProviderOhipNo(providerOhipNo);
        header = header.withProviderRmaNo(providerRmaNo);
        header = header.withAppointmentProviderNo("");
        header = header.withAssistantProviderNo("");
        header = header.withCreator(creator);

        int billNo = persistenceService.addOneClaimHeaderRecord(header);

        BillingInr inrToUpdate = billingInrDao.find(billingInrNo);
        if (inrToUpdate != null && !"D".equals(inrToUpdate.getStatus())) {
            inrToUpdate.setStatus("A");
            inrToUpdate.setCreateDateTime(ConversionUtils.fromDateString(appointmentDate));
            billingInrDao.merge(inrToUpdate);
        }

        BillingClaimItemDto item = new BillingClaimItemDto();
        item = item.withTransactionId(BillingOnConstants.ITEM_TRANSACTIONIDENTIFIER);
        item = item.withRecordId(BillingOnConstants.ITEM_REORDIDENTIFICATION);
        item = item.withServiceCode(serviceCode);
        item = item.withFee(billingAmount);
        item = item.withServiceNumber(billingUnit);
        item = item.withServiceDate(appointmentDate);
        item = item.withDx(diagnosticCode);
        item = item.withDx1("");
        item = item.withDx2("");
        item = item.withStatus("O");

        List<BillingClaimItemDto> items = new ArrayList<>(1);
        items.add(item);
        persistenceService.addItemRecord(items, billNo);
    }

}
