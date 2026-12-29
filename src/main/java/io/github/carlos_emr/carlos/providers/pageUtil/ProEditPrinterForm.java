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
public class ProEditPrinterForm {

    private String defaultPrinterNameAppointmentReceipt;
    private String defaultPrinterNamePDFEnvelope;
    private String defaultPrinterNamePDFLabel;
    private String defaultPrinterNamePDFAddressLabel;
    private String defaultPrinterNamePDFChartLabel;
    private String defaultPrinterNameClientLabLabel;
    private boolean silentPrintAppointmentReceipt;
    private boolean silentPrintPDFEnvelope;
    private boolean silentPrintPDFLabel;
    private boolean silentPrintPDFAddressLabel;
    private boolean silentPrintPDFChartLabel;
    private boolean silentPrintClientLabLabel;

    public String getDefaultPrinterNameAppointmentReceipt() {
        return defaultPrinterNameAppointmentReceipt;
    }

    public void setDefaultPrinterNameAppointmentReceipt(String defaultPrinterNameAppointmentReceipt) {
        this.defaultPrinterNameAppointmentReceipt = defaultPrinterNameAppointmentReceipt;
    }

    public String getDefaultPrinterNamePDFEnvelope() {
        return defaultPrinterNamePDFEnvelope;
    }

    public void setDefaultPrinterNamePDFEnvelope(String defaultPrinterNamePDFEnvelope) {
        this.defaultPrinterNamePDFEnvelope = defaultPrinterNamePDFEnvelope;
    }

    public String getDefaultPrinterNamePDFLabel() {
        return defaultPrinterNamePDFLabel;
    }

    public void setDefaultPrinterNamePDFLabel(String defaultPrinterNamePDFLabel) {
        this.defaultPrinterNamePDFLabel = defaultPrinterNamePDFLabel;
    }

    public String getDefaultPrinterNamePDFAddressLabel() {
        return defaultPrinterNamePDFAddressLabel;
    }

    public void setDefaultPrinterNamePDFAddressLabel(String defaultPrinterNamePDFAddressLabel) {
        this.defaultPrinterNamePDFAddressLabel = defaultPrinterNamePDFAddressLabel;
    }

    public String getDefaultPrinterNamePDFChartLabel() {
        return defaultPrinterNamePDFChartLabel;
    }

    public void setDefaultPrinterNamePDFChartLabel(String defaultPrinterNamePDFChartLabel) {
        this.defaultPrinterNamePDFChartLabel = defaultPrinterNamePDFChartLabel;
    }

    public String getDefaultPrinterNameClientLabLabel() {
        return defaultPrinterNameClientLabLabel;
    }

    public void setDefaultPrinterNameClientLabLabel(String defaultPrinterNameClientLabLabel) {
        this.defaultPrinterNameClientLabLabel = defaultPrinterNameClientLabLabel;
    }

    public boolean isSilentPrintAppointmentReceipt() {
        return silentPrintAppointmentReceipt;
    }

    public void setSilentPrintAppointmentReceipt(boolean silentPrintAppointmentReceipt) {
        this.silentPrintAppointmentReceipt = silentPrintAppointmentReceipt;
    }

    public boolean isSilentPrintPDFEnvelope() {
        return silentPrintPDFEnvelope;
    }

    public void setSilentPrintPDFEnvelope(boolean silentPrintPDFEnvelope) {
        this.silentPrintPDFEnvelope = silentPrintPDFEnvelope;
    }

    public boolean isSilentPrintPDFLabel() {
        return silentPrintPDFLabel;
    }

    public void setSilentPrintPDFLabel(boolean silentPrintPDFLabel) {
        this.silentPrintPDFLabel = silentPrintPDFLabel;
    }

    public boolean isSilentPrintPDFAddressLabel() {
        return silentPrintPDFAddressLabel;
    }

    public void setSilentPrintPDFAddressLabel(boolean silentPrintPDFAddressLabel) {
        this.silentPrintPDFAddressLabel = silentPrintPDFAddressLabel;
    }

    public boolean isSilentPrintPDFChartLabel() {
        return silentPrintPDFChartLabel;
    }

    public void setSilentPrintPDFChartLabel(boolean silentPrintPDFChartLabel) {
        this.silentPrintPDFChartLabel = silentPrintPDFChartLabel;
    }

    public boolean isSilentPrintClientLabLabel() {
        return silentPrintClientLabLabel;
    }

    public void setSilentPrintClientLabLabel(boolean silentPrintClientLabLabel) {
        this.silentPrintClientLabLabel = silentPrintClientLabLabel;
    }
}
