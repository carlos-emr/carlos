/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.chartspace;

/**
 * What every request for the data of a box sends besides the names of the boxes.
 *
 * @param demographicNo the patient whose chart is open
 * @param keys          the keys of the widgets that the page was given, {@code w1:<key>,w2:<key>}
 * @param appointmentNo the visit for which the chart was opened, if any
 */
public record ChartSpaceBoxForm(String demographicNo, String keys, String appointmentNo) {
}
