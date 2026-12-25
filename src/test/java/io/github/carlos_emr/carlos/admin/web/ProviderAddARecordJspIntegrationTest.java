/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.admin.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.dao.BillCenterDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicNbrDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderBillCenterDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderBillCenter;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.struts2.ActionContext;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Add a Provider Record from the rendered form through the real action to the page that saves, with
 * the results the shipped Struts mapping names.
 */
@Tag("integration")
@Tag("admin")
class ProviderAddARecordJspIntegrationTest {
    private static final String FORM = "/WEB-INF/jsp/admin/provideraddarecordhtm.jsp";
    private static final String ROUTE = "/WEB-INF/jsp/test-route.jsp";
    private static final String ADDED = "Successful Addition of a Provider Record.";

    private static final List<Provider> saved = new ArrayList<>();
    private static boolean billCentreFails;

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static Object previousLogDao;
    private String cookie;

    @BeforeAll
    static void startServer() throws Exception {
        ProviderDao providers = mock(ProviderDao.class);
        when(providers.providerExists(any())).thenAnswer(call -> saved.stream()
                .anyMatch(provider -> provider.getProviderNo().equals(call.getArgument(0))));
        doAnswer(call -> saved.add(call.getArgument(0))).when(providers).saveProvider(any());

        ProviderBillCenterDao billCentres = mock(ProviderBillCenterDao.class);
        doAnswer(call -> {
            if (billCentreFails) {
                throw new IllegalStateException("FAKE bill centre failure");
            }
            return null;
        }).when(billCentres).persist(any(ProviderBillCenter.class));

        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);

        previousLogDao = ReflectionTestUtils.getField(LogAction.class, "oscarLogDao");
        ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", mock(OscarLogDao.class));

        server = JspRenderServer.builder(directory)
                .jsp(FORM, "/WEB-INF/jsp/admin/provideraddarecord.jsp", "/WEB-INF/jsp/common/phoneFormError.jsp",
                        "/WEB-INF/jsp/common/formSubmissionRefused.jsp")
                .jsp(results().values().toArray(String[]::new))
                .file(ROUTE, "<% pageContext.forward(\"/admin/ProviderAddARecord\"); %>")
                .servlet("/admin/ProviderAddARecord", new Route())
                .grantRole("admin", "x", security)
                .bean(ProviderDao.class, providers)
                .bean(ProviderSiteDao.class, mock(ProviderSiteDao.class))
                .bean(ProviderArchiveDao.class, mock(ProviderArchiveDao.class))
                .bean(ProviderDataDao.class, mock(ProviderDataDao.class))
                .bean(ProviderBillCenterDao.class, billCentres)
                .bean(BillCenterDao.class, mock(BillCenterDao.class))
                .bean(ClinicNbrDao.class, mock(ClinicNbrDao.class))
                .bean(LookupListManager.class, mock(LookupListManager.class))
                .bean(PhoneOriginalDao.class, mock(PhoneOriginalDao.class))
                .bean(UserAdminTargetValidator.class, mock(UserAdminTargetValidator.class))
                .bean(PlatformTransactionManager.class, new RecordingTransactionManager())
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", previousLogDao);
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void startWithNothing() {
        saved.clear();
        billCentreFails = false;
    }

    /** The result pages of the route in the shipped Struts configuration. */
    private static Map<String, String> results() throws IOException {
        String struts = Files.readString(Path.of("src/main/webapp/WEB-INF/classes/struts-admin.xml"));
        String action = struts.substring(struts.indexOf("<action name=\"admin/ProviderAddARecord\""));
        Matcher result = Pattern.compile("<result name=\"(\\w+)\">([^<]+)</result>")
                .matcher(action.substring(0, action.indexOf("</action>")));
        Map<String, String> pages = new LinkedHashMap<>();
        while (result.find()) {
            pages.put(result.group(1), result.group(2));
        }
        return pages;
    }

    /** What Struts does with the request: runs the action and forwards to the page its result names. */
    private static final class Route extends HttpServlet {
        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response)
                throws ServletException, IOException {
            ActionContext.of().withServletRequest(request).withServletResponse(response).bind();
            try {
                String result = new ProviderAddARecord2Action().execute();
                if (!"none".equals(result)) {
                    request.getRequestDispatcher(results().get(result)).forward(request, response);
                }
            } catch (ServletException | IOException | RuntimeException failure) {
                throw failure;
            } catch (Exception failure) {
                throw new ServletException(failure);
            } finally {
                ActionContext.clear();
            }
        }
    }

    /** Sends a request in this test's own browser session. */
    private JspRenderServer.RenderedPage send(JspRenderServer.Request request) throws Exception {
        if (cookie != null) {
            request.header("Cookie", cookie);
        }
        return request.render(setup -> {
            setup.getSession().setAttribute("userrole", "admin");
            setup.getSession().setAttribute("user", "999998");
            cookie = "JSESSIONID=" + setup.getSession().getId();
        });
    }

    private Map<String, String> openForm() throws Exception {
        Map<String, String> fields = fields(send(server.request(FORM)).assertOk().document(), "form[name=searchprovider]");
        fields.put("provider_no", "990001");
        fields.put("last_name", "FAKE-Last");
        fields.put("first_name", "FAKE-First");
        fields.put("provider_type", "doctor");
        return fields;
    }

    private static Map<String, String> fields(Document page, String form) {
        Map<String, String> fields = new LinkedHashMap<>();
        page.select(form + " input[name]:not([type=radio]):not([type=submit])")
                .forEach(input -> fields.put(input.attr("name"), input.val()));
        // The fixture has no CSRFGuard, so the token field of the phone page has no name.
        fields.remove("");
        return fields;
    }

    private JspRenderServer.RenderedPage post(Map<String, String> fields) throws Exception {
        JspRenderServer.Request request = server.request(ROUTE).post();
        fields.forEach(request::parameter);
        return send(request);
    }

    @Test
    void shouldAddOneProvider_whenTheSameFormArrivesTwice() throws Exception {
        CarlosProperties properties = CarlosProperties.getInstance();
        String before = properties.getProperty("AUTO_GENERATE_PROVIDER_NO", "");
        properties.setProperty("AUTO_GENERATE_PROVIDER_NO", "true");
        try {
            Map<String, String> form = openForm();

            assertThat(post(form).assertOk().document().select("h1").text()).isEqualTo(ADDED);
            assertThat(post(form).assertOk().document().select("h1").text()).isEqualTo(ADDED);

            assertThat(saved).hasSize(1);
        } finally {
            properties.setProperty("AUTO_GENERATE_PROVIDER_NO", before);
        }
    }

    @Test
    void shouldConfirmTheRepeat_whenTheNumberWasChosenByHand() throws Exception {
        Map<String, String> form = openForm();

        post(form).assertOk();

        assertThat(post(form).assertOk().document().select("h1").text()).isEqualTo(ADDED);
        assertThat(saved).extracting(Provider::getProviderNo).containsExactly("990001");
    }

    @Test
    void shouldAddAnotherProvider_fromANewForm() throws Exception {
        post(openForm()).assertOk();
        Map<String, String> next = openForm();
        next.put("provider_no", "990002");

        assertThat(post(next).assertOk().document().select("h1").text()).isEqualTo(ADDED);
        assertThat(saved).extracting(Provider::getProviderNo).containsExactly("990001", "990002");
    }

    @Test
    void shouldAcceptTheSameFormAgain_whenItsNumberWasInUse() throws Exception {
        post(openForm()).assertOk();
        Map<String, String> form = openForm();

        assertThat(post(form).assertOk().document().select("h2").text()).isEqualTo("Provider No already in use.");
        form.put("provider_no", "990002");

        assertThat(post(form).assertOk().document().select("h1").text()).isEqualTo(ADDED);
        assertThat(saved).extracting(Provider::getProviderNo).containsExactly("990001", "990002");
    }

    @Test
    void shouldAddOneProvider_whenTheCorrectedPhoneFormArrivesTwice() throws Exception {
        Map<String, String> form = openForm();
        form.put("phone", "604-555-0123 (desk)");
        JspRenderServer.RenderedPage refused = post(form);
        assertThat(refused.status()).isEqualTo(400);
        assertThat(saved).isEmpty();

        Map<String, String> corrected = fields(refused.document(), "form");
        assertThat(corrected).containsEntry(FormSubmissionGuard.PARAMETER, form.get(FormSubmissionGuard.PARAMETER));
        corrected.put("phone", "604-555-0123");

        assertThat(post(corrected).assertOk().document().select("h1").text()).isEqualTo(ADDED);
        assertThat(post(corrected).assertOk().document().select("h1").text()).isEqualTo(ADDED);
        assertThat(saved).hasSize(1);
    }

    /** Going back and entering the next provider in the saved form must not be reported as saved. */
    @Test
    void shouldSayNothingWasSaved_whenASavedFormReturnsWithOtherEntries() throws Exception {
        Map<String, String> form = openForm();
        post(form).assertOk();
        form.put("provider_no", "990002");
        form.put("last_name", "FAKE-Other");

        JspRenderServer.RenderedPage answer = post(form);

        assertThat(answer.status()).isEqualTo(409);
        assertThat(answer.document().select("#formSubmissionRefused").text()).contains("Nothing was saved.");
        assertThat(saved).extracting(Provider::getProviderNo).containsExactly("990001");
    }

    @Test
    void shouldAskToCheckTheRecord_whenTheFirstSaveStoppedHalfway() throws Exception {
        Map<String, String> form = openForm();
        billCentreFails = true;
        assertThat(post(form).body()).doesNotContain(ADDED);
        billCentreFails = false;

        JspRenderServer.RenderedPage answer = post(form);

        assertThat(answer.status()).isEqualTo(409);
        assertThat(answer.document().select("#formSubmissionRefused").text()).contains("could not be confirmed");
        assertThat(saved).hasSize(1);
    }

    @Test
    void shouldAddTheProvider_whenAnOlderPageSendsNoToken() throws Exception {
        Map<String, String> form = openForm();
        form.remove(FormSubmissionGuard.PARAMETER);

        assertThat(post(form).assertOk().document().select("h1").text()).isEqualTo(ADDED);
        assertThat(saved).hasSize(1);
    }
}
