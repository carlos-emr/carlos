/*
 * Copyright (c) 2026 CARLOS EMR Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.www.admin;

import java.util.Date;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Credential-state regressions for absent, unchanged and explicit administrator PIN edits. */
@Tag("unit")
class SecurityUpdatePinHandlerUnitTest extends CarlosUnitTestBase {
    private final SecurityManager passwords = new SecurityManager();
    private Security record() {
        Security security = new Security();
        security.setPin("stored-credential-marker");
        security.setPinUpdateDate(new Date(1234));
        security.setPassword("stored-password-marker");
        security.setPasswordUpdateDate(new Date(5678));
        security.setUsingMfa(true);
        security.setMfaSecret("encrypted-fixture-marker");
        return security;
    }

    @Test
    void shouldPreservePinAndDate_whenDisabledControlIsOmitted() {
        Security security = record();
        SecurityUpdatePinHandler.apply(security, null, passwords);
        assertThat(security.getPin()).isEqualTo("stored-credential-marker");
        assertThat(security.getPinUpdateDate()).isEqualTo(new Date(1234));
    }

    @Test
    void shouldPreservePinAndDate_whenUnchangedSentinelIsPosted() {
        Security security = record();
        SecurityUpdatePinHandler.apply(security, "****", passwords);
        assertThat(security.getPin()).isEqualTo("stored-credential-marker");
        assertThat(security.getPinUpdateDate()).isEqualTo(new Date(1234));
    }

    @Test
    void shouldApplyExplicitPinEdit_withoutChangingOtherCredentials() {
        Security security = record();
        String pin = "617204";
        Date before = new Date();
        SecurityUpdatePinHandler.apply(security, pin, passwords);
        assertThat(security.getPin()).startsWith("{bcrypt}");
        assertThat(passwords.matchesPassword(pin, security.getPin())).isTrue();
        assertThat(security.getPinUpdateDate()).isAfterOrEqualTo(before).isBeforeOrEqualTo(new Date());
        assertThat(security.getPassword()).isEqualTo("stored-password-marker");
        assertThat(security.getPasswordUpdateDate()).isEqualTo(new Date(5678));
        assertThat(security.isUsingMfa()).isTrue();
        assertThat(security.getMfaSecret()).isEqualTo("encrypted-fixture-marker");
    }

    @Test
    void shouldClearPin_whenExplicitBlankSubmitted() {
        Security security = record();
        Date before = new Date();
        SecurityUpdatePinHandler.apply(security, "", passwords);
        assertThat(security.getPin()).isEmpty();
        assertThat(security.getPinUpdateDate()).isAfterOrEqualTo(before).isBeforeOrEqualTo(new Date());
    }

    @Test
    void shouldKeepLockFlags_whenCheckboxesNotEditable() {
        Security security = record();
        security.setBLocallockset(1);
        security.setBRemotelockset(1);
        SecurityUpdatePinHandler.applyLockFlags(security, false, null, null);
        assertThat(security.getBLocallockset()).isEqualTo(1);
        assertThat(security.getBRemotelockset()).isEqualTo(1);
    }

    @Test
    void shouldClearLockFlags_whenEditableAndUnticked() {
        Security security = record();
        security.setBLocallockset(1);
        security.setBRemotelockset(1);
        SecurityUpdatePinHandler.applyLockFlags(security, true, null, null);
        assertThat(security.getBLocallockset()).isZero();
        assertThat(security.getBRemotelockset()).isZero();
    }

    @Test
    void shouldApplySubmittedLockFlags_whenEditable() {
        Security security = record();
        SecurityUpdatePinHandler.applyLockFlags(security, true, "1", null);
        assertThat(security.getBLocallockset()).isEqualTo(1);
        assertThat(security.getBRemotelockset()).isZero();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"123", "1234567", "x123", "１２３４"})
    void shouldRejectPin_whenLoginCannotSubmitIt(String value) {
        Security account = record();
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                SecurityUpdatePinHandler.apply(account, value, passwords)).isInstanceOf(IllegalArgumentException.class);
        assertThat(account.getPin()).isEqualTo("stored-credential-marker");
    }
}
