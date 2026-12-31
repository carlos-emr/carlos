/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026: rewritten from TicklerList2Action.java.
 */

package io.github.carlos_emr.carlos.tickler.pageUtil;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.commn.model.CustomFilter;

/**
 * The filter of the list of ticklers. Its search box and its order have names that no form can take; they are read by
 * {@link TicklerListController}.
 *
 * @param start  how many ticklers come before the page
 * @param length how many the page holds
 * @param mrp    the doctor of the patients
 */
public record TicklerListForm(Integer draw, Integer start, Integer length, String status, String provider, String assignee,
                              String mrp, String programId, String demographicNo, String client, String priority,
                              String startDate, String endDate) {

    private static final String ACTIVE = "A";

    /** @throws IllegalArgumentException if a day cannot be read */
    CustomFilter filter() {
        CustomFilter filter = new CustomFilter();
        filter.setStatus(status == null ? ACTIVE : status.trim());
        filter.setProvider(StringUtils.trimToEmpty(provider));
        filter.setAssignee(StringUtils.trimToEmpty(assignee));
        filter.setMrp(StringUtils.trimToEmpty(mrp));
        filter.setProgramId(StringUtils.trimToEmpty(programId));
        String patient = StringUtils.trimToEmpty(demographicNo);
        filter.setDemographicNo(patient);
        if (StringUtils.isNumeric(patient)) {
            // The list of one patient has no field for a day and shows what is due later as well.
            filter.setEndDate(null);
        }
        filter.setClient(StringUtils.trimToEmpty(client));
        filter.setPriority(StringUtils.trimToEmpty(priority));
        if (StringUtils.isNotBlank(startDate)) {
            filter.setStartDateWeb(startDate.trim());
        }
        if (StringUtils.isNotBlank(endDate)) {
            filter.setEndDateWeb(endDate.trim());
        }
        return filter;
    }
}
