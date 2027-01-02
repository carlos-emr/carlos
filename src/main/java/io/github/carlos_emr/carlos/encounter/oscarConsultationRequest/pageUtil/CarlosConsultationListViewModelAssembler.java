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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.DateFormatUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestExtDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequestExt;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.commn.model.enumerator.ConsultationRequestExtKey;
import io.github.carlos_emr.carlos.consultation.dto.ConsultationListFilterDto;
import io.github.carlos_emr.carlos.consultation.dto.ConsultationListRow;
import io.github.carlos_emr.carlos.consultation.dto.ConsultationMrpOptionDto;
import io.github.carlos_emr.carlos.consultation.dto.ConsultationNameFormat;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.CarlosConsultationListViewModel.ConsultationRow;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.CarlosConsultationListViewModel.OverdueTicklerLink;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.ConsultationWarningPeriod;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Assembles {@link CarlosConsultationListViewModel} for {@code ViewConsultationRequests.jsp}
 * using constructor-injected managers and DAOs.
 *
 * @since 2027-01-02
 */
@Component
public class CarlosConsultationListViewModelAssembler {

    private static final Logger logger = MiscUtils.getLogger();
    private static final String NO_SPECIALIST = "N/A";
    private static final String DEFAULT_SITE_BG = "#FFFFFF";
    private static final Pattern SAFE_CSS_COLOR = Pattern.compile("^#[0-9A-Fa-f]{3,8}$|^[A-Za-z]{3,20}$");

    private final SecurityInfoManager securityInfoManager;
    private final ProviderDataDao providerDataDao;
    private final ProviderDao providerDao;
    private final SiteDao siteDao;
    private final UserPropertyDAO userPropertyDao;
    private final ConsultationRequestDao consultationRequestDao;
    private final ConsultationRequestExtDao consultationRequestExtDao;
    private final DemographicManager demographicManager;

    /**
     * Constructs the assembler with required collaborators.
     *
     * @param securityInfoManager       SecurityInfoManager privacy-scope authorization checker
     * @param providerDataDao           ProviderDataDao site/team provider-scope lookup
     * @param providerDao               ProviderDao team dropdown lookup
     * @param siteDao                   SiteDao multisite metadata lookup
     * @param userPropertyDao           UserPropertyDAO consultation warning period lookup
     * @param consultationRequestDao    ConsultationRequestDao consultation list row query
     * @param consultationRequestExtDao ConsultationRequestExtDao eReferral extension lookup
     * @param demographicManager        DemographicManager per-patient read-access name lookup
     */
    public CarlosConsultationListViewModelAssembler(
            SecurityInfoManager securityInfoManager,
            ProviderDataDao providerDataDao,
            ProviderDao providerDao,
            SiteDao siteDao,
            UserPropertyDAO userPropertyDao,
            ConsultationRequestDao consultationRequestDao,
            ConsultationRequestExtDao consultationRequestExtDao,
            DemographicManager demographicManager) {
        this.securityInfoManager = securityInfoManager;
        this.providerDataDao = providerDataDao;
        this.providerDao = providerDao;
        this.siteDao = siteDao;
        this.userPropertyDao = userPropertyDao;
        this.consultationRequestDao = consultationRequestDao;
        this.consultationRequestExtDao = consultationRequestExtDao;
        this.demographicManager = demographicManager;
    }

    /**
     * Assembles the consultation list view model.
     *
     * @param request               HttpServletRequest active request for context path and paging parameters
     * @param user                  LoggedInInfo authenticated user
     * @param rawTeam               String requested team filter
     * @param allowIncludeCompleted boolean true when the route honours the {@code includeCompleted} checkbox
     * @param startDate             Date parsed start date filter, or null
     * @param endDate               Date parsed end date filter, or null
     * @param rawOrderby            String sort column token
     * @param rawDesc               String sort direction token
     * @param rawSearchDate         String search date mode token
     * @param filters               ConsultationListFilterResolver.Filters validated consultant and MRP filters
     * @return CarlosConsultationListViewModel immutable view model for rendering
     */
    public CarlosConsultationListViewModel assemble(
            HttpServletRequest request,
            LoggedInInfo user,
            String rawTeam,
            boolean allowIncludeCompleted,
            Date startDate,
            Date endDate,
            String rawOrderby,
            String rawDesc,
            String rawSearchDate,
            ConsultationListFilterResolver.Filters filters) {
        String curProviderNo = resolveProviderNo(request, user);
        boolean showScheduleNav = "1".equals(request.getParameter("scheduleNav"));
        boolean multisites = IsPropertiesOn.isMultisitesEnable();
        boolean ontarioBillingRegion = CarlosProperties.getInstance().isOntarioBillingRegion();

        int offset = parseIntOrDefault(request.getParameter("offset"), 0);
        int limit = parseIntOrDefault(
                request.getParameter("limit"), ConsultationRequestDao.DEFAULT_CONSULT_REQUEST_RESULTS_LIMIT);
        // Leave room for the lookahead row and avoid overflowing next-page offsets.
        limit = Math.clamp(limit, 1, ConsultationRequestDao.MAX_LIST_RETURN_SIZE - 1);
        offset = Math.clamp(offset, 0, Integer.MAX_VALUE - limit - 1);

        boolean siteAccessPrivacy = securityInfoManager.hasPrivilege(
                user, "_site_access_privacy", SecurityInfoManager.READ, null);
        boolean teamAccessPrivacy = securityInfoManager.hasPrivilege(
                user, "_team_access_privacy", SecurityInfoManager.READ, null);
        // Site access privacy applies only under multisite mode, mirroring the schedule view.
        boolean restrictToSite = multisites && siteAccessPrivacy;
        boolean restrictToTeam = teamAccessPrivacy;
        boolean restrictToSiteOrTeam = restrictToSite || restrictToTeam;

        Set<String> allowedProviders = new HashSet<>();
        if (restrictToSiteOrTeam) {
            List<ProviderData> pdList = restrictToTeam
                    ? providerDataDao.findByProviderTeam(curProviderNo)
                    : providerDataDao.findByProviderSite(curProviderNo);
            if (pdList != null) {
                for (ProviderData providerData : pdList) {
                    if (providerData != null && providerData.getId() != null) {
                        allowedProviders.add(providerData.getId());
                    }
                }
            }
        }

        Map<String, String> siteBgColor = new HashMap<>();
        Map<String, String> siteShortName = new HashMap<>();
        Set<String> mgrSite = new HashSet<>();
        if (multisites) {
            for (Site site : siteDao.getAllSites()) {
                siteBgColor.put(site.getName(), site.getBgColor());
                siteShortName.put(site.getName(), site.getShortName());
            }
            for (Site site : siteDao.getActiveSitesByProviderNo(curProviderNo)) {
                mgrSite.add(site.getName());
            }
        }

        String team = rawTeam == null ? "" : rawTeam;
        boolean includeCompleted = allowIncludeCompleted && "on".equals(request.getParameter("includeCompleted"));
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
        String formattedStartDate = startDate == null ? "" : sdf.format(startDate);
        String formattedEndDate = endDate == null ? "" : sdf.format(endDate);
        String searchDate = rawSearchDate == null ? "0" : rawSearchDate;
        String orderby = StringUtils.defaultString(rawOrderby);
        String desc = StringUtils.defaultString(rawDesc);

        Integer consultantId = filters.consultantId();
        String consultantIdText = consultantId == null ? "" : String.valueOf(consultantId);
        String consultantLabel = consultantId != null && filters.consultantLabel() != null
                ? filters.consultantLabel()
                : "";
        String filterProviderNo = StringUtils.defaultString(filters.providerNo());
        List<ConsultationMrpOptionDto> mrpOptions = filters.providers() == null ? List.of() : filters.providers();
        String filterProviderLabel = resolveFilterProviderLabel(filterProviderNo, mrpOptions);

        List<String> teams = loadTeams(curProviderNo, restrictToTeam, restrictToSite);

        WarningPeriod warningPeriod = loadWarningPeriod(curProviderNo);
        String contextPath = StringUtils.defaultString(request.getContextPath());

        ConsultationListFilterDto filter = new ConsultationListFilterDto(
                team,
                includeCompleted,
                startDate,
                endDate,
                rawOrderby,
                rawDesc,
                searchDate,
                offset,
                limit + 1,
                consultantId,
                filters.providerNo(),
                restrictToSiteOrTeam ? allowedProviders : null,
                multisites && restrictToSiteOrTeam ? mgrSite : null);

        boolean loaded = true;
        boolean hasMoreRows = false;
        boolean restrictedRows = false;
        List<ConsultationRow> rows = List.of();
        Map<String, String> overdueTicklerPatients = new LinkedHashMap<>();

        try {
            List<ConsultationListRow> fetched = consultationRequestDao.getConsultationListRows(filter);
            if (fetched != null) {
                hasMoreRows = fetched.size() > limit;
                List<ConsultationListRow> pageRows = fetched.subList(0, Math.min(limit, fetched.size()));
                PageResult pageResult = buildPageRows(
                        user,
                        pageRows,
                        contextPath,
                        multisites,
                        restrictToSiteOrTeam,
                        allowedProviders,
                        mgrSite,
                        siteBgColor,
                        siteShortName,
                        warningPeriod,
                        overdueTicklerPatients);
                restrictedRows = pageResult.restrictedRows();
                rows = pageResult.rows();
            }
        } catch (Exception failure) {
            logger.error("Consultation list could not be loaded trace={}", LogSafe.exceptionTrace(failure));
            loaded = false;
            hasMoreRows = false;
            restrictedRows = false;
            rows = List.of();
            overdueTicklerPatients.clear();
        }

        List<OverdueTicklerLink> overdueTicklers = new ArrayList<>(overdueTicklerPatients.size());
        for (Map.Entry<String, String> entry : overdueTicklerPatients.entrySet()) {
            overdueTicklers.add(new OverdueTicklerLink(
                    EctViewConsultationRequestsUtil.overdueTicklerPath(contextPath, entry.getKey()),
                    entry.getValue()));
        }

        return new CarlosConsultationListViewModel(
                showScheduleNav,
                ontarioBillingRegion,
                multisites,
                contextPath + "/ereferral/viewWorkqueue",
                contextPath + "/encounter/oscarConsultationRequest/config/ViewShowAllServices",
                contextPath + "/encounter/consultation/searchConsultants",
                team,
                teams,
                consultantIdText,
                consultantLabel,
                filterProviderNo,
                filterProviderLabel,
                mrpOptions,
                formattedStartDate,
                formattedEndDate,
                includeCompleted,
                searchDate,
                orderby,
                desc,
                offset,
                limit,
                offset - limit,
                offset + limit,
                offset > 0,
                hasMoreRows,
                loaded,
                restrictedRows,
                rows,
                overdueTicklers);
    }

    private PageResult buildPageRows(
            LoggedInInfo user,
            List<ConsultationListRow> pageRows,
            String contextPath,
            boolean multisites,
            boolean restrictToSiteOrTeam,
            Set<String> allowedProviders,
            Set<String> mgrSite,
            Map<String, String> siteBgColor,
            Map<String, String> siteShortName,
            WarningPeriod warningPeriod,
            Map<String, String> overdueTicklerPatients) {
        if (pageRows.isEmpty()) {
            return new PageResult(false, List.of());
        }

        Set<Integer> patientIds = new LinkedHashSet<>();
        for (ConsultationListRow row : pageRows) {
            if (row.demographicId() != null) {
                patientIds.add(row.demographicId());
            }
        }
        Map<Integer, String> names = demographicManager.getReadableDemographicFormattedNames(user, patientIds);
        List<ConsultationListRow> readableRows = new ArrayList<>(pageRows.size());
        for (ConsultationListRow row : pageRows) {
            if (row.demographicId() == null || row.demographicId() == 0 || names.containsKey(row.demographicId())) {
                readableRows.add(row);
            }
        }
        boolean restrictedRows = readableRows.size() != pageRows.size();
        if (readableRows.isEmpty()) {
            return new PageResult(restrictedRows, List.of());
        }

        Map<Integer, Map<String, String>> extensions = new HashMap<>();
        List<Integer> requestIds = readableRows.stream().map(ConsultationListRow::id).toList();
        for (ConsultationRequestExt ext : consultationRequestExtDao.getConsultationRequestExts(requestIds)) {
            Map<String, String> values = extensions.computeIfAbsent(ext.getRequestId(), ignored -> new HashMap<>());
            // Retain the last value per key for the team list, matching EctViewConsultationRequestsUtil.
            values.put(ext.getKey(), ext.getValue());
        }

        List<ConsultationRow> result = new ArrayList<>(readableRows.size());
        for (ConsultationListRow row : readableRows) {
            String rowProviderNo = row.mrpNo() == null ? "-1" : row.mrpNo();
            if (restrictToSiteOrTeam && !allowedProviders.contains(rowProviderNo)) {
                continue;
            }
            String siteName = multisites ? row.siteName() : "";
            if (multisites && restrictToSiteOrTeam && !mgrSite.contains(siteName)) {
                continue;
            }

            Map<String, String> extras = extensions.getOrDefault(row.id(), Map.of());
            String serviceDesc = row.resolvedServiceId() == null ? "" : row.serviceDescription();
            if (Integer.valueOf(0).equals(row.serviceId())) {
                serviceDesc = extras.getOrDefault(ConsultationRequestExtKey.EREFERRAL_SERVICE.getKey(), "");
            }
            String specialist = row.specialistId() == null
                    ? NO_SPECIALIST
                    : ConsultationNameFormat.lastCommaFirst(row.specialistLastName(), row.specialistFirstName());
            if (row.specialistId() == null && Integer.valueOf(0).equals(row.serviceId())) {
                specialist = extras.getOrDefault(ConsultationRequestExtKey.EREFERRAL_DOCTOR.getKey(), NO_SPECIALIST);
            }
            boolean oceanReferral = extras.containsKey(ConsultationRequestExtKey.EREFERRAL_REF.getKey());

            String patientName = row.demographicId() == null ? "" : names.getOrDefault(row.demographicId(), "");
            if (!patientName.isEmpty() && StringUtils.isNotEmpty(row.patientAlias())) {
                patientName += " (" + row.patientAlias() + ")";
            }
            String mrpName = row.mrpNo() == null
                    ? NO_SPECIALIST
                    : row.mrpLastName() + ", " + row.mrpFirstName();
            String demoStr = row.demographicId() == null ? "" : row.demographicId().toString();
            String status = StringUtils.defaultString(row.status());
            String urgency = StringUtils.defaultString(row.urgency());
            String sendTo = row.sendTo() == null ? "-1" : row.sendTo();
            String refDate = row.referralDate() == null
                    ? ""
                    : DateFormatUtils.ISO_DATE_FORMAT.format(row.referralDate());
            String apptDate = row.appointmentDate() == null
                    ? NO_SPECIALIST
                    : DateFormatUtils.ISO_DATE_FORMAT.format(row.appointmentDate());
            if (row.appointmentDate() != null && row.appointmentTime() != null) {
                apptDate += " " + DateFormatUtils.ISO_TIME_FORMAT.format(row.appointmentTime());
            }
            String followUpDate = row.followUpDate() == null
                    ? NO_SPECIALIST
                    : DateFormatUtils.ISO_DATE_FORMAT.format(row.followUpDate());
            boolean patientWillBook = Boolean.TRUE.equals(row.patientWillBook());

            if (EctViewConsultationRequestsUtil.isTicklerDemographic(demoStr)
                    && "1".equals(status) && dateGreaterThan(refDate, Calendar.WEEK_OF_YEAR, -1)) {
                overdueTicklerPatients.putIfAbsent(demoStr, patientName);
            }

            boolean overdue = isOverdue(status, refDate, warningPeriod);
            String bgColor = multisites ? sanitizeSiteColor(siteBgColor.get(siteName)) : DEFAULT_SITE_BG;
            String shortName = multisites ? StringUtils.defaultString(siteShortName.get(siteName)) : "";
            String viewUrl = contextPath + LocalAddress.of("/encounter/ViewRequest")
                    .with("requestId", row.id());

            result.add(new ConsultationRow(
                    status,
                    urgency,
                    sendTo,
                    patientName,
                    mrpName,
                    serviceDesc,
                    specialist,
                    oceanReferral,
                    refDate,
                    patientWillBook,
                    apptDate,
                    followUpDate,
                    bgColor,
                    shortName,
                    overdue,
                    viewUrl));
        }
        return new PageResult(restrictedRows, result);
    }

    private List<String> loadTeams(String providerNo, boolean restrictToTeam, boolean restrictToSite) {
        List<String> rawTeams;
        if (restrictToTeam) {
            rawTeams = providerDao.getUniqueTeams();
        } else if (restrictToSite) {
            rawTeams = providerDao.getActiveTeamsViaSites(providerNo);
        } else {
            rawTeams = providerDao.getActiveTeams();
        }
        if (rawTeams == null || rawTeams.isEmpty()) {
            return List.of();
        }
        List<String> teams = new ArrayList<>(rawTeams.size());
        for (String teamName : rawTeams) {
            if (teamName != null && !teamName.isEmpty()) {
                teams.add(teamName);
            }
        }
        return teams;
    }

    private WarningPeriod loadWarningPeriod(String providerNo) {
        if (StringUtils.isEmpty(providerNo)) {
            return new WarningPeriod(false, 0);
        }
        UserProperty prop = userPropertyDao.getProp(providerNo, UserProperty.CONSULTATION_TIME_PERIOD_WARNING);
        if (prop == null || StringUtils.isBlank(prop.getValue())) {
            return new WarningPeriod(false, 0);
        }
        String value = prop.getValue();
        if (!ConsultationWarningPeriod.isValid(value)) {
            return new WarningPeriod(false, 0);
        }
        return new WarningPeriod(true, -Integer.parseInt(value.trim()));
    }

    private static boolean isOverdue(String status, String refDate, WarningPeriod warningPeriod) {
        if (warningPeriod.configured()) {
            return ("1".equals(status) || "2".equals(status) || "3".equals(status))
                    && dateGreaterThan(refDate, Calendar.MONTH, warningPeriod.countbackMonths());
        }
        if (("1".equals(status) || "3".equals(status)) && dateGreaterThan(refDate, Calendar.DAY_OF_YEAR, -7)) {
            return true;
        }
        return "2".equals(status) && dateGreaterThan(refDate, Calendar.DAY_OF_YEAR, -30);
    }

    private static boolean dateGreaterThan(String dateStr, int unit, int period) {
        DateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");
        Date prevDate;
        try {
            prevDate = formatter.parse(dateStr);
        } catch (Exception ignored) {
            return false;
        }
        Calendar threshold = Calendar.getInstance();
        threshold.add(unit, period);
        return threshold.getTime().after(prevDate);
    }

    private static String sanitizeSiteColor(String color) {
        if (color == null || color.isEmpty()) {
            return DEFAULT_SITE_BG;
        }
        String trimmed = color.trim();
        return SAFE_CSS_COLOR.matcher(trimmed).matches() ? trimmed : DEFAULT_SITE_BG;
    }

    private static String resolveFilterProviderLabel(
            String filterProviderNo, List<ConsultationMrpOptionDto> mrpOptions) {
        if (filterProviderNo.isEmpty()) {
            return "";
        }
        for (ConsultationMrpOptionDto option : mrpOptions) {
            if (filterProviderNo.equals(option.providerNo())) {
                return option.label();
            }
        }
        return filterProviderNo;
    }

    private static int parseIntOrDefault(String value, int defaultValue) {
        if (value == null) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ignored) {
            return defaultValue;
        }
    }

    private static String resolveProviderNo(HttpServletRequest request, LoggedInInfo user) {
        if (user != null && StringUtils.isNotEmpty(user.getLoggedInProviderNo())) {
            return user.getLoggedInProviderNo();
        }
        HttpSession session = request.getSession(false);
        if (session != null && session.getAttribute("user") instanceof String providerNo) {
            return providerNo;
        }
        return "";
    }

    private record WarningPeriod(boolean configured, int countbackMonths) {
    }

    private record PageResult(boolean restrictedRows, List<ConsultationRow> rows) {
    }
}
