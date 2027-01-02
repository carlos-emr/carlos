/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prevention.web;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.http.HttpSession;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.dao.CVCMappingDao;
import io.github.carlos_emr.carlos.commn.dao.ConsentDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Consent;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.demographic.data.DemographicData;
import io.github.carlos_emr.carlos.managers.DHIRSubmissionManager;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.prevention.Prevention;
import io.github.carlos_emr.carlos.prevention.PreventionDS;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.PreventionDisplayConfig;
import io.github.carlos_emr.carlos.prevention.PreventionPageData;
import io.github.carlos_emr.carlos.prevention.web.PreventionIndexViewModel.ClassicSet;
import io.github.carlos_emr.carlos.prevention.web.PreventionIndexViewModel.ClientSettings;
import io.github.carlos_emr.carlos.prevention.web.PreventionIndexViewModel.LegendItem;
import io.github.carlos_emr.carlos.prevention.web.PreventionIndexViewModel.PreventionRecord;
import io.github.carlos_emr.carlos.prevention.web.PreventionIndexViewModel.PreventionSection;
import io.github.carlos_emr.carlos.prevention.web.PreventionIndexViewModel.SidebarItem;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.WebUtils;

/**
 * Builds the {@link PreventionIndexViewModel} using a single per-request {@link PreventionPageData}
 * patient and history lookup.
 */
@Service
public class PreventionIndexViewModelAssembler {

    private static final List<String> OTHERS = List.of("DTaP-Hib", "TdP-IPV-Hib", "HBTmf");
    private static final List<LegendItem> LEGEND = List.of(
            new LegendItem("prevention-legend-completed", "Completed", ""),
            new LegendItem("prevention-legend-refused", "Refused", ""),
            new LegendItem("prevention-legend-ineligible", "Ineligible", ""),
            new LegendItem("prevention-legend-pending", "Pending", ""),
            new LegendItem("prevention-legend-abnormal", "Abnormal", ""),
            new LegendItem("prevention-legend-other", "Other", ""),
            new LegendItem("prevention-legend-ispa", "ISPA", "*"));

    private final DHIRSubmissionManager submissionManager;
    private final UserPropertyDAO userPropertyDao;
    private final PreventionManager preventionManager;
    private final PreventionDS preventionDS;
    private final CVCMappingDao cvcMappingDao;
    private final ConsentDao consentDao;

    /**
     * Creates the assembler with all required collaborators.
     *
     * @param submissionManager DHIRSubmissionManager submission status lookup
     * @param userPropertyDao   UserPropertyDAO warning dismissal preferences
     * @param preventionManager PreventionManager clinic hidden-item settings
     * @param preventionDS      PreventionDS decision-support rule runner
     * @param cvcMappingDao     CVCMappingDao ambiguous-type lookup
     * @param consentDao        ConsentDao patient DHIR consent lookup
     */
    public PreventionIndexViewModelAssembler(
            DHIRSubmissionManager submissionManager,
            UserPropertyDAO userPropertyDao,
            PreventionManager preventionManager,
            PreventionDS preventionDS,
            CVCMappingDao cvcMappingDao,
            ConsentDao consentDao) {
        this.submissionManager = submissionManager;
        this.userPropertyDao = userPropertyDao;
        this.preventionManager = preventionManager;
        this.preventionDS = preventionDS;
        this.cvcMappingDao = cvcMappingDao;
        this.consentDao = consentDao;
    }

    /**
     * Assembles the patient prevention page view model.
     *
     * @param loggedInInfo    LoggedInInfo current authenticated user
     * @param demographicNo   String patient demographic number (validated positive integer)
     * @param session         HttpSession current session (may be {@code null})
     * @param contextPath     String servlet context path for client endpoint URLs
     * @param printError      whether a print error banner should be shown
     * @param printUnreadable whether the print failure was caused by unreadable preventions
     * @param locale          Locale resolved for the current request
     * @return PreventionIndexViewModel ready for rendering
     */
    public PreventionIndexViewModel assemble(
            LoggedInInfo loggedInInfo,
            String demographicNo,
            HttpSession session,
            String contextPath,
            boolean printError,
            boolean printUnreadable,
            Locale locale) {
        Integer demographicId = Integer.valueOf(demographicNo);
        DemographicData demoData = new DemographicData();
        String nameAge = demoData.getNameAgeString(loggedInInfo, demographicNo);
        // One patient lookup for all the per-type loops below, instead of one or more per type.
        PreventionPageData pageData = new PreventionPageData(loggedInInfo, demographicNo);
        Demographic demo = pageData.getDemographic();
        Set<String> hiddenTypes = preventionManager.getHiddenItems();

        PreventionDisplayConfig pdc = PreventionDisplayConfig.getInstance();
        ArrayList<HashMap<String, String>> prevList = pdc.getPreventions();
        ArrayList<Map<String, Object>> configSets = pdc.getConfigurationSets();

        Prevention p = PreventionData.getPrevention(loggedInInfo, demographicId);

        // Read every type the page is about to list before building any list so a failure
        // shows one unreadable notice instead of a partial history.
        boolean classicPreventionView = CarlosProperties.getInstance().getBooleanProperty("PREVENTION_CLASSIC_VIEW", "yes");
        List<String> listedPreventionTypes = new ArrayList<>();
        if (!classicPreventionView) {
            for (HashMap<String, String> listedPrevention : prevList) {
                listedPreventionTypes.add(listedPrevention.get("name"));
            }
        } else if (configSets != null) {
            for (Map<String, Object> listedSet : configSets) {
                String[] listedNames = (String[]) listedSet.get("prevList");
                for (int listedIdx = 0; listedNames != null && listedIdx < listedNames.length; listedIdx++) {
                    HashMap<String, String> listedPrevention = pdc.getPrevention(listedNames[listedIdx]);
                    if (listedPrevention != null) {
                        listedPreventionTypes.add(listedPrevention.get("name"));
                    }
                }
            }
        }
        boolean preventionsUnreadable = !pageData.canReadAll(listedPreventionTypes);
        if (preventionsUnreadable) {
            PreventionData.logUnreadable("prevention page", demographicId);
        }

        // Use the same choice in the sidebar and both chart views. Existing records open by ID.
        Set<String> ambiguousTypes = cvcMappingDao.findAmbiguousPreventionTypes();
        Map<Integer, String> dhirStatuses = classicPreventionView || preventionsUnreadable ? Map.of()
                : submissionManager.findLatestStatuses(pageData.getListedPreventionIds());

        boolean dsProblems = false;
        try {
            preventionDS.getMessages(p);
        } catch (Exception dsException) {
            MiscUtils.getLogger().error("Error running prevention rules{}", LogSafe.exceptionTrace(dsException));
            dsProblems = true;
        }
        List<String> warnings = copyStrings(p.getWarnings());
        List<String> reminders = copyStrings(p.getReminder());

        boolean dhirEnabled = "true".equals(CarlosProperties.getInstance().getProperty("dhir.enabled", "false"));
        Consent ispaConsent = consentDao.findByDemographicAndConsentType(demographicId, "dhir_ispa_consent");
        Consent nonIspaConsent = consentDao.findByDemographicAndConsentType(demographicId, "dhir_non_ispa_consent");
        boolean isSsoLoggedIn = session != null && session.getAttribute("oneIdEmail") != null;
        boolean hasIspaConsent = ispaConsent != null && !ispaConsent.isOptout();
        boolean hasNonIspaConsent = nonIspaConsent != null && !nonIspaConsent.isOptout();

        String providerNo = loggedInInfo.getLoggedInProviderNo();
        UserProperty ssoWarningUp = userPropertyDao.getProp(providerNo, UserProperty.PREVENTION_SSO_WARNING);
        boolean hideSsoWarning = ssoWarningUp != null && "true".equals(ssoWarningUp.getValue());
        UserProperty ispaWarningUp = userPropertyDao.getProp(providerNo, UserProperty.PREVENTION_ISPA_WARNING);
        boolean hideIspaWarning = ispaWarningUp != null && "true".equals(ispaWarningUp.getValue());
        UserProperty nonIspaWarningUp = userPropertyDao.getProp(providerNo, UserProperty.PREVENTION_NON_ISPA_WARNING);
        boolean hideNonIspaWarning = nonIspaWarningUp != null && "true".equals(nonIspaWarningUp.getValue());

        List<SidebarItem> screenings = new ArrayList<>();
        List<SidebarItem> immunizations = new ArrayList<>();
        List<SidebarItem> others = new ArrayList<>();
        for (HashMap<String, String> h : prevList) {
            String prevName = h.get("name");
            if (!pdc.isOffered(prevName) || hiddenTypes.contains(prevName)) {
                continue;
            }
            String addType = h.getOrDefault("addType", prevName);
            String displayName = StringUtils.isNotBlank(h.get("displayName")) ? h.get("displayName") : prevName;
            String snomedId = h.get("snomedConceptCode");
            String hcType = h.get("healthCanadaType");
            boolean ispa = "true".equals(h.get("ispa"));
            String addUrl = buildAddUrl(addType, prevName, snomedId, h.get("resultDesc"), demographicNo, ambiguousTypes);
            String windowName = "addPreventionData" + Math.abs(prevName.hashCode());
            SidebarItem item = new SidebarItem(addUrl, windowName, StringUtils.defaultString(h.get("desc")),
                    displayName, hcType != null && ispa);
            if (OTHERS.contains(prevName)) {
                others.add(item);
            } else if (hcType == null) {
                screenings.add(item);
            } else {
                immunizations.add(item);
            }
        }

        boolean showComments = CarlosProperties.getInstance().getBooleanProperty("prevention_show_comments", "yes");
        String nameLabel = LocaleUtils.getMessage(locale, "oscarprevention.addpreventiondata.name");
        List<PreventionSection> sections = new ArrayList<>();
        List<PreventionSection> hiddenSections = new ArrayList<>();
        List<ClassicSet> classicSets = new ArrayList<>();

        if (!preventionsUnreadable && !classicPreventionView) {
            for (HashMap<String, String> h : prevList) {
                String prevName = h.get("name");
                ArrayList<Map<String, Object>> alist = pageData.getPreventionData(prevName);
                boolean offered = pdc.isOffered(prevName);
                if (alist.isEmpty() && !offered) {
                    continue;
                }
                PreventionSection section = buildSection(h, prevName, alist, offered, pageData, demographicNo,
                        ambiguousTypes, dhirStatuses, dhirEnabled, hasIspaConsent, hasNonIspaConsent,
                        showComments, nameLabel, true);
                if (pdc.display(h, demo, alist.size(), hiddenTypes::contains)) {
                    sections.add(section);
                } else {
                    hiddenSections.add(section);
                }
            }
        } else if (!preventionsUnreadable && configSets != null) {
            for (int setNum = 0; setNum < configSets.size(); setNum++) {
                Map<String, Object> setHash = configSets.get(setNum);
                String[] prevs = (String[]) setHash.get("prevList");
                boolean catalogueReview = Boolean.TRUE.equals(setHash.get("catalogueReview"));
                if (catalogueReview && (prevs == null || Arrays.stream(prevs)
                        .allMatch(key -> pageData.getPreventionData(key).isEmpty()))) {
                    continue;
                }
                List<PreventionSection> setSections = new ArrayList<>();
                for (int i = 0; prevs != null && i < prevs.length; i++) {
                    HashMap<String, String> h = pdc.getPrevention(prevs[i]);
                    if (h == null) {
                        continue;
                    }
                    String prevType = h.get("name");
                    ArrayList<Map<String, Object>> alist = pageData.getPreventionData(prevType);
                    boolean offered = pdc.isOffered(prevType);
                    if (alist.isEmpty() && !offered) {
                        continue;
                    }
                    setSections.add(buildSection(h, prevType, alist, offered, pageData, demographicNo,
                            ambiguousTypes, dhirStatuses, dhirEnabled, hasIspaConsent, hasNonIspaConsent,
                            showComments, nameLabel, false));
                }
                String displayStyle = pdc.getDisplay(setHash, demo);
                classicSets.add(new ClassicSet(
                        "prev" + setNum,
                        setHash.get("title") != null ? String.valueOf(setHash.get("title")) : "",
                        catalogueReview,
                        setHash.get("effective") != null ? String.valueOf(setHash.get("effective")) : "",
                        !displayStyle.isEmpty(),
                        setSections));
            }
        }

        List<String> errorMessages = session == null ? List.of() : nonNullList(WebUtils.popErrorMessages(session));
        List<String> infoMessages = session == null ? List.of() : nonNullList(WebUtils.popInfoMessages(session));
        boolean showOldImmunizations = "yes".equalsIgnoreCase(
                CarlosProperties.getInstance().getProperty("IMMUNIZATION_IN_PREVENTION", "no"));
        String oldImmunizationsUrl = LocalAddress.of("/encounter/immunization/loadSchedule")
                .with("demographic_no", demographicNo)
                .toString();
        boolean useCvcLookup = !StringUtils.isEmpty(CarlosProperties.getInstance().getProperty("cvc.url"));

        ClientSettings clientSettings = new ClientSettings(
                demographicNo,
                contextPath + "/ws/rs/persona/updatePreference",
                contextPath + "/prevention/FindVaccines",
                contextPath + "/eform/displayImage?imagefile=vaccine-brands.json",
                contextPath + "/prevention/vaccine-brands.json",
                contextPath + "/prevention/ViewAddPreventionData",
                "Are you sure you would like to permanently disable this warning?\nYou may re-enable it from your preferences",
                "You should check at least one prevention by selecting a checkbox next to a prevention",
                "Print",
                "Print Immunizations Only");

        return new PreventionIndexViewModel(
                demographicNo,
                nameAge,
                errorMessages,
                infoMessages,
                screenings,
                immunizations,
                others,
                showOldImmunizations,
                oldImmunizationsUrl,
                printError,
                printUnreadable,
                dhirEnabled && !isSsoLoggedIn && !hideSsoWarning,
                dhirEnabled && !hasIspaConsent && !hideIspaWarning,
                dhirEnabled && !hasNonIspaConsent && !hideNonIspaWarning,
                !warnings.isEmpty() || !reminders.isEmpty() || dsProblems,
                warnings,
                reminders,
                dsProblems,
                useCvcLookup,
                LEGEND,
                preventionsUnreadable,
                classicPreventionView,
                sections,
                hiddenSections,
                classicSets,
                clientSettings);
    }

    private PreventionSection buildSection(
            HashMap<String, String> h,
            String prevName,
            ArrayList<Map<String, Object>> alist,
            boolean offered,
            PreventionPageData pageData,
            String demographicNo,
            Set<String> ambiguousTypes,
            Map<Integer, String> dhirStatuses,
            boolean dhirEnabled,
            boolean hasIspaConsent,
            boolean hasNonIspaConsent,
            boolean showComments,
            String nameLabel,
            boolean includeDhirAndComments) {
        String addType = h.getOrDefault("addType", prevName);
        String snomedId = h.get("snomedConceptCode");
        boolean ispa = includeDhirAndComments && Boolean.parseBoolean(h.get("ispa"));
        String addUrl = buildAddUrl(addType, prevName, snomedId, h.get("resultDesc"), demographicNo, ambiguousTypes);
        String windowName = "addPreventionData" + Math.abs(prevName.hashCode());
        List<PreventionRecord> records = new ArrayList<>(alist.size());

        for (Map<String, Object> hdata : alist) {
            String id = hdata.get("id") != null ? String.valueOf(hdata.get("id")) : "";
            Map<String, String> hExt = pageData.getPreventionKeyValues(id);
            String result = hExt.get("result");
            String vaccineName = StringUtils.trimToEmpty(hExt.get("name"));
            String comments = StringUtils.defaultString(hExt.get("comments"));
            String date = StringUtils.defaultString((String) hdata.get("prevention_date_no_time"));
            String age = hdata.get("age") != null ? String.valueOf(hdata.get("age")) : "";
            String providerName = StringUtils.defaultString((String) hdata.get("provider_name"));
            String editUrl = LocalAddress.of("/prevention/ViewAddPreventionData")
                    .with("id", id)
                    .with("demographic_no", demographicNo)
                    .toString();

            String dhirStatus = "";
            boolean showNotSubmitted = false;
            if (includeDhirAndComments && hdata.containsKey("id") && !id.isEmpty()) {
                Integer preventionId = Integer.valueOf(id);
                if (dhirStatuses.containsKey(preventionId)) {
                    dhirStatus = StringUtils.defaultString(dhirStatuses.get(preventionId));
                } else if (dhirEnabled && !StringUtils.isEmpty(snomedId)
                        && ((ispa && hasIspaConsent) || (!ispa && hasNonIspaConsent))) {
                    showNotSubmitted = true;
                }
            }

            String tooltipHeader = age + " -- Date:" + date;
            String tooltipBody = (vaccineName.isEmpty() ? "" : nameLabel + " " + vaccineName + "\n")
                    + comments + "\nAdministered By: " + providerName;

            records.add(new PreventionRecord(
                    editUrl,
                    statusClass(hdata.get("refused"), result),
                    "OtherA".equals(prevName) && !vaccineName.isEmpty(),
                    vaccineName,
                    age,
                    StringUtils.defaultString(result),
                    "abnormal".equals(result),
                    date,
                    includeDhirAndComments && !comments.isEmpty() && showComments,
                    comments,
                    includeDhirAndComments && !comments.isEmpty() && !showComments,
                    dhirStatus,
                    showNotSubmitted,
                    tooltipHeader,
                    tooltipBody));
        }

        return new PreventionSection(
                prevName,
                "true".equals(h.get("catalogueUncertain")),
                !alist.isEmpty(),
                addUrl,
                windowName,
                StringUtils.defaultString(h.get("desc")),
                prevName,
                ispa,
                offered,
                records);
    }

    private static String buildAddUrl(String addType, String label, String snomedId, String resultDesc,
            String demographicNo, Set<String> ambiguousTypes) {
        String route = ambiguousTypes.contains(addType)
                ? "ViewAddPreventionDataDisambiguate" : "ViewAddPreventionData";
        String vaccineLabel = label.equals(addType) ? null : label;
        return LocalAddress.of("/prevention/" + route)
                .withOptional("snomedId", snomedId)
                .with("prevention", addType)
                .with("demographic_no", demographicNo)
                .with("prevResultDesc", StringUtils.defaultString(resultDesc))
                .withOptional("vaccineLabel", vaccineLabel)
                .toString();
    }

    private static String statusClass(Object refused, String result) {
        if (refused instanceof String code) {
            if ("1".equals(code)) {
                return "prevention-status-refused";
            }
            if ("2".equals(code)) {
                return "prevention-status-ineligible";
            }
            if ("pending".equalsIgnoreCase(result)) {
                return "prevention-status-pending";
            }
            if ("other".equalsIgnoreCase(result)) {
                return "prevention-status-other";
            }
            if ("abnormal".equals(result)) {
                return "prevention-status-abnormal";
            }
        }
        return "";
    }

    private static List<String> copyStrings(List<?> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<String> copy = new ArrayList<>(raw.size());
        for (Object item : raw) {
            copy.add(item == null ? "" : String.valueOf(item));
        }
        return copy;
    }

    private static List<String> nonNullList(List<String> list) {
        return list == null ? List.of() : list;
    }
}
