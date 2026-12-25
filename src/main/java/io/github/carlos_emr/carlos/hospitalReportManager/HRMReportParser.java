/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import io.github.carlos_emr.carlos.hospitalReportManager.xsd.OmdCds;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.xml.bind.JAXBException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;
import javax.xml.parsers.ParserConfigurationException;
import org.xml.sax.SAXException;

/**
 * Static facade for schema-validated OntarioMD HRM 1.1.2 XML unmarshalling, contained
 * report file parsing, and clinical report date extraction.
 *
 * @since 2026-12-19
 */
public final class HRMReportParser {

    /**
     * Largest stored report that CARLOS opens or exports (64 MiB, as the CDS export). It is more than the
     * largest report accepted from HRM, because earlier versions stored larger ones.
     */
    public static final int MAX_STORED_REPORT_BYTES = 64 * 1024 * 1024;

    private static final String DATE_TIME_PATTERN = "yyyy-MM-dd HH:mm:ss";

    private HRMReportParser() {
    }

    /**
     * Resolves the clinically appropriate display timestamp string for an {@link HRMReport}:
     * prefers the first dated accompanying observation for Diagnostic Imaging and Cardio
     * Respiratory reports, falling back to the primary report event timestamp.
     *
     * @param report HRMReport parsed report (may be {@code null})
     * @return String formatted timestamp in the clinic's time zone, as the report page shows it, or {@code ""}
     */
    public static String getAppropriateDateStringFromReport(HRMReport report) {
        if (report == null) {
            return "";
        }
        Calendar resolved = null;
        String reportClass = report.getFirstReportClass();
        if (isImagingOrCardioClass(reportClass)) {
            for (HRMReport.AccompanyingObservation obs : report.getAccompanyingObservations()) {
                if (obs.observationTime() != null) {
                    resolved = obs.observationTime();
                    break;
                }
            }
        }
        if (resolved == null) {
            resolved = report.getFirstReportEventTime();
        }
        if (resolved == null) {
            return "";
        }
        return new SimpleDateFormat(DATE_TIME_PATTERN, Locale.ROOT).format(resolved.getTime());
    }

    /**
     * Reads and parses an HRM XML report file confined to {@code DOCUMENT_DIR}, returning
     * {@code null} when the location is blank, outside {@code DOCUMENT_DIR}, missing, or invalid.
     *
     * @param loggedInInfo          LoggedInInfo authenticated caller context
     * @param hrmReportFileLocation String filename or stored path of the XML report
     * @return HRMReport parsed report, or {@code null} on failure
     */
    public static HRMReport parseReport(LoggedInInfo loggedInInfo, String hrmReportFileLocation) {
        return HrmXmlReader.readAndParseFile(hrmReportFileLocation);
    }

    /**
     * Tells why {@link #parseReport} returned {@code null}: whether the stored file is there and exceeds
     * {@link #MAX_STORED_REPORT_BYTES}.
     *
     * @param hrmReportFileLocation String filename or stored path of the XML report
     * @return boolean {@code false} also when the file is missing, or lies outside {@code DOCUMENT_DIR}
     */
    public static boolean isTooLarge(String hrmReportFileLocation) {
        return HrmXmlReader.isTooLarge(hrmReportFileLocation);
    }

    /**
     * Tells whether {@link #parseReport} would find a file with content for a stored location. The file is not read.
     *
     * @param hrmReportFileLocation String filename or stored path of the XML report
     * @param documentDirectory     File the {@code DOCUMENT_DIR} to look in
     * @return boolean {@code false} also when the location is blank or lies outside the directory
     */
    public static boolean isStored(String hrmReportFileLocation, File documentDirectory) {
        return HrmXmlReader.isStored(hrmReportFileLocation, documentDirectory);
    }

    /**
     * Verifies that the OntarioMD HRM 1.1.2 JAXB context and bundled XSD schema can be
     * initialized, throwing a checked {@link IOException} otherwise.
     *
     * @throws IOException if the JAXB context or XSD schema cannot be loaded
     */
    public static void requireMessageModel() throws IOException {
        HrmXmlReader.requireMessageModel();
    }

    /**
     * Unmarshals and validates an OntarioMD HRM 1.1.2 XML stream without closing {@code input}.
     *
     * @param input InputStream XML payload stream
     * @return OmdCds unmarshalled root element
     * @throws IOException                  if reading or schema loading fails
     * @throws SAXException                 if XML parsing, XXE blocking, or schema validation fails
     * @throws ParserConfigurationException if SAX parser creation fails
     * @throws JAXBException                if JAXB unmarshalling fails
     */
    public static OmdCds unmarshal(InputStream input)
            throws IOException, SAXException, ParserConfigurationException, JAXBException {
        return HrmXmlReader.unmarshal(input);
    }

    static boolean isImagingOrCardioClass(String reportClass) {
        return "Diagnostic Imaging Report".equalsIgnoreCase(reportClass)
                || "Cardio Respiratory Report".equalsIgnoreCase(reportClass);
    }
}
