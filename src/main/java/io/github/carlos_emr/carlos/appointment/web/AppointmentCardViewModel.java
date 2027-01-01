/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/appointment/appointmentviewrecordcard.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.appointment.web;

/**
 * Prepared display values for the printable appointment card page ({@code appointmentviewrecordcard.jsp}).
 *
 * @param showClinicLogo  whether a clinic logo file is available to render
 * @param firstLine       provider display line or saved appointment card name override
 * @param specialty       provider specialty, or empty string when unavailable
 * @param clinicAddress   clinic street address
 * @param clinicCity      clinic city
 * @param clinicProvince  clinic province
 * @param clinicPostal    clinic postal code
 * @param phone           clinic phone or saved appointment card phone override
 * @param fax             clinic fax or saved appointment card fax override
 * @param patientName     patient name stored on the appointment
 * @param appointmentDate formatted appointment date
 * @param appointmentTime formatted appointment start time
 * @since 2027-01-01
 */
public record AppointmentCardViewModel(
        boolean showClinicLogo,
        String firstLine,
        String specialty,
        String clinicAddress,
        String clinicCity,
        String clinicProvince,
        String clinicPostal,
        String phone,
        String fax,
        String patientName,
        String appointmentDate,
        String appointmentTime) {
}
