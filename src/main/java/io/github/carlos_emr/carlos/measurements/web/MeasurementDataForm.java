/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.measurements.web;

/**
 * A reading that the user typed into the measurement window of a form.
 *
 * @param instruction   how it was measured, as the window words it, such as "in kg"
 * @param dateObserved  the day, yyyy-MM-dd
 * @param appointmentNo empty when the form does not belong to an appointment
 */
public record MeasurementDataForm(String type, String value, String instruction, String dateObserved,
                                  Integer appointmentNo) {
}
