/**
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
 *
 * Modifications by CARLOS Contributors, 2026.
 * Derived from WEB-INF/jsp/demographic/demographicappthistory.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.AppointmentStatusDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.AppointmentArchive;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.LookupList;
import io.github.carlos_emr.carlos.commn.model.LookupListItem;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles {@link DemographicApptHistoryViewModel} after the controller authorizes access to the patient.
 *
 * <p>Checks {@code _appointment} read privilege before calling {@link AppointmentManager} so a refused user
 * receives a {@link SecurityException} (HTTP 403) instead of an uncaught {@code RuntimeException} (DEF-045).</p>
 *
 * @since 2027-01-01
 */
@Service
public class DemographicApptHistoryViewModelAssembler {

    private static final int MAX_PAGE_SIZE = 1000;

    private final SecurityInfoManager securityInfoManager;
    private final DemographicManager demographicManager;
    private final AppointmentManager appointmentManager;
    private final ProviderDataDao providerDataDao;
    private final AppointmentStatusDao appointmentStatusDao;
    private final LookupListManager lookupListManager;
    private final SiteDao siteDao;

    /**
     * Creates an assembler for the patient appointment history window.
     *
     * @param securityInfoManager SecurityInfoManager to check {@code _appointment} read privilege
     * @param demographicManager DemographicManager to load the authorized patient banner
     * @param appointmentManager AppointmentManager to read appointment history rows
     * @param providerDataDao ProviderDataDao to resolve provider display names
     * @param appointmentStatusDao AppointmentStatusDao to resolve status descriptions
     * @param lookupListManager LookupListManager to resolve reason codes
     * @param siteDao SiteDao to resolve multisite labels and colours
     */
    public DemographicApptHistoryViewModelAssembler(
            SecurityInfoManager securityInfoManager,
            DemographicManager demographicManager,
            AppointmentManager appointmentManager,
            ProviderDataDao providerDataDao,
            AppointmentStatusDao appointmentStatusDao,
            LookupListManager lookupListManager,
            SiteDao siteDao) {
        this.securityInfoManager = securityInfoManager;
        this.demographicManager = demographicManager;
        this.appointmentManager = appointmentManager;
        this.providerDataDao = providerDataDao;
        this.appointmentStatusDao = appointmentStatusDao;
        this.lookupListManager = lookupListManager;
        this.siteDao = siteDao;
    }

    /**
     * Builds the appointment history view model for an already authorized patient.
     *
     * @param request HttpServletRequest supplying pagination, sort, and deleted flags
     * @param user LoggedInInfo for the authenticated provider
     * @param canonicalPatient String validated canonical positive patient identifier
     * @return DemographicApptHistoryViewModel ready for rendering
     * @throws SecurityException if the user lacks {@code _appointment} read privilege
     */
    public DemographicApptHistoryViewModel assemble(
            HttpServletRequest request,
            LoggedInInfo user,
            String canonicalPatient) {
        if (!securityInfoManager.hasPrivilege(user, "_appointment", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_appointment)");
        }
        String ctx = request.getContextPath();
        Locale locale = request.getLocale();
        String naText = LocaleUtils.getMessage(locale, "global.na");

        int offset = Math.max(0, parseIntOrDefault(request.getParameter("limit1"), 0));
        int pageSize = Math.min(MAX_PAGE_SIZE, Math.max(1, parseIntOrDefault(request.getParameter("limit2"), MAX_PAGE_SIZE)));
        boolean showDeleted = "true".equals(request.getParameter("deleted"));
        String orderBy = StringUtils.defaultString(request.getParameter("orderby"));
        String dbOperation = StringUtils.defaultString(request.getParameter("dboperation"));
        String strLimit1 = String.valueOf(offset);
        String strLimit2 = String.valueOf(pageSize);

        Demographic patient = demographicManager.getDemographic(user, canonicalPatient);
        String lastName = patient != null ? StringUtils.defaultString(patient.getLastName()) : "";
        String firstName = patient != null ? StringUtils.defaultString(patient.getFirstName()) : "";

        Map<Integer, LookupListItem> reasonCodesMap = loadReasonCodes(user);
        boolean multisitesEnabled = IsPropertiesOn.isMultisitesEnable();
        Map<String, String[]> siteBgColor = multisitesEnabled ? loadSiteColors() : Map.of();

        int demoId = Integer.parseInt(canonicalPatient);
        List<Object> appointmentList;
        if (!showDeleted) {
            List<Appointment> active = appointmentManager.getAppointmentHistoryWithoutDeleted(
                    user, demoId, offset, pageSize);
            appointmentList = active == null ? null : new ArrayList<>(active);
        } else {
            appointmentList = appointmentManager.getAppointmentHistoryWithDeleted(
                    user, demoId, offset, pageSize);
        }

        List<DemographicApptHistoryViewModel.Row> rows = new ArrayList<>();
        int nItems = 0;
        if (appointmentList != null) {
            for (Object obj : appointmentList) {
                boolean deleted = false;
                Appointment appointment = null;
                if (obj instanceof Appointment activeAppt) {
                    appointment = activeAppt;
                } else if (obj instanceof AppointmentArchive archive) {
                    appointment = new Appointment();
                    BeanUtils.copyProperties(archive, appointment);
                    appointment.setId(archive.getAppointmentNo());
                    deleted = true;
                }
                if (appointment == null || appointment.getId() == null) {
                    continue;
                }
                if (nItems >= pageSize) {
                    break;
                }
                nItems++;

                ProviderData provider = providerDataDao.findByProviderNo(appointment.getProviderNo());
                AppointmentStatus status = appointmentStatusDao.findByStatus(appointment.getStatus());
                String reasonText = buildReasonText(appointment, reasonCodesMap);
                String providerName = provider == null ? null
                        : (provider.getLastName() == null ? naText : provider.getLastName()) + ","
                        + (provider.getFirstName() == null ? naText : provider.getFirstName());
                String remarks = StringUtils.defaultString(appointment.getRemarks());
                String comments = deriveComments(appointment.getStatus());
                String siteColor = "";
                String siteLabel = "";
                if (multisitesEnabled) {
                    String[] info = siteBgColor.get(appointment.getLocation());
                    siteColor = info != null && info.length > 0 ? StringUtils.defaultString(info[0]) : "";
                    siteLabel = info != null && info.length > 1
                            ? StringUtils.defaultString(info[1])
                            : StringUtils.defaultString(appointment.getLocation());
                }
                String apptNo = appointment.getId().toString();
                String editUrl = ctx + LocalAddress.of("/appointment/editappointment")
                        .with("demographic_no", canonicalPatient)
                        .with("appointment_no", apptNo)
                        .with("dboperation", "search")
                        .toString();

                rows.add(new DemographicApptHistoryViewModel.Row(
                        apptNo,
                        provider != null ? StringUtils.defaultString(provider.getId()) : "",
                        editUrl,
                        appointment.getAppointmentDate() != null ? appointment.getAppointmentDate().toString() : "",
                        formatTime(appointment.getStartTime()),
                        formatTime(appointment.getEndTime()),
                        status != null ? StringUtils.defaultString(status.getDescription()) : "",
                        StringUtils.defaultString(appointment.getType()),
                        reasonText,
                        providerName,
                        provider == null,
                        remarks,
                        comments,
                        deleted,
                        siteColor,
                        siteLabel));
            }
        }

        int prevOffset = offset - pageSize;
        int nextOffset = offset + pageSize;
        String prevPageUrl = LocalAddress.of("DemographicApptHistory")
                .with("demographic_no", canonicalPatient)
                .with("dboperation", dbOperation)
                .with("orderby", orderBy)
                .with("limit1", String.valueOf(prevOffset))
                .with("limit2", strLimit2)
                .toString();
        String nextPageUrl = LocalAddress.of("DemographicApptHistory")
                .with("demographic_no", canonicalPatient)
                .with("dboperation", dbOperation)
                .with("orderby", orderBy)
                .with("limit1", String.valueOf(nextOffset))
                .with("limit2", strLimit2)
                .toString();
        String toggleDeletedUrl = ctx + LocalAddress.of("/demographic/DemographicApptHistory")
                .with("demographic_no", canonicalPatient)
                .with("orderby", orderBy)
                .with("dboperation", "appt_history_w_deleted")
                .with("limit1", strLimit1)
                .with("limit2", strLimit2)
                .with("deleted", "true")
                .toString();
        String toggleNotDeletedUrl = ctx + LocalAddress.of("/demographic/DemographicApptHistory")
                .with("demographic_no", canonicalPatient)
                .with("orderby", orderBy)
                .with("dboperation", "appt_history")
                .with("limit1", strLimit1)
                .with("limit2", strLimit2)
                .toString();

        return new DemographicApptHistoryViewModel(
                canonicalPatient,
                lastName,
                firstName,
                showDeleted,
                multisitesEnabled,
                prevOffset >= 0,
                nItems >= pageSize,
                prevPageUrl,
                nextPageUrl,
                toggleDeletedUrl,
                toggleNotDeletedUrl,
                appointmentList == null,
                rows);
    }

    private Map<Integer, LookupListItem> loadReasonCodes(LoggedInInfo user) {
        LookupList reasonCodes = lookupListManager.findLookupListByName(user, "reasonCode");
        Map<Integer, LookupListItem> result = new HashMap<>();
        if (reasonCodes != null && reasonCodes.getItems() != null) {
            for (LookupListItem item : reasonCodes.getItems()) {
                result.put(item.getId(), item);
            }
        }
        return result;
    }

    private Map<String, String[]> loadSiteColors() {
        Map<String, String[]> result = new HashMap<>();
        List<Site> sites = siteDao.getAllActiveSites();
        if (sites != null) {
            for (Site site : sites) {
                result.put(site.getName(), new String[]{site.getBgColor(), site.getShortName()});
            }
        }
        return result;
    }

    private static String buildReasonText(Appointment appointment, Map<Integer, LookupListItem> reasonCodesMap) {
        String label = null;
        if (appointment.getReasonCode() != null) {
            LookupListItem item = reasonCodesMap.get(appointment.getReasonCode());
            if (item != null && item.getLabel() != null) {
                label = item.getLabel().trim();
            }
        }
        String reason = appointment.getReason();
        boolean hasLabel = StringUtils.isNotEmpty(label);
        boolean hasReason = StringUtils.isNotEmpty(reason);
        if (hasLabel && hasReason) {
            return label + " - " + reason;
        }
        if (hasLabel) {
            return label;
        }
        return hasReason ? reason : "";
    }

    private static String deriveComments(String status) {
        if (status == null) {
            return "";
        }
        if (status.startsWith("N")) {
            return "No Show";
        }
        if (status.startsWith("C")) {
            return "Cancelled";
        }
        return "";
    }

    private static String formatTime(Object time) {
        if (time == null) {
            return "";
        }
        String value = time.toString();
        return value.length() >= 5 ? value.substring(0, 5) : value;
    }

    private static int parseIntOrDefault(String raw, int fallback) {
        if (raw == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }
}
