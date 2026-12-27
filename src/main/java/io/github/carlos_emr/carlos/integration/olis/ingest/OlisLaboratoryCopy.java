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
     * units, ranges, flags, status and comments. Both feeds must agree on which test each result belongs to, even
     * when the laboratory lists the tests in another order.
     *
     * @param arrived MessageHandler the report that would not be stored
     * @param stored MessageHandler the report that would stand for it
     */
    public static boolean saysNothingNew(MessageHandler arrived, MessageHandler stored) {
        List<Result> news = results(arrived);
        List<Result> known = results(stored);
        if (news.isEmpty() || news.size() != known.size()
                || !comment(arrived.getNteForPID()).equals(comment(stored.getNteForPID()))) {
            return false;
        }
        // Remove one occurrence at a time so that repeated readings count separately.
        for (Result result : news) {
            if (!known.remove(result)) {
                return false;
            }
        }
        return true;
    }

    private record Result(String analyte, Object value, String units, String range, String flag, boolean corrected,
            List<String> orderNotes, List<String> resultNotes) {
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
            List<String> orderNotes = new ArrayList<>();
            for (int k = 0; k < report.getOBRCommentCount(i); k++) {
                orderNotes.add(comment(report.getOBRComment(i, k)));
            }
            int before = results.size();
            for (int j = 0; j < report.getOBXCount(i); j++) {
                String status = StringUtils.trimToEmpty(
                        StringUtils.defaultIfBlank(report.getOBXResultStatus(i, j), report.getOrderStatus()));
                if ("Z".equals(status) && report instanceof OlisHl7DisplayHandler) {
                    if (report.getOBXCommentCount(i, j) > 0) {
                        return List.of();
                    }
                    continue; // The order said it, not the laboratory.
                }
                boolean isCorrection = Set.of("C", "CORRECTED").contains(status.toUpperCase(Locale.ROOT));
                if (!isCorrection && !Set.of("F", "FINAL").contains(status.toUpperCase(Locale.ROOT))
                        || report.isOBXEmbeddedDocument(i, j)) {
                    return List.of();
                }
                String name = analyte(report.getOBXName(i, j));
                if (name.isEmpty()) {
                    return List.of();
                }
                List<String> resultNotes = new ArrayList<>();
                for (int k = 0; k < report.getOBXCommentCount(i, j); k++) {
                    resultNotes.add(comment(report.getOBXComment(i, j, k)));
                }
                statesCorrection |= isCorrection;
                results.add(new Result(name, value(report.getOBXResult(i, j)), plain(report.getOBXUnits(i, j)),
                        plain(report.getOBXReferenceRange(i, j)), flag(report, i, j), isCorrection, orderNotes, resultNotes));
            }
            if (before == results.size() && !orderNotes.isEmpty()) {
                return List.of(); // No observation to compare these order comments against.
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
