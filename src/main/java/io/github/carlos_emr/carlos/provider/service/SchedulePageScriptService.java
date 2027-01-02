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
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/schedulePage.js.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.util.Locale;
import java.util.Objects;

import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Builds the legacy schedule day-sheet script payload served by {@code /provider/ViewSchedulePageJs}
 * by prepending a JSON configuration object to the static {@code /js/provider/schedulePage.js} file.
 *
 * @since 2026-12-31
 */
@Service
public class SchedulePageScriptService {

    static final String SCRIPT_RESOURCE_PATH = "/js/provider/schedulePage.js";

    private static final ObjectMapper JSON = JsonMapper.builder().build();

    private final UserPropertyDAO userPropertyDao;

    /**
     * Creates the service.
     *
     * @param userPropertyDao UserPropertyDAO used to resolve schedule navigation preferences
     */
    public SchedulePageScriptService(UserPropertyDAO userPropertyDao) {
        this.userPropertyDao = userPropertyDao;
    }

    /**
     * Builds the per-user JavaScript payload as UTF-8 bytes.
     *
     * @param servletContext ServletContext supplying the static {@code schedulePage.js} asset
     * @param request        HttpServletRequest for context path and session expiry notice
     * @param user           LoggedInInfo signed-in provider
     * @param locale         Locale for localized schedule messages
     * @return byte[] UTF-8 encoded JavaScript body
     * @throws IOException if the static script asset cannot be read or serialized
     */
    public byte[] render(ServletContext servletContext, HttpServletRequest request, LoggedInInfo user, Locale locale)
            throws IOException {
        String staticScript = readStaticScript(servletContext);
        SchedulePageConfig config = buildConfig(request, user, locale);
        String json = JSON.writeValueAsString(config)
                .replace("<", "\\u003c")
                .replace("\u2028", "\\u2028")
                .replace("\u2029", "\\u2029");
        String payload = "window.carlosSchedulePageConfig = " + json + ";\n" + staticScript;
        return payload.getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Computes the per-user configuration serialized before {@code schedulePage.js}.
     *
     * @param request HttpServletRequest for context path and session expiry attribute
     * @param user    LoggedInInfo signed-in provider
     * @param locale  Locale for localized schedule alerts and labels
     * @return SchedulePageConfig immutable configuration object
     */
    public SchedulePageConfig buildConfig(HttpServletRequest request, LoggedInInfo user, Locale locale) {
        Locale effectiveLocale = locale != null ? locale : Locale.getDefault();
        String providerNo = user != null ? user.getLoggedInProviderNo() : null;
        if (providerNo == null && request.getSession(false) != null) {
            Object sessionUser = request.getSession(false).getAttribute("user");
            providerNo = sessionUser == null ? null : String.valueOf(sessionUser);
        }

        String scheduleNavigationMode = UserProperty.SCHEDULE_NAVIGATION_MODE_POPUP;
        if (providerNo != null) {
            UserProperty tabProp = userPropertyDao.getProp(providerNo, UserProperty.ENCOUNTER_OPEN_IN_TAB);
            UserProperty navProp = userPropertyDao.getProp(providerNo, UserProperty.SCHEDULE_NAVIGATION_MODE);
            String savedMode = navProp != null ? navProp.getValue() : null;
            scheduleNavigationMode = UserProperty.resolveScheduleNavigationMode(
                    savedMode,
                    tabProp != null && "yes".equalsIgnoreCase(tabProp.getValue()));
        }
        boolean openEncounterInTab = UserProperty.SCHEDULE_NAVIGATION_MODE_TAB.equals(scheduleNavigationMode);

        HttpSession session = request.getSession(false);
        String expiredDays = "";
        if (session != null && session.getAttribute("expired_days") != null) {
            expiredDays = String.valueOf(session.getAttribute("expired_days")).trim();
        }
        String accountExpiringWithDaysMsg = "";
        if (!expiredDays.isEmpty()) {
            String pattern = LocaleUtils.getMessage(effectiveLocale, "provider.changePassword.msgAccountExpiringWithDays");
            accountExpiringWithDaysMsg = new MessageFormat(pattern, effectiveLocale).format(new Object[]{expiredDays});
        }

        return new SchedulePageConfig(
                Objects.toString(request.getContextPath(), ""),
                openEncounterInTab,
                scheduleNavigationMode,
                expiredDays,
                accountExpiringWithDaysMsg,
                LocaleUtils.getMessage(effectiveLocale, "provider.providerchangepassword.title"),
                LocaleUtils.getMessage(effectiveLocale, "provider.appointmentProviderAdminDay.multiplierError"),
                LocaleUtils.getMessage(effectiveLocale, "provider.appointmentProviderAdminDay.confirmBooking"),
                LocaleUtils.getMessage(effectiveLocale, "provider.appointmentProviderAdminDay.sameDay"),
                LocaleUtils.getMessage(effectiveLocale, "provider.appointmentProviderAdminDay.sameWeek"),
                LocaleUtils.getMessage(effectiveLocale, "provider.appointmentProviderAdminDay.confirmOnCall"),
                LocaleUtils.getMessage(effectiveLocale, "provider.appointmentProviderAdminDay.apptProvider"),
                LocaleUtils.getMessage(effectiveLocale, "global.oscarRx"),
                LocaleUtils.getMessage(effectiveLocale, "provider.appointmentProviderAdminDay.onUnbilled"),
                LocaleUtils.getMessage(effectiveLocale, "provider.appointmentProviderAdminDay.statusUpdateError"));
    }

    private static String readStaticScript(ServletContext servletContext) throws IOException {
        if (servletContext == null) {
            throw new IOException("ServletContext unavailable for " + SCRIPT_RESOURCE_PATH);
        }
        try (InputStream stream = servletContext.getResourceAsStream(SCRIPT_RESOURCE_PATH)) {
            if (stream == null) {
                throw new IOException("Missing static script resource: " + SCRIPT_RESOURCE_PATH);
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /**
     * Serialized configuration consumed by {@code /js/provider/schedulePage.js}.
     *
     * @param contextPath                application context path
     * @param openEncounterInTab         whether encounters open in a tab
     * @param scheduleNavigationMode     resolved mode ({@code popup}, {@code tab}, or {@code focused})
     * @param expiredDays                trimmed password expiry days remaining, or empty
     * @param accountExpiringWithDaysMsg formatted expiry warning message, or empty
     * @param changePasswordLabel        label for the change-password button
     * @param multiplierErrorMsg         alert text for invalid quick-jump multiplier
     * @param confirmBookingMsg          confirm text for booking
     * @param sameDayMsg                 alert text for same-day rule
     * @param sameWeekMsg                alert text for same-week rule
     * @param confirmOnCallMsg           confirm text for on-call booking
     * @param apptProviderWindowName     popup window name for appointment provider
     * @param oscarRxWindowPrefix        prefix for Rx popup window name
     * @param onUnbilledConfirmMessage   confirm text for unbilling
     * @param statusUpdateErrorMessage   alert text when AJAX status update fails
     */
    public record SchedulePageConfig(
            String contextPath,
            boolean openEncounterInTab,
            String scheduleNavigationMode,
            String expiredDays,
            String accountExpiringWithDaysMsg,
            String changePasswordLabel,
            String multiplierErrorMsg,
            String confirmBookingMsg,
            String sameDayMsg,
            String sameWeekMsg,
            String confirmOnCallMsg,
            String apptProviderWindowName,
            String oscarRxWindowPrefix,
            String onUnbilledConfirmMessage,
            String statusUpdateErrorMessage) {
    }
}
