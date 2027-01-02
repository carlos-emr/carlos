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
 */

package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import java.text.SimpleDateFormat;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.tickler.TicklerCreator;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.LegacyReadResult;
import org.springframework.stereotype.Service;

@Service
public class CDMReminderHlp {

    /**
     * The whole text of a reminder of this job, the only mark that tells it from a tickler of a user: it is made in
     * the name of the patient's doctor, and it may have been handed to anybody.
     */
    private static final Pattern REMINDER_TEXT =
            Pattern.compile("SERVICE CODE (?<code>\\S+) - (?:Last Billed On: \\S+|Never billed for this patient)");

    /** The services are paid once in twelve months, so a reminder that a user completed is made again after a year. */
    private static final int DAYS_OF_A_PERIOD = 365;

    private final DxresearchDAO dxresearchDao;
    private final TicklerCreator ticklerCreator;

    /**
     * Creates the chronic-disease reminder helper with its required collaborators.
     *
     * @param dxresearchDao DxresearchDAO DAO for active chronic-disease patient lookups
     * @param ticklerCreator TicklerCreator helper for creating and resolving reminder ticklers
     */
    public CDMReminderHlp(DxresearchDAO dxresearchDao, TicklerCreator ticklerCreator) {
        this.dxresearchDao = dxresearchDao;
        this.ticklerCreator = ticklerCreator;
    }

    private record PatientService(String patientNo, String serviceCode) {}

    /** A reminder that is due now. It is made in the name of the patient's doctor and assigned to that doctor. */
    private record Reminder(String patientNo, String doctorNo, String text) {
        static Reminder of(Tickler tickler) {
            return new Reminder(String.valueOf(tickler.getDemographicNo()), tickler.getCreator(), tickler.getMessage());
        }
    }

    private String[] createCDMCodeArray(List<String[]> codes) {
        String[] ret = new String[codes.size()];
        for (int i = 0; i < codes.size(); i++) {
            String[] row = codes.get(i);
            ret[i] = row[0];
        }
        return ret;
    }


    /**
     * Brings the chronic-disease billing reminders up to date: closes those that are no longer right, and makes one
     * where the yearly service of a configured disease is due and has none. This runs every few minutes, so a
     * reminder that is still right must stay the row it is: a user may have it open or have handed it to a colleague.
     * For the same reason one that a user completed stays silent for a year, or until the service was billed and is
     * due again.
     *
     * @param loggedInInfo LoggedInInfo the caller the ticklers are closed and made as
     * @param providerNo String the provider number of that caller
     * @param alertCodes String[] the diagnostic codes to remind of, as configured in {@code CDM_ALERTS}
     */
    public void manageCDMTicklers(LoggedInInfo loggedInInfo, String providerNo, String[] alertCodes) throws Exception {
        //get all demographics with a problem that falls within CDM category
        TicklerCreator crt = this.ticklerCreator;
        ServiceCodeValidationLogic lgc = new ServiceCodeValidationLogic();
        List cdmServiceCodes = lgc.getCDMCodes();
        Set<String> configuredCodes = Arrays.stream(alertCodes).map(String::trim).collect(Collectors.toSet());

        final String remString = "SERVICE CODE";
        // Every chronic disease, not only the configured ones: a reminder of a disease that was taken out of the
        // setting still has to be closed.
        List cdmPatients = this.getCDMPatients(createCDMCodeArray(cdmServiceCodes));
        List cdmPatientNos = extractPatientNos(cdmPatients);
        Set<Reminder> due = new LinkedHashSet<>();
        Set<PatientService> unreadable = new HashSet<>();

        for (Iterator iter = cdmPatients.iterator(); iter.hasNext(); ) {
            MiscUtils.checkShutdownSignaled();

            String[] dxRecord = (String[]) iter.next();
            String demoNo = dxRecord[0];
            String provNo = dxRecord[1];
            String dxcode = dxRecord[2];
            if (!configuredCodes.contains(dxcode)) {
                continue;
            }
            for (Iterator iterb = cdmServiceCodes.iterator(); iterb.hasNext(); ) {
                String[] cdmRecord = (String[]) iterb.next();
                String cdmCode = cdmRecord[0]; //A declared cdm code
                String cdmServiceCode = cdmRecord[1]; //The associated service code for the specified cdm
                //if the specified patient has one one the specified chronic diseases
                if (cdmCode.equals(dxcode)) {
                    var history = lgc.billingHistory(demoNo, cdmServiceCode);
                    Date dateLastBilled = history.latestDate();
                    if (!history.hasBills()) {
                        String message = remString + " " + cdmServiceCode + " - Never billed for this patient";
                        due.add(new Reminder(demoNo, provNo, message));
                    } else if (dateLastBilled == null) {
                        // Leave existing reminders for this service alone until a date can be read.
                        unreadable.add(new PatientService(demoNo, cdmServiceCode));
                    } else if (ConversionUtils.toDays(System.currentTimeMillis() - dateLastBilled.getTime())
                            > DAYS_OF_A_PERIOD) {
                        // Not counted back from now: across a change of the clock that names the day after the bill
                        // for one hour of every night, and each change of the text replaces the reminder.
                        SimpleDateFormat formatter = new SimpleDateFormat("dd-MMM-yy");
                        String newfmt = formatter.format(dateLastBilled);
                        String message = remString + " " + cdmServiceCode + " - Last Billed On: " + newfmt;
                        due.add(new Reminder(demoNo, provNo, message));
                    }
                }
            }
        }

        // A tickler that only mentions a service code, or goes on after it, is somebody's own note.
        crt.resolveTicklersExcept(loggedInInfo, providerNo, cdmPatientNos, remString, tickler -> {
            var match = REMINDER_TEXT.matcher(tickler.getMessage());
            return !match.matches() || due.contains(Reminder.of(tickler))
                    || unreadable.contains(new PatientService(
                            String.valueOf(tickler.getDemographicNo()), match.group("code")));
        });
        Date periodStart = Date.from(ZonedDateTime.now().minusDays(DAYS_OF_A_PERIOD).toInstant());
        for (Reminder reminder : due) {
            MiscUtils.checkShutdownSignaled();
            if (crt.completedSince(loggedInInfo, reminder.patientNo(), reminder.text(), periodStart)) {
                continue;
            }
            crt.createTickler(loggedInInfo, reminder.patientNo(), reminder.doctorNo(), reminder.text());
        }
    }

    private List<String> extractPatientNos(List<String[]> cdmPatients) {
        ArrayList<String> cdmPatientNos = new ArrayList<String>();
        for (Iterator<String[]> iter = cdmPatients.iterator(); iter.hasNext(); ) {
            String[] item = iter.next();
            cdmPatientNos.add(item[0]);
        }
        return cdmPatientNos;
    }

    /**
     * Returns a String list of demographic numbers for patients that are associated with the
     * specified providers number and who have been diagnosed with a chronic disease
     *
     * @return ArrayList
     */
    private List<String[]> getCDMPatients(String[] codes) {
        var rows = LegacyReadResult.orNull(() -> dxresearchDao.findActiveCdmPatients(Arrays.asList(codes)));
        return rows == null ? new ArrayList<>() : rows.stream().map(row -> new String[]{
                row.demographicNo(), row.providerNo(), row.diagnosisCode()}).toList();
    }
}
