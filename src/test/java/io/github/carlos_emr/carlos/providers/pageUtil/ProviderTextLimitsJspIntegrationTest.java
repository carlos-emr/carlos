/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.providers.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import io.github.carlos_emr.carlos.web.admin.ProviderPreferencesUIBean;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What a provider sees after trying to save an appointment quick link. */
@Tag("integration")
class ProviderTextLimitsJspIntegrationTest {
    private static final String LINK_ROUTE = "/WEB-INF/jsp/test-link.jsp";
    private static final String LINK_PAGE = "/WEB-INF/jsp/provider/providerPreferenceQuickLinksAction.jsp";
    private static final String LONGEST_ADDRESS = "https://example.invalid/" + "a".repeat(231);

    private static final ProviderPreferenceDao preferences = mock(ProviderPreferenceDao.class);
    private static ProviderPreference preference;
    private static volatile Object refusalKey;

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_pref"), eq("w"), isNull())).thenReturn(true);
        when(preferences.find("999997")).thenAnswer(call -> preference);

        server = JspRenderServer.builder(directory)
                .jsp(LINK_PAGE)
                .file(LINK_ROUTE, "<% pageContext.forward(\"/quickLink\"); %>")
                .servlet("/quickLink", new HttpServlet() {
                    @Override
                    protected void service(HttpServletRequest request, HttpServletResponse response)
                            throws ServletException, IOException {
                        request.getRequestDispatcher(LINK_PAGE).forward(request, response);
                        refusalKey = request.getAttribute(RefusalNotice.KEY_ATTRIBUTE);
                    }
                })
                // Its DAOs are static; the copy in this server must not reach other test classes.
                .isolateClass(ProviderPreferencesUIBean.class)
                .grantRole("doctor", "x", security)
                .bean(ProviderPreferenceDao.class, preferences)
                .bean(EFormDao.class, mock(EFormDao.class))
                .bean(EncounterFormDao.class, mock(EncounterFormDao.class))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void startWithoutQuickLinks() {
        preference = new ProviderPreference();
        preference.setProviderNo("999997");
        refusalKey = null;
        clearInvocations(preferences);
    }

    private static JspRenderServer.RenderedPage send(JspRenderServer.Request request) throws Exception {
        return request.post().render(setup -> {
            setup.getSession().setAttribute("userrole", "doctor");
            setup.getSession().setAttribute("user", "999997");
            LoggedInInfo login = new LoggedInInfo();
            Provider provider = new Provider();
            provider.setProviderNo("999997");
            login.setLoggedInProvider(provider);
            LoggedInInfo.setLoggedInInfoIntoSession(setup.getSession(), login);
        });
    }

    private static JspRenderServer.RenderedPage addLink(String name, String url) throws Exception {
        return send(server.request(LINK_ROUTE).parameter("action", "add").parameter("name", name).parameter("url", url));
    }

    @Test
    void shouldAddNoQuickLink_whenItsNameOrAddressIsTooLong() throws Exception {
        for (String[] link : new String[][] {{"FAKE link", LONGEST_ADDRESS + "a"}, {"n".repeat(65), "/provider/new"}}) {
            refusalKey = null;

            assertThat(addLink(link[0], link[1]).status()).isEqualTo(400);

            assertThat(refusalKey).isEqualTo("provider.providerpreference.js.quickLinkTooLong");
            assertThat(preference.getAppointmentScreenQuickLinks()).isEmpty();
        }
        verify(preferences, never()).merge(any());
    }

    @Test
    void shouldExplainWhyHttpsIsRequired_whenAQuickLinkSendsAHealthNumberOffSite() throws Exception {
        String url = "http://example.invalid/?hin=${demographicHin}";

        assertThat(addLink("FAKE link", url).status()).isEqualTo(400);

        assertThat(refusalKey).isEqualTo("provider.providerpreference.js.quickLinkHttpsRequired");
        assertThat(preference.getAppointmentScreenQuickLinks()).isEmpty();
        verify(preferences, never()).merge(any());
    }

    @Test
    void shouldAddTheWholeQuickLink_whenItFits() throws Exception {
        assertThat(addLink("n".repeat(64), LONGEST_ADDRESS).status()).isEqualTo(302);

        assertThat(preference.getAppointmentScreenQuickLinks()).singleElement()
                .satisfies(link -> assertThat(link.getUrl()).isEqualTo(LONGEST_ADDRESS));
        verify(preferences).merge(preference);
    }
}
