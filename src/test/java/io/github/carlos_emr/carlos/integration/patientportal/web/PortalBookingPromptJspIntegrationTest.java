/* SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.integration.patientportal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalSettings;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Path;
import java.nio.file.Files;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Renders the actual shared fragment with the real portal switch and synthetic patient access. */
@Tag("integration")
class PortalBookingPromptJspIntegrationTest {
    private static final String JSP = "/WEB-INF/jsp/demographic/portalBookingPrompt.jsp";
    @TempDir Path directory;

    @Test
    void shouldOmitBookingRequests_whenPortalIsOffAndPreserveAuthorizedEnabledPanel() throws Exception {
        var properties = CarlosProperties.getInstance();
        String key = PatientPortalSettings.ENABLED_KEY;
        Object prior = properties.get(key);
        Object priorRegion = properties.get("billregion");
        String province = System.getenv("CARLOS_PORTAL_PROMPT_RENDER_PROVINCE");
        String invocation = System.getenv("CARLOS_PORTAL_PROMPT_RENDER_INVOCATION");
        if (province != null || invocation != null) {
            assertThat(province).isIn("ON", "BC");
            assertThat(invocation).matches("[0-9a-f]{32}");
        }
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), anyString())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        if (province != null) {
            properties.setProperty("billregion", province);
        }
        try (var server = JspRenderServer.builder(directory).jsp(JSP).bean(SecurityInfoManager.class, security).start()) {
            properties.remove(key);
            var off = render(server, province);
            properties.setProperty(key, " FALSE ");
            var falseValue = render(server, province);
            properties.setProperty(key, "true");
            var enabled = render(server, province);
            assertThat(off.body()).doesNotContain("data-portal-booking", "portalBookingPrompt.js", "csrfTokenFetch.js");
            assertThat(falseValue.body()).doesNotContain("data-portal-booking", "portalBookingPrompt.js");
            assertThat(enabled.document().select("[data-portal-booking]")).hasSize(1);
            assertThat(enabled.body()).contains("portalBookingPrompt.js", "/demographic/portalBookingPrompt");

            when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(false);
            assertThat(render(server, province).body()).doesNotContain("data-portal-booking", "portalBookingPrompt.js");
            String captures = System.getenv("CARLOS_PORTAL_PROMPT_RENDER_DIR");
            if (captures != null) {
                Path output = Files.createDirectories(Path.of(captures));
                String marker = invocation == null ? "" : "<!-- portal-booking-render " + invocation + " " + province + " ";
                Files.writeString(output.resolve("portal-off.html"), marker.isEmpty() ? off.body() : marker + "off -->\n" + off.body());
                Files.writeString(output.resolve("portal-enabled.html"), marker.isEmpty() ? enabled.body() : marker + "enabled -->\n" + enabled.body());
            }
        } finally {
            if (prior == null) {
                properties.remove(key);
            } else {
                properties.put(key, prior);
            }
            if (province != null) {
                if (priorRegion == null) {
                    properties.remove("billregion");
                } else {
                    properties.put("billregion", priorRegion);
                }
            }
        }
    }

    private static JspRenderServer.RenderedPage render(JspRenderServer server, String province) throws Exception {
        return server.request(JSP).parameter("portalBookingPatient", "42").render(request -> {
            if (province != null) {
                assertThat(CarlosProperties.getInstance().getProperty("billregion")).isEqualTo(province);
            }
            var login = new LoggedInInfo();
            login.setLoggedInProvider(new Provider("FAKE"));
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        }).assertOk();
    }
}
