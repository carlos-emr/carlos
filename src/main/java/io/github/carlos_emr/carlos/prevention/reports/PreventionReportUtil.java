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
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDateDTO;
import io.github.carlos_emr.carlos.prevention.pageUtil.PreventionReportDisplay;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicArchive;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

public final class PreventionReportUtil {
    /** Both an administered dose and one documented as completed elsewhere are performed doses. */
    static boolean isRecordedDose(Map<String, Object> row) {
        Object status = row.get("refused");
        return "0".equals(status) || "3".equals(status);
    }

    /** Check the full history before choosing the row label. A future exclusion belongs to a later report. */
    static boolean hasIneligibleVaccination(List<Map<String, Object>> rows, Date asOf) {
        String through = UtilDateUtilities.DateToString(asOf, "yyyy-MM-dd");
        return rows.stream().anyMatch(row -> "2".equals(row.get("refused")) && !startsAfter(row, through));
    }

    /** Exact dates supplied by the report reader are ISO dates, optionally followed by a time. */
    static String latestDoseDate(Stream<Map<String, Object>> rows) {
        return rows.filter(PreventionReportUtil::isRecordedDose)
                .map(row -> (String) row.get("prevention_date"))
                .filter(Objects::nonNull).max(String::compareTo).orElse("------");
    }

    /** An undated exclusion blocks recall. A partial date blocks it only if its interval could have begun. */
    static boolean hasUncertainExclusion(List<Map<String, Object>> history, Date asOf) {
        String through = UtilDateUtilities.DateToString(asOf, "yyyy-MM-dd");
        return history.stream().anyMatch(event -> "2".equals(event.get("refused"))
                && !hasClinicalDay(event) && !startsAfter(event, through));
    }

    static boolean hasClinicalDay(Map<String, Object> event) {
        if (event.get("prevention_date_info") instanceof PreventionDateDTO info) return info.isExact();
        return event.get("prevention_date") instanceof String date && date.length() >= 10;
    }

    /** Earliest possible clinical day, without presenting a partial date as an exact administration. */
    static String intervalStart(Map<String, Object> event) {
        if (event.get("prevention_date_info") instanceof PreventionDateDTO info) return info.getIntervalStart();
        // Older report rows expose only ISO text, possibly just the year or year and month.
        if (!(event.get("prevention_date") instanceof String date) || date.isBlank()
                || !Character.isDigit(date.charAt(0))) return null;
        if (date.length() == 4) return date + "-01-01";
        if (date.length() == 7) return date + "-01";
        return date.length() >= 10 ? date.substring(0, 10) : null;
    }

    private static boolean startsAfter(Map<String, Object> event, String through) {
        String start = intervalStart(event);
        return start != null && start.compareTo(through) > 0;
    }

    /** Latest possible clinical day, including the last day of a partial month or year. */
    static String intervalEnd(Map<String, Object> event) {
        if (event.get("prevention_date_info") instanceof PreventionDateDTO info) return info.getIntervalEnd();
        String start = intervalStart(event);
        if (start == null) return null;
        String text = (String) event.get("prevention_date");
        if (text.length() == 4) return text + "-12-31";
        if (text.length() == 7) return java.time.YearMonth.parse(text).atEndOfMonth().toString();
        return start;
    }

    /**
     * A refusal can be superseded only by a procedure that definitely follows it. A partial
     * procedure can establish that order without supplying a day for billing or automatic recall.
     */
    static PreventionReportDisplay uncertainScreening(Integer patient, List<Map<String, Object>> history,
            List<Map<String, Object>> dated, Date asOf) {
        return uncertainScreening(patient, history, dated, asOf, false);
    }

    /** If another procedure makes eligibility uncertain, retain the full screening history for review. */
    static PreventionReportDisplay uncertainScreening(Integer patient, List<Map<String, Object>> history,
            List<Map<String, Object>> dated, Date asOf, boolean reviewRequired) {
        String through = UtilDateUtilities.DateToString(asOf, "yyyy-MM-dd");
        int count = 0;
        boolean undated = false;
        String latestStart = null;
        String latestPartialEnd = null;
        Map<String, Object> latestProcedure = null;
        for (Map<String, Object> event : history) {
            if (!isRecordedDose(event)) continue;
            String start = intervalStart(event);
            if (start != null && start.compareTo(through) > 0) continue;
            count++;
            if (start == null) {
                undated = true;
                continue;
            }
            if (!hasClinicalDay(event)) {
                String end = intervalEnd(event);
                if (end == null) {
                    undated = true;
                } else if (latestPartialEnd == null || end.compareTo(latestPartialEnd) > 0) {
                    latestPartialEnd = end;
                }
            }
            if (latestStart == null || start.compareTo(latestStart) > 0
                    || (start.equals(latestStart) && hasClinicalDay(event))) {
                latestStart = start;
                latestProcedure = event;
            }
        }
        String date = latestProcedure == null ? "------" : (String) latestProcedure.get("prevention_date");
        if (reviewRequired) return PreventionReportDisplay.eligibilityReview(patient, date, count);

        // The latest start orders definitely later procedures, but only an exact day strictly
        // after every partial interval can safely determine the billing and recall schedule.
        boolean uncertainDate = undated || (latestPartialEnd != null && latestStart.compareTo(latestPartialEnd) <= 0);
        for (Map<String, Object> event : history) {
            if (!"1".equals(event.get("refused")) || startsAfter(event, through)) continue;
            String end = intervalEnd(event);
            if (end != null && latestStart != null && latestStart.compareTo(end) > 0) continue;
            // Only defer to the exact-day report if it can order the whole relevant history.
            // Otherwise a prior exact procedure can attract credit despite an unresolved refusal.
            if (hasClinicalDay(event) && !uncertainDate) continue;
            PreventionReportDisplay row = new PreventionReportDisplay();
            row.demographicNo = patient;
            row.billStatus = "N";
            row.bonusStatus = "N";
            row.state = "Refused";
            row.color = "orange";
            row.rank = 3;
            showLastRecordedDose(row, dated.stream(), asOf);
            row.nextSuggestedProcedure = "----";
            return row;
        }
        return uncertainDate ? PreventionReportDisplay.eligibilityReview(patient, date, count) : null;
    }

    /** Count eligibility once per patient independently of the status displayed on the report. */
    static final class ScreeningTotals {
        private int ineligible;
        private int review;

        void record(boolean excluded, PreventionReportDisplay uncertain) {
            if (excluded) {
                ineligible++;
            } else if (uncertain != null && PreventionReportDisplay.STATE_ELIGIBILITY_REVIEW.equals(uncertain.state)) {
                review++;
            }
        }

        Hashtable<String, Object> results(ArrayList<PreventionReportDisplay> rows, int unreadable,
                double done, double doneWithGrace) {
            Collections.sort(rows);
            Hashtable<String, Object> result = new Hashtable<>();
            result.put("returnReport", rows);
            result.put(PreventionReport.UNREADABLE_COUNT, Integer.toString(unreadable));
            result.put(PreventionReport.ELIGIBILITY_REVIEW_COUNT, Integer.toString(review));
            result.put("up2date", Long.toString(Math.round(done)));
            if (review == 0) {
                double eligible = rows.size() - ineligible;
                result.put("inEligible", Integer.toString(ineligible));
                result.put("percent", eligible == 0 ? "0" : Long.toString(Math.round(done / eligible * 100)));
                result.put("percentWithGrace", eligible == 0 ? "0"
                        : Long.toString(Math.round((done + doneWithGrace) / eligible * 100)));
            }
            return result;
        }
    }

    /** Include unknown native outcomes without dates. A dated future outcome belongs to a later report. */
    static PreventionReportDisplay unknownOutcome(Integer patient, Date asOf, Stream<Map<String, Object>> events) {
        String through = UtilDateUtilities.DateToString(asOf, "yyyy-MM-dd");
        List<Map<String, Object>> history = events.filter(event -> !startsAfter(event, through))
                .filter(event -> hasClinicalDay(event) || "-1".equals(event.get("refused"))).toList();
        if (history.stream().noneMatch(event -> "-1".equals(event.get("refused")))) return null;
        PreventionReportDisplay row = PreventionReportDisplay.unknownStatus(patient);
        row.lastDate = history.stream().filter(PreventionReportUtil::hasClinicalDay)
                .map(event -> (String) event.get("prevention_date")).max(String::compareTo).orElse("------");
        row.numShots = Long.toString(history.stream().filter(PreventionReportUtil::isRecordedDose).count());
        showElapsedMonths(row, asOf);
        return row;
    }

    /** A refusal has its own clinical date and cannot supply the last vaccination date. */
    static void showLastRecordedDose(PreventionReportDisplay row, Stream<Map<String, Object>> history, Date asOf) {
        row.lastDate = latestDoseDate(history);
        showElapsedMonths(row, asOf);
    }

    private static void showElapsedMonths(PreventionReportDisplay row, Date asOf) {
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

    // Looked up on each use rather than kept in static fields: a bean cached when the class first
    // loads would outlive a refreshed Spring context, or a unit test's mocks, for the rest of the JVM.
    private static DemographicManager demographicManager() {
        return SpringUtils.getBean(DemographicManager.class);
    }

    private static DemographicArchiveDao demographicArchiveDao() {
        return SpringUtils.getBean(DemographicArchiveDao.class);
    }

    public static boolean wasRostered(LoggedInInfo loggedInInfo, Integer demographicId, Date onThisDate) {
        // Patient and provider numbers stay out of the log: report queries call this for every row.
        logger.debug("Checking roster history for one patient");
        Demographic demographic = demographicManager().getDemographic(loggedInInfo, demographicId);

        if (rosteredDuringThisTimeDemographic(onThisDate, demographic.getRosterDate(), demographic.getRosterTerminationDate()))
            return (true);

        List<DemographicArchive> archives = demographicArchiveDao().findByDemographicNo(demographicId);
        for (DemographicArchive archive : archives) {
            if (rosteredDuringThisTimeDemographicArchive(onThisDate, archive.getRosterDate(), archive.getRosterTerminationDate()))
                return (true);
        }

        return (false);
    }


    public static boolean wasEnrolledToThisProvider(LoggedInInfo loggedInInfo, Integer demographicId, Date onThisDate, String providerNo) {
        // Patient and provider numbers stay out of the log: report queries call this for every row.
        logger.debug("Checking roster history for one patient");
        if (providerNo == null) {
            return false;
        }


        Demographic demographic = demographicManager().getDemographic(loggedInInfo, demographicId);

        if (rosteredDuringThisTimeDemographic(onThisDate, demographic.getRosterDate(), demographic.getRosterTerminationDate()) && providerNo.equals(demographic.getRosterEnrolledTo()))
            return (true);

        // An archive row is a snapshot of the record, so its roster period and the provider the
        // patient was enrolled to in that period come from the same row. Comparing with today's
        // record dropped patients who have since moved and counted ones who were elsewhere (#5877).
        List<DemographicArchive> archives = demographicArchiveDao().findByDemographicNo(demographicId);
        for (DemographicArchive archive : archives) {
            if (rosteredDuringThisTimeDemographicArchive(onThisDate, archive.getRosterDate(), archive.getRosterTerminationDate()) && providerNo.equals(archive.getRosterEnrolledTo()))
                return (true);
        }

        return (false);
    }

    public static boolean wasRosteredToThisProvider(LoggedInInfo loggedInInfo, Integer demographicId, Date onThisDate, String providerNo) {
        return providerNo != null && wasRosteredToAnyProvider(loggedInInfo, demographicId, onThisDate, Set.of(providerNo));
    }

    /**
     * Checks the patient's roster periods for any selected provider.
     *
     * @param loggedInInfo LoggedInInfo authorizing the demographic read
     * @param demographicId Integer patient whose periods are checked
     * @param onThisDate Date requested by the report
     * @param providerNumbers Set of selected provider numbers
     * @return true when the recorded roster identifies one selected provider on that date
     */
    public static boolean wasRosteredToAnyProvider(LoggedInInfo loggedInInfo, Integer demographicId, Date onThisDate,
                                                    Set<String> providerNumbers) {
        // Patient and provider numbers stay out of the log: report queries call this for every row.
        logger.debug("Checking roster history for one patient");
        if (providerNumbers.isEmpty()) {
            return false;
        }

        Demographic current = demographicManager().getDemographic(loggedInInfo, demographicId);
        Date currentRevision = current.getLastUpdateDate();
        if (currentRevision != null && !currentRevision.after(onThisDate)) {
            return matchesRoster(providerNumbers, current.getProviderNo(), onThisDate,
                    current.getRosterDate(), current.getRosterTerminationDate())
                    && !hasCompetingProviderAtRevision(demographicId, current, currentRevision, onThisDate);
        }

        // A demographic save archives the previous version with its original lastUpdateDate.
        // Reassigning the MRP starts a new version even when the roster dates stay the same.
        List<DemographicArchive> archives = demographicArchiveDao().findByDemographicNo(demographicId);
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

    private static boolean hasCompetingProviderAtRevision(Integer demographicId, Demographic current,
                                                          Date currentRevision, Date reportDate) {
        // An older provider change could carry the same timestamp into both records. Competing
        // providers with that timestamp leave the assignment on the report date unresolved.
        return demographicArchiveDao().findByDemographicNo(demographicId).stream()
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
