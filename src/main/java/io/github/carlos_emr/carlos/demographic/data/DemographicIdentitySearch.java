/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.demographic.data;

import java.util.List;
import java.util.Set;

/**
 * Names and birth dates to look for patients by. A list holds alternatives; an empty one asks nothing.
 *
 * @param among      Set the only patients to look at, or {@code null} for all that are not merged into another chart
 * @param lastNames  List beginnings of the last name
 * @param firstNames List beginnings of the first name
 * @param birthDates List birth dates, whole or only as far as they are known
 * @since 2026-12-25
 */
public record DemographicIdentitySearch(
        Set<Integer> among, List<String> lastNames, List<String> firstNames, List<BirthDate> birthDates) {

    /** A year, a month of it when {@code month} is given, or a day of that month when {@code day} is given too. */
    public record BirthDate(int year, Integer month, Integer day) {
    }

    /** @return boolean whether neither a name nor a birth date is asked for */
    public boolean asksNothing() {
        return lastNames.isEmpty() && firstNames.isEmpty() && birthDates.isEmpty();
    }
}
