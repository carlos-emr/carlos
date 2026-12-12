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
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), anyString())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        try (var server = JspRenderServer.builder(directory).jsp(JSP).bean(SecurityInfoManager.class, security).start()) {
            properties.remove(key);
            var off = render(server);
            properties.setProperty(key, " FALSE ");
            var falseValue = render(server);
            properties.setProperty(key, "true");
            var enabled = render(server);
            String captures = System.getenv("CARLOS_PORTAL_PROMPT_RENDER_DIR");
            if (captures != null) {
                Path output = Path.of(captures);
                Files.createDirectories(output);
                Files.writeString(output.resolve("portal-off.html"), off.body());
                Files.writeString(output.resolve("portal-enabled.html"), enabled.body());
            }
            assertThat(off.body()).doesNotContain("data-portal-booking", "portalBookingPrompt.js", "csrfTokenFetch.js");
            assertThat(falseValue.body()).doesNotContain("data-portal-booking", "portalBookingPrompt.js");
            assertThat(enabled.document().select("[data-portal-booking]")).hasSize(1);
            assertThat(enabled.body()).contains("portalBookingPrompt.js", "/demographic/portalBookingPrompt");

            when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(false);
            assertThat(render(server).body()).doesNotContain("data-portal-booking", "portalBookingPrompt.js");
        } finally {
            if (prior == null) properties.remove(key); else properties.put(key, prior);
        }
    }

    private static JspRenderServer.RenderedPage render(JspRenderServer server) throws Exception {
        return server.request(JSP).parameter("portalBookingPatient", "42").render(request -> {
            var login = new LoggedInInfo();
            login.setLoggedInProvider(new Provider("FAKE"));
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        }).assertOk();
    }
}
