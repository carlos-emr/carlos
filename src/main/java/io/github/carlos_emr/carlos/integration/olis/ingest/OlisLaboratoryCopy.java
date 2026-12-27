/*
 * Copyright (C) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.olis.ingest;

import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ReportStatus;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.CMLHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.OlisHl7DisplayHandler;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.apache.commons.lang3.StringUtils;

/**
 * Compares a report from OLIS with a report that a laboratory sent over its own connection. The same report is shown
 * once, whichever way it came first (OntarioMD OLIS04.04).
 *
 * <p>The caller compares reports of one patient only. In doubt they are two reports: a result shown twice does less
 * harm than one that nobody sees.</p>
 *
 * @since 2026-12-25
 */
public final class OlisLaboratoryCopy {

    /** A shorter number could be a part of another report's number by chance. */
    private static final int SHORTEST_REPORT_NUMBER = 7;

    private static final Set<ReportStatus> FINISHED =
            Set.of(ReportStatus.FINAL, ReportStatus.CORRECTED, ReportStatus.AMENDED);

    private OlisLaboratoryCopy() {
    }

    /**
     * Whether both name the same report of the same collection date. OLIS puts characters before or after the number of
     * some laboratories; a laboratory's accession can be two numbers, or go on with a test code after a hyphen.
     *
     * @param olisNumber String the placer group number (ORC-4) of the OLIS report
     * @param olisCollected String its collection time as {@code hl7TextInfo.obr_date} stores it
     * @param accession String the accession number under which the laboratory's report is stored
     * @param collected String the collection time under which the laboratory's report is stored
     */
    public static boolean isSameReport(String olisNumber, String olisCollected, String accession, String collected) {
        String day = StringUtils.left(collected, 10);
        if (StringUtils.length(day) < 10 || !day.equals(StringUtils.left(olisCollected, 10))) {
            return false;
        }
        return includesReportNumber(olisNumber, accession);
    }

    /** OLIS can add a prefix or suffix to the number supplied by the issuing laboratory. */
    public static boolean includesReportNumber(String olisNumber, String accession) {
        String olis = lettersAndDigits(olisNumber);
        for (String number : StringUtils.split(StringUtils.defaultString(accession), ", ")) {
            for (String own : List.of(number, StringUtils.substringBefore(number, "-"))) {
                String plain = lettersAndDigits(own);
                if (plain.length() >= SHORTEST_REPORT_NUMBER && olis.contains(plain)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Whether the arrived report says nothing that the stored one does not say: the same results with the same values,
     * observation times, units, ranges, flags, status and comments. Both feeds must agree on which test each result belongs to, even
     * when the laboratory lists the tests in another order.
     *
     * @param arrived MessageHandler the report that would not be stored
     * @param stored MessageHandler the report that would stand for it
     */
    public static boolean saysNothingNew(MessageHandler arrived, MessageHandler stored) {
        var news = results(arrived);
        var known = results(stored);
        if (news.isEmpty() || !news.keySet().equals(known.keySet())
                || !comment(arrived.getNteForPID()).equals(comment(stored.getNteForPID()))) {
            return false;
        }
        return news.entrySet().stream().allMatch(entry -> sameReadings(entry.getValue(), known.get(entry.getKey())));
    }

    private record Result(Object value, String units, String range, String flag, boolean corrected,
            List<String> orderNotes, List<String> resultNotes) {
    }

    private record Reading(Instant observedAt, boolean dateOnly, Result result) {
    }

    /** Some feeds give only the collection day. That can identify one reading, never a series. */
    private static boolean sameReadings(List<Reading> left, List<Reading> right) {
        if (left.size() != right.size()) {
            return false;
        }
        if (left.size() == 1) {
            Reading a = left.getFirst();
            Reading b = right.getFirst();
            if (a.dateOnly() || b.dateOnly()) {
                ZoneId clinic = ZoneId.systemDefault();
                return a.result().equals(b.result()) && a.observedAt().atZone(clinic).toLocalDate()
                        .equals(b.observedAt().atZone(clinic).toLocalDate());
            }
            return a.equals(b);
        }
        // Two readings with the same time (e.g. a shared order time) cannot be paired reliably.
        if (left.stream().anyMatch(Reading::dateOnly)
                || left.stream().map(Reading::observedAt).distinct().count() != left.size()) {
            return false;
        }
        Comparator<Reading> byTime = Comparator.comparing(Reading::observedAt);
        left.sort(byTime);
        right.sort(byTime);
        return left.equals(right);
    }

    /** What the laboratory reported, or nothing when a part of it cannot be compared. */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of result status words; not a security decision.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "case-insensitive comparison of result status words; not a security decision")
    private static Map<String, List<Reading>> results(MessageHandler report) {
        boolean corrected = false;
        if (report instanceof OlisHl7DisplayHandler olis) {
            OlisNormalizedReport content = olis.getNormalizedReport();
            if (content == null || content.containsBlockedData() || !FINISHED.contains(content.reportStatus())) {
                return Map.of();
            }
            corrected = content.reportStatus() != ReportStatus.FINAL;
        }
        Map<String, List<Reading>> results = new HashMap<>();
        boolean statesCorrection = false;
        for (int i = 0; i < report.getOBRCount(); i++) {
            if (report instanceof CMLHandler cml && !cml.canCompareOrderWithOlis(i)) return Map.of();
            // A cancelled or incomplete OLIS request can still contain final observations.
            // The report status alone does not describe every request in a panel.
            boolean correctedRequest = false;
            if (report instanceof OlisHl7DisplayHandler olis) {
                String status = olis.getNormalizedReport().testRequests().get(i).resultStatus();
                if (!Set.of("", "F", "C").contains(status)) return Map.of();
                correctedRequest = "C".equals(status);
            }
            List<String> orderNotes = new ArrayList<>();
            for (int k = 0; k < report.getOBRCommentCount(i); k++) {
                orderNotes.add(comment(report.getOBRComment(i, k)));
            }
            boolean hasResult = false;
            boolean correctedResult = false;
            for (int j = 0; j < report.getOBXCount(i); j++) {
                // FHIR "unknown" is stored as an empty OBX-11. A final panel does not certify
                // the status of a reading whose own status is missing.
                String status = StringUtils.trimToEmpty(report.getOBXResultStatus(i, j));
                if (status.isEmpty() && !(report instanceof OlisHl7DisplayHandler || report instanceof CMLHandler)) {
                    status = StringUtils.trimToEmpty(report.getOrderStatus());
                }
                if ("Z".equals(status) && report instanceof OlisHl7DisplayHandler) {
                    if (report.getOBXCommentCount(i, j) > 0) {
                        return Map.of();
                    }
                    continue; // The order said it, not the laboratory.
                }
                boolean isCorrection = Set.of("C", "CORRECTED").contains(status.toUpperCase(Locale.ROOT));
                if (!isCorrection && !Set.of("F", "FINAL").contains(status.toUpperCase(Locale.ROOT))
                        || report.isOBXEmbeddedDocument(i, j)) {
                    return Map.of();
                }
                String name = analyte(report.getOBXName(i, j));
                String time = StringUtils.trimToEmpty(report.getTimeStamp(i, j));
                var observed = OlisObservationTime.read(time);
                if (name.isEmpty() || time.length() < 10 || observed == null) {
                    return Map.of();
                }
                List<String> resultNotes = new ArrayList<>();
                for (int k = 0; k < report.getOBXCommentCount(i, j); k++) {
                    resultNotes.add(comment(report.getOBXComment(i, j, k)));
                }
                correctedResult |= isCorrection;
                hasResult = true;
                // mIU/mL and MIU/mL differ in scale. Some senders put units in the result or reference range.
                Result result = new Result(value(report.getOBXResult(i, j)), withoutSpacing(report.getOBXUnits(i, j)),
                        resultText(report.getOBXReferenceRange(i, j)), flag(report, i, j), isCorrection,
                        orderNotes, resultNotes);
                results.computeIfAbsent(name, key -> new ArrayList<>())
                        .add(new Reading(observed.toInstant(), time.length() == 10, result));
            }
            if (correctedRequest && !correctedResult) return Map.of();
            statesCorrection |= correctedResult;
            if (!hasResult && !orderNotes.isEmpty()) {
                return Map.of(); // No observation to compare these order comments against.
            }
        }
        // A correction that is not of a result is of something that is not compared here.
        return corrected && !statesCorrection ? Map.of() : results;
    }

    /** The flag as the laboratory wrote it, so that a critical result never passes for a high one. Normal can be unsaid. */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "Case-insensitive comparison of abnormal flags")
    private static String flag(MessageHandler report, int obr, int obx) {
        String flag = withoutSpacing(report.getOBXAbnormalFlag(obr, obx)).toLowerCase(Locale.ROOT);
        if (!Set.of("", "n", "normal").contains(flag)) {
            return flag;
        }
        return report.isOBXAbnormal(obr, obx) ? "a" : "";
    }

    /** Keep each whole comment with its patient, order or observation. Only line wrapping may differ. */
    private static String comment(String text) {
        return StringUtils.normalizeSpace(StringUtils.defaultString(text).replaceAll("(?i)<br\\s*/?>", " "));
    }

    /** OLIS spells out the blood counts and can leave the fasting qualifier in the glucose reference range. */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "case-insensitive comparison of laboratory test names")
    private static String analyte(String name) {
        return StringUtils.normalizeSpace(StringUtils.defaultString(name)).toLowerCase(Locale.ROOT)
                .replaceAll("\\bwbc\\b", "leukocytes")
                .replaceAll("\\brbc\\b", "erythrocytes")
                .replaceAll("\\bhg?b\\b", "hemoglobin")
                .replaceFirst("\\bglucose fasting$", "glucose");
    }

    /** The number, whichever way it is written, or the text. */
    private static Object value(String result) {
        String text = resultText(result);
        try {
            return new BigDecimal(text).stripTrailingZeros();
        } catch (NumberFormatException notANumber) {
            return text;
        }
    }

    /** A word such as FASTING is a qualifier. A value or range with inline units must retain its case. */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "Case-insensitive comparison of result qualifiers")
    private static String resultText(String text) {
        String compact = withoutSpacing(text);
        return StringUtils.isAlpha(compact) ? compact.toLowerCase(Locale.ROOT) : compact;
    }

    private static String withoutSpacing(String text) {
        return StringUtils.defaultString(text).replaceAll("(?i)<br\\s*/?>|\\s+", "");
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of report numbers; not a security decision.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "case-insensitive comparison of report numbers; not a security decision")
    private static String lettersAndDigits(String number) {
        return StringUtils.defaultString(number).replaceAll("[^\\p{L}\\p{N}]+", "").toUpperCase(Locale.ROOT);
    }
}
