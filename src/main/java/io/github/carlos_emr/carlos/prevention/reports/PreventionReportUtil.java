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


package io.github.carlos_emr.carlos.prevention.reports;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao;
import io.github.carlos_emr.carlos.prevention.pageUtil.PreventionReportDisplay;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicArchive;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

public final class PreventionReportUtil {
    /** Both an administered dose and one documented as completed elsewhere are performed doses. */
    static boolean isRecordedDose(Map<String, Object> row) {
        Object status = row.get("refused");
        return "0".equals(status) || "3".equals(status);
    }

    static boolean hasIneligibleVaccination(List<Map<String, Object>> rows) {
        return rows.stream().anyMatch(row -> "2".equals(row.get("refused")));
    }

    /** Exact dates supplied by the report reader are ISO dates, optionally followed by a time. */
    static String latestDoseDate(Stream<Map<String, Object>> rows) {
        return rows.filter(PreventionReportUtil::isRecordedDose)
                .map(row -> (String) row.get("prevention_date"))
                .filter(Objects::nonNull).max(String::compareTo).orElse("------");
    }

    /** A refusal has its own clinical date and cannot supply the last vaccination date. */
    static void showLastRecordedDose(PreventionReportDisplay row, Stream<Map<String, Object>> history, Date asOf) {
        row.lastDate = latestDoseDate(history);
        row.numMonths = "------";
        if (!"------".equals(row.lastDate)) {
            try {
                Date lastDose = new SimpleDateFormat("yyyy-MM-dd").parse(row.lastDate);
                row.numMonths = UtilDateUtilities.getNumMonths(lastDose, asOf) + " months";
            } catch (ParseException invalid) {
                logger.error("Cannot read recorded vaccination date", invalid);
            }
        }
    }

    private static Logger logger = MiscUtils.getLogger();

    /**
     * Checks whether the patient was rostered on the requested date using current and archived records.
     *
     * @param demographicManager DemographicManager authorizing the demographic read
     * @param demographicArchiveDao DemographicArchiveDao providing archived roster snapshots
     * @param loggedInInfo LoggedInInfo authorizing the demographic read
     * @param demographicId Integer patient whose periods are checked
     * @param onThisDate Date requested by the report
     * @return boolean true when the patient was rostered on that date
     */
    public static boolean wasRostered(DemographicManager demographicManager,
                                      DemographicArchiveDao demographicArchiveDao,
                                      LoggedInInfo loggedInInfo, Integer demographicId, Date onThisDate) {
        // Patient and provider numbers stay out of the log: report queries call this for every row.
        logger.debug("Checking roster history for one patient");
        Demographic demographic = demographicManager.getDemographic(loggedInInfo, demographicId);

        if (rosteredDuringThisTimeDemographic(onThisDate, demographic.getRosterDate(), demographic.getRosterTerminationDate()))
            return (true);

        List<DemographicArchive> archives = demographicArchiveDao.findByDemographicNo(demographicId);
        for (DemographicArchive archive : archives) {
            if (rosteredDuringThisTimeDemographicArchive(onThisDate, archive.getRosterDate(), archive.getRosterTerminationDate()))
                return (true);
        }

        return (false);
    }

    /**
     * Checks whether the patient was enrolled to the given provider on the requested date.
     *
     * @param demographicManager DemographicManager authorizing the demographic read
     * @param demographicArchiveDao DemographicArchiveDao providing archived roster snapshots
     * @param loggedInInfo LoggedInInfo authorizing the demographic read
     * @param demographicId Integer patient whose periods are checked
     * @param onThisDate Date requested by the report
     * @param providerNo String enrolled-to provider number to match
     * @return boolean true when the patient was enrolled to that provider on that date
     */
    public static boolean wasEnrolledToThisProvider(DemographicManager demographicManager,
                                                    DemographicArchiveDao demographicArchiveDao,
                                                    LoggedInInfo loggedInInfo, Integer demographicId,
                                                    Date onThisDate, String providerNo) {
        // Patient and provider numbers stay out of the log: report queries call this for every row.
        logger.debug("Checking roster history for one patient");
        if (providerNo == null) {
            return false;
        }


        Demographic demographic = demographicManager.getDemographic(loggedInInfo, demographicId);

        if (rosteredDuringThisTimeDemographic(onThisDate, demographic.getRosterDate(), demographic.getRosterTerminationDate()) && providerNo.equals(demographic.getRosterEnrolledTo()))
            return (true);

        // An archive row is a snapshot of the record, so its roster period and the provider the
        // patient was enrolled to in that period come from the same row. Comparing with today's
        // record dropped patients who have since moved and counted ones who were elsewhere (#5877).
        List<DemographicArchive> archives = demographicArchiveDao.findByDemographicNo(demographicId);
        for (DemographicArchive archive : archives) {
            if (rosteredDuringThisTimeDemographicArchive(onThisDate, archive.getRosterDate(), archive.getRosterTerminationDate()) && providerNo.equals(archive.getRosterEnrolledTo()))
                return (true);
        }

        return (false);
    }

    /**
     * Checks whether the patient was rostered to the given provider on the requested date.
     *
     * @param demographicManager DemographicManager authorizing the demographic read
     * @param demographicArchiveDao DemographicArchiveDao providing archived roster snapshots
     * @param loggedInInfo LoggedInInfo authorizing the demographic read
     * @param demographicId Integer patient whose periods are checked
     * @param onThisDate Date requested by the report
     * @param providerNo String provider number to match
     * @return boolean true when the recorded roster identifies that provider on that date
     */
    public static boolean wasRosteredToThisProvider(DemographicManager demographicManager,
                                                     DemographicArchiveDao demographicArchiveDao,
                                                     LoggedInInfo loggedInInfo, Integer demographicId,
                                                     Date onThisDate, String providerNo) {
        return providerNo != null && wasRosteredToAnyProvider(demographicManager, demographicArchiveDao,
                loggedInInfo, demographicId, onThisDate, Set.of(providerNo));
    }

    /**
     * Checks the patient's roster periods for any selected provider.
     *
     * @param demographicManager DemographicManager authorizing the demographic read
     * @param demographicArchiveDao DemographicArchiveDao providing archived roster snapshots
     * @param loggedInInfo LoggedInInfo authorizing the demographic read
     * @param demographicId Integer patient whose periods are checked
     * @param onThisDate Date requested by the report
     * @param providerNumbers Set of selected provider numbers
     * @return true when the recorded roster identifies one selected provider on that date
     */
    public static boolean wasRosteredToAnyProvider(DemographicManager demographicManager,
                                                    DemographicArchiveDao demographicArchiveDao,
                                                    LoggedInInfo loggedInInfo, Integer demographicId, Date onThisDate,
                                                    Set<String> providerNumbers) {
        // Patient and provider numbers stay out of the log: report queries call this for every row.
        logger.debug("Checking roster history for one patient");
        if (providerNumbers.isEmpty()) {
            return false;
        }

        Demographic current = demographicManager.getDemographic(loggedInInfo, demographicId);
        Date currentRevision = current.getLastUpdateDate();
        if (currentRevision != null && !currentRevision.after(onThisDate)) {
            return matchesRoster(providerNumbers, current.getProviderNo(), onThisDate,
                    current.getRosterDate(), current.getRosterTerminationDate())
                    && !hasCompetingProviderAtRevision(demographicArchiveDao, demographicId, current,
                            currentRevision, onThisDate);
        }

        // A demographic save archives the previous version with its original lastUpdateDate.
        // Reassigning the MRP starts a new version even when the roster dates stay the same.
        List<DemographicArchive> archives = demographicArchiveDao.findByDemographicNo(demographicId);
        var asOfRevision = archives.stream().map(DemographicArchive::getLastUpdateDate)
                .filter(Objects::nonNull).mapToLong(Date::getTime)
                .filter(revision -> revision <= onThisDate.getTime()).max();
        if (asOfRevision.isPresent()) {
            // Archive IDs order the saves. A shared revision is usable only when its
            // snapshots covering the report date agree on the provider.
            long revision = asOfRevision.getAsLong();
            Stream<DemographicArchive> candidates = archives.stream()
                    .filter(archive -> archive.getLastUpdateDate() != null
                            && archive.getLastUpdateDate().getTime() == revision);
            return matchesSingleRosterProvider(rosterProviders(candidates, onThisDate), providerNumbers);
        }

        // Legacy history can establish a closed period from roster dates alone. An undated
        // archive can also precede a newer dated current version. A dated archive after
        // the report day cannot compete with this undated history.
        Stream<DemographicArchive> legacy = archives.stream()
                .filter(archive -> archive.getLastUpdateDate() == null
                        && (archive.getRosterTerminationDate() != null || currentRevision != null));
        Set<String> historicalProviders = rosterProviders(legacy, onThisDate);
        if (!historicalProviders.isEmpty()) {
            return matchesSingleRosterProvider(historicalProviders, providerNumbers);
        }
        // The current roster can fill a legacy gap with no archival period covering the date.
        return archives.stream().noneMatch(archive -> rosteredDuringThisTimeDemographic(onThisDate,
                archive.getRosterDate(), archive.getRosterTerminationDate()))
                && matchesRoster(providerNumbers, current.getProviderNo(), onThisDate,
                        current.getRosterDate(), current.getRosterTerminationDate());
    }

    private static boolean matchesRoster(Set<String> providers, String provider, Date date, Date start, Date end) {
        return provider != null && providers.contains(provider) && rosteredDuringThisTimeDemographic(date, start, end);
    }

    private static boolean hasCompetingProviderAtRevision(DemographicArchiveDao demographicArchiveDao,
                                                          Integer demographicId, Demographic current,
                                                          Date currentRevision, Date reportDate) {
        // An older provider change could carry the same timestamp into both records. Competing
        // providers with that timestamp leave the assignment on the report date unresolved.
        return demographicArchiveDao.findByDemographicNo(demographicId).stream()
                .anyMatch(archive -> archive.getLastUpdateDate() != null
                        && archive.getLastUpdateDate().getTime() == currentRevision.getTime()
                        && !Objects.equals(archive.getProviderNo(), current.getProviderNo())
                        && rosteredDuringThisTimeDemographic(reportDate, archive.getRosterDate(),
                                archive.getRosterTerminationDate()));
    }

    private static Set<String> rosterProviders(Stream<DemographicArchive> archives, Date reportDate) {
        return archives.filter(archive -> rosteredDuringThisTimeDemographic(reportDate, archive.getRosterDate(),
                        archive.getRosterTerminationDate()))
                .map(DemographicArchive::getProviderNo)
                .collect(Collectors.toCollection(HashSet::new));
    }

    private static boolean matchesSingleRosterProvider(Set<String> assignments, Set<String> providers) {
        return assignments.size() == 1 && assignments.stream()
                .anyMatch(provider -> provider != null && providers.contains(provider));
    }

    private static boolean rosteredDuringThisTimeDemographic(Date onThisDate, Date rosterStart, Date rosterEnd) {

        if (rosterStart != null) {
            if (rosterStart.before(onThisDate)) {
                if (rosterEnd == null || rosterEnd.after(onThisDate)) {
                    logger.debug("true:" + onThisDate + ", " + rosterStart + ", " + rosterEnd);
                    return (true);
                }
            }
        }

        logger.debug("false:" + onThisDate + ", " + rosterStart + ", " + rosterEnd);
        return (false);
    }

    private static boolean rosteredDuringThisTimeDemographicArchive(Date onThisDate, Date rosterStart, Date rosterEnd) {
        // algorithm for demographic archive must only look at archiv erecords with end dates as the archive is populated upon every change not just people being unrostered.
        if (rosterStart != null && rosterEnd != null) {
            if (rosterStart.before(onThisDate) && rosterEnd.after(onThisDate)) {
                logger.debug("true:" + onThisDate + ", " + rosterStart + ", " + rosterEnd);
                return (true);
            }
        }

        logger.debug("false:" + onThisDate + ", " + rosterStart + ", " + rosterEnd);
        return (false);
    }
}
