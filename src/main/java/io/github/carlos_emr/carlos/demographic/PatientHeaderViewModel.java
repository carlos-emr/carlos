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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/share/templates/patient.jspf.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic;

/**
 * View model for the shared flowsheet patient header fragment ({@code WEB-INF/jsp/share/templates/patient.jspf}).
 *
 * @param demographicEditUrl String application-relative edit URL built with {@code LocalAddress}
 * @param lastName           String patient last name
 * @param firstName          String patient first name
 * @param title              String patient title, empty if absent
 * @param alert              String patient alert text, empty if absent
 * @param formattedDob       String formatted date of birth
 * @param ageInYears         int patient age in years
 * @param sexDesc            String patient sex description
 * @param hin                String patient health insurance number
 * @since 2026-12-31
 */
public record PatientHeaderViewModel(String demographicEditUrl, String lastName, String firstName,
                                     String title, String alert, String formattedDob, int ageInYears,
                                     String sexDesc, String hin) {
}
