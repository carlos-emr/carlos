/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.web;

import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.rx.StaticScriptBean;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Assembles {@link StaticScriptViewModel} for {@code /rx/ViewStaticScript2} and
 * {@code /carlosrx/ViewStaticScript2}.
 *
 * @since 2027-01-01
 */
@Service
public class StaticScriptViewModelAssembler {

    private static final String HIDDEN_DATE_SENTINEL = "0001/01/01";

    private final SecurityInfoManager securityInfoManager;
    private final PartialDateDao partialDateDao;

    /**
     * Creates a new assembler.
     *
     * @param securityInfoManager SecurityInfoManager for patient-scoped {@code _rx} checks
     * @param partialDateDao PartialDateDao for partial written-date formatting
     */
    public StaticScriptViewModelAssembler(SecurityInfoManager securityInfoManager, PartialDateDao partialDateDao) {
        this.securityInfoManager = securityInfoManager;
        this.partialDateDao = partialDateDao;
    }

    /**
     * Activates the explicitly requested patient workspace and builds the static-script history view model.
     *
     * @param user LoggedInInfo authenticated user
     * @param request HttpServletRequest carrying {@code demographicNo} and drug filter parameters
     * @param carlosRx boolean true for the CARLOS Rx workspace
     * @return DrugProfileOutcome&lt;StaticScriptViewModel&gt; ready model or redirect outcome
     */
    public DrugProfileOutcome<StaticScriptViewModel> assemble(LoggedInInfo user, HttpServletRequest request,
            boolean carlosRx) {
        String errorTarget = carlosRx ? "/carlosrx/error.html" : "/rx/error.html";
        int requestedDemographicNo = RxSessionBeanResolver.requestedDemographicNo(request);
        if (requestedDemographicNo <= 0 || user == null
                || !RxRequestedPatientAccess.mayAccessPatient(
                        securityInfoManager, user, requestedDemographicNo, "_rx", SecurityInfoManager.READ)) {
            return new DrugProfileOutcome.Redirect<>(errorTarget);
        }

        HttpSession session = request.getSession(false);
        String currentUserNo = session == null ? null : (String) session.getAttribute("user");
        if (currentUserNo == null) {
            return new DrugProfileOutcome.Redirect<>("/logoutPage");
        }

        RxSessionBean rxBean = RxSessionBeanResolver.activate(request, requestedDemographicNo, currentUserNo);
        if (rxBean == null || !rxBean.isValid()) {
            return new DrugProfileOutcome.Redirect<>(errorTarget);
        }

        int currentDemographicNo = rxBean.getDemographicNo();
        String demoNoStr = currentDemographicNo > 0 ? String.valueOf(currentDemographicNo) : null;
        boolean hasRxWriteAccess = OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                securityInfoManager, user, "_rx", null, SecurityInfoManager.WRITE, demoNoStr);

        String regionalIdentifier = request.getParameter("regionalIdentifier");
        String cn = request.getParameter("cn");
        String bn = request.getParameter("bn");
        String atc = request.getParameter("atc");

        List<StaticScriptBean.DrugDisplayData> drugs = StaticScriptBean.getDrugList(
                user, currentDemographicNo, regionalIdentifier, cn, bn, atc);
        RxPatientData.Patient patient = RxPatientData.getPatient(user, currentDemographicNo);
        if (patient == null) {
            return new DrugProfileOutcome.Redirect<>(errorTarget);
        }

        List<StaticScriptViewModel.StaticDrugRow> rows = new ArrayList<>(drugs.size());
        for (StaticScriptBean.DrugDisplayData drug : drugs) {
            rows.add(buildRow(drug, currentDemographicNo, hasRxWriteAccess));
        }

        Locale locale = LocaleUtils.resolveBundleLocale(request);
        String ctx = request.getContextPath();
        String workspacePrefix = carlosRx ? "/carlosrx" : "/rx";
        String redirectAfterStageUrl = carlosRx
                ? ctx + "/carlosrx/prescribe"
                : ctx + "/rx/choosePatient";
        StaticScriptViewModel.ScriptSettings settings = new StaticScriptViewModel.ScriptSettings(
                String.valueOf(currentDemographicNo),
                workspacePrefix,
                ctx + workspacePrefix + "/drugInfo",
                ctx + workspacePrefix + "/addFavorite",
                ctx + workspacePrefix + "/rePrescribeDrugToStash",
                redirectAfterStageUrl,
                ctx + workspacePrefix + "/searchDrug",
                ctx + workspacePrefix + "/ViewDisplayRxRecord",
                "Please enter a name for the Favorite:",
                LocaleUtils.getMessage(locale, "oscarRx.favoriteNameLength"),
                LocaleUtils.getMessage(locale, "global.msgSomethingWrong"),
                LocaleUtils.getMessage(locale, "StaticScript.js.reRxRefused"),
                LocaleUtils.getMessage(locale, "SearchDrug.js.doseRangeInvalid"),
                LocaleUtils.getMessage(locale, "SearchDrug.js.dispensingReviewRequired"));

        StaticScriptViewModel model = new StaticScriptViewModel(
                String.valueOf(currentDemographicNo),
                patient.getFirstName(),
                patient.getSurname(),
                hasRxWriteAccess,
                rows,
                settings);
        return new DrugProfileOutcome.Ready<>(model);
    }

    private StaticScriptViewModel.StaticDrugRow buildRow(StaticScriptBean.DrugDisplayData drug,
            int currentDemographicNo, boolean hasRxWriteAccess) {
        String startDate = (drug.startDate == null || HIDDEN_DATE_SENTINEL.equals(drug.startDate))
                ? "" : drug.startDate;
        String writtenDate = "";
        if (drug.writtenDate != null && !HIDDEN_DATE_SENTINEL.equals(drug.writtenDate)) {
            writtenDate = partialDateDao.getDatePartial(
                    drug.writtenDate, PartialDate.DRUGS, drug.localDrugId, PartialDate.DRUGS_WRITTENDATE);
        }
        boolean belongs = drug.belongsTo(currentDemographicNo);
        boolean detailsClickable = drug.localDrugId != null && belongs;
        boolean showOwnerLink = drug.isLocal && !belongs && drug.ownerDemographicNo != null;
        boolean showPickup = drug.pickupDate != null && !drug.pickupDate.isEmpty()
                && !"0000-00-00".equals(drug.pickupDate);
        boolean showETreatmentType = drug.eTreatmentType != null && !"null".equals(drug.eTreatmentType);
        String eTreatmentTypeKey = showETreatmentType ? resolveTreatmentTypeKey(drug.eTreatmentType) : null;
        String rxStatus = (drug.rxStatus != null && !"null".equals(drug.rxStatus)) ? drug.rxStatus : null;
        boolean hasValidDin = drug.regionalIdentifier != null && !drug.regionalIdentifier.isEmpty()
                && !"null".equals(drug.regionalIdentifier) && !"0".equals(drug.regionalIdentifier);

        boolean canReprescribe = hasRxWriteAccess && drug.isLocal && belongs && !drug.voidedOrSuperseded
                && (drug.cdsCurrentness == null || "CURRENT".equals(drug.cdsCurrentness));
        boolean canAddFavorite = canReprescribe && !drug.customNote;
        String suggestedName = Stream.of(drug.customName, drug.brandName, drug.genericName)
                .filter(StringUtils::filled)
                .findFirst()
                .orElse("");

        String externalSearchString = drug.brandName;
        if (externalSearchString == null) {
            externalSearchString = drug.customName;
        }
        if (externalSearchString == null) {
            externalSearchString = drug.genericName;
        }
        if (externalSearchString == null) {
            externalSearchString = drug.prescriptionDetails;
        }

        return new StaticScriptViewModel.StaticDrugRow(
                drug.isArchived,
                drug.providerName,
                startDate,
                drug.endDate,
                drug.durationUnknown,
                writtenDate,
                drug.localDrugId == null ? "" : String.valueOf(drug.localDrugId),
                detailsClickable,
                drug.ownerDemographicNo == null ? "" : String.valueOf(drug.ownerDemographicNo),
                showOwnerLink,
                drug.prescriptionDetails,
                drug.cdsCurrentness,
                drug.cdsNonAuthoritative == null ? "Unknown" : drug.cdsNonAuthoritative.toString(),
                drug.cdsSubstitutionNotAllowed == null ? "Unknown" : drug.cdsSubstitutionNotAllowed.toString(),
                !Boolean.FALSE.equals(drug.cdsProjectionIncomplete),
                drug.nonAuthoritative,
                showPickup,
                drug.pickupDate,
                drug.pickupTime == null ? "" : drug.pickupTime,
                eTreatmentTypeKey,
                showETreatmentType,
                rxStatus,
                drug.customName == null,
                drug.genericName,
                drug.regionalIdentifier,
                hasValidDin,
                canReprescribe,
                canAddFavorite,
                suggestedName,
                hasRxWriteAccess && !drug.isLocal,
                externalSearchString);
    }

    private static String resolveTreatmentTypeKey(String code) {
        return switch (code) {
            case "CHRON" -> "WriteScript.msgETreatment.Continuous";
            case "ACU" -> "WriteScript.msgETreatment.Acute";
            case "ONET" -> "WriteScript.msgETreatment.OneTime";
            case "PRNL" -> "WriteScript.msgETreatment.LongTermPRN";
            case "PRNS" -> "WriteScript.msgETreatment.ShortTermPRN";
            default -> null;
        };
    }
}
