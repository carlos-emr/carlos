/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.ereferral;

import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ca.uhn.fhir.context.FhirContext;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestCriteria;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4RestEndpointDispatcher;
import io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4RestService;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuditLogDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartAuditLog;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import io.github.carlos_emr.carlos.integration.smart.web.FhirSmartProtocolFilter;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.OperationOutcome;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.util.UriComponentsBuilder;

/** An application that sends its search in the body follows the links to the last page. */
@Tag("unit")
@Tag("ereferral")
@Tag("search")
@DisplayName("FHIR R4 search by POST: links to the next page")
@ExtendWith(MockInvocationReleaseExtension.class)
class FhirR4PostSearchPagingUnitTest {

    private static final String BASE = "https://emr.example.test/carlos/fhir/r4";
    private static final FhirContext FHIR = FhirContext.forR4Cached();
    private static final SmartAuthorizationService.SmartPrincipal CALLER =
            caller("g-page", "fake-app", "999998", 7, "user/*.rs");

    private final EReferralRequestDao requestDao = mock(EReferralRequestDao.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final SmartAuditLogDao auditDao = mock(SmartAuditLogDao.class);
    private FhirR4RestEndpointDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        SmartFeatureAvailability ontario = mock(SmartFeatureAvailability.class);
        when(ontario.isOntarioBillingRegion()).thenReturn(true);
        when(security.readOnlySnapshot(any(), any())).thenCallRealMethod();
        when(security.hasPrivilege(any(), eq("_con"), eq("r"), any())).thenReturn(true);
        when(security.hasPrivilege(any(), eq("_demographic"), eq("r"), any(String.class))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        List<EReferralRequest> rows = IntStream.range(0, 45).mapToObj(FhirR4PostSearchPagingUnitTest::referral).toList();
        when(requestDao.searchActive(any(), anyInt(), anyInt())).thenAnswer(call -> rows.stream()
                .filter(call.<EReferralRequestCriteria>getArgument(0)::matches)
                .skip(call.<Integer>getArgument(1)).limit(call.<Integer>getArgument(2)).toList());
        when(requestDao.countActive(any())).thenAnswer(call -> rows.stream()
                .filter(call.<EReferralRequestCriteria>getArgument(0)::matches).count());
        var rest = new FhirR4RestService(ReferralTestPolicy.enabled(ontario),
                ReferralTestPolicy.charts(), null, null, requestDao, null, null, security,
                new SmartAuditService(auditDao, null));
        rest.setDemographicMergedDao(mock(DemographicMergedDao.class));
        dispatcher = new FhirR4RestEndpointDispatcher(rest);
    }

    @Test
    @DisplayName("should lead to every match without a search value in an address")
    void shouldLeadToEveryMatch_withoutASearchValueInAnAddress() throws Exception {
        Bundle page = post(CALLER, Map.of("patient", "7", "status", "active", "_count", "20"));
        assertThat(page.getLink("self").getUrl()).isEqualTo(BASE + "/ServiceRequest/_search");

        List<String> found = new ArrayList<>(ids(page));
        while (page.getLink("next") != null) {
            String next = page.getLink("next").getUrl();
            assertThat(next).matches(java.util.regex.Pattern.quote(BASE + "/ServiceRequest?_page=")
                    + "[A-Za-z0-9_-]{43}");
            page = follow(CALLER, next);
            assertThat(page.getLink("self").getUrl()).isEqualTo(next);
            assertThat(page.getTotal()).isEqualTo(45);
            assertThat(outcome(page)).isEqualTo("Criteria used: patient, status.");
            found.addAll(ids(page));
        }

        assertThat(found).containsExactlyElementsOf(IntStream.range(0, 45).mapToObj(i -> "fake-sr-" + i).toList());
    }

    @Test
    @DisplayName("should still say on the next page that only the patient of the launch was searched")
    void shouldKeepTheLimitToTheLaunchPatient_onTheNextPage() throws Exception {
        Bundle first = post(CALLER, Map.of("status", "active", "_offset", "10"));

        Bundle second = follow(CALLER, first.getLink("next").getUrl());

        assertThat(ids(second)).hasSize(15).startsWith("fake-sr-30").endsWith("fake-sr-44");
        assertThat(outcome(second)).isEqualTo(outcome(first)).contains("patient=7").doesNotContain("ignored");
        assertThat(ids(follow(CALLER, first.getLink("next").getUrl())))
                .as("an application may ask for a page again").isEqualTo(ids(second));
    }

    @Test
    @DisplayName("should let an application send the key of the next page in the body as well")
    void shouldGiveTheNextPage_whenTheKeyIsPosted() throws Exception {
        String key = pageKey(post(CALLER, Map.of("patient", "7")));

        assertThat(ids(post(CALLER, Map.of("_page", key)))).startsWith("fake-sr-20").hasSize(20);
    }

    @Test
    @DisplayName("should refuse a page key to everyone but the caller and the search it was made for")
    void shouldRefuseThePageKey_toAnotherCaller() throws Exception {
        String key = pageKey(post(CALLER, Map.of("patient", "7")));

        for (var other : List.of(
                caller("g-other", "fake-app", "999998", 7, "user/*.rs"),
                caller("g-page", "other-app", "999998", 7, "user/*.rs"),
                caller("g-page", "fake-app", "111111", 7, "user/*.rs"),
                caller("g-page", "fake-app", "999998", 8, "user/*.rs"))) {
            assertRefused(410, other, "ServiceRequest", Map.of("_page", key));
        }
        assertRefused(410, CALLER, "Task", Map.of("_page", key));
        assertRefused(410, CALLER, "ServiceRequest", Map.of("_page", "FAKE-key"));
        assertRefused(400, CALLER, "ServiceRequest", Map.of("_page", key, "status", "completed"));
    }

    @Test
    @DisplayName("should check permission, right and chart access again for each page")
    void shouldCheckAccessAgain_forEachPage() throws Exception {
        String key = pageKey(post(CALLER, Map.of("patient", "7")));

        assertRefused(403, caller("g-page", "fake-app", "999998", 7, "user/Patient.rs"), "ServiceRequest",
                Map.of("_page", key));
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(false);
        assertThat(ids(send(CALLER, "GET", "/ServiceRequest", Map.of("_page", key)))).isEmpty();
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        when(security.hasPrivilege(any(), eq("_con"), eq("r"), any())).thenReturn(false);
        assertRefused(403, CALLER, "ServiceRequest", Map.of("_page", key));
    }

    @Test
    @DisplayName("should write one audit row for all the records of one patient on a page")
    void shouldRecordThePatientOnce_forEachPage() throws Exception {
        Bundle first = post(CALLER, Map.of("status", "active"));
        follow(CALLER, first.getLink("next").getUrl());

        ArgumentCaptor<SmartAuditLog> rows = ArgumentCaptor.captor();
        verify(auditDao, times(2)).persist(rows.capture());
        assertThat(rows.getAllValues()).extracting(SmartAuditLog::getDemographicNo).containsExactly(7, 7);
    }

    private void assertRefused(
            int status, SmartAuthorizationService.SmartPrincipal caller, String type, Map<String, String> params) {
        assertThatThrownBy(() -> send(caller, "GET", "/" + type, params))
                .isInstanceOfSatisfying(SmartProtocolException.class,
                        refusal -> assertThat(refusal.getHttpStatus()).isEqualTo(status));
    }

    private Bundle post(SmartAuthorizationService.SmartPrincipal caller, Map<String, String> params) throws IOException {
        return send(caller, "POST", "/ServiceRequest/_search", params);
    }

    private Bundle follow(SmartAuthorizationService.SmartPrincipal caller, String url) throws IOException {
        var address = UriComponentsBuilder.fromUriString(url).build();
        assertThat(url).startsWith(BASE);
        return send(caller, "GET", address.getPath().substring("/carlos/fhir/r4".length()),
                address.getQueryParams().toSingleValueMap());
    }

    private Bundle send(SmartAuthorizationService.SmartPrincipal caller, String method, String path,
            Map<String, String> params) throws IOException {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/carlos/fhir/r4" + path);
        request.setAttribute(FhirSmartProtocolFilter.RESOLVED_FHIR_BASE_URL_ATTR, BASE);
        if ("POST".equals(method)) {
            request.setContentType("application/x-www-form-urlencoded");
        }
        params.forEach(request::setParameter);
        MockHttpServletResponse response = new MockHttpServletResponse();
        dispatcher.handle(request, response, caller, path, "corr-page");
        return FHIR.newJsonParser().parseResource(Bundle.class, response.getContentAsString());
    }

    private static String pageKey(Bundle page) {
        String next = page.getLink("next").getUrl();
        return next.substring(next.indexOf("_page=") + "_page=".length());
    }

    private static List<String> ids(Bundle page) {
        return page.getEntry().stream()
                .filter(entry -> entry.getSearch().getMode() == Bundle.SearchEntryMode.MATCH)
                .map(entry -> entry.getResource().getIdElement().getIdPart()).toList();
    }

    private static String outcome(Bundle page) {
        return page.getEntry().stream().map(Bundle.BundleEntryComponent::getResource)
                .filter(OperationOutcome.class::isInstance).map(OperationOutcome.class::cast)
                .map(outcome -> outcome.getIssueFirstRep().getDiagnostics()).findFirst().orElse(null);
    }

    private static EReferralRequest referral(int number) {
        EReferralRequest row = new EReferralRequest();
        row.setFhirServiceRequestId("fake-sr-" + number);
        row.setDemographicNo(7);
        row.setStatus("active");
        row.setWorkflowKind(EReferralRequest.WORKFLOW_EREFERRAL);
        return row;
    }

    private static SmartAuthorizationService.SmartPrincipal caller(
            String grant, String client, String provider, Integer patient, String scopes) {
        return new SmartAuthorizationService.SmartPrincipal(
                grant, client, provider, 1, patient, null, null, scopes, null, "NATIVE_MFA");
    }
}
