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
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.messenger.pageUtil;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link MessengerScheduleNavService}.
 *
 * @since 2026-12-31
 */
@DisplayName("MessengerScheduleNavService")
@Tag("unit")
@Tag("messenger")
class MessengerScheduleNavServiceUnitTest {

    @Test
    void shouldReturnPopupState_whenScheduleNavIsNotOne() {
        UserPropertyDAO dao = mock(UserPropertyDAO.class);
        MessengerScheduleNavService service = new MessengerScheduleNavService(dao);

        MessengerScheduleNav nav = service.resolve(null, mock(LoggedInInfo.class));

        assertThat(nav).isEqualTo(MessengerScheduleNav.POPUP);
        verifyNoInteractions(dao);
    }

    @ParameterizedTest
    @CsvSource({
            "focused, no, false",
            "tab, no, true",
            "popup, no, true",
            ", yes, true"
    })
    void shouldHideExitButtonOnlyInFocusedMode_whenScheduleNavIsActive(
            String savedMode, String legacyTab, boolean expectedShowExit) {
        UserPropertyDAO dao = mock(UserPropertyDAO.class);
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        if (savedMode != null) {
            UserProperty prop = new UserProperty();
            prop.setValue(savedMode);
            when(dao.getProp("999998", UserProperty.SCHEDULE_NAVIGATION_MODE)).thenReturn(prop);
        }
        UserProperty legacy = new UserProperty();
        legacy.setValue(legacyTab);
        when(dao.getProp("999998", UserProperty.ENCOUNTER_OPEN_IN_TAB)).thenReturn(legacy);

        MessengerScheduleNav nav = new MessengerScheduleNavService(dao).resolve("1", user);

        assertThat(nav.showScheduleNav()).isTrue();
        assertThat(nav.showExitButton()).isEqualTo(expectedShowExit);
        assertThat(nav.querySuffix()).isEqualTo("&scheduleNav=1");
        assertThat(nav.firstQuerySuffix()).isEqualTo("?scheduleNav=1");
    }
}
