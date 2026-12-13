/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@org.junit.jupiter.api.parallel.ResourceLock(org.junit.jupiter.api.parallel.Resources.SYSTEM_PROPERTIES)
class MobileAdministrationUnitTest extends CarlosUnitTestBase {
    private String previousBase;

    @org.junit.jupiter.api.BeforeEach
    void isolatedTomcatWorkDirectory(@TempDir Path tomcat) throws Exception {
        previousBase = System.getProperty("catalina.base");
        Files.createDirectory(tomcat.resolve("work"));
        System.setProperty("catalina.base", tomcat.toString());
    }

    @org.junit.jupiter.api.AfterEach
    void restoreTomcatBase() {
        if (previousBase == null) System.clearProperty("catalina.base");
        else System.setProperty("catalina.base", previousBase);
    }

    @Test
    void shouldWithdrawAndQueueAudit_whenDisabledWithoutDocumentDirectory() {
        var manager = mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenAnswer(call -> {
            org.springframework.transaction.TransactionDefinition definition = call.getArgument(0);
            assertThat(definition.getTimeout()).isBetween(1, 5);
            return new SimpleTransactionStatus();
        });
        var dao = mock(MobileDao.class);
        when(dao.invalidateRegistration()).thenReturn(1);
        var service = new MobileAdministrationService(dao, null, null, new MobileSettings(new Properties()), manager);

        assertThrows(SecurityException.class, service::reconcile);

        verify(dao).invalidateRegistration();
        verify(dao).enqueue(any());
        verify(manager).commit(any());
    }

    @Test
    void shouldStillInvalidateDatabase_whenMarkerCannotBeRemoved(@TempDir Path directory) throws Exception {
        var properties = new Properties();
        properties.setProperty("BASE_DOCUMENT_DIR", directory.toString());
        var settings = new MobileSettings(properties);
        var manager = mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        var dao = mock(MobileDao.class);
        var service = new MobileAdministrationService(dao, null, null, settings, manager);
        Files.createDirectory(settings.marker());
        assertThrows(java.io.IOException.class, service::reconcile);
        verify(dao).invalidateRegistration();
    }

    @Test
    void shouldCompleteWithdrawalOnDisabledRestart_whenMarkerWasAlreadyRemoved(@TempDir Path directory) throws Exception {
        var properties = new Properties();
        properties.setProperty("BASE_DOCUMENT_DIR", directory.toString());
        var manager = mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenAnswer(invocation -> new SimpleTransactionStatus());
        var dao = mock(MobileDao.class);
        var settings = new MobileSettings(properties);
        Files.writeString(settings.marker(), "active");
        when(dao.invalidateRegistration()).thenThrow(new DataAccessResourceFailureException("offline"))
                .thenReturn(1).thenReturn(0);
        var first = new MobileAdministrationService(dao, null, null, settings, manager);
        assertThrows(DataAccessResourceFailureException.class, first::reconcile);
        assertThat(Files.exists(settings.marker())).isFalse();
        var restarted = new MobileAdministrationService(dao, null, null, new MobileSettings(properties), manager);
        restarted.reconcile();
        restarted.reconcile();
        verify(dao, times(3)).invalidateRegistration();
        verify(dao).enqueue(any());
        assertThat(Files.exists(settings.marker())).isFalse();
    }

    @Test
    void shouldRequireInvalidationBeforeReenable_whenStorageFailedDuringDisable(@TempDir Path directory) throws Exception {
        var properties = new Properties();
        properties.setProperty("BASE_DOCUMENT_DIR", directory.toString());
        properties.setProperty("mobile.issuer", "https://clinic.example");
        properties.setProperty("mobile.redirect", "https://app.example/return");
        properties.setProperty("mobile.zone", "America/Toronto");
        var manager = mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenAnswer(invocation -> new SimpleTransactionStatus());
        var dao = mock(MobileDao.class);
        var settings = new MobileSettings(properties);
        var admin = new MobileAdministrationService(dao, null, null, settings, manager);
        Files.createFile(settings.marker());
        var outage = new DataAccessResourceFailureException("synthetic storage outage");
        when(dao.invalidateRegistration()).thenThrow(outage).thenThrow(outage).thenReturn(1);
        assertThrows(DataAccessResourceFailureException.class, admin::reconcile);
        assertThat(Files.exists(settings.marker())).isFalse();
        properties.setProperty("mobile.enabled", "true");
        assertThrows(DataAccessResourceFailureException.class, admin::reconcile);
        assertThat(assertThrows(MobileError.class, settings::read).status).isEqualTo(503);
        admin.reconcile();
        assertThat(settings.read().issuer()).isEqualTo("https://clinic.example");
        admin.reconcile();
        verify(dao, times(3)).invalidateRegistration();
        verify(dao).enqueue(any());
    }
    @Test
    void shouldInvalidateBeforeServing_whenDatabaseAndDocumentMarkerBothFailedAtDisable(@TempDir Path root)
            throws Exception {
        var properties = new Properties();
        properties.setProperty("BASE_DOCUMENT_DIR", root.toString());
        properties.setProperty("mobile.issuer", "https://clinic.example");
        properties.setProperty("mobile.redirect", "https://app.example/return");
        properties.setProperty("mobile.zone", "America/Toronto");
        var manager = mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        var dao = mock(MobileDao.class);
        var settings = new MobileSettings(properties);
        var admin = new MobileAdministrationService(dao, null, null, settings, manager);
        Files.writeString(settings.marker(), "active");
        Files.writeString(settings.witness(), "active");
        Path old = Files.move(settings.marker(), root.resolve("offline"));
        Files.createDirectory(settings.marker());
        var outage = new DataAccessResourceFailureException("offline");
        when(dao.invalidateRegistration()).thenThrow(outage).thenThrow(outage).thenReturn(1);
        assertThrows(DataAccessResourceFailureException.class, admin::reconcile);
        assertThat(settings.witness()).doesNotExist();
        Files.delete(settings.marker());
        Files.move(old, settings.marker());
        properties.setProperty("mobile.enabled", "true");
        var fresh = new MobileSettings(properties);
        var restart = new MobileAdministrationService(dao, null, null, fresh, manager);
        assertThrows(DataAccessResourceFailureException.class, restart::reconcile);
        assertThat(assertThrows(MobileError.class, fresh::read).code).isEqualTo("activation_incomplete");
        restart.reconcile();
        assertThat(fresh.read().issuer()).isEqualTo("https://clinic.example");
        restart.reconcile();
        verify(dao, times(3)).invalidateRegistration();
        verify(dao).enqueue(any());
    }

    @Test
    void onlyAnExplicitDisableOrMissingSettingWithdrawsAssignments(@TempDir Path directory) throws Exception {
        var properties = new Properties();
        properties.setProperty("BASE_DOCUMENT_DIR", directory.toString());
        properties.setProperty("mobile.issuer", "https://clinic.example");
        properties.setProperty("mobile.redirect", "https://app.example/return");
        properties.setProperty("mobile.zone", "America/Toronto");
        var settings = new MobileSettings(properties);
        Files.writeString(settings.marker(), "active");
        Files.writeString(settings.witness(), "active");
        var manager = mock(PlatformTransactionManager.class);
        var dao = mock(MobileDao.class);
        var admin = new MobileAdministrationService(dao, null, null, settings, manager);
        for (String value : java.util.List.of("true ", " TRUE", "TrUe")) {
            properties.setProperty("mobile.enabled", value);
            admin.reconcile();
            assertThat(settings.read().issuer()).isEqualTo("https://clinic.example");
        }
        for (String value : java.util.List.of("", "on", "treu", "0")) {
            properties.setProperty("mobile.enabled", value);
            assertThat(assertThrows(MobileError.class, admin::reconcile).code).isEqualTo("configuration_unavailable");
            assertThat(assertThrows(MobileError.class, settings::read).status).isEqualTo(503);
            assertThat(settings.withdrawalRequired()).isTrue();
            assertThat(Files.readString(settings.marker())).isEqualTo("active");
            assertThat(Files.readString(settings.witness())).isEqualTo("active");
        }
        org.mockito.Mockito.verifyNoInteractions(dao);
        properties.setProperty("mobile.enabled", " FALSE ");
        when(manager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        admin.reconcile();
        verify(dao).invalidateRegistration();
        assertThat(settings.withdrawalRequired()).isFalse();
        assertThat(settings.marker()).doesNotExist();
        assertThat(settings.witness()).doesNotExist();
    }

    @Test
    void acceptsPositiveIntIdsAndReturnsBadRequestOnOverflow() {
        var request = new org.springframework.mock.web.MockHttpServletRequest();
        for (int id : java.util.List.of(1, 1234567890, Integer.MAX_VALUE)) {
            request.setParameter("login", Integer.toString(id));
            assertThat(MobileStaff.number(request, "login")).isEqualTo(id);
        }
        for (String value : java.util.List.of("0", "-2", "2147483648", "10000000000", "1.2")) {
            request.setParameter("login", value);
            assertThat(assertThrows(MobileError.class, () -> MobileStaff.number(request, "login")).status)
                    .isEqualTo(400);
        }
    }

    @Test
    void equivalentPathsKeepBothActivationFilesAndInaccessibleFilesSuspendWithoutWithdrawal(@TempDir Path root)
            throws Exception {
        var properties = new Properties();
        properties.setProperty("mobile.enabled", "true");
        properties.setProperty("mobile.issuer", "https://clinic.example");
        properties.setProperty("mobile.redirect", "https://app.example/return");
        properties.setProperty("mobile.zone", "America/Toronto");
        properties.setProperty("BASE_DOCUMENT_DIR", root + "/");
        var first = new MobileSettings(properties);
        var originalWitness = first.witness();
        Files.writeString(first.marker(), "active");
        Files.writeString(originalWitness, "active");
        properties.setProperty("BASE_DOCUMENT_DIR", root.toString());
        var settings = org.mockito.Mockito.spy(new MobileSettings(properties));
        assertThat(settings.witness()).isEqualTo(originalWitness);
        assertThat(Files.readString(settings.witness())).isEqualTo("active");
        var dao = mock(MobileDao.class);
        var manager = mock(PlatformTransactionManager.class);
        var admin = new MobileAdministrationService(dao, null, null, settings, manager);
        admin.reconcile();
        assertThat(settings.read().issuer()).isEqualTo("https://clinic.example");
        org.mockito.Mockito.verifyNoInteractions(dao);
        // ENOTDIR is deterministic even for root. It must not be treated as ENOENT.
        var inaccessible = Files.createFile(root.resolve("offline")).resolve("marker");
        org.mockito.Mockito.doReturn(inaccessible).when(settings).marker();
        assertThrows(java.io.IOException.class, admin::reconcile);
        assertThat(assertThrows(MobileError.class, settings::read).code).isEqualTo("activation_incomplete");
        assertThat(Files.readString(first.marker())).isEqualTo("active");
        assertThat(Files.readString(first.witness())).isEqualTo("active");
        org.mockito.Mockito.verifyNoInteractions(dao);
    }

    @Test
    void clinicalZoneMustAgreeWithTheRuntimeCalendarAndIssuerMustMatchTheDeployment() {
        var properties = new Properties();
        properties.setProperty("mobile.enabled", "true");
        properties.setProperty("mobile.clinical", "true");
        properties.setProperty("mobile.issuer", "https://clinic.example/carlos");
        properties.setProperty("mobile.redirect", "https://app.example/return");
        var actual = java.time.ZoneId.systemDefault();
        properties.setProperty("mobile.zone", actual.getId());
        var settings = new MobileSettings(properties);
        var config = settings.configuration();
        config.requireContext("/carlos");
        assertThat(assertThrows(MobileError.class, () -> config.requireContext("")).code)
                .isEqualTo("issuer_context_mismatch");
        properties.setProperty("mobile.zone", actual.getRules().equals(java.time.ZoneId.of("America/Toronto").getRules())
                ? "America/Vancouver" : "America/Toronto");
        assertThat(assertThrows(MobileError.class, settings::configuration).code).isEqualTo("clinic_zone_mismatch");
        properties.setProperty("mobile.clinical", "false");
        assertThat(settings.configuration().clinical()).isFalse();
    }

    @Test
    void mismatchedAssignmentIsBadInputAndStorageErrorsStillPropagate() {
        var settings = mock(MobileSettings.class);
        when(settings.read()).thenReturn(new MobileSettings.Config("https://clinic.example",
                "https://app.example/return", java.time.ZoneId.systemDefault(), true, false));
        var identity = mock(MobileIdentity.class);
        var actor = mock(io.github.carlos_emr.carlos.utility.LoggedInInfo.class);
        var clients = mock(MobileClients.class);
        var dao = mock(MobileDao.class);
        var admin = new MobileAdministrationService(dao, clients, identity, settings, mock(PlatformTransactionManager.class));
        var registration = MobileClients.registration(settings.read());
        when(clients.findById(MobileSettings.CLIENT)).thenReturn(registration);
        when(identity.resolve(any(), any())).thenThrow(new MobileError(401, "invalid_token"))
                .thenThrow(new DataAccessResourceFailureException("offline"));
        String key = MobileProof.random();
        var invalid = assertThrows(MobileError.class, () -> admin.enrol(actor, key, 17, "720001", 4));
        assertThat(invalid.status).isEqualTo(400);
        assertThat(invalid.code).isEqualTo("invalid_assignment");
        assertThrows(DataAccessResourceFailureException.class, () -> admin.enrol(actor, key, 17, "720001", 4));
        verify(dao, org.mockito.Mockito.never()).enrol(any(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyLong());
    }

    @Test
    void interruptedDeliveryRetainsQueuedEventsAndSkipsCleanup() {
        var dao = mock(MobileDao.class);
        var settings = mock(MobileSettings.class);
        when(settings.enabled()).thenReturn(true);
        var manager = mock(PlatformTransactionManager.class);
        var status = mock(org.springframework.transaction.TransactionStatus.class);
        when(manager.getTransaction(any())).thenAnswer(call -> {
            org.springframework.transaction.TransactionDefinition definition = call.getArgument(0);
            assertThat(definition.getTimeout()).isBetween(1, 5);
            assertThat(definition.getIsolationLevel()).isEqualTo(java.sql.Connection.TRANSACTION_READ_COMMITTED);
            return status;
        });
        when(dao.deliveries()).thenAnswer(call -> {
            Thread.currentThread().interrupt();
            return java.util.List.of(new MobileDao.Event("test", "system", "login", "digest", null, 1, null));
        });
        try {
            new MobileAdministrationService(dao, null, null, settings, manager).maintain();
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
        verify(status).setRollbackOnly();
        verify(dao).deliveries();
        org.mockito.Mockito.verifyNoMoreInteractions(dao);
    }

    @Test
    void shouldSkipDeleteBatch_whenNoRowsAreLocked() {
        var deleted = new java.util.ArrayList<String>();
        MobileDao.deleteExpired(java.util.List.of("busy"), ids -> java.util.List.of(), deleted::addAll);
        assertThat(deleted).isEmpty();
    }

}
