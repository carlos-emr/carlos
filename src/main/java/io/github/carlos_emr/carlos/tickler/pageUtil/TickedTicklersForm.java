/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026.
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
