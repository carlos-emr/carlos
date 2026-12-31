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
package io.github.carlos_emr.carlos.integration.olis.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import ca.uhn.fhir.context.FhirContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.LabRoutingLookupDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.documentManager.data.LabAttachmentReference;
import io.github.carlos_emr.carlos.integration.IntegrationPages;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsCallScope;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsEndpoint;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsPatientContext;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsRealIdentity;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsUserContext;
import io.github.carlos_emr.carlos.integration.cms.service.CmsEndpointResolver;
import io.github.carlos_emr.carlos.integration.cms.service.CmsUserContextLoader;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes;
import io.github.carlos_emr.carlos.integration.dhdr.dto.PcoiViewletLaunch;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.consent.OlisConsentOverrideCoordinator;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisConfigUpdateRequest;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisCredentialVaultService;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisVaultStatus;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisAlertEventDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConsentOverrideLogDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisPollRunDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisProviderPollStateDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisRequestNomenclatureDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisResultNomenclatureDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisTransactionLogDao;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirConsentDetector;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirQueryCriteria;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirQueryResult;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisInboxIngestionService;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisIngestionResult;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisPatientIdentity;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisPatientResolver;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConsentOverrideLog;
import io.github.carlos_emr.carlos.integration.olis.model.OlisPollRun;
import io.github.carlos_emr.carlos.integration.olis.model.OlisProviderPollState;
import io.github.carlos_emr.carlos.integration.olis.model.OlisRequestNomenclature;
import io.github.carlos_emr.carlos.integration.olis.model.OlisResultNomenclature;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.olis.nomenclature.OlisNomenclatureImportResult;
import io.github.carlos_emr.carlos.integration.olis.nomenclature.OlisNomenclatureLoaderService;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisFhirBundleParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.integration.olis.pdf.OlisLabPdfComposer;
import io.github.carlos_emr.carlos.integration.olis.service.OlisAuditLogService;
import io.github.carlos_emr.carlos.integration.olis.service.OlisHl7SearchResult;
import io.github.carlos_emr.carlos.integration.olis.service.OlisPollingOrchestrator;
import io.github.carlos_emr.carlos.integration.olis.service.OlisQueryGateway;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchContext;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLaunchContextResolver;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiConsentCodes;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiFramePolicyResolver;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.lang.reflect.Constructor;
import java.lang.reflect.Parameter;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TimeZone;
import org.apache.commons.lang3.ArrayUtils;
import org.hl7.fhir.r4.model.Annotation;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.DiagnosticReport;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;


/**
 * Unit tests covering OntarioMD OLIS clinician and administration controllers and
 * {@link OlisWebReplies} security invariants (RBAC, HTTP verb enforcement, Ontario region /
 * enabled gating, PCOI CSP {@code frame-src}, PRG relative redirect validation, zero secret echo,
 * and POST-only patient last-name filtering).
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("olis")
@DisplayName("Track 2 Batch 10c — OLIS Clinician & Admin Actions")
class OlisWebActionsUnitTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-20T18:00:00Z"), ZoneOffset.UTC);

    private final OlisInboxIngestionService ingestion = mock(OlisInboxIngestionService.class);
    private SecurityInfoManager securityInfoManager;
    private OlisFeatureAvailability featureAvailability;
    private OlisConfigDao configDao;
    private DemographicDao demographicDao;
    private final DemographicMergedDao mergedDao = mock(DemographicMergedDao.class);
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo loggedInInfo;
    private OlisConfig enabledConfig;
    private MockedStatic<LogAction> audit;
    private OlisRequestNomenclatureDao requestNomenclatureDao;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        when(securityInfoManager.hasPrivilege(any(), eq("_olis"), eq("r"), any())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_demographic"), eq("r"), any())).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        featureAvailability = mock(OlisFeatureAvailability.class);
        configDao = mock(OlisConfigDao.class);
        demographicDao = mock(DemographicDao.class);
        when(demographicDao.clientExists(1001)).thenReturn(true);
        requestNomenclatureDao = mock(OlisRequestNomenclatureDao.class);

        when(featureAvailability.isAvailable()).thenReturn(true);

        enabledConfig = new OlisConfig();
        enabledConfig.setEnabled(true);
        enabledConfig.setFhirEnabled(true);
        enabledConfig.setHl7SoapEnabled(true);
        when(configDao.findSingleton()).thenReturn(Optional.of(enabledConfig));

        request = new MockHttpServletRequest();
        request.setContextPath("/carlos");
        response = new MockHttpServletResponse();

        loggedInInfo = new LoggedInInfo();
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        loggedInInfo.setLoggedInProvider(provider);
        request.getSession(true).setAttribute(loggedInInfo.LOGGED_IN_INFO_KEY, loggedInInfo);

        audit = mockStatic(LogAction.class);
    }

    @AfterEach
    void tearDown() {
        audit.close();
    }

    @Test
    void shouldEscapeHtml_inJsonReplies() throws Exception {
        MockHttpServletResponse jsonResp = new MockHttpServletResponse();
        OlisWebReplies.writeJson(jsonResp, 200, Map.of("msg", "<script>&alert(1)</script>"));
        assertThat(jsonResp.getContentAsString())
                .contains("\\u003cscript\\u003e\\u0026alert(1)\\u003c/script\\u003e")
                .doesNotContain("<script>");
        assertThat(jsonResp.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
    }

    @Test
    void shouldEmitPcoiFrameSrcCsp_whenViewingOlisSearchInOntario() throws Exception {
        when(featureAvailability.isHl7TransportOffered()).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), eq("1001"))).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("w"), eq("1001"))).thenReturn(true);

        Demographic demo = new Demographic();
        demo.setDemographicNo(1001);
        demo.setLastName("FAKE-DOE");
        demo.setFirstName("FAKE-JANE");
        demo.setHin("9999999901");
        demo.setYearOfBirth("1984");
        demo.setMonthOfBirth("05");
        demo.setDateOfBirth("14");
        when(demographicDao.getDemographicById(1001)).thenReturn(demo);

        OlisNomenclatureLoaderService nomenclature = mock(OlisNomenclatureLoaderService.class);
        when(nomenclature.searchRequestCodes(anyString(), anyInt())).thenReturn(List.of());
        when(nomenclature.searchResultCodes(anyString(), anyInt())).thenReturn(List.of());

        PcoiFramePolicyResolver framePolicyResolver = mock(PcoiFramePolicyResolver.class);
        when(framePolicyResolver.frameOrigins()).thenReturn(List.of("https://pcoi.example.invalid"));

        request.setMethod("GET");
        request.setParameter("demographicNo", "1001");

        IntegrationPages search = search(featureAvailability, nomenclature, framePolicyResolver);
        response = search.send("/olis/search", request);
        assertThat(search.page()).isEqualTo("olis/search");
        assertThat(response.getHeader("Content-Security-Policy"))
                .contains("frame-src https://pcoi.example.invalid")
                .contains("object-src 'none'");
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
        assertThat(request.getAttribute("olisPatient")).isSameAs(demo);
        assertThat(request.getAttribute("olisPatientBirthDate")).isEqualTo("1984-05-14");
        assertThat(request.getAttribute("olisFhirEnabled")).isEqualTo(true);
        assertThat(request.getAttribute("olisHl7SoapEnabled")).isEqualTo(true);
        assertThat(request.getAttribute("olisConfig")).isNull();
    }

    @ParameterizedTest
    @ValueSource(ints = {199, 200})
    void shouldTellThePageThatTheCodeListsAreShortened_whenTheyAreFull(int codes) throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), isNull())).thenReturn(true);
        OlisNomenclatureLoaderService nomenclature = mock(OlisNomenclatureLoaderService.class);
        when(nomenclature.searchRequestCodes("", 200)).thenReturn(Collections.nCopies(codes, requestCode("TR90001-1", "FAKE")));
        when(nomenclature.searchResultCodes("", 200)).thenReturn(Collections.nCopies(codes, resultCode("90001-1", "FAKE")));
        request.setMethod("GET");

        search(featureAvailability, nomenclature, mock(PcoiFramePolicyResolver.class)).send("/olis/search", request);

        assertThat(request.getAttribute("olisRequestCodesShortened")).isEqualTo(codes == 200);
        assertThat(request.getAttribute("olisResultCodesShortened")).isEqualTo(codes == 200);
    }

    @Test
    void shouldFindATestCode_byPartOfItsName() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), isNull())).thenReturn(true);
        OlisNomenclatureLoaderService nomenclature = mock(OlisNomenclatureLoaderService.class);
        when(nomenclature.searchRequestCodes("sodium", 200)).thenReturn(List.of(requestCode("TR90001-1", "FAKE Sodium")));
        when(nomenclature.searchResultCodes("sodium", 200)).thenReturn(List.of(resultCode("90001-1", "FAKE Sodium result")));

        assertThat(codes("GET", "REQUEST", "sodium", nomenclature))
                .isEqualTo(json("{'ok':true,'codes':[{'code':'TR90001-1','name':'FAKE Sodium'}],'shortened':false}"));
        assertThat(codes("GET", "RESULT", "sodium", nomenclature))
                .isEqualTo(json("{'ok':true,'codes':[{'code':'90001-1','name':'FAKE Sodium result'}],'shortened':false}"));
    }

    @Test
    void shouldSayThatThereAreMoreCodes_whenALookupFillsTheList() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), isNull())).thenReturn(true);
        OlisNomenclatureLoaderService nomenclature = mock(OlisNomenclatureLoaderService.class);
        when(nomenclature.searchResultCodes("a", 200)).thenReturn(Collections.nCopies(200, resultCode("90001-1", "FAKE")));

        JsonNode reply = codes("GET", "RESULT", "a", nomenclature);

        assertThat(reply.path("codes")).hasSize(200);
        assertThat(reply.path("shortened").asBoolean()).isTrue();
    }

    @Test
    void shouldRefuseTheCodeLookup_withoutTheRightOrInTheWrongPlace() throws Exception {
        OlisNomenclatureLoaderService nomenclature = mock(OlisNomenclatureLoaderService.class);
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), isNull())).thenReturn(false);
        assertThat(codeLookup("GET", "REQUEST", "sodium", nomenclature).refusal())
                .isEqualTo("missing required sec object (_lab)");
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_olis"), eq("r"), isNull())).thenReturn(false);
        assertThat(codeLookup("GET", "REQUEST", "sodium", nomenclature).refusal())
                .isEqualTo("missing required sec object (_olis)");
        when(securityInfoManager.hasPrivilege(any(), eq("_olis"), eq("r"), isNull())).thenReturn(true);

        codeLookup("POST", "REQUEST", "sodium", nomenclature);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(codes("GET", "PATIENT", "sodium", nomenclature).path("ok").asBoolean()).isFalse();
        assertThat(response.getStatus()).isEqualTo(400);
        enabledConfig.setEnabled(false);
        codeLookup("GET", "REQUEST", "sodium", nomenclature);
        assertThat(response.getStatus()).isEqualTo(404);
        enabledConfig.setEnabled(true);
        assertThat(search(featureAvailability, nomenclature, mock(PcoiFramePolicyResolver.class)).in("BC")
                .send("/olis/codes", request).getStatus()).isEqualTo(404);
        verifyNoInteractions(nomenclature);
    }

    private JsonNode codes(String method, String table, String query, OlisNomenclatureLoaderService nomenclature)
            throws Exception {
        codeLookup(method, table, query, nomenclature);
        return new ObjectMapper().readTree(response.getContentAsString());
    }

    private IntegrationPages codeLookup(String method, String table, String query,
            OlisNomenclatureLoaderService nomenclature) throws Exception {
        request.setMethod(method);
        request.setParameter("table", table);
        request.setParameter("query", query);
        IntegrationPages search = search(featureAvailability, nomenclature, mock(PcoiFramePolicyResolver.class));
        response = search.send("/olis/codes", request);
        return search;
    }

    private IntegrationPages search(OlisFeatureAvailability availability, OlisNomenclatureLoaderService nomenclature,
            PcoiFramePolicyResolver frames) {
        return IntegrationPages.of(OlisSearchController.class, securityInfoManager,
                availability, configDao, demographicDao, nomenclature, frames);
    }

    private static JsonNode json(String text) throws Exception {
        return new ObjectMapper().readTree(text.replace('\'', '"'));
    }

    private static OlisRequestNomenclature requestCode(String code, String name) {
        OlisRequestNomenclature entry = new OlisRequestNomenclature();
        entry.setCode(code);
        entry.setName(name);
        return entry;
    }

    private static OlisResultNomenclature resultCode(String code, String name) {
        OlisResultNomenclature entry = new OlisResultNomenclature();
        entry.setCode(code);
        entry.setName(name);
        return entry;
    }

    @Test
    void shouldRefuseTheSearchPage_withoutTheRightToLabResults() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), isNull())).thenReturn(false);
        request.setMethod("GET");

        IntegrationPages search = search(featureAvailability, mock(OlisNomenclatureLoaderService.class),
                mock(PcoiFramePolicyResolver.class));
        search.send("/olis/search", request);

        assertThat(search.refusal()).isEqualTo("missing required sec object (_lab)");
    }

    @Test
    void shouldAnswerNotFound_outsideOntarioOrWhileOlisIsSwitchedOff() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), isNull())).thenReturn(true);
        request.setMethod("GET");
        IntegrationPages search = search(featureAvailability, mock(OlisNomenclatureLoaderService.class),
                mock(PcoiFramePolicyResolver.class));

        assertThat(search.in("BC").send("/olis/resume", request).getStatus()).isEqualTo(404);
        assertThat(search.in("ON").send("/olis/resume", request).getStatus()).isEqualTo(200);
        assertThat(search.page()).isEqualTo("olis/resume");
        enabledConfig.setEnabled(false);
        assertThat(search.send("/olis/resume", request).getStatus()).isEqualTo(404);
    }

    @Test
    void shouldReturnJsonConsentWarnings_whenExecutingFhirQuery() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), eq("1001"))).thenReturn(true);
        Demographic demo = new Demographic();
        demo.setDemographicNo(1001);
        demo.setHin("9999999901");
        demo.setYearOfBirth("1984");
        demo.setMonthOfBirth("05");
        demo.setDateOfBirth("14");
        when(demographicDao.getDemographicById(1001)).thenReturn(demo);

        OlisQueryGateway gateway = mock(OlisQueryGateway.class);
        OlisFhirConsentDetector.ConsentDetectionResult consent = new OlisFhirConsentDetector.ConsentDetectionResult(
                true, false, List.of("320"), List.of("Test request consent block 320"));
        OlisFhirQueryResult queryResult = new OlisFhirQueryResult(
                OlisTransactionLog.Outcome.BLOCKED_320, 200, List.of(), List.of(), consent,
                "FAKE-REQ-001", "FAKE-CORR-001", "FAKE-GTWY-001", "FAKE-LOB-001", "FAKE-SUP-001",
                false, null, "320", 1, 0, 12L, 88L);
        when(gateway.executeFhirPatientQuery(any(), any(), any(), isNull())).thenReturn(queryResult);

        OlisConsentOverrideCoordinator consentCoordinator = mock(OlisConsentOverrideCoordinator.class);
        when(consentCoordinator.allowedFrameOrigins()).thenReturn(List.of("https://pcoi.example.invalid"));

        request.setMethod("POST");
        request.setParameter("demographicNo", "1001");
        request.setParameter("transport", "FHIR_R4");
        request.setParameter("startDate", "2026-01-01");

        response = query(featureAvailability, gateway, consentCoordinator).send("/olis/query", request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString())
                .contains("\"blocked320\":true")
                .contains("\"transactionLogId\":88")
                .contains("\"supportRef\":\"FAKE-SUP-001\"");
    }

    @Test
    void shouldOfferOnlyFhirOnTheSearchPage_whenAnOlderSettingStillHasHl7SwitchedOn() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), isNull())).thenReturn(true);
        request.setMethod("GET");

        IntegrationPages search = search(asReleased(), mock(OlisNomenclatureLoaderService.class),
                mock(PcoiFramePolicyResolver.class));
        search.send("/olis/search", request);

        assertThat(search.page()).isEqualTo("olis/search");
        assertThat(request.getAttribute("olisFhirEnabled")).isEqualTo(true);
        assertThat(request.getAttribute("olisHl7SoapEnabled")).isEqualTo(false);
    }

    @ParameterizedTest
    @ValueSource(strings = {"HL7_SOAP", " hl7_soap ", "SOAP"})
    void shouldRefuseAnyOtherTransportBeforeAnythingIsSent_whenOnlyFhirIsOffered(String transport) throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), eq("1001"))).thenReturn(true);
        Demographic patient = fakePatient();
        when(demographicDao.getDemographicById(1001)).thenReturn(patient);
        OlisTransportException sent = new OlisTransportException("FAKE", "FAKE", "FAKE query was sent");
        OlisQueryGateway gateway = mock(OlisQueryGateway.class);
        when(gateway.executeHl7ClinicianQuery(any(), any())).thenThrow(sent);
        when(gateway.executeFhirPatientQuery(any(), any(), any(), any())).thenThrow(sent);
        request.setMethod("POST");
        request.setParameter("demographicNo", "1001");
        request.setParameter("transport", transport);
        request.setParameter("profile", "Z01");
        request.setParameter("startDate", "2026-01-01");

        response = query(asReleased(), gateway).send("/olis/query", request);

        assertThat(response.getStatus()).isEqualTo(400);
        JsonNode reply = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(reply.get("ok").asBoolean()).isFalse();
        assertThat(reply.get("errorCode").asText()).isEqualTo("TRANSPORT_NOT_OFFERED");
        assertThat(reply.get("message").asText())
                .isEqualTo(LocaleUtils.getMessage(request, "olis.search.transport.notOffered"));
        verifyNoInteractions(gateway, demographicDao);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "FHIR_R4", "fhir_r4"})
    void shouldStillSearchOverFhir_whenHl7IsNotOffered(String transport) throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), eq("1001"))).thenReturn(true);
        Demographic patient = fakePatient();
        when(demographicDao.getDemographicById(1001)).thenReturn(patient);
        OlisQueryGateway gateway = mock(OlisQueryGateway.class);
        when(gateway.executeFhirPatientQuery(any(), any(), any(), isNull())).thenReturn(new OlisFhirQueryResult(
                OlisTransactionLog.Outcome.SUCCESS, 200, List.of(), List.of(),
                new OlisFhirConsentDetector.ConsentDetectionResult(false, false, List.of(), List.of()),
                "FAKE-REQ-002", "FAKE-CORR-002", "FAKE-GTWY-002", "FAKE-LOB-002", "FAKE-SUP-002",
                false, null, null, 1, 0, 12L, 89L));
        request.setMethod("POST");
        request.setParameter("demographicNo", "1001");
        request.setParameter("startDate", "2026-01-01");
        if (transport != null) {
            request.setParameter("transport", transport);
        }

        response = query(asReleased(), gateway).send("/olis/query", request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString())
                .contains("\"ok\":true")
                .contains("\"transport\":\"FHIR_R4\"")
                .contains("\"transactionLogId\":89");
    }

    /** The user types days as the clinic counts them, which in the west of Ontario is not Toronto time. */
    @ParameterizedTest
    @CsvSource({
            "America/Toronto,  2026-12-17, 2026-12-17, 2026-12-17T05:00:00Z, 2026-12-18T04:59:59Z",
            "America/Toronto,  2026-07-14, 2026-07-14, 2026-07-14T04:00:00Z, 2026-07-15T03:59:59Z",
            "America/Toronto,  2026-03-08, 2026-03-08, 2026-03-08T05:00:00Z, 2026-03-09T03:59:59Z",
            "America/Regina,   2026-12-01, 2026-12-17, 2026-12-01T06:00:00Z, 2026-12-18T05:59:59Z"})
    void shouldSearchWholeDaysOfTheClinic_forTheDatesTyped(
            String clinicZone, String from, String to, String start, String end) throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), eq("1001"))).thenReturn(true);
        Demographic patient = fakePatient();
        when(demographicDao.getDemographicById(1001)).thenReturn(patient);
        OlisQueryGateway gateway = mock(OlisQueryGateway.class);
        when(gateway.executeFhirPatientQuery(any(), any(), any(), isNull())).thenReturn(emptyAnswer());
        request.setMethod("POST");
        request.setParameter("demographicNo", "1001");
        request.setParameter("startDate", from);
        request.setParameter("endDate", to);
        TimeZone before = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone(clinicZone));
            query(asReleased(), gateway).send("/olis/query", request);
        } finally {
            TimeZone.setDefault(before);
        }

        ArgumentCaptor<OlisFhirQueryCriteria> asked = ArgumentCaptor.forClass(OlisFhirQueryCriteria.class);
        verify(gateway).executeFhirPatientQuery(any(), any(), asked.capture(), isNull());
        assertThat(asked.getValue().getStartDate()).isEqualTo(Instant.parse(start));
        assertThat(asked.getValue().getEndDate()).isEqualTo(Instant.parse(end));
        assertThat(URLDecoder.decode(
                asked.getValue().toEncodedQueryString(asked.getValue().getEndDate()), StandardCharsets.UTF_8))
                .contains("issued=ge" + start, "issued=le" + end);
    }

    /** Some results are withheld and the list was cut off: the page shows it and offers the consent step. */
    @Test
    void shouldSayThatOlisHasMore_whenAShortenedListIsShown() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), eq("1001"))).thenReturn(true);
        Demographic patient = fakePatient();
        when(demographicDao.getDemographicById(1001)).thenReturn(patient);
        OlisQueryGateway gateway = mock(OlisQueryGateway.class);
        when(gateway.executeFhirPatientQuery(any(), any(), any(), isNull())).thenReturn(new OlisFhirQueryResult(
                OlisTransactionLog.Outcome.BLOCKED_320, 200, List.of(), List.of(),
                new OlisFhirConsentDetector.ConsentDetectionResult(true, false, List.of("320"), List.of("FAKE notice")),
                "FAKE-REQ-004", "FAKE-CORR-004", "FAKE-GTWY-004", "FAKE-LOB-004", "FAKE-SUP-004",
                false, "RESULT_TRUNCATED", null, 20, 0, 12L, 91L));
        request.setMethod("POST");
        request.setParameter("demographicNo", "1001");
        request.setParameter("startDate", "2026-01-01");

        response = query(asReleased(), gateway).send("/olis/query", request);

        JsonNode reply = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(reply.path("ok").asBoolean()).isTrue();
        assertThat(reply.path("truncated").asBoolean()).isTrue();
        assertThat(reply.path("message").asText())
                .isEqualTo(LocaleUtils.getMessage(request, "olis.search.results.shortened"))
                .startsWith("This list is not complete");
    }

    /** The search was cut off or broke off after some reports had arrived. They are shown, and what is missing is said. */
    @ParameterizedTest
    @CsvSource({
        "TRUNCATED, RESULT_TRUNCATED, true, olis.search.results.shortened, This list is not complete. OLIS has more",
        "TIMEOUT, TIMEOUT, false, olis.search.results.stopped, This list is not complete. The search stopped"})
    void shouldSendWhatArrived_whenTheSearchIsIncomplete(OlisTransactionLog.Outcome outcome, String category,
            boolean ok, String messageKey, String words) throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), eq("1001"))).thenReturn(true);
        Demographic patient = fakePatient();
        when(demographicDao.getDemographicById(1001)).thenReturn(patient);
        Bundle firstPage = FhirContext.forR4Cached().newJsonParser().parseResource(Bundle.class, Files.readString(
                Path.of("src/test/resources/olis/conformance/fhir-chemistry-final.json")));
        OlisQueryGateway gateway = mock(OlisQueryGateway.class);
        when(gateway.executeFhirPatientQuery(any(), any(), any(), isNull())).thenReturn(new OlisFhirQueryResult(
                outcome, 200, List.of(), List.of(firstPage), OlisFhirConsentDetector.ConsentDetectionResult.NONE,
                "FAKE-REQ-005", "FAKE-CORR-005", "FAKE-GTWY-005", "FAKE-LOB-005", "FAKE-SUP-005",
                false, category, null, 1, 0, 12L, 92L));
        request.setMethod("POST");
        request.setParameter("demographicNo", "1001");
        request.setParameter("startDate", "2026-01-01");

        response = query(asReleased(), gateway).send("/olis/query", request);

        JsonNode reply = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(reply.path("ok").asBoolean()).isEqualTo(ok);
        assertThat(reply.path("outcome").asText()).isEqualTo(outcome.name());
        assertThat(reply.path("message").asText())
                .isEqualTo(LocaleUtils.getMessage(request, messageKey)).startsWith(words);
        assertThat(reply.path("reports")).hasSize(1);

        request.setParameter("resultHandle", reply.path("resultHandle").asText());
        response = printing().send("/olis/pdf", request);
        try (PdfReader reader = new PdfReader(response.getContentAsByteArray())) {
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1).replaceAll("\\s+", " "))
                    .contains("INCOMPLETE LIST", "OLIS may have results that are not printed here");
        }
    }

    /** What OLIS answers when it has nothing for the search. */
    private static OlisFhirQueryResult emptyAnswer() {
        return new OlisFhirQueryResult(
                OlisTransactionLog.Outcome.SUCCESS, 200, List.of(), List.of(),
                OlisFhirConsentDetector.ConsentDetectionResult.NONE,
                "FAKE-REQ-003", "FAKE-CORR-003", "FAKE-GTWY-003", "FAKE-LOB-003", "FAKE-SUP-003",
                false, null, null, 1, 0, 12L, 90L);
    }

    @Test
    void shouldSaveFhirSettingsWithoutAPollingTarget_whenPollingIsNotOffered() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_admin.olis"), eq("w"), isNull())).thenReturn(true);
        when(configDao.findSingletonForUpdate()).thenReturn(Optional.of(enabledConfig));
        when(configDao.saveOrUpdate(any())).thenAnswer(inv -> inv.getArgument(0));
        OlisProviderPollStateDao pollStateDao = mock(OlisProviderPollStateDao.class);
        OlisCredentialVaultService vaultService = new OlisCredentialVaultService(
                configDao, securityInfoManager, asReleased(), () -> true, FIXED_CLOCK);
        request.setMethod("POST");
        request.setParameter("enabled", "true");
        request.setParameter("fhirEnabled", "true");
        request.setParameter("hl7SoapEnabled", "true");
        // A page from before the change always sends the scope of a target, whatever else is left blank.
        request.setParameter("pollTargetScopeType", "PROVIDER_Z04");
        request.setParameter("pollTargetLicenseType", "");
        request.setParameter("pollTargetLicenseNumber", "");
        request.setParameter("pollTargetEnabled", "true");

        response = settings(asReleased(), vaultService, pollStateDao, mock(ProviderDao.class))
                .send("/admin/olis/settings/save", request);
        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getHeader("Location")).isEqualTo("/carlos/admin/olis/settings?outcome=SAVED");
        audit.verify(() -> LogAction.addLogSynchronous(
                loggedInInfo, "olis.config.save", "enabled=true,fhirEnabled=true,hl7SoapEnabled=false"));

        assertThat(enabledConfig.isHl7SoapEnabled()).isFalse();
        assertThat(enabledConfig.isFhirEnabled()).isTrue();
        verifyNoInteractions(pollStateDao);
    }

    @ParameterizedTest(name = "{0} {1} -> {2}")
    @CsvSource({
            "SUCCESS,,POLLED",
            "SUCCESS,REPORT_NOT_STORED,POLLED_WITH_GAPS",
            "PARTIAL,TIMEOUT,ERROR",
            "FAILED,TIMEOUT,ERROR",
            "SKIPPED_LOCKED,LOCK_CONTENTION,ERROR",
            "DISABLED,,ERROR",
            "DISABLED,NO_POLLING_TARGET,POLL_NO_TARGET"})
    void shouldTellHowTheManualPollEnded_byItsStatus(String status, String category, String outcome) throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_admin.olis"), eq("w"), isNull())).thenReturn(true);
        when(featureAvailability.isHl7TransportOffered()).thenReturn(true);
        OlisPollRun run = new OlisPollRun();
        run.setStatus(status);
        run.setErrorCategory(category);
        OlisPollingOrchestrator orchestrator = mock(OlisPollingOrchestrator.class);
        when(orchestrator.runManualPoll(loggedInInfo)).thenReturn(run);
        request.setMethod("POST");

        response = polling(featureAvailability, orchestrator).send("/admin/olis/pollNow", request);

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getHeader("Location")).isEqualTo("/carlos/admin/olis/settings?outcome=" + outcome);
    }

    private IntegrationPages polling(OlisFeatureAvailability availability, OlisPollingOrchestrator orchestrator) {
        return IntegrationPages.of(OlisSettingsController.class, securityInfoManager, availability, orchestrator);
    }

    @Test
    void shouldAnswerWithAPlainMessageAndNotPoll_whenPollingIsNotOffered() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_admin.olis"), eq("w"), isNull())).thenReturn(true);
        OlisPollingOrchestrator orchestrator = mock(OlisPollingOrchestrator.class);
        request.setMethod("POST");

        response = polling(asReleased(), orchestrator).send("/admin/olis/pollNow", request);

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getHeader("Location"))
                .isEqualTo("/carlos/admin/olis/settings?outcome=POLL_NOT_OFFERED");
        verifyNoInteractions(orchestrator);
    }

    @Test
    void shouldLeaveThePollingTablesAlone_whenViewingSettingsWithoutPolling() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_admin.olis"), eq("r"), isNull())).thenReturn(true);
        OlisProviderPollStateDao pollStateDao = mock(OlisProviderPollStateDao.class);
        OlisPollRunDao pollRunDao = mock(OlisPollRunDao.class);
        OlisAlertEventDao alertEventDao = mock(OlisAlertEventDao.class);
        request.setMethod("GET");
        request.setParameter("outcome", "POLL_NOT_OFFERED");
        request.setParameter("loaded", "3520");
        request.setParameter("skipped", "4");

        IntegrationPages settings = settings(asReleased(), mock(OlisCredentialVaultService.class), pollStateDao,
                pollRunDao, alertEventDao, mock(OlisNomenclatureLoaderService.class),
                mock(ProviderDao.class));
        settings.send("/admin/olis/settings", request);

        assertThat(settings.page()).isEqualTo("admin/olis/settings");
        assertThat(request.getAttribute("olisHl7Offered")).isEqualTo(false);
        assertThat(request.getAttribute("olisOutcome")).isEqualTo("POLL_NOT_OFFERED");
        assertThat(request.getAttribute("olisCodesLoaded")).isEqualTo(3520);
        assertThat(request.getAttribute("olisRowsSkipped")).isEqualTo(4);
        verifyNoInteractions(pollStateDao, pollRunDao, alertEventDao);
    }

    @Test
    void shouldListTheLicenceNumbersWithoutAType_whenViewingSettings() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_admin.olis"), eq("r"), isNull())).thenReturn(true);
        ProviderDao providers = mock(ProviderDao.class);
        when(providers.getActiveProviders()).thenReturn(List.of(licensed("101", "77777", "CPSO"),
                licensed("102", "77778", null), licensed("103", "77779", " "), licensed("104", " ", null),
                licensed("105", null, "")));
        request.setMethod("GET");

        settings(asReleased(), mock(OlisCredentialVaultService.class), mock(OlisProviderPollStateDao.class),
                mock(OlisPollRunDao.class), mock(OlisAlertEventDao.class), mock(OlisNomenclatureLoaderService.class),
                providers).send("/admin/olis/settings", request);

        assertThat(request.getAttribute("olisUntypedProviders")).asInstanceOf(InstanceOfAssertFactories.list(Provider.class))
                .extracting(Provider::getProviderNo).containsExactly("102", "103");
    }

    private IntegrationPages settings(OlisFeatureAvailability availability, OlisCredentialVaultService vault,
            OlisProviderPollStateDao targets, OlisPollRunDao runs, OlisAlertEventDao alerts,
            OlisNomenclatureLoaderService nomenclature, ProviderDao providers) {
        return IntegrationPages.of(OlisSettingsController.class, securityInfoManager, availability, vault, targets,
                runs, alerts, nomenclature, providers, FIXED_CLOCK);
    }

    private IntegrationPages settings(OlisFeatureAvailability availability, OlisCredentialVaultService vault,
            OlisProviderPollStateDao targets, ProviderDao providers) {
        return IntegrationPages.of(OlisSettingsController.class, securityInfoManager, availability, vault, targets,
                providers, FIXED_CLOCK);
    }

    private static Provider licensed(String providerNo, String licenceNumber, String licenceType) {
        Provider provider = new Provider(providerNo, "FAKE-LAST", "doctor", "F", "", "FAKE");
        provider.setPractitionerNo(licenceNumber);
        provider.setPractitionerNoType(licenceType);
        return provider;
    }

    private static Demographic fakePatient() {
        Demographic patient = new Demographic();
        patient.setDemographicNo(1001);
        patient.setLastName("FAKE-DOE");
        patient.setFirstName("FAKE-JANE");
        patient.setSex("F");
        patient.setHin("9999999901");
        patient.setYearOfBirth("1984");
        patient.setMonthOfBirth("05");
        patient.setDateOfBirth("14");
        return patient;
    }

    /** What the application itself answers on an Ontario site: OLIS is available, HL7 and polling are not. */
    private static OlisFeatureAvailability asReleased() {
        return new OlisFeatureAvailability(() -> "ON");
    }

    /** The provincial code lists as the clinic uploaded them; empty unless a test fills {@link #requestNomenclatureDao}. */
    private OlisNomenclatureLoaderService codeLists() {
        return new OlisNomenclatureLoaderService(requestNomenclatureDao, mock(OlisResultNomenclatureDao.class),
                securityInfoManager, FIXED_CLOCK);
    }

    private IntegrationPages query(OlisFeatureAvailability availability, OlisQueryGateway gateway) {
        return query(availability, gateway, mock(OlisConsentOverrideCoordinator.class));
    }

    private IntegrationPages query(OlisFeatureAvailability availability, OlisQueryGateway gateway,
            OlisConsentOverrideCoordinator coordinator) {
        return IntegrationPages.of(OlisQueryController.class, securityInfoManager, availability, configDao,
                demographicDao, gateway, new OlisFhirBundleParser(), coordinator, codeLists(), ingestion,
                patientResolver());
    }

    @Test
    void shouldSendTheNotesOnTheWholeReport_whenExecutingFhirQuery() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), eq("1001"))).thenReturn(true);
        Demographic demo = new Demographic();
        demo.setDemographicNo(1001);
        demo.setHin("9999999901");
        demo.setYearOfBirth("1984");
        demo.setMonthOfBirth("05");
        demo.setDateOfBirth("14");
        when(demographicDao.getDemographicById(1001)).thenReturn(demo);

        DiagnosticReport report = new DiagnosticReport();
        report.setId("fake-report");
        report.setStatus(DiagnosticReport.DiagnosticReportStatus.FINAL);
        report.addExtension().setUrl("http://ehealthontario.ca/fhir/StructureDefinition/ca-on-lab-ext-note")
                .addExtension("annotation", new Annotation().setText("FAKE specimen partly spilled"));
        Bundle bundle = new Bundle().setType(Bundle.BundleType.SEARCHSET);
        bundle.addEntry().setResource(report);
        OlisQueryGateway gateway = mock(OlisQueryGateway.class);
        when(gateway.executeFhirPatientQuery(any(), any(), any(), isNull())).thenReturn(new OlisFhirQueryResult(
                OlisTransactionLog.Outcome.SUCCESS, 200, List.of(report), List.of(bundle),
                new OlisFhirConsentDetector.ConsentDetectionResult(false, false, List.of(), List.of()),
                "FAKE-REQ-001", "FAKE-CORR-001", "FAKE-GTWY-001", "FAKE-LOB-001", "FAKE-SUP-001",
                false, null, "", 1, 0, 12L, 88L));

        request.setMethod("POST");
        request.setParameter("demographicNo", "1001");
        request.setParameter("transport", "FHIR_R4");
        request.setParameter("startDate", "2026-01-01");

        response = query(featureAvailability, gateway).send("/olis/query", request);

        JsonNode sent = new ObjectMapper().readTree(response.getContentAsString()).get("reports").get(0);
        assertThat(sent.path("reportNotes").path(0).asText()).isEqualTo("FAKE specimen partly spilled");
    }

    /**
     * One page with a consent warning and two reports: the first holds a plain test request and one that OLIS
     * marks as blocked, the second a plain, a masked and a grouped result; a member of the group belongs to
     * the marked request.
     */
    private static Bundle bundleWithConsentWarning(String code) {
        return FhirContext.forR4Cached().newJsonParser().parseResource(Bundle.class, """
                {"resourceType": "Bundle", "type": "searchset", "entry": [
                  {"resource": {"resourceType": "OperationOutcome", "issue": [{"severity": "warning",
                    "code": "suppressed", "details": {"coding": [{"code": "%s"}]}}]}},
                  {"resource": {"resourceType": "ServiceRequest", "id": "open", "status": "completed",
                    "intent": "order", "code": {"coding": [{"code": "TR90001-1", "display": "FAKE Open Panel"}]}}},
                  {"resource": {"resourceType": "ServiceRequest", "id": "marked", "status": "completed",
                    "intent": "order", "code": {"coding": [{"code": "TR90002-2", "display": "FAKE Marked Panel"}]},
                    "extension": [{"url":
                      "http://ehealthontario.ca/fhir/StructureDefinition/ca-on-lab-ext-record-block",
                      "valueBoolean": true}]}},
                  {"resource": {"resourceType": "Observation", "id": "o1", "status": "final",
                    "basedOn": [{"reference": "ServiceRequest/open"}], "code": {"text": "FAKE Open Result"},
                    "valueQuantity": {"value": 135, "unit": "g/L"}}},
                  {"resource": {"resourceType": "Observation", "id": "o2", "status": "final",
                    "basedOn": [{"reference": "ServiceRequest/marked"}], "code": {"text": "FAKE Marked Result"},
                    "valueQuantity": {"value": 88, "unit": "ug/L"}}},
                  {"resource": {"resourceType": "Observation", "id": "o3", "status": "final",
                    "code": {"text": "FAKE Heading"},
                    "hasMember": [{"reference": "Observation/o4"}, {"reference": "Observation/o5"}]}},
                  {"resource": {"resourceType": "Observation", "id": "o4", "status": "final",
                    "code": {"text": "FAKE Open Member"},
                    "valueString": "FAKE-MEMBER-SHOWN"}},
                  {"resource": {"resourceType": "Observation", "id": "o5", "status": "final",
                    "basedOn": [{"reference": "ServiceRequest/marked"}], "code": {"text": "FAKE Marked Member"},
                    "valueString": "FAKE-MEMBER-MARKED"}},
                  {"resource": {"resourceType": "Observation", "id": "o6", "status": "final",
                    "code": {"text": "FAKE Second Report Result"}, "valueString": "FAKE-SECOND-SHOWN",
                    "interpretation": [{"coding": [{"code": "H"}]}]}},
                  {"resource": {"resourceType": "Observation", "id": "o7", "status": "final",
                    "code": {"text": "FAKE Masked Result"},
                    "dataAbsentReason": {"coding": [{"code": "masked"}]}}},
                  {"resource": {"resourceType": "DiagnosticReport", "id": "first", "status": "final",
                    "code": {"text": "FAKE First Report"},
                    "basedOn": [{"reference": "ServiceRequest/open"}, {"reference": "ServiceRequest/marked"}],
                    "result": [{"reference": "Observation/o1"}, {"reference": "Observation/o2"}]}},
                  {"resource": {"resourceType": "DiagnosticReport", "id": "second", "status": "final",
                    "code": {"text": "FAKE Second Report"},
                    "result": [{"reference": "Observation/o6"}, {"reference": "Observation/o7"},
                               {"reference": "Observation/o3"}]}}
                ]}
                """.formatted(code));
    }

    @ParameterizedTest
    @ValueSource(strings = {"320", "920"})
    void shouldHideOnlyTheMaskedResult_whenTheAnswerCarriesAConsentWarning(String code) throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), eq("1001"))).thenReturn(true);
        when(demographicDao.getDemographicById(1001)).thenReturn(fakePatient());
        Bundle bundle = bundleWithConsentWarning(code);
        List<DiagnosticReport> found = bundle.getEntry().stream()
                .map(Bundle.BundleEntryComponent::getResource)
                .filter(DiagnosticReport.class::isInstance).map(DiagnosticReport.class::cast).toList();
        OlisFhirConsentDetector.ConsentDetectionResult consent = new OlisFhirConsentDetector().inspectBundle(bundle);
        OlisQueryGateway gateway = mock(OlisQueryGateway.class);
        when(gateway.executeFhirPatientQuery(any(), any(), any(), isNull())).thenReturn(new OlisFhirQueryResult(
                OlisTransactionLog.Outcome.SUCCESS, 200, found, List.of(bundle), consent,
                "FAKE-REQ-001", "FAKE-CORR-001", "FAKE-GTWY-001", "FAKE-LOB-001", "FAKE-SUP-001",
                false, null, code, 1, 0, 12L, 88L));
        request.setMethod("POST");
        request.setParameter("demographicNo", "1001");
        request.setParameter("startDate", "2026-01-01");

        response = query(asReleased(), gateway).send("/olis/query", request);

        JsonNode sent = new ObjectMapper().readTree(response.getContentAsString());
        // The mark on a returned request is no warning: it says that the result is sensitive, not that one is missing.
        assertThat(sent.path("blocked320").asBoolean()).isEqualTo("320".equals(code));
        assertThat(sent.path("blocked920").asBoolean()).isEqualTo("920".equals(code));
        assertThat(sent.path("consentNotices")).hasSize(1);
        assertThat(sent.path("reports")).hasSize(2);

        JsonNode open = sent.at("/reports/0/testRequests/0");
        assertThat(open.path("requestName").asText()).isEqualTo("FAKE Open Panel");
        assertThat(open.path("testRequestBlocked").asBoolean()).isFalse();
        assertThat(open.at("/observations/0/value").asText()).isEqualTo("135");
        assertThat(open.at("/observations/0/units").asText()).isEqualTo("g/L");
        // After 920 every result of the answer is one the patient has blocked.
        assertThat(open.path("requestNotes")).hasSize("920".equals(code) ? 1 : 0);
        JsonNode marked = sent.at("/reports/0/testRequests/1");
        assertThat(marked.path("requestName").asText()).isEqualTo("FAKE Marked Panel");
        assertThat(marked.path("testRequestBlocked").asBoolean()).isFalse();
        assertThat(marked.at("/observations/0/value").asText()).isEqualTo("88");
        assertThat(marked.at("/requestNotes/0").asText()).isEqualTo(OlisNormalizedReport.CONSENT_BLOCK_MARK);

        JsonNode second = sent.at("/reports/1/testRequests/0");
        assertThat(second.path("testRequestBlocked").asBoolean()).isFalse();
        assertThat(second.at("/observations/0/value").asText()).isEqualTo("FAKE-SECOND-SHOWN");
        assertThat(second.at("/observations/0/abnormalFlag").asText()).isEqualTo("H");
        assertThat(second.at("/observations/1/value").asText())
                .isEqualTo(OlisNormalizedReport.BLOCKED_RESULT_PLACEHOLDER);
        assertThat(second.at("/observations/2/childObservations/0/value").asText()).isEqualTo("FAKE-MEMBER-SHOWN");
        assertThat(second.at("/observations/2/childObservations/1/value").asText()).isEqualTo("FAKE-MEMBER-MARKED");
        assertThat(second.at("/requestNotes/0").asText()).isEqualTo(OlisNormalizedReport.CONSENT_BLOCK_MARK);
    }

    /**
     * A report of the patient of {@link #fakePatient()} with four practitioners, three collection times and two
     * test requests, one with some of its results. As from OLIS, it does not name the discipline.
     */
    private static Bundle bundleWithCollectionTimes(String gender) {
        return FhirContext.forR4Cached().newJsonParser().parseResource(Bundle.class, """
                {"resourceType": "Bundle", "type": "searchset", "entry": [
                  {"resource": {"resourceType": "Patient", "id": "p", "gender": "%s", "birthDate": "1984-05-14",
                    "identifier": [{"system": "https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-patient-hcn",
                        "type": {"coding": [{"code": "JHN"}]}, "value": "9999999901"}],
                    "name": [{"family": "FAKE-Doe", "given": ["FAKE-Jane"]}]}},
                  {"resource": {"resourceType": "Practitioner", "id": "d1", "name": [{"family": "FAKE-Order"}]}},
                  {"resource": {"resourceType": "Practitioner", "id": "d2", "name": [{"family": "FAKE-Attend"}]}},
                  {"resource": {"resourceType": "Practitioner", "id": "d3", "name": [{"family": "FAKE-Admit"}]}},
                  {"resource": {"resourceType": "Practitioner", "id": "d4", "name": [{"family": "FAKE-Copy"}]}},
                  {"resource": {"resourceType": "Encounter", "id": "e", "status": "finished", "class": {"code": "IMP"},
                    "participant": [
                      {"type": [{"coding": [{"code": "ATND"}]}], "individual": {"reference": "Practitioner/d2"}},
                      {"type": [{"coding": [{"code": "ADM"}]}], "individual": {"reference": "Practitioner/d3"}}]}},
                  {"resource": {"resourceType": "Specimen", "id": "s1", "receivedTime": "2026-12-18T04:45:00Z",
                    "collection": {"collectedDateTime": "2026-12-18T02:15:00Z"}}},
                  {"resource": {"resourceType": "Specimen", "id": "s2", "collection": {"collectedDateTime": "2026-12-18"}}},
                  {"resource": {"resourceType": "ServiceRequest", "id": "r1", "status": "unknown", "intent": "order",
                    "_status": {"extension": [{
                      "url": "http://ehealthontario.ca/fhir/StructureDefinition/ca-on-ext-lab-request-status",
                      "valueCoding": {"code": "partial"}}]},
                    "code": {"coding": [{"code": "TR90001-1", "display": "FAKE Timed"}]},
                    "requester": {"reference": "Practitioner/d1"}, "specimen": [{"reference": "Specimen/s1"}]}},
                  {"resource": {"resourceType": "ServiceRequest", "id": "r2", "status": "unknown", "intent": "order",
                    "_status": {"extension": [{
                      "url": "http://ehealthontario.ca/fhir/StructureDefinition/ca-on-ext-lab-request-status",
                      "valueCoding": {"code": "preliminary"}}]},
                    "code": {"coding": [{"code": "TR90002-2", "display": "FAKE Dated"}]},
                    "specimen": [{"reference": "Specimen/s2"}]}},
                  {"resource": {"resourceType": "DiagnosticReport", "id": "r", "status": "partial",
                    "code": {"text": "FAKE Report"},
                    "subject": {"reference": "Patient/p"}, "encounter": {"reference": "Encounter/e"},
                    "issued": "2026-12-18T13:00:00.000Z", "resultsInterpreter": [{"reference": "Practitioner/d4"}],
                    "basedOn": [{"reference": "ServiceRequest/r1"}, {"reference": "ServiceRequest/r2"}]}}
                ]}
                """.formatted(gender));
    }

    /** What the result list gets for {@link #bundleWithCollectionTimes(String)} searched from this patient's chart. */
    private JsonNode reportSentFor(Demographic chart, String gender) throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), eq("1001"))).thenReturn(true);
        when(demographicDao.getDemographicById(1001)).thenReturn(chart);
        OlisQueryGateway gateway = mock(OlisQueryGateway.class);
        when(gateway.executeFhirPatientQuery(any(), any(), any(), isNull())).thenReturn(new OlisFhirQueryResult(
                OlisTransactionLog.Outcome.SUCCESS, 200, List.of(), List.of(bundleWithCollectionTimes(gender)),
                new OlisFhirConsentDetector.ConsentDetectionResult(false, false, List.of(), List.of()),
                "FAKE-REQ-001", "FAKE-CORR-001", "FAKE-GTWY-001", "FAKE-LOB-001", "FAKE-SUP-001",
                false, null, "", 1, 0, 12L, 88L));
        request.setMethod("POST");
        request.setParameter("demographicNo", "1001");
        request.setParameter("hin", "9999999901");
        String chartBirthDate = OlisPatientIdentity.birthDate(chart);
        if (chartBirthDate != null && !chartBirthDate.isBlank()) {
            request.setParameter("birthDate", chartBirthDate);
        }
        request.setParameter("startDate", "2026-01-01");
        response = query(asReleased(), gateway).send("/olis/query", request);
        return new ObjectMapper().readTree(response.getContentAsString()).at("/reports/0");
    }

    @Test
    void shouldSendClinicTimesAndPractitioners_forTheResultList() throws Exception {
        JsonNode sent = reportSentFor(fakePatient(), "female");

        DateTimeFormatter clinic = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());
        assertThat(sent.at("/testRequests/0/specimenCollectedAt").asText())
                .isEqualTo(clinic.format(Instant.parse("2026-12-18T02:15:00Z")));
        assertThat(sent.at("/testRequests/0/specimenReceivedAt").asText())
                .isEqualTo(clinic.format(Instant.parse("2026-12-18T04:45:00Z")));
        assertThat(sent.at("/testRequests/1/specimenCollectedAt").asText()).isEqualTo("2026-12-18");
        assertThat(sent.path("issuedTimestamp").asText())
                .isEqualTo(clinic.format(Instant.parse("2026-12-18T13:00:00Z")));
        assertThat(sent.path("orderingProvider").asText()).isEqualTo("FAKE-Order");
        assertThat(sent.path("attendingProvider").asText()).isEqualTo("FAKE-Attend");
        assertThat(sent.path("admittingProvider").asText()).isEqualTo("FAKE-Admit");
        assertThat(sent.path("copiedToProviders")).hasSize(1);
        assertThat(sent.at("/copiedToProviders/0").asText()).isEqualTo("FAKE-Copy");
        assertThat(sent.at("/patient/name").asText()).isEqualTo("FAKE-Jane FAKE-Doe");
        assertThat(sent.at("/patient/birthDate").asText()).isEqualTo("1984-05-14");
        assertThat(sent.at("/patient/sex").asText()).isEqualTo("F");
        assertThat(sent.at("/patient/hin").asText()).isEqualTo("9999999901");
        assertThat(sent.at("/patient/matched").asBoolean()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"female, true", "male, false"})
    void shouldMarkWhatTheLaboratoryHasSentItself_forThePatientOfTheChart(String gender, boolean marked) throws Exception {
        when(ingestion.findReceivedFromLaboratory(any(), eq(1001))).thenAnswer(asked -> asked.getArgument(0));

        assertThat(reportSentFor(fakePatient(), gender).path("receivedFromLaboratory").asBoolean(!marked)).isEqualTo(marked);
    }

    @Test
    void shouldNotMarkTheResultAsMatched_whenAnEarlierChartDisagreesOnTheIssuer() throws Exception {
        Demographic current = fakePatient();
        current.setHcType("OT");
        mergePreviousBcCard();

        JsonNode sent = reportSentFor(current, "female");

        assertThat(sent.at("/patient/matched").asBoolean(true)).isFalse();
        verifyNoInteractions(ingestion);
    }

    @ParameterizedTest
    @CsvSource({"F, 14, true", "F, 15, false", "M, 14, false", "MISSING, 14, false"})
    void shouldCheckTheFilingChartBeforeMarkingAMatch_whenTheOpenChartWasMerged(
            String sex, String day, boolean expected) throws Exception {
        var link = new DemographicMerged();
        link.setDemographicNo(1001);
        link.setMergedTo(1002);
        when(mergedDao.findCurrentByDemographicNo(1001)).thenReturn(List.of(link));
        if (!"MISSING".equals(sex)) {
            Demographic remaining = fakePatient();
            remaining.setDemographicNo(1002);
            remaining.setSex(sex);
            remaining.setDateOfBirth(day);
            when(demographicDao.getDemographicById(1002)).thenReturn(remaining);
        }
        when(ingestion.findReceivedFromLaboratory(any(), eq(1001))).thenAnswer(asked -> asked.getArgument(0));

        JsonNode sent = reportSentFor(fakePatient(), "female");

        assertThat(sent.at("/patient/matched").asBoolean(!expected)).isEqualTo(expected);
        assertThat(sent.path("receivedFromLaboratory").asBoolean(!expected)).isEqualTo(expected);
        if (!expected) verifyNoInteractions(ingestion);
    }

    private void mergePreviousBcCard() {
        var link = new DemographicMerged();
        link.setDemographicNo(1002);
        link.setMergedTo(1001);
        when(mergedDao.findCurrentByDemographicNo(1002)).thenReturn(List.of(link));
        when(mergedDao.findCurrentByMergedTo(1001)).thenReturn(List.of(link));
        Demographic previous = fakePatient();
        previous.setDemographicNo(1002);
        previous.setHcType("BC");
        when(demographicDao.getDemographicById(1002)).thenReturn(previous);
    }

    @Test
    void shouldTellSomeResultsFromPreliminaryOnes_inTheResultList() throws Exception {
        JsonNode sent = reportSentFor(fakePatient(), "female");

        assertThat(sent.at("/testRequests/0/requestName").asText()).isEqualTo("FAKE Timed");
        assertThat(sent.at("/testRequests/0/resultStatus").asText()).isEqualTo("A");
        assertThat(sent.at("/testRequests/1/resultStatus").asText()).isEqualTo("P");
    }

    @Test
    void shouldNameTheDisciplineOfEachTest_fromTheUploadedCodeList() throws Exception {
        OlisRequestNomenclature listed = new OlisRequestNomenclature();
        listed.setCode("TR90001-1");
        listed.setName("FAKE Timed");
        listed.setCategory("Chemistry");
        when(requestNomenclatureDao.findByCode("TR90001-1")).thenReturn(Optional.of(listed));

        JsonNode sent = reportSentFor(fakePatient(), "female");

        assertThat(sent.at("/testRequests/0/discipline").asText()).isEqualTo("Chemistry");
        assertThat(sent.at("/testRequests/1/discipline").asText("missing"))
                .as("a code that is not on the clinic's list").isEmpty();
    }

    /** OLIS knows male, female and unknown only, and a laboratory may leave out accents and apostrophes. */
    @ParameterizedTest
    @CsvSource({"X, FAKE-DOE, unknown", "O, FAKE-DOE, unknown", "U, FAKE-DOE, unknown", "X, FAKE-DOE, female",
            "O, FAKE-DOE, male", "F, Fake-Do\u00e9, female", "F, FAKE D'OE, female"})
    void shouldCallThePatientMatched_whenNothingContradictsTheChart(String sex, String lastName, String gender)
            throws Exception {
        Demographic chart = fakePatient();
        chart.setSex(sex);
        chart.setLastName(lastName);

        assertThat(reportSentFor(chart, gender).at("/patient/matched").asBoolean()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"F, male", "M, female", "F, unknown", "M, unknown"})
    void shouldCallThePatientUnmatched_whenOlisStatesAnotherSex(String sex, String gender) throws Exception {
        Demographic chart = fakePatient();
        chart.setSex(sex);

        assertThat(reportSentFor(chart, gender).at("/patient/matched").asBoolean(true)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"other sex", "no sex", "other birth date", "other last name"})
    void shouldCallThePatientUnmatched_whenOneIdentifierDiffersFromTheChart(String difference) throws Exception {
        Demographic chart = fakePatient();
        switch (difference) {
            case "other sex" -> chart.setSex("M");
            case "no sex" -> chart.setSex(null);
            case "other birth date" -> chart.setDateOfBirth("15");
            default -> chart.setLastName("FAKE-SMITH");
        }

        JsonNode sent = reportSentFor(chart, "female");

        assertThat(sent.at("/patient/name").asText()).isEqualTo("FAKE-Jane FAKE-Doe");
        assertThat(sent.at("/patient/matched").asBoolean(true)).isFalse();
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            "14, 1984-05-15",
            "null, 1984-05-14",
            "null, null"})
    void shouldNotAskOlisForATypedBirthDate_whenItDiffersFromTheChartOrTheChartHasNone(
            String chartDay, String submittedBirthDate) throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), eq("1001"))).thenReturn(true);
        Demographic chart = fakePatient();
        chart.setDateOfBirth(chartDay);
        when(demographicDao.getDemographicById(1001)).thenReturn(chart);
        OlisQueryGateway gateway = mock(OlisQueryGateway.class);

        request.setMethod("POST");
        request.setParameter("demographicNo", "1001");
        request.setParameter("hin", "9999999901");
        if (submittedBirthDate != null) {
            request.setParameter("birthDate", submittedBirthDate);
        }
        request.setParameter("startDate", "2026-01-01");

        response = query(asReleased(), gateway).send("/olis/query", request);

        verifyNoInteractions(gateway);
        assertThat(response.getStatus()).isEqualTo(400);
        JsonNode reply = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(reply.path("ok").asBoolean(true)).isFalse();
        assertThat(reply.path("errorCode").asText()).isEqualTo("VALIDATION_ERROR");
    }

    @Test
    void shouldStreamPdfWithSecurityHeaders_whenPrintingStoredOlisLab() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), eq("1001"))).thenReturn(true);
        String hl7 = "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|FAKE-CLINIC|20261220100000-0500||ORU^R01|FAKE-PRT-1|P|2.5.1\r"
                + "PID|1||9999999901^ON^^JHN^ON||FAKE-PRINT^FAKE-USER||19840514|F\r"
                + "ORC|RE|FAKE-P1|FAKE-F1|FAKE-PGN-PRT||CM\r"
                + "OBR|1|FAKE-P1|FAKE-F1|TR10001-1^Glucose^HL79901|||20261220080000-0500|||||||||||||||20261220090000-0500||CH|F\r"
                + "OBX|1|NM|14749-6^Glucose^LN|1|5.4|mmol/L|3.6 - 6.0|N|||F\r";
        Hl7TextMessage stored = new Hl7TextMessage();
        stored.setType("OLIS_HL7");
        stored.setBase64EncodedeMessage(Base64.getEncoder().encodeToString(hl7.getBytes(StandardCharsets.UTF_8)));

        Hl7TextMessageDao msgDao = mock(Hl7TextMessageDao.class);
        when(msgDao.find(501)).thenReturn(stored);

        PatientLabRouting routing = new PatientLabRouting();
        routing.setDemographicNo(1001);
        PatientLabRoutingDao routingDao = mock(PatientLabRoutingDao.class);
        when(routingDao.findByLabNoAndLabType(501, PatientLabRoutingDao.HL7)).thenReturn(List.of(routing));

        request.setMethod("GET");
        request.setParameter("labNo", "501");

        IntegrationPages printing = printing(msgDao, routingDao, mock(OlisConsentOverrideCoordinator.class));

        response = printing.send("/olis/pdf", request);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo("application/pdf;charset=UTF-8");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
        assertThat(response.getContentAsByteArray()).startsWith("%PDF-".getBytes(StandardCharsets.US_ASCII));
        // The request names no patient: the entry carries the one the lab belongs to.
        audit.verify(() -> LogAction.addLog(loggedInInfo, LogConst.READ, LogConst.CON_OLIS, "501", "1001", "print"));
    }

    @Test
    void shouldExposeOnlyNonSecretVaultStatus_whenViewingAdminSettingsWhileDisabled() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_admin.olis"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_admin.olis"), eq("w"), isNull())).thenReturn(false);

        OlisVaultStatus status = new OlisVaultStatus(
                false, false, false, "OLIS", "/DiagnosticReport", "https://hial.example.invalid/olis",
                "CARLOS", "FAKE-CLINIC", "FAKE-HIC", "FAKE-HIC-NAME", 15, 10, 60, 4_194_304, 3, 0,
                "pcoi", "fhir", true, "CN=FAKE-MTLS", Instant.parse("2028-01-01T00:00:00Z"),
                true, "CN=FAKE-WSS", Instant.parse("2028-01-01T00:00:00Z"), true, true, null, null, null);
        OlisCredentialVaultService vaultService = mock(OlisCredentialVaultService.class);
        when(vaultService.getStatus(any())).thenReturn(status);

        OlisProviderPollStateDao pollStateDao = mock(OlisProviderPollStateDao.class);
        OlisPollRunDao pollRunDao = mock(OlisPollRunDao.class);
        OlisAlertEventDao alertEventDao = mock(OlisAlertEventDao.class);
        OlisNomenclatureLoaderService nomenclature = mock(OlisNomenclatureLoaderService.class);
        when(pollStateDao.findAllTargets()).thenReturn(List.of());
        when(pollRunDao.findRecent(anyInt())).thenReturn(List.of());
        when(alertEventDao.findUnacknowledged(anyInt())).thenReturn(List.of());
        when(nomenclature.countRequestCodes()).thenReturn(12L);
        when(nomenclature.countResultCodes()).thenReturn(24L);

        request.setMethod("GET");

        IntegrationPages settings = settings(featureAvailability, vaultService, pollStateDao, pollRunDao, alertEventDao,
                nomenclature, mock(ProviderDao.class));
        settings.send("/admin/olis/settings", request);

        assertThat(settings.page()).isEqualTo("admin/olis/settings");
        assertThat(request.getAttribute("olisStatus")).isSameAs(status);
        assertThat(request.getAttribute("olisCanWrite")).isEqualTo(false);
        assertThat(request.getAttribute("olisRequestNomenclatureCount")).isEqualTo(12L);
        assertThat(request.getAttribute("olisResultNomenclatureCount")).isEqualTo(24L);
    }

    @Test
    void shouldFilterConsentReportByLastNameOnlyOnPost_andIgnoreGetLastNameParam() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_admin.olis"), eq("r"), isNull())).thenReturn(true);

        OlisConsentOverrideLog row1 = new OlisConsentOverrideLog();
        row1.setDemographicNo(101);
        OlisConsentOverrideLog row2 = new OlisConsentOverrideLog();
        row2.setDemographicNo(102);

        OlisConsentOverrideLogDao dao = mock(OlisConsentOverrideLogDao.class);
        when(dao.findRecent(anyInt())).thenReturn(List.of(row1, row2));
        when(dao.findByDemographicNos(eq(List.of(101)), anyInt())).thenReturn(List.of(row1));

        Demographic d1 = new Demographic();
        d1.setDemographicNo(101);
        d1.setLastName("FAKE-ALPHA");
        Demographic d2 = new Demographic();
        d2.setDemographicNo(102);
        d2.setLastName("FAKE-BETA");
        when(demographicDao.getDemographicById(101)).thenReturn(d1);
        when(demographicDao.getDemographicById(102)).thenReturn(d2);
        when(demographicDao.searchDemographic("ALPHA")).thenReturn(List.of(d1, d2));

        IntegrationPages reports = IntegrationPages.of(OlisAuditController.class, securityInfoManager, dao,
                demographicDao);

        request.setMethod("GET");
        request.setParameter("patientLastName", "ALPHA");
        reports.send("/admin/olis/consentReport", request);
        assertThat(reports.page()).isEqualTo("admin/olis/consentReport");
        assertThat((List<?>) request.getAttribute("olisConsentRows")).hasSize(2);
        assertThat(request.getAttribute("olisLastNameFilter")).isEqualTo("");
        audit.verify(() -> LogAction.addLog(
                loggedInInfo, LogConst.READ, LogConst.CON_OLIS, "consentReport", null, "consentReport"));

        request = new MockHttpServletRequest("POST", "/carlos/admin/olis/consentReport");
        request.setContextPath("/carlos");
        request.getSession(true).setAttribute(loggedInInfo.LOGGED_IN_INFO_KEY, loggedInInfo);
        request.setParameter("patientLastName", "ALPHA");

        reports.send("/admin/olis/consentReport", request);
        assertThat(reports.page()).isEqualTo("admin/olis/consentReport");
        assertThat((List<?>) request.getAttribute("olisConsentRows")).hasSize(1);
        assertThat(request.getAttribute("olisLastNameFilter")).isEqualTo("ALPHA");
        // The entry says that the list was narrowed down, never by which name.
        audit.verify(() -> LogAction.addLog(
                loggedInInfo, LogConst.READ, LogConst.CON_OLIS, "consentReport", null, "consentReport filtered"));
    }

    @ParameterizedTest
    @CsvSource({"POST, consentReport", "GET, consentReport", "GET, transactionLog"})
    void shouldServeAsManyRows_asThePageOffers(String method, String report) throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_admin.olis"), eq("r"), isNull())).thenReturn(true);
        OlisConsentOverrideLogDao overrides = mock(OlisConsentOverrideLogDao.class);
        OlisTransactionLogDao transactions = mock(OlisTransactionLogDao.class);
        request.setMethod(method);
        request.setParameter("limit", "500");

        administration(overrides, transactions).send("/admin/olis/" + report, request);

        if (report.equals("consentReport")) {
            verify(overrides).findRecent(500);
        } else {
            verify(transactions).findRecent(500);
        }
        assertThat(request.getAttribute("olisLimit")).isEqualTo(500);
    }

    @ParameterizedTest
    @CsvSource({"POST, consentReport, FAKE12", "GET, transactionLog, FAKE12", "POST, consentReport, 9999999901",
            "GET, transactionLog, 9999999901", "GET, transactionLog, 0", "POST, consentReport, -5"})
    void shouldSayAtTheField_thatThisIsNoPatientNumber(String method, String report, String typed) throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_admin.olis"), eq("r"), isNull())).thenReturn(true);
        OlisConsentOverrideLogDao overrides = mock(OlisConsentOverrideLogDao.class);
        OlisTransactionLogDao transactions = mock(OlisTransactionLogDao.class);
        request.setMethod(method);
        request.setParameter("demographicNo", typed);

        IntegrationPages reports = administration(overrides, transactions);
        response = reports.send("/admin/olis/" + report, request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(reports.page()).isEqualTo("admin/olis/" + report);
        assertThat(request.getAttribute("olisDemoFilter")).isEqualTo(typed);
        assertThat(request.getAttribute("olisDemoFilterInvalid")).isEqualTo(true);
        verifyNoInteractions(overrides, transactions);
        audit.verifyNoInteractions();
    }

    private IntegrationPages administration(OlisConsentOverrideLogDao overrides, OlisTransactionLogDao transactions) {
        return IntegrationPages.of(OlisAuditController.class, securityInfoManager, overrides, demographicDao,
                transactions);
    }

    @ParameterizedTest
    @CsvSource({"/admin/olis/consentReport, limit", "/admin/olis/transactionLog, limit",
            "/admin/olis/settings, pollTarget", "/admin/olis/settings, loaded", "/admin/olis/settings, skipped"})
    void shouldRefuseANumber_thatCannotBeRead(String address, String field) throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_admin.olis"), any(), isNull())).thenReturn(true);
        request.setMethod("GET");
        request.setParameter(field, "FAKE12");

        response = IntegrationPages.of(address.endsWith("settings") ? OlisSettingsController.class
                : OlisAuditController.class, securityInfoManager).send(address, request);

        assertThat(response.getStatus()).isEqualTo(400);
        audit.verifyNoInteractions();
    }

    @ParameterizedTest
    @CsvSource({"/olis/consentDecision, transactionLogId", "/olis/viewletOutcome, dropped"})
    void shouldRecordNothing_whenANumberCannotBeRead(String address, String field) throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), any())).thenReturn(true);
        OlisConsentOverrideCoordinator coordinator = mock(OlisConsentOverrideCoordinator.class);
        request.setMethod("POST");
        request.setParameter("demographicNo", "1001");
        request.setParameter(field, "FAKE12");

        response = consent(coordinator).send(address, request);

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(coordinator);
    }

    @ParameterizedTest
    @CsvSource({"payload, MSH|^~\\&|FAKE-LAB", "labNo, 501"})
    void shouldPrintNothing_whenThePostNamesNoResultOfTheSearch(String field, String value) throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), eq("1001"))).thenReturn(true);
        Hl7TextMessageDao messages = mock(Hl7TextMessageDao.class);
        request.setMethod("POST");
        request.setParameter("demographicNo", "1001");
        request.setParameter("format", "HL7");
        request.setParameter(field, value);

        response = printing(messages, mock(PatientLabRoutingDao.class), mock(OlisConsentOverrideCoordinator.class))
                .send("/olis/pdf", request);

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getContentAsByteArray()).isEmpty();
        verifyNoInteractions(messages);
        audit.verifyNoInteractions();
    }

    @Test
    void shouldHandleImportViewletPollAndTransactionLogActions_withStrictGuards() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), any())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("w"), any())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_admin.olis"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_admin.olis"), eq("w"), isNull())).thenReturn(true);

        // The import
        when(ingestion.importIntoChart(any(), eq(1001), eq(1001), eq("999998")))
                .thenReturn(new OlisIngestionResult(
                        OlisIngestionResult.Status.INGESTED, 777, "FAKE-FP", 1001,
                        List.of("999998"), List.of(), false, 1,
                        LabAttachmentReference.stored("HL7", 777)));
        when(demographicDao.getDemographicById(1001)).thenReturn(chart("FAKE-IMP", "9999999901"));
        request.setMethod("POST");
        request.setParameter("demographicNo", "1001");
        request.setParameter("resultHandle",
                storeSearchResult(reportOf("FAKE-PGN-IMP", "9999999901", "FAKE-IMP", "19840514", "F")));
        response = importing(ingestion, mock(OlisConsentOverrideCoordinator.class)).send("/olis/import", request);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("777");

        // The two messages of the consent viewlet
        OlisAuditLogService auditLogService = mock(OlisAuditLogService.class);
        request = new MockHttpServletRequest("POST", "/carlos/olis/viewletAttempt");
        request.getSession(true).setAttribute(loggedInInfo.LOGGED_IN_INFO_KEY, loggedInInfo);
        request.setParameter("status", "LOADED");
        response = consent(auditLogService).send("/olis/viewletAttempt", request);
        assertThat(response.getStatus()).isEqualTo(200);

        OlisConsentOverrideCoordinator coordinator = mock(OlisConsentOverrideCoordinator.class);
        when(coordinator.completeFhirPcoiSession(any(), any(), any(), anyInt(), any(), any(), any(), any(), anyInt()))
                .thenReturn(DhdrConsentCodes.FinalOutcome.OVERRIDE_REPORTED);
        request = new MockHttpServletRequest("POST", "/carlos/olis/viewletOutcome");
        request.getSession(true).setAttribute(loggedInInfo.LOGGED_IN_INFO_KEY, loggedInInfo);
        OlisSearchSessionStore.storePcoiSession(
                request.getSession(true),
                new OlisSearchSessionStore.StoredPcoiSession(
                        "999998", 1001, "https://cms.example.invalid/topic/1", "fake-topic-hash",
                        null, null, null, null, null,
                        PcoiConsentCodes.BlockType.PATIENT_920,
                        PcoiConsentCodes.ConsentBasis.PATIENT_EXPRESS,
                        "FAKE clinical reason", 77L, FIXED_CLOCK.instant().plusSeconds(300)));
        request.setParameter("demographicNo", "1001");
        request.setParameter("ending", "MESSAGE");
        response = consent(coordinator, auditLogService).send("/olis/viewletOutcome", request);
        assertThat(response.getContentAsString()).contains("\"overrideGranted\":true");

        // The manual poll
        when(featureAvailability.isHl7TransportOffered()).thenReturn(true);
        OlisPollingOrchestrator orchestrator = mock(OlisPollingOrchestrator.class);
        OlisPollRun finished = new OlisPollRun();
        finished.setStatus("SUCCESS");
        when(orchestrator.runManualPoll(loggedInInfo)).thenReturn(finished);
        request = new MockHttpServletRequest("POST", "/carlos/admin/olis/pollNow");
        request.setContextPath("/carlos");
        request.getSession(true).setAttribute(loggedInInfo.LOGGED_IN_INFO_KEY, loggedInInfo);
        response = polling(featureAvailability, orchestrator).send("/admin/olis/pollNow", request);
        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getHeader("Location")).isEqualTo("/carlos/admin/olis/settings?outcome=POLLED");
        verify(orchestrator).runManualPoll(loggedInInfo);

        // The transaction log
        OlisTransactionLogDao txDao = mock(OlisTransactionLogDao.class);
        when(txDao.findRecent(anyInt())).thenReturn(List.of());
        request = new MockHttpServletRequest("GET", "/carlos/admin/olis/transactionLog");
        request.getSession(true).setAttribute(loggedInInfo.LOGGED_IN_INFO_KEY, loggedInInfo);
        IntegrationPages log = IntegrationPages.of(OlisAuditController.class, securityInfoManager, txDao);
        log.send("/admin/olis/transactionLog", request);
        assertThat(log.page()).isEqualTo("admin/olis/transactionLog");
        audit.verify(() -> LogAction.addLog(
                loggedInInfo, LogConst.READ, LogConst.CON_OLIS, "transactionLog", null, "transactionLog"));
    }

    @Test
    void shouldRejectForgedOverrideFlagsOnImportAndPdf_whenNoServerOverrideExists() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), eq("1001"))).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("w"), eq("1001"))).thenReturn(true);

        OlisConsentOverrideCoordinator coordinator = mock(OlisConsentOverrideCoordinator.class);
        when(coordinator.hasVerifiedActiveOverride(eq("999998"), eq(1001), any())).thenReturn(false);

        // Forged HL7 containing ZPD/ZBX override flags ('Y|Y') without server-recorded override
        String forgedHl7 = String.join("\r",
                "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|FAKE-CLINIC|20261220100000-0500||ORU^R01|FAKE-FORGE|P|2.5.1",
                "PID|1||9999999901^ON^^JHN^ON||FAKE-FORGE^FAKE-PT||19840514|F",
                "ZPD|1|Y|Y",
                "ORC|RE|FAKE-P1|FAKE-F1|FAKE-PGN-FRG||CM",
                "OBR|1|FAKE-P1|FAKE-F1|TR10001-1^Glucose^HL79901|||20261220080000-0500||||||||||||||||||F",
                "OBX|1|NM|14749-6^Glucose^LN|1|5.4|mmol/L|3.6 - 6.0|N|||F",
                "ZBX|1|1|Y|Y");

        request.setMethod("POST");
        request.setParameter("demographicNo", "1001");
        request.setParameter("format", "HL7");
        request.setParameter("payload", forgedHl7);
        // The import takes no posted report; the forged flag of the request itself is refused.
        request.setParameter("resultHandle",
                storeSearchResult(reportOf("FAKE-PGN-FRG", "9999999901", "FAKE-FORGE", "19840514", "F")));
        request.setParameter("overrideApplied", "true");

        response = importing(ingestion, coordinator).send("/olis/import", request);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("CONSENT_OVERRIDE_NOT_VERIFIED");
        verifyNoInteractions(ingestion);
        audit.verify(() -> LogAction.addLog(loggedInInfo, LogConst.REFUSED, LogConst.CON_OLIS, null, "1001",
                "import: no verified consent override"));

        // Printing refuses the forged flag as well
        IntegrationPages printing = printing(mock(Hl7TextMessageDao.class), mock(PatientLabRoutingDao.class), coordinator);
        response = printing.send("/olis/pdf", request);
        assertThat(response.getStatus()).isEqualTo(403);
        audit.verify(() -> LogAction.addLog(loggedInInfo, LogConst.REFUSED, LogConst.CON_OLIS, null, "1001", "print"));

        // Once the server has recorded the override, the same request prints
        when(coordinator.hasVerifiedActiveOverride(
                eq("999998"), eq(1001), eq(OlisTransactionLog.Transport.FHIR_R4))).thenReturn(true);
        response = printing.send("/olis/pdf", request);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo("application/pdf;charset=UTF-8");
        audit.verify(() -> LogAction.addLog(loggedInInfo, LogConst.READ, LogConst.CON_OLIS, null, "1001", "print"));
    }

    @Test
    void shouldOmitRawHl7MessageAndReturnSessionHandle_whenExecutingHl7Query() throws Exception {
        when(featureAvailability.isHl7TransportOffered()).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), eq("1001"))).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("w"), eq("1001"))).thenReturn(true);

        Demographic demo = new Demographic();
        demo.setDemographicNo(1001);
        demo.setLastName("FAKE-HANDLE");
        demo.setFirstName("FAKE-PT");
        demo.setHin("9999999901");
        demo.setSex("F");
        demo.setYearOfBirth("1984");
        demo.setMonthOfBirth("05");
        demo.setDateOfBirth("14");
        when(demographicDao.getDemographicById(1001)).thenReturn(demo);

        String rspK11 = String.join("\r",
                "MSH|^~\\&|OLIS|FAKE-HIAL-LAB|CARLOS|CARLOS|20261220120000||RSP^K11|FAKE-HDL-1|P|2.5.1",
                "MSA|AA|FAKE-Q1",
                "QAK|FAKE-Q1|OK|Z01",
                "PID|1||9999999901^^^ON^JHN^AB||FAKE-HANDLE^FAKE-PT||19840514|F",
                "ORC|RE|FAKE-P1|FAKE-F1|FAKE-PGN-HDL",
                "OBR|1|FAKE-P1|FAKE-F1|TR10101-1^CBC^LN|||202612200900||||||||||||||||||F",
                "ZBR|1|FAKE-COLL|FAKE-PERF|FAKE-REPORT-LAB|FAKE-DEST",
                "OBX|1|NM|718-7^Hemoglobin^LN|1|62|g/L|120-160|CR|||F",
                "OBX|2|ST|99999-9^Confidential^LN|2|FAKE-SECRET-HL7-VALUE|g/L|0-1|HH|||F",
                "ZBX|2|2|Y|N");

        OlisQueryGateway gateway = mock(OlisQueryGateway.class);
        when(gateway.executeHl7ClinicianQuery(any(), any())).thenReturn(new OlisHl7SearchResult(
                OlisHl7SearchResult.Completion.COMPLETE, new OlisHl7v251ResponseParser().parse(rspK11).reports(),
                List.of(), false, null, List.of(), 404L));

        OlisConsentOverrideCoordinator coordinator = mock(OlisConsentOverrideCoordinator.class);
        when(coordinator.allowedFrameOrigins()).thenReturn(List.of("https://pcoi.example.invalid"));

        request.setMethod("POST");
        request.setParameter("demographicNo", "1001");
        request.setParameter("transport", "HL7_SOAP");
        request.setParameter("profile", "Z01");
        request.setParameter("startDate", "2026-12-01");

        response = query(featureAvailability, gateway, coordinator).send("/olis/query", request);

        assertThat(response.getStatus()).isEqualTo(200);
        String json = response.getContentAsString();
        assertThat(json)
                .doesNotContain("rawHl7Message")
                .doesNotContain("MSH|^~\\&")
                .doesNotContain("FAKE-SECRET-HL7-VALUE")
                .contains("\"transactionLogId\":404")
                .contains("\"reportingLab\"")
                .contains("FAKE-REPORT-LAB")
                .contains("\"severity\":\"CRITICAL\"");

        JsonNode tree = new ObjectMapper().readTree(json);
        String resultHandle = tree.get("resultHandle").asText();
        assertThat(resultHandle).isNotBlank();

        // Import using the session-issued resultHandle must succeed without raw HL7 round-tripping
        when(ingestion.importIntoChart(any(), eq(1001), eq(1001), eq("999998")))
                .thenReturn(new OlisIngestionResult(
                        OlisIngestionResult.Status.INGESTED, 909, "FAKE-FP-HDL", 1001,
                        List.of("999998"), List.of(), false, 1,
                        LabAttachmentReference.stored("HL7", 909)));

        MockHttpServletRequest importReq = new MockHttpServletRequest("POST", "/carlos/olis/import");
        importReq.setSession(request.getSession(false));
        importReq.setParameter("demographicNo", "1001");
        importReq.setParameter("resultHandle", resultHandle);

        MockHttpServletResponse importResp = importing(ingestion, coordinator).send("/olis/import", importReq);
        assertThat(importResp.getStatus()).isEqualTo(200);
        assertThat(importResp.getContentAsString()).contains("\"labNumber\":909");
    }

    @Test
    void shouldRefuseTheImport_whenTheChartDoesNotExist() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("w"), eq("1099"))).thenReturn(true);
        String handle = storeFhirSearchResult(1099);
        when(ingestion.importIntoChart(any(), anyInt(), anyInt(), any())).thenReturn(ingestedInto(1099));
        request.setMethod("POST");
        request.setParameter("demographicNo", "1099");
        request.setParameter("resultHandle", handle);

        response = importing(ingestion, mock(OlisConsentOverrideCoordinator.class)).send("/olis/import", request);

        verifyNoInteractions(ingestion);
        assertThat(response.getStatus()).isEqualTo(400);
        JsonNode reply = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(reply.path("ok").asBoolean()).isFalse();
        assertThat(reply.path("errorCode").asText()).isEqualTo("CHART_NOT_FOUND");
        assertThat(reply.path("message").asText()).isEqualTo(LocaleUtils.getMessage(request, "olis.search.import.noChart"));
        audit.verify(() -> LogAction.addLog(
                loggedInInfo, LogConst.REFUSED, LogConst.CON_OLIS, null, null, "import: no chart 1099"));
    }

    @Test
    void shouldImportTheSearchResult_whenTheChartExists() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("w"), eq("1001"))).thenReturn(true);
        when(demographicDao.getDemographicById(1001)).thenReturn(chart("FAKE-TREMBLAY", "9999999901"));
        String handle = storeSearchResult(reportOf("FAKE-OWN", "9999999901", "FAKE-TREMBLAY", "19840514", "F"));
        when(ingestion.importIntoChart(any(), eq(1001), eq(1001), eq("999998"))).thenReturn(ingestedInto(1001));
        request.setMethod("POST");
        request.setParameter("demographicNo", "1001");
        request.setParameter("resultHandle", handle);

        response = importing(ingestion, mock(OlisConsentOverrideCoordinator.class)).send("/olis/import", request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("\"matchedDemographicNo\":1001");
        audit.verify(() -> LogAction.addLog(
                loggedInInfo, LogConst.IMPORT, LogConst.CON_OLIS, "811", "1001", "INGESTED"));
    }

    @Test
    void shouldStopAndAuditTheRefusal_whenTheChartChangesBetweenReports() throws Exception {
        thePatientHasTheChart("FAKE-TREMBLAY", "9999999901");
        String handle = storeSearchResult(
                reportOf("FAKE-FIRST", "9999999901", "FAKE-TREMBLAY", "19840514", "F"),
                reportOf("FAKE-SECOND", "9999999901", "FAKE-TREMBLAY", "19840514", "F"));
        when(ingestion.importIntoChart(any(), eq(1001), eq(1001), eq("999998")))
                .thenReturn(ingestedInto(1001)).thenThrow(new OlisInboxIngestionService.ChartChangedException());

        JsonNode reply = importResults(handle, "true");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(reply.path("errorCode").asText()).isEqualTo("CHART_CHANGED");
        assertThat(reply.path("message").asText()).isEqualTo(LocaleUtils.getMessage(request, "olis.search.import.unknown"));
        audit.verify(() -> LogAction.addLog(
                loggedInInfo, LogConst.IMPORT, LogConst.CON_OLIS, "811", "1001", "INGESTED"));
        audit.verify(() -> LogAction.addLog(loggedInInfo, LogConst.REFUSED, LogConst.CON_OLIS, null, "1001",
                "import: chart or health card changed"));
    }

    @Test
    void shouldLeavePatientMatchingToIngestion_whenImportingWithoutAnOpenChart() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("w"), isNull())).thenReturn(true);
        when(ingestion.ingestNormalizedReport(any(), isNull(), eq("999998"), eq("999998")))
                .thenReturn(ingestedInto(1001));
        var report = reportOf("FAKE-OWN", "9999999901", "FAKE-TREMBLAY", "19840514", "F");
        request.setMethod("POST");
        request.setParameter("resultHandle", OlisSearchSessionStore.storeResult(request.getSession(), "999998",
                null, OlisTransactionLog.Transport.FHIR_R4, List.of(report), false, false, Instant.now()));

        response = importing(ingestion, mock(OlisConsentOverrideCoordinator.class)).send("/olis/import", request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("\"matchedDemographicNo\":1001");
    }

    @Test
    void shouldRecordTheReportsAlreadyStored_whenALaterReportFails() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("w"), eq("1001"))).thenReturn(true);
        when(demographicDao.getDemographicById(1001)).thenReturn(chart("FAKE-TREMBLAY", "9999999901"));
        var report = reportOf("FAKE-OWN", "9999999901", "FAKE-TREMBLAY", "19840514", "F");
        String handle = storeSearchResult(report, report);
        when(ingestion.importIntoChart(any(), anyInt(), anyInt(), any()))
                .thenReturn(ingestedInto(1001)).thenThrow(new IllegalStateException("FAKE database failure"));
        request.setMethod("POST");
        request.setParameter("demographicNo", "1001");
        request.setParameter("resultHandle", handle);

        response = importing(ingestion, mock(OlisConsentOverrideCoordinator.class)).send("/olis/import", request);

        assertThat(response.getStatus()).isEqualTo(500);

        audit.verify(() -> LogAction.addLog(
                loggedInInfo, LogConst.IMPORT, LogConst.CON_OLIS, "811", "1001", "INGESTED"));
    }

    /** Only what names the chart's own patient is filed there, also when the same search found somebody else. */
    @ParameterizedTest
    @CsvSource({"9999999982, 19840514, F", "9999999901, 19840515, F", "9999999901, 1985, F", "9999999901, 19840514, M"})
    void shouldLeaveOutAReport_whenItNamesAnotherPatient(String hin, String born, String sex) throws Exception {
        thePatientHasTheChart("FAKE-TREMBLAY", "9999999901");
        String handle = storeSearchResult(
                reportOf("FAKE-OWN", "9999999901", "FAKE-TREMBLAY", "19840514", "F"),
                reportOf("FAKE-OTHER", hin, "FAKE-TREMBLAY", born, sex));

        JsonNode reply = importResults(handle, null);

        verify(ingestion).importIntoChart(
                argThat(report -> "FAKE-OWN".equals(report.placerGroupNumber())), eq(1001), eq(1001), eq("999998"));
        verifyNoMoreInteractions(ingestion);
        assertThat(reply.path("ok").asBoolean()).isTrue();
        assertThat(reply.path("imported")).hasSize(1);
        assertThat(reply.path("otherPatients").asInt()).isEqualTo(1);
        audit.verify(() -> LogAction.addLog(loggedInInfo, LogConst.REFUSED, LogConst.CON_OLIS, null, "1001",
                "import: 1 of 2 reports name another patient"));
    }

    @Test
    void shouldRefuseTheImport_whenEveryReportNamesAnotherPatient() throws Exception {
        thePatientHasTheChart("FAKE-TREMBLAY", "9999999901");

        JsonNode reply = importResults(
                storeSearchResult(reportOf("FAKE-OTHER", "9999999982", "FAKE-TREMBLAY", "19840514", "F")), "true");

        verifyNoInteractions(ingestion);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(reply.path("errorCode").asText()).isEqualTo("OTHER_PATIENT");
        assertThat(reply.path("message").asText()).isEqualTo(LocaleUtils.getMessage(request, "olis.search.import.otherPatient"));
    }

    @Test
    void shouldRefuseConfirmedImport_whenOnlyAnEarlierChartNamesTheConflictingIssuer() throws Exception {
        thePatientHasTheChart("FAKE-DOE", "9999999901");
        demographicDao.getDemographicById(1001).setHcType("OT");
        mergePreviousBcCard();
        String handle = storeSearchResult(reportOf("FAKE-OWN", "9999999901", "FAKE-DOE", "19840514", "F"));

        JsonNode reply = importResults(handle, "true");

        verifyNoInteractions(ingestion);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(reply.path("errorCode").asText()).isEqualTo("OTHER_PATIENT");
    }

    @Test
    void shouldRefuseEvenAConfirmedImport_whenTheSameNumberIsFromAnotherProvince() throws Exception {
        thePatientHasTheChart("FAKE-TREMBLAY", "9999999901");
        demographicDao.getDemographicById(1001).setHcType("ON");
        String message = er7("FAKE-OTHER", "9999999901", "FAKE-TREMBLAY", "19840514", "F");
        var report = new OlisHl7v251ResponseParser().parseSingleReport(message.replace("JHN^^^^ON", "JHN^^^^BC"));
        assertThat(report.patient().hinProvince()).isEqualTo("BC");

        JsonNode reply = importResults(storeSearchResult(report), "true");

        verifyNoInteractions(ingestion);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(reply.path("errorCode").asText()).isEqualTo("OTHER_PATIENT");
    }

    /** A last name changes, and a chart without a health number cannot confirm the report's one. */
    @ParameterizedTest
    @CsvSource({
            "FAKE-TREMBLAY, '', FAKE-TREMBLAY, 19840514, F, health number, HEALTH_NUMBER",
            "FAKE-MARRIED, 9999999901, FAKE-TREMBLAY, 19840514, F, last name, LAST_NAME",
            "FAKE-MARRIED, 9999999901, FAKE-TREMBLAY, 1984, U, 'sex, birth date, last name', 'SEX, BIRTH_DATE, LAST_NAME'"})
    void shouldAskBeforeItImports_whenTheChartCannotConfirmThePatient(String chartName, String chartHin,
            String reportedName, String born, String sex, String named, String recorded) throws Exception {
        thePatientHasTheChart(chartName, chartHin);
        String handle = storeSearchResult(reportOf("FAKE-OWN", "9999999901", reportedName, born, sex));

        JsonNode question = importResults(handle, null);

        verifyNoInteractions(ingestion);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(question.path("errorCode").asText()).isEqualTo("PATIENT_NOT_CONFIRMED");
        assertThat(question.path("message").asText()).contains("(" + named + ")");

        JsonNode reply = importResults(handle, "true");

        assertThat(reply.path("ok").asBoolean()).isTrue();
        assertThat(reply.path("imported")).hasSize(1);
        audit.verify(() -> LogAction.addLog(loggedInInfo, LogConst.IMPORT, LogConst.CON_OLIS, "811", "1001",
                "INGESTED, patient confirmed by the user: " + recorded));
    }

    /** What the browser sends can name any patient and any laboratory: only a kept search result is imported. */
    @Test
    void shouldNotImportAPostedReport_withoutASearchResult() throws Exception {
        thePatientHasTheChart("FAKE-TREMBLAY", "9999999901");
        request.setParameter("format", "HL7");
        request.setParameter("payload", er7("FAKE-OWN", "9999999901", "FAKE-TREMBLAY", "19840514", "F"));

        JsonNode reply = importResults(null, null);

        verifyNoInteractions(ingestion);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(reply.path("errorCode").asText()).isEqualTo("INVALID_RESULT_HANDLE");
    }

    /** The results of an import go into the chart that remains after a merge. */
    @Test
    void shouldRefuseImport_whenTheRemainingChartHasAnotherIssuer() throws Exception {
        thePatientHasTheChart("FAKE-TREMBLAY", "9999999901");
        demographicDao.getDemographicById(1001).setHcType("ON");
        String handle = storeSearchResult(reportOf("FAKE-OWN", "9999999901", "FAKE-TREMBLAY", "19840514", "F"));
        var link = new DemographicMerged();
        link.setDemographicNo(1001);
        link.setMergedTo(1002);
        when(mergedDao.findCurrentByDemographicNo(1001)).thenReturn(List.of(link));
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("w"), eq("1002"))).thenReturn(true);
        Demographic remaining = chart("FAKE-TREMBLAY", "9999999901");
        remaining.setDemographicNo(1002);
        remaining.setHcType("BC");
        when(demographicDao.getDemographicById(1002)).thenReturn(remaining);

        JsonNode reply = importResults(handle, "true");

        verifyNoInteractions(ingestion);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(reply.path("errorCode").asText()).isEqualTo("OTHER_PATIENT");
    }

    @Test
    void shouldNeedAccessToTheRemainingChart_whenTheOpenOneWasMergedIntoIt() throws Exception {
        thePatientHasTheChart("FAKE-TREMBLAY", "9999999901");
        String handle = storeSearchResult(reportOf("FAKE-OWN", "9999999901", "FAKE-TREMBLAY", "19840514", "F"));
        var link = new DemographicMerged();
        link.setDemographicNo(1001);
        link.setMergedTo(1002);
        when(mergedDao.findCurrentByDemographicNo(1001)).thenReturn(List.of(link));

        assertThat(sendImport(handle, null).refusal()).isEqualTo("missing required sec object (_lab)");
        verifyNoInteractions(ingestion);

        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("w"), eq("1002"))).thenReturn(true);
        assertThat(importResults(handle, null).path("errorCode").asText()).isEqualTo("CHART_NOT_FOUND");
        verifyNoInteractions(ingestion);
        Demographic remaining = chart("FAKE-TREMBLAY", "9999999901");
        remaining.setDemographicNo(1002);
        remaining.setHcType("ON");
        when(demographicDao.getDemographicById(1002)).thenReturn(remaining);
        when(ingestion.importIntoChart(any(), eq(1001), eq(1002), eq("999998"))).thenReturn(ingestedInto(1002));
        // The page names it, because the open chart does not list the results.
        assertThat(importResults(handle, null).path("mergedInto").asInt()).isEqualTo(1002);
        when(mergedDao.findCurrentByDemographicNo(1001)).thenReturn(List.of());
        assertThat(importResults(handle, null).path("mergedInto").asInt()).isZero();
    }

    private void thePatientHasTheChart(String chartName, String chartHin) {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("w"), eq("1001"))).thenReturn(true);
        when(demographicDao.getDemographicById(1001)).thenReturn(chart(chartName, chartHin));
        when(ingestion.importIntoChart(any(), eq(1001), eq(1001), eq("999998"))).thenReturn(ingestedInto(1001));
    }

    private JsonNode importResults(String handle, String confirmed) throws Exception {
        sendImport(handle, confirmed);
        return new ObjectMapper().readTree(response.getContentAsString());
    }

    private IntegrationPages sendImport(String handle, String confirmed) throws Exception {
        request.setMethod("POST");
        request.setParameter("demographicNo", "1001");
        if (handle != null) {
            request.setParameter("resultHandle", handle);
        }
        if (confirmed != null) {
            request.setParameter("patientConfirmed", confirmed);
        }
        IntegrationPages imports = importing(ingestion, mock(OlisConsentOverrideCoordinator.class));
        response = imports.send("/olis/import", request);
        return imports;
    }

    private static Demographic chart(String lastName, String hin) {
        Demographic chart = new Demographic();
        chart.setDemographicNo(1001);
        chart.setLastName(lastName);
        chart.setHin(hin);
        chart.setSex("F");
        chart.setYearOfBirth("1984");
        chart.setMonthOfBirth("05");
        chart.setDateOfBirth("14");
        return chart;
    }

    private static String er7(String placerGroup, String hin, String lastName, String born, String sex) {
        return String.join("\r",
                "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|FAKE-CLINIC|20261220100000-0500||ORU^R01|FAKE-IMP|P|2.5.1",
                "PID|1||" + hin + "^^^^JHN^^^^ON||" + lastName + "^FAKE-FIRST||" + born + "|" + sex,
                "ORC|RE|FAKE-P1|FAKE-F1|" + placerGroup,
                "OBR|1|FAKE-P1|FAKE-F1|TR10001-1^Glucose^HL79901|||20261220080000-0500||||||||||||||||||F",
                "OBX|1|NM|14749-6^Glucose^LN|1|5.4|mmol/L|3.6 - 6.0|N|||F");
    }

    private static OlisNormalizedReport reportOf(
            String placerGroup, String hin, String lastName, String born, String sex) {
        return new OlisHl7v251ResponseParser().parseSingleReport(er7(placerGroup, hin, lastName, born, sex));
    }

    private String storeSearchResult(OlisNormalizedReport... reports) {
        return OlisSearchSessionStore.storeResult(request.getSession(), "999998", 1001,
                OlisTransactionLog.Transport.FHIR_R4, List.of(reports), false, false, Instant.now());
    }

    private OlisPatientResolver patientResolver() {
        return new OlisPatientResolver(mock(LabRoutingLookupDao.class), demographicDao, new DemographicMergeResolver(mergedDao));
    }

    private IntegrationPages importing(OlisInboxIngestionService inbox, OlisConsentOverrideCoordinator coordinator) {
        return reports(inbox, coordinator, mock(Hl7TextMessageDao.class), mock(PatientLabRoutingDao.class));
    }

    /** The consent step with these of its collaborators. */
    private IntegrationPages consent(Object... collaborators) {
        return IntegrationPages.of(OlisConsentController.class, securityInfoManager,
                ArrayUtils.addAll(collaborators, configDao, FIXED_CLOCK));
    }

    private static OlisIngestionResult ingestedInto(int demographicNo) {
        return new OlisIngestionResult(OlisIngestionResult.Status.INGESTED, 811, "FAKE-FP-811", demographicNo,
                List.of("999998"), List.of(), false, 1, LabAttachmentReference.stored("HL7", 811));
    }

    /** Keeps the FAKE chemistry report as the result of a FHIR search for the chart. */
    private String storeFhirSearchResult(int demographicNo) throws Exception {
        String bundle = Files.readString(Path.of("src/test/resources/olis/conformance/fhir-chemistry-final.json"));
        return OlisSearchSessionStore.storeResult(request.getSession(), "999998", demographicNo,
                OlisTransactionLog.Transport.FHIR_R4, new OlisFhirBundleParser().parseJson(bundle, false).reports(),
                false, false, Instant.now());
    }

    /** The page says that print always takes every result, and one report can still be asked for. */
    @ParameterizedTest
    @CsvSource(value = {"NULL, 0 1 2", "0, 0", "2, 2"}, nullValues = "NULL")
    void shouldPrintEveryReportOfTheSearch_unlessOneIsAskedFor(String reportIndex, String printed) throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), eq("1001"))).thenReturn(true);
        List<OlisNormalizedReport> found = new ArrayList<>();
        for (String name : List.of("fhir-chemistry-final", "fhir-microbiology-tree", "fhir-version-chain-cancelled")) {
            found.addAll(new OlisFhirBundleParser().parseJson(Files.readString(
                    Path.of("src/test/resources/olis/conformance/" + name + ".json")), false).reports());
        }
        List<String> numbers = found.stream().map(OlisNormalizedReport::placerGroupNumber).toList();
        assertThat(numbers).hasSize(3).doesNotHaveDuplicates().allMatch(number -> number.startsWith("FAKE-"));
        request.setMethod("POST");
        request.setParameter("demographicNo", "1001");
        request.setParameter("resultHandle", OlisSearchSessionStore.storeResult(request.getSession(), "999998", 1001,
                OlisTransactionLog.Transport.FHIR_R4, found, false, false, FIXED_CLOCK.instant()));
        if (reportIndex != null) {
            request.setParameter("reportIndex", reportIndex);
        }

        response = printing().send("/olis/pdf", request);

        assertThat(response.getStatus()).isEqualTo(200);
        List<String> printedNumbers = Arrays.stream(printed.split(" ")).map(Integer::valueOf).map(numbers::get).toList();
        try (PdfReader reader = new PdfReader(response.getContentAsByteArray())) {
            assertThat(reader.getNumberOfPages()).isEqualTo(printedNumbers.size());
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                assertThat(new PdfTextExtractor(reader).getTextFromPage(page))
                        .contains(printedNumbers.get(page - 1)).doesNotContain("INCOMPLETE");
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"1, 404", "-1, 400", "FAKE, 400"})
    void shouldRefuseThePrint_whenTheAskedReportDoesNotExist(String reportIndex, int status) throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), eq("1001"))).thenReturn(true);
        request.setMethod("POST");
        request.setParameter("demographicNo", "1001");
        request.setParameter("resultHandle", storeFhirSearchResult(1001));
        request.setParameter("reportIndex", reportIndex);

        response = printing().send("/olis/pdf", request);

        assertThat(response.getStatus()).isEqualTo(status);
    }

    private IntegrationPages printing() {
        return printing(mock(Hl7TextMessageDao.class), mock(PatientLabRoutingDao.class),
                mock(OlisConsentOverrideCoordinator.class));
    }

    private IntegrationPages printing(Hl7TextMessageDao messages, PatientLabRoutingDao routings,
            OlisConsentOverrideCoordinator coordinator) {
        return reports(ingestion, coordinator, messages, routings);
    }

    private IntegrationPages reports(OlisInboxIngestionService inbox, OlisConsentOverrideCoordinator coordinator,
            Hl7TextMessageDao messages, PatientLabRoutingDao routings) {
        return IntegrationPages.of(OlisReportController.class, securityInfoManager, configDao, demographicDao, inbox,
                coordinator, patientResolver(), messages, routings, new OlisLabPdfComposer(), FIXED_CLOCK);
    }

    @Test
    void shouldRejectCrossPatientLabNoIdorAndEnforceOwnerPrivilege_whenPrintingStoredLab() throws Exception {
        PatientLabRouting ownerRoute = new PatientLabRouting();
        ownerRoute.setDemographicNo(1002);
        PatientLabRoutingDao routingDao = mock(PatientLabRoutingDao.class);
        when(routingDao.findByLabNoAndLabType(701, PatientLabRoutingDao.HL7)).thenReturn(List.of(ownerRoute));

        Hl7TextMessageDao msgDao = mock(Hl7TextMessageDao.class);

        // Case 1: Caller passes mismatched demographicNo=1001 for lab owned by 1002 -> 403 Forbidden
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), eq("1001"))).thenReturn(true);
        request.setMethod("GET");
        request.setParameter("labNo", "701");
        request.setParameter("demographicNo", "1001");

        IntegrationPages printing = printing(msgDao, routingDao, mock(OlisConsentOverrideCoordinator.class));

        response = printing.send("/olis/pdf", request);
        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(msgDao);
        // The entry belongs to the patient whose lab it is, or a review of that chart would not show it.
        audit.verify(() -> LogAction.addLog(loggedInInfo, LogConst.REFUSED, LogConst.CON_OLIS, "701", "1002", "print"));

        // Case 2: Caller omits demographicNo, has general _lab r, but lacks _lab r on owner 1002 -> refused
        request = new MockHttpServletRequest("GET", "/carlos/olis/pdf");
        request.getSession(true).setAttribute(loggedInInfo.LOGGED_IN_INFO_KEY, loggedInInfo);
        request.setParameter("labNo", "701");
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), eq("1002"))).thenReturn(false);

        printing.send("/olis/pdf", request);
        assertThat(printing.refusal()).isEqualTo("missing required sec object (_lab)");
    }

    @Test
    void shouldRejectCrossPatientHinSubstitution_whenExecutingPatientQuery() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), eq("1001"))).thenReturn(true);

        Demographic demo = new Demographic();
        demo.setDemographicNo(1001);
        demo.setHin("9999999901");
        demo.setYearOfBirth("1984");
        demo.setMonthOfBirth("05");
        demo.setDateOfBirth("14");
        when(demographicDao.getDemographicById(1001)).thenReturn(demo);

        OlisQueryGateway gateway = mock(OlisQueryGateway.class);
        request.setMethod("POST");
        request.setParameter("demographicNo", "1001");
        request.setParameter("hin", "8888888888");
        request.setParameter("transport", "FHIR_R4");

        response = query(featureAvailability, gateway).send("/olis/query", request);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("VALIDATION_ERROR");
        verifyNoInteractions(gateway);
    }

    /** OLIS files these patients under their other number, so its "nothing found" would say nothing about them. */
    @ParameterizedTest
    @ValueSource(strings = {"BC", "NS", " bc ", "NF", "US-NY"})
    void shouldNotAskOlis_whenCardIsFromAnotherProvince(String cardType) throws Exception {
        OlisQueryGateway gateway = searchTheChartWithCardType(cardType);

        verifyNoInteractions(gateway);
        assertThat(response.getStatus()).isEqualTo(400);
        JsonNode reply = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(reply.path("errorCode").asText()).isEqualTo("VALIDATION_ERROR");
        assertThat(reply.path("message").asText())
                .isEqualTo(LocaleUtils.getMessage(request, "olis.search.notOntarioCard"))
                .contains("OLIS").doesNotContain("9999999901");
    }

    /** Old charts hold Ontario numbers without a card type, or with "Other". */
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  ", "OT", "ON", "on", "CA-ON", "FAKE"})
    void shouldStillAskOlis_whenCardTypeNamesNoOtherProvince(String cardType) throws Exception {
        OlisQueryGateway gateway = searchTheChartWithCardType(cardType);

        verify(gateway).executeFhirPatientQuery(any(), any(),
                argThat(asked -> "9999999901".equals(asked.getPatientIdentifierValue())), isNull());
        assertThat(response.getStatus()).isEqualTo(200);
    }

    private OlisQueryGateway searchTheChartWithCardType(String cardType) throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), eq("1001"))).thenReturn(true);
        Demographic patient = fakePatient();
        patient.setHcType(cardType);
        when(demographicDao.getDemographicById(1001)).thenReturn(patient);
        OlisQueryGateway gateway = mock(OlisQueryGateway.class);
        when(gateway.executeFhirPatientQuery(any(), any(), any(), isNull())).thenReturn(emptyAnswer());
        request.setMethod("POST");
        request.setParameter("demographicNo", "1001");
        request.setParameter("startDate", "2026-01-01");

        response = query(asReleased(), gateway).send("/olis/query", request);
        return gateway;
    }

    /** The transaction log names the chart only, so OLIS may only be asked about the person of that chart. */
    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            "no such chart, null,       olis.search.noChart",
            "chart,         null,       olis.search.noHealthNumber",
            "chart,         '  ',       olis.search.noHealthNumber"})
    void shouldNotAskOlisForATypedHealthNumber_whenTheChartHasNone(String chart, String hin, String message)
            throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), eq("1001"))).thenReturn(true);
        if ("chart".equals(chart)) {
            Demographic patient = fakePatient();
            patient.setHin(hin);
            when(demographicDao.getDemographicById(1001)).thenReturn(patient);
        }
        OlisQueryGateway gateway = mock(OlisQueryGateway.class);
        when(gateway.executeFhirPatientQuery(any(), any(), any(), isNull())).thenReturn(emptyAnswer());
        request.setMethod("POST");
        request.setParameter("demographicNo", "1001");
        request.setParameter("hin", "8888888888");
        request.setParameter("birthDate", "1970-01-02");
        request.setParameter("startDate", "2026-01-01");

        response = query(asReleased(), gateway).send("/olis/query", request);

        verifyNoInteractions(gateway);
        assertThat(response.getStatus()).isEqualTo(400);
        JsonNode reply = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(reply.path("ok").asBoolean(true)).isFalse();
        assertThat(reply.path("message").asText()).isEqualTo(LocaleUtils.getMessage(request, message))
                .contains("OLIS").doesNotContain("8888888888");
    }

    @Test
    void shouldStoreTheUploadedCodeList_underItsTypeAndVersion() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_admin.olis"), eq("w"), isNull())).thenReturn(true);
        String list = "Code\tName\tCategory\nTR10101-1\tFAKE CBC\tHematology\n";
        OlisNomenclatureLoaderService nomenclatureService = mock(OlisNomenclatureLoaderService.class);
        when(nomenclatureService.importRequestNomenclature(any(), any(), any())).thenReturn(
                new OlisNomenclatureImportResult("REQUEST", "FAKE-v2026", "FAKE-SHA", 3523, 3520, 3));

        response = upload(list, nomenclatureService);

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getHeader("Location"))
                .isEqualTo("/carlos/admin/olis/settings?outcome=NOMENCLATURE_UPLOADED&loaded=3520&skipped=3");
        verify(nomenclatureService).importRequestNomenclature(
                loggedInInfo, list.getBytes(StandardCharsets.UTF_8), "FAKE-v2026");
    }

    @Test
    void shouldSayThatNothingWasImported_whenTheUploadIsEmpty() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_admin.olis"), eq("w"), isNull())).thenReturn(true);
        OlisNomenclatureLoaderService nomenclatureService = mock(OlisNomenclatureLoaderService.class);

        response = upload("", nomenclatureService);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/common/uploadRejected.jsp");
        verifyNoInteractions(nomenclatureService);
    }

    @Test
    void shouldNotTakeACodeList_thatIsSentAsText() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_admin.olis"), eq("w"), isNull())).thenReturn(true);
        OlisNomenclatureLoaderService nomenclatureService = mock(OlisNomenclatureLoaderService.class);
        request.setMethod("POST");
        request.setParameter("tableType", "REQUEST");
        request.setParameter("nomenclatureContent", "Code\tName\tCategory\nTR10101-1\tFAKE CBC\tHematology\n");

        response = IntegrationPages.of(OlisSettingsController.class, securityInfoManager, nomenclatureService)
                .send("/admin/olis/nomenclature/upload", request);

        assertThat(response.getHeader("Location")).isEqualTo("/carlos/admin/olis/settings?outcome=NOMENCLATURE_ERROR");
        verifyNoInteractions(nomenclatureService);
    }

    /** Sends the form of the page with a file of this content. */
    private MockHttpServletResponse upload(String list, OlisNomenclatureLoaderService nomenclatureService)
            throws Exception {
        request.setMethod("POST");
        request.setContentType("multipart/form-data; boundary=FAKE");
        request.setContent(String.join("\r\n",
                "--FAKE", "Content-Disposition: form-data; name=\"tableType\"", "", "REQUEST",
                "--FAKE", "Content-Disposition: form-data; name=\"nomenclatureVersion\"", "", "FAKE-v2026",
                "--FAKE", "Content-Disposition: form-data; name=\"nomenclatureFile\"; filename=\"FAKE.tsv\"",
                "Content-Type: text/plain", "", list,
                "--FAKE--", "").getBytes(StandardCharsets.UTF_8));
        return IntegrationPages.of(OlisSettingsController.class, securityInfoManager, nomenclatureService)
                .send("/admin/olis/nomenclature/upload", request);
    }

    @ParameterizedTest
    @ValueSource(classes = {OlisValidationException.class, IllegalStateException.class})
    void shouldSayThatTheCodeListWasNotImported_whenTheLoaderRefusesOrFails(
            Class<? extends RuntimeException> failure) throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_admin.olis"), any(), isNull())).thenReturn(true);
        OlisNomenclatureLoaderService nomenclatureService = mock(OlisNomenclatureLoaderService.class);
        when(nomenclatureService.importRequestNomenclature(any(), any(), any()))
                .thenThrow(failure.getConstructor(String.class).newInstance("FAKE unusable file"));

        response = upload("FAKE prose", nomenclatureService);

        MockHttpServletRequest settings = new MockHttpServletRequest("GET", "/carlos/admin/olis/settings");
        settings.setSession(request.getSession());
        settings.setParameter("outcome", response.getHeader("Location").split("outcome=")[1]);
        settings(featureAvailability, mock(OlisCredentialVaultService.class), mock(OlisProviderPollStateDao.class),
                mock(OlisPollRunDao.class), mock(OlisAlertEventDao.class), mock(OlisNomenclatureLoaderService.class),
                mock(ProviderDao.class)).send("/admin/olis/settings", settings);

        // INVALID is the outcome of the settings form: the page would say that the settings were not saved.
        assertThat(settings.getAttribute("olisOutcome")).isEqualTo("NOMENCLATURE_ERROR");
    }

    @Test
    void shouldCompleteCmsPcoiContextAndCallPatientClose_acrossConsentContextAndViewletOutcome() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), eq("1001"))).thenReturn(true);

        Demographic demo = new Demographic();
        demo.setDemographicNo(1001);
        demo.setLastName("FAKE-CONSENT");
        demo.setFirstName("FAKE-PT");
        demo.setHcType("ON");
        demo.setHin("9999999901");
        demo.setSex("F");
        demo.setYearOfBirth("1984");
        demo.setMonthOfBirth("05");
        demo.setDateOfBirth("14");
        when(demographicDao.getDemographicById(1001)).thenReturn(demo);

        OneIdRegistrationProfile profile = new OneIdRegistrationProfile();
        profile.setGatewayClientId("FAKE-GW-CLIENT");
        OneIdGrantEnforcementService.VerifiedGatewayGrant verified =
                new OneIdGrantEnforcementService.VerifiedGatewayGrant(
                        new OneIdProfileConfig(), profile, new OneIdBrowserGrant());
        OneIdGrantEnforcementService grantService = mock(OneIdGrantEnforcementService.class);
        when(grantService.resolveGatewayGrant(any())).thenReturn(
                new OneIdGrantEnforcementService.GatewayGrantDecision(verified, null));

        OneIdLaunchContext launchContext = new OneIdLaunchContext(
                10L, "FAKE-UPI-1", "FAKE CLINIC", OneIdLaunchParameters.EMPTY,
                FIXED_CLOCK.instant().plusSeconds(600), FIXED_CLOCK.instant().plusSeconds(600));
        OneIdLaunchContextResolver launchResolver = mock(OneIdLaunchContextResolver.class);
        when(launchResolver.resolve(verified)).thenReturn(Optional.of(launchContext));

        CmsEndpoint endpoint = CmsEndpoint.of("https://cms.example.invalid", "/cms");
        CmsEndpointResolver endpointResolver = mock(CmsEndpointResolver.class);
        when(endpointResolver.resolve(eq("hub.url"), any())).thenReturn(endpoint);

        CmsUserContext userContext = new CmsUserContext(
                "999998", "FAKE-UPI-1", "FAKE CLINIC", List.of("FAKE-DR"), "FAKE-DOC",
                CmsRealIdentity.without(CmsRealIdentity.Kind.NOT_REGULATED), null, CmsUserContext.ENGLISH);
        CmsUserContextLoader userContextLoader = mock(CmsUserContextLoader.class);
        when(userContextLoader.load(eq("999998"), eq(launchContext), any())).thenReturn(userContext);

        PcoiViewletLaunch viewletLaunch = PcoiViewletLaunch.of(
                "https://pcoi.example.invalid",
                "/viewlet",
                "https://pcoi.example.invalid/viewlet?launch=FAKE-TOPIC-99");
        OlisConsentOverrideCoordinator coordinator = mock(OlisConsentOverrideCoordinator.class);
        OlisConsentOverrideLog decision = new OlisConsentOverrideLog();
        when(coordinator.recordPcoiDecision("999998", 1001, PcoiConsentCodes.BlockType.PATIENT_920,
                PcoiConsentCodes.ConsentBasis.SDM_EXPRESS, "FAKE clinical review", 55L)).thenReturn(decision);
        when(coordinator.initiateFhirPcoiOverride(any(), any(), any(), same(decision), any(), any()))
                .thenReturn(new OlisConsentOverrideCoordinator.PcoiSessionLaunchResult(
                        true, "FAKE-TOPIC-99", "FAKE-TOPIC-HASH", viewletLaunch,
                        List.of("https://pcoi.example.invalid"), null));

        request.setMethod("POST");
        request.setParameter("demographicNo", "1001");
        request.setParameter("blockType", "920");
        request.setParameter("consentBasis", "SDM_EXPRESS");
        request.setParameter("reason", "FAKE clinical review");
        request.setParameter("transactionLogId", "55");

        response = consent(demographicDao, grantService, launchResolver, endpointResolver, userContextLoader, coordinator)
                .send("/olis/consentContext", request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString())
                .contains("\"viewletUrl\":\"https://pcoi.example.invalid/viewlet?launch=FAKE-TOPIC-99\"")
                .contains("\"viewletOrigin\":\"https://pcoi.example.invalid\"");

        // Now complete the PCOI viewlet session on the same HttpSession -> must forward scope, topic, and patientContext
        when(coordinator.completeFhirPcoiSession(
                any(CmsCallScope.class), eq("FAKE-TOPIC-99"), any(CmsPatientContext.class),
                eq(1001), eq(DhdrConsentCodes.Ending.MESSAGE), any(), any(), any(), eq(0)))
                .thenReturn(DhdrConsentCodes.FinalOutcome.OVERRIDE_REPORTED);

        MockHttpServletRequest outcomeReq = new MockHttpServletRequest("POST", "/carlos/olis/viewletOutcome");
        outcomeReq.setSession(request.getSession(false));
        outcomeReq.setParameter("demographicNo", "1001");
        outcomeReq.setParameter("ending", "MESSAGE");
        outcomeReq.setParameter("success", "OVERRIDE_APPLIED");

        MockHttpServletResponse outcomeResp = consent(coordinator, mock(OlisAuditLogService.class))
                .send("/olis/viewletOutcome", outcomeReq);

        assertThat(outcomeResp.getStatus()).isEqualTo(200);
        assertThat(outcomeResp.getContentAsString()).contains("\"overrideGranted\":true");

        ArgumentCaptor<CmsCallScope> scopeCaptor = ArgumentCaptor.forClass(CmsCallScope.class);
        ArgumentCaptor<CmsPatientContext> patientCaptor = ArgumentCaptor.forClass(CmsPatientContext.class);
        verify(coordinator).completeFhirPcoiSession(
                scopeCaptor.capture(), eq("FAKE-TOPIC-99"), patientCaptor.capture(),
                eq(1001), eq(DhdrConsentCodes.Ending.MESSAGE), any(), any(), any(), eq(0));
        assertThat(scopeCaptor.getValue()).isNotNull();
        assertThat(scopeCaptor.getValue().endpoint()).isEqualTo(endpoint);
        assertThat(patientCaptor.getValue()).isNotNull();
        verify(coordinator).recordPcoiViewletOutcome(
                eq("999998"),
                eq(1001),
                eq(PcoiConsentCodes.BlockType.PATIENT_920),
                eq(PcoiConsentCodes.ConsentBasis.SDM_EXPRESS),
                eq("FAKE clinical review"),
                eq(DhdrConsentCodes.FinalOutcome.OVERRIDE_REPORTED),
                eq("FAKE-TOPIC-HASH"),
                eq(55L));
    }

    @Test
    void shouldClassifyBlockCode920AsPatient920_whenRecordingConsentDecision() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), eq("1001"))).thenReturn(true);

        OlisConsentOverrideCoordinator coordinator = mock(OlisConsentOverrideCoordinator.class);
        OlisConsentOverrideLog saved = new OlisConsentOverrideLog();
        saved.setId(303L);
        when(coordinator.recordConsentDecision(
                eq("999998"),
                eq(1001),
                eq(OlisTransactionLog.Transport.FHIR_R4),
                eq(PcoiConsentCodes.BlockType.PATIENT_920),
                eq(PcoiConsentCodes.Decision.REFUSE),
                eq(PcoiConsentCodes.ConsentBasis.SDM_EXPRESS),
                eq("FAKE SDM consent"),
                eq(77L)))
                .thenReturn(saved);

        request.setMethod("POST");
        request.setParameter("demographicNo", "1001");
        request.setParameter("decision", "REFUSE");
        request.setParameter("blockType", "920");
        request.setParameter("consentBasis", "SDM_EXPRESS");
        request.setParameter("reason", "FAKE SDM consent");
        request.setParameter("transactionLogId", "77");

        IntegrationPages consent = consent(coordinator);
        response = consent.send("/olis/consentDecision", request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString())
                .contains("\"blockType\":\"PATIENT_920\"")
                .contains("\"overrideId\":303");

        // Direct decision=CONTINUE must be rejected fail-closed with HTTP 400
        MockHttpServletRequest bypassReq = new MockHttpServletRequest("POST", "/carlos/olis/consentDecision");
        bypassReq.setSession(request.getSession(false));
        bypassReq.setParameter("demographicNo", "1001");
        bypassReq.setParameter("decision", "CONTINUE");
        bypassReq.setParameter("blockType", "920");

        MockHttpServletResponse bypassResp = consent.send("/olis/consentDecision", bypassReq);

        assertThat(bypassResp.getStatus()).isEqualTo(400);
        assertThat(bypassResp.getContentAsString()).contains("OVERRIDE_DECISION_NOT_ALLOWED");
    }

    @Test
    void shouldDeclarePcoiFramePolicyResolverAsPrimarySingleBean_withoutDuplicateXmlRegistration() throws Exception {
        assertThat(PcoiFramePolicyResolver.class.isAnnotationPresent(Primary.class)).isTrue();

        Constructor<?>[] constructors = OlisSearchController.class.getConstructors();
        assertThat(constructors).hasSize(1);
        boolean foundQualifiedFrameResolver = false;
        for (Parameter param : constructors[0].getParameters()) {
            if (param.getParameterizedType().getTypeName().contains(PcoiFramePolicyResolver.class.getName())) {
                Qualifier qualifier = param.getAnnotation(Qualifier.class);
                assertThat(qualifier).isNotNull();
                assertThat(qualifier.value()).isEqualTo("pcoiFramePolicyResolver");
                foundQualifiedFrameResolver = true;
            }
        }
        assertThat(foundQualifiedFrameResolver).isTrue();

        String olisXml = Files.readString(
                Path.of("src/main/resources/applicationContextOlis.xml"), StandardCharsets.UTF_8);
        assertThat(olisXml).doesNotContain("id=\"pcoiFramePolicyResolver\"");
        assertThat(olisXml).contains("ref=\"pcoiFramePolicyResolver\"");
    }

    @Test
    void shouldSaveTheExactPollTarget_andUseTheConfiguredClock() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.olis", "w", null)).thenReturn(true);
        when(featureAvailability.isHl7TransportOffered()).thenReturn(true);
        var vault = mock(OlisCredentialVaultService.class);
        var targets = mock(OlisProviderPollStateDao.class);
        var providers = mock(ProviderDao.class);
        when(providers.getActiveProviders()).thenReturn(List.of(licensed("999998", "FAKE-1", "CPSO")));
        String scope = OlisProviderPollState.SCOPE_PROVIDER_Z04;
        var existing = new OlisProviderPollState();
        existing.setScopeType(scope);
        existing.setLicenseType("MDL");
        existing.setLicenseNumber("FAKE-1");
        existing.setLastPollTimestamp(FIXED_CLOCK.instant().minusSeconds(3600));
        when(targets.findByTargetKey(scope, "MDL", "FAKE-1")).thenReturn(Optional.of(existing));
        when(targets.lockForUpdate(existing)).thenReturn(existing);
        request.setMethod("POST");
        request.setParameter("enabled", "true");
        request.setParameter("fhirEnabled", "true");
        request.setParameter("pollIntervalMinutes", "20");
        request.setParameter("pollTargetScopeType", scope);
        request.setParameter("pollTargetLicenseType", " MDL ");
        request.setParameter("pollTargetLicenseNumber", " FAKE-1 ");
        request.setParameter("pollTargetProviderNo", " 999998 ");
        request.setParameter("pollTargetEnabled", "true");

        response = settings(featureAvailability, vault, targets, providers).send("/admin/olis/settings/save", request);

        var saved = ArgumentCaptor.forClass(OlisConfigUpdateRequest.class);
        verify(vault).saveConfig(eq(loggedInInfo), saved.capture());
        assertThat(saved.getValue().isEnabled()).isTrue();
        assertThat(saved.getValue().isFhirEnabled()).isTrue();
        assertThat(saved.getValue().isHl7SoapEnabled()).isFalse();
        assertThat(saved.getValue().getPollIntervalMinutes()).isEqualTo(20);
        verify(targets).saveOrUpdate(existing);
        assertThat(existing.getProviderNo()).isEqualTo("999998");
        assertThat(existing.isEnabled()).isTrue();
        assertThat(existing.getLastUpdateDate()).isEqualTo(FIXED_CLOCK.instant());
        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getHeader("Location")).isEqualTo("/carlos/admin/olis/settings?outcome=SAVED");
    }

    @ParameterizedTest
    @ValueSource(strings = {"on", "1", "yes"})
    void shouldLeaveOlisSwitchedOff_whenTheMarkIsNotTheOneOfThePage(String mark) throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.olis", "w", null)).thenReturn(true);
        var vault = mock(OlisCredentialVaultService.class);
        request.setMethod("POST");
        request.setParameter("enabled", mark);
        request.setParameter("fhirEnabled", mark);

        settings(asReleased(), vault, mock(OlisProviderPollStateDao.class), mock(ProviderDao.class))
                .send("/admin/olis/settings/save", request);

        var saved = ArgumentCaptor.forClass(OlisConfigUpdateRequest.class);
        verify(vault).saveConfig(eq(loggedInInfo), saved.capture());
        assertThat(saved.getValue().isEnabled()).isFalse();
        assertThat(saved.getValue().isFhirEnabled()).isFalse();
    }

    @Test
    void shouldLeavePollTargetsUntouched_whenVaultValidationFails() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.olis", "w", null)).thenReturn(true);
        var vault = mock(OlisCredentialVaultService.class);
        var targets = mock(OlisProviderPollStateDao.class);
        when(vault.saveConfig(eq(loggedInInfo), any())).thenThrow(new OlisValidationException("Invalid setting"));
        request.setMethod("POST");
        request.setParameter("pollTargetScopeType", OlisProviderPollState.SCOPE_PROVIDER_Z04);
        request.setParameter("pollTargetLicenseType", "MDL");
        request.setParameter("pollTargetLicenseNumber", "FAKE-2");

        response = settings(asReleased(), vault, targets, mock(ProviderDao.class))
                .send("/admin/olis/settings/save", request);

        verify(vault).saveConfig(eq(loggedInInfo), any());
        verifyNoInteractions(targets);
        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getHeader("Location")).isEqualTo("/carlos/admin/olis/settings?outcome=INVALID");
    }
}
