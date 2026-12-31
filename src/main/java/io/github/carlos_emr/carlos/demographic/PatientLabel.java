/**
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.demographic;

import io.github.carlos_emr.carlos.commn.model.UserProperty;

/** The labels that are printed about a patient: the file of the template, and where a user keeps the printer for it. */
enum PatientLabel {
    PATIENT("label.xml", UserProperty.DEFAULT_PRINTER_PDF_LABEL, UserProperty.DEFAULT_PRINTER_PDF_LABEL_SILENT_PRINT),
    ADDRESS("Addresslabel.xml", UserProperty.DEFAULT_PRINTER_PDF_ADDRESS_LABEL,
            UserProperty.DEFAULT_PRINTER_PDF_ADDRESS_LABEL_SILENT_PRINT),
    CHART("Chartlabel.xml", UserProperty.DEFAULT_PRINTER_PDF_CHART_LABEL,
            UserProperty.DEFAULT_PRINTER_PDF_CHART_LABEL_SILENT_PRINT),
    SEXUAL_HEALTH_CLINIC("SexualHealthClinicLabel.xml", UserProperty.DEFAULT_PRINTER_PDF_CHART_LABEL,
            UserProperty.DEFAULT_PRINTER_PDF_CHART_LABEL_SILENT_PRINT),
    CLIENT_LAB("ClientLabLabel.xml", UserProperty.DEFAULT_PRINTER_CLIENT_LAB_LABEL,
            UserProperty.DEFAULT_PRINTER_CLIENT_LAB_LABEL_SILENT_PRINT);

    private final String template;
    private final String printer;
    private final String silentPrint;

    PatientLabel(String template, String printer, String silentPrint) {
        this.template = template;
        this.printer = printer;
        this.silentPrint = silentPrint;
    }

    String template() {
        return template;
    }

    /** The preference with the name of the printer. */
    String printer() {
        return printer;
    }

    /** The preference that says "yes" when the print dialog stays away. */
    String silentPrint() {
        return silentPrint;
    }
}
