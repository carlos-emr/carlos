/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import javax.xml.parsers.ParserConfigurationException;

import jakarta.xml.bind.JAXBException;
import org.xml.sax.SAXException;

import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.OmdCds;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Thin static Tier B facade delegating OntarioMD HRM XML unmarshalling, contained file
 * loading, and observation date resolution to {@link HrmXmlMessageParser} and
 * {@link HrmReportDateFormatter}.
 *
 * @since 2026-12-18
 */
public final class HRMReportParser {

    private HRMReportParser() {
    }

    public static void requireMessageModel() throws IOException {
        HrmXmlMessageParser.requireMessageModel();
    }

    public static OmdCds unmarshal(InputStream input)
            throws IOException, SAXException, ParserConfigurationException, JAXBException {
        return HrmXmlMessageParser.unmarshal(input);
    }

    public static HRMReport parseReport(LoggedInInfo loggedInInfo, Integer hrmDocumentId) {
        if (hrmDocumentId == null) {
            return null;
        }
        HRMDocumentDao documentDao = SpringUtils.getBean(HRMDocumentDao.class);
        if (documentDao == null) {
            return null;
        }
        HRMDocument doc = documentDao.find(hrmDocumentId);
        if (doc == null) {
            return null;
        }
        HRMReport report = parseReport(loggedInInfo, doc.getReportFile());
        if (report != null) {
            report.setHrmDocumentId(doc.getId());
            report.setHrmParentDocumentId(doc.getParentReport());
        }
        return report;
    }

    public static HRMReport parseReport(LoggedInInfo loggedInInfo, String hrmReportFileLocation) {
        return parseReport(loggedInInfo, hrmReportFileLocation, null);
    }

    public static HRMReport parseReport(
            LoggedInInfo loggedInInfo, String hrmReportFileLocation, List<Throwable> errors) {
        return HrmXmlMessageParser.parseFromFile(hrmReportFileLocation, errors);
    }

    public static String getAppropriateDateStringFromReport(HRMReport report) {
        if (report == null) {
            return "";
        }
        String reportClass = report.getFirstReportClass();
        if ("Diagnostic Imaging Report".equalsIgnoreCase(reportClass)
                || "Cardio Respiratory Report".equalsIgnoreCase(reportClass)) {
            for (List<Object> row : report.getAccompanyingSubclassList()) {
                if (row.size() >= 5 && row.get(4) instanceof String formatted && !formatted.isBlank()) {
                    return formatted;
                }
            }
        }
        return HrmReportDateFormatter.formatCalendar(report.getFirstReportEventTime());
    }
}
