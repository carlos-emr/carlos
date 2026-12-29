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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn.hl7.v2;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;

import io.github.carlos_emr.CarlosProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link HL7A04Data#save()}, the create-only A04 file writer.
 *
 * <p>Drives the happy path (message persisted to the configured build directory and the writer
 * closed) and collision behaviour against an existing file. The message/fileName fields are
 * populated internally from demographic data in production, so they are set reflectively here to
 * isolate the writer.</p>
 *
 * @since 2026-06-01
 */
@Tag("unit")
@Tag("fast")
@DisplayName("HL7A04Data.save")
class HL7A04DataSaveUnitTest {

    @TempDir
    Path tempDir;

    private static void setField(HL7A04Data target, String name, Object value) throws Exception {
        Field f = HL7A04Data.class.getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, value);
    }

    @Test
    @DisplayName("should write the HL7 message to the build directory and return true")
    void shouldWriteMessageToBuildDirectory_whenSaved() throws Exception {
        try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
            CarlosProperties props = mock(CarlosProperties.class);
            propsMock.when(CarlosProperties::getInstance).thenReturn(props);
            when(props.getHL7A04BuildDirectory()).thenReturn(tempDir.toString() + "/");

            HL7A04Data data = new HL7A04Data();
            String message = "MSH|^~\\&|CARLOS|FAC|RECV|DEST|20260601||ADT^A04|1|P|2.3";
            setField(data, "message", message);
            setField(data, "fileName", "a04_test.txt");

            boolean result = data.save();

            assertThat(result).isTrue();
            Path written = tempDir.resolve("a04_test.txt");
            assertThat(written).exists();
            assertThat(Files.readString(written)).isEqualTo(message);
        }
    }

    @Test
    @DisplayName("should refuse a filename collision and preserve the old A04 file")
    void shouldRefuseToOverwrite_whenFileAlreadyExists() throws Exception {
        try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
            CarlosProperties props = mock(CarlosProperties.class);
            propsMock.when(CarlosProperties::getInstance).thenReturn(props);
            when(props.getHL7A04BuildDirectory()).thenReturn(tempDir.toString() + "/");

            Path target = tempDir.resolve("append_test.txt");
            Files.writeString(target, "EXISTING\n");

            HL7A04Data data = new HL7A04Data();
            setField(data, "message", "APPENDED");
            setField(data, "fileName", "append_test.txt");

            assertThat(data.save()).isFalse();
            assertThat(Files.readString(target)).isEqualTo("EXISTING\n");
        }
    }

    @Test
    @DisplayName("same-second A04 records preserve names and 24-hour times in distinct UTF-8 files")
    void shouldEmitDistinctFiles_whenVisitsAreSimultaneous() throws Exception {
        try (MockedStatic<CarlosProperties> properties = mockStatic(CarlosProperties.class)) {
            CarlosProperties props = mock(CarlosProperties.class);
            properties.when(CarlosProperties::getInstance).thenReturn(props);
            when(props.getHL7A04BuildDirectory()).thenReturn(tempDir.toString());
            var visit = mock(io.github.carlos_emr.carlos.appt.ApptData.class);
            when(visit.getProviderNo()).thenReturn("7");
            when(visit.getProviderLastName()).thenReturn("Côté");
            when(visit.getProviderFirstName()).thenReturn("Renée");
            when(visit.getAppointment_date()).thenReturn("2026-02-03");
            when(visit.getStart_time()).thenReturn("15:45:00");
            var data = new HL7A04Data();
            setField(data, "demoData", new String[]{"1", "Patient", "Test", "19800101", "F", "Chart"});
            data.setAppData(visit);
            var time = java.time.LocalDateTime.of(2026, 2, 3, 15, 45, 12);
            var ids = new java.util.HashSet<String>();
            for (int i = 0; i < 2; i++) {
                data.generateA04MessageGuelph(time);
                String message = data.getA04Message();
                String[] header = message.split("\\r")[0].split("\\|");
                assertThat(header[6]).isEqualTo("20260203154512");
                assertThat(ids.add(header[9])).isTrue();
                assertThat(message).contains("7^Côté^Renée", "202602031545");
                assertThat(data.save()).isTrue();
                assertThat(Files.readString(tempDir.resolve(header[9] + ".txt"))).isEqualTo(message);
            }
            data.generateA04MessageGuelph(time.toLocalDate().atStartOfDay());
            assertThat(data.getA04Message()).contains("|20260203000000|");
            data.generateA04MessageGuelph();
            assertThat(data.getA04Message()).contains("7^Côté^Renée");
        }
    }

    @Test
    @DisplayName("should preserve a '+' (timezone offset) in the generated A04 filename")
    void shouldPreservePlusInFilename_whenTimezoneFormatted() throws Exception {
        try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
            CarlosProperties props = mock(CarlosProperties.class);
            propsMock.when(CarlosProperties::getInstance).thenReturn(props);
            when(props.getHL7A04BuildDirectory()).thenReturn(tempDir.toString() + "/");

            HL7A04Data data = new HL7A04Data();
            setField(data, "message", "MSH|^~\\&|CARLOS");
            // Existing exports can include an RFC-822 time zone in the identifier.
            // user-input sanitizer that would strip the '+' and diverge from the MSH control ID.
            setField(data, "fileName", "20260601120000.123+0000.txt");

            assertThat(data.save()).isTrue();
            assertThat(tempDir.resolve("20260601120000.123+0000.txt")).exists();
        }
    }

    @Test
    void shouldReportWriteOutcome_whenGeneratingAVisit() {
        var generator = new io.github.carlos_emr.carlos.integration.hl7.generators.HL7A04Generator();
        for (boolean saved : new boolean[]{false, true}) {
            try (var records = org.mockito.Mockito.mockConstruction(HL7A04Data.class,
                    (data, context) -> when(data.save()).thenReturn(saved))) {
                assertThat(generator.generateHL7A04(null)).isEqualTo(saved);
                assertThat(records.constructed()).hasSize(1);
            }
        }
    }
}
