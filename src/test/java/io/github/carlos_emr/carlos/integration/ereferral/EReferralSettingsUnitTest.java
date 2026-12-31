/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.ereferral;

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.integration.IntegrationPages;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralWorkflowService;
import io.github.carlos_emr.carlos.integration.ereferral.web.EReferralAdministrationController;
import io.github.carlos_emr.carlos.integration.ereferral.web.EReferralWorkflowController;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.retry.EReferralOutboundRetryDeliveryHandler;
import io.github.carlos_emr.carlos.integration.ereferral.retry.EReferralRetryWorkerService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralOutboundTransport;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralPartnerCredentialService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartKeyEnvelopeService;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartClientDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCredentialVaultDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartSigningKeyDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCredentialVaultEntry;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.smart.model.SmartSigningKey;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartOriginValidator;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAdminService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.stream.Stream;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;


/**
 * The Ontario eReferral settings page: the partner credential and the reasons a save is refused.
 *
 * @since 2026-12-24
 */
@Tag("unit")
@DisplayName("eReferral settings")
class EReferralSettingsUnitTest {

    private static final String CREDENTIAL = "FAKE-partner-credential.1234";
    private static final String CREDENTIAL_KEY = "ereferral.partner.bearer";
    private static final List<String> LANGUAGES = List.of("en", "es", "fr", "pl", "pt_BR");

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-24T07:05:00Z"), ZoneOffset.UTC);
    private final AtomicReference<EReferralCredentialVaultEntry> vault = new AtomicReference<>();
    private static final String BASE_URL = "https://clinic.example.test/carlos/fhir/r4";

    private final AtomicReference<EReferralConfig> saved = new AtomicReference<>();
    private final SmartKeyEnvelopeService envelope =
            new SmartKeyEnvelopeService(new SecretKeySpec(new byte[32], "AES"));

    /** Each audit entry of a changed setting: its name and what the entry says. */
    private final List<String> settingChanges = new ArrayList<>();

    private MockedStatic<LogAction> logAction;
    private SecurityInfoManager security;
    private SmartFeatureAvailability availability;
    private EReferralConfigDao configDao;
    private EReferralMessageLogDao messageLogDao;
    private EReferralCredentialVaultDao vaultDao;
    private SmartAuditService auditService;
    private SmartSigningKeyDao signingKeyDao;
    private IntegrationPages pages;

    @AfterEach
    void closeLog() {
        logAction.close();
    }

    @BeforeEach
    void setUp() {
        logAction = mockStatic(LogAction.class);
        logAction.when(() -> LogAction.addLogStrict(
                        any(LoggedInInfo.class), eq("update"), eq("ereferral settings"), any(), isNull(), any()))
                .thenAnswer(call -> settingChanges.add(call.getArgument(3) + ": " + call.getArgument(5)));
        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_admin.ereferral"), any(), isNull())).thenReturn(true);
        availability = mock(SmartFeatureAvailability.class);
        when(availability.isOntarioBillingRegion()).thenReturn(true);
        configDao = mock(EReferralConfigDao.class);
        when(configDao.findSingleton()).thenAnswer(_ -> Optional.ofNullable(saved.get()));
        when(configDao.findSingletonForUpdate()).thenAnswer(_ -> Optional.ofNullable(saved.get()));
        doAnswer(call -> {
            saved.set(call.getArgument(0));
            return null;
        }).when(configDao).saveOrUpdate(any());
        messageLogDao = mock(EReferralMessageLogDao.class);
        vaultDao = mock(EReferralCredentialVaultDao.class);
        when(vaultDao.findByCredentialKey(CREDENTIAL_KEY)).thenAnswer(_ -> Optional.ofNullable(vault.get()));
        doAnswer(call -> {
            vault.set(call.getArgument(0));
            return null;
        }).when(vaultDao).persist(any());
        auditService = mock(SmartAuditService.class);
        signingKeyDao = mock(SmartSigningKeyDao.class);
        doAnswer(call -> {
            when(signingKeyDao.findPrimaryActiveKey()).thenReturn(Optional.of(call.getArgument(0)));
            when(signingKeyDao.findActiveKeys()).thenReturn(List.of(call.<SmartSigningKey>getArgument(0)));
            return null;
        }).when(signingKeyDao).persist(any());
    }

    @Test
    void shouldStoreCredentialEncrypted_whenAdministratorEntersIt() throws Exception {
        save(form -> {
            form.put("directMessagingEnabled", "true");
            form.put("fhirBaseUrl", BASE_URL);
            form.put("partnerCredential", " " + CREDENTIAL + "\n");
        });

        assertThat(pages.response().getStatus()).isEqualTo(302);
        assertThat(pages.response().getHeader("Location")).isEqualTo("/carlos/admin/ereferral/viewSettings?saved=1");
        assertThat(saved.get().isDirectMessagingEnabled()).isTrue();
        EReferralCredentialVaultEntry entry = vault.get();
        assertThat(entry).as("vault entry the outbound delivery reads").isNotNull();
        assertThat(entry.getCredentialKey()).isEqualTo(CREDENTIAL_KEY);
        assertThat(entry.isActive()).isTrue();
        assertThat(entry.getEncryptedValue()).doesNotContain(CREDENTIAL);
        assertThat(envelope.decrypt(entry.getEncryptedValue())).isEqualTo(CREDENTIAL);
        assertThat(entry.getLastUpdateUser()).isEqualTo("999998");
        assertThat(entry.getRotatedAt()).isEqualTo(clock.instant());
        for (String event : List.of("EREFERRAL_PARTNER_CREDENTIAL_STORED", "EREFERRAL_ADMIN_SETTINGS_SAVED")) {
            verify(auditService).recordInTransaction(
                    eq("999998"), isNull(), eq(event), eq("ADMIN"), isNull(), eq("SUCCESS"), any(), isNull());
        }
    }

    @Test
    void shouldReplaceCredential_whenAnotherOneIsEntered() throws Exception {
        store("FAKE-old");
        EReferralCredentialVaultEntry existing = vault.get();
        existing.setActive(false);

        save(form -> form.put("partnerCredential", CREDENTIAL));

        verify(vaultDao, never()).persist(any());
        verify(vaultDao).merge(existing);
        assertThat(existing.isActive()).isTrue();
        assertThat(envelope.decrypt(existing.getEncryptedValue())).isEqualTo(CREDENTIAL);
    }

    @Test
    void shouldKeepStoredCredential_whenFieldIsLeftEmpty() throws Exception {
        store(CREDENTIAL);
        String sealed = vault.get().getEncryptedValue();

        save(form -> {
            form.put("directMessagingEnabled", "true");
            form.put("fhirBaseUrl", BASE_URL);
            form.put("partnerCredential", "");
        });

        assertThat(pages.response().getStatus()).isEqualTo(302);
        assertThat(saved.get().isDirectMessagingEnabled()).isTrue();
        assertThat(vault.get().getEncryptedValue()).isEqualTo(sealed);
    }

    @Test
    void shouldRefuseDirectMessaging_withoutCredential() throws Exception {
        save(form -> {
            form.put("directMessagingEnabled", "true");
            form.put("fhirBaseUrl", "https://emr.example.test/fhir/r4");
        });

        assertThat(saved.get()).as("nothing is saved").isNull();
        assertRefused("partnerCredential", "ereferral.admin.error.partnerCredentialRequired");
        EReferralConfig shown = (EReferralConfig) pages.attribute("ereferralConfig");
        assertThat(shown.isDirectMessagingEnabled()).isTrue();
        assertThat(shown.getFhirBaseUrl()).isEqualTo("https://emr.example.test/fhir/r4");
    }

    @Test
    void shouldRefuseDirectMessaging_withUnreadableCredential() throws Exception {
        store(CREDENTIAL);
        vault.get().setEncryptedValue("FAKE-not-readable-with-this-key");

        save(form -> {
            form.put("directMessagingEnabled", "true");
            form.put("fhirBaseUrl", BASE_URL);
        });

        assertRefused("partnerCredential", "ereferral.admin.error.partnerCredentialRequired");
        assertThat(saved.get()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAKE two words", "FAKE\r\nX-Injected: 1", "FAKE-\u00e9"})
    void shouldRefuseCredential_withCharactersThatCannotBeSent(String credential) throws Exception {
        save(form -> form.put("partnerCredential", credential));

        assertRefused("partnerCredential", "ereferral.admin.error.partnerCredentialInvalid");
        assertThat(vault.get()).isNull();
        assertThat(saved.get()).isNull();
    }

    @Test
    void shouldSaveNothing_whenCredentialCannotBeEncrypted() throws Exception {
        SmartKeyEnvelopeService broken = mock(SmartKeyEnvelopeService.class);
        when(broken.encrypt(any())).thenThrow(new IllegalStateException("FAKE no key"));

        save(broken, form -> form.put("partnerCredential", CREDENTIAL));

        assertRefused("partnerCredential", "ereferral.admin.error.partnerCredentialNotStored");
        assertThat(vault.get()).isNull();
        assertThat(saved.get()).isNull();
    }

    @Test
    void shouldNeverShowCredential_onSettingsPage() throws Exception {
        view();
        assertThat(pages.page()).isEqualTo("integration/ereferral/adminSettings");
        assertThat(pages.attribute("ereferralCredentialStored")).isEqualTo(false);
        store(CREDENTIAL);
        view();
        assertThat(pages.page()).isEqualTo("integration/ereferral/adminSettings");

        assertThat(pages.attribute("ereferralCredentialStored")).isEqualTo(true);
        for (String name : Collections.list(pages.request().getAttributeNames())) {
            assertThat(String.valueOf(pages.attribute(name))).doesNotContain(CREDENTIAL);
        }
        assertThat(jsp()).containsPattern("<input type=\"password\"[^>]*name=\"partnerCredential\"[^>]*>");
        assertThat(jsp()).doesNotContainPattern("name=\"partnerCredential\"[^>]*value=");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/gateway/pccg/v1", " /fhir/r4/$process-message "})
    void shouldRefuseGatewayPath_whichCarlosCannotReach(String path) throws Exception {
        store(CREDENTIAL);

        save(form -> {
            form.put("directMessagingEnabled", "true");
            form.put("fhirBaseUrl", BASE_URL);
            form.put("pccgEndpointUrl", path);
        });

        assertRefused("pccgEndpointUrl", "ereferral.admin.error.gatewayPath");
        assertThat(saved.get()).isNull();
        assertThat(((EReferralConfig) pages.attribute("ereferralConfig")).getPccgEndpointUrl())
                .isEqualTo(path.trim());
    }

    @ParameterizedTest
    @ValueSource(strings = {"fhirBaseUrl", "pccgEndpointUrl", "otnhubLaunchUrl", "allowedPartnerOrigins"})
    void shouldNameField_withRefusedAddress(String field) throws Exception {
        for (String address : List.of("http://partner.example.test/fhir", "partner.example.test/fhir",
                "https://10.0.0.5/fhir", "https://partner.example.test/a/../b")) {
            save(form -> enterAddress(form, field, address));

            assertRefused(field, "ereferral.admin.error.address");
            assertThat(saved.get()).isNull();
        }
    }

    @Test
    void shouldNameAllFields_whenSeveralAreRefused() throws Exception {
        save(form -> {
            form.put("directMessagingEnabled", "true");
            form.put("fhirBaseUrl", "http://emr.example.test/fhir");
            form.put("pccgEndpointUrl", "/gateway/pccg/v1");
        });

        assertThat(pages.attribute("ereferralSettingsErrors")).isEqualTo(Map.of(
                "fhirBaseUrl", "ereferral.admin.error.address",
                "pccgEndpointUrl", "ereferral.admin.error.gatewayPath",
                "partnerCredential", "ereferral.admin.error.partnerCredentialRequired"));
    }

    @Test
    void shouldNotOfferGatewayPath_inAnyLanguage() throws Exception {
        for (String language : LANGUAGES) {
            assertThat(texts(language).getProperty("ereferral.admin.label.pccgEndpointUrl")).as(language)
                    .contains("HTTPS").doesNotContain("PCCG")
                    .doesNotContainPattern("(?i)gateway|passerelle|puerta de enlace|bramy");
        }
    }

    @ParameterizedTest
    @CsvSource({"/gateway/pccg/v1, 0", "'', 0", "https://partner.example.test/fhir, 1", "HTTPS://partner.example.test/fhir, 1"})
    void shouldQueueNotices_onlyForAddressDeliveryCanReach(String address, int queued) throws Exception {
        EReferralConfig config = new EReferralConfig();
        config.setEnabled(true);
        config.setDirectMessagingEnabled(true);
        config.setPccgEndpointUrl(address);
        saved.set(config);
        when(security.hasPrivilege(any(), eq("_con"), any(), isNull())).thenReturn(true);
        EReferralRequest referral = new EReferralRequest();
        referral.setId(7L);
        referral.setDemographicNo(1001);
        referral.setWorkflowKind(EReferralRequest.WORKFLOW_ECONSULT);
        referral.setStatus("active");
        when(security.hasPrivilege(any(), eq("_con"), any(), eq("1001"))).thenReturn(true);
        when(security.hasPrivilege(any(), eq("_demographic"), any(), eq("1001"))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);
        referral.setFhirServiceRequestId("fake-sr");
        EReferralRequestDao requestDao = mock(EReferralRequestDao.class);
        when(requestDao.findByFhirServiceRequestId("fake-sr")).thenReturn(Optional.of(referral));
        when(requestDao.findByFhirServiceRequestIdForUpdate("fake-sr")).thenReturn(Optional.of(referral));
        when(requestDao.convertToReferralIfActive(any(), any(), any())).thenReturn(1);
        EReferralCommunicationDao communicationDao = mock(EReferralCommunicationDao.class);
        List<EReferralMessageLog> rows = new ArrayList<>();
        doAnswer(call -> rows.add(call.getArgument(0))).when(messageLogDao).persist(any());

        CaseManagementManager programs = mock(CaseManagementManager.class);
        when(programs.isClientInProgramDomain(anyString(), anyString())).thenReturn(true);
        var referrals = IntegrationPages.of(EReferralWorkflowController.class, security, configDao, requestDao,
                communicationDao, messageLogDao, clock, programs,
                new EReferralWorkflowService(requestDao, configDao, messageLogDao, auditService, clock));
        referrals.post("/ereferral/sendMessage", "serviceRequestId", "fake-sr", "messageText", "FAKE message");
        assertThat(rows).hasSize(queued).allMatch(EReferralSettingsUnitTest::isQueued);

        referrals.post("/ereferral/convertToReferral", "serviceRequestId", "fake-sr");
        assertThat(rows).hasSize(queued + 1);
        EReferralMessageLog conversion = rows.getLast();
        assertThat(conversion.getMessageHeaderId()).startsWith("mh-conv-");
        assertThat(conversion.getServiceRequestRef()).isEqualTo("fake-sr");
        assertThat(isQueued(conversion)).as("kept without an address, but not queued").isEqualTo(queued == 1);

        EReferralOutboundTransport transport = mock(EReferralOutboundTransport.class);
        when(transport.redeliverViaDirectPartnerWithoutLogging(any(), any(), any(), any())).thenReturn(
                new EReferralOutboundTransport.DeliveryResult(true, 200, "mh-rec-fake", "corr", null, null, false));
        EReferralMessageLog due = new EReferralMessageLog();
        due.setMessageHeaderId("mh-rec-fake");
        due.setEventCode("notify-update-service-request");
        due.setServiceRequestRef("fake-sr");
        var delivery = new EReferralOutboundRetryDeliveryHandler(transport, configDao, requestDao, communicationDao,
                mock(io.github.carlos_emr.carlos.integration.ereferral.service.EReferralDirectMessagingService.class));
        assertThat(delivery.attemptRedelivery(due).delivered()).as("delivery agrees").isEqualTo(queued == 1);
    }

    @Test
    void shouldRecordOldAndNewValue_ofEachChangedSetting() throws Exception {
        EReferralConfig config = new EReferralConfig();
        config.setEnabled(true);
        config.setContextualLaunchEnabled(true);
        config.setPccgEndpointUrl("https://partner.example.test/fhir");
        config.setOtnhubLaunchUrl("https://launch.example.test/");
        config.setAllowedPartnerOrigins("https://launch.example.test");
        saved.set(config);

        save(form -> {
            form.put("enabled", "true");
            form.put("directMessagingEnabled", "true");
            form.put("fhirBaseUrl", " https://clinic.example.test/fhir ");
            form.put("pccgEndpointUrl", "https://another.example.test/fhir");
            form.put("otnhubLaunchUrl", "https://launch.example.test/");
            form.put("allowedPartnerOrigins", "https://launch.example.test");
            form.put("maxRetryAttempts", "7");
            form.put("partnerCredential", CREDENTIAL);
        });

        assertThat(settingChanges).containsExactlyInAnyOrder(
                "directMessagingEnabled: false -> true",
                "contextualLaunchEnabled: true -> false",
                "fhirBaseUrl: null -> https://clinic.example.test/fhir",
                "pccgEndpointUrl: https://partner.example.test/fhir -> https://another.example.test/fhir",
                "maxRetryAttempts: 5 -> 7",
                "partnerCredential: entered, the value is not recorded");

        settingChanges.clear();
        save(form -> {
            form.put("enabled", "true");
            form.put("directMessagingEnabled", "true");
            form.put("fhirBaseUrl", "https://clinic.example.test/fhir");
            form.put("pccgEndpointUrl", "https://another.example.test/fhir");
            form.put("otnhubLaunchUrl", "https://launch.example.test/");
            form.put("allowedPartnerOrigins", "https://launch.example.test");
            form.put("maxRetryAttempts", "7");
            form.put("partnerCredential", "FAKE-another-credential");
        });
        assertThat(settingChanges).as("nothing else was changed")
                .containsExactly("partnerCredential: replaced, the values are not recorded");
    }

    /** The page no longer offers the analytics, for which there is no destination, so it takes back an earlier choice. */
    @Test
    void shouldSwitchOffAnalytics_whenTheSettingsAreSaved() throws Exception {
        EReferralConfig config = new EReferralConfig();
        config.setEnabled(true);
        config.setCwmAnalyticsEnabled(true);
        saved.set(config);

        save(form -> form.put("enabled", "true"));

        assertThat(saved.get().isCwmAnalyticsEnabled()).isFalse();
        assertThat(settingChanges).containsExactly("cwmAnalyticsEnabled: true -> false");
    }

    @Test
    void shouldSayMessageWasNotQueued_whenRequeueingIsRefused() throws Exception {
        pages = IntegrationPages.of(EReferralAdministrationController.class, security,
                new EReferralRetryWorkerService(availability, configDao, messageLogDao, auditService, clock));

        var response = pages.post("/admin/ereferral/requeueMessage", "messageLogId", "5");

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getHeader("Location")).isEqualTo("/carlos/admin/ereferral/viewSettings?requeued=0");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "0", "-5", "five"})
    void shouldQueueNothing_withoutAMessage(String id) throws Exception {
        var deliveries = mock(EReferralRetryWorkerService.class);
        pages = IntegrationPages.of(EReferralAdministrationController.class, security, deliveries);

        assertThat(pages.post("/admin/ereferral/requeueMessage", "messageLogId", id).getStatus()).isEqualTo(400);
        verifyNoInteractions(deliveries);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {"-, 5", "'', 5", "0, 1", "7, 7", "99, 10"})
    void shouldKeepTheRetriesWithinTheirLimits(String entered, int kept) throws Exception {
        save(form -> form.put("maxRetryAttempts", entered));

        assertThat(saved.get().getMaxRetryAttempts()).isEqualTo(kept);
    }

    @Test
    void shouldRefuseRetries_thatAreNoNumber() throws Exception {
        save(form -> form.put("maxRetryAttempts", "many"));

        assertThat(pages.response().getStatus()).isEqualTo(400);
        assertThat(saved.get()).isNull();
    }

    @Test
    void shouldChangeNothing_withTheReadRightAlone() throws Exception {
        when(security.hasPrivilege(any(), eq("_admin.ereferral"), eq("w"), isNull())).thenReturn(false);

        save(form -> form.put("enabled", "true"));

        assertThat(pages.refusal()).isEqualTo("missing required sec object (_admin.ereferral)");
        assertThat(saved.get()).isNull();
        view();
        assertThat(pages.attribute("canWriteSettings")).isEqualTo(false);
    }

    @ParameterizedTest
    @CsvSource({"/admin/ereferral/viewSettings, 200, 405", "/admin/ereferral/saveSettings, 405, 302",
        "/admin/ereferral/requeueMessage, 405, 400"})
    void shouldAnswerOnlyItsMethod_andOnlyInOntario(String address, int get, int post) throws Exception {
        administration(envelope);

        assertThat(pages.get(address).getStatus()).isEqualTo(get);
        assertThat(pages.post(address).getStatus()).isEqualTo(post);
        assertThat(pages.in("BC").get(address).getStatus()).isEqualTo(get == 405 ? 405 : 404);
        assertThat(pages.post(address).getStatus()).isEqualTo(post == 405 ? 405 : 404);
    }

    private LoggedInInfo smartAdmin() {
        LoggedInInfo admin = new LoggedInInfo();
        admin.setLoggedInProvider(new Provider("999998"));
        when(security.hasPrivilege(admin, "_admin.smart", "w", null)).thenReturn(true);
        return admin;
    }

    private SmartAdminService platform(SmartKeyEnvelopeService keys) {
        SmartPlatformConfigDao configs = mock(SmartPlatformConfigDao.class);
        when(configs.findSingletonForUpdate()).thenReturn(Optional.of(new SmartPlatformConfig()));
        return new SmartAdminService(configs, mock(SmartClientDao.class), signingKeyDao,
                keys, new SmartOriginValidator(), security, auditService, clock);
    }

    @Test
    @DisplayName("should create the key for identity tokens when SMART is switched on, and only then")
    void shouldCreateSigningKey_whenSmartIsSwitchedOn() throws Exception {
        save(form -> form.put("enabled", "true"));
        verify(signingKeyDao, never()).persist(any());

        platform(envelope).savePlatformConfig(smartAdmin(), true, BASE_URL);

        SmartSigningKey key = signingKeyDao.findPrimaryActiveKey().orElseThrow();
        assertThat(key.getAlgorithm()).isEqualTo("RS256");
        assertThat(key.isActive()).isTrue();
        assertThat(key.getLastUpdateUser()).isEqualTo("999998");
        assertThat(envelope.decryptPrivateJwk(key).isPrivate()).isTrue();
        verify(auditService).record(eq("999998"), isNull(), eq("SMART_SIGNING_KEY_CREATED"),
                any(), any(), eq("SUCCESS"), any(), isNull());

        platform(envelope).savePlatformConfig(smartAdmin(), true, BASE_URL);

        verify(signingKeyDao, times(1)).persist(any());
    }

    @Test
    @DisplayName("should not switch SMART on when its key cannot be stored")
    void shouldRefuseSmart_whenSigningKeyCannotBeEncrypted() throws Exception {
        SmartKeyEnvelopeService withoutKey = mock(SmartKeyEnvelopeService.class);
        when(withoutKey.generateSigningKey(any(), any(), any())).thenThrow(new IllegalStateException("FAKE"));

        var service = platform(withoutKey);
        var administrator = smartAdmin();
        assertThatThrownBy(() -> service.savePlatformConfig(administrator, true, BASE_URL))
                .isInstanceOf(IllegalStateException.class);
        assertThat(saved.get()).isNull();
        verify(signingKeyDao, never()).persist(any());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    @DisplayName("should not switch SMART on without the address by which partners know this server")
    void shouldRefuseSmart_withoutBaseUrl(String address) throws Exception {
        var service = platform(envelope);
        var administrator = smartAdmin();
        assertThatThrownBy(() -> service.savePlatformConfig(administrator, true, address))
                .isInstanceOf(SmartProtocolException.class);
        assertThat(saved.get()).isNull();
        verify(signingKeyDao, never()).persist(any());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    @DisplayName("should refuse contextual launch and direct messaging when fhirBaseUrl is blank")
    void shouldRefuseContextualLaunchAndDirectMessaging_withoutBaseUrl(String address) throws Exception {
        store(CREDENTIAL);

        save(form -> {
            form.put("enabled", "true");
            form.put("contextualLaunchEnabled", "true");
            form.put("fhirBaseUrl", address);
        });
        assertRefused("fhirBaseUrl", "ereferral.admin.error.fhirBaseUrlRequired");
        assertThat(saved.get()).isNull();

        save(form -> {
            form.put("enabled", "true");
            form.put("directMessagingEnabled", "true");
            form.put("fhirBaseUrl", address);
        });
        assertRefused("fhirBaseUrl", "ereferral.admin.error.fhirBaseUrlRequired");
        assertThat(saved.get()).isNull();
    }

    private static boolean isQueued(EReferralMessageLog row) {
        return EReferralMessageLog.OUTCOME_RETRY_PENDING.equals(row.getOutcome()) && row.getNextRetryAt() != null;
    }

    private static void enterAddress(Map<String, String> form, String field, String address) {
        switch (field) {
            case "fhirBaseUrl" -> form.put("fhirBaseUrl", address);
            case "pccgEndpointUrl" -> form.put("pccgEndpointUrl", address);
            case "otnhubLaunchUrl" -> form.put("otnhubLaunchUrl", address);
            default -> form.put("allowedPartnerOrigins", "https://first.example.test, " + address);
        }
    }

    /** The page comes back with the entries, the marked field and the reason, and the reason exists in all languages. */
    private void assertRefused(String field, String reason) throws Exception {
        assertThat(pages.page()).isEqualTo("integration/ereferral/adminSettings");
        assertThat(pages.response().getStatus()).isEqualTo(400);
        assertThat(pages.attribute("ereferralSettingsErrors")).isEqualTo(Map.of(field, reason));
        assertThat(pages.attribute("ereferralLocale")).isNotNull();
        assertThat(pages.attribute("canWriteSettings")).isEqualTo(true);
        assertThat(jsp()).contains("ereferralSettingsErrors." + field);
        for (String language : LANGUAGES) {
            assertThat(texts(language).getProperty(reason)).as(reason + " in " + language).isNotBlank();
        }
    }

    private static Properties texts(String language) throws Exception {
        Properties texts = new Properties();
        try (var reader = Files.newBufferedReader(
                Path.of("src/main/resources/oscarResources_" + language + ".properties"))) {
            texts.load(reader);
        }
        return texts;
    }

    private void save(Consumer<Map<String, String>> entries) throws Exception {
        save(envelope, entries);
    }

    private void save(SmartKeyEnvelopeService envelopeService, Consumer<Map<String, String>> entries) throws Exception {
        Map<String, String> form = new HashMap<>();
        entries.accept(form);
        administration(envelopeService).post("/admin/ereferral/saveSettings", form.entrySet().stream()
                .flatMap(entry -> Stream.of(entry.getKey(), entry.getValue())).toArray(String[]::new));
    }

    private IntegrationPages administration(SmartKeyEnvelopeService envelopeService) {
        pages = IntegrationPages.of(EReferralAdministrationController.class, security, configDao, messageLogDao,
                new EReferralPartnerCredentialService(vaultDao, envelopeService, clock), new SmartOriginValidator(),
                auditService, clock, mock(EReferralRetryWorkerService.class));
        return pages;
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {"saved,1,ereferral.admin.done.saved", "requeued,1,ereferral.admin.done.requeued",
            "saved,FAKE,-", "other,1,-"})
    @DisplayName("should tell the page which button led to it")
    void shouldReportOutcome_forKnownParameters(String name, String value, String messageKey) throws Exception {
        administration(envelope).get("/admin/ereferral/viewSettings", name, value);

        assertThat(pages.attribute("ereferralSettingsOutcome")).isEqualTo(messageKey);
    }

    private void view() throws Exception {
        administration(envelope).get("/admin/ereferral/viewSettings");
    }

    private void store(String credential) {
        EReferralCredentialVaultEntry entry = new EReferralCredentialVaultEntry();
        entry.setCredentialKey(CREDENTIAL_KEY);
        entry.setCredentialType("BEARER");
        entry.setEncryptedValue(envelope.encrypt(credential));
        entry.setActive(true);
        vault.set(entry);
    }

    private static String jsp() throws Exception {
        return Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/integration/ereferral/adminSettings.jsp"));
    }
}
