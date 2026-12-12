/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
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
                new LabelValueBean("First", "21"), new LabelValueBean("Second", "42")));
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
}
