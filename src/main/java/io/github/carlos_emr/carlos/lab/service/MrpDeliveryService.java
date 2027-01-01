/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.lab.service;

import java.util.ArrayList;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

/**
 * Sends a report or a document to the most responsible provider of a patient because a user asks for it. What the
 * clinic's rules send there without being asked is the work of {@link MrpRoutingService}.
 *
 * @since 2010-07-05
 */
@Service
public class MrpDeliveryService {

    /** What became of the wish. Nothing has changed but for {@link #SENT}, and perhaps for {@link #UNCONFIRMED}. */
    public enum Outcome {
        SENT,
        /** The request names no patient of the clinic, or a hospital report without a number. */
        UNKNOWN,
        /** The patient has no most responsible provider, or a number that names nobody. */
        NO_PROVIDER,
        /** The report is filed under another patient, so the provider of this one is not responsible for it. */
        OTHER_PATIENT,
        FAILED,
        /** The change was written, but the database did not confirm it. To send once more is safe. */
        UNCONFIRMED
    }

    private static final Logger logger = MiscUtils.getLogger();

    private final DemographicManager patients;
    private final ProviderDao providers;
    private final SecurityInfoManager rights;
    private final HRMDocumentToDemographicDao hospitalReports;
    private final CommonLabResultWriteService reportWrites;

    public MrpDeliveryService(DemographicManager patients, ProviderDao providers, SecurityInfoManager rights,
                              HRMDocumentToDemographicDao hospitalReports,
                              CommonLabResultWriteService reportWrites) {
        this.patients = patients;
        this.providers = providers;
        this.rights = rights;
        this.hospitalReports = hospitalReports;
        this.reportWrites = reportWrites;
    }

    /**
     * @param type one of the types of the Inbox, as in {@link LabResultData}
     * @throws SecurityException if the user may not change this hospital report
     */
    public Outcome send(LoggedInInfo user, int patientNo, String reportNo, String type) {
        Demographic patient = patients.getDemographic(user, patientNo);
        if (patient == null) {
            return Outcome.UNKNOWN;
        }
        if (LabResultData.HRM.equals(type)) {
            Integer report = HRMReportAccess.number(reportNo);
            if (report == null) {
                return Outcome.UNKNOWN;
            }
            HRMReportAccess.requireWrite(rights, hospitalReports, user, report);
            // A document may still go to the provider of the patient whose name is only typed on its page.
            if (!HRMReportAccess.isFiledTo(hospitalReports, report, patient.getDemographicNo())) {
                return Outcome.OTHER_PATIENT;
            }
        }
        // A number that names nobody comes from an import or was typed. Sent there, the report would leave the list of
        // the unclaimed ones and be in nobody's Inbox.
        String provider = patient.getProviderNo();
        if (StringUtils.isBlank(provider) || !providers.providerExists(provider)) {
            return Outcome.NO_PROVIDER;
        }
        return route(new String[] {reportNo, type}, provider, patient.getDemographicNo(), user);
    }

    /** The access to a hospital report and its patient are looked at once more there, when its row is locked. */
    private Outcome route(String[] report, String provider, int patientNo, LoggedInInfo user) {
        try {
            var reports = new ArrayList<String[]>();
            reports.add(report);
            return reportWrites.sendToPatientMrp(reports, provider, patientNo, user)
                    ? Outcome.SENT : Outcome.FAILED;
        } catch (HRMReportAccess.NotFiledToPatientException | LabAssignmentReviewService.Changed _) {
            return Outcome.OTHER_PATIENT;
        } catch (CommonLabResultData.RoutingNotConfirmedException unconfirmed) {
            logger.error("It is not certain that the most responsible provider got the report: {}",
                    LogSafe.exceptionTrace(unconfirmed));
            return Outcome.UNCONFIRMED;
        }
    }
}
