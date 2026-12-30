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

import io.github.carlos_emr.carlos.casemgmt.model.ProviderExt;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderExtDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.test.web.StrutsRouteServlet;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import io.github.carlos_emr.carlos.web.admin.ProviderPreferencesUIBean;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ResourceBundle;
import org.apache.struts2.ServletActionContext;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What a provider sees after trying to save a text signature or an appointment quick link. */
@Tag("integration")
class ProviderTextLimitsJspIntegrationTest {
    private static final String SIGNATURE_ROUTE = "/WEB-INF/jsp/test-signature.jsp";
    private static final String LINK_ROUTE = "/WEB-INF/jsp/test-link.jsp";
    private static final String LINK_PAGE = "/WEB-INF/jsp/provider/providerPreferenceQuickLinksAction.jsp";
    private static final String LONGEST_ADDRESS = "https://example.invalid/" + "a".repeat(231);

    private static final ProviderExtDao signatures = mock(ProviderExtDao.class);
    private static final ProviderPreferenceDao preferences = mock(ProviderPreferenceDao.class);
    private static final ProviderExt stored = new ProviderExt();
    private static ProviderPreference preference;
    private static volatile Object refusalKey;

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_pref"), eq("w"), isNull())).thenReturn(true);
        when(signatures.find("999997")).thenReturn(stored);
        when(preferences.find("999997")).thenAnswer(call -> preference);

        server = JspRenderServer.builder(directory)
                .jsp(StrutsRouteServlet.results("struts-provider.xml", "EnterSignature").values().toArray(String[]::new))
                .jsp(LINK_PAGE)
                .file(SIGNATURE_ROUTE, "<% pageContext.forward(\"/EnterSignature\"); %>")
                .file(LINK_ROUTE, "<% pageContext.forward(\"/quickLink\"); %>")
                .servlet("/EnterSignature", new StrutsRouteServlet("struts-provider.xml", "EnterSignature", () -> {
                    ProEditSignature2Action action = new ProEditSignature2Action();
                    action.setSignature(ServletActionContext.getRequest().getParameter("signature"));
                    return action;
                }))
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
                .bean(ProviderExtDao.class, signatures)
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
    void startFromTheStoredTexts() {
        stored.setSignature("FAKE stored signature");
        preference = new ProviderPreference();
        preference.setProviderNo("999997");
        refusalKey = null;
        clearInvocations(signatures, preferences);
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
    void shouldKeepTheTypedSignatureOnTheForm_whenItIsTooLong() throws Exception {
        String typed = "FAKE " + "s".repeat(251);

        JspRenderServer.RenderedPage page = send(server.request(SIGNATURE_ROUTE).parameter("signature", typed));

        assertThat(page.status()).isEqualTo(400);
        Document form = page.document();
        assertThat(form.select("[role=alert]").text())
                .isEqualTo(ResourceBundle.getBundle("oscarResources").getString("provider.editSignature.msgTooLong"));
        assertThat(form.select("form[action$=/EnterSignature] input[name=signature]").val()).isEqualTo(typed);
        assertThat(stored.getSignature()).isEqualTo("FAKE stored signature");
        verify(signatures, never()).merge(any());
    }

    @Test
    void shouldStoreTheWholeSignature_whenItFits() throws Exception {
        String typed = "FAKE " + "\uD83D\uDE00".repeat(250);

        send(server.request(SIGNATURE_ROUTE).parameter("signature", typed)).assertOk();

        assertThat(stored.getSignature()).isEqualTo(typed);
        verify(signatures).merge(stored);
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
