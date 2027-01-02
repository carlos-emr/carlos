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
import java.util.Objects;


import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.on.BillingMoney;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingBatchHeaderDto;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingProviderDto;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingOnConstants;
import io.github.carlos_emr.carlos.billings.ca.on.support.OhipProviderFields;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOhipSimulationViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.service.OhipClaimFileService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnLookupService;
import io.github.carlos_emr.carlos.billings.ca.on.web.OhipSimulationForm;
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
 * What the page of the OHIP simulation shows: the form with the providers the user may choose, and the report. The report
 * is made by {@link OhipClaimFileService}, the writer of the claim files, which creates no file with {@code eFlag="0"}.
 *
 * @since 2026-04-25
 */
@org.springframework.stereotype.Service
public class BillingOhipSimulationViewModelAssembler {

    private static final int PROVIDER_GROUPNO_LENGTH = 4;

    private final BillingReviewLoader reviewPrep;
    private final BillingOnLookupService lookupService;
    private final ObjectFactory<OhipClaimFileService> ohipClaimFileFactory;

    public BillingOhipSimulationViewModelAssembler(BillingReviewLoader reviewPrep,
                                       BillingOnLookupService lookupService,
                                       ObjectFactory<OhipClaimFileService> ohipClaimFileFactory) {
        this.reviewPrep = reviewPrep;
        this.lookupService = lookupService;
        this.ohipClaimFileFactory = ohipClaimFileFactory;
    }

    /** The form as it opens: for the own claims, up to today. */
    public BillingOhipSimulationViewModel assemble(LoggedInInfo user, BillingOnProviderScope scope) {
        return page(new OhipSimulationForm(null, null, null, null, null), user, providers(user, scope),
                BillingOhipSimulationViewModel.SimulationPreview.EMPTY);
    }

    /**
     * The form as it was sent, with the report.
     *
     * @param contextPath stands in front of the links from the report to the bills
     */
    public BillingOhipSimulationViewModel simulate(OhipSimulationForm form, LoggedInInfo user, BillingOnProviderScope scope,
                                                   String contextPath) {
        List<BillingOhipSimulationViewModel.ProviderOption> providers = providers(user, scope);
        return page(form, user, providers, preview(form, user, contextPath,
                providers.stream().map(BillingOhipSimulationViewModel.ProviderOption::providerNo).toList()));
    }

    private List<BillingOhipSimulationViewModel.ProviderOption> providers(LoggedInInfo user, BillingOnProviderScope scope) {
        return scope.selectableProviders(reviewPrep, Objects.toString(user.getLoggedInProviderNo(), "")).stream()
                .map(p -> new BillingOhipSimulationViewModel.ProviderOption(p.providerNo(), p.lastName(), p.firstName()))
                .toList();
    }

    private static BillingOhipSimulationViewModel page(OhipSimulationForm form, LoggedInInfo user,
                                                       List<BillingOhipSimulationViewModel.ProviderOption> providers,
                                                       BillingOhipSimulationViewModel.SimulationPreview preview) {
        String userNo = Objects.toString(user.getLoggedInProviderNo(), "");
        int month = new GregorianCalendar().get(Calendar.MONTH) + 1;
        String today = UtilDateUtilities.DateToString(new java.util.Date());
        String billCenter = CarlosProperties.getInstance().getProperty("billcenter", "").trim();
        return BillingOhipSimulationViewModel.builder()
                .multisites(IsPropertiesOn.isMultisitesEnable())
                .billCenter(billCenter)
                .healthOffice(BillingOnConstants.propBillingCenter.getProperty(billCenter))
                .monthCode(BillingOnConstants.propMonthCode.getProperty(String.valueOf(month)))
                .nowDate(today)
                .userNo(userNo)
                .providerView(Objects.toString(form.providers(), userNo))
                .startDate(Objects.toString(form.start(), ""))
                .endDate(Objects.toString(form.end(), today))
                .summaryView(form.isSummary())
                .providers(providers)
                .preview(preview)
                .build();
    }

    private BillingOhipSimulationViewModel.SimulationPreview preview(OhipSimulationForm form, LoggedInInfo user,
                                                                     String contextPath, List<String> eligible) {
        boolean multisites = IsPropertiesOn.isMultisitesEnable();
        String selected = form.providers();
        if (!multisites && "all".equals(selected) && !eligible.isEmpty()) {
            return buildSoloPreview(form, user, contextPath, eligible);
        }
        if (selected != null && eligible.contains(selected)) {
            return multisites ? buildMultisitePreview(form, user, contextPath)
                    : buildSoloPreview(form, user, contextPath, List.of(selected));
        }
        return new BillingOhipSimulationViewModel.SimulationPreview(true, multisites, form.isSummary(),
                List.of("Select an available provider to simulate."), "", 0, 0, "0.00");
    }

    private BillingOhipSimulationViewModel.SimulationPreview buildMultisitePreview(
            OhipSimulationForm form, LoggedInInfo loggedInInfo, String contextPath) {
        OhipClaimFileService dbObj = newDryRun(form, contextPath, form.providers());
        dbObj.createSiteBillingFileStr(loggedInInfo, "0", new String[]{"O", "W", "I"});

        BillingOhipSimulationViewModel.SimulationSection section = dbObj.getSimulationSection();
        return new BillingOhipSimulationViewModel.SimulationPreview(
                true, true, false, List.of(), dbObj.getHtmlValue(),
                dbObj.getRecordCount(), countErrors(dbObj), dbObj.getBigTotal().toString(),
                section == null ? List.of() : List.of(section));
    }

    private BillingOhipSimulationViewModel.SimulationPreview buildSoloPreview(
            OhipSimulationForm form, LoggedInInfo loggedInInfo, String contextPath, List<String> providerList) {
        BigDecimal bigTotal = BillingMoney.zeroAmount();
        int recordCount = 0;
        int errorCount = 0;
        StringBuilder htmlValue = new StringBuilder();
        List<BillingOhipSimulationViewModel.SimulationSection> sections = new java.util.ArrayList<>();

        for (String provider : providerList) {
            OhipClaimFileService dbObj = newDryRun(form, contextPath, provider);
            dbObj.createBillingFileStr(loggedInInfo, "0",
                    new String[]{"O", "W", "I"}, true, null, form.isSummary());
            if (dbObj.getRecordCount() > 0
                    || !"".equals(dbObj.getErrorMsg())
                    || !"".equals(dbObj.getErrorFatalMsg())) {
                recordCount += dbObj.getRecordCount();
                bigTotal = bigTotal.add(dbObj.getBigTotal());
                htmlValue.append(dbObj.getHtmlValue());
                if (dbObj.getSimulationSection() != null) {
                    sections.add(dbObj.getSimulationSection());
                }
            }
            errorCount += countErrors(dbObj);
            dbObj.setErrorMsg("");
        }

        return new BillingOhipSimulationViewModel.SimulationPreview(
                true, false, form.isSummary(), List.of(), htmlValue.toString(),
                recordCount, errorCount, bigTotal.toString(), sections);
    }

    /**
     * A claim-file writer that changes nothing, set up for one provider. Problems with the provider's own billing
     * fields are already on its error list, so they count towards the verdict of the report.
     */
    private OhipClaimFileService newDryRun(OhipSimulationForm form, String contextPath, String provider) {
        StringBuilder errorMsg = new StringBuilder();
        BillingProviderDto proObj = lookupService.getProviderObj(provider);
        if (proObj == null) {
            // Made inactive after the list was read. The claims are still shown, and why no file can be made of them.
            errorMsg.append(formatErrorLine("The provider (" + provider + ") is not active, so no claim file can be made."));
            proObj = unknownProvider();
        }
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
        dbObj.setContextPath(contextPath);
        dbObj.setEFlag("0");
        dbObj.setDateRange(resolveDateRange(form));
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

    /** Fields of the right length for the header of the report, so that the reason above is the only problem. */
    private static BillingProviderDto unknownProvider() {
        BillingProviderDto unknown = new BillingProviderDto();
        unknown.setOhipNo("000000");
        unknown.setBillingGroupNo("0000");
        unknown.setSpecialtyCode("00");
        return unknown;
    }

    private static int countErrors(OhipClaimFileService dbObj) {
        return countErrorLines(dbObj.getErrorMsg()) + countErrorLines(dbObj.getErrorFatalMsg());
    }

    private static int countErrorLines(String errors) {
        return "".equals(errors) ? 0 : errors.split("<br>").length;
    }

    private static DateRange resolveDateRange(OhipSimulationForm form) {
        String dateBegin = form.start();
        String dateEnd = form.end();
        if (dateEnd == null || "".equals(dateEnd)) {
            dateEnd = form.today();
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
