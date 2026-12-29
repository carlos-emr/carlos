/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The administration page offers the button, and the request that starts the rebuild is allowed, by the same rule. */
@DisplayName("Who may start a rebuild of the drug database")
@Tag("unit")
@Tag("rx")
class DrugRefUpdateAccessUnitTest {

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);

    @ParameterizedTest
    @ValueSource(strings = {"_admin", "_admin.misc"})
    void shouldAllowRebuild_withWriteOnOneAdministrationObject(String object) {
        when(rights.hasPrivilege(any(), eq(object), eq("w"), isNull())).thenReturn(true);

        assertThat(DrugRefUpdateAccess.canStart(rights, user)).isTrue();
    }

    @Test
    void shouldRefuseRebuild_withReadOnly() {
        when(rights.hasPrivilege(any(), any(), eq("r"), isNull())).thenReturn(true);

        assertThat(DrugRefUpdateAccess.canStart(rights, user)).isFalse();
    }

    @Test
    void shouldRefuseRebuild_withWriteOnPrescriptions() {
        when(rights.hasPrivilege(any(), eq("_rx"), any(), isNull())).thenReturn(true);

        assertThat(DrugRefUpdateAccess.canStart(rights, user)).isFalse();
    }
}
