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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.DateFormatUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestExtDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequestExt;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.commn.model.enumerator.ConsultationRequestExtKey;
import io.github.carlos_emr.carlos.consultation.dto.ConsultationListRow;
import io.github.carlos_emr.carlos.consultation.dto.ConsultationNameFormat;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.CarlosDemographicConsultationsViewModel.ConsultationRow;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.provider.dto.ProviderSummaryDTO;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Assembles {@link CarlosDemographicConsultationsViewModel} for {@code DisplayDemographicConsultationRequests.jsp}
 * using constructor-injected managers and DAOs.
 *
 * @since 2027-01-02
 */
@Component
public class CarlosDemographicConsultationsViewModelAssembler {

    private static final Logger logger = MiscUtils.getLogger();
    private static final String NO_SPECIALIST = "N/A";
    private static final String STATUS_KEY_PREFIX =
            "encounter.oscarConsultationRequest.DisplayDemographicConsultationRequests.";
    private static final String URGENCY_KEY_PREFIX =
            "encounter.oscarConsultationRequest.ConsultationFormRequest.";

    private final DemographicManager demographicManager;
    private final ProviderDataDao providerDataDao;
    private final ProviderDao providerDao;
    private final ConsultationRequestDao consultationRequestDao;
    private final ConsultationRequestExtDao consultationRequestExtDao;

    /**
     * Constructs the assembler with required collaborators.
     *
     * @param demographicManager        DemographicManager patient lookup and read-access enforcement
     * @param providerDataDao           ProviderDataDao current provider team lookup
     * @param providerDao               ProviderDao requesting provider summary lookup
     * @param consultationRequestDao    ConsultationRequestDao consultation list row query
     * @param consultationRequestExtDao ConsultationRequestExtDao eReferral extension lookup
     */
    public CarlosDemographicConsultationsViewModelAssembler(
            DemographicManager demographicManager,
            ProviderDataDao providerDataDao,
            ProviderDao providerDao,
            ConsultationRequestDao consultationRequestDao,
            ConsultationRequestExtDao consultationRequestExtDao) {
        this.demographicManager = demographicManager;
        this.providerDataDao = providerDataDao;
        this.providerDao = providerDao;
        this.consultationRequestDao = consultationRequestDao;
        this.consultationRequestExtDao = consultationRequestExtDao;
    }

    /**
     * Assembles the patient consultation request list view model.
     *
     * @param request HttpServletRequest active request (used for context path and existing session fallback)
     * @param user    LoggedInInfo authenticated user
     * @param patient int positive patient demographic identifier
     * @return CarlosDemographicConsultationsViewModel immutable view model for rendering
     */
    public CarlosDemographicConsultationsViewModel assemble(
            HttpServletRequest request, LoggedInInfo user, int patient) {
        String providerNo = resolveProviderNo(request, user);
        ProviderData providerData = StringUtils.isEmpty(providerNo) ? null : providerDataDao.findByProviderNo(providerNo);
        String team = providerData == null ? "" : StringUtils.defaultString(providerData.getTeam());

        Demographic demographic = demographicManager.getDemographic(user, patient);
        String patientLastName = demographic == null ? "" : StringUtils.defaultString(demographic.getLastName());
        String patientFirstName = demographic == null ? "" : StringUtils.defaultString(demographic.getFirstName());
        String patientSex = demographic == null ? "" : StringUtils.defaultString(demographic.getSex());
        String patientAge = demographic == null ? "" : StringUtils.defaultString(demographic.getAge());

        String contextPath = StringUtils.defaultString(request.getContextPath());
        String demoParam = Integer.toString(patient);
        String newConsultUrl = contextPath + LocalAddress
                .of("/encounter/oscarConsultationRequest/ViewConsultationFormRequest")
                .with("de", demoParam)
                .with("teamVar", team);

        boolean loaded = true;
        List<ConsultationRow> viewRows = List.of();
        try {
            viewRows = loadRows(user, patient, contextPath, demoParam);
        } catch (Exception failure) {
            logger.error("Consultation list could not be loaded trace={}", LogSafe.exceptionTrace(failure));
            loaded = false;
        }

        return new CarlosDemographicConsultationsViewModel(
                patientLastName,
                patientFirstName,
                patientSex,
                patientAge,
                newConsultUrl,
                loaded,
                viewRows);
    }

    private List<ConsultationRow> loadRows(
            LoggedInInfo user, int patient, String contextPath, String demoParam) {
        List<ConsultationListRow> rows = consultationRequestDao.getConsultationListRows(patient);
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }

        Set<Integer> patientIds = new LinkedHashSet<>();
        for (ConsultationListRow row : rows) {
            if (row.demographicId() != null) {
                patientIds.add(row.demographicId());
            }
        }
        Map<Integer, String> names = demographicManager.getDemographicFormattedNames(user, patientIds);

        Set<String> requestingProviders = new LinkedHashSet<>();
        for (ConsultationListRow row : rows) {
            if (StringUtils.isNotEmpty(row.providerNo())) {
                requestingProviders.add(row.providerNo());
            }
        }
        Map<String, ProviderSummaryDTO> providers = requestingProviders.isEmpty()
                ? Map.of()
                : providerDao.getProviderSummariesByIds(requestingProviders);

        Map<Integer, Map<String, String>> extensions = new HashMap<>();
        List<Integer> requestIds = rows.stream().map(ConsultationListRow::id).toList();
        for (ConsultationRequestExt ext : consultationRequestExtDao.getConsultationRequestExts(requestIds)) {
            Map<String, String> values = extensions.computeIfAbsent(ext.getRequestId(), ignored -> new HashMap<>());
            // Retain the first value per key for the patient chart list, matching EctViewConsultationRequestsUtil.
            if (!values.containsKey(ext.getKey())) {
                values.put(ext.getKey(), ext.getValue());
            }
        }

        List<ConsultationRow> viewRows = new ArrayList<>(rows.size());
        for (ConsultationListRow row : rows) {
            Map<String, String> extras = extensions.getOrDefault(row.id(), Map.of());
            String serviceDesc = row.resolvedServiceId() == null ? "unknown" : row.serviceDescription();
            if (Integer.valueOf(0).equals(row.serviceId())) {
                serviceDesc = extras.get(ConsultationRequestExtKey.EREFERRAL_SERVICE.getKey());
            }
            String specialist = row.specialistId() == null
                    ? NO_SPECIALIST
                    : ConsultationNameFormat.lastCommaFirst(row.specialistLastName(), row.specialistFirstName());
            if (row.specialistId() == null && Integer.valueOf(0).equals(row.serviceId())) {
                specialist = extras.get(ConsultationRequestExtKey.EREFERRAL_DOCTOR.getKey());
            }
            String patientName = row.demographicId() == null ? "" : names.getOrDefault(row.demographicId(), "");
            if (!patientName.isEmpty() && StringUtils.isNotEmpty(row.patientAlias())) {
                patientName += " (" + row.patientAlias() + ")";
            }
            String mrpName = row.mrpNo() == null
                    ? NO_SPECIALIST
                    : row.mrpLastName() + ", " + row.mrpFirstName();
            ProviderSummaryDTO consultProvider = row.providerNo() == null ? null : providers.get(row.providerNo());
            String consultProviderName = consultProvider == null
                    ? ""
                    : consultProvider.getLastName() + ", " + consultProvider.getFirstName();
            String statusCode = StringUtils.defaultString(row.status());
            String urgencyCode = StringUtils.defaultString(row.urgency());
            String referralDate = row.referralDate() == null
                    ? ""
                    : DateFormatUtils.ISO_DATE_FORMAT.format(row.referralDate());
            String viewRequestUrl = contextPath + LocalAddress.of("/encounter/ViewRequest")
                    .with("de", demoParam)
                    .with("requestId", row.id());

            viewRows.add(new ConsultationRow(
                    statusCode,
                    statusKey(statusCode),
                    urgencyKey(urgencyCode),
                    patientName,
                    mrpName,
                    consultProviderName,
                    StringUtils.trimToEmpty(serviceDesc),
                    StringUtils.trimToEmpty(specialist),
                    referralDate,
                    viewRequestUrl));
        }
        return viewRows;
    }

    private static String statusKey(String status) {
        return switch (status) {
            case "1" -> STATUS_KEY_PREFIX + "msgNothingDone";
            case "2" -> STATUS_KEY_PREFIX + "msgSpecialistCall";
            case "3" -> STATUS_KEY_PREFIX + "msgPatCall";
            case "4" -> STATUS_KEY_PREFIX + "msgAppMade";
            case "5" -> STATUS_KEY_PREFIX + "msgBookCon";
            default -> "";
        };
    }

    private static String urgencyKey(String urgency) {
        return switch (urgency) {
            case "1" -> URGENCY_KEY_PREFIX + "msgUrgent";
            case "2" -> URGENCY_KEY_PREFIX + "msgNUrgent";
            case "3" -> URGENCY_KEY_PREFIX + "msgReturn";
            default -> "";
        };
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
}
