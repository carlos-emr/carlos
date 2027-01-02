/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.daos.security.SecobjprivilegeDao;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

@Tag("integration")
@Tag("casemgmt")
@Tag("web")
@Isolated("The shared JSP server installs a process-wide SpringUtils bean factory")
class CppPanelPreferencesJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/casemgmt/viewNotes.jsp";
    private static final String FIRST = "999991";
    private static final String SECOND = "999992";
    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static UserPropertyDAO preferences;

    @BeforeAll
    static void startServer() throws Exception {
        preferences = mock(UserPropertyDAO.class);
        server = JspRenderServer.builder(directory)
                .jsp(PAGE)
                .grantRole("doctor", "x")
                .bean(SecobjprivilegeDao.class, mock(SecobjprivilegeDao.class))
                .bean(UserPropertyDAO.class, preferences)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void resetPreferences() {
        reset(preferences);
    }

    @Test
    void shouldReadNoPreferences_whenThereAreNoNotes() throws Exception {
        assertThat(render(FIRST, "SocHistory", List.of()).select("li.cpp")).isEmpty();
        verifyNoInteractions(preferences);
    }

    @Test
    void shouldReadBothPreferencesOncePerNonemptyPanel_andObserveTheCurrentProviderOnEveryRender() throws Exception {
        List<CaseManagementNote> notes = IntStream.rangeClosed(1, 20).mapToObj(CppPanelPreferencesJspIntegrationTest::note).toList();
        UserProperty yes = new UserProperty();
        yes.setValue("yes");
        UserProperty no = new UserProperty();
        no.setValue("no");
        when(preferences.getProviderPropertiesAsMap(FIRST)).thenReturn(Map.of(UserProperty.CPP_SINGLE_LINE, "no"));
        when(preferences.getProviderPropertiesAsMap(SECOND)).thenReturn(Map.of(UserProperty.CPP_SINGLE_LINE, "yes"));
        when(preferences.getProp(FIRST, UserProperty.CPP_SINGLE_LINE)).thenReturn(yes).thenReturn(no);
        when(preferences.getProp(SECOND, UserProperty.CPP_SINGLE_LINE)).thenReturn(no);

        assertPanel(FIRST, notes, true);
        assertPanel(SECOND, notes, false);
        assertPanel(FIRST, notes, false);
    }

    @Test
    void shouldReadEachPopulatedPanelOnce_whenTwoProvidersRenderChartsConcurrently() throws Exception {
        List<String> issues = List.of("SocHistory", "MedHistory", "FamHistory", "Concerns",
                "RiskFactors", "Reminders", "OMeds");
        CountDownLatch bothProviders = new CountDownLatch(2);
        when(preferences.getProviderPropertiesAsMap(anyString())).thenReturn(Map.of());
        when(preferences.getProp(anyString(), eq(UserProperty.CPP_SINGLE_LINE))).thenAnswer(call -> {
            bothProviders.countDown();
            assertThat(bothProviders.await(15, TimeUnit.SECONDS)).as("both chart renders reached the DAO").isTrue();
            UserProperty row = new UserProperty();
            row.setValue(FIRST.equals(call.getArgument(0, String.class)) ? "yes" : "no");
            return row;
        });

        try (var charts = Executors.newFixedThreadPool(2)) {
            var firstChart = charts.submit(() -> renderChartPanels(FIRST, issues, 1000, true));
            var secondChart = charts.submit(() -> renderChartPanels(SECOND, issues, 2000, false));
            assertThat(firstChart.get(60, TimeUnit.SECONDS)).isEqualTo(140);
            assertThat(secondChart.get(60, TimeUnit.SECONDS)).isEqualTo(140);
        }
        for (String provider : List.of(FIRST, SECOND)) {
            verify(preferences, times(issues.size())).getProviderPropertiesAsMap(provider);
            verify(preferences, times(issues.size())).getProp(provider, UserProperty.CPP_SINGLE_LINE);
        }
        verifyNoMoreInteractions(preferences);
    }

    private static int renderChartPanels(String provider, List<String> issues, int firstId, boolean singleLine)
            throws Exception {
        int renderedNotes = 0;
        for (String issue : issues) {
            int start = firstId + renderedNotes;
            List<CaseManagementNote> notes = IntStream.range(start, start + 20)
                    .mapToObj(CppPanelPreferencesJspIntegrationTest::note).toList();
            assertPanelRows(render(provider, issue, notes), notes, singleLine);
            renderedNotes += notes.size();
        }
        return renderedNotes;
    }

    @Test
    void shouldUseTheApplicationDefault_whenTheProviderHasNoRow() throws Exception {
        String key = "echart.cpp.single_line";
        CarlosProperties config = CarlosProperties.getInstance();
        Object previous = config.setProperty(key, "true");
        try {
            when(preferences.getProviderPropertiesAsMap(FIRST)).thenReturn(Map.of());
            when(preferences.getProp(FIRST, UserProperty.CPP_SINGLE_LINE)).thenReturn(null, new UserProperty());
            assertPanel(FIRST, List.of(note(1)), true);
            assertPanel(FIRST, List.of(note(1)), false);
        } finally {
            if (previous == null) {
                config.remove(key);
            } else {
                config.put(key, previous);
            }
        }
    }

    private static CaseManagementNote note(int id) {
        CaseManagementNote note = new CaseManagementNote();
        note.setId((long) id);
        note.setNote("Line " + id + "\nSecond line");
        note.setEditors(List.of());
        note.setIssues(Set.of());
        return note;
    }

    private void assertPanel(String provider, List<CaseManagementNote> notes, boolean singleLine) throws Exception {
        assertPanelRows(render(provider, "SocHistory", notes), notes, singleLine);
        verify(preferences).getProviderPropertiesAsMap(provider);
        verify(preferences).getProp(provider, UserProperty.CPP_SINGLE_LINE);
        verifyNoMoreInteractions(preferences);
        clearInvocations(preferences);
    }

    private static void assertPanelRows(Document panel, List<CaseManagementNote> notes, boolean singleLine) {
        assertThat(panel.select("li.cpp")).hasSize(notes.size());
        for (CaseManagementNote note : notes) {
            var line = panel.getElementById("listNote" + note.getId());
            assertThat(line).isNotNull();
            assertThat(line.text()).isEqualTo("Line " + note.getId() + (singleLine ? "..." : " Second line"));
        }
    }

    private static Document render(String provider, String issue, List<CaseManagementNote> notes) throws Exception {
        return server.request(PAGE)
                .parameter("demographicNo", "1001")
                .parameter("issue_code", issue)
                .parameter("cmd", issue)
                .render(request -> {
                    request.getSession().setAttribute("userrole", "doctor");
                    request.getSession().setAttribute("user", provider);
                    LoggedInInfo login = new LoggedInInfo();
                    login.setLoggedInProvider(new Provider(provider));
                    LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
                    request.setAttribute("Notes", notes);
                    request.setAttribute("NoteExts", List.of());
                    request.setAttribute("cppIssue", "1;" + issue);
                    request.setAttribute(CppBoxViewModel.ATTRIBUTE, CppBoxViewModel.assemble(
                            request, login, notes, List.of(), null, null, null, "1;" + issue, preferences));
                }).assertOk().document();
    }
}
