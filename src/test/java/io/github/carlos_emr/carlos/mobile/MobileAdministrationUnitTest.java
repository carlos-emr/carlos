/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
class MobileAdministrationUnitTest extends CarlosUnitTestBase {

    @Test
    void shouldInvalidateDatabaseAndQueueAudit_whenDisabledWithoutFilesystemSentinels() {
        var manager = mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenAnswer(call -> {
            TransactionDefinition definition = call.getArgument(0);
            assertThat(definition.getTimeout()).isBetween(1, 5);
            return new SimpleTransactionStatus();
        });
        var dao = mock(MobileDao.class);
        when(dao.invalidateRegistration(MobileSettings.DEFAULT_CLIENT)).thenReturn(1);
        var service = new MobileAdministrationService(dao, null, new MobileSettings(new Properties()), manager, new MobileMetrics());

        service.reconcile();

        verify(dao).invalidateRegistration(MobileSettings.DEFAULT_CLIENT);
        verify(dao).enqueue(any());
        verify(manager).commit(any());
    }

    @Test
    void shouldFinishInterruptedInvalidationOnReenable_whenClientRemainsInvalidatingInDatabase() {
        var properties = new Properties();
        properties.setProperty("mobile.enabled", "true");
        properties.setProperty("mobile.issuer", "https://clinic.example");
        properties.setProperty("mobile.redirect", "https://app.example/return");
        var settings = new MobileSettings(properties);
        var manager = mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        var dao = mock(MobileDao.class);
        var invalidating = new MobileDao.Client(MobileSettings.DEFAULT_CLIENT, "https://clinic.example",
                "https://app.example/return", "https://clinic.example/mobile/v1",
                String.join(" ", MobileSettings.SCOPES), false, 2L, MobileDao.STATE_INVALIDATING, null);
        when(dao.client(MobileSettings.DEFAULT_CLIENT)).thenReturn(invalidating);
        var admin = new MobileAdministrationService(dao, null, settings, manager, new MobileMetrics());

        admin.reconcile();

        verify(dao).invalidateRegistration(MobileSettings.DEFAULT_CLIENT);
        assertThat(settings.read().issuer()).isEqualTo("https://clinic.example");
    }

    @Test
    void shouldPreserveActiveAssignments_whenRestartedNormallyOrConfiguredWithMalformedSwitch() {
        var properties = new Properties();
        properties.setProperty("mobile.issuer", "https://clinic.example");
        properties.setProperty("mobile.redirect", "https://app.example/return");
        var settings = new MobileSettings(properties);
        var manager = mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        var dao = mock(MobileDao.class);
        var active = new MobileDao.Client(MobileSettings.DEFAULT_CLIENT, "https://clinic.example",
                "https://app.example/return", "https://clinic.example/mobile/v1",
                String.join(" ", MobileSettings.SCOPES), true, 1L, MobileDao.STATE_ACTIVE, null);
        when(dao.client(MobileSettings.DEFAULT_CLIENT)).thenReturn(active);
        var admin = new MobileAdministrationService(dao, null, settings, manager, new MobileMetrics());

        for (String value : List.of("true ", " TRUE", "TrUe")) {
            properties.setProperty("mobile.enabled", value);
            admin.reconcile();
            assertThat(settings.read().issuer()).isEqualTo("https://clinic.example");
        }
        verify(dao, never()).invalidateRegistration(any());

        for (String value : List.of("", "on", "treu", "0")) {
            properties.setProperty("mobile.enabled", value);
            assertThat(assertThrows(MobileError.class, admin::reconcile).code).isEqualTo("configuration_unavailable");
            assertThat(assertThrows(MobileError.class, settings::read).status).isEqualTo(503);
            assertThat(settings.withdrawalRequired()).isTrue();
        }
        verify(dao, never()).invalidateRegistration(any());

        properties.setProperty("mobile.enabled", " FALSE ");
        admin.reconcile();
        verify(dao).invalidateRegistration(MobileSettings.DEFAULT_CLIENT);
        assertThat(settings.withdrawalRequired()).isFalse();
    }

    @Test
    void shouldParseIssuanceStrictly_whenReadingConfiguration() {
        var properties = new Properties();
        properties.setProperty("mobile.enabled", "true");
        properties.setProperty("mobile.issuer", "https://clinic.example/carlos");
        properties.setProperty("mobile.redirect", "https://app.example/return");
        var settings = new MobileSettings(properties);
        assertThat(settings.configuration().issuance()).isFalse();

        for (String value : List.of("true", " TRUE ", "True")) {
            properties.setProperty("mobile.issuance", value);
            assertThat(settings.configuration().issuance()).isTrue();
            assertThat(settings.configuration().issuer()).isEqualTo("https://clinic.example/carlos");
        }
        for (String value : List.of("false", " FALSE")) {
            properties.setProperty("mobile.issuance", value);
            assertThat(settings.configuration().issuance()).isFalse();
        }
        for (String value : List.of("", "yes", "1", "treu")) {
            properties.setProperty("mobile.issuance", value);
            var refused = assertThrows(MobileError.class, settings::configuration);
            assertThat(refused.code).isEqualTo("configuration_unavailable");
            assertThat(refused.status).isEqualTo(503);
        }
    }

    @Test
    void shouldHideEnrolmentForReadOnlyAdmins_whenDashboardEvaluatesWriteCapability() {
        var properties = new Properties();
        properties.setProperty("mobile.enabled", "true");
        properties.setProperty("mobile.issuance", "true");
        properties.setProperty("mobile.issuer", "https://clinic.example/carlos");
        properties.setProperty("mobile.redirect", "https://app.example/return");
        var settings = new MobileSettings(properties);
        settings.initialized();
        var dao = mock(MobileDao.class);
        when(dao.list(eq(MobileSettings.DEFAULT_CLIENT), anyLong())).thenReturn(List.of());
        var identity = mock(MobileIdentity.class);
        var actor = mock(LoggedInInfo.class);
        when(identity.canAdminWrite(actor)).thenReturn(false).thenReturn(true);
        var admin = new MobileAdministrationService(dao, identity, settings, mock(PlatformTransactionManager.class), new MobileMetrics());

        var readOnly = admin.dashboard(actor, "/carlos");
        assertThat(readOnly.canWrite()).isFalse();
        assertThat(readOnly.enrolmentAllowed()).isFalse();

        var writable = admin.dashboard(actor, "/carlos");
        assertThat(writable.canWrite()).isTrue();
        assertThat(writable.enrolmentAllowed()).isTrue();
    }

    @Test
    void shouldAcceptPositiveIntIdsAndRejectOverflow_whenParsingStaffIdentifiers() {
        var request = new MockHttpServletRequest();
        for (int id : List.of(1, 1234567890, Integer.MAX_VALUE)) {
            request.setParameter("login", Integer.toString(id));
            assertThat(MobileStaff.number(request, "login")).isEqualTo(id);
        }
        for (String value : List.of("0", "-2", "2147483648", "10000000000", "1.2")) {
            request.setParameter("login", value);
            assertThat(assertThrows(MobileError.class, () -> MobileStaff.number(request, "login")).status)
                    .isEqualTo(400);
        }
    }

    @Test
    void shouldRequireContextMatch_whenValidatingConfiguration() {
        var properties = new Properties();
        properties.setProperty("mobile.enabled", "true");
        properties.setProperty("mobile.issuer", "https://clinic.example/carlos");
        properties.setProperty("mobile.redirect", "https://app.example/return");
        var config = new MobileSettings(properties).configuration();
        config.requireContext("/carlos");
        assertThat(assertThrows(MobileError.class, () -> config.requireContext("")).code)
                .isEqualTo("issuer_context_mismatch");
    }

    @Test
    void shouldReportDrift_whenAnyStoredRegistrationValueDiffers() {
        var config = new MobileSettings.Config("https://clinic.example", "https://app.example/return", true);
        String scopes = String.join(" ", MobileSettings.SCOPES);
        // config_sha256 is nullable. A row without a digest is judged on its stored values alone, so each
        // one must be compared: a registration that differs in a single value is not the one configured.
        assertThat(registration(config.clientId(), config.issuer(), config.redirect(), config.audience(), scopes,
                null).matches(config)).isTrue();
        assertThat(registration("other-client", config.issuer(), config.redirect(), config.audience(), scopes,
                null).matches(config)).isFalse();
        assertThat(registration(config.clientId(), "https://other.example", config.redirect(), config.audience(),
                scopes, null).matches(config)).isFalse();
        assertThat(registration(config.clientId(), config.issuer(), "https://app.example/elsewhere",
                config.audience(), scopes, null).matches(config)).isFalse();
        assertThat(registration(config.clientId(), config.issuer(), config.redirect(),
                "https://other.example/mobile/v1", scopes, null).matches(config)).isFalse();
        assertThat(registration(config.clientId(), config.issuer(), config.redirect(), config.audience(),
                scopes + " chart.read", null).matches(config)).isFalse();
        // With every value equal, a digest of some other contract still marks the row as drifted.
        assertThat(registration(config.clientId(), config.issuer(), config.redirect(), config.audience(), scopes,
                MobileProof.digest("another contract")).matches(config)).isFalse();
    }

    private static MobileDao.Client registration(String clientId, String issuer, String redirect, String audience,
                                                 String scopes, String digest) {
        return new MobileDao.Client(clientId, issuer, redirect, audience, scopes, true, 1L, MobileDao.STATE_ACTIVE,
                digest);
    }

    @Test
    void shouldRejectInvalidOrBlankFacilityAssignmentAndPropagateStorageErrors_whenEnrolling() {
        var settings = mock(MobileSettings.class);
        var config = new MobileSettings.Config("https://clinic.example",
                "https://app.example/return", true);
        when(settings.read()).thenReturn(config);
        var identity = mock(MobileIdentity.class);
        var actor = new LoggedInInfo();
        var sec = new Security();
        sec.setId(99);
        actor.setLoggedInSecurity(sec);
        var dao = mock(MobileDao.class);
        var active = new MobileDao.Client(config.clientId(), config.issuer(), config.redirect(), config.audience(),
                String.join(" ", MobileSettings.SCOPES), true, 1L, MobileDao.STATE_ACTIVE, config.configDigest());
        when(dao.lockClient(config.clientId())).thenReturn(active);
        var blankFacilityActor = new LoggedInInfo();
        var prov = new Provider();
        prov.setLastName("Clinician");
        blankFacilityActor.setLoggedInProvider(prov);
        when(identity.resolve(any(), any()))
                .thenThrow(new MobileError(401, "invalid_token"))
                .thenReturn(new MobileIdentity.Resolved(blankFacilityActor, null))
                .thenThrow(new DataAccessResourceFailureException("offline"));
        var admin = new MobileAdministrationService(dao, identity, settings, mock(PlatformTransactionManager.class), new MobileMetrics());
        String key = MobileProof.random();

        var invalid = assertThrows(MobileError.class, () -> admin.enrol(actor, key, 17, "720001", 4));
        assertThat(invalid.status).isEqualTo(400);
        assertThat(invalid.code).isEqualTo("invalid_assignment");

        var blankFac = assertThrows(MobileError.class, () -> admin.enrol(actor, key, 17, "720001", 4));
        assertThat(blankFac.status).isEqualTo(400);
        assertThat(blankFac.code).isEqualTo("invalid_assignment");

        assertThrows(DataAccessResourceFailureException.class, () -> admin.enrol(actor, key, 17, "720001", 4));
        verify(dao, never()).enrol(any(), anyInt(), anyLong());
    }

    @Test
    void shouldHoldRegistrationAndAccountRows_beforeCheckingIdentityWhenEnrolling() {
        var settings = mock(MobileSettings.class);
        var config = new MobileSettings.Config("https://clinic.example",
                "https://app.example/return", true);
        when(settings.read()).thenReturn(config);
        var identity = mock(MobileIdentity.class);
        var actor = new LoggedInInfo();
        var sec = new Security();
        sec.setId(99);
        actor.setLoggedInSecurity(sec);
        var prov = new Provider();
        prov.setLastName("Clinician");
        actor.setLoggedInProvider(prov);
        var dao = mock(MobileDao.class);
        var active = new MobileDao.Client(config.clientId(), config.issuer(), config.redirect(), config.audience(),
                String.join(" ", MobileSettings.SCOPES), true, 7L, MobileDao.STATE_ACTIVE, config.configDigest());
        when(dao.lockClient(config.clientId())).thenReturn(active);
        when(dao.enrol(any(), anyInt(), anyLong())).thenReturn(MobileProof.random());
        when(identity.resolve(any(), any())).thenReturn(new MobileIdentity.Resolved(actor, "Synthetic Clinic"));
        var admin = new MobileAdministrationService(dao, identity, settings, mock(PlatformTransactionManager.class), new MobileMetrics());
        String key = MobileProof.random();

        admin.enrol(actor, key, 17, "720001", 4);

        // A disable or an account change that wins either lock is seen by the checks that follow;
        // one that loses waits for this transaction and removes the assignment it inserts.
        var order = org.mockito.Mockito.inOrder(dao, identity);
        order.verify(dao).lockClient(config.clientId());
        order.verify(dao).lockAccount(17, "720001");
        order.verify(identity).resolve(any(), any());
        var enrolled = org.mockito.ArgumentCaptor.forClass(MobileDao.Device.class);
        order.verify(dao).enrol(enrolled.capture(), eq(99), anyLong());
        assertThat(enrolled.getValue().clientEpoch()).isEqualTo(7L);
        // The registration is never read without its lock, and an active one is not rewritten.
        verify(dao, never()).client(any());
        verify(dao, never()).register(any(), any(), any());
    }

    @Test
    void shouldQuarantinePoisonEventWithoutStarvingHealthyEvents_whenDeliveringRevocations() {
        var dao = mock(MobileDao.class);
        var settings = mock(MobileSettings.class);
        when(settings.enabled()).thenReturn(false);
        var manager = mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        var metrics = new MobileMetrics();
        var poison = new MobileDao.Event("poison-id", "system", "login", "digest-1", null, 100L, null, 4);
        var healthy = new MobileDao.Event("ok-id", "system", "device", "digest-2", 3, 101L, 17, 0);
        when(dao.deliveries()).thenReturn(List.of(poison, healthy));
        when(dao.lockEvent("poison-id")).thenReturn(poison);
        when(dao.lockEvent("ok-id")).thenReturn(healthy);
        when(dao.recordDeliveryFailure(eq("poison-id"), anyLong(), eq(MobileAdministrationService.MAX_DELIVERY_ATTEMPTS)))
                .thenReturn(true);
        logActionMock.when(() -> LogAction.addLogStrict("system", "Mobile.revoke", "mobile.login_withdrawal",
                "poison-id", null, null, "revoked=digest-1 facility=null at=100", Instant.ofEpochSecond(100L), null))
                .thenThrow(new IllegalStateException("poison failure"));

        new MobileAdministrationService(dao, null, settings, manager, metrics).maintain();

        verify(dao).recordDeliveryFailure(eq("poison-id"), anyLong(), eq(MobileAdministrationService.MAX_DELIVERY_ATTEMPTS));
        verify(dao).delivered("ok-id");
        verify(dao, never()).delivered("poison-id");
        var snap = metrics.snapshot();
        assertThat(snap.revocationDeliveries()).isEqualTo(1L);
        assertThat(snap.revocationQuarantined()).isEqualTo(1L);
    }

    @Test
    void shouldRetainQueuedEventsAndSkipCleanup_whenMaintenanceThreadIsInterrupted() {
        var dao = mock(MobileDao.class);
        var settings = mock(MobileSettings.class);
        when(settings.enabled()).thenReturn(true);
        var manager = mock(PlatformTransactionManager.class);
        var status = mock(TransactionStatus.class);
        when(manager.getTransaction(any())).thenAnswer(call -> {
            TransactionDefinition definition = call.getArgument(0);
            assertThat(definition.getTimeout()).isBetween(1, 5);
            assertThat(definition.getIsolationLevel()).isEqualTo(java.sql.Connection.TRANSACTION_READ_COMMITTED);
            return status;
        });
        when(dao.deliveries()).thenAnswer(call -> {
            Thread.currentThread().interrupt();
            return List.of(new MobileDao.Event("test", "system", "login", "digest", null, 1, null));
        });
        try {
            new MobileAdministrationService(dao, null, settings, manager, new MobileMetrics()).maintain();
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
        verify(dao).deliveries();
        verifyNoMoreInteractions(dao);
    }

    @Test
    void shouldSkipDeleteBatch_whenNoRowsAreLocked() {
        var deleted = new ArrayList<String>();
        MobileDao.deleteExpired(List.of("busy"), ids -> List.of(), deleted::addAll);
        assertThat(deleted).isEmpty();
    }
}
