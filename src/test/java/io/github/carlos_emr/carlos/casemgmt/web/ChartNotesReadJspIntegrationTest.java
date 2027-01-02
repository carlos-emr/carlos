/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.demographic.NamedPatientAccess;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsSourceFieldPresenceResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartCalculatorResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferences;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SelectedRoleAccess;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.file.Path;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Exercise the compatibility address through the real page servlet, including Jasper's handling of errors. */
@Tag("integration")
@Tag("casemgmt")
class ChartNotesReadJspIntegrationTest {
    private static final String ADDRESS = "/casemgmt/ViewChartNotes";
    private static final String PROVIDER = "999998";
    private static final DemographicManager demographics = mock(DemographicManager.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_eChart"), eq("r"), isNull())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), eq(101))).thenReturn(true);
        EchartDisplayPreferenceResolver preferences = mock(EchartDisplayPreferenceResolver.class);
        when(preferences.resolve(PROVIDER)).thenReturn(EchartDisplayPreferences.defaults());
        ProgramManager2 programs = mock(ProgramManager2.class);
        EchartCalculatorResolver calculators = new EchartCalculatorResolver(mock(SystemPreferencesDao.class));
        SystemPreferencesDao systemPreferences = mock(SystemPreferencesDao.class);
        SelectedRoleAccess selectedRoles = mock(SelectedRoleAccess.class);
        when(selectedRoles.allows(any(), eq("doctor"), any(), eq("_casemgmt.notes"), eq("r"))).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .controller(ChartWindowController.class, () -> new ChartWindowController(
                        new NamedPatientAccess(security), security, mock(NoteBrowserViewModelAssembler.class),
                        selectedRoles, demographics, programs, calculators, preferences, systemPreferences,
                        mock(GroupNoteCopies.class)))
                .grantRole("doctor", "x", security)
                .bean(DemographicManager.class, demographics)
                .bean(ProgramManager2.class, programs)
                .bean(EchartDisplayPreferenceResolver.class, preferences)
                .bean(CdsSourceFieldPresenceResolver.class, mock(CdsSourceFieldPresenceResolver.class))
                .bean(EchartCalculatorResolver.class, calculators)
                .bean(SystemPreferencesDao.class, systemPreferences)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) server.close();
    }

    @AfterEach
    void forgetReads() {
        reset(demographics);
    }

    @Test
    void shouldRedirectBeforeReadingThePatientOrConsent_whenTheSelectedRoleCannotOpenNotes() throws Exception {
        var page = server.open(ADDRESS).parameter("demographicNo", "101")
                .render(request -> {
                    signIn(request);
                    request.getSession().setAttribute("userrole", "receptionist");
                });

        assertThat(page.status()).isEqualTo(302);
        assertThat(page.header("Location")).hasValue(JspRenderServer.CONTEXT_PATH + "/securityError?type=_casemgmt.notes");
        verifyNoInteractions(demographics);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldShowTheMvcRefusal_whenThePatientOrConsentReadIsRefused(boolean consent) throws Exception {
        SecurityException refusal = new SecurityException("FAKE chart read refused");
        if (consent) {
            when(demographics.getDemographicExt(any(), eq(101), eq("informedConsent"))).thenThrow(refusal);
        } else {
            when(demographics.getDemographic(any(), eq(101))).thenThrow(refusal);
        }

        var page = server.open(ADDRESS).parameter("demographicNo", "101")
                .render(ChartNotesReadJspIntegrationTest::signIn);

        verify(demographics).getDemographic(any(), eq(101));
        verify(demographics, consent ? times(1) : never())
                .getDemographicExt(any(), eq(101), eq("informedConsent"));
        assertThat(page.status()).isEqualTo(403);
        assertThat(page.document().select("#carlos-permission-denied")).hasSize(1);
        assertThat(page.document().select("#incident-reference code")).hasSize(1);
        assertThat(page.document().select("form[name=caseManagementViewForm]")).isEmpty();
        assertThat(page.body()).doesNotContain(refusal.getMessage());
    }

    @Test
    void shouldKeepAnUnrelatedFailureAsAServerError() throws Exception {
        when(demographics.getDemographic(any(), eq(101))).thenThrow(new IllegalStateException("FAKE read failed"));

        var page = server.open(ADDRESS).parameter("demographic_no", "101")
                .render(ChartNotesReadJspIntegrationTest::signIn);

        verify(demographics).getDemographic(any(), eq(101));
        assertThat(page.status()).isEqualTo(500);
    }

    @ParameterizedTest
    @ValueSource(strings = {"demographic_no", "demographicNo"})
    void shouldRenderBothFormsWithTheCanonicalRequestPatient(String alias) throws Exception {
        var page = server.open(ADDRESS).parameter(alias, "00101")
                .render(ChartNotesReadJspIntegrationTest::signIn).assertOk();

        assertThat(page.document().select("form[name=caseManagementViewForm] input[name=demographicNo]"))
                .extracting(Element::val).containsExactly("101");
        assertThat(page.document().select("form[name=caseManagementEntryForm] input[name=demographicNo]"))
                .extracting(Element::val).containsExactly("101");
        verify(demographics).getDemographic(any(), eq(101));
        verify(demographics).getDemographicExt(any(), eq(101), eq("informedConsent"));
    }

    @ParameterizedTest
    @CsvSource({",", "demographic_no,invalid", "demographicNo,0", "demographicNo,-1",
            "demographicNo,9999999999", "demographicNo,''"})
    void shouldRejectAMissingOrMalformedPatientBeforeReading(String alias, String patient) throws Exception {
        var request = server.open(ADDRESS);
        if (alias != null) request.parameter(alias, patient);
        var page = request.render(ChartNotesReadJspIntegrationTest::signIn);

        assertThat(page.status()).isEqualTo(400);
        verifyNoInteractions(demographics);
    }

    @Test
    void shouldUseTheSuppliedNotesModelEvenWhenThereAreNoRows() throws Exception {
        var page = server.request("/WEB-INF/jsp/casemgmt/ChartNotes.jsp")
                .parameter("demographicNo", "101")
                .render(request -> {
                    signIn(request);
                    ChartNotesPatient supplied = new ChartNotesPatient(101, null, null);
                    request.setAttribute("chartNotesPatient", supplied);
                    request.setAttribute("page", ChartNotesViewModel.assemble(
                            request, LoggedInInfo.getLoggedInInfoFromSession(request), "101", supplied,
                            demographics, mock(ProgramManager2.class),
                            new EchartCalculatorResolver(mock(SystemPreferencesDao.class)),
                            null, mock(SystemPreferencesDao.class)));
                }).assertOk();

        assertThat(page.document().select("form[name=caseManagementEntryForm] input[name=demographicNo]"))
                .extracting(Element::val).containsExactly("101");
        verifyNoInteractions(demographics);
    }

    @Test
    void shouldRefreshARequestedPatientsNotes_whenTheModelNamesAnotherPatient() throws Exception {
        var page = server.request("/WEB-INF/jsp/casemgmt/ChartNotes.jsp")
                .parameter("demographic_no", "101")
                .render(request -> {
                    signIn(request);
                    ChartNotesPatient stale = new ChartNotesPatient(202, null, null);
                    request.setAttribute("chartNotesPatient", stale);
                    request.setAttribute("page", ChartNotesViewModel.assemble(
                            request, LoggedInInfo.getLoggedInInfoFromSession(request), "101", stale,
                            demographics, mock(ProgramManager2.class),
                            new EchartCalculatorResolver(mock(SystemPreferencesDao.class)),
                            null, mock(SystemPreferencesDao.class)));
                }).assertOk();

        assertThat(page.document().select("form[name=caseManagementEntryForm] input[name=demographicNo]"))
                .extracting(Element::val).containsExactly("101");
        verify(demographics).getDemographic(any(), eq(101));
        verify(demographics).getDemographicExt(any(), eq(101), eq("informedConsent"));
    }

    private static void signIn(HttpServletRequest request) {
        var session = request.getSession();
        session.setAttribute("userrole", "doctor");
        session.setAttribute("user", PROVIDER);
        session.setAttribute("casemgmt_DemoNo", "202");
        LoggedInInfo login = new LoggedInInfo();
        login.setLoggedInProvider(new Provider(PROVIDER));
        LoggedInInfo.setLoggedInInfoIntoSession(session, login);
    }
}
