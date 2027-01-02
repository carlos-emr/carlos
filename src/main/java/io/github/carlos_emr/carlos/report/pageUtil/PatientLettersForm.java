/**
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
 */

package io.github.carlos_emr.carlos.report.pageUtil;

import java.util.List;

/**
 * The patients of a batch of letters, the template, and what is recorded in the charts beside the letters.
 *
 * @param demos the numbers of the patients whose box is ticked
 * @param reportLetter the number of the template
 * @param addFollowUp {@code ON} to record the letter as a measurement as well
 * @param followupType the kind of that measurement
 * @param message the comment of that measurement
 */
public record PatientLettersForm(List<String> demos, String reportLetter, String addFollowUp, String followupType,
        String followupValue, String message) {

    public PatientLettersForm {
        demos = demos == null ? List.of() : List.copyOf(demos);
    }

    public boolean isFollowUpWanted() {
        return "ON".equals(addFollowUp);
    }
}
