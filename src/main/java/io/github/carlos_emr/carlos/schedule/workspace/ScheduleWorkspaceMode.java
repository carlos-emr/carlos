/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.util.Optional;

/**
 * The Schedule Workspace views (#7452), each with the widest date range one events request may ask
 * for and the security object that guards it.
 *
 * <p>The day sheet and the provider week are guarded by {@code _day}, as the legacy day page is;
 * the month view by {@code _month}, as {@code appointmentprovideradminmonth.jsp} is. The timeline is
 * the day sheet laid out horizontally, so it shares {@code _day}.</p>
 *
 * @since 2026-12-21
 */
public enum ScheduleWorkspaceMode {

    /** Providers side by side for one day. */
    DAY("day", 1, "_day"),
    /** One provider, five or seven days. */
    WEEK("week", 7, "_day"),
    /** Provider shifts and holidays for a month grid (six weeks at most). */
    MONTH("month", 42, "_month"),
    /** The day sheet with providers as rows. */
    TIMELINE("timeline", 1, "_day");

    private final String parameter;
    private final int maxDays;
    private final String securityObject;

    ScheduleWorkspaceMode(String parameter, int maxDays, String securityObject) {
        this.parameter = parameter;
        this.maxDays = maxDays;
        this.securityObject = securityObject;
    }

    /** @return the value of the {@code mode} request parameter for this view */
    public String parameter() {
        return parameter;
    }

    /** @return the most days one events request in this view may cover */
    public int maxDays() {
        return maxDays;
    }

    /** @return the security object a caller must be able to read to open this view */
    public String securityObject() {
        return securityObject;
    }

    /**
     * @param value a {@code mode} request parameter
     * @return the view it names, or empty when it names none (matched exactly, lower case)
     */
    public static Optional<ScheduleWorkspaceMode> parse(String value) {
        if (value == null) {
            return Optional.empty();
        }
        for (ScheduleWorkspaceMode mode : values()) {
            if (mode.parameter.equals(value)) {
                return Optional.of(mode);
            }
        }
        return Optional.empty();
    }
}
