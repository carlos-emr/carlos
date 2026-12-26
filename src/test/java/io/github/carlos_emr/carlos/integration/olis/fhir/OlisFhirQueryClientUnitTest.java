/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.olis.fhir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.parser.LenientErrorHandler;
import io.github.carlos_emr.carlos.integration.fhir.utils.FhirJsonCompatibility;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayClient;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayConfig;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayRequest;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayResponse;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiConsentCodes;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.hl7.fhir.r4.model.BooleanType;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.DiagnosticReport;
import org.hl7.fhir.r4.model.Extension;
import org.hl7.fhir.r4.model.OperationOutcome;
import org.hl7.fhir.r4.model.ServiceRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

/**
 * Unit tests for {@link OlisFhirQueryCriteria}, {@link OlisFhirConsentDetector}, and
 * {@link OlisFhirQueryClient}.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@DisplayName("OLIS FHIR R4 Provider Query Client & Consent Block Detection")
class OlisFhirQueryClientUnitTest {

    private static final FhirContext R4 = FhirContext.forR4();
    private static final Instant FIXED_NOW = Instant.parse("2026-12-20T12:00:00Z");

    private OneAccessGatewayClient gatewayClient;
    private SecurityInfoManager securityInfoManager;
    private HttpServletRequest httpRequest;
    private LoggedInInfo loggedInInfo;
    private OlisFhirQueryClient client;

    @BeforeEach
    void setUp() {
        gatewayClient = mock(OneAccessGatewayClient.class);
        securityInfoManager = mock(SecurityInfoManager.class);
        httpRequest = mock(HttpServletRequest.class);
        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_lab"), eq("r"), any())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_olis"), eq("r"), any())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_demographic"), eq("r"), any())).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(eq(loggedInInfo), any())).thenReturn(true);
        client = new OlisFhirQueryClient(
                gatewayClient,
                securityInfoManager,
                new OlisFhirConsentDetector(),
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC));
    }

    @Test
    void shouldRejectCriteria_whenResultCodesExceedTwoHundredCap() {
        List<String> tooMany = IntStream.rangeClosed(1, 201)
                .mapToObj(i -> "LOINC-" + i)
                .toList();
        assertThatThrownBy(() -> baseCriteriaBuilder().resultCodes(tooMany).build())
                .isInstanceOf(OlisValidationException.class)
                .hasMessageContaining("200");
    }

    @Test
    void shouldRejectCriteria_whenRequestCodesExceedOneHundredCap() {
        List<String> tooMany = IntStream.rangeClosed(1, 101)
                .mapToObj(i -> "TR" + i)
                .toList();
        assertThatThrownBy(() -> baseCriteriaBuilder().requestCodes(tooMany).build())
                .isInstanceOf(OlisValidationException.class)
                .hasMessageContaining("100");
    }

    @Test
    void shouldRejectCriteria_whenStartAndEndDateAxesAreMixed() {
        assertThatThrownBy(() -> baseCriteriaBuilder()
                .dateAxis(OlisFhirQueryCriteria.DateAxis.ISSUED)
                .endDateAxis(OlisFhirQueryCriteria.DateAxis.SPECIMEN_COLLECTED)
                .build())
                .isInstanceOf(OlisValidationException.class)
                .hasMessageContaining("same parameter");
    }

    @Test
    void shouldRejectCriteria_whenEndDatePrecedesStartDateOrHinInvalid() {
        assertThatThrownBy(() -> baseCriteriaBuilder()
                .startDate(Instant.parse("2026-12-10T00:00:00Z"))
                .endDate(Instant.parse("2026-12-01T00:00:00Z"))
                .build())
                .isInstanceOf(OlisValidationException.class);

        assertThatThrownBy(() -> baseCriteriaBuilder().ontarioHin("12345").build())
                .isInstanceOf(OlisValidationException.class);
    }

    @Test
    void shouldThrowSecurityException_whenCallerLacksLabReadPrivilege() {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_lab"), eq("r"), any())).thenReturn(false);

        assertThatThrownBy(() -> client.executeQuery(
                httpRequest, loggedInInfo, baseCriteriaBuilder().build(), "OLIS", "/DiagnosticReport", null))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_lab)");

        verifyNoInteractions(gatewayClient);
    }

    @Test
    void shouldDispatchViaOneAccessGatewayClient_withMandatoryProfileHeadersAndPagination() {
        Bundle page1 = bundleWithReports("FAKE-DR-1");
        page1.addLink().setRelation("next")
                .setUrl("https://provider.pst.ehealthontario.ca/DiagnosticReport?page=2");
        Bundle page2 = bundleWithReports("FAKE-DR-2");

        when(gatewayClient.execute(eq(httpRequest), any(OneAccessGatewayRequest.class)))
                .thenReturn(successResponse(page1, "req-1"))
                .thenReturn(successResponse(page2, "req-2"));

        OlisFhirQueryResult result = client.executeQuery(
                httpRequest,
                loggedInInfo,
                baseCriteriaBuilder().build(),
                "OLIS",
                "/DiagnosticReport",
                "https://provider.pst.ehealthontario.ca");

        assertThat(result.outcome()).isEqualTo(OlisTransactionLog.Outcome.SUCCESS);
        assertThat(result.diagnosticReports()).hasSize(2);
        assertThat(result.pagesFetched()).isEqualTo(2);

        ArgumentCaptor<OneAccessGatewayRequest> captor = ArgumentCaptor.forClass(OneAccessGatewayRequest.class);
        verify(gatewayClient, times(2)).execute(eq(httpRequest), captor.capture());

        OneAccessGatewayRequest firstReq = captor.getAllValues().get(0);
        assertThat(firstReq.getServiceCode()).isEqualTo("OLIS");
        assertThat(firstReq.getHttpMethod()).isEqualTo("GET");
        assertThat(firstReq.getAcceptHeader()).isEqualTo(OlisFhirQueryClient.FHIR_R4_ACCEPT_HEADER);
        assertThat(firstReq.getRequiredClinicalObject()).isEqualTo("_lab");
        assertThat(firstReq.getRequiredClinicalRights()).isEqualTo("r");
        assertThat(firstReq.isRetainErrorBody()).isTrue();
        assertThat(firstReq.getMaxResponseBytesOverride())
                .isEqualTo(OneAccessGatewayConfig.HARD_MAX_RESPONSE_BYTES);
        assertThat(firstReq.getWirePathWithOptionalQuery())
                .contains("_profile=")
                .contains("ca-on-lab-profile-DiagnosticReport");
    }

    @Test
    void shouldRejectCrossOriginNextLink_duringPagination() {
        Bundle page1 = bundleWithReports("FAKE-DR-1");
        page1.addLink().setRelation("next")
                .setUrl("https://evil.example.invalid/DiagnosticReport?page=2");

        when(gatewayClient.execute(eq(httpRequest), any(OneAccessGatewayRequest.class)))
                .thenReturn(successResponse(page1, "req-1"));

        OlisFhirQueryResult result = client.executeQuery(
                httpRequest,
                loggedInInfo,
                baseCriteriaBuilder().build(),
                "OLIS",
                "/DiagnosticReport",
                "https://provider.pst.ehealthontario.ca");

        assertThat(result.outcome()).isEqualTo(OlisTransactionLog.Outcome.TRANSPORT_ERROR);
        assertThat(result.errorCategory()).isEqualTo("PAGINATION_ORIGIN_REJECTED");
    }

    @Test
    void shouldBisectMultiDayWindowAndDeduplicate_whenGatewayReturnsResponseTooLarge() {
        OneAccessGatewayResponse tooLarge = OneAccessGatewayResponse
                .builder(OneAccessGatewayResponse.OutcomeCategory.TRANSPORT_ERROR)
                .preflightReasonCode(OneAccessGatewayClient.REASON_RESPONSE_TOO_LARGE)
                .supportRef("SUP-4MB")
                .build();

        Bundle leftBundle = bundleWithReports("FAKE-DR-LEFT", "FAKE-DR-SHARED");
        Bundle rightBundle = bundleWithReports("FAKE-DR-SHARED", "FAKE-DR-RIGHT");

        when(gatewayClient.execute(eq(httpRequest), any(OneAccessGatewayRequest.class)))
                .thenReturn(tooLarge)
                .thenReturn(successResponse(leftBundle, "req-left"))
                .thenReturn(successResponse(rightBundle, "req-right"));

        OlisFhirQueryCriteria criteria = baseCriteriaBuilder()
                .startDate(Instant.parse("2026-12-01T00:00:00Z"))
                .endDate(Instant.parse("2026-12-11T00:00:00Z"))
                .build();

        OlisFhirQueryResult result = client.executeQuery(
                httpRequest, loggedInInfo, criteria, "OLIS", "/DiagnosticReport", null);

        assertThat(result.outcome()).isEqualTo(OlisTransactionLog.Outcome.SUCCESS);
        assertThat(result.windowBisections()).isEqualTo(1);
        assertThat(result.diagnosticReports()).hasSize(3);
        verify(gatewayClient, times(3)).execute(eq(httpRequest), any(OneAccessGatewayRequest.class));
    }

    @Test
    void shouldDetectConsentBlock320And920_withCanonicalNotices() {
        Bundle bundle320 = bundleWithReports("FAKE-DR-320");
        OperationOutcome oo320 = new OperationOutcome();
        oo320.addIssue()
                .setSeverity(OperationOutcome.IssueSeverity.WARNING)
                .setCode(OperationOutcome.IssueType.SUPPRESSED)
                .setDetails(new CodeableConcept().addCoding(new Coding().setCode("320")));
        bundle320.addEntry().setResource(oo320);

        when(gatewayClient.execute(eq(httpRequest), any(OneAccessGatewayRequest.class)))
                .thenReturn(successResponse(bundle320, "req-320"));

        OlisFhirQueryResult res320 = client.executeQuery(
                httpRequest, loggedInInfo, baseCriteriaBuilder().build(), "OLIS", "/DiagnosticReport", null);

        assertThat(res320.outcome()).isEqualTo(OlisTransactionLog.Outcome.BLOCKED_320);
        assertThat(res320.consentDetection().blocked320()).isTrue();
        assertThat(res320.consentDetection().notices()).containsExactly(PcoiConsentCodes.OLIS_BLOCK_320_NOTICE);

        Bundle bundle920 = new Bundle();
        bundle920.setType(Bundle.BundleType.SEARCHSET);
        OperationOutcome oo920 = new OperationOutcome();
        oo920.addIssue()
                .setSeverity(OperationOutcome.IssueSeverity.WARNING)
                .setDetails(new CodeableConcept().addCoding(new Coding().setCode("920")));
        bundle920.addEntry().setResource(oo920);

        OlisFhirConsentDetector.ConsentDetectionResult detected =
                new OlisFhirConsentDetector().inspectBundle(bundle920);
        assertThat(detected.blocked920()).isTrue();
        assertThat(detected.blocked320()).isFalse();
        assertThat(detected.primaryBlockCode()).isEqualTo("920");
        assertThat(detected.notices()).containsExactly(PcoiConsentCodes.OLIS_BLOCK_920_NOTICE);
        OlisFhirConsentDetector.ConsentDetectionResult both = detected.merge(res320.consentDetection());
        assertThat(both.primaryBlockCode()).isEqualTo("920");
        assertThat(both.notices()).containsExactly(
                PcoiConsentCodes.OLIS_BLOCK_920_NOTICE, PcoiConsentCodes.OLIS_BLOCK_320_NOTICE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ca-on-lab-ext-record-block", "ca-on-lab-ext-test-request-level-block"})
    @DisplayName("should not ask for an override when OLIS returned a marked request and warned of nothing")
    void shouldReportNoConsentBlock_whenOnlyAReturnedRequestIsMarked(String mark) {
        Bundle answer = bundleWithReports("FAKE-DR-1");
        ServiceRequest request = new ServiceRequest();
        request.addExtension(new Extension(
                "http://ehealthontario.ca/fhir/StructureDefinition/" + mark, new BooleanType(true)));
        answer.addEntry().setResource(request);
        when(gatewayClient.execute(eq(httpRequest), any(OneAccessGatewayRequest.class)))
                .thenReturn(successResponse(answer, "req-marked"));

        OlisFhirQueryResult result = client.executeQuery(
                httpRequest, loggedInInfo, baseCriteriaBuilder().build(), "OLIS", "/DiagnosticReport", null);

        assertThat(result.outcome()).isEqualTo(OlisTransactionLog.Outcome.SUCCESS);
        assertThat(result.consentDetection().hasConsentBlock()).isFalse();
        assertThat(result.consentDetection().notices()).isEmpty();
    }

    /** The search page offers the consent step for such a reply, and also has to say that the list is shortened. */
    @Test
    void shouldStillReportTheShortenedList_whenResultsAreWithheldToo() {
        Bundle page = bundleWithReports("FAKE-DR-321");
        page.addLink().setRelation("next")
                .setUrl("https://gateway.example.test/DiagnosticReport?page=2");
        OperationOutcome withheld = new OperationOutcome();
        withheld.addIssue()
                .setSeverity(OperationOutcome.IssueSeverity.WARNING)
                .setDetails(new CodeableConcept().addCoding(new Coding().setCode("320")));
        page.addEntry().setResource(withheld);
        when(gatewayClient.execute(eq(httpRequest), any(OneAccessGatewayRequest.class)))
                .thenReturn(successResponse(page, "req-321"));
        OlisFhirQueryClient onePage = new OlisFhirQueryClient(gatewayClient, securityInfoManager,
                new OlisFhirConsentDetector(), Clock.fixed(FIXED_NOW, ZoneOffset.UTC), 1, 50);

        OlisFhirQueryResult result = onePage.executeQuery(httpRequest, loggedInInfo, baseCriteriaBuilder().build(),
                "OLIS", "/DiagnosticReport", "https://gateway.example.test");

        assertThat(result.outcome()).isEqualTo(OlisTransactionLog.Outcome.BLOCKED_320);
        assertThat(result.isCompleted()).isTrue();
        assertThat(result.isTruncated()).isTrue();
    }

    @Test
    void shouldValidateOAuth2ScopeContract_forOlisObservationRead() {
        assertThat(OlisFhirQueryClient.hasRequiredScope(List.of("openid", "user/Observation.read"))).isTrue();
        assertThat(OlisFhirQueryClient.hasRequiredScope(List.of("openid", "user/Patient.read"))).isFalse();
    }

    @Test
    void shouldRejectAbsoluteNextUrlFailClosed_whenExpectedOriginIsMissing() {
        Bundle page1 = bundleWithReports("FAKE-DR-ORIGIN-1");
        page1.addLink().setRelation("next")
                .setUrl("https://provider.pst.ehealthontario.ca/DiagnosticReport?page=2");

        when(gatewayClient.execute(eq(httpRequest), any(OneAccessGatewayRequest.class)))
                .thenReturn(successResponse(page1, "req-null-origin"));

        OlisFhirQueryResult result = client.executeQuery(
                httpRequest, loggedInInfo, baseCriteriaBuilder().build(), "OLIS", "/DiagnosticReport", null);

        assertThat(result.outcome()).isEqualTo(OlisTransactionLog.Outcome.TRANSPORT_ERROR);
        assertThat(result.errorCategory()).isEqualTo("PAGINATION_ORIGIN_REJECTED");
        verify(gatewayClient, times(1)).execute(eq(httpRequest), any(OneAccessGatewayRequest.class));
    }

    @Test
    void shouldRejectFhirQuery_whenProfileLacksObservationReadScope() {
        OneIdRegistrationProfile profile = new OneIdRegistrationProfile();
        profile.setApprovedGatewayScopes(List.of("openid", "user/Patient.read"));
        profile.setGatewayBaseOrigin("https://provider.pst.ehealthontario.ca");
        OneIdProfileRuntimeLoader profileLoader = mock(OneIdProfileRuntimeLoader.class);
        when(profileLoader.loadActiveProfile()).thenReturn(
                Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(new OneIdProfileConfig(), profile)));

        OlisFhirQueryClient scopedClient = new OlisFhirQueryClient(
                gatewayClient,
                securityInfoManager,
                new OlisFhirConsentDetector(),
                profileLoader,
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        OlisFhirQueryResult result = scopedClient.executeQuery(
                httpRequest, loggedInInfo, baseCriteriaBuilder().build(), "OLIS", "/DiagnosticReport", null);

        assertThat(result.outcome()).isEqualTo(OlisTransactionLog.Outcome.UNAUTHORIZED);
        assertThat(result.errorCategory()).isEqualTo("MISSING_REQUIRED_SCOPE");
        assertThat(result.reauthRequired()).isTrue();
        verifyNoInteractions(gatewayClient);
    }

    @Test
    void shouldNotDuplicateEarlierPages_whenMultiPageWindowBisectsOnPageTwo() {
        Bundle abortedPage1 = bundleWithReports("FAKE-DR-P1");
        abortedPage1.addLink().setRelation("next")
                .setUrl("https://provider.pst.ehealthontario.ca/DiagnosticReport?page=2");

        OneAccessGatewayResponse tooLargePage2 = OneAccessGatewayResponse
                .builder(OneAccessGatewayResponse.OutcomeCategory.TRANSPORT_ERROR)
                .preflightReasonCode(OneAccessGatewayClient.REASON_RESPONSE_TOO_LARGE)
                .xRequestIdGateway("req-page2-oversize")
                .build();

        Bundle leftHalf = bundleWithReports("FAKE-DR-P1");
        Bundle rightHalf = bundleWithReports("FAKE-DR-P2");

        when(gatewayClient.execute(eq(httpRequest), any(OneAccessGatewayRequest.class)))
                .thenReturn(successResponse(abortedPage1, "req-p1"))
                .thenReturn(tooLargePage2)
                .thenReturn(successResponse(leftHalf, "req-left"))
                .thenReturn(successResponse(rightHalf, "req-right"));

        OlisFhirQueryCriteria criteria = baseCriteriaBuilder()
                .startDate(Instant.parse("2026-12-01T00:00:00Z"))
                .endDate(Instant.parse("2026-12-11T00:00:00Z"))
                .build();

        OlisFhirQueryResult result = client.executeQuery(
                httpRequest, loggedInInfo, criteria, "OLIS", "/DiagnosticReport",
                "https://provider.pst.ehealthontario.ca");

        assertThat(result.outcome()).isEqualTo(OlisTransactionLog.Outcome.SUCCESS);
        assertThat(result.windowBisections()).isEqualTo(1);
        assertThat(result.bundles()).hasSize(2);
        assertThat(result.diagnosticReports()).hasSize(2);
        verify(gatewayClient, times(4)).execute(eq(httpRequest), any(OneAccessGatewayRequest.class));
    }

    /**
     * The three warnings of the OLIS patient query as the published guide prints them: severity
     * {@code warning}, issue code {@code information}. FHIR R4 has no such code; it has {@code informational}.
     */
    @ParameterizedTest(name = "warning {0}")
    @CsvSource({"320, BLOCKED_320", "920, BLOCKED_920", "924, SUCCESS"})
    @DisplayName("should read an answer whose warning has the issue code the OLIS guide prints")
    void shouldReadAnswer_whenWarningHasTheIssueCodeOfTheGuide(String warning, OlisTransactionLog.Outcome outcome) {
        when(gatewayClient.execute(eq(httpRequest), any(OneAccessGatewayRequest.class))).thenReturn(rawResponse(200, """
                {"resourceType": "Bundle", "type": "searchset", "entry": [
                  {"resource": {"resourceType": "DiagnosticReport", "id": "FAKE-DR-1", "status": "final"}},
                  {"resource": %s}]}
                """.formatted(guideWarning(warning))));

        OlisFhirQueryResult result = client.executeQuery(
                httpRequest, loggedInInfo, baseCriteriaBuilder().build(), "OLIS", "/DiagnosticReport", null);

        assertThat(result.errorCategory()).isNull();
        assertThat(result.outcome()).isEqualTo(outcome);
        assertThat(result.diagnosticReports()).hasSize(1);
        assertThat(result.consentDetection().warningCodes()).containsExactly(warning);
        assertThat(result.consentDetection().blocked320()).isEqualTo("320".equals(warning));
        assertThat(result.consentDetection().blocked920()).isEqualTo("920".equals(warning));
    }

    @ParameterizedTest(name = "HTTP {0}")
    @ValueSource(ints = {200, 403})
    @DisplayName("should notice the patient's block in an answer that is only the warning")
    void shouldDetectPatientBlock_whenAnswerIsOnlyTheWarningOfTheGuide(int httpStatus) {
        when(gatewayClient.execute(eq(httpRequest), any(OneAccessGatewayRequest.class)))
                .thenReturn(rawResponse(httpStatus, guideWarning("920")));

        OlisFhirQueryResult result = client.executeQuery(
                httpRequest, loggedInInfo, baseCriteriaBuilder().build(), "OLIS", "/DiagnosticReport", null);

        assertThat(result.consentDetection().blocked920()).isTrue();
        assertThat(result.errorCategory()).isNotEqualTo("MALFORMED_FHIR_JSON");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"resourceType\": \"DiagnosticReport\", \"id\": \"FAKE-DR-1\", \"status\": \"information\"}",
            "{\"resourceType\": \"DiagnosticReport\", \"id\": \"FAKE-DR-1\", \"issued\": \"FAKE-DATE\"}",
            "{\"resourceType\": \"OperationOutcome\", \"issue\": [{\"severity\": \"information-FAKE\"}]}"})
    @DisplayName("should still refuse an answer with any other invalid value")
    void shouldRefuseAnswer_whenAnotherValueIsInvalid(String resource) {
        when(gatewayClient.execute(eq(httpRequest), any(OneAccessGatewayRequest.class))).thenReturn(rawResponse(200,
                "{\"resourceType\": \"Bundle\", \"type\": \"searchset\", \"entry\": [{\"resource\": " + resource + "}]}"));

        OlisFhirQueryResult result = client.executeQuery(
                httpRequest, loggedInInfo, baseCriteriaBuilder().build(), "OLIS", "/DiagnosticReport", null);

        assertThat(result.outcome()).isEqualTo(OlisTransactionLog.Outcome.TRANSPORT_ERROR);
        assertThat(result.errorCategory()).isEqualTo("MALFORMED_FHIR_JSON");
    }

    @Test
    @DisplayName("should not write the unknown issue code to the server log")
    void shouldNotLogTheIssueCode_whenItIsUnknown() {
        when(gatewayClient.execute(eq(httpRequest), any(OneAccessGatewayRequest.class))).thenReturn(rawResponse(200, """
                {"resourceType": "Bundle", "type": "searchset", "entry": [{"resource": {"resourceType": "OperationOutcome",
                  "fakeElement": "x", "issue": [{"severity": "warning", "code": "FAKE-UNKNOWN-CODE"}]}}]}
                """));

        try (LogCapture library = LogCapture.forLogger(LenientErrorHandler.class);
                LogCapture ours = LogCapture.forLogger(OlisFhirQueryClient.class)) {
            assertThat(client.executeQuery(httpRequest, loggedInInfo, baseCriteriaBuilder().build(), "OLIS",
                    "/DiagnosticReport", null).outcome()).isEqualTo(OlisTransactionLog.Outcome.SUCCESS);

            // The unknown element is still reported, by its name: the library's log is being read here.
            assertThat(library.messages()).anyMatch(message -> message.contains("fakeElement"))
                    .noneMatch(message -> message.contains("FAKE-UNKNOWN-CODE"));
            assertThat(ours.messages()).noneMatch(message -> message.contains("FAKE-UNKNOWN-CODE"));
        }
    }

    @Test
    void shouldNotMarkTruncated_whenResultCountEqualsMaxRecordsWithNoNextLink() {
        OlisFhirQueryClient bounded = new OlisFhirQueryClient(
                gatewayClient,
                securityInfoManager,
                new OlisFhirConsentDetector(),
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC),
                5,
                2);

        Bundle exactFinalPage = bundleWithReports("FAKE-DR-1", "FAKE-DR-2");
        when(gatewayClient.execute(eq(httpRequest), any(OneAccessGatewayRequest.class)))
                .thenReturn(successResponse(exactFinalPage, "req-exact"));

        OlisFhirQueryResult exactResult = bounded.executeQuery(
                httpRequest, loggedInInfo, baseCriteriaBuilder().build(), "OLIS", "/DiagnosticReport",
                "https://provider.pst.ehealthontario.ca");

        assertThat(exactResult.outcome()).isEqualTo(OlisTransactionLog.Outcome.SUCCESS);
        assertThat(exactResult.isTruncated()).isFalse();
        assertThat(exactResult.diagnosticReports()).hasSize(2);

        Bundle exactWithNext = bundleWithReports("FAKE-DR-1", "FAKE-DR-2");
        exactWithNext.addLink().setRelation("next")
                .setUrl("https://provider.pst.ehealthontario.ca/DiagnosticReport?page=2");
        when(gatewayClient.execute(eq(httpRequest), any(OneAccessGatewayRequest.class)))
                .thenReturn(successResponse(exactWithNext, "req-more"));

        OlisFhirQueryResult truncatedResult = bounded.executeQuery(
                httpRequest, loggedInInfo, baseCriteriaBuilder().build(), "OLIS", "/DiagnosticReport",
                "https://provider.pst.ehealthontario.ca");

        assertThat(truncatedResult.isTruncated()).isTrue();
        assertThat(truncatedResult.errorCategory()).isEqualTo("RESULT_TRUNCATED");
        assertThat(truncatedResult.diagnosticReports()).hasSize(2);
    }

    private static OlisFhirQueryCriteria.Builder baseCriteriaBuilder() {
        return OlisFhirQueryCriteria.builder()
                .demographicNo(42)
                .ontarioHin("0000000001")
                .patientBirthDate(LocalDate.of(1980, 1, 15))
                .dateAxis(OlisFhirQueryCriteria.DateAxis.ISSUED)
                .startDate(Instant.parse("2026-12-01T00:00:00Z"))
                .endDate(Instant.parse("2026-12-10T00:00:00Z"));
    }

    private static Bundle bundleWithReports(String... reportIds) {
        Bundle bundle = new Bundle();
        bundle.setType(Bundle.BundleType.SEARCHSET);
        for (String id : reportIds) {
            DiagnosticReport dr = new DiagnosticReport();
            dr.setId(id);
            dr.setStatus(DiagnosticReport.DiagnosticReportStatus.FINAL);
            bundle.addEntry().setFullUrl("https://provider.pst.ehealthontario.ca/DiagnosticReport/" + id)
                    .setResource(dr);
        }
        return bundle;
    }

    private static OneAccessGatewayResponse successResponse(Bundle bundle, String reqId) {
        String json = FhirJsonCompatibility.encode(R4, bundle);
        return OneAccessGatewayResponse.builder(OneAccessGatewayResponse.OutcomeCategory.SUCCESS)
                .httpStatus(200)
                .bodyBytes(json.getBytes(StandardCharsets.UTF_8))
                .xRequestIdGateway(reqId)
                .xCorrelationId("corr-" + reqId)
                .xGtwyTxId("gtwy-" + reqId)
                .xLobTxId("lob-" + reqId)
                .supportRef("SUP-" + reqId)
                .build();
    }

    private static String guideWarning(String code) {
        return """
                {"resourceType": "OperationOutcome", "issue": [{"severity": "warning", "code": "information",
                  "details": {"coding": [{"code": "%s"}], "text": "Warning: FAKE notice"}}]}
                """.formatted(code);
    }

    private static OneAccessGatewayResponse rawResponse(int httpStatus, String json) {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        OneAccessGatewayResponse.Builder response = OneAccessGatewayResponse
                .builder(httpStatus == 200
                        ? OneAccessGatewayResponse.OutcomeCategory.SUCCESS
                        : OneAccessGatewayResponse.OutcomeCategory.FORBIDDEN)
                .httpStatus(httpStatus)
                .supportRef("SUP-RAW");
        return (httpStatus == 200 ? response.bodyBytes(body) : response.errorBodyBytes(body)).build();
    }
}
