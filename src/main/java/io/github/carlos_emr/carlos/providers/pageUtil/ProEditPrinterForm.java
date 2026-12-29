/**
 * Copyright (c) 2012- Centre de Medecine Integree
 * <p>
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
 * This software was written for
 * Centre de Medecine Integree, Saint-Laurent, Quebec, Canada to be provided
 * as part of the OSCAR McMaster EMR System
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.providers.pageUtil;

/**
 * The fields of a request to {@link ProEditPrinterController}.
 *
 * @since 2026-12-29
 */
public record ProEditPrinterForm(String defaultPrinterNameAppointmentReceipt, String defaultPrinterNamePDFEnvelope,
        String defaultPrinterNamePDFLabel, String defaultPrinterNamePDFAddressLabel,
        String defaultPrinterNamePDFChartLabel, String defaultPrinterNameClientLabLabel,
        boolean silentPrintAppointmentReceipt, boolean silentPrintPDFEnvelope, boolean silentPrintPDFLabel,
        boolean silentPrintPDFAddressLabel, boolean silentPrintPDFChartLabel, boolean silentPrintClientLabLabel) {
}
