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

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.DrugReasonDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.DrugReason;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.managers.CodingSystemManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.MedicationTimeline;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.data.UniqueMedicationList;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Assembles {@link MedicationListViewModel} for {@code /rx/ViewListDrugs} and
 * {@code /carlosrx/ViewListDrugs}.
 *
 * @since 2027-01-01
 */
@Service
public class MedicationListViewModelAssembler {

    private static final long THIRTY_DAYS_MILLIS = 1000L * 60L * 60L * 24L * 30L;

    private final SecurityInfoManager securityInfoManager;
    private final DrugDao drugDao;
    private final DrugReasonDao drugReasonDao;
    private final PartialDateDao partialDateDao;
    private final CodingSystemManager codingSystemManager;

    /**
     * Creates a new assembler with constructor-injected dependencies.
     *
     * @param securityInfoManager SecurityInfoManager for patient-scoped {@code _rx} checks
     * @param drugDao DrugDao for resolving local ownership of reprint-history scripts
     * @param drugReasonDao DrugReasonDao for active medication reasons
     * @param partialDateDao PartialDateDao for partial start-date precision
     * @param codingSystemManager CodingSystemManager for coded reason descriptions
     */
    public MedicationListViewModelAssembler(SecurityInfoManager securityInfoManager, DrugDao drugDao,
            DrugReasonDao drugReasonDao, PartialDateDao partialDateDao, CodingSystemManager codingSystemManager) {
        this.securityInfoManager = securityInfoManager;
        this.drugDao = drugDao;
        this.drugReasonDao = drugReasonDao;
        this.partialDateDao = partialDateDao;
        this.codingSystemManager = codingSystemManager;
    }

    /**
     * Builds the medication list or reprint-history view model for the authorized patient.
     *
     * @param user LoggedInInfo authenticated user
     * @param request HttpServletRequest containing filter and heading parameters
     * @param carlosRx boolean true for the CARLOS Rx workspace
     * @return DrugProfileOutcome&lt;MedicationListViewModel&gt; ready model, redirect, or HTTP error
     */
    public DrugProfileOutcome<MedicationListViewModel> assemble(LoggedInInfo user, HttpServletRequest request,
            boolean carlosRx) {
        String errorTarget = carlosRx ? "/carlosrx/error.html" : "/rx/error.html";
        RxSessionBean bean = RxSessionBeanResolver.resolve(request);
        if (bean == null || !bean.isValid() || user == null
                || !securityInfoManager.hasPrivilege(user, "_rx", SecurityInfoManager.READ, bean.getDemographicNo())
                || !securityInfoManager.isAllowedAccessToPatientRecord(user, bean.getDemographicNo())) {
            return new DrugProfileOutcome.Redirect<>(errorTarget);
        }
        RxPatientData.Patient patient = RxSessionBeanResolver.resolvePatient(request);
        if (patient == null) {
            return new DrugProfileOutcome.Redirect<>(errorTarget);
        }

        String demoNo = patient.getDemographicNo() > 0 ? String.valueOf(patient.getDemographicNo()) : null;
        boolean hasRxWriteAccess = OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                securityInfoManager, user, "_rx", null, SecurityInfoManager.WRITE, demoNo);
        boolean hasRxUpdateAccess = OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                securityInfoManager, user, "_rx", null, SecurityInfoManager.UPDATE, demoNo);

        if (carlosRx && "true".equals(request.getParameter("history"))) {
            if (!hasRxWriteAccess) {
                return new DrugProfileOutcome.Error<>(403);
            }
            return new DrugProfileOutcome.Ready<>(assembleHistory(user, patient, demoNo));
        }

        boolean showAll = "all".equals(request.getParameter("show"));
        String heading = request.getParameter("heading");
        String headingKey = carlosRx ? resolveHeadingKey(heading) : null;
        boolean hideDelete = "true".equals(CarlosProperties.getInstance().getProperty("rx.delete_drug.hide", "false"));
        boolean showDeleteColumn = hasRxWriteAccess && hasRxUpdateAccess && !hideDelete;

        List<Drug> prescriptDrugs = RxPatientData.getMedicationProfile(
                user, patient.getDemographicNo(), showAll, request.getParameter("status"),
                request.getParameter("longTermOnly"), request.getParameter("drugLocation"));
        List<String> reRxDrugList = bean.getReRxDrugIdList();
        long now = System.currentTimeMillis();
        String headingToken = sanitizeIdPart(heading);

        List<MedicationListViewModel.DrugRow> rows = new ArrayList<>(prescriptDrugs.size());
        for (int index = 0; index < prescriptDrugs.size(); index++) {
            Drug drug = prescriptDrugs.get(index);
            Drug prev = index > 0 ? prescriptDrugs.get(index - 1) : null;
            Drug next = index + 1 < prescriptDrugs.size() ? prescriptDrugs.get(index + 1) : null;
            rows.add(buildRow(drug, prev, next, index, headingToken, patient.getDemographicNo(),
                    hasRxWriteAccess, hasRxUpdateAccess, reRxDrugList, now, carlosRx));
        }

        Locale locale = LocaleUtils.resolveBundleLocale(request);
        String workspacePrefix = carlosRx ? "/carlosrx" : "/rx";
        MedicationListViewModel.ScriptSettings settings = new MedicationListViewModel.ScriptSettings(
                request.getContextPath() + workspacePrefix + "/hideCpp",
                LocaleUtils.getMessage(locale, "SearchDrug.msgHideCPPSaveFailed"),
                carlosRx ? LocaleUtils.getMessage(locale, "carlosrx.hideCppStaged") : "");

        MedicationListViewModel model = new MedicationListViewModel(
                false,
                List.of(),
                String.valueOf(bean.getDemographicNo()),
                heading,
                headingKey,
                hasRxWriteAccess,
                hasRxUpdateAccess,
                showDeleteColumn,
                rows.isEmpty(),
                rows,
                settings);
        return new DrugProfileOutcome.Ready<>(model);
    }

    private MedicationListViewModel assembleHistory(LoggedInInfo user, RxPatientData.Patient patient, String demoNo) {
        RxPrescriptionData.Prescription[] prescribedDrugs = patient.getPrescribedDrugScripts(user);
        List<Integer> historyIds = Arrays.stream(prescribedDrugs)
                .map(RxPrescriptionData.Prescription::getDrugId).toList();
        Set<Integer> localIds = new HashSet<>();
        for (Drug local : drugDao.findSelectedForPatient(patient.getDemographicNo(), historyIds)) {
            localIds.add(local.getId());
        }

        List<MedicationListViewModel.ReprintGroup> groups = new ArrayList<>();
        String currentScriptNo = "";
        java.util.Date groupEnteredDate = null;
        String groupScriptNo = null;
        int groupNumPrints = 0;
        boolean groupLocal = false;
        List<MedicationListViewModel.ReprintItem> groupItems = null;

        for (RxPrescriptionData.Prescription drug : prescribedDrugs) {
            boolean localScript = localIds.contains(drug.getDrugId());
            String scriptNo = drug.getScript_no();
            if (scriptNo == null || !currentScriptNo.equals(scriptNo)) {
                if (groupItems != null) {
                    groups.add(new MedicationListViewModel.ReprintGroup(
                            groupEnteredDate, groupScriptNo, groupNumPrints, groupLocal, groupItems));
                }
                groupEnteredDate = drug.getScriptEnteredDate();
                groupScriptNo = scriptNo;
                groupNumPrints = drug.getNumPrints();
                groupLocal = localScript;
                groupItems = new ArrayList<>();
            }
            groupItems.add(new MedicationListViewModel.ReprintItem(scriptNo, drug.getRxDisplay(), localScript));
            currentScriptNo = scriptNo == null ? "" : scriptNo;
        }
        if (groupItems != null) {
            groups.add(new MedicationListViewModel.ReprintGroup(
                    groupEnteredDate, groupScriptNo, groupNumPrints, groupLocal, groupItems));
        }

        return new MedicationListViewModel(
                true, groups, demoNo, null, null, true, false, false, groups.isEmpty(), List.of(), null);
    }

    private MedicationListViewModel.DrugRow buildRow(Drug prescriptDrug, Drug previous, Drug next, int index,
            String headingToken, int patientDemoNo, boolean hasRxWriteAccess, boolean hasRxUpdateAccess,
            List<String> reRxDrugList, long now, boolean carlosRx) {
        boolean localRow = Integer.valueOf(patientDemoNo).equals(prescriptDrug.getDemographicId());
        boolean canWriteRow = localRow && hasRxWriteAccess;
        boolean canUpdateRow = localRow && hasRxUpdateAccess;
        boolean canRetireRow = canWriteRow && canUpdateRow && !prescriptDrug.isArchived();
        boolean active = UniqueMedicationList.isActive(prescriptDrug);
        Integer prescriptIdInt = prescriptDrug.getId();

        String precision = partialDateDao.getFormat(PartialDate.DRUGS, prescriptIdInt, PartialDate.DRUGS_STARTDATE);
        boolean partial = UniqueMedicationList.partialDate(precision);
        boolean startDateUnknown = UniqueMedicationList.recordedStart(prescriptDrug, partial) == null;
        boolean showExpiry = UniqueMedicationList.recordedEnd(prescriptDrug, partial) != null
                && !prescriptDrug.isArchived() && !UniqueMedicationList.uncertainDuration(prescriptDrug);
        String styleClasses = buildStyleClasses(prescriptDrug, active, showExpiry, now, THIRTY_DAYS_MILLIS);
        boolean noteRow = Boolean.TRUE.equals(prescriptDrug.isCustomNote());
        String importedStatus = prescriptDrug.getCdsCurrentness();
        String statusKey = UniqueMedicationList.statusKey(prescriptDrug, partial, noteRow);

        String startDate = "";
        if (!startDateUnknown) {
            startDate = carlosRx
                    ? partialDateDao.getDatePartial(prescriptDrug.getRxDate(), precision)
                    : partialDateDao.getDatePartial(UtilDateUtilities.DateToString(prescriptDrug.getRxDate()), precision);
        }

        String outline = RxPrescriptionData.getFullOutLine(UniqueMedicationList.displayText(prescriptDrug));
        int firstLine = outline.indexOf(';');
        String headline = firstLine < 0 ? outline : outline.substring(0, firstLine);
        String instructions = firstLine < 0 ? "" : outline.substring(firstLine);
        String comment = prescriptDrug.getComment();
        boolean hasComment = comment != null && !comment.isBlank();

        boolean reRxDisabled = (importedStatus != null && !"CURRENT".equals(importedStatus))
                || MedicationTimeline.isVoidedOrSuperseded(prescriptDrug);
        boolean reRxChecked = reRxDrugList != null && reRxDrugList.contains(String.valueOf(prescriptIdInt));

        List<DrugReason> drugReasons = drugReasonDao.getReasonsForDrugID(prescriptIdInt, true);
        String reasonTitle = displayDrugReason(drugReasons, true);
        String rawReason = displayDrugReason(drugReasons, false);
        String reasonText = carlosRx
                ? rawReason
                : StringUtils.maxLenString(rawReason, 4, 3, StringUtils.ELLIPSIS);

        Boolean pastMed = prescriptDrug.getPastMed();
        String pastMedState = pastMed == null ? "unknown" : (pastMed ? "yes" : "no");
        String outsideProviderName = prescriptDrug.getOutsideProviderName();
        boolean hasOutsideProviderName = outsideProviderName != null && !outsideProviderName.isBlank();

        Integer moveDownNeighborId = canUpdateRow && next != null
                && RxPatientData.canSwapPositions(patientDemoNo, prescriptDrug, next) ? next.getId() : null;
        Integer moveUpNeighborId = canUpdateRow && previous != null
                && RxPatientData.canSwapPositions(patientDemoNo, prescriptDrug, previous) ? previous.getId() : null;

        String switchId = "drugMaintenanceSwitch_" + prescriptIdInt + "_" + headingToken + index;
        String ownerDemoNo = prescriptDrug.getDemographicId() == null
                ? "" : String.valueOf(prescriptDrug.getDemographicId());

        return new MedicationListViewModel.DrugRow(
                prescriptIdInt,
                ownerDemoNo,
                localRow,
                localRow && !noteRow,
                canWriteRow,
                canUpdateRow,
                canRetireRow,
                prescriptDrug.isArchived(),
                prescriptDrug.isDiscontinued(),
                prescriptDrug.getArchivedReason(),
                prescriptDrug.isLongTerm(),
                prescriptDrug.getHideFromCpp(),
                Objects.toString(prescriptDrug.getRowVersion(), ""),
                importedStatus != null,
                statusKey,
                styleClasses,
                RxUtil.DateToString(prescriptDrug.getCreateDate()),
                startDateUnknown,
                startDate,
                showExpiry,
                showExpiry ? prescriptDrug.daysToExpire() : 0L,
                switchId,
                prescriptDrug.getRegionalIdentifier(),
                prescriptDrug.getCustomName(),
                prescriptDrug.getBrandName(),
                prescriptDrug.getAtc(),
                comment,
                hasComment,
                outline.replace(";", " "),
                headline,
                instructions,
                reRxDisabled,
                reRxChecked,
                reasonTitle,
                reasonText,
                drugReasons != null && !drugReasons.isEmpty(),
                pastMedState,
                hasOutsideProviderName,
                RxPatientData.hasOutsideProvider(prescriptDrug),
                outsideProviderName,
                moveDownNeighborId,
                moveUpNeighborId);
    }

    private static String resolveHeadingKey(String heading) {
        if (heading == null) {
            return null;
        }
        return switch (heading) {
            case "Long Term Meds" -> "carlosrx.profile.longTerm";
            case "Acute" -> "carlosrx.profile.acute";
            case "Inactive" -> "carlosrx.profile.inactive";
            case "External" -> "carlosrx.profile.external";
            default -> null;
        };
    }

    private static String sanitizeIdPart(String heading) {
        if (heading == null || heading.isBlank()) {
            return "main";
        }
        return heading.replaceAll("[^A-Za-z0-9]", "");
    }

    private static String buildStyleClasses(Drug drug, boolean active, boolean showExpiry,
            long referenceTime, long durationToSoon) {
        StringBuilder sb = new StringBuilder();
        if (active) {
            if (!drug.isLongTerm() && showExpiry && drug.getEndDate().getTime() - referenceTime <= durationToSoon) {
                sb.append("expireInReference ");
            }
            sb.append("currentDrug ");
        } else if (drug.isArchived()) {
            sb.append("archivedDrug ");
        } else if (showExpiry && drug.isExpired()) {
            sb.append("expiredDrug ");
        }
        if (drug.isLongTerm()) {
            sb.append("longTermMed ");
        }
        if (drug.isDiscontinued()) {
            sb.append("discontinued ");
        }
        if (drug.isDeleted()) {
            sb.append("deleted ");
        }
        if (RxPatientData.hasOutsideProvider(drug)) {
            sb.append("external ");
        }
        return sb.toString().strip();
    }

    private String displayDrugReason(List<DrugReason> drugReasons, boolean title) {
        StringBuilder sb = new StringBuilder();
        boolean multiLoop = false;
        if (drugReasons != null) {
            for (DrugReason drugReason : drugReasons) {
                if (multiLoop) {
                    sb.append(", ");
                }
                String codeDescr = null;
                if (drugReason.getCodingSystem() != null && !drugReason.getCodingSystem().isEmpty()) {
                    codeDescr = codingSystemManager.getCodeDescription(
                            drugReason.getCodingSystem(), drugReason.getCode());
                }
                sb.append(codeDescr != null ? codeDescr : drugReason.getCode());
                multiLoop = true;
            }
        }
        if (sb.length() == 0) {
            return title ? "No diseases are associated with this medication" : "+";
        }
        return sb.toString();
    }
}
