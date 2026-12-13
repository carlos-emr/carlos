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
class MobileAdministrationUnitTest extends CarlosUnitTestBase {
    @Test
    void shouldWithdrawAndQueueAudit_whenDisabledWithoutDocumentDirectory() {
        var manager = mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        var dao = mock(MobileDao.class);
        when(dao.disable("system")).thenReturn(1);
        var service = new MobileAdministration(dao, null, null, new MobileSettings(new Properties()), manager);

        assertThrows(SecurityException.class, service::reconcile);

        verify(dao).disable("system");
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
        var service = new MobileAdministration(dao, null, null, settings, manager);
        Files.createDirectory(settings.marker());
        assertThrows(java.io.IOException.class, service::reconcile);
        verify(dao).disable("system");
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
        when(dao.disable("system")).thenThrow(new DataAccessResourceFailureException("offline"))
                .thenReturn(1).thenReturn(0);
        var first = new MobileAdministration(dao, null, null, settings, manager);
        assertThrows(DataAccessResourceFailureException.class, first::reconcile);
        assertThat(Files.exists(settings.marker())).isFalse();
        var restarted = new MobileAdministration(dao, null, null, new MobileSettings(properties), manager);
        restarted.reconcile();
        restarted.reconcile();
        verify(dao, times(3)).disable("system");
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
        var admin = new MobileAdministration(dao, null, null, settings, manager);
        Files.createFile(settings.marker());
        var outage = new DataAccessResourceFailureException("synthetic storage outage");
        when(dao.disable("system")).thenThrow(outage).thenThrow(outage).thenReturn(1);
        assertThrows(DataAccessResourceFailureException.class, admin::reconcile);
        assertThat(Files.exists(settings.marker())).isFalse();
        properties.setProperty("mobile.enabled", "true");
        assertThrows(DataAccessResourceFailureException.class, admin::reconcile);
        assertThat(assertThrows(MobileError.class, settings::read).status).isEqualTo(503);
        admin.reconcile();
        assertThat(settings.read().issuer()).isEqualTo("https://clinic.example");
        admin.reconcile();
        verify(dao, times(3)).disable("system");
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
        var admin = new MobileAdministration(dao, null, null, settings, manager);
        Files.writeString(settings.marker(), "active");
        Files.writeString(settings.witness(), "active");
        Path old = Files.move(settings.marker(), root.resolve("offline"));
        Files.createDirectory(settings.marker());
        var outage = new DataAccessResourceFailureException("offline");
        when(dao.disable("system")).thenThrow(outage).thenThrow(outage).thenReturn(1);
        assertThrows(DataAccessResourceFailureException.class, admin::reconcile);
        assertThat(settings.witness()).doesNotExist();
        Files.delete(settings.marker());
        Files.move(old, settings.marker());
        properties.setProperty("mobile.enabled", "true");
        var fresh = new MobileSettings(properties);
        var restart = new MobileAdministration(dao, null, null, fresh, manager);
        assertThrows(DataAccessResourceFailureException.class, restart::reconcile);
        assertThat(assertThrows(MobileError.class, fresh::read).code).isEqualTo("activation_incomplete");
        restart.reconcile();
        assertThat(fresh.read().issuer()).isEqualTo("https://clinic.example");
        restart.reconcile();
        verify(dao, times(3)).disable("system");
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
        var admin = new MobileAdministration(dao, null, null, settings, manager);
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
        verify(dao).disable("system");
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

}
