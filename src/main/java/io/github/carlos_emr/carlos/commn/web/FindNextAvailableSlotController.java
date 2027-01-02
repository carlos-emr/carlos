/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

package io.github.carlos_emr.carlos.commn.web;

import java.io.IOException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.appointment.web.NextAppointmentSearchBean;
import io.github.carlos_emr.carlos.appointment.web.NextAppointmentSearchHelper;
import io.github.carlos_emr.carlos.appointment.web.NextAppointmentSearchResult;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Finds the next free time in the schedules of some providers, for the "Appt" badge of the quick search. It searches
 * like {@code appointmentsearch.jsp}, from today and at most {@value NextAppointmentSearchHelper#MAX_DAYS_TO_SEARCH} days.
 *
 * @since 2026-03-22
 */
@Controller
public class FindNextAvailableSlotController {

    /** Which of the free times is offered, counted from 1. */
    private static final String ORDINAL_SETTING = "TARGET_SLOT_ORDINAL";
    private static final int DEFAULT_ORDINAL = 3;
    /** Whether a slot was found. */
    private static final String FOUND = "found";

    private final NextAppointmentSearchHelper schedules;

    public FindNextAvailableSlotController(NextAppointmentSearchHelper schedules) {
        this.schedules = schedules;
    }

    /** @param providerNos are divided by commas */
    @GetMapping("/demographic/FindNextAvailableSlot")
    @RequiresPrivilege("_appointment")
    public void find(@RequestParam(defaultValue = "") String providerNos, HttpServletResponse response) throws IOException {
        if (providerNos.isBlank()) {
            JsonResponseWriter.write(response, Map.of(FOUND, false, "error", "providerNos parameter is required"));
            return;
        }
        int ordinal = ordinal();
        List<NextAppointmentSearchResult> slots = Arrays.stream(providerNos.split(",")).map(String::trim)
                .filter(provider -> !provider.isEmpty()).distinct().flatMap(provider -> firstSlots(provider, ordinal).stream())
                .sorted(Comparator.comparing(NextAppointmentSearchResult::getDate)).toList();
        JsonResponseWriter.write(response, slots.isEmpty()
                ? Map.of(FOUND, false, "lookaheadDays", NextAppointmentSearchHelper.MAX_DAYS_TO_SEARCH)
                : shown(slots.get(Math.min(ordinal, slots.size()) - 1)));
    }

    private List<NextAppointmentSearchResult> firstSlots(String provider, int count) {
        NextAppointmentSearchBean search = new NextAppointmentSearchBean();
        search.setProviderNo(provider);
        search.setDayOfWeek("");
        search.setStartTimeOfDay("0");
        search.setEndTimeOfDay("24");
        search.setCode("");
        search.setNumResults(count);
        return schedules.search(search);
    }

    private static Map<String, Object> shown(NextAppointmentSearchResult slot) {
        return Map.of(FOUND, true, "year", Integer.parseInt(slot.getYear()), "month", Integer.parseInt(slot.getMonth()),
                "day", Integer.parseInt(slot.getDay()), "providerNo", slot.getProviderNo(),
                "startTime", slot.getStartTime(), "duration", slot.getDuration());
    }

    private static int ordinal() {
        String setting = CarlosProperties.getInstance().getProperty(ORDINAL_SETTING);
        if (setting == null) {
            return DEFAULT_ORDINAL;
        }
        try {
            int ordinal = Integer.parseInt(setting.trim());
            if (ordinal >= 1) {
                return ordinal;
            }
        } catch (NumberFormatException _) {
            // Reported below, like a number that is too low.
        }
        String shown = LogSafe.sanitize(setting);
        MiscUtils.getLogger().warn("{}={} is not a number from 1; {} is used", ORDINAL_SETTING, shown, DEFAULT_ORDINAL);
        return DEFAULT_ORDINAL;
    }
}
