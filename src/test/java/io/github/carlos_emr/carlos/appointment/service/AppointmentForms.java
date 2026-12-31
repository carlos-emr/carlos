/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.appointment.service;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.appointment.web.AppointmentForm;
import io.github.carlos_emr.carlos.appointment.web.RecurrenceForm;
import java.util.Map;

/** The forms of the appointment pages from the values of a request: a missing one is null, as is a number left blank. */
final class AppointmentForms {
    private static final ObjectMapper VALUES = new ObjectMapper().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    private AppointmentForms() {
    }

    static AppointmentForm of(Map<String, String> values) {
        return VALUES.convertValue(values, AppointmentForm.class);
    }

    static RecurrenceForm recurrence(Map<String, String> values) {
        return VALUES.convertValue(values, RecurrenceForm.class);
    }
}
