/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.appointment;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The Add and Edit Appointment pages match the posted or stored type against the clinic's appointment types.
 * {@code appointmentType.name} is nullable, and a comparison that started from the listed type's name threw for a
 * type with no name, so neither page could be drawn and no appointment could be booked or edited (review of #7019).
 * The comparisons start from the page's own value, which is never null.
 *
 * @since 2026-12-09
 */
@DisplayName("Appointment type list with a nameless type")
@Tag("unit")
@Tag("appointment")
class AppointmentTypeNullNameJspRegressionTest {

    @ParameterizedTest
    @ValueSource(strings = {"AddAppointmentViewModelAssembler.java", "EditAppointmentViewModelAssembler.java"})
    @DisplayName("should never call a method on an appointment type's name when matching it")
    void shouldCompareFromThePagesOwnValue_forATypeWithNoName(String assembler) throws IOException {
        String source = Files.readString(
                Path.of("src/main/java/io/github/carlos_emr/carlos/appointment/web", assembler),
                StandardCharsets.UTF_8);

        assertThat(source).doesNotContainPattern("(listed|type|types\\.get\\(j\\))\\.getName\\(\\)\\.equals");
    }

    @ParameterizedTest
    @ValueSource(strings = {"AddAppointmentViewModelAssembler.java", "EditAppointmentViewModelAssembler.java"})
    @DisplayName("should match the posted or stored type ignoring case, from a value that is never null")
    void shouldMatchTheTypeIgnoringCase_fromANonNullValue(String assembler) throws IOException {
        String source = Files.readString(
                Path.of("src/main/java/io/github/carlos_emr/carlos/appointment/web", assembler),
                StandardCharsets.UTF_8);

        if ("AddAppointmentViewModelAssembler.java".equals(assembler)) {
            assertThat(source).contains("String postedType = StringUtils.trimToEmpty(request.getParameter(\"type\"));")
                    .contains("postedTypeListed |= postedType.equalsIgnoreCase(listed.getName());")
                    .contains("postedType.equalsIgnoreCase(type.getName())");
        } else {
            assertThat(source).contains("String currentType = StringUtils.defaultString(")
                    .contains("currentTypeListed |= currentType.equalsIgnoreCase(type.getName());")
                    .contains("currentType.equalsIgnoreCase(type.getName())");
        }
    }
}
