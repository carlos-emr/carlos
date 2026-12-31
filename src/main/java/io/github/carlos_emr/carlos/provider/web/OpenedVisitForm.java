/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.provider.web;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import org.springframework.web.bind.annotation.BindParam;

/**
 * The visit for which a patient was opened from the schedule.
 *
 * @param page     names the page of the schedule workspace that sent it; the sheet of the day sends none
 * @param sequence the number of the click on that page
 * @since 2026-12-31
 */
public record OpenedVisitForm(
        @BindParam("appointment_no") @NotNull @Positive @Max(999_999_999) Integer appointmentNo,
        @BindParam("visitPage") @Pattern(regexp = "[0-9a-f]{32}") String page,
        @BindParam("visitSequence") @Positive @Max(999_999_999) Integer sequence) {

    @AssertTrue
    public boolean isPageCounted() {
        return (page == null) == (sequence == null);
    }
}
