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
package io.github.carlos_emr.carlos.report.gate;

/**
 * Which appointments a day sheet lists.
 *
 * @param provider_no the number of a provider, {@code _grp_} with the name of a group, or {@code *} for everybody
 * @param sdate the first day, {@code null} for tomorrow
 * @param edate the last day; new appointments are listed for the first day only
 * @param sTime the hour from which the appointments begin
 * @param eTime the hour before which they end
 * @param orderby the column by which they are sorted
 * @param rosteredStatus whether rostered patients are left out
 * @param dsmode {@code all} for all appointments, everything else for the new ones
 */
public record DaySheetForm(String provider_no, String sdate, String edate, String sTime, String eTime, String orderby,
                           boolean rosteredStatus, String dsmode) {
}
