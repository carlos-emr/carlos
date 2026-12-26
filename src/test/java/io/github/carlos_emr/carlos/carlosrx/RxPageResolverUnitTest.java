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
package io.github.carlos_emr.carlos.carlosrx;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("unit")
class RxPageResolverUnitTest extends CarlosUnitTestBase {
    private static LoggedInInfo provider(String number) {
        var info = mock(LoggedInInfo.class);
        when(info.getLoggedInProviderNo()).thenReturn(number);
        return info;
    }

    @Test
    void shouldUsePersonalOptInForBothEntries_withoutAffectingAnotherProvider() {
        var dao = createAndRegisterMock(UserPropertyDAO.class);
        var choice = new UserProperty();
        choice.setValue("true");
        when(dao.getProp("999998", RxPageResolver.PROPERTY)).thenReturn(choice);

        var optedIn = provider("999998");
        assertThat(RxPageResolver.prescribe(optedIn)).isEqualTo("/carlosrx/prescribe");
        assertThat(RxPageResolver.modulePath(optedIn)).isEqualTo("/carlosrx");
        assertThat(RxPageResolver.allergies(optedIn)).isEqualTo("/carlosrx/allergies");
        assertThat(RxPageResolver.prescribe(provider("999997"))).isEqualTo("/rx/choosePatient");
        assertThat(RxPageResolver.allergies(provider("999997"))).isEqualTo("/rx/showAllergy");
        choice.setValue("false");
        assertThat(RxPageResolver.prescribe(optedIn)).isEqualTo("/rx/choosePatient");
        assertThat(RxPageResolver.modulePath(optedIn)).isEqualTo("/rx");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "TRUE", "1", "null", "yes", "false"})
    void shouldKeepLegacyRx_whenNoExplicitOptIn(String value) {
        var dao = createAndRegisterMock(UserPropertyDAO.class);
        var choice = new UserProperty();
        choice.setValue(value);
        when(dao.getProp("999998", RxPageResolver.PROPERTY)).thenReturn(choice);
        assertThat(RxPageResolver.enabled(provider("999998"))).isFalse();
    }

    @Test
    void shouldKeepLegacyRx_whenNoIdentityOrPreferenceUnavailable() {
        var dao = createAndRegisterMock(UserPropertyDAO.class);
        when(dao.getProp("999998", RxPageResolver.PROPERTY)).thenThrow(new IllegalStateException());
        assertThat(RxPageResolver.enabled(null)).isFalse();
        assertThat(RxPageResolver.enabled(provider(null))).isFalse();
        assertThat(RxPageResolver.enabled(provider(" "))).isFalse();
        assertThat(RxPageResolver.enabled(provider("999998"))).isFalse();
    }
}
