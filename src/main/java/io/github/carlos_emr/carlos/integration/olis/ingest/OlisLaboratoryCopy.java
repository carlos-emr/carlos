/*
 * Copyright (C) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.olis.ingest;

import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ReportStatus;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.OlisHl7DisplayHandler;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
    /** As many different measured values do not agree by chance. */
    private static final int TELLING_VALUES = 3;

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
     * units, ranges, flags and status, and no comment of its own. One of the two is from OLIS. The names of the tests
     * have to agree only where the values tell too little, because OLIS and the laboratories name many differently.
     *
     * @param arrived MessageHandler the report that would not be stored
     * @param stored MessageHandler the report that would stand for it
     */
    public static boolean saysNothingNew(MessageHandler arrived, MessageHandler stored) {
        List<Result> news = results(arrived);
        List<Result> known = results(stored);
        if (news.isEmpty() || news.size() != known.size()) {
            return false;
        }
        boolean telling = news.stream().map(result -> result.finding().value())
                .filter(value -> value instanceof BigDecimal).distinct().count() >= TELLING_VALUES;
        for (Result result : news) {
            Result same = known.stream().filter(other -> other.finding().equals(result.finding())
                    && (telling || isSameName(other.name(), result.name()))).findFirst().orElse(null);
            if (same == null) {
                return false;
            }
            known.remove(same);
        }
        String said = String.join("", comments(stored));
        return comments(arrived).stream().allMatch(said::contains);
    }

    private record Finding(Object value, String units, String range, String flag, boolean corrected) {
    }

    private record Result(Finding finding, Set<String> name) {
    }

    /** What the laboratory reported, or nothing when a part of it cannot be compared. */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of result status words; not a security decision.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "case-insensitive comparison of result status words; not a security decision")
    private static List<Result> results(MessageHandler report) {
        boolean corrected = false;
        if (report instanceof OlisHl7DisplayHandler olis) {
            OlisNormalizedReport content = olis.getNormalizedReport();
            if (content == null || content.containsBlockedData() || !FINISHED.contains(content.reportStatus())) {
                return List.of();
            }
            corrected = content.reportStatus() != ReportStatus.FINAL;
        }
        List<Result> results = new ArrayList<>();
        boolean statesCorrection = false;
        for (int i = 0; i < report.getOBRCount(); i++) {
            for (int j = 0; j < report.getOBXCount(i); j++) {
                String status = StringUtils.trimToEmpty(
                        StringUtils.defaultIfBlank(report.getOBXResultStatus(i, j), report.getOrderStatus()));
                if ("Z".equals(status) && report instanceof OlisHl7DisplayHandler) {
                    continue; // The order said it, not the laboratory.
                }
                boolean isCorrection = Set.of("C", "CORRECTED").contains(status.toUpperCase(Locale.ROOT));
                if (!isCorrection && !Set.of("F", "FINAL").contains(status.toUpperCase(Locale.ROOT))
                        || report.isOBXEmbeddedDocument(i, j)) {
                    return List.of();
                }
                statesCorrection |= isCorrection;
                results.add(new Result(
                        new Finding(value(report.getOBXResult(i, j)), plain(report.getOBXUnits(i, j)),
                                plain(report.getOBXReferenceRange(i, j)), flag(report, i, j), isCorrection),
                        words(report.getOBXName(i, j))));
            }
        }
        // A correction that is not of a result is of something that is not compared here.
        return corrected && !statesCorrection ? List.of() : results;
    }

    /** The flag as the laboratory wrote it, so that a critical result never passes for a high one. Normal can be unsaid. */
    private static String flag(MessageHandler report, int obr, int obx) {
        String flag = plain(report.getOBXAbnormalFlag(obr, obx));
        if (!Set.of("", "n", "normal").contains(flag)) {
            return flag;
        }
        return report.isOBXAbnormal(obr, obx) ? "a" : "";
    }

    private static List<String> comments(MessageHandler report) {
        List<String> comments = new ArrayList<>();
        comments.add(plain(report.getNteForPID()));
        for (int i = 0; i < report.getOBRCount(); i++) {
            for (int k = 0; k < report.getOBRCommentCount(i); k++) {
                comments.add(plain(report.getOBRComment(i, k)));
            }
            for (int j = 0; j < report.getOBXCount(i); j++) {
                for (int k = 0; k < report.getOBXCommentCount(i, j); k++) {
                    comments.add(plain(report.getOBXComment(i, j, k)));
                }
            }
        }
        return comments;
    }

    /** One name can say more than the other, such as "Glucose" and "Glucose fasting". */
    private static boolean isSameName(Set<String> one, Set<String> other) {
        return !one.isEmpty() && !other.isEmpty() && (one.containsAll(other) || other.containsAll(one));
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of test names; not a security decision.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "case-insensitive comparison of test names; not a security decision")
    private static Set<String> words(String name) {
        String plain = StringUtils.defaultString(name).toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
        return plain.isEmpty() ? Set.of() : Set.copyOf(List.of(plain.split(" ")));
    }

    /** The number, whichever way it is written, or the text. */
    private static Object value(String result) {
        String text = plain(result);
        try {
            return new BigDecimal(text).stripTrailingZeros();
        } catch (NumberFormatException notANumber) {
            return text;
        }
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of result text; not a security decision.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "case-insensitive comparison of result text; not a security decision")
    private static String plain(String text) {
        return StringUtils.defaultString(text).replaceAll("(?i)<br\\s*/?>|\\s+", "").toLowerCase(Locale.ROOT);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of report numbers; not a security decision.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "case-insensitive comparison of report numbers; not a security decision")
    private static String lettersAndDigits(String number) {
        return StringUtils.defaultString(number).replaceAll("[^\\p{L}\\p{N}]+", "").toUpperCase(Locale.ROOT);
    }
}
