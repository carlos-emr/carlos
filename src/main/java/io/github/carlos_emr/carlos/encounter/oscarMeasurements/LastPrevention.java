/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements;

import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDateDTO;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException;
import io.github.carlos_emr.carlos.prevention.dto.PreventionSourceUnavailableException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.text.MessageFormat;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;

/**
 * When a patient last had one vaccine or screening test, as a flowsheet reminder needs it.
 *
 * <p>Only doses given count. A refusal, an ineligible patient and a "never remind" entry leave the
 * reminder in place, and its text says that such entries are all there is.</p>
 *
 * @param messageKey the {@code oscarResources} text that says what the preventions show
 * @param months whole months since the last dated dose, or -1 when there is none
 */
record LastPrevention(String messageKey, int months) {

    /**
     * Reads the patient's preventions of one type through the lookup the flowsheet row uses, which
     * also finds records stored under an earlier name of the type.
     */
    static LastPrevention read(LoggedInInfo loggedInInfo, String preventionType, String demographicNo) {
        List<Map<String, Object>> records;
        try {
            records = PreventionData.getPreventionData(loggedInInfo, preventionType, Integer.valueOf(demographicNo));
        } catch (PreventionSourceUnavailableException | PreventionDatePrecisionException unreadable) {
            return new LastPrevention("flowsheet.prevention.unreadable", -1);
        }
        if (records.isEmpty()) {
            return new LastPrevention("flowsheet.prevention.none", -1);
        }
        boolean given = false;
        LocalDate last = null;
        for (Map<String, Object> dose : records) {
            if (!Boolean.TRUE.equals(dose.get("complete"))) {
                continue;
            }
            given = true;
            // A dose known by month or year only counts from its first day, so that the reminder
            // comes back early rather than late.
            String day = ((PreventionDateDTO) dose.get("prevention_date_info")).getIntervalStart();
            if (day != null && (last == null || LocalDate.parse(day).isAfter(last))) {
                last = LocalDate.parse(day);
            }
        }
        if (last == null) {
            return new LastPrevention(given ? "flowsheet.prevention.undated" : "flowsheet.prevention.notGiven", -1);
        }
        return new LastPrevention("flowsheet.prevention.monthsAgo",
                (int) Math.max(0, ChronoUnit.MONTHS.between(last, LocalDate.now())));
    }

    /** What the preventions show, to follow the item's name in a reminder. */
    String message(Locale locale) {
        String text = ResourceBundle.getBundle("oscarResources", locale).getString(messageKey);
        return new MessageFormat(text, locale).format(new Object[]{months});
    }
}
