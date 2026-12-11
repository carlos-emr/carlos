/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.integration.patientportal.booking;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalSettings;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Clinic opt-in and the independent schedule policy for self-booking (#4470). */
record PortalSelfBookingSettings(Map<Selection, Set<Character>> allowedCodes,
        int leadHours, int horizonDays, int maxTimes) {

    private static final Logger LOGGER = LogManager.getLogger(PortalSelfBookingSettings.class);
    private static final String PREFIX = PortalBookingSettings.PREFIX + "self_booking.";
    private static final int MAX_SELECTIONS = 100;
    private static final Pattern ENABLED = Pattern.compile("true", Pattern.CASE_INSENSITIVE);
    private static final Pattern PROVIDER = Pattern.compile("[A-Za-z0-9][A-Za-z0-9-]{0,5}");
    private static final Pattern APPOINTMENT_TYPE = Pattern.compile("[a-z][a-z0-9_]{0,31}");
    private static final Pattern TEMPLATE_CODES = Pattern.compile("[A-Za-z0-9]{1,16}");

    record Selection(String providerNo, String appointmentType) {
        static boolean valid(String providerNo, String appointmentType) {
            return providerNo != null && PROVIDER.matcher(providerNo).matches()
                    && appointmentType != null && APPOINTMENT_TYPE.matcher(appointmentType).matches();
        }
    }

    static Optional<PortalSelfBookingSettings> fromCarlosProperties() {
        return fromProperties(CarlosProperties.getInstance()::getProperty);
    }

    /** Disable all self-booking availability when an explicit setting is invalid or incomplete. */
    static Optional<PortalSelfBookingSettings> fromProperties(Function<String, String> property) {
        if (!enabled(property.apply(PatientPortalSettings.ENABLED_KEY)) || !enabled(property.apply(PREFIX + "enabled"))) {
            return Optional.empty();
        }
        String configured = property.apply(PREFIX + "provider_types");
        if (configured == null || configured.isBlank()) {
            return Optional.empty();
        }
        String[] pairs = configured.split(",", -1);
        if (pairs.length > MAX_SELECTIONS) {
            return Optional.empty();
        }
        Map<Selection, Set<Character>> allowed = new HashMap<>();
        for (String pair : pairs) {
            String[] fields = pair.strip().split(":", -1);
            if (fields.length != 3 || !Selection.valid(fields[0], fields[1])
                    || !TEMPLATE_CODES.matcher(fields[2]).matches()) {
                return Optional.empty();
            }
            Set<Character> codes = new HashSet<>();
            for (char code : fields[2].toCharArray()) {
                codes.add(code);
            }
            if (allowed.putIfAbsent(new Selection(fields[0], fields[1]), Set.copyOf(codes)) != null) {
                return Optional.empty();
            }
        }
        try {
            int lead = bounded(property, "lead_hours", 24, 0, 24 * 30);
            int horizon = bounded(property, "horizon_days", 14, 1, PortalOfferedSlotLoader.MAX_WINDOW_DAYS);
            int count = bounded(property, "max_times", 8, 1, 32);
            return Optional.of(new PortalSelfBookingSettings(Map.copyOf(allowed), lead, horizon, count));
        } catch (IllegalArgumentException invalidLimit) {
            return Optional.empty();
        }
    }

    private static boolean enabled(String value) {
        return value != null && ENABLED.matcher(value.strip()).matches();
    }

    private static int bounded(Function<String, String> property, String name, int fallback, int min, int max) {
        String key = PREFIX + name;
        String value = property.apply(key);
        if (value == null) {
            return fallback;
        }
        try {
            int parsed = Integer.parseInt(value.strip());
            if (parsed < min || parsed > max) {
                throw new IllegalArgumentException("self-booking setting is out of range");
            }
            return parsed;
        } catch (IllegalArgumentException invalid) {
            LOGGER.warn("Invalid self-booking setting {}. Expected an integer from {} to {}.", key, min, max);
            throw invalid;
        }
    }
}
