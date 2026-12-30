// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
package io.github.carlos_emr.carlos.managers;

import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.commn.dao.SecObjectNameDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@Tag("unit")
@Tag("security")
class ProviderNumberValidatorUnitTest {
    private final SecRoleDao roles = mock(SecRoleDao.class);
    private final SecObjectNameDao objects = mock(SecObjectNameDao.class);
    private final ProviderNumberValidator validator = new ProviderNumberValidator(roles, objects);

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "-new-", "-1", "+1", " 1", "1 ", "1\n", "1,2", "1234567", "１２", "_all"})
    void shouldRejectInvalidNumbers_beforeConsultingCatalogues(String number) {
        assertThat(validator.isValid(number)).isFalse();
        assertThat(validator.isValidExisting(number)).isFalse();
        verifyNoInteractions(roles, objects);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "999999"})
    void shouldAcceptCanonicalNumbers_atBothEndsOfRange(String number) {
        assertThat(validator.isValid(number)).isTrue();
        assertThat(validator.isValidExisting(number)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"DR001", "000312", "0"})
    void shouldAllowLegacyNumber_onlyOnExistingRecord(String number) {
        assertThat(validator.isValid(number)).isFalse();
        assertThat(validator.isValidExisting(number)).isTrue();
    }

    @Test
    void shouldRejectReservedNames_inBothCatalogues() {
        when(roles.findAllNames()).thenReturn(List.of(" Doctor ", " 123 "));
        when(objects.findDistinctObjectNames()).thenReturn(List.of("Lab", "456 "));
        assertThat(validator.isValid("123")).isFalse();
        assertThat(validator.isValid("456")).isFalse();
        assertThat(validator.isValidExisting("DOCTOR")).isFalse();
        assertThat(validator.isValidExisting("lab")).isFalse();
        assertThat(validator.isValid("1234")).isTrue();
    }
}
