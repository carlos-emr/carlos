/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.form.FormValidator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;

import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link MeasurementText}, {@link MeasurementTypeForm}, and {@link MeasuringInstructionForm}.
 */
@Tag("unit")
@Tag("measurement")
@DisplayName("MeasurementText and form validation")
class MeasurementTextUnitTest {

    private static final Pattern ACCEPTED = Pattern.compile(MeasurementText.ACCEPTED_PATTERN);

    @Test
    void shouldMatchAcceptedCharacters_whenTextMatchesPattern() {
        assertThat(ACCEPTED.matcher("").matches()).isTrue();
        assertThat(ACCEPTED.matcher("Abc, 1.0?_").matches()).isTrue();
        assertThat(ACCEPTED.matcher("Sitting, arm level").matches()).isTrue();
    }

    @Test
    void shouldRejectDisallowedCharacters_whenTextContainsHtmlOrSymbols() {
        assertThat(ACCEPTED.matcher("FAKE <script>alert(1)</script>").matches()).isFalse();
        assertThat(ACCEPTED.matcher("FAKE desc!").matches()).isFalse();
    }

    @Test
    void shouldValidateMeasurementTypeForm_withoutEchoingRejectedValues() {
        String rawCode = "FAKE<";
        String rawDesc = "FAKE desc!";
        MeasurementTypeForm invalid = new MeasurementTypeForm(rawCode, rawDesc, "FAKE Name", "ok", "1");
        BindingResult problems = new BeanPropertyBindingResult(invalid, "measurementTypeForm");

        try (FormValidator validator = new FormValidator()) {
            validator.validate(invalid, problems);
        }

        assertThat(problems.getFieldErrors()).extracting(FieldError::getField, FieldError::getCode)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("type", "errors.invalid"),
                        org.assertj.core.groups.Tuple.tuple("typeDesc", "errors.invalid"));
        assertThat(problems.getFieldErrors()).allSatisfy(error -> assertThat(error.getRejectedValue()).isNull());
        assertThat(problems.getAllErrors().toString()).doesNotContain(rawCode).doesNotContain(rawDesc);
    }

    @Test
    void shouldValidateMeasuringInstructionForm_forMissingAndInvalidValues() {
        String rawInstruction = "FAKE <b>bad</b>";
        MeasuringInstructionForm invalid = new MeasuringInstructionForm("", rawInstruction, "1");
        BindingResult problems = new BeanPropertyBindingResult(invalid, "measuringInstructionForm");

        try (FormValidator validator = new FormValidator()) {
            validator.validate(invalid, problems);
        }

        assertThat(problems.getFieldErrors()).extracting(FieldError::getField, FieldError::getCode)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("typeDisplayName", "errors.required"),
                        org.assertj.core.groups.Tuple.tuple("measuringInstrc", "errors.invalid"));
        assertThat(problems.getFieldErrors()).allSatisfy(error -> assertThat(error.getRejectedValue()).isNull());
        assertThat(problems.getAllErrors().toString()).doesNotContain(rawInstruction);
    }

    @Test
    void shouldAcceptValidForms_whenConstraintsAreMet() {
        MeasurementTypeForm typeForm = new MeasurementTypeForm("  BP  ", "FAKE desc", "FAKE name", "", "1");
        MeasuringInstructionForm instructionForm = new MeasuringInstructionForm("FAKE name", "Sitting, arm level", "1");
        BindingResult typeProblems = new BeanPropertyBindingResult(typeForm, "measurementTypeForm");
        BindingResult instructionProblems = new BeanPropertyBindingResult(instructionForm, "measuringInstructionForm");

        try (FormValidator validator = new FormValidator()) {
            validator.validate(typeForm, typeProblems);
            validator.validate(instructionForm, instructionProblems);
        }

        assertThat(typeProblems.hasErrors()).isFalse();
        assertThat(typeForm.type()).isEqualTo("BP");
        assertThat(instructionProblems.hasErrors()).isFalse();
    }
}
