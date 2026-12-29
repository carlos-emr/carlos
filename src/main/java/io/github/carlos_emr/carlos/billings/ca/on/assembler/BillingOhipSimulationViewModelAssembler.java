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
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import java.math.BigDecimal;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.on.BillingMoney;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingBatchHeaderDto;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingOnConstants;
import io.github.carlos_emr.carlos.billings.ca.on.support.OhipProviderFields;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOhipSimulationViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.service.OhipClaimFileService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnLookupService;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.DateRange;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingReviewLoader;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnProviderScope;

import org.springframework.beans.factory.ObjectFactory;
/**
 * Assembles {@link BillingOhipSimulationViewModel} for
 * {@code billingOHIPsimulation.jsp}, the OHIP-extract simulation admin form.
 *
 * <p>Owns the form-defaulting logic (provider, date range, multisite flag,
 * health-office lookup) and the "Create Report" mutation branch the legacy
 * JSP performed inline. The Create Report path runs
 * {@link OhipClaimFileService} with {@code eFlag="0"} (dry run);
 * the resulting preview rows and summary are exposed to the JSP via the
 * model's {@code preview} property.</p>
 *
 * <p>Honours the per-user privacy filter trio
 * ({@code _team_billing_only}, {@code _site_access_privacy},
 * {@code _team_access_privacy}) the legacy {@code <security:oscarSec>}
 * scriptlets evaluated. Those checks now resolve up-front in the data
 * assembler so the JSP body needs none of them.</p>
 *
 * @since 2026-04-25
 */
@org.springframework.stereotype.Service
public class BillingOhipSimulationViewModelAssembler {

    private static final int PROVIDER_GROUPNO_LENGTH = 4;

    private final BillingReviewLoader reviewPrep;
    private final BillingOnLookupService lookupService;
    private final ObjectFactory<OhipClaimFileService> ohipClaimFileFactory;

    /** Production constructor — Struts no-arg shape. */
    public BillingOhipSimulationViewModelAssembler(BillingReviewLoader reviewPrep,
                                       BillingOnLookupService lookupService,
                                       ObjectFactory<OhipClaimFileService> ohipClaimFileFactory) {
        this.reviewPrep = reviewPrep;
        this.lookupService = lookupService;
        this.ohipClaimFileFactory = ohipClaimFileFactory;
    }

    /** Build the simulation view model. */
    public BillingOhipSimulationViewModel assemble(HttpServletRequest request,
                                                   LoggedInInfo loggedInInfo,
                                                   boolean teamBillingOnly,
                                                   boolean siteAccessPrivacy,
                                                   boolean teamAccessPrivacy) {
        String userNo = loggedInInfo == null || loggedInInfo.getLoggedInProviderNo() == null
                ? "" : loggedInInfo.getLoggedInProviderNo();
        boolean bMultisites = IsPropertiesOn.isMultisitesEnable();

        GregorianCalendar now = new GregorianCalendar();
        int curMonth = now.get(Calendar.MONTH) + 1;
        String nowDate = UtilDateUtilities.DateToString(new java.util.Date());
        String monthCode = BillingOnConstants.propMonthCode.getProperty(String.valueOf(curMonth));

        CarlosProperties props = CarlosProperties.getInstance();
        String billCenter = props.getProperty("billcenter", "").trim();
        String healthOffice = BillingOnConstants.propBillingCenter.getProperty(billCenter);

        boolean summaryView = "on".equals(request.getParameter("summaryView"));
        String providerView = request.getParameter("providers") == null
                ? userNo : request.getParameter("providers");
        String xmlVdate = request.getParameter("xml_vdate") == null
                ? "" : request.getParameter("xml_vdate");
        String xmlApptDate = request.getParameter("xml_appointment_date") == null
                ? nowDate : request.getParameter("xml_appointment_date");

        var scope = new BillingOnProviderScope(teamBillingOnly, siteAccessPrivacy, teamAccessPrivacy);
        var providers = scope.selectableProviders(reviewPrep, userNo).stream()
                .map(p -> new BillingOhipSimulationViewModel.ProviderOption(p.providerNo(), p.lastName(), p.firstName()))
                .toList();

        BillingOhipSimulationViewModel.SimulationPreview preview = BillingOhipSimulationViewModel.SimulationPreview.EMPTY;
        if ("Create Report".equals(request.getParameter("submit"))) {
            String selected = request.getParameter("providers");
            List<String> eligible = providers.stream().map(BillingOhipSimulationViewModel.ProviderOption::providerNo).toList();
            if (!bMultisites && "all".equals(selected) && !eligible.isEmpty()) {
                preview = buildSoloPreview(request, loggedInInfo, eligible, summaryView);
            } else if (selected != null && eligible.contains(selected)) {
                preview = bMultisites ? buildMultisitePreview(request, loggedInInfo)
                        : buildSoloPreview(request, loggedInInfo, List.of(selected), summaryView);
            } else {
                preview = new BillingOhipSimulationViewModel.SimulationPreview(true, bMultisites, summaryView,
                        List.of("Select an available provider to simulate."), "", 0, 0, "0.00");
            }
        }

        return BillingOhipSimulationViewModel.builder()
                .multisites(bMultisites)
                .billCenter(billCenter)
                .healthOffice(healthOffice)
                .monthCode(monthCode)
                .nowDate(nowDate)
                .userNo(userNo)
                .providerView(providerView)
                .startDate(xmlVdate)
                .endDate(xmlApptDate)
                .summaryView(summaryView)
                .providers(providers)
                .preview(preview)
                .build();
    }

    private BillingOhipSimulationViewModel.SimulationPreview buildMultisitePreview(
            HttpServletRequest request, LoggedInInfo loggedInInfo) {
        OhipClaimFileService dbObj = newDryRun(request, request.getParameter("providers"));
        dbObj.createSiteBillingFileStr(loggedInInfo, "0", new String[]{"O", "W", "I"});

        return new BillingOhipSimulationViewModel.SimulationPreview(
                true, true, false, List.of(), dbObj.getHtmlValue(),
                dbObj.getRecordCount(), countErrors(dbObj), dbObj.getBigTotal().toString());
    }

    private BillingOhipSimulationViewModel.SimulationPreview buildSoloPreview(
            HttpServletRequest request, LoggedInInfo loggedInInfo,
            List<String> providerList, boolean summaryView) {
        BigDecimal bigTotal = BillingMoney.zeroAmount();
        int recordCount = 0;
        int errorCount = 0;
        StringBuilder htmlValue = new StringBuilder();

        for (String provider : providerList) {
            OhipClaimFileService dbObj = newDryRun(request, provider);
            dbObj.createBillingFileStr(loggedInInfo, "0",
                    new String[]{"O", "W", "I"}, true, null, summaryView);
            if (dbObj.getRecordCount() > 0
                    || !"".equals(dbObj.getErrorMsg())
                    || !"".equals(dbObj.getErrorFatalMsg())) {
                recordCount += dbObj.getRecordCount();
                bigTotal = bigTotal.add(dbObj.getBigTotal());
                htmlValue.append(dbObj.getHtmlValue());
            }
            errorCount += countErrors(dbObj);
            dbObj.setErrorMsg("");
        }

        return new BillingOhipSimulationViewModel.SimulationPreview(
                true, false, summaryView, List.of(), htmlValue.toString(),
                recordCount, errorCount, bigTotal.toString());
    }

    /**
     * A claim-file writer that changes nothing, set up for one provider. Problems with the provider's own billing
     * fields are already on its error list, so they count towards the verdict of the report.
     */
    private OhipClaimFileService newDryRun(HttpServletRequest request, String provider) {
        StringBuilder errorMsg = new StringBuilder();
        var proObj = lookupService.getProviderObj(provider);
        // Same rule generation enforces before allocating a disk (OhipProviderFields).
        if (!OhipProviderFields.isWellFormedBillingNumber(proObj.getOhipNo())) {
            errorMsg.append(formatErrorLine("The billing code (" + proObj.getOhipNo()
                    + ") for providers (" + provider + ") is not correct!"));
        }
        String groupNo = proObj.getBillingGroupNo();
        String specialty = proObj.getSpecialtyCode();
        if (!OhipProviderFields.isWellFormedSpecialtyCode(specialty)) {
            errorMsg.append(formatErrorLine("The specialty code (" + specialty
                    + ") for providers (" + provider + ") is not correct!"));
            specialty = "00";
        }
        if (groupNo.length() != PROVIDER_GROUPNO_LENGTH) {
            errorMsg.append(formatErrorLine("The group no (" + groupNo
                    + ") for providers (" + provider + ") is not correct!"));
            groupNo = "0000";
        }

        OhipClaimFileService dbObj = ohipClaimFileFactory.getObject();
        dbObj.setContextPath(request.getContextPath());
        dbObj.setEFlag("0");
        dbObj.setDateRange(resolveDateRange(request));
        dbObj.setProviderNo(provider);
        BillingBatchHeaderDto bhObj = new BillingBatchHeaderDto();
        // The multi-site report builds the batch header record and calls a record of the wrong length fatal, so the
        // fields that a simulation cannot know yet are filled to their full width.
        bhObj.setTranscId(BillingOnConstants.BATCHHEADER_TRANSACTIONIDENTIFIER);
        bhObj.setRecId(BillingOnConstants.BATCHHEADER_REORDIDENTIFICATION);
        bhObj.setSpecId(BillingOnConstants.BATCHHEADER_SPECID);
        bhObj.setMohOffice(" ");
        bhObj.setBatchId("0".repeat(12));
        bhObj.setGroupNum(groupNo);
        bhObj.setProviderRegNum(proObj.getOhipNo());
        bhObj.setSpecialty(specialty);
        dbObj.setBatchHeaderObj(bhObj);
        dbObj.appendErrorMsg(errorMsg.toString());
        return dbObj;
    }

    private static int countErrors(OhipClaimFileService dbObj) {
        return countErrorLines(dbObj.getErrorMsg()) + countErrorLines(dbObj.getErrorFatalMsg());
    }

    private static int countErrorLines(String errors) {
        return "".equals(errors) ? 0 : errors.split("<br>").length;
    }

    private DateRange resolveDateRange(HttpServletRequest request) {
        String dateBegin = request.getParameter("xml_vdate");
        String dateEnd = request.getParameter("xml_appointment_date");
        if (dateEnd == null || "".equals(dateEnd)) {
            dateEnd = request.getParameter("curDate");
        }
        if (dateBegin == null || "".equals(dateBegin)) {
            return new DateRange(null, ConversionUtils.fromDateString(dateEnd));
        }
        return new DateRange(
                ConversionUtils.fromDateString(dateBegin),
                ConversionUtils.fromDateString(dateEnd));
    }

    static String formatErrorLine(String message) {
        return SafeEncode.forHtml(message) + "<br>";
    }
}
