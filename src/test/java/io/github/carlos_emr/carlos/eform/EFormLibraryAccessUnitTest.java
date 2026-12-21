/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.eform;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
class EFormLibraryAccessUnitTest {

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final LoggedInInfo login = new LoggedInInfo();

    @ParameterizedTest
    @ValueSource(strings = {"_admin.eform", "_admin"})
    void shouldAllowWrite_whenEitherAdminWriteHeld(String object) {
        when(security.hasPrivilege(login, object, "w", null)).thenReturn(true);

        assertThat(EFormLibraryAccess.canWrite(security, login)).isTrue();
        assertThatCode(() -> EFormLibraryAccess.requireWrite(security, login)).doesNotThrowAnyException();
    }

    @Test
    void shouldAskForAdminWrite_whenClinicalWriteAndAdminReadHeld() {
        when(security.hasPrivilege(login, "_eform", "w", null)).thenReturn(true);
        when(security.hasPrivilege(login, "_admin.eform", "r", null)).thenReturn(true);

        assertThat(EFormLibraryAccess.canWrite(security, login)).isFalse();
        verify(security).hasPrivilege(login, "_admin.eform", "w", null);
        verify(security).hasPrivilege(login, "_admin", "w", null);
        verifyNoMoreInteractions(security);
    }

    @Test
    void shouldRefuseWrite_whenSessionIsMissing() {
        assertThat(EFormLibraryAccess.canWrite(security, null)).isFalse();
        assertThatThrownBy(() -> EFormLibraryAccess.requireWrite(security, null))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.eform or _admin)");
        verifyNoInteractions(security);
    }
}
