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
 * Modifications by CARLOS Contributors, 2026: rewritten from AddTickler2Action.java.
 */

package io.github.carlos_emr.carlos.tickler.pageUtil;

import java.util.List;

/**
 * The same tickler for several patients.
 *
 * @param demo       the patients
 * @param status     the letter that is stored: C is completed, D deleted, everything else active
 * @param date       the day of the service; today if it is missing
 * @param priority   High or Low; everything else is normal
 * @param assignedTo the provider who has to do it; the user if it is missing
 */
public record TicklersForPatientsForm(List<Integer> demo, String message, String status, String date, String priority,
                                      String assignedTo) {
}
