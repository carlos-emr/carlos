/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * A Schedule Workspace read that passed {@link ScheduleWorkspaceRequestValidator}: who asks, which
 * view, which dates, and which providers the view is narrowed to.
 *
 * @param loggedInInfo the authenticated caller
 * @param mode         the view
 * @param start        first date shown, inclusive
 * @param end          the day after the last date shown (exclusive), always after {@code start}
 * @param zoomProvider the one provider a zoomed day sheet shows ({@code view=1&curProvider=}), or
 *                     {@code null} for the caller's group
 * @param weekProvider the provider a week view shows ({@code provider_no}); set only in
 *                     {@link ScheduleWorkspaceMode#WEEK}
 * @param viewAll      {@code true} for {@code viewall=1}: providers without a schedule that day are
 *                     shown too
 * @param allProviders {@code true} for the month view's "All providers" choice
 *                     ({@code providerview=all}); always {@code false} in the other views
 * @param locale       the first of the browser's languages CARLOS is translated into, else English: the
 *                     one the top menu is in ({@code LocaleUtils.resolveBundleLocale}); for labels and ages
 * @since 2026-12-21
 */
public record ScheduleWorkspaceRequest(LoggedInInfo loggedInInfo, ScheduleWorkspaceMode mode,
                                       LocalDate start, LocalDate end, String zoomProvider,
                                       String weekProvider, boolean viewAll, boolean allProviders,
                                       Locale locale) {

    /** @return the number of dates the request covers */
    public int days() {
        return (int) ChronoUnit.DAYS.between(start, end);
    }

    /** @return {@code true} when one provider's day sheet is zoomed */
    public boolean zoomed() {
        return zoomProvider != null;
    }

    /** @return the logged-in provider's number */
    public String providerNo() {
        return loggedInInfo.getLoggedInProviderNo();
    }
}
