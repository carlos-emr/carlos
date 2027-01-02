/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.provider.web;

import java.util.regex.Pattern;

import org.springframework.web.bind.annotation.BindParam;

/**
 * What the schedule shows when the Preferences page is opened from it. The page offers these values instead of the stored
 * ones. A value that cannot be one is passed over.
 *
 * @since 2026-12-31
 */
public record ScheduleShownForm(@BindParam("start_hour") String startHour, @BindParam("end_hour") String endHour,
        @BindParam("every_min") String everyMin, @BindParam("mygroup_no") String groupNo) {

    private static final Pattern HOUR = Pattern.compile("\\d|1\\d|2[0-3]");
    private static final Pattern PERIOD = Pattern.compile("[1-9]\\d*+");
    private static final Pattern GROUP = Pattern.compile("\\d++");

    String startHourOr(Object stored) {
        return shownOr(startHour, HOUR, stored);
    }

    String endHourOr(Object stored) {
        return shownOr(endHour, HOUR, stored);
    }

    String everyMinOr(Object stored) {
        return shownOr(everyMin, PERIOD, stored);
    }

    String groupNoOr(Object stored) {
        return shownOr(groupNo, GROUP, stored);
    }

    private static String shownOr(String shown, Pattern allowed, Object stored) {
        return shown != null && allowed.matcher(shown).matches() ? shown : String.valueOf(stored);
    }
}
