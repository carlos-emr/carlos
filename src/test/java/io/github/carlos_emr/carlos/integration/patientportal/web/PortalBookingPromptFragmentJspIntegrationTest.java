/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.file.Path;
import java.util.Locale;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Renders the shared patient portal booking box ({@code demographic/portalBookingPrompt.jsp}), which
 * Edit Appointment and the master record include, with the portal switched off and on.
 *
 * <p>With the portal off, the default for a clinic that does not use it, the box's first request to
 * {@code /demographic/portalBookingPrompt} is answered 503 {@code portal_not_configured}, so every
 * Edit Appointment opened by a doctor logged a failed request. The fragment now renders nothing
 * then, by the same {@code PatientPortalSettings.isConfigured()} test the action makes. The user
 * here holds every privilege the fragment checks, so only the portal switch decides.
 */
@Tag("integration")
@Tag("portal")
class PortalBookingPromptFragmentJspIntegrationTest {

    private static final String FRAGMENT = "/WEB-INF/jsp/demographic/portalBookingPrompt.jsp";
    private static final String ENABLED_KEY = "patient_portal.enabled";
    private static final String PATIENT = "1001";
    private static final String PROVIDER = "999998";
    private static final String BOX = "section[data-portal-booking]";

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    /** The raw switch value before this class, null when the key was absent. */
    private static Object enabledBefore;

    @BeforeAll
    static void startServer() throws Exception {
        enabledBefore = CarlosProperties.getInstance().get(ENABLED_KEY);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), anyString())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), anyInt())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .jsp(FRAGMENT)
                .grantRole("doctor", "x", security)
                .start();
    }

    @AfterEach
    void restoreSwitch() {
        setSwitch(enabledBefore);
    }

    @AfterAll
    static void stopServer() throws Exception {
        try {
            if (server != null) {
                server.close();
            }
        } finally {
            setSwitch(enabledBefore);
        }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "false", "FALSE", " false "})
    void shouldRenderNoBookingBox_whenThePortalIsSwitchedOff(String enabled) throws Exception {
        setSwitch(enabled);

        JspRenderServer.RenderedPage page = render();

        assertThat(page.document().select(BOX)).isEmpty();
        // Nothing the box's script would read is on the page, so nothing asks the route.
        assertThat(page.body()).doesNotContain("portalBookingPrompt");
    }

    @Test
    void shouldRenderTheBookingBox_whenThePortalIsSwitchedOn() throws Exception {
        setSwitch("true");

        JspRenderServer.RenderedPage page = render();

        Element box = page.document().selectFirst(BOX);
        assertThat(box).isNotNull();
        assertThat(box.attr("data-patient")).isEqualTo(PATIENT);
        assertThat(box.attr("data-endpoint")).endsWith("/demographic/portalBookingPrompt");
    }

    private static JspRenderServer.RenderedPage render() throws Exception {
        return server.request(FRAGMENT)
                .parameter("portalBookingPatient", PATIENT)
                .render(PortalBookingPromptFragmentJspIntegrationTest::signIn)
                .assertOk();
    }

    private static void signIn(HttpServletRequest request) {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", PROVIDER);
        LoggedInInfo login = new LoggedInInfo();
        login.setLoggedInProvider(new Provider(PROVIDER));
        login.setLocale(Locale.ENGLISH);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
    }

    /** Sets the raw switch value, or removes the key for {@code null}. */
    private static void setSwitch(Object value) {
        CarlosProperties properties = CarlosProperties.getInstance();
        if (value == null) {
            properties.remove(ENABLED_KEY);
        } else {
            properties.put(ENABLED_KEY, value);
        }
    }
}
