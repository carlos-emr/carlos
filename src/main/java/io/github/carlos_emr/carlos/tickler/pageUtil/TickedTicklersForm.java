/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.tickler.pageUtil;

import java.util.List;

/**
 * The ticklers ticked in a list, and what the next list needs to look the same.
 *
 * @param checkbox        the numbers of the ticked ticklers
 * @param ticklerRendered the status that each ticked row showed, see {@link TicklerRenderedStatus}
 * @param sort_column     the order of the list of a provider
 * @param sort_order      its direction
 * @param scheduleNav     1 if the list has the navigation of the schedule
 * @param demoview        the choice of patients in the list of a patient
 * @param parentAjaxId    the panel of the chart that opened the list of a patient
 * @param updateParent    whether that panel is loaded again
 */
public record TickedTicklersForm(List<String> checkbox, String ticklerRendered, String sort_column, String sort_order,
                                 String scheduleNav, String demoview, String parentAjaxId, String updateParent) {
}
