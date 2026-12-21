/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrSearchDefaultCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchDefault;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchMode;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSearchValidator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Which period the DHDR page opens with (DHDR02.03): the user's own default, else the clinic's,
 * else the standard 120 days; and how a user's default is saved as a preference.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrSearchDefaultResolverUnitTest {

    private static final String PROVIDER = "999998";
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private static final DhdrSearchDefault CLINIC = new DhdrSearchDefault(DhdrSearchMode.DAYS_BACK, 365, null, null);

    private final UserPropertyDAO properties = mock(UserPropertyDAO.class);
    private final DhdrSearchDefaultResolver resolver =
            new DhdrSearchDefaultResolver(properties, new DhdrSearchValidator());

    private void stored(String value) {
        UserProperty property = new UserProperty();
        property.setName(DhdrSearchDefaultResolver.PROPERTY_NAME);
        property.setValue(value);
        when(properties.getProp(PROVIDER, DhdrSearchDefaultResolver.PROPERTY_NAME)).thenReturn(property);
    }

    @Test
    @DisplayName("should use the user's own default before the clinic's")
    void shouldPreferUserDefault_overClinicDefault() {
        stored("ALL_EVENTS");

        assertThat(resolver.resolve(PROVIDER, CLINIC, TODAY).mode()).isEqualTo(DhdrSearchMode.ALL_EVENTS);
    }

    @Test
    @DisplayName("should use the clinic's default when the user has none")
    void shouldUseClinicDefault_whenUserHasNone() {
        assertThat(resolver.resolve(PROVIDER, CLINIC, TODAY)).isEqualTo(CLINIC);
    }

    @Test
    @DisplayName("should use the clinic's default when the user's stored value is unusable")
    void shouldUseClinicDefault_whenUserValueUnusable() {
        stored("DAYS_BACK:abc");

        assertThat(resolver.resolve(PROVIDER, CLINIC, TODAY)).isEqualTo(CLINIC);
    }

    @Test
    @DisplayName("should skip a stored default that no longer makes a valid search")
    void shouldSkipUserDefault_whenItFailsValidation() {
        stored("DAYS_BACK:999999");

        assertThat(resolver.resolve(PROVIDER, CLINIC, TODAY)).isEqualTo(CLINIC);
    }

    @Test
    @DisplayName("should fall back to the standard 120 days when neither default is usable")
    void shouldUseStandard_whenNoDefaultUsable() {
        DhdrSearchDefault tooLong = new DhdrSearchDefault(DhdrSearchMode.DAYS_BACK, 99_999, null, null);

        assertThat(resolver.resolve(PROVIDER, tooLong, TODAY)).isEqualTo(DhdrSearchDefault.STANDARD);
        assertThat(resolver.resolve(PROVIDER, null, TODAY)).isEqualTo(DhdrSearchDefault.STANDARD);
    }

    @Test
    @DisplayName("should not read preferences for a blank provider")
    void shouldReturnEmpty_forBlankProvider() {
        assertThat(resolver.userDefault(" ")).isEmpty();
        verifyNoInteractions(properties);
    }

    @Test
    @DisplayName("should save the default under the DHDR preference name as its stored value")
    void shouldSaveStoredValue_forCommand() {
        DhdrSearchDefaultPersister persister = new DhdrSearchDefaultPersister(properties);

        persister.save(new DhdrSearchDefaultCommand(PROVIDER,
                new DhdrSearchDefault(DhdrSearchMode.DATE_RANGE, null, 30, 0)));

        verify(properties).saveProp(PROVIDER, DhdrSearchDefaultResolver.PROPERTY_NAME, "DATE_RANGE:30:0");
    }
}
