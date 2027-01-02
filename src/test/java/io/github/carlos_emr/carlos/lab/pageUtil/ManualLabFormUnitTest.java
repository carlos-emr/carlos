/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.util.List;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.ObjectError;

import io.github.carlos_emr.carlos.app.mvc.form.FormValidator;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for Bean Validation rules and test-row checks on {@link ManualLabForm}.
 */
@Tag("unit")
@Tag("lab")
@DisplayName("ManualLabForm validation rules")
class ManualLabFormUnitTest {

    private static final String LAB_REQ_DATE_KEY = "oscarMDS.createLab.validation.labReqDate";
    private static final String DOB_KEY = "oscarMDS.createLab.validation.dob";
    private static final String REQUIRE_TEST_KEY = "oscarMDS.createLab.validation.requireTest";
    private static final String INVALID_TEST_KEY = "oscarMDS.createLab.validation.invalidTest";
    private static final String TEST_DATE_KEY = "oscarMDS.createLab.validation.testDate";

    private static FormValidator validator;

    @BeforeAll
    static void openValidator() {
        validator = new FormValidator();
    }

    @AfterAll
    static void closeValidator() {
        if (validator != null) {
            validator.close();
        }
    }

    private static ManualLabForm form(String requestedOn, String dob, String testCount) {
        return new ManualLabForm("CML", "ACC001", requestedOn, "B001", "FAKE-Doc", "FAKE-First",
                "FAKE copy", "FAKE-Patient", "FAKE-Given", "M", dob, "1234567890", "555-0100", testCount);
    }

    private static ManualLabTestInput testRow(int row, String id, String date, String name) {
        return new ManualLabTestInput(row, id, date, name, "FAKE description", "ST", "CODE1",
                "5.0", "mmol/L", "3.0", "7.0", "3.0-7.0", "N", "F", "N", "FAKE note");
    }

    private static BeanPropertyBindingResult validate(ManualLabForm form) {
        BeanPropertyBindingResult errors = new BeanPropertyBindingResult(form, "manualLabForm");
        validator.validate(form, errors);
        return errors;
    }

    @Test
    void shouldPassValidation_whenDatesAreValid() {
        BeanPropertyBindingResult errors = validate(form("2026-04-03 10:00", "1990-01-01", "1"));

        assertThat(errors.hasErrors()).isFalse();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "2026-04-03", "3 April 2026", "2026-02-30 10:00", "2026-04-03 10:00 extra"})
    void shouldRejectLabReqDate_whenMissingOrUnreadable(String requestedOn) {
        BeanPropertyBindingResult errors = validate(form(requestedOn, "1990-01-01", "1"));

        assertThat(errors.getFieldErrors()).isEmpty();
        assertThat(errors.getGlobalErrors()).extracting(ObjectError::getCode).containsExactly(LAB_REQ_DATE_KEY);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "1 January 1990", "1990-13-01", "2026-02-29", "1990-05-12 extra"})
    void shouldRejectDob_whenMissingOrUnreadable(String dob) {
        BeanPropertyBindingResult errors = validate(form("2026-04-03 10:00", dob, "1"));

        assertThat(errors.getFieldErrors()).isEmpty();
        assertThat(errors.getGlobalErrors()).extracting(ObjectError::getCode).containsExactly(DOB_KEY);
    }

    @Test
    void shouldReportBothDateViolationsInOrder_whenBothDatesAreInvalid() {
        BeanPropertyBindingResult errors = validate(form("invalid", "1990-02-30", "1"));

        assertThat(errors.getFieldErrors()).isEmpty();
        assertThat(errors.getGlobalErrors()).extracting(ObjectError::getCode)
                .containsExactly(LAB_REQ_DATE_KEY, DOB_KEY);
    }

    @Test
    void shouldAcceptLeapDay_whenDateIsInLeapYear() {
        BeanPropertyBindingResult errors = validate(form("2024-02-29 08:30", "2024-02-29", "1"));

        assertThat(errors.hasErrors()).isFalse();
    }

    @Test
    void shouldRefuseNonLeapDay_whenDateIsNotInLeapYear() {
        BeanPropertyBindingResult errors = validate(form("2025-02-29 08:30", "2025-02-29", "1"));

        assertThat(errors.getGlobalErrors()).extracting(ObjectError::getCode)
                .containsExactly(LAB_REQ_DATE_KEY, DOB_KEY);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"0", "abc"})
    void shouldRequireAtLeastOneTest_whenTestListIsEmpty(String testCount) {
        assertThat(form("2026-04-03 10:00", "1990-01-01", testCount).testProblems(List.of()))
                .containsExactly(REQUIRE_TEST_KEY);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "2", "abc", "-1"})
    void shouldRejectTestCount_whenCountDoesNotMatchTests(String testCount) {
        ManualLabTestInput validTest = testRow(1, "1", "2026-04-03 10:00", "Glucose");

        assertThat(form("2026-04-03 10:00", "1990-01-01", testCount).testProblems(List.of(validTest)))
                .containsExactly(INVALID_TEST_KEY);
    }

    @Test
    void shouldAllowOmittedTestCount_whenTestsAreValid() {
        ManualLabTestInput validTest = testRow(1, "1", "2026-04-03 10:00", "Glucose");

        assertThat(form("2026-04-03 10:00", "1990-01-01", null).testProblems(List.of(validTest))).isEmpty();
    }

    @Test
    void shouldReturnFirstInvalidTestProblem_whenATestRowIsInvalid() {
        ManualLabTestInput validTest = testRow(1, "1", "2026-04-03 10:00", "Glucose");
        ManualLabTestInput badDateTest = testRow(2, "2", "2026-04-03", "Hemoglobin");
        ManualLabTestInput badNameTest = testRow(3, "3", "2026-04-03 10:00", "   ");

        assertThat(form("2026-04-03 10:00", "1990-01-01", "3")
                .testProblems(List.of(validTest, badDateTest, badNameTest)))
                .containsExactly(TEST_DATE_KEY);
    }
}
