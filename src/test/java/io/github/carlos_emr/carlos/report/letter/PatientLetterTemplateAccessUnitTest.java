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
package io.github.carlos_emr.carlos.report.letter;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link PatientLetterTemplateAccess}.
 *
 * @since 2026-12-04
 */
@DisplayName("PatientLetterTemplateAccess")
@Tag("unit")
@Tag("report")
class PatientLetterTemplateAccessUnitTest {

    @ParameterizedTest
    @ValueSource(strings = {"_admin", "_admin.reporting"})
    void shouldAllowManaging_whenCallerHoldsEitherAdminWriteRight(String object) {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo info = mock(LoggedInInfo.class);
        when(security.hasPrivilege(info, object, "w", null)).thenReturn(true);

        assertThat(PatientLetterTemplateAccess.canManage(security, info)).isTrue();
        assertThatCode(() -> PatientLetterTemplateAccess.requireManage(security, info))
                .doesNotThrowAnyException();
    }

    @Test
    void shouldRefuseManaging_whenCallerHasOnlyReportRights() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo info = mock(LoggedInInfo.class);
        when(security.hasPrivilege(info, "_report", "r", null)).thenReturn(true);
        when(security.hasPrivilege(info, "_report", "w", null)).thenReturn(true);
        when(security.hasPrivilege(info, "_admin", "r", null)).thenReturn(true);
        when(security.hasPrivilege(info, "_admin.reporting", "r", null)).thenReturn(true);

        assertThat(PatientLetterTemplateAccess.canManage(security, info)).isFalse();
        assertThatThrownBy(() -> PatientLetterTemplateAccess.requireManage(security, info))
                .isInstanceOf(SecurityException.class)
                .hasMessage(PatientLetterTemplateAccess.DENIED_MESSAGE);
    }

    @Test
    void shouldRefuseManaging_whenSecurityOrInfoIsNull() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo info = mock(LoggedInInfo.class);

        assertThat(PatientLetterTemplateAccess.canManage(null, info)).isFalse();
        assertThat(PatientLetterTemplateAccess.canManage(security, null)).isFalse();
        assertThatThrownBy(() -> PatientLetterTemplateAccess.requireManage(security, null))
                .isInstanceOf(SecurityException.class)
                .hasMessage(PatientLetterTemplateAccess.DENIED_MESSAGE);
    }
}
