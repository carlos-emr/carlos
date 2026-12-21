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
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.reportByTemplate;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("report")
@Tag("security")
class ReportTemplateAuthoringUnitTest {
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);

    @ParameterizedTest
    @ValueSource(strings = {"_admin", "_admin.reporting"})
    void shouldAllowAuthoring_whenEitherWritePrivilegeIsGranted(String object) {
        when(security.hasPrivilegeReadOnly(user, object, SecurityInfoManager.WRITE, null)).thenReturn(true);
        when(security.hasPrivilege(user, object, SecurityInfoManager.WRITE, null)).thenReturn(true);

        assertThat(ReportTemplateAuthoring.isAllowed(security, user)).isTrue();
        ReportTemplateAuthoring.require(security, user);
    }

    @Test
    void shouldRefuseAuthoring_whenNeitherPrivilegeIsGranted() {
        assertThat(ReportTemplateAuthoring.isAllowed(security, user)).isFalse();
        assertThatThrownBy(() -> ReportTemplateAuthoring.require(security, user))
                .isInstanceOf(SecurityException.class).hasMessage(ReportTemplateAuthoring.REFUSAL);
    }

    @Test
    void shouldRefuseAuthoring_whenSessionIsAbsent() {
        assertThat(ReportTemplateAuthoring.isAllowed(security, null)).isFalse();
        assertThatThrownBy(() -> ReportTemplateAuthoring.require(security, null))
                .isInstanceOf(SecurityException.class).hasMessage(ReportTemplateAuthoring.REFUSAL);
        verifyNoInteractions(security);
    }
}
