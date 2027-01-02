/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Size;

/**
 * What the user chose above the schedule. A choice that is not sent stays as it is.
 *
 * @param group a value of the list of views
 * @param site  the name of a site; {@code none} or nothing for all
 * @since 2026-12-31
 */
public record ScheduleContextForm(@Size(max = MAX_LENGTH) String group, @Size(max = MAX_LENGTH) String site) {

    private static final int MAX_LENGTH = 255;

    @AssertTrue
    public boolean isChoice() {
        return group != null || site != null;
    }
}
