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
package io.github.carlos_emr.carlos.prescript.web;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.carlosrx.CarlosRxAllergyStatus;
import io.github.carlos_emr.carlos.carlosrx.CarlosRxAllergyWrite;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.AllergyAtcClass;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.service.AllergenSearchService;
import io.github.carlos_emr.carlos.util.DateUtils;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.utility.WebUtils;

/**
 * Assembles immutable view models for the allergy list, allergen search, and reaction entry pages
 * in both {@code rx} and {@code carlosrx}.
 *
 * @since 2027-01-01
 */
@Service
public class RxAllergyPageViewModelAssembler {

    private static final List<String> CLASSIC_TAB_ORDER = List.of("Active", "All", "Inactive");
    private static final List<String> CARLOS_RX_TAB_ORDER = List.of("Active", "Inactive", "All");
    private static final List<String> CATEGORY_ORDER = List.of("8", "10", "13", "11", "12", "14");
    private static final Map<String, String> CATEGORY_LABELS = Map.of(
            "8", "ATC Class",
            "10", "AHFS Class",
            "13", "Brand Name",
            "11", "Generic Name",
            "12", "Compound",
            "14", "Ingredient");

    private final SecurityInfoManager securityInfoManager;
    private final PartialDateDao partialDateDao;

    /**
     * Creates a new assembler with constructor-injected dependencies.
     *
     * @param securityInfoManager SecurityInfoManager for allergy write and status-change rights
     * @param partialDateDao PartialDateDao for partial entry and start dates
     */
    public RxAllergyPageViewModelAssembler(SecurityInfoManager securityInfoManager, PartialDateDao partialDateDao) {
        this.securityInfoManager = securityInfoManager;
        this.partialDateDao = partialDateDao;
    }

    /**
     * Builds the allergy list view model for {@code ShowAllergies2.jsp} and {@code allergyRecords.jspf}.
     *
     * @param user LoggedInInfo authenticated user
     * @param patient RxPatientData.Patient authorized patient
     * @param request HttpServletRequest current request
     * @param carlosRx boolean {@code true} for the {@code carlosrx} workspace
     * @return RxAllergyListViewModel ready for JSTL rendering
     */
    public RxAllergyListViewModel assembleList(LoggedInInfo user, RxPatientData.Patient patient,
            HttpServletRequest request, boolean carlosRx) {
        int demographicNo = patient.getDemographicNo();
        String demoNo = String.valueOf(demographicNo);
        String contextPath = Objects.toString(request.getContextPath(), "");
        String basePath = carlosRx ? "/carlosrx" : "/rx";
        String requestedView = request.getParameter("view");
        String view = "All".equals(requestedView) || "Inactive".equals(requestedView) ? requestedView : "Active";

        Allergy[] rawAllergies = patient.getAllergies(user);
        Allergy[] visible = rawAllergies == null ? new Allergy[0] : rawAllergies;
        Allergy[] records = CarlosRxAllergyWrite.history(user, demographicNo, visible);
        CarlosRxAllergyStatus status = CarlosRxAllergyStatus.from(records);

        boolean canAddAllergy = user != null
                && securityInfoManager.hasPrivilege(user, "_rx", "w", null)
                && securityInfoManager.hasPrivilege(user, "_allergy", "w", null)
                && securityInfoManager.hasPrivilege(user, "_allergy", "w", demographicNo);
        boolean canChangeAllergyStatus = user != null
                && securityInfoManager.hasPrivilege(user, "_allergy", SecurityInfoManager.UPDATE, demographicNo)
                && (OscarRoleObjectPrivilege.rowsAppliedToCaller(OscarRoleObjectPrivilege.getPrivilegeRows("_allergies"),
                        OscarRoleObjectPrivilege.resolveCallerTokens(securityInfoManager, user)).isEmpty()
                    || securityInfoManager.hasPrivilege(user, "_allergies", SecurityInfoManager.DELETE, null));

        int activeCount = 0;
        for (Allergy entry : records) {
            if (!entry.getArchived()) {
                activeCount++;
            }
        }
        int inactiveCount = records.length - activeCount;

        List<String> tabOrder = carlosRx ? CARLOS_RX_TAB_ORDER : CLASSIC_TAB_ORDER;
        List<RxAllergyListViewModel.Tab> tabs = new ArrayList<>(tabOrder.size());
        for (String name : tabOrder) {
            int count = "Active".equals(name) ? activeCount : "Inactive".equals(name) ? inactiveCount : records.length;
            tabs.add(new RxAllergyListViewModel.Tab(name, count, view.equals(name)));
        }

        Locale locale = request.getLocale();
        List<RxAllergyListViewModel.AllergyEntry> entries = new ArrayList<>();
        for (Allergy allergy : records) {
            boolean archived = allergy.getArchived();
            if ((archived && "Active".equals(view)) || (!archived && "Inactive".equals(view))) {
                continue;
            }
            entries.add(toEntry(allergy, demographicNo, demoNo, contextPath, basePath, status, locale));
        }

        HttpSession session = request.getSession(false);
        List<String> errorMessages = session == null ? List.of() : safeList(WebUtils.popErrorMessages(session));
        List<String> infoMessages = session == null ? List.of() : safeList(WebUtils.popInfoMessages(session));

        boolean hasDrugAllergy = status.hasDrugAllergy();
        int nkdaId = hasDrugAllergy ? 0 : status.nkdaId();

        RxAllergyListViewModel.Settings settings = new RxAllergyListViewModel.Settings(
                contextPath,
                contextPath + basePath + "/addReaction",
                AllergyAtcClass.Shortcut.PENICILLINS.allergen(),
                AllergyAtcClass.Shortcut.PENICILLINS.atcClass(),
                AllergyAtcClass.Shortcut.SULFONAMIDES.allergen(),
                AllergyAtcClass.Shortcut.SULFONAMIDES.atcClass(),
                "name=No Known Drug Allergies",
                contextPath + "/images/collapser.png",
                contextPath + "/images/expander.png",
                !carlosRx,
                carlosRx,
                carlosRx);

        return new RxAllergyListViewModel(
                demoNo,
                demographicNo,
                patient.getSurname(),
                patient.getFirstName(),
                patient.getSex(),
                String.valueOf(patient.getAge()),
                view,
                tabs,
                canAddAllergy,
                canChangeAllergyStatus,
                status.canRecordNkda(null),
                nkdaId,
                hasDrugAllergy,
                "true".equals(request.getParameter("identifiersUnresolved")),
                Objects.toString(ChartProgramContext.token(request), ""),
                errorMessages,
                infoMessages,
                entries,
                settings);
    }

    /**
     * Builds the allergen search view model for {@code ChooseAllergy2.jsp}.
     *
     * @param user LoggedInInfo authenticated user
     * @param demographicNo int authorized patient demographic number
     * @param found AllergenSearchService.Allergens search results, or {@code null} when unavailable
     * @param flatResults boolean {@code true} for flat alphabetical output
     * @param request HttpServletRequest current request
     * @param carlosRx boolean {@code true} for the {@code carlosrx} workspace
     * @return RxAllergySearchViewModel ready for JSTL rendering
     */
    public RxAllergySearchViewModel assembleSearch(LoggedInInfo user, int demographicNo,
            AllergenSearchService.Allergens found, boolean flatResults, HttpServletRequest request, boolean carlosRx) {
        String demoNo = String.valueOf(demographicNo);
        String contextPath = Objects.toString(request.getContextPath(), "");
        String basePath = carlosRx ? "/carlosrx" : "/rx";
        String listRoute = carlosRx ? "/carlosrx/allergies" : "/rx/showAllergy";
        String backUrl = contextPath + listRoute + "?demographicNo=" + demoNo;
        String addReactionUrl = contextPath + basePath + "/addReaction";
        String searchUrl = contextPath + basePath + "/searchAllergy";

        boolean nkdaDisabled = false;
        if (carlosRx) {
            RxPatientData.Patient patient = RxPatientData.getPatient(user, demographicNo);
            Allergy[] active = patient == null || patient.getActiveAllergies() == null
                    ? new Allergy[0] : patient.getActiveAllergies();
            CarlosRxAllergyWrite.Sidebar sidebar = CarlosRxAllergyWrite.forSidebar(user, demographicNo, active);
            nkdaDisabled = !(sidebar.complete() && CarlosRxAllergyStatus.from(sidebar.entries()).canRecordNkda(null));
        }

        boolean searchUnavailable = found == null;
        boolean emptyResults = found != null && (found.byCategory() == null || found.byCategory().isEmpty());
        boolean classesIncomplete = found != null && found.classes() != null && !found.classes().complete();

        List<RxAllergySearchViewModel.AllergyChoice> flatChoices = new ArrayList<>();
        List<RxAllergySearchViewModel.CategoryGroup> categoryGroups = new ArrayList<>();
        if (found != null && !emptyResults) {
            Map<String, List<AllergenSearchService.DrugClass>> byBrand = found.classes() == null
                    ? Map.of() : found.classes().byBrand();
            if (flatResults && found.byName() != null) {
                for (Allergy entry : found.byName().values()) {
                    flatChoices.add(toChoice(entry, byBrand));
                }
            } else if (!flatResults && found.byCategory() != null) {
                for (String typeCode : CATEGORY_ORDER) {
                    List<Allergy> entries = found.byCategory().get(typeCode);
                    if (entries == null || entries.isEmpty()) {
                        continue;
                    }
                    List<RxAllergySearchViewModel.AllergyChoice> choices = new ArrayList<>(entries.size());
                    for (Allergy entry : entries) {
                        choices.add(toChoice(entry, byBrand));
                    }
                    boolean expanded = !"11".equals(typeCode) && !"12".equals(typeCode);
                    categoryGroups.add(new RxAllergySearchViewModel.CategoryGroup(
                            typeCode,
                            CATEGORY_LABELS.getOrDefault(typeCode, "Ingredient"),
                            expanded,
                            expanded,
                            choices));
                }
            }
        }

        RxAllergySearchViewModel.Settings settings = new RxAllergySearchViewModel.Settings(
                addReactionUrl,
                backUrl,
                AllergyAtcClass.Shortcut.PENICILLINS.allergen(),
                AllergyAtcClass.Shortcut.PENICILLINS.atcClass(),
                AllergyAtcClass.Shortcut.SULFONAMIDES.allergen(),
                AllergyAtcClass.Shortcut.SULFONAMIDES.atcClass(),
                carlosRx ? "No Known Drug Allergies" : "NKDA",
                contextPath + "/images/collapser.png",
                contextPath + "/images/expander.png");

        return new RxAllergySearchViewModel(
                demoNo,
                Objects.toString(ChartProgramContext.token(request), ""),
                searchUnavailable,
                emptyResults,
                classesIncomplete,
                flatResults,
                nkdaDisabled,
                flatChoices,
                categoryGroups,
                backUrl,
                addReactionUrl,
                searchUrl,
                settings);
    }

    /**
     * Builds the reaction form view model for {@code AddReaction2.jsp}.
     *
     * @param user LoggedInInfo authenticated user
     * @param patient RxPatientData.Patient authorized patient
     * @param drugrefId String DrugRef identifier
     * @param type int allergy type code
     * @param name String allergen name
     * @param atcCode String normalized ATC class code, or {@code null}
     * @param allergyToArchive Integer existing allergy id being amended, or {@code null}
     * @param original Allergy existing record being amended, or {@code null}
     * @param request HttpServletRequest current request
     * @param carlosRx boolean {@code true} for the {@code carlosrx} workspace
     * @return RxAddReactionViewModel ready for JSTL rendering
     */
    public RxAddReactionViewModel assembleReaction(LoggedInInfo user, RxPatientData.Patient patient,
            String drugrefId, int type, String name, String atcCode, Integer allergyToArchive, Allergy original,
            HttpServletRequest request, boolean carlosRx) {
        int ownerNo = patient.getDemographicNo();
        String demoNo = String.valueOf(ownerNo);
        String contextPath = Objects.toString(request.getContextPath(), "");
        String basePath = carlosRx ? "/carlosrx" : "/rx";
        String listRoute = carlosRx ? "/carlosrx/allergies" : "/rx/showAllergy";

        String atc = atcCode;
        String reaction = "";
        String startDate = "";
        String ageOfOnset = "";
        String lifeStage = "";
        String severity = "";
        String onsetOfReaction = "";
        Boolean nonDrug = null;

        boolean nkda = type == 0 && CarlosRxAllergyStatus.isNkdaLabel(name);
        boolean editing = allergyToArchive != null;
        if (editing && original != null) {
            nkda = CarlosRxAllergyStatus.isNkda(original);
            reaction = Objects.toString(original.getReaction(), "");
            startDate = Objects.toString(original.getStartDateFormatted(), "");
            ageOfOnset = Objects.toString(original.getAgeOfOnset(), "");
            lifeStage = Objects.toString(original.getLifeStage(), "");
            severity = Objects.toString(original.getSeverityOfReaction(), "");
            onsetOfReaction = Objects.toString(original.getOnsetOfReaction(), "");
            nonDrug = original.isNonDrug();
            if (atc == null) {
                atc = AllergyAtcClass.classCodeOf(original);
            }
        }

        Allergy[] active = patient.getActiveAllergies() == null ? new Allergy[0] : patient.getActiveAllergies();
        CarlosRxAllergyWrite.Sidebar sidebar = CarlosRxAllergyWrite.forSidebar(user, ownerNo, active);
        boolean sidebarComplete = sidebar.complete();
        Allergy[] reviewEntries = sidebar.entries();
        CarlosRxAllergyStatus allergyStatus = CarlosRxAllergyStatus.from(reviewEntries);
        CarlosRxAllergyStatus localStatus = CarlosRxAllergyStatus.from(Arrays.stream(reviewEntries)
                .filter(entry -> entry.getDemographicNo() == ownerNo)
                .toArray(Allergy[]::new));

        List<Integer> linkedNkdaOwnerIds = new ArrayList<>();
        if (sidebarComplete) {
            for (Allergy linked : reviewEntries) {
                if (linked.getDemographicNo() != ownerNo && CarlosRxAllergyStatus.isNkda(linked)) {
                    linkedNkdaOwnerIds.add(linked.getDemographicNo());
                }
            }
        }

        boolean showNonDrugSelect = atc == null
                && (drugrefId == null || drugrefId.isBlank() || "0".equals(drugrefId) || "null".equals(drugrefId));
        boolean keepUnknownOption = editing && nonDrug == null && (type == 0 || type == 8);
        String nonDrugSelection = nonDrug == null ? "" : (nonDrug ? "on" : "off");
        boolean hiddenNonDrugOn = !showNonDrugSelect && Boolean.TRUE.equals(nonDrug);

        return new RxAddReactionViewModel(
                demoNo,
                Objects.toString(ChartProgramContext.token(request), ""),
                contextPath + listRoute + "?demographicNo=" + SafeEncode.forUriComponent(demoNo),
                contextPath + basePath + "/searchDrug?demographicNo=" + SafeEncode.forUriComponent(demoNo),
                contextPath + basePath + "/addAllergy",
                name,
                drugrefId,
                type,
                Objects.toString(allergyToArchive, ""),
                atc,
                editing,
                nkda,
                sidebarComplete,
                localStatus.nkdaId(),
                localStatus.nkdaCount(),
                nkda && !allergyStatus.canRecordNkda(allergyToArchive),
                linkedNkdaOwnerIds,
                UUID.randomUUID().toString(),
                reaction,
                startDate,
                ageOfOnset,
                lifeStage,
                StringUtils.defaultIfBlank(severity, "4"),
                StringUtils.defaultIfBlank(onsetOfReaction, "4"),
                showNonDrugSelect,
                keepUnknownOption,
                nonDrugSelection,
                hiddenNonDrugOn,
                editing ? "Save Changes" : "Add Allergy");
    }

    private RxAllergyListViewModel.AllergyEntry toEntry(Allergy allergy, int demographicNo, String demoNo,
            String contextPath, String basePath, CarlosRxAllergyStatus status, Locale locale) {
        boolean archived = allergy.getArchived();
        String severity = allergy.getSeverityOfReaction();
        // An allergy entered or imported elsewhere can carry no severity, a letter or a number outside 1-5 (#6915).
        int severityNumber = severity != null && severity.matches("[1-5]") ? Integer.parseInt(severity) : 4;

        String din = allergy.getRegionalIdentifier();
        boolean showDinTitle = din != null && !din.trim().isEmpty() && !"null".equalsIgnoreCase(din.trim());
        String statusAction = archived ? "reactivateAllergy" : "inactivateAllergy";
        String entryDate = partialDateDao.getDatePartial(allergy.getEntryDate(), PartialDate.ALLERGIES,
                allergy.getAllergyId(), PartialDate.ALLERGIES_ENTRYDATE);
        String startDate = partialDateDao.getDatePartial(allergy.getStartDate(), PartialDate.ALLERGIES,
                allergy.getAllergyId(), PartialDate.ALLERGIES_STARTDATE);
        String lastUpdate = allergy.getLastUpdateDate() == null
                ? "" : DateUtils.formatDate(allergy.getLastUpdateDate(), locale);
        String modifyParams = "ID=" + SafeEncode.forUriComponent(allergy.getDrugrefId())
                + "&name=" + SafeEncode.forUriComponent(allergy.getDescription())
                + "&type=" + allergy.getTypeCode()
                + "&allergyToArchive=" + allergy.getId();
        String statusParams = "ID=" + allergy.getAllergyId() + "&demographicNo=" + demoNo;
        String articleClass = archived ? "inactive" : "3".equals(severity) ? "severe" : "2".equals(severity) ? "moderate" : "";
        String severityClass = archived ? "rx-sev-inactive" : "rx-sev-" + severityNumber;
        String nonDrugLabel = allergy.isNonDrug() == null ? "Not set" : allergy.isNonDrug() ? "Yes" : "No";

        return new RxAllergyListViewModel.AllergyEntry(
                allergy.getAllergyId(),
                allergy.getDemographicNo(),
                allergy.getDemographicNo() == demographicNo,
                archived,
                archived ? "Inactive" : "Active",
                archived ? "Reactivate" : "Inactivate",
                contextPath + basePath + "/" + statusAction,
                statusParams,
                modifyParams,
                allergy.getTypeCode() == null,
                status.canReactivate(allergy),
                allergy.getDescription(),
                din,
                showDinTitle,
                Objects.toString(entryDate, ""),
                Objects.toString(startDate, ""),
                lastUpdate,
                allergy.getTypeCode() == null ? "" : allergy.getTypeDesc(),
                Integer.valueOf(0).equals(allergy.getTypeCode()) && allergy.isNonDrug() == null,
                Boolean.TRUE.equals(allergy.isNonDrug()),
                nonDrugLabel,
                allergy.getSeverityOfReactionDesc(),
                severityClass,
                articleClass,
                archived ? "rx-allergy-inactive" : "rx-allergy-active",
                !archived && severityNumber == 3,
                allergy.getOnSetOfReactionDesc(),
                Objects.toString(allergy.getReaction(), ""),
                allergy.getLifeStageDesc(),
                Objects.toString(allergy.getAgeOfOnset(), ""));
    }

    private static RxAllergySearchViewModel.AllergyChoice toChoice(Allergy entry,
            Map<String, List<AllergenSearchService.DrugClass>> byBrand) {
        List<AllergenSearchService.DrugClass> rawClasses = byBrand.getOrDefault(entry.getDrugrefId(), List.of());
        List<RxAllergySearchViewModel.DrugClassChoice> classes = new ArrayList<>(rawClasses.size());
        for (AllergenSearchService.DrugClass drugClass : rawClasses) {
            classes.add(new RxAllergySearchViewModel.DrugClassChoice(drugClass.id(), drugClass.name()));
        }
        return new RxAllergySearchViewModel.AllergyChoice(
                Objects.toString(entry.getDrugrefId(), ""),
                Objects.toString(entry.getTypeCode(), ""),
                entry.getDescription(),
                classes);
    }

    private static List<String> safeList(List<String> items) {
        return items == null ? List.of() : items;
    }
}
