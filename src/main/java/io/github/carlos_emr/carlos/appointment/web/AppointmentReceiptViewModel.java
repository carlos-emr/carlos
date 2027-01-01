/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Copyright (c) 2012- Centre de Medecine Integree
 *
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
 * This software was written for
 * Centre de Medecine Integree, Saint-Laurent, Quebec, Canada to be provided
 * as part of the OSCAR McMaster EMR System
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/appointment/printappointment.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.appointment.web;

/**
 * Prepared display values for the appointment receipt wrapper page ({@code printappointment.jsp}).
 *
 * @param defaultPrinterName default receipt printer configured for the signed-in provider, or empty string
 * @param silentPrint        whether silent printing is enabled for the default receipt printer
 * @param appointmentNo      appointment identifier passed through to the receipt PDF endpoint
 * @since 2027-01-01
 */
public record AppointmentReceiptViewModel(
        String defaultPrinterName,
        boolean silentPrint,
        String appointmentNo) {
}
