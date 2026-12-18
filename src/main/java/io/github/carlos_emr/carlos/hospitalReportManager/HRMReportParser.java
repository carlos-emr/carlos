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
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import javax.xml.parsers.ParserConfigurationException;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.IncomingLabRulesDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmDocumentSubClassDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.OmdCds;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.xml.bind.JAXBException;
import org.springframework.transaction.PlatformTransactionManager;
import org.xml.sax.SAXException;

/**
 * Clean-room Tier B static facade for HRM XML unmarshalling, file parsing, report date selection,
 * and subclass/provider/demographic routing.
 *
 * <p>Delegates XML validation and parsing to {@link HrmXmlMessageParser} and persistence routing
 * to {@link HrmReportRoutingService} with lazy Spring bean resolution.</p>
 *
 * @since 2026-12-18
 */
public final class HRMReportParser {

    private HRMReportParser() {
    }

    public static OmdCds unmarshal(InputStream input)
            throws IOException, SAXException, ParserConfigurationException, JAXBException {
        return HrmXmlMessageParser.unmarshal(input);
    }

    public static void requireMessageModel() throws IOException {
        HrmXmlMessageParser.requireMessageModel();
    }

    public static HRMReport parseReport(LoggedInInfo loggedInInfo, Integer hrmDocumentId) {
        if (hrmDocumentId == null) {
            return null;
        }
        HRMDocumentDao documentDao = SpringUtils.getBean(HRMDocumentDao.class);
        HRMDocument doc = documentDao.find(hrmDocumentId.intValue());
        if (doc == null) {
            return null;
        }
        return parseReport(loggedInInfo, doc.getReportFile());
    }

    public static HRMReport parseReport(LoggedInInfo loggedInInfo, String hrmReportFileLocation) {
        return parseReport(loggedInInfo, hrmReportFileLocation, null);
    }

    public static HRMReport parseReport(
            LoggedInInfo loggedInInfo,
            String hrmReportFileLocation,
            List<Throwable> errors) {
        return HrmXmlMessageParser.parseReportFromLocation(hrmReportFileLocation, errors);
    }

    public static void routeReportToSubClass(HRMReport report, Integer reportId) {
        routingService().routeReportToSubClass(report, reportId);
    }

    public static String getAppropriateDateStringFromReport(HRMReport report) {
        if (report == null) {
            return "";
        }
        if (hasDatedObservation(report)) {
            return report.getAccompanyingSubclassList().get(0).get(4).toString();
        }
        Calendar eventTime = report.getFirstReportEventTime();
        return HrmReportDateFormatter.formatObservationDate(eventTime);
    }

    public static Date getAppropriateDateFromReport(HRMReport report) {
        if (report == null) {
            return null;
        }
        if (hasDatedObservation(report)) {
            return (Date) report.getAccompanyingSubclassList().get(0).get(3);
        }
        Calendar eventTime = report.getFirstReportEventTime();
        return eventTime == null ? null : eventTime.getTime();
    }

    public static boolean routeReportToProvider(HRMReport report, Integer reportId) {
        return routingService().routeReportToProvider(report, reportId);
    }

    public static void routeReportToProvider(HRMDocument originalDocument, HRMReport newReport) {
        if (originalDocument == null) {
            return;
        }
        routeReportToProvider(newReport, originalDocument.getId());
    }

    public static void routeReportToProvider(Integer reportId, String providerNo) {
        routingService().routeReportToProvider(reportId, providerNo);
    }

    public static void routeReportToDemographic(Integer reportId, Integer demographicNo) {
        routingService().routeReportToDemographic(reportId, demographicNo);
    }

    private static boolean hasDatedObservation(HRMReport report) {
        if (report == null || !HrmDisplayNameResolver.isImagingOrCardioClass(report.getFirstReportClass())) {
            return false;
        }
        List<List<Object>> observations = report.getAccompanyingSubclassList();
        if (observations == null || observations.isEmpty()) {
            return false;
        }
        List<Object> first = observations.get(0);
        return first != null
                && first.size() > 4
                && first.get(3) instanceof Date
                && first.get(4) != null;
    }

    private static HrmReportRoutingService routingService() {
        return new HrmReportRoutingService(
                () -> SpringUtils.getBean(HRMDocumentDao.class),
                () -> SpringUtils.getBean(HRMDocumentToProviderDao.class),
                () -> SpringUtils.getBean(HRMDocumentToDemographicDao.class),
                () -> SpringUtils.getBean(HrmDocumentSubClassDao.class),
                () -> SpringUtils.getBean(ProviderDao.class),
                () -> SpringUtils.getBean(IncomingLabRulesDao.class),
                () -> SpringUtils.getBean(DemographicDao.class),
                () -> SpringUtils.getBean(DemographicCustDao.class),
                () -> SpringUtils.getBean(PlatformTransactionManager.class));
    }
}
