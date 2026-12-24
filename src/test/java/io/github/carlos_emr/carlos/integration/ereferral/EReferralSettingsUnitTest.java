/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.ereferral;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralPartnerCredentialService;
import io.github.carlos_emr.carlos.integration.ereferral.web.SaveEReferralSettings2Action;
import io.github.carlos_emr.carlos.integration.ereferral.web.ViewEReferralSettings2Action;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartKeyEnvelopeService;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartCredentialVaultDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartCredentialVaultEntry;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartOriginValidator;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import javax.crypto.spec.SecretKeySpec;
import org.apache.struts2.ActionContext;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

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

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-24T07:05:00Z"), ZoneOffset.UTC);
    private final AtomicReference<SmartCredentialVaultEntry> vault = new AtomicReference<>();
    private final AtomicReference<SmartPlatformConfig> saved = new AtomicReference<>();
    private final SmartKeyEnvelopeService envelope =
            new SmartKeyEnvelopeService(new SecretKeySpec(new byte[32], "AES"));

    private SecurityInfoManager security;
    private SmartFeatureAvailability availability;
    private SmartPlatformConfigDao configDao;
    private EReferralMessageLogDao messageLogDao;
    private SmartCredentialVaultDao vaultDao;
    private SmartAuditService auditService;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_admin.ereferral"), any(), isNull())).thenReturn(true);
        availability = mock(SmartFeatureAvailability.class);
        when(availability.isOntarioBillingRegion()).thenReturn(true);
        configDao = mock(SmartPlatformConfigDao.class);
        when(configDao.findSingleton()).thenAnswer(call -> Optional.ofNullable(saved.get()));
        when(configDao.findSingletonForUpdate()).thenAnswer(call -> Optional.ofNullable(saved.get()));
        doAnswer(call -> {
            saved.set(call.getArgument(0));
            return null;
        }).when(configDao).merge(any());
        messageLogDao = mock(EReferralMessageLogDao.class);
        vaultDao = mock(SmartCredentialVaultDao.class);
        when(vaultDao.findByCredentialKey(CREDENTIAL_KEY)).thenAnswer(call -> Optional.ofNullable(vault.get()));
        doAnswer(call -> {
            vault.set(call.getArgument(0));
            return null;
        }).when(vaultDao).persist(any());
        auditService = mock(SmartAuditService.class);
    }

    @Test
    void shouldStoreCredentialEncrypted_whenAdministratorEntersIt() throws Exception {
        assertThat(save(action -> {
            action.setDirectMessagingEnabled(true);
            action.setPartnerCredential(" " + CREDENTIAL + "\n");
        })).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(saved.get().isDirectMessagingEnabled()).isTrue();
        SmartCredentialVaultEntry entry = vault.get();
        assertThat(entry).as("vault entry the outbound delivery reads").isNotNull();
        assertThat(entry.getCredentialKey()).isEqualTo(CREDENTIAL_KEY);
        assertThat(entry.isActive()).isTrue();
        assertThat(entry.getEncryptedValue()).doesNotContain(CREDENTIAL);
        assertThat(envelope.decrypt(entry.getEncryptedValue())).isEqualTo(CREDENTIAL);
        assertThat(entry.getLastUpdateUser()).isEqualTo("999998");
        assertThat(entry.getRotatedAt()).isEqualTo(clock.instant());
        verify(auditService).record(eq("999998"), isNull(), eq("EREFERRAL_PARTNER_CREDENTIAL_STORED"),
                any(), any(), eq("SUCCESS"), any(), isNull());
    }

    @Test
    void shouldReplaceCredential_whenAnotherOneIsEntered() throws Exception {
        store("FAKE-old");
        SmartCredentialVaultEntry existing = vault.get();
        existing.setActive(false);

        save(action -> action.setPartnerCredential(CREDENTIAL));

        verify(vaultDao, never()).persist(any());
        verify(vaultDao).merge(existing);
        assertThat(existing.isActive()).isTrue();
        assertThat(envelope.decrypt(existing.getEncryptedValue())).isEqualTo(CREDENTIAL);
    }

    @Test
    void shouldKeepStoredCredential_whenFieldIsLeftEmpty() throws Exception {
        store(CREDENTIAL);
        String sealed = vault.get().getEncryptedValue();

        save(action -> {
            action.setDirectMessagingEnabled(true);
            action.setPartnerCredential("");
        });

        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(saved.get().isDirectMessagingEnabled()).isTrue();
        assertThat(vault.get().getEncryptedValue()).isEqualTo(sealed);
    }

    @Test
    void shouldRefuseDirectMessaging_withoutCredential() throws Exception {
        String result = save(action -> {
            action.setDirectMessagingEnabled(true);
            action.setFhirBaseUrl("https://emr.example.test/fhir/r4");
        });

        assertThat(saved.get()).as("nothing is saved").isNull();
        assertRefused(result, "partnerCredential", "ereferral.admin.error.partnerCredentialRequired");
        SmartPlatformConfig shown = (SmartPlatformConfig) request.getAttribute("ereferralConfig");
        assertThat(shown.isDirectMessagingEnabled()).isTrue();
        assertThat(shown.getFhirBaseUrl()).isEqualTo("https://emr.example.test/fhir/r4");
    }

    @Test
    void shouldRefuseDirectMessaging_withUnreadableCredential() throws Exception {
        store(CREDENTIAL);
        vault.get().setEncryptedValue("FAKE-not-readable-with-this-key");

        String result = save(action -> action.setDirectMessagingEnabled(true));

        assertRefused(result, "partnerCredential", "ereferral.admin.error.partnerCredentialRequired");
        assertThat(saved.get()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAKE two words", "FAKE\r\nX-Injected: 1", "FAKE-\u00e9"})
    void shouldRefuseCredential_withCharactersThatCannotBeSent(String credential) throws Exception {
        String result = save(action -> action.setPartnerCredential(credential));

        assertRefused(result, "partnerCredential", "ereferral.admin.error.partnerCredentialInvalid");
        assertThat(vault.get()).isNull();
        assertThat(saved.get()).isNull();
    }

    @Test
    void shouldSaveNothing_whenCredentialCannotBeEncrypted() throws Exception {
        SmartKeyEnvelopeService broken = mock(SmartKeyEnvelopeService.class);
        when(broken.encrypt(any())).thenThrow(new IllegalStateException("FAKE no key"));

        String result = save(broken, action -> action.setPartnerCredential(CREDENTIAL));

        assertRefused(result, "partnerCredential", "ereferral.admin.error.partnerCredentialNotStored");
        assertThat(vault.get()).isNull();
        assertThat(saved.get()).isNull();
    }

    @Test
    void shouldNeverShowCredential_onSettingsPage() throws Exception {
        assertThat(view()).isEqualTo("success");
        assertThat(request.getAttribute("ereferralCredentialStored")).isEqualTo(false);
        store(CREDENTIAL);
        assertThat(view()).isEqualTo("success");

        assertThat(request.getAttribute("ereferralCredentialStored")).isEqualTo(true);
        for (String name : Collections.list(request.getAttributeNames())) {
            assertThat(String.valueOf(request.getAttribute(name))).doesNotContain(CREDENTIAL);
        }
        assertThat(jsp()).containsPattern("<input type=\"password\"[^>]*name=\"partnerCredential\"[^>]*>");
        assertThat(jsp()).doesNotContainPattern("name=\"partnerCredential\"[^>]*value=");
    }

    /** The page comes back with the entries, the marked field and the reason, and the reason exists in all languages. */
    private void assertRefused(String result, String field, String reason) throws Exception {
        assertThat(result).isEqualTo("invalid");
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("ereferralSettingsErrors")).isEqualTo(Map.of(field, reason));
        assertThat(request.getAttribute("ereferralLocale")).isNotNull();
        assertThat(request.getAttribute("canWriteSettings")).isEqualTo(true);
        assertThat(jsp()).contains("ereferralSettingsErrors." + field);
        for (String language : new String[] {"en", "es", "fr", "pl", "pt_BR"}) {
            Properties texts = new Properties();
            try (var reader = Files.newBufferedReader(
                    Path.of("src/main/resources/oscarResources_" + language + ".properties"))) {
                texts.load(reader);
            }
            assertThat(texts.getProperty(reason)).as(reason + " in " + language).isNotBlank();
        }
    }

    private String save(Consumer<SaveEReferralSettings2Action> entries) throws Exception {
        return save(envelope, entries);
    }

    private String save(SmartKeyEnvelopeService envelopeService, Consumer<SaveEReferralSettings2Action> entries)
            throws Exception {
        var action = new SaveEReferralSettings2Action(security, availability, configDao, messageLogDao,
                new EReferralPartnerCredentialService(vaultDao, envelopeService, clock),
                new SmartOriginValidator(), auditService, clock);
        entries.accept(action);
        return run(action, "POST", "/admin/ereferral/saveSettings");
    }

    private String view() throws Exception {
        return run(new ViewEReferralSettings2Action(security, availability, configDao, messageLogDao,
                new EReferralPartnerCredentialService(vaultDao, envelope, clock)), "GET", "/admin/ereferral/viewSettings");
    }

    private String run(ActionSupport action, String method, String path) throws Exception {
        request = new MockHttpServletRequest(method, path);
        response = new MockHttpServletResponse();
        LoggedInInfo administrator = new LoggedInInfo();
        administrator.setLoggedInProvider(new Provider("999998"));
        request.getSession(true).setAttribute(administrator.LOGGED_IN_INFO_KEY, administrator);
        ActionContext.of().bind();
        try {
            ServletActionContext.setRequest(request);
            ServletActionContext.setResponse(response);
            return action.execute();
        } finally {
            ActionContext.clear();
        }
    }

    private void store(String credential) {
        SmartCredentialVaultEntry entry = new SmartCredentialVaultEntry();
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
