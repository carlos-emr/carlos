/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

/**
 * A click on the status of a visit: the visit as the page drew it.
 *
 * @param providerNo    the column in which it stood
 * @param editVersion   its version
 * @param currentStatus the status that it showed
 * @param nextStatus    the status that the page offered
 * @since 2026-12-31
 */
public record ScheduleStatusForm(
        @NotNull @Positive Integer appointmentNo,
        @NotNull @Pattern(regexp = ScheduleMoveValidator.PROVIDER_NO_RULE) String providerNo,
        @NotNull @Pattern(regexp = ScheduleMoveValidator.VERSION_RULE) String editVersion,
        @NotNull @Pattern(regexp = STATUS) String currentStatus,
        @NotNull @Pattern(regexp = STATUS) String nextStatus) {

    /** A letter, and behind it the letter of a mark such as "signed". */
    private static final String STATUS = "[a-zA-Z]{1,2}";
}
