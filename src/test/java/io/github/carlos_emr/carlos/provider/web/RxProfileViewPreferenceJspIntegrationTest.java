/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.struts2.ActionContext;
import org.apache.struts2.ActionProxy;
import org.apache.struts2.ActionProxyFactory;
import org.apache.struts2.dispatcher.Dispatcher;
import org.apache.struts2.dispatcher.HttpParameters;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.AnnotationConfigUtils;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.GenericWebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

/**
 * The preference that chooses which drug profile links the prescription page shows, from the page
 * through Struts to the stored value and back. The page and the action agree only on the name of
 * the checkboxes, so each test posts the names the rendered page holds.
 */
@Tag("integration")
@Tag("provider")
@DisplayName("Rx profile view preference")
class RxProfileViewPreferenceJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/provider/setGenRxProfileViewProperty.jsp";
    private static final String PROVIDER = "999998";
    private static final String[] ALL_VIEWS = {"show_current", "show_all", "active", "inactive",
            "longterm_acute", "longterm_acute_inactive_external"};
    private static final UserPropertyDAO PROPERTIES = mock(UserPropertyDAO.class);
    private static final SecurityInfoManager SECURITY = mock(SecurityInfoManager.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private UserProperty stored;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory)
                .jsp(PAGE)
                .bean(ProviderManager2.class, mock(ProviderManager2.class))
                .bean(SecurityInfoManager.class, SECURITY)
                .bean(UserPropertyDAO.class, PROPERTIES)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void allowPreferences() {
        when(SECURITY.hasPrivilege(any(), eq("_pref"), any(), isNull())).thenReturn(true);
        when(PROPERTIES.getProp(PROVIDER, UserProperty.RX_PROFILE_VIEW)).thenAnswer(call -> stored);
        doAnswer(call -> stored = call.getArgument(0)).when(PROPERTIES).saveProp(any(UserProperty.class));
    }

    @AfterEach
    void forgetPreferences() {
        reset(PROPERTIES, SECURITY);
    }

    @Test
    void shouldStoreAndShowTickedViews_whenPreferenceFormIsSaved() throws Exception {
        Document form = open();

        save(form, "active", "longterm_acute");

        assertThat(stored.getValue()).isEqualTo(" active  longterm_acute ");
        assertThat(ticked(open())).containsExactly("active", "longterm_acute");
    }

    @Test
    void shouldReplaceStoredViews_whenPreferenceFormIsSavedAgain() throws Exception {
        store(" active  longterm_acute ");

        save(open(), "longterm_acute_inactive_external");

        assertThat(ticked(open())).containsExactly("longterm_acute_inactive_external");
    }

    /** Without a choice the prescription page shows every link, so the page shows every box ticked. */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  ", " unknown "})
    void shouldTickEveryView_whenNoViewIsStored(String value) throws Exception {
        store(value);

        assertThat(ticked(open())).containsExactly(ALL_VIEWS);
    }

    @Test
    void shouldTickEveryView_whenPreferenceWasNeverSaved() throws Exception {
        assertThat(ticked(open())).containsExactly(ALL_VIEWS);
    }

    private void store(String value) {
        stored = new UserProperty();
        stored.setProviderNo(PROVIDER);
        stored.setName(UserProperty.RX_PROFILE_VIEW);
        stored.setValue(value);
    }

    private static List<String> ticked(Document page) {
        return page.select("input[type=checkbox][checked]").eachAttr("value");
    }

    /** The page as the prescription page's "change profile view" link opens it. */
    private static Document open() throws Exception {
        MockHttpServletRequest request = request("GET");
        request.setParameter("method", "viewRxProfileView");
        ProviderProperty2Action action = run(request);
        return server.request(PAGE).render(page -> {
            page.getSession().setAttribute("user", PROVIDER);
            Collections.list(request.getAttributeNames()).stream().filter(name -> !name.startsWith("struts"))
                    .forEach(name -> page.setAttribute(name, request.getAttribute(name)));
            // Struts answers the page's EL from the action's properties.
            page.setAttribute("rxProfileViewProperty", action.getRxProfileViewProperty());
        }).assertOk().document();
    }

    /** Posts the form with only the named views ticked, as a browser sends it. */
    private static void save(Document page, String... views) throws Exception {
        Element form = page.selectFirst("form");
        assertThat(form.attr("action")).isEqualTo(JspRenderServer.CONTEXT_PATH + "/setProviderStaleDate");
        MockHttpServletRequest request = request("POST");
        form.select("input[type=hidden]").forEach(field -> request.setParameter(field.attr("name"), field.val()));
        for (String view : views) {
            Element box = form.selectFirst("input[type=checkbox][value=" + view + "]");
            request.addParameter(box.attr("name"), box.val());
        }
        run(request);
        assertThat(request.getAttribute("status")).isEqualTo("success");
    }

    private static MockHttpServletRequest request(String httpMethod) {
        MockHttpServletRequest request = new MockHttpServletRequest(httpMethod, "/carlos/setProviderStaleDate");
        request.setContextPath("/carlos");
        LoggedInInfo clinician = new LoggedInInfo();
        clinician.setLoggedInProvider(new Provider(PROVIDER));
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), clinician);
        return request;
    }

    /** Runs the packaged Struts action and its interceptors, without the result page. */
    private static ProviderProperty2Action run(MockHttpServletRequest request) throws Exception {
        GenericWebApplicationContext spring = new GenericWebApplicationContext();
        // The action fills its method table in a @PostConstruct method.
        AnnotationConfigUtils.registerAnnotationConfigProcessors(spring);
        spring.refresh();
        request.getServletContext().setAttribute(
                WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, spring);
        ClassLoader previous = Thread.currentThread().getContextClassLoader();
        URLClassLoader loader = new URLClassLoader(
                new URL[] {Path.of("src/main/webapp/WEB-INF/classes").toUri().toURL()}, previous);
        Thread.currentThread().setContextClassLoader(loader);
        Dispatcher dispatcher = new Dispatcher(request.getServletContext(), Map.of(
                "config", "struts-default.xml,struts-plugin.xml,struts.xml"));
        try {
            dispatcher.init();
            ActionContext context = ActionContext.of(new HashMap<>())
                    .withContainer(dispatcher.getContainer()).withServletContext(request.getServletContext())
                    .withServletRequest(request).withServletResponse(new MockHttpServletResponse())
                    .withSession(new HashMap<>())
                    .withParameters(HttpParameters.create(request.getParameterMap()).build());
            context.bind();
            ActionProxy proxy = dispatcher.getContainer().getInstance(ActionProxyFactory.class).createActionProxy(
                    "/", "setProviderStaleDate", null, context.getContextMap(), false, true);
            assertThat(proxy.execute()).isEqualTo("genRxProfileView");
            return (ProviderProperty2Action) proxy.getAction();
        } finally {
            dispatcher.cleanup();
            Dispatcher.clearInstance();
            ActionContext.clear();
            Thread.currentThread().setContextClassLoader(previous);
            loader.close();
            spring.close();
        }
    }
}
