/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;

import java.io.UnsupportedEncodingException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.function.Executable;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Shared FAKE fixtures for the Schedule Workspace unit tests (#7452): a signed-in provider, request
 * and session wiring, a settings builder with the loader's defaults, and a fixed clock. Not a test
 * class itself; its name keeps it out of Surefire's discovery.
 *
 * @since 2026-12-21
 */
final class ScheduleWorkspaceFixtures {

    /** The signed-in provider in every test (the devcontainer's FAKE carlosdoc number). */
    static final String SELF = "999998";
    /** Another FAKE provider. */
    static final String OTHER = "999997";
    /** A third FAKE provider. */
    static final String THIRD = "999996";
    /** The fixed "today" of every test clock. */
    static final LocalDate TODAY = LocalDate.of(2026, 12, 21);
    /** The context path every request carries. */
    static final String CONTEXT = "/carlos";

    private static final ObjectMapper JSON = new ObjectMapper();

    private ScheduleWorkspaceFixtures() {
    }

    /** @return a clock fixed at noon on {@link #TODAY} in the JVM's zone */
    static Clock clock() {
        ZoneId zone = ZoneId.systemDefault();
        return Clock.fixed(TODAY.atTime(12, 0).atZone(zone).toInstant(), zone);
    }

    /** @return a clock fixed at noon UTC on {@link #TODAY}, for code that only reads the date */
    static Clock utcClock() {
        return Clock.fixed(TODAY.atTime(12, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
    }

    /**
     * @param providerNo the provider number
     * @return a signed-in FAKE provider
     */
    static LoggedInInfo loggedIn(String providerNo) {
        LoggedInInfo info = new LoggedInInfo();
        info.setLoggedInProvider(provider(providerNo, "FAKE-First", "FAKE-Doctor", "1"));
        return info;
    }

    /**
     * @param providerNo the number
     * @param first      the first name
     * @param last       the last name
     * @param status     {@code 1} for active
     * @return a FAKE provider row
     */
    static Provider provider(String providerNo, String first, String last, String status) {
        Provider provider = new Provider(providerNo);
        provider.setFirstName(first);
        provider.setLastName(last);
        provider.setStatus(status);
        return provider;
    }

    /**
     * @param method the HTTP method
     * @param info   the signed-in provider to put in the session, or {@code null} for no session
     * @return a request under {@link #CONTEXT}
     */
    static MockHttpServletRequest request(String method, LoggedInInfo info) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, CONTEXT + "/schedule/workspace");
        request.setContextPath(CONTEXT);
        request.setPreferredLocales(java.util.List.of(Locale.ENGLISH));
        if (info != null) {
            MockHttpSession session = new MockHttpSession();
            LoggedInInfo.setLoggedInInfoIntoSession(session, info);
            request.setSession(session);
        }
        return request;
    }

    /**
     * Runs a step on a server whose own locale writes numbers with Arabic-Indic digits. The caller's test
     * holds {@code @ResourceLock("java.util.Locale.default")}.
     *
     * @param step what to run
     * @throws Throwable from the step
     */
    static void withArabicDigits(Executable step) throws Throwable {
        Locale before = Locale.getDefault(Locale.Category.FORMAT);
        Locale.setDefault(Locale.Category.FORMAT, Locale.forLanguageTag("ar-EG-u-nu-arab"));
        try {
            step.execute();
        } finally {
            Locale.setDefault(Locale.Category.FORMAT, before);
        }
    }

    /**
     * Gives the login the ER clerk role, whose schedule never opens in the workspace.
     *
     * @param security the mocked manager
     */
    static void erClerk(SecurityInfoManager security) {
        Secuserrole role = new Secuserrole();
        role.setRoleName("er_clerk");
        when(security.getRoles(any())).thenReturn(java.util.List.of(role));
    }

    /**
     * Grants one privilege without a patient, as the workspace asks for every view-level right. A mock runs
     * no default method, so both forms of the question are answered.
     *
     * @param security  the mocked manager
     * @param object    the security object
     * @param privilege {@code r} or {@code w}
     */
    static void grant(SecurityInfoManager security, String object, String privilege) {
        when(security.hasPrivilege(any(), eq(object), eq(privilege), isNull())).thenReturn(true);
        when(security.hasPrivilegeOrThrow(any(), eq(object), eq(privilege), isNull())).thenReturn(true);
    }

    /**
     * @param response a written response
     * @return its JSON body as a map
     */
    static Map<String, Object> json(MockHttpServletResponse response) {
        try {
            return JSON.readValue(response.getContentAsString(), new TypeReference<>() {
            });
        } catch (UnsupportedEncodingException | com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new AssertionError("response is not JSON", e);
        }
    }

    /** @return the shared Jackson mapper */
    static ObjectMapper mapper() {
        return JSON;
    }

    /**
     * @param info  the caller
     * @param mode  the view
     * @param start the first date
     * @param days  how many dates
     * @return a validated day, week, month or timeline request with no zoom, all providers off
     */
    static ScheduleWorkspaceRequest range(LoggedInInfo info, ScheduleWorkspaceMode mode, LocalDate start, int days) {
        return new ScheduleWorkspaceRequest(info, mode, start, start.plusDays(days), null, null, true, false,
                Locale.ENGLISH);
    }

    /** @return a settings builder holding the loader's defaults */
    static SettingsBuilder settings() {
        return new SettingsBuilder();
    }

    /** Builds {@link ScheduleWorkspaceSettings} from the loader's defaults, changing only what a test names. */
    static final class SettingsBuilder {
        private int startHour = 8;
        private int endHour = 18;
        private int everyMin = 15;
        private String group = ScheduleWorkspaceSettings.DEFAULT_GROUP;
        private boolean showTypeWithReason;
        private boolean receptionistAltView;
        private boolean showShortLetters;
        private boolean showAlertBadge;
        private boolean showNotesBadge;
        private boolean showEncounterLink = true;
        private boolean daySheetButton;
        private boolean eformInAppointment;
        private boolean doctorColour;
        private boolean multisites;
        private String billRegion = "ON";
        private ScheduleWorkspaceSettings.ScreenLinks screenLinks = ScheduleWorkspaceSettings.ScreenLinks.NONE;
        private String navigationMode = "popup";
        private String resourceBaseUrl = "";
        private int patientNameLength;
        private int longNameLength = 11;

        SettingsBuilder hours(int start, int end) {
            this.startHour = start;
            this.endHour = end;
            return this;
        }

        SettingsBuilder everyMin(int minutes) {
            this.everyMin = minutes;
            return this;
        }

        SettingsBuilder group(String value) {
            this.group = value;
            return this;
        }

        SettingsBuilder showTypeWithReason() {
            this.showTypeWithReason = true;
            return this;
        }

        SettingsBuilder receptionistAltView() {
            this.receptionistAltView = true;
            return this;
        }

        SettingsBuilder showShortLetters() {
            this.showShortLetters = true;
            return this;
        }

        SettingsBuilder badges() {
            this.showAlertBadge = true;
            this.showNotesBadge = true;
            return this;
        }

        SettingsBuilder hideEncounterLink() {
            this.showEncounterLink = false;
            return this;
        }

        SettingsBuilder daySheetButton() {
            this.daySheetButton = true;
            return this;
        }

        SettingsBuilder eformInAppointment() {
            this.eformInAppointment = true;
            return this;
        }

        SettingsBuilder doctorColour() {
            this.doctorColour = true;
            return this;
        }

        SettingsBuilder multisites() {
            this.multisites = true;
            return this;
        }

        SettingsBuilder billRegion(String region) {
            this.billRegion = region;
            return this;
        }

        SettingsBuilder navigationMode(String mode) {
            this.navigationMode = mode;
            return this;
        }

        SettingsBuilder resourceBaseUrl(String url) {
            this.resourceBaseUrl = url;
            return this;
        }

        SettingsBuilder nameLengths(int patient, int clinicLong) {
            this.patientNameLength = patient;
            this.longNameLength = clinicLong;
            return this;
        }

        SettingsBuilder screenLinks(ScheduleWorkspaceSettings.ScreenLinks links) {
            this.screenLinks = links;
            return this;
        }

        ScheduleWorkspaceSettings build() {
            return new ScheduleWorkspaceSettings(startHour, endHour, everyMin, group, patientNameLength,
                    longNameLength, true, false, true,
                    receptionistAltView, showTypeWithReason, showShortLetters, showAlertBadge, showNotesBadge,
                    showEncounterLink, true, daySheetButton, eformInAppointment, doctorColour, multisites,
                    billRegion, "", 0, true, screenLinks, navigationMode, resourceBaseUrl);
        }
    }
}
