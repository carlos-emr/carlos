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
package io.github.carlos_emr.carlos.encounter.data;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.util.LabelValueBean;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("encounter")
class EctProgramUnitTest {
    @Test
    void shouldUseClinicIndexWithoutLookingUpMembership_whenProgramsAreOff() {
        var manager = mock(EctProgramManager.class);
        var config = mock(CarlosProperties.class);
        try (var properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(config);
            assertThat(new EctProgram(null).getProgram("provider")).isEqualTo("0");
            assertThat(EctProgram.programFor(manager, "provider")).isEqualTo("0");
            verifyNoInteractions(manager);
        }
    }

    @ParameterizedTest
    @CsvSource({"42,42", "99,21"})
    void shouldFileEformAndChartNotesTogether_whenProgramsAreEnabled(int preferred, String expected) {
        var manager = mock(EctProgramManager.class);
        when(manager.getProgramBeans("provider", null)).thenReturn(List.of(
                new LabelValueBean("Second", "42"), new LabelValueBean("First", "21")));
        when(manager.getDefaultProgramId("provider")).thenReturn(preferred);
        var config = mock(CarlosProperties.class);
        when(config.isProgramsEnabled()).thenReturn(true);
        try (var properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(config);
            var chart = new EctProgram(null) {
                @Override public EctProgramManager getEctProgramManager() { return manager; }
            };
            assertThat(chart.getProgram("provider")).isEqualTo(expected);
            assertThat(EctProgram.programFor(manager, "provider")).isEqualTo(expected);
            assertThat(EctProgram.programFor(manager, "other")).isEqualTo("0");
        }
    }

    @Test
    void shouldCheckTheCapturedProgramWithoutChangingPreferences_whenMembershipChanges() {
        var session = new org.springframework.mock.web.MockHttpSession();
        var manager = mock(EctProgramManager.class);
        var context = mock(org.springframework.web.context.WebApplicationContext.class);
        when(context.getBean("ectProgramManager")).thenReturn(manager);
        session.getServletContext().setAttribute(
                org.springframework.web.context.WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, context);
        var chart = new EctProgram(session);
        var config = mock(CarlosProperties.class);
        when(config.isProgramsEnabled()).thenReturn(true);
        try (var properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(config);
            var first = new LabelValueBean("First", "21");
            var second = new LabelValueBean("Second", "42");
            when(manager.getProgramBeans("provider", null)).thenReturn(List.of(
                    new LabelValueBean("No program", "0"), first, second));
            assertThat(chart.prescriptionProgram("provider")).isEqualTo("21");
            chart.requireAvailableProgram("provider", "42");
            assertThat(session.getAttribute("case_program_id")).isNull();

            when(manager.getProgramBeans("provider", null)).thenReturn(List.of(first));
            assertThatThrownBy(() -> chart.requireAvailableProgram("provider", "42")).isInstanceOf(SecurityException.class);
            assertThatThrownBy(() -> chart.requireAvailableProgram(null, "21")).isInstanceOf(SecurityException.class);
            assertThatThrownBy(() -> chart.requireAvailableProgram(" ", "21")).isInstanceOf(SecurityException.class);
            assertThatThrownBy(() -> chart.requireAvailableProgram("provider", null)).isInstanceOf(SecurityException.class);
            assertThatThrownBy(() -> chart.prescriptionProgram(null)).isInstanceOf(SecurityException.class);
            assertThat(session.getAttribute("case_program_id")).isNull();
        }
    }

    @Test
    void shouldRestrictSavedChoicesToActiveMembership_atSaveAndReadTime() {
        var session = new org.springframework.mock.web.MockHttpSession();
        var manager = mock(EctProgramManager.class);
        var chart = new EctProgram(session) {
            @Override
            public EctProgramManager getEctProgramManager() {
                return manager;
            }
        };
        var config = mock(CarlosProperties.class);
        try (var properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(config);
            org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                    chart.prescriptionProgram(" ")).isInstanceOf(SecurityException.class);
            chart.preparePreference("provider", null).run();
            chart.preparePreference("provider", new String[]{"0"}).run();
            assertThat(session.getAttribute("case_program_id")).isEqualTo("0");
            assertThat(chart.prescriptionProgram("provider")).isEqualTo("0");
            org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                    chart.preparePreference("provider", new String[]{"42"})).isInstanceOf(SecurityException.class);
            verifyNoInteractions(manager);

            when(config.isProgramsEnabled()).thenReturn(true);
            when(manager.getProgramBeans("provider", null)).thenReturn(List.of(
                    new LabelValueBean("First", "21"), new LabelValueBean("Second", "42")));
            String[] posted = {"42"};
            Runnable apply = chart.preparePreference("provider", posted);
            posted[0] = "99";
            assertThat(session.getAttribute("case_program_id")).isEqualTo("0");
            apply.run();
            assertThat(chart.prescriptionProgram("provider")).isEqualTo("42");
            for (String[] invalid : List.of(new String[]{"99"}, new String[]{"0"}, new String[]{"0042"},
                    new String[]{"21", "42"}, new String[]{"-1"}, new String[]{"x"})) {
                org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                        chart.preparePreference("provider", invalid)).isInstanceOf(SecurityException.class);
                assertThat(session.getAttribute("case_program_id")).isEqualTo("42");
            }

            when(manager.getProgramBeans("provider", null)).thenReturn(List.of(new LabelValueBean("First", "21")));
            assertThat(chart.prescriptionProgram("provider")).isEqualTo("21");
            when(manager.getProgramBeans("provider", null)).thenReturn(List.of());
            chart.preparePreference("provider", new String[]{"0"}).run();
            assertThat(session.getAttribute("case_program_id")).isEqualTo("0");
            assertThat(chart.prescriptionProgram("provider")).isEqualTo("0");
        }
    }
}
