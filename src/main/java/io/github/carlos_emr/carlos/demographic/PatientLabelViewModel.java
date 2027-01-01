/**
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: derived from
 * WEB-INF/jsp/demographic/printAddressLabel.jsp,
 * WEB-INF/jsp/demographic/printClientLabLabel.jsp,
 * WEB-INF/jsp/demographic/printDemoChartLabel.jsp,
 * WEB-INF/jsp/demographic/printDemoLabel.jsp, and
 * WEB-INF/jsp/demographic/printEnvelope.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic;

/**
 * Immutable view model for the patient label and envelope preview windows.
 *
 * @param defaultPrinterName String configured printer name for the current provider, or empty when unset
 * @param silentPrint        boolean {@code true} when silent printing is enabled for the label
 * @param pdfUrl             String encoded URL for the embedded PDF frame
 * @since 2027-01-01
 */
public record PatientLabelViewModel(String defaultPrinterName, boolean silentPrint, String pdfUrl) {

    /**
     * Returns whether a non-empty default printer name is configured.
     *
     * @return boolean {@code true} when {@link #defaultPrinterName()} is non-null and non-empty
     */
    public boolean hasDefaultPrinter() {
        return defaultPrinterName != null && !defaultPrinterName.isEmpty();
    }
}
