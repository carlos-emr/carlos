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
package io.github.carlos_emr.carlos.provider.web;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.UnaryOperator;

import io.github.carlos_emr.carlos.commn.model.UserProperty;

/**
 * The printer of a provider for each kind of printout, and whether it prints without a dialog.
 *
 * @since 2026-12-29
 */
public record PrintersForm(String defaultPrinterNameAppointmentReceipt, String defaultPrinterNamePDFEnvelope,
        String defaultPrinterNamePDFLabel, String defaultPrinterNamePDFAddressLabel,
        String defaultPrinterNamePDFChartLabel, String defaultPrinterNameClientLabLabel,
        boolean silentPrintAppointmentReceipt, boolean silentPrintPDFEnvelope, boolean silentPrintPDFLabel,
        boolean silentPrintPDFAddressLabel, boolean silentPrintPDFChartLabel, boolean silentPrintClientLabLabel) {

    /**
     * The form that shows what is stored.
     *
     * @param stored gives the value of a setting, or {@code null} if there is none
     */
    static PrintersForm of(UnaryOperator<String> stored) {
        return new PrintersForm(
                stored.apply(UserProperty.DEFAULT_PRINTER_APPOINTMENT_RECEIPT),
                stored.apply(UserProperty.DEFAULT_PRINTER_PDF_ENVELOPE),
                stored.apply(UserProperty.DEFAULT_PRINTER_PDF_LABEL),
                stored.apply(UserProperty.DEFAULT_PRINTER_PDF_ADDRESS_LABEL),
                stored.apply(UserProperty.DEFAULT_PRINTER_PDF_CHART_LABEL),
                stored.apply(UserProperty.DEFAULT_PRINTER_CLIENT_LAB_LABEL),
                "yes".equals(stored.apply(UserProperty.DEFAULT_PRINTER_APPOINTMENT_RECEIPT_SILENT_PRINT)),
                "yes".equals(stored.apply(UserProperty.DEFAULT_PRINTER_PDF_ENVELOPE_SILENT_PRINT)),
                "yes".equals(stored.apply(UserProperty.DEFAULT_PRINTER_PDF_LABEL_SILENT_PRINT)),
                "yes".equals(stored.apply(UserProperty.DEFAULT_PRINTER_PDF_ADDRESS_LABEL_SILENT_PRINT)),
                "yes".equals(stored.apply(UserProperty.DEFAULT_PRINTER_PDF_CHART_LABEL_SILENT_PRINT)),
                "yes".equals(stored.apply(UserProperty.DEFAULT_PRINTER_CLIENT_LAB_LABEL_SILENT_PRINT)));
    }

    /** The settings to store, by their names. */
    Map<String, String> settings() {
        Map<String, String> settings = new LinkedHashMap<>();
        settings.put(UserProperty.DEFAULT_PRINTER_APPOINTMENT_RECEIPT, defaultPrinterNameAppointmentReceipt);
        settings.put(UserProperty.DEFAULT_PRINTER_PDF_ENVELOPE, defaultPrinterNamePDFEnvelope);
        settings.put(UserProperty.DEFAULT_PRINTER_PDF_LABEL, defaultPrinterNamePDFLabel);
        settings.put(UserProperty.DEFAULT_PRINTER_PDF_ADDRESS_LABEL, defaultPrinterNamePDFAddressLabel);
        settings.put(UserProperty.DEFAULT_PRINTER_PDF_CHART_LABEL, defaultPrinterNamePDFChartLabel);
        settings.put(UserProperty.DEFAULT_PRINTER_CLIENT_LAB_LABEL, defaultPrinterNameClientLabLabel);
        settings.put(UserProperty.DEFAULT_PRINTER_APPOINTMENT_RECEIPT_SILENT_PRINT, yesOrNo(silentPrintAppointmentReceipt));
        settings.put(UserProperty.DEFAULT_PRINTER_PDF_ENVELOPE_SILENT_PRINT, yesOrNo(silentPrintPDFEnvelope));
        settings.put(UserProperty.DEFAULT_PRINTER_PDF_LABEL_SILENT_PRINT, yesOrNo(silentPrintPDFLabel));
        settings.put(UserProperty.DEFAULT_PRINTER_PDF_ADDRESS_LABEL_SILENT_PRINT, yesOrNo(silentPrintPDFAddressLabel));
        settings.put(UserProperty.DEFAULT_PRINTER_PDF_CHART_LABEL_SILENT_PRINT, yesOrNo(silentPrintPDFChartLabel));
        settings.put(UserProperty.DEFAULT_PRINTER_CLIENT_LAB_LABEL_SILENT_PRINT, yesOrNo(silentPrintClientLabLabel));
        return settings;
    }

    private static String yesOrNo(boolean ticked) {
        return ticked ? "yes" : "no";
    }
}
