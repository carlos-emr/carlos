/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.smart.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.demographic.cdsimport.web.CdsImportMaintenanceFilter;
import io.github.carlos_emr.carlos.integration.smart.model.SmartLaunchContext;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartScopeParser;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartDirectOneIdVerifier;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mobile.MobileBrowser;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.FilterChain;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.stream.Collectors;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.owasp.csrfguard.CsrfGuard;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Lets the filter prepare the SMART consent page and renders it as Tomcat's Jasper compiles it.
 *
 * @since 2026-12-25
 */
@DisplayName("SMART consent page")
@Tag("integration")
class SmartConsentPageJspIntegrationTest {

    private static final String PAGE = "/WEB-INF/jsp/smart/consent.jsp";
    private static final String HANDLE = "FAKEhandle012345678901234567890123456789012";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    private final SmartPlatformConfig config = new SmartPlatformConfig();
    private final SmartAuthorizationService authorization = mock(SmartAuthorizationService.class);
    private final DemographicDao demographics = mock(DemographicDao.class);
    private final Demographic patient = new Demographic();
    private MockHttpServletResponse response;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(PAGE).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void setUpPatient() {
        patient.setLastName("FAKE-Lab<é");
        patient.setFirstName("Sam");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("02");
        patient.setDateOfBirth("09");
        when(demographics.getDemographicById(1001)).thenReturn(patient);
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt-BR"})
    @DisplayName("should name the patient and what the application may do")
    void shouldNamePatientAndAccess_forPatientScopes(String language) throws Exception {
        Locale locale = Locale.forLanguageTag(language);

        Document html = page(locale, "launch", "openid", "fhirUser", "patient/ServiceRequest.rs", "patient/Task.cu",
                "patient/DocumentReference.read");

        assertThat(html.select("#smartPatient").text()).contains("FAKE-Lab<é, Sam", "1980-02-09");
        assertThat(html.select("#thisPatient li").eachText()).containsExactly(
                line(locale, "referrals", "view", "add", "change"), line(locale, "documents", "view"));
        assertThat(html.select("#allPatients, #clinic")).isEmpty();
        assertThat(html.select("#smartSignIn li").eachText()).containsExactly(
                text(locale, "smart.consent.identity"), text(locale, "smart.consent.openChart"));
        assertThat(html.select("main").text()).contains("FAKE L'App", "FAKE Clinician")
                .doesNotContain("???", "patient/", "{0}");
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt-BR"})
    @DisplayName("should warn separately when the access covers every patient")
    void shouldWarn_whenAccessCoversEveryPatient(String language) throws Exception {
        Locale locale = Locale.forLanguageTag(language);

        for (String scope : List.of("user/*.rs", "system/*.rs")) {
            Document html = page(locale, "launch", "patient/Patient.r", scope, "user/Practitioner.rs");

            assertThat(html.select("#allPatients.alert-warning").text())
                    .contains(text(locale, "smart.consent.group.allPatients"));
            assertThat(html.select("#allPatients li").eachText()).containsExactly(line(locale, "all", "view"));
            assertThat(html.select("#thisPatient li").eachText()).containsExactly(line(locale, "patient", "view"));
            assertThat(html.select("#clinic li").eachText()).containsExactly(line(locale, "providers", "view"));
        }
    }

    @Test
    @DisplayName("should not warn about patients for access to the clinic's directory only")
    void shouldNotWarn_forDirectoryScopes() throws Exception {
        Document html = page(Locale.ENGLISH, "user/Practitioner.rs", "user/PractitionerRole.rs", "user/Location.r");

        assertThat(html.select("#allPatients, #thisPatient")).isEmpty();
        assertThat(html.select("#clinic li").eachText())
                .containsExactly("Providers: view", "Clinics and services: view");
    }

    @ParameterizedTest
    @CsvSource({"900,28800,false,15 min", "900,28800,true,8 h", "3600,27000,true,7 h 30 min", "90,28800,false,2 min",
            "99999,999999,false,1 h", "99999,999999,true,24 h"})
    @DisplayName("should say how long the access lasts at most")
    void shouldTellLifetime_forConfiguredTimes(int access, int refresh, boolean stayConnected, String expected)
            throws Exception {
        config.setAccessTokenTtlSeconds(access);
        config.setRefreshTokenTtlSeconds(refresh);

        Document html = page(Locale.ENGLISH, "launch", stayConnected ? "offline_access" : "openid", "patient/Task.r");

        assertThat(html.select("#smartLifetime").text())
                .contains("This access ends by itself after " + expected + " at most.");
        assertThat(html.select("#smartLifetime").text().contains(text(Locale.ENGLISH, "smart.consent.stayConnected")))
                .isEqualTo(stayConnected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt-BR"})
    @DisplayName("should describe every kind of record an application can ask for")
    void shouldDescribeRecords_forEveryAllowedType(String language) throws Exception {
        Locale locale = Locale.forLanguageTag(language);

        for (String type : SmartScopeParser.ALLOWED_RESOURCES) {
            Document html = page(locale, "patient/" + type + ".cruds");

            assertThat(html.select("#thisPatient li, #clinic li").eachText()).as(type).singleElement()
                    .asString().doesNotContain("???", "patient/");
            if (!"*".equals(type)) {
                assertThat(html.select("#thisPatient li, #clinic li").text()).as(type)
                        .doesNotStartWith(text(locale, "smart.consent.record.all") + ":");
            }
        }
    }

    @Test
    @DisplayName("should leave the birth date out when the chart has none")
    void shouldOmitBirthDate_whenNotRecorded() throws Exception {
        patient.setMonthOfBirth(null);

        Document html = page(Locale.ENGLISH, "patient/Task.r");

        assertThat(html.select("#smartPatient").text()).contains("FAKE-Lab<é, Sam")
                .doesNotContain("1980", "null", text(Locale.ENGLISH, "smart.consent.labelBirthDate"));
    }

    @Test
    @DisplayName("should refuse the request when the patient is not on file")
    void shouldRefuseRequest_whenPatientIsNotOnFile() throws Exception {
        when(demographics.getDemographicById(anyInt())).thenReturn(null);

        prepare("patient/Task.r");

        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/smart/denied.jsp");
        verify(authorization).abandonPendingConsent(HANDLE);
    }

    private Document page(Locale locale, String... scopes) throws Exception {
        MockHttpServletRequest prepared = prepare(scopes);
        assertThat(response.getForwardedUrl()).isEqualTo(PAGE);
        return server.request(PAGE).header("Accept-Language", locale.toLanguageTag()).render(request ->
                Collections.list(prepared.getAttributeNames()).stream().filter(name -> name.startsWith("smart"))
                        .forEach(name -> request.setAttribute(name, prepared.getAttribute(name))))
                .assertOk().document();
    }

    /** Opens the consent page as the clinician the launch belongs to. */
    private MockHttpServletRequest prepare(String... scopes) throws Exception {
        when(authorization.loadEnabledSmartConfig()).thenReturn(Optional.of(config));
        when(authorization.resolveFhirBaseUrl(any(), any())).thenReturn("https://emr.example.test/carlos/fhir/r4");
        when(authorization.getPendingConsent(HANDLE)).thenReturn(Optional.of(
                new SmartAuthorizationService.PendingConsent(HANDLE, "FAKE-client", "FAKE L'App",
                        "https://partner.example.test/cb", String.join(" ", scopes), List.of(scopes), "FAKE-state",
                        null, "FAKE-challenge", 10L, "999998", 42, 1001, null, null, null,
                        SmartLaunchContext.AUTH_METHOD_NATIVE_MFA, "https://emr.example.test/carlos/fhir/r4",
                        Instant.now(), Instant.now().plusSeconds(300))));
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), anyString())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/smart/consent");
        request.setContextPath("/carlos");
        request.setServletPath("/smart/consent");
        request.setSecure(true);
        request.setParameter("request", HANDLE);
        Security login = new Security();
        login.setSecurityNo(42);
        login.setProviderNo("999998");
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        provider.setFirstName("FAKE");
        provider.setLastName("Clinician");
        LoggedInInfo staff = new LoggedInInfo();
        staff.setLoggedInSecurity(login);
        staff.setLoggedInProvider(provider);
        staff.setSession(request.getSession(true));
        request.getSession().setAttribute(SessionConstants.LOGGED_IN_SECURITY, login);
        request.getSession().setAttribute(staff.LOGGED_IN_INFO_KEY, staff);
        request.getSession().setAttribute(MobileBrowser.class.getName() + ".verifiedLogin", 42);
        SmartBrowser.stage(request, HANDLE, Instant.now().getEpochSecond());
        response = new MockHttpServletResponse();

        FhirSmartAuthorizeFilter filter = new FhirSmartAuthorizeFilter(
                authorization, mock(SmartDirectOneIdVerifier.class), security, demographics);
        filter.setMaintenanceFilter(mock(CdsImportMaintenanceFilter.class));
        CsrfGuard guard = mock(CsrfGuard.class, RETURNS_DEEP_STUBS);
        when(guard.isEnabled()).thenReturn(true);
        when(guard.getLogicalSessionExtractor().extract(any()).getKey()).thenReturn("FAKE-session-key");
        when(guard.getTokenService().getMasterToken("FAKE-session-key")).thenReturn("FAKE-csrf-token");
        try (var csrf = mockStatic(CsrfGuard.class)) {
            csrf.when(CsrfGuard::getInstance).thenReturn(guard);
            filter.doFilter(request, response, mock(FilterChain.class));
        }
        return request;
    }

    private static String line(Locale locale, String record, String... actions) {
        return text(locale, "smart.consent.record." + record) + ": "
                + Arrays.stream(actions).map(action -> text(locale, "smart.consent.action." + action))
                        .collect(Collectors.joining(", "));
    }

    private static String text(Locale locale, String key) {
        return ResourceBundle.getBundle("oscarResources", locale).getString(key);
    }
}
