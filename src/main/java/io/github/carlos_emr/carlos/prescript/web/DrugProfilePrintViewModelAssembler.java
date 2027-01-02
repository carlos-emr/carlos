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

import io.github.carlos_emr.carlos.carlosrx.CarlosRxAllergyWrite;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.commn.ISO36612;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.MedicationTimeline;
import io.github.carlos_emr.carlos.prescript.data.RxMedicationReview;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.data.UniqueMedicationList;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Service;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.StringJoiner;
import java.util.function.IntFunction;

/**
 * Assembles {@link DrugProfilePrintViewModel} for {@code /rx/ViewPrintDrugProfile2} and
 * {@code /carlosrx/ViewPrintDrugProfile2}.
 *
 * @since 2027-01-01
 */
@Service
public class DrugProfilePrintViewModelAssembler {

    private final SecurityInfoManager securityInfoManager;
    private final DrugDao drugDao;
    private final PartialDateDao partialDateDao;

    /**
     * Creates a new assembler with constructor-injected dependencies.
     *
     * @param securityInfoManager SecurityInfoManager for patient-scoped {@code _rx} and {@code _allergy} checks
     * @param drugDao DrugDao for loading prescription history
     * @param partialDateDao PartialDateDao for partial start-date formatting
     */
    public DrugProfilePrintViewModelAssembler(SecurityInfoManager securityInfoManager, DrugDao drugDao,
            PartialDateDao partialDateDao) {
        this.securityInfoManager = securityInfoManager;
        this.drugDao = drugDao;
        this.partialDateDao = partialDateDao;
    }

    /**
     * Builds the printable drug profile view model for the authorized patient.
     *
     * @param user LoggedInInfo authenticated user
     * @param request HttpServletRequest containing optional {@code show} and {@code ids} filters
     * @param carlosRx boolean true for the CARLOS Rx workspace
     * @return DrugProfileOutcome&lt;DrugProfilePrintViewModel&gt; ready model, redirect, or HTTP error
     */
    public DrugProfileOutcome<DrugProfilePrintViewModel> assemble(LoggedInInfo user, HttpServletRequest request,
            boolean carlosRx) {
        String errorTarget = carlosRx ? "/carlosrx/error.html" : "/rx/error.html";
        RxSessionBean bean = RxSessionBeanResolver.resolve(request);
        if (bean == null || !bean.isValid() || user == null
                || !RxRequestedPatientAccess.mayAccessPatient(
                        securityInfoManager, user, bean.getDemographicNo(), "_rx", SecurityInfoManager.READ)) {
            return new DrugProfileOutcome.Redirect<>(errorTarget);
        }
        RxPatientData.Patient patient = RxSessionBeanResolver.resolvePatient(request, bean.getDemographicNo());
        if (patient == null || (carlosRx && patient.getDemographicNo() != bean.getDemographicNo())) {
            return new DrugProfileOutcome.Redirect<>(errorTarget);
        }

        String rawIds = request.getParameter("ids");
        Set<Integer> idFilter = new HashSet<>();
        boolean hasIdFilter = rawIds != null;
        if (hasIdFilter) {
            try {
                for (String token : rawIds.split(",", carlosRx ? -1 : 0)) {
                    idFilter.add(Integer.valueOf(token));
                }
            } catch (NumberFormatException ignored) {
                return new DrugProfileOutcome.Error<>(400);
            }
        }

        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");
        HttpSession session = request.getSession(false);
        String userFirstName = session == null ? "" : Objects.toString(session.getAttribute("userfirstname"), "");
        String userLastName = session == null ? "" : Objects.toString(session.getAttribute("userlastname"), "");
        String show = request.getParameter("show");
        boolean showAll = carlosRx
                ? ("all".equals(show) || (show == null && !idFilter.isEmpty()))
                : "all".equals(show);

        boolean omittedSelection;
        List<DrugProfilePrintViewModel.PrintDrugRow> rows;
        String allergySummary = "";

        if (carlosRx) {
            if (RxRequestedPatientAccess.mayAccessPatient(
                    securityInfoManager, user, bean.getDemographicNo(), "_allergy", SecurityInfoManager.READ)) {
                StringJoiner joiner = new StringJoiner("; ");
                for (Allergy allergy : CarlosRxAllergyWrite.summary(
                        user, bean.getDemographicNo(), patient.getActiveAllergies())) {
                    String reaction = allergy.getReaction();
                    joiner.add(allergy.getDescription()
                            + (reaction == null || reaction.isBlank() ? "" : " (" + reaction + ")"));
                }
                allergySummary = joiner.toString();
            }
            IntFunction<List<Drug>> lookup = chart ->
                    drugDao.findByDemographicIdOrderByDate(chart, showAll ? null : Boolean.FALSE);
            List<Drug> drugs = RxMedicationReview.complete(
                    user, bean.getDemographicNo(), lookup.apply(bean.getDemographicNo()), lookup);
            omittedSelection = false;
            rows = new ArrayList<>();
            for (Drug drug : drugs) {
                if (!idFilter.isEmpty() && !idFilter.contains(drug.getId())) {
                    continue;
                }
                if (MedicationTimeline.isVoidedOrSuperseded(drug)) {
                    omittedSelection = !idFilter.isEmpty();
                    continue;
                }
                String precision = partialDateDao.getFormat(PartialDate.DRUGS, drug.getId(), PartialDate.DRUGS_STARTDATE);
                boolean partial = UniqueMedicationList.partialDate(precision);
                boolean unknownStart = UniqueMedicationList.recordedStart(drug, partial) == null;
                boolean active = UniqueMedicationList.isActive(drug);
                Date statusDate = UniqueMedicationList.profileStatusDate(drug, partial);
                String statusKind = resolveCarlosRxStatusKind(drug, partial, unknownStart, active, statusDate);
                String dateText = unknownStart ? "" : partialDateDao.getDatePartial(drug.getRxDate(), precision);
                boolean linkable = Integer.valueOf(bean.getDemographicNo()).equals(drug.getDemographicId())
                        && !Boolean.TRUE.equals(drug.isCustomNote());
                String outline = Drug.getFullOutLine(UniqueMedicationList.displayText(drug)).replace(";", " ");
                rows.add(new DrugProfilePrintViewModel.PrintDrugRow(
                        drug.getDemographicId() == null ? "" : String.valueOf(drug.getDemographicId()),
                        drug.getRegionalIdentifier(),
                        drug.getCustomName(),
                        drug.getBrandName(),
                        dateText,
                        unknownStart,
                        outline,
                        linkable,
                        drug.isLongTerm(),
                        statusKind,
                        statusDate == null ? "" : dateFormat.format(statusDate)));
            }
        } else {
            IntFunction<List<Drug>> lookup = chart -> showAll
                    ? drugDao.getPrescriptions(Integer.toString(chart), true)
                    : drugDao.findByDemographicIdOrderByPosition(chart, false);
            List<Drug> drugs = RxMedicationReview.complete(
                    user, bean.getDemographicNo(), lookup.apply(bean.getDemographicNo()), lookup);
            omittedSelection = false;
            List<Drug> validOrders = new ArrayList<>();
            for (Drug order : drugs) {
                if (MedicationTimeline.isVoidedOrSuperseded(order)) {
                    if (hasIdFilter && idFilter.contains(order.getId())) {
                        omittedSelection = true;
                    }
                } else {
                    validOrders.add(order);
                }
            }
            List<Drug> displayed = showAll ? validOrders : UniqueMedicationList.legacyProfile(validOrders);
            rows = new ArrayList<>();
            for (Drug drug : displayed) {
                if (hasIdFilter && !idFilter.contains(drug.getId())) {
                    continue;
                }
                rows.add(new DrugProfilePrintViewModel.PrintDrugRow(
                        drug.getDemographicId() == null ? "" : String.valueOf(drug.getDemographicId()),
                        drug.getRegionalIdentifier(),
                        drug.getCustomName(),
                        drug.getBrandName(),
                        drug.getRxDate() == null ? "" : drug.getRxDate().toString(),
                        false,
                        drug.getFullOutLine().replaceAll(";", " "),
                        true,
                        drug.isLongTerm(),
                        "",
                        ""));
            }
        }

        Date dob = patient.getDOB();
        DrugProfilePrintViewModel model = new DrugProfilePrintViewModel(
                String.valueOf(patient.getDemographicNo()),
                Objects.toString(ChartProgramContext.token(request), ""),
                dateFormat.format(new Date()),
                patient.getSurname(),
                patient.getFirstName(),
                patient.getAddress(),
                patient.getCity(),
                ISO36612.forAddress(patient.getProvince()),
                patient.getPostal(),
                dob != null,
                dob == null ? "" : dateFormat.format(dob),
                patient.getAge(),
                patient.getSex(),
                patient.getHin(),
                userFirstName,
                userLastName,
                showAll,
                !idFilter.isEmpty(),
                rawIds,
                allergySummary,
                omittedSelection,
                rows.isEmpty(),
                rows);
        return new DrugProfileOutcome.Ready<>(model);
    }

    private static String resolveCarlosRxStatusKind(Drug drug, boolean partial, boolean unknownStart,
            boolean active, Date statusDate) {
        String importedStatus = drug.getCdsCurrentness();
        if (drug.isArchived()) {
            return "ARCHIVED";
        }
        if ("SUSPENDED".equals(importedStatus)) {
            return "SUSPENDED";
        }
        if ("NEW".equals(importedStatus)) {
            return "NEW";
        }
        if ("CURRENT".equals(importedStatus)) {
            return "CURRENT";
        }
        if ("HISTORICAL".equals(importedStatus)) {
            return "HISTORICAL";
        }
        if (importedStatus != null) {
            return "UNKNOWN";
        }
        if (Boolean.TRUE.equals(drug.isCustomNote())) {
            return "DASH";
        }
        if (UniqueMedicationList.uncertainStatus(drug, partial)) {
            return "UNKNOWN";
        }
        if (!active) {
            return statusDate != null ? "INACTIVE_END_DATE" : "INACTIVE";
        }
        if (drug.isLongTerm()) {
            return statusDate != null ? "CURRENT_END_DATE" : "CURRENT";
        }
        if (statusDate == null && (unknownStart || partial)) {
            return "DASH";
        }
        if (statusDate == null) {
            return "NO_DATE";
        }
        return "UNTIL";
    }
}
