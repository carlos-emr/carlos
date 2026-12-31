/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider;

import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.appointment.service.AppointmentStatusTransitionService;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.providers.gate.AddStatusController;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Several modes of {@code provider/providercontrol} show nothing but another address. The container ignores the
 * status of an included address, so the page has to repeat it: a refused or failed save must not look like a success.
 */
@Tag("integration")
@DisplayName("provider/providercontrol: status of the included address")
class ProviderControlIncludedAnswerJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/provider/providercontrol.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    /** Stands in for four of the addresses that the page includes. */
    @PageController
    @PublicPage
    public static class Included extends PageSupport {
        @RequestMapping(path = "/provider/SaveDemographicAccessory", method = {RequestMethod.GET, RequestMethod.POST})
        public String fail() {
            throw new IllegalStateException("FAKE text of the failure");
        }

        @RequestMapping(path = "/provider/ViewProviderNewGroup", method = {RequestMethod.GET, RequestMethod.POST})
        public String refuse() {
            throw new SecurityException("missing required sec object (_admin)");
        }

        @RequestMapping(path = "/provider/ViewProviderUpdatePreference", method = RequestMethod.POST)
        public String showReasons(HttpServletResponse response) throws IOException {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            response.getWriter().write("FAKE phone number is too short");
            return NONE;
        }

        @RequestMapping(path = "/provider/ViewProviderDisplayMyGroup", method = {RequestMethod.GET, RequestMethod.POST})
        public String answer(HttpServletResponse response) throws IOException {
            response.getWriter().write("FAKE group");
            return NONE;
        }
    }

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        server = JspRenderServer.builder(directory).jsp(PAGE).controller(Included.class, Included::new)
                .controller(AddStatusController.class, () -> new AddStatusController(security))
                .bean(AppointmentStatusTransitionService.class, mock(AppointmentStatusTransitionService.class))
                .grantRole("doctor", "x", security).mapErrorPage().start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) server.close();
    }

    private static JspRenderServer.RenderedPage show(String mode) throws Exception {
        return answer(server.request(PAGE).post().parameter("displaymode", mode));
    }

    private static JspRenderServer.RenderedPage answer(JspRenderServer.Request page) throws Exception {
        return page.render(request -> {
            Provider provider = new Provider();
            provider.setProviderNo("999998");
            LoggedInInfo user = new LoggedInInfo();
            user.setLoggedInProvider(provider);
            HttpSession session = request.getSession();
            session.setAttribute("userrole", "doctor");
            session.setAttribute("user", "999998");
            LoggedInInfo.setLoggedInInfoIntoSession(session, user);
        });
    }

    @Test
    void shouldAnswerWithServerError_whenIncludedAddressFails() throws Exception {
        var page = show("savedemographicaccessory");

        assertThat(page.status()).isEqualTo(500);
        assertThat(page.body()).doesNotContain("FAKE text of the failure");
    }

    @Test
    void shouldAnswerWithForbidden_whenIncludedAddressRefuses() throws Exception {
        assertThat(show("newgroup").status()).isEqualTo(403);
    }

    @Test
    void shouldShowErrorPage_whenIncludedAddressRefusesMethod() throws Exception {
        var page = answer(server.request(PAGE).parameter("displaymode", "addstatus"));

        assertThat(page.status()).isEqualTo(405);
        assertThat(page.body()).isNotBlank();
    }

    @Test
    void shouldShowErrorPage_whenChangeOfStatusIsRefused() throws Exception {
        var page = show("addstatus");

        assertThat(page.status()).isEqualTo(400);
        assertThat(page.body()).isNotBlank();
    }

    @Test
    void shouldAnswerWithStatusAlone_whenScriptAsksForRefusedChange() throws Exception {
        var page = answer(server.request(PAGE).post().header("X-Requested-With", "XMLHttpRequest")
                .parameter("displaymode", "addstatus"));

        assertThat(page.status()).isEqualTo(400);
        assertThat(page.header("Content-Type").orElseThrow()).startsWith("text/plain");
        assertThat(page.body()).isBlank();
    }

    @Test
    void shouldKeepReasons_whenIncludedAddressRefusesForm() throws Exception {
        var page = show("updatepreference");

        assertThat(page.status()).isEqualTo(400);
        assertThat(page.body()).contains("FAKE phone number is too short");
    }

    @Test
    void shouldKeepTheAnswer_whenIncludedAddressSucceeds() throws Exception {
        var page = show("displaymygroup");

        assertThat(page.status()).isEqualTo(200);
        assertThat(page.body()).contains("FAKE group");
    }
}
