/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prescript.util;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.utility.DoseText;
import com.google.common.base.Ascii;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Recognizes dispensing metadata appended to stored prescription directions.
 *
 * @since 2026-11-28
 */
public final class PrescriptionDispensingFooter {

    // Stored labels include translations emitted by WriteScript.jsp (WriteScript.msgQtyMitte and
    // WriteScript.msgRepeats) and the fixed English labels of the saves of the prescribing page.
    private static final String QUANTITY_NAMES = "(?:Qty(?:/Mitte)?|Mitte|Qt\u00e9/Mitte|Cant/Mitte|Qtd/Mitte|Ilo\u015b\u0107/Mitte)";
    private static final String REPEAT_NAMES = "(?:Repeats|R\u00e9p\u00e9titions|Repite|Repeti\u00e7\u00f5es|ponownie)";
    private static final Pattern QUANTITY_LABEL = Pattern.compile("(?:^|\\h)" + QUANTITY_NAMES + ":", Pattern.CANON_EQ);
    private static final String REPEAT_LABEL = "(?:^|\\h)" + REPEAT_NAMES + ":";
    private static final Pattern REPEAT_FIELD = Pattern.compile(REPEAT_LABEL, Pattern.CANON_EQ);
    private static final String REPEAT_COUNT = REPEAT_LABEL + "(?:\\h++(?=\\p{Nd}))?+(\\p{Nd}*+)";
    private static final Pattern REPEATS = Pattern.compile(REPEAT_COUNT + "(?:\\h++No Subs)?+\\z", Pattern.CANON_EQ);
    // Recognize typed labels when comparing values without treating their spelling as a generated footer.
    private static final int WRITTEN_LABEL_FLAGS = Pattern.CANON_EQ | Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern WRITTEN_QUANTITY_LABEL = Pattern.compile(QUANTITY_LABEL.pattern(), WRITTEN_LABEL_FLAGS);
    private static final String REFILL_TERMINATORS = ".!。！";
    private static final String ZERO_REFILL_WORDING = "(?:none|zero|no\\h++(?:refills|repeats))";
    private static final Pattern ZERO_REFILLS = Pattern.compile(ZERO_REFILL_WORDING, WRITTEN_LABEL_FLAGS);
    private static final Pattern WRITTEN_REPEATS = Pattern.compile(
            REPEAT_LABEL + "\\h*+((?:\\p{Nd}++|" + ZERO_REFILL_WORDING + ")?+)[" + REFILL_TERMINATORS
            + "]?+(?:\\h++No Subs\\.?+)?+\\z", WRITTEN_LABEL_FLAGS);
    private static final Pattern NUMERIC_REFILL_START = Pattern.compile("[+−-]?+\\.?+\\p{Nd}");
    private static final Pattern SINGLE_QUANTITY_LABEL = Pattern.compile(QUANTITY_LABEL.pattern(), WRITTEN_LABEL_FLAGS | Pattern.MULTILINE);
    private static final Pattern SINGLE_REPEAT_LABEL = Pattern.compile(REPEAT_LABEL, WRITTEN_LABEL_FLAGS | Pattern.MULTILINE);
    private static final String DECIMAL = "\\d++(?:\\.\\d++)?+";
    // A second numeric-looking quantity needs review even if its grouping is irregular.
    // These patterns only detect conflicting fields and never interpret the amount for prescribing.
    private static final List<Pattern> COMPOUND_AMOUNTS = List.of(
            Pattern.compile("\\d{1,3},\\d[\\d,.]*+"),
            Pattern.compile(DECIMAL + "(?:/\\d++)?+\\h*+(?:[-–×]|x|to\\b|or\\b)\\h*+" + DECIMAL + "(?:/\\d++)?+", Pattern.CASE_INSENSITIVE));
    private static final List<String> QUANTITY_WORDS = List.of("zero", "one", "two", "three", "four", "five", "six",
            "seven", "eight", "nine", "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen",
            "seventeen", "eighteen", "nineteen");
    private static final List<String> QUANTITY_TENS = List.of("twenty", "thirty", "forty", "fifty",
            "sixty", "seventy", "eighty", "ninety");
    private static final Pattern PACKAGE_COUNT_PREFIX = Pattern.compile("(?:(?:" + String.join("|", QUANTITY_WORDS)
            + "|" + String.join("|", QUANTITY_TENS) + "|hundred|thousand|million|billion|trillion)[\\h-]++(?:and[\\h-]++)?+)++",
            Pattern.CASE_INSENSITIVE);
    private static final String LIMITED_USE_LABEL = "LU Code:";
    private static final Pattern SUMMARY_FIELD = Pattern.compile(
            "(?:^|\\s)(?:(?<refill>Refill\\h*+:\\h*+Qty)|(?<quantity>" + QUANTITY_NAMES + ")|" + REPEAT_NAMES + ")\\h*+:",
            WRITTEN_LABEL_FLAGS);
    private static final Pattern SUMMARY_REFILL = Pattern.compile(
            "(?:\\p{Nd}++|Unknown)(?:\\h++Duration\\h*+:\\h*+(?:\\p{Nd}++\\h++Days|Unknown))?+", WRITTEN_LABEL_FLAGS);
    // Both chart views flatten the "; " line separator from Prescription.getFullOutLine() to two spaces.
    private static final String SUMMARY_NO_SUBSTITUTION = "  SUBSTITUTION NOT ALLOWED";

    private PrescriptionDispensingFooter() {
    }

    /**
     * Strips any trailing localized quantity, mitte, repeat, or refill dispensing footer from a
     * medication summary outline.
     *
     * @param text String summary outline, possibly {@code null}
     * @return String trimmed summary without trailing dispensing metadata, or empty when {@code null}
     */
    public static String stripSummaryFooter(String text) {
        if (text == null) {
            return "";
        }
        String summary = withoutSummaryFooter(text);
        // The generated substitution restriction follows the quantity and precedes any refill line.
        // Keep it visible, and leave the same words in an authored line alone.
        if (summary.endsWith(SUMMARY_NO_SUBSTITUTION)) {
            String prescription = summary.substring(0, summary.length() - SUMMARY_NO_SUBSTITUTION.length());
            return (withoutSummaryFooter(prescription) + SUMMARY_NO_SUBSTITUTION).trim();
        }
        return summary;
    }

    private static String withoutSummaryFooter(String text) {
        int start = summaryFooterStart(text);
        return (start < 0 ? text : text.substring(0, start)).trim();
    }

    /**
     * Returns whether a single line of written directions is a dispensing metadata footer line
     * (localized quantity, mitte, repeats, or refill line).
     *
     * @param line String single line of directions, possibly {@code null}
     * @return boolean {@code true} if the line is a dispensing metadata line
     */
    public static boolean isDispensingLine(String line) {
        return line != null && line.indexOf('\n') < 0 && line.indexOf('\r') < 0
                && summaryFooterStart(line.strip()) == 0;
    }

    /**
     * Chart outlines can have the line breaks replaced by spaces. Only drop a suffix of complete
     * dispensing fields. A label within directions ("if pain repeats: take ...") is clinical text.
     */
    private static int summaryFooterStart(String text) {
        Matcher field = SUMMARY_FIELD.matcher(text);
        int start = -1;
        boolean found = field.find();
        while (found) {
            int labelStart = field.start();
            int valueStart = field.end();
            boolean refill = field.start("refill") >= 0;
            boolean quantity = field.start("quantity") >= 0;
            found = field.find();
            int end = echoedContentEnd(text, valueStart, found ? field.start() : text.length());
            String value = text.substring(valueStart, withoutNoSubs(text, valueStart, end)).strip();
            if (!isSummaryValue(value, refill, quantity)) {
                start = -1;
            } else if (start < 0) {
                start = labelStart;
            }
        }
        return start;
    }

    private static boolean isSummaryValue(String value, boolean refill, boolean quantity) {
        if (refill) return SUMMARY_REFILL.matcher(value).matches();
        if (!quantity) return StringUtils.isNumeric(value) || ZERO_REFILLS.matcher(value).matches();
        return isRecognizedWrittenQuantity(value, null, null);
    }

    private record Footer(int start, int amountStart, int amountEnd, int repeatStart, int repeatEnd, int end) {
    }

    private record LabelPair(String quantity, String repeats, Pattern written) {
        LabelPair(String quantity, String repeats) {
            this(quantity, repeats, Pattern.compile("\\h*+(?:" + quantity + "|" + repeats + ")\\h*+", WRITTEN_LABEL_FLAGS));
        }
    }

    private static final List<LabelPair> TRANSLATED_LABELS = List.of(
            new LabelPair("Qté/Mitte:", "Répétitions:"),
            new LabelPair("Cant/Mitte:", "Repite:"),
            new LabelPair("Qtd/Mitte:", "Repetições:"),
            new LabelPair("Ilość/Mitte:", "ponownie:"));

    private static String companionLabel(String prefix, boolean quantity) {
        for (LabelPair pair : TRANSLATED_LABELS) {
            if (pair.written().matcher(prefix).matches()) {
                return quantity ? pair.repeats() : pair.quantity();
            }
        }
        return quantity ? "Repeats:" : "Qty:";
    }

    /** One complete, separately labelled field. All offsets refer to the original prescription. */
    record SingleField(boolean quantityField, int labelStart, int valueStart, int valueEnd, int end) {
        boolean matches(String text, String quantity, String unit, Integer repeats) {
            String written = text.substring(valueStart, valueEnd);
            return quantityField
                    ? StringUtils.isNotBlank(quantity) && (isQuantityField(written, null, null) || numberedPackage(written) != null
                            || StringUtils.isNotBlank(unit) && RxUtil.isBareQuantity(quantity)
                                    && matchesStoredDispenseAmount(written, quantity, unit))
                            && (matchesStoredDispenseAmount(written, quantity, unit)
                            || matchesReviewQuantity(written, quantity, unit))
                    : repeats != null && repeats.toString().equals(refillCount(written));
        }

        boolean matchesOnlyRecordedField(String text, String quantity, String unit, Integer repeats) {
            return (quantityField ? repeats == null : StringUtils.isBlank(quantity)) && matches(text, quantity, unit, repeats);
        }

        String replace(String text, String quantity, String unit, Integer repeats) {
            String written = text.substring(valueStart, valueEnd);
            String amount = quantityWithPackage(quantity, unit, quantityField ? measuredPackageUnit(written) : null);
            if (quantityField && amount.isEmpty() || !quantityField && repeats == null)
                throw new ConflictingInstructionsException();
            String prefix = text.substring(labelStart, valueStart);
            String companion = companionLabel(prefix, quantityField);
            String value = matches(text, quantity, unit, repeats) ? written
                    : quantityField ? amount : repeats.toString();
            String line = prefix + value;
            if (quantityField && repeats != null) line += " " + companion + repeats;
            if (!quantityField && !amount.isEmpty()) line = companion + amount + " " + line;
            return text.substring(0, labelStart) + line + text.substring(valueEnd);
        }
    }

    /** Finds a single labelled line only when the text has no second quantity or repeat label. */
    static SingleField singleField(String text) {
        return singleField(text, false);
    }

    private static SingleField singleField(String text, boolean issuing) {
        if (text == null) return null;
        Matcher quantity = SINGLE_QUANTITY_LABEL.matcher(text);
        Matcher repeats = SINGLE_REPEAT_LABEL.matcher(text);
        boolean hasQuantity = quantity.find();
        if (hasQuantity == repeats.find()) return null;
        Matcher label = hasQuantity ? quantity : repeats;
        int start = label.start();
        int valueStart = label.end();
        if (label.find() || !text.substring(lineStart(text, start), start).isBlank()) return null;
        int lineEnd = valueStart;
        while (lineEnd < text.length() && text.charAt(lineEnd) != '\n' && text.charAt(lineEnd) != '\r') lineEnd++;
        int end = echoedContentEnd(text, start, lineEnd);
        if (!hasQuantity && issuing) {
            Matcher count = WRITTEN_REPEATS.matcher(text).region(start, end);
            if (!count.matches() || count.start(1) == count.end(1)) return null;
            return new SingleField(false, start, count.start(1), count.end(1), end);
        }
        int valueEnd = withoutNoSubs(text, valueStart, end);
        valueStart = skipHorizontalSpace(text, valueStart, valueEnd);
        if (valueStart >= valueEnd) return null;
        if (!hasQuantity && !StringUtils.isNumeric(text.substring(valueStart, valueEnd))
                && !ZERO_REFILLS.matcher(text).region(valueStart, valueEnd).matches()) return null;
        return new SingleField(hasQuantity, start, valueStart, valueEnd, end);
    }

    private static int withoutNoSubs(String text, int start, int end) {
        String suffix = "No Subs";
        int token = end - suffix.length();
        if (token <= start || !text.regionMatches(true, token, suffix, 0, suffix.length())
                || !Character.isWhitespace(text.charAt(token - 1))) return end;
        while (token > start && Character.isWhitespace(text.charAt(token - 1))) token--;
        return token;
    }

    private enum DispensingCheck {
        HISTORICAL_QUANTITY, HISTORICAL_REPEATS, BEFORE_ISSUE
    }

    /**
     * Removes matching quantity and repeat fields for renewal, retaining notes and limited-use codes.
     *
     * @param text String stored directions, possibly null
     * @param storedQuantity String recorded quantity
     * @param storedUnitName String separate dispense unit, if present
     * @return String directions and any limited-use codes, or the original text when no footer is recognized
     * @since 2026-11-28
     */
    public static String removeFrom(String text, String storedQuantity, String storedUnitName) {
        return removeFrom(text, storedQuantity, storedUnitName, null);
    }

    /** Removes the footer only when it agrees with the available historical dispensing fields. */
    public static String removeFrom(String text, String storedQuantity, String storedUnitName, Integer repeats) {
        return removeFrom(text, storedQuantity, storedUnitName, repeats, null, true);
    }

    /** Keeps directions and notes surrounding the source dispensing line when preparing a renewal. */
    public static String removeFrom(String text, String storedQuantity, String storedUnitName, Integer repeats,
                             String pharmacy, boolean substitutionRecorded) {
        Footer footer = reviewedFooter(text, storedQuantity, storedUnitName, repeats);
        String directions;
        if (footer == null) {
            SingleField single = singleField(text);
            if (single == null || !single.matchesOnlyRecordedField(text, storedQuantity, storedUnitName, repeats)
                    && writtenPackageUnit(text, storedQuantity, storedUnitName, repeats) == null) return text;
            directions = withoutFields(text, single.labelStart(), substitutionRecorded ? single.end() : single.valueEnd(), pharmacy, true);
        } else {
            // Preserve a written substitution restriction when the source checkbox cannot carry it forward.
            int end = substitutionRecorded ? footer.end() : afterRefillCount(text, footer.repeatEnd());
            directions = withoutFields(text, footer.start(), end, pharmacy, true);
        }
        return Objects.equals(directions, text) ? text : directions.replace("\r\n", "\n").replace('\r', '\n');
    }

    /**
     * Returns the directions and notes surrounding a matched dispensing line, excluding limited-use codes.
     *
     * @param text String stored directions, possibly null
     * @param storedQuantity String recorded quantity
     * @param storedUnitName String separate dispense unit, if present
     * @return String patient directions and notes, or the original text when the dispensing fields cannot be matched
     * @since 2026-11-28
     */
    public static String beforeFooter(String text, String storedQuantity, String storedUnitName) {
        return beforeFooter(text, storedQuantity, storedUnitName, null);
    }

    /** Removes only the matched dispensing fields and the adjacent, separately recorded pharmacy instruction. */
    public static String beforeFooter(String text, String storedQuantity, String storedUnitName, String pharmacy) {
        return beforeFooter(text, storedQuantity, storedUnitName, pharmacy, null);
    }

    public static String beforeFooter(String text, String storedQuantity, String storedUnitName, String pharmacy, Integer repeats) {
        Footer footer = reviewedFooter(text, storedQuantity, storedUnitName, null);
        return footer == null ? withoutSingleField(text, storedQuantity, storedUnitName, repeats, pharmacy, false)
                : withoutFields(text, footer.start(), footer.end(), pharmacy, false);
    }

    static String withoutSingleField(String text, String quantity, String unit, Integer repeats, String pharmacy,
                                     boolean retainRestrictionsAndCodes) {
        SingleField field = singleField(text);
        if (field == null || !field.matchesOnlyRecordedField(text, quantity, unit, repeats)) return text;
        return withoutFields(text, field.labelStart(), retainRestrictionsAndCodes ? field.valueEnd() : field.end(),
                pharmacy, retainRestrictionsAndCodes);
    }

    private static String withoutFields(String text, int start, int end, String pharmacy, boolean retainCodes) {
        String before = text.substring(0, start).stripTrailing();
        String after = text.substring(end).strip();
        if (StringUtils.isNotBlank(pharmacy)) {
            String note = pharmacy.replace("\r\n", "\n").replace('\r', '\n').stripTrailing();
            // Prefer the pharmacy copy after the footer when the same words also appear in the directions.
            String following = after.replace("\r\n", "\n").replace('\r', '\n');
            int noteStart = followingPharmacyNote(following, note);
            if (noteStart >= 0) {
                after = joinSections(following.substring(0, noteStart).stripTrailing(),
                        following.substring(noteStart + note.length()).stripLeading());
            } else {
                before = withoutPrecedingPharmacyNote(before, note);
            }
        }
        if (!retainCodes) {
            before = withoutTrailingLimitedUseCodes(before);
            if (after.contains(LIMITED_USE_LABEL)) {
                after = after.lines().filter(line -> {
                    String field = line.strip();
                    return !field.startsWith(LIMITED_USE_LABEL) || !hasOnlyLimitedUseCodes(field, 0, field.length());
                }).collect(java.util.stream.Collectors.joining("\n")).strip();
            }
        }
        return joinSections(before, after);
    }

    /** Only complete numeric limited-use fields and blank lines may separate a footer from its pharmacy note. */
    private static int followingPharmacyNote(String text, String note) {
        int start = 0;
        while (start < text.length()) {
            int end = start + note.length();
            if (text.startsWith(note, start) && (end == text.length() || text.charAt(end) == '\n')) return start;
            int next = text.indexOf('\n', start);
            if (next < 0) break;
            String field = text.substring(start, next).strip();
            if (!hasOnlyLimitedUseCodes(field, 0, field.length())) break;
            start = next + 1;
        }
        return -1;
    }

    private static String withoutPrecedingPharmacyNote(String before, String note) {
        String text = before.replace("\r\n", "\n").replace('\r', '\n');
        int end = text.length();
        if (!text.equals(note) && !text.endsWith("\n" + note)) {
            end = endBeforeLimitedUseCodes(text, end, true);
            String preceding = text.substring(0, end);
            if (!preceding.equals(note) && !preceding.endsWith("\n" + note)) return before;
        }
        return joinSections(text.substring(0, end - note.length()).stripTrailing(), text.substring(end).stripLeading());
    }

    private static String joinSections(String before, String after) {
        return after.isEmpty() ? before : before.isEmpty() ? after : before + "\n" + after;
    }

    /**
     * Removes trailing limited-use codes from the patient-facing portion of a recognized prescription.
     * The pharmacy or renewal copy retains these codes.
     *
     * @param text String directions after the dispensing and pharmacy fields are removed, possibly null
     * @return String directions before a trailing limited-use code, or the original text if none is present
     * @since 2026-11-28
     */
    public static String removeLimitedUseCodes(String text) {
        return text == null ? null : withoutTrailingLimitedUseCodes(text);
    }

    private static String withoutTrailingLimitedUseCodes(String text) {
        int end = stripEnd(text, text.length());
        int beforeCodes = endBeforeLimitedUseCodes(text, end, true);
        return beforeCodes == end ? text : text.substring(0, beforeCodes);
    }

    /**
     * Joins a dispense amount and its separate unit for an editable or printed quantity field.
     *
     * @param quantity String recorded dispense amount, possibly already including its unit
     * @param unitName String separate dispense unit, if present
     * @return String combined display text, or an empty string for a missing quantity
     * @since 2026-11-28
     */
    public static String quantityWithUnit(String quantity, String unitName) {
        String amount = StringUtils.stripToEmpty(quantity);
        String unit = StringUtils.stripToEmpty(unitName);
        if (amount.isEmpty() || unit.isEmpty() || Strings.CI.equals(unit, "null")) return amount;
        return RxUtil.hasDispensingSuffix(amount, unit) ? amount : amount + " " + unit;
    }

    /**
     * Updates the generated fields in an echoed REST instruction, retaining the original labels,
     * line endings, substitution instruction, limited-use codes and authored text.
     *
     * @param text String echoed prescription directions, possibly null
     * @param storedQuantity String previously recorded dispense amount
     * @param storedUnit String previously recorded dispense unit
     * @param storedRepeats Integer previously recorded repeat count
     * @param quantity String replacement dispense amount
     * @param unit String replacement dispense unit
     * @param repeats Integer replacement repeat count
     * @return String directions with the verified dispensing fields updated, or the original text when none is present
     * @throws ConflictingInstructionsException when the written fields cannot be matched to the recorded values
     * @since 2026-11-28
     */
    public static String updateEchoed(String text, String storedQuantity, String storedUnit, Integer storedRepeats,
                                      String quantity, String unit, Integer repeats) {
        boolean amountChanged = !Objects.equals(quantity, storedQuantity) || !Objects.equals(unit, storedUnit);
        boolean repeatsChanged = !Objects.equals(repeats, storedRepeats);
        if (text == null || (!amountChanged && !repeatsChanged)) return text;
        Footer footer = echoedFooter(text, storedQuantity, storedUnit, storedRepeats, false);
        if (footer == null) return text;
        String amount = text.substring(footer.amountStart(), footer.amountEnd());
        String count = text.substring(footer.repeatStart(), footer.repeatEnd());
        return text.substring(0, footer.amountStart()) + (amountChanged
                ? quantityWithPackage(quantity, unit, writtenPackageUnit(text, storedQuantity, storedUnit, storedRepeats)) : amount)
                + text.substring(footer.amountEnd(), footer.repeatStart()) + (repeatsChanged ? Objects.toString(repeats, "") : count)
                + text.substring(footer.repeatEnd());
    }

    /**
     * An echoed instruction contains conflicting dispensing fields and requires a prescriber edit.
     *
     * @since 2026-11-29
     */
    public static final class ConflictingInstructionsException extends IllegalArgumentException {
        private final boolean unconfirmedUnit;

        private ConflictingInstructionsException() { this(false); }

        private ConflictingInstructionsException(boolean unconfirmedUnit) {
            super("Reconcile the written dispensing instructions with the recorded quantity and repeats before prescribing.");
            this.unconfirmedUnit = unconfirmedUnit;
        }

        public static ConflictingInstructionsException unconfirmedUnit() { return new ConflictingInstructionsException(true); }
        public boolean hasUnconfirmedUnit() { return unconfirmedUnit; }
    }

    private static Footer echoedFooter(String text, String quantity, String unit, Integer repeats, boolean issuing) {
        Footer matched = null;
        boolean additionalField = false;
        int end = text.length();
        while (end > 0) {
            int start = lineStart(text, end);
            int contentEnd = echoedContentEnd(text, start, end);
            Footer candidate = footerOnLine(text, start, contentEnd, true,
                    issuing ? WRITTEN_QUANTITY_LABEL : QUANTITY_LABEL, issuing ? WRITTEN_REPEATS : REPEATS);
            int prefixEnd = candidate == null ? contentEnd : candidate.start();
            int prefixStart = lineStart(text, prefixEnd);
            if (hasUnreconciledFields(text, prefixStart, prefixEnd)) throw new ConflictingInstructionsException();
            additionalField |= hasAdditionalField(text, prefixStart, prefixEnd, quantity, unit);
            if (candidate != null) {
                String prefix = text.substring(prefixStart, prefixEnd).strip();
                if (prefixStart == lineStart(text, candidate.repeatStart()) && !allowsInlineFooter(prefix))
                    throw new ConflictingInstructionsException();
                if (matched != null || !matchesRecordedFooter(text, candidate, quantity, unit, repeats)) {
                    throw new ConflictingInstructionsException();
                }
                matched = candidate;
            }
            // A localized footer can span two lines. Resume before its quantity line.
            end = beforeLineBreak(text, prefixStart);
        }
        if (matched != null && additionalField) throw new ConflictingInstructionsException();
        return matched;
    }

    /** A complete sentence can precede a dispensing pair in any language. Leave unfinished pharmacy prose for review. */
    static boolean allowsInlineFooter(String prefix) {
        return prefix.isEmpty() || ".!?。！？".indexOf(prefix.charAt(prefix.length() - 1)) >= 0
                || prefix.matches("(?isu)(?:take|apply|rub|instill|instil|prendre)\\b.*");
    }

    private static boolean matchesRecordedFooter(String text, Footer candidate, String quantity, String unit, Integer repeats) {
        String amount = text.substring(candidate.amountStart(), candidate.amountEnd());
        String count = text.substring(candidate.repeatStart(), candidate.repeatEnd());
        return (matchesStoredDispenseAmount(amount, quantity, unit)
                || StringUtils.isNotBlank(quantity) && matchesReviewQuantity(amount, quantity, unit))
                && Objects.toString(repeats, "").equals(refillCount(count));
    }

    private static int echoedContentEnd(String text, int start, int end) {
        int firstCode = text.indexOf(LIMITED_USE_LABEL, start, end);
        int contentEnd = firstCode >= 0 && hasOnlyLimitedUseCodes(text, firstCode, end) ? firstCode : end;
        while (contentEnd > start && Character.isWhitespace(text.charAt(contentEnd - 1))) contentEnd--;
        return contentEnd;
    }

    private static boolean hasAdditionalField(String text, int start, int end, String quantity, String unit) {
        if (WRITTEN_REPEATS.matcher(text).region(start, end).find()) return true;
        Matcher labels = QUANTITY_LABEL.matcher(text).region(start, end);
        int amountStart = -1;
        while (labels.find()) {
            if (amountStart >= 0 && isQuantityField(text.substring(amountStart, labels.start()), quantity, unit)) return true;
            amountStart = labels.end();
        }
        return amountStart >= 0 && isQuantityField(text.substring(amountStart, end), quantity, unit);
    }

    private static boolean isQuantityField(String field, String quantity, String unit) {
        String amount = RxUtil.normalizeDispenseSpacing(field).strip();
        if (amount.isEmpty() || isDispenseAmount(amount, quantity, unit)) return true;
        for (Pattern pattern : COMPOUND_AMOUNTS) {
            Matcher extended = pattern.matcher(amount);
            if (extended.lookingAt() && isDispenseUnit(amount.substring(extended.end()).strip())) return true;
        }
        return false;
    }

    /** A quantity/repeats pair with extra text or another pair requires a prescriber to reconcile it. */
    private static boolean hasUnreconciledFields(String text, int start, int end) {
        if (end <= start) return false;
        Matcher quantity = QUANTITY_LABEL.matcher(text).region(start, end);
        if (quantity.find() && REPEAT_FIELD.matcher(text).region(quantity.end(), end).find()) return true;
        // A repeat field at the beginning of a line can also belong to the previous quantity line.
        Matcher repeats = REPEAT_FIELD.matcher(text).region(start, end);
        if (!repeats.find() || !text.substring(start, repeats.start()).isBlank()) return false;
        int previousEnd = beforeLineBreak(text, start);
        return previousEnd >= 0 && QUANTITY_LABEL.matcher(text).region(lineStart(text, previousEnd), previousEnd).find();
    }

    private static int quantityLineEnd(String text, int start, int repeatLabel) {
        return text.substring(start, repeatLabel).isBlank() ? beforeLineBreak(text, start) : repeatLabel;
    }

    private static Footer reviewedFooter(String text, String quantity, String unit, Integer repeats) {
        if (text == null) return null;
        int last = endBeforeLimitedUseCodes(text, stripEnd(text, text.length()), false);
        for (int end = last; end > 0; ) {
            int start = lineStart(text, end);
            int code = text.indexOf(LIMITED_USE_LABEL, start, end);
            if (code >= 0 && !hasOnlyLimitedUseCodes(text, code, end)) return null;
            Footer footer = footerOnLine(text, start, echoedContentEnd(text, start, end), false, QUANTITY_LABEL, WRITTEN_REPEATS);
            if (footer != null) {
                String written = text.substring(footer.amountStart(), footer.amountEnd());
                String count = text.substring(footer.repeatStart(), footer.repeatEnd());
                // Written zero is a claim about refills. A missing historical count cannot corroborate it.
                boolean matchingRepeats = repeats == null ? !ZERO_REFILLS.matcher(count).matches()
                        : repeats.toString().equals(refillCount(count));
                // Only a complete, separately recorded field can be removed from the middle of authored notes.
                if (end != last && (StringUtils.isBlank(quantity) || text.substring(0, footer.start()).isBlank()
                        || !text.substring(lineStart(text, footer.start()), footer.start()).isBlank())) return null;
                if (isDispenseAmount(written, quantity, unit) && matchesReviewQuantity(written, quantity, unit)
                        && matchingRepeats) {
                    return footer;
                }
                return null;
            }
            end = beforeLineBreak(text, start);
        }
        return null;
    }

    private static boolean matchesReviewQuantity(String written, String quantity, String unit) {
        String recorded = Objects.toString(RxUtil.recordedDispenseText(quantity, unit), "");
        if (RxUtil.matchesDispensingQuantity(written, recorded, true)) return true;
        if (RxUtil.isBareQuantity(written) && StringUtils.isNotBlank(quantity)
                && RxUtil.matchesDispensingQuantity(written, quantity)) return true;
        if (numberedPackage(written) != null && matchesStoredDispenseAmount(written, quantity, unit)) return true;
        if (StringUtils.isNotBlank(unit) && RxUtil.isDispenseUnit(unit)
                && RxUtil.matchesDispensingQuantity(recorded, "")
                && written.equals(Objects.toString(quantity, "") + unit)) return true;
        // A separately recorded container may omit the measured package size written on the prescription.
        int size = written.indexOf(" (");
        return size > 0 && isDispenseAmount(written, null, null)
                && RxUtil.matchesDispensingQuantity(written.substring(0, size), recorded);
    }

    /** Returns the historical written quantity when a recognizable dispensing line disagrees with the chart. */
    public static String conflictingQuantity(String text, String quantity, String unit) {
        if (StringUtils.isBlank(quantity)) return null;
        Footer conflict = conflictingFooter(text, quantity, unit, null, DispensingCheck.HISTORICAL_QUANTITY);
        return conflict == null ? null : text.substring(conflict.amountStart(), conflict.amountEnd());
    }

    /** Returns the original refill wording when its numeric count is unclear or disagrees with the chart. */
    public static String conflictingRepeats(String text, String recordedRepeats) {
        if (!StringUtils.isNumeric(recordedRepeats)) return null;
        Footer conflict = conflictingFooter(text, null, null, DoseText.ofNumericText(recordedRepeats), DispensingCheck.HISTORICAL_REPEATS);
        return conflict == null ? null : text.substring(conflict.repeatStart(), conflict.repeatEnd());
    }

    /** Whether an explicitly written refill count disagrees with the proposed value, including a missing one. */
    public static boolean requiresRefillReconciliation(String text, Integer repeats) {
        return conflictingFooter(text, null, null, Objects.toString(repeats, null), DispensingCheck.HISTORICAL_REPEATS) != null;
    }

    /** Refuses a new number of refills that the end of the directions contradicts. */
    public static void requireReconciledRefills(String text, Integer repeats) {
        if (requiresRefillReconciliation(text, repeats)) {
            throw new ConflictingInstructionsException();
        }
    }

    /** Checks the quantity and repeats before a new prescription or renewal is issued. */
    public static void requireConsistentDispensing(String text, String quantity, String unit, Integer repeats) {
        if (RxUtil.conflictingDispenseCount(text, quantity, unit)
                || conflictingFooter(text, quantity, unit, Objects.toString(repeats, null), DispensingCheck.BEFORE_ISSUE) != null) {
            throw new ConflictingInstructionsException();
        }
    }

    /** A newly written pair of dispensing fields must agree with the proposed order before it is saved. */
    static void requireAuthoredFields(String written, String count, String quantity, String unit, Integer repeats) {
        if (StringUtils.isBlank(quantity) || repeats == null || !repeats.toString().equals(refillCount(count))
                || !matchesStoredDispenseAmount(written, quantity, unit) && !matchesReviewQuantity(written, quantity, unit)) {
            throw new ConflictingInstructionsException();
        }
    }

    private static Footer conflictingFooter(String text, String quantity, String unit, String repeats, DispensingCheck check) {
        if (text == null) return null;
        int end = text.length();
        while (end > 0) {
            int start = lineStart(text, end);
            int contentEnd = echoedContentEnd(text, start, end);
            Footer footer = footerOnLine(text, start, contentEnd, true, WRITTEN_QUANTITY_LABEL, WRITTEN_REPEATS);
            if (footer != null) {
                String written = text.substring(footer.amountStart(), footer.amountEnd());
                if (check == DispensingCheck.BEFORE_ISSUE && written.isBlank()) return footer;
                String writtenRepeats = text.substring(footer.repeatStart(), footer.repeatEnd());
                // An empty repeat field makes no claim about refills. Its written quantity still needs checking.
                if (check != DispensingCheck.HISTORICAL_QUANTITY && !writtenRepeats.isEmpty()
                        && !Objects.equals(repeats, refillCount(writtenRepeats))) return footer;
                if (check != DispensingCheck.HISTORICAL_REPEATS && quantityConflicts(written, quantity, unit)) return footer;
                start = lineStart(text, footer.start());
            } else {
                Footer conflict = standaloneConflict(text, start, contentEnd, quantity, unit, repeats, check);
                if (conflict != null) return conflict;
            }
            end = beforeLineBreak(text, start);
        }
        return null;
    }

    /** A label at the beginning of its own line can record just one dispensing field. */
    private static Footer standaloneConflict(String text, int start, int end, String quantity, String unit,
            String repeats, DispensingCheck check) {
        int label = skipHorizontalSpace(text, start, end);
        if (check != DispensingCheck.HISTORICAL_QUANTITY) {
            Footer conflict = writtenRefillConflict(text, label, end, repeats);
            if (conflict != null) return conflict;
        }
        Matcher amount = WRITTEN_QUANTITY_LABEL.matcher(text).region(label, end);
        if (check != DispensingCheck.HISTORICAL_REPEATS && amount.lookingAt()) {
            int valueEnd = withoutNoSubs(text, amount.end(), end);
            int valueStart = skipHorizontalSpace(text, amount.end(), valueEnd);
            String written = text.substring(valueStart, valueEnd);
            if (check == DispensingCheck.BEFORE_ISSUE && written.isBlank()) {
                return new Footer(label, valueStart, valueEnd, end, end, end);
            }
            if (quantityConflicts(written, quantity, unit)) {
                return new Footer(label, valueStart, valueEnd, end, end, end);
            }
        }
        return null;
    }

    private static String refillCount(String written) {
        return ZERO_REFILLS.matcher(written).matches() ? "0" : DoseText.ofNumericText(written);
    }

    private static Footer writtenRefillConflict(String text, int start, int end, String repeats) {
        Matcher label = SINGLE_REPEAT_LABEL.matcher(text).region(start, end);
        if (!label.find() || label.start() != start
                && !WRITTEN_QUANTITY_LABEL.matcher(text).region(start, label.start()).find()) return null;
        Matcher count = WRITTEN_REPEATS.matcher(text).region(label.start(), end);
        if (count.matches()) {
            if (count.group(1).isEmpty() || Objects.equals(repeats, refillCount(count.group(1)))) return null;
            return new Footer(start, end, end, count.start(1), count.end(1), end);
        }
        // A numeric field such as "3?" or "3 or 4" records uncertainty. Retain its wording for review.
        int value = skipHorizontalSpace(text, label.end(), end);
        return NUMERIC_REFILL_START.matcher(text).region(value, end).lookingAt()
                ? new Footer(start, end, end, value, end, end) : null;
    }

    private static boolean quantityConflicts(String written, String quantity, String unit) {
        String comparison = written;
        int separator = com.google.common.base.Ascii.toLowerCase(written).indexOf(" of ");
        if (separator > 0) {
            // Compare a measured container using the existing package grammar. Keep its written wording.
            String measured = written.substring(0, separator) + " (" + written.substring(separator + 4).strip() + ")";
            if (measuredPackageUnit(measured) != null) comparison = measured;
        }
        return isRecognizedWrittenQuantity(comparison, quantity, unit)
                && (StringUtils.isBlank(quantity) || !matchesStoredDispenseAmount(written, quantity, unit)
                        && !matchesReviewQuantity(comparison, quantity, unit));
    }

    private static boolean isRecognizedWrittenQuantity(String written, String quantity, String unit) {
        return !written.isEmpty() && (RxUtil.matchesDispensingQuantity(written, "")
                || numberedPackage(written) != null || isQuantityField(written, quantity, unit));
    }

    /** Returns the measured container from a written footer that agrees with the recorded quantity and repeats. */
    public static String writtenPackageUnit(String text, String quantity, String unit, Integer repeats) {
        if (text == null || !text.contains(" (")) return null;
        Footer footer = reviewedFooter(text, quantity, unit, repeats);
        String written;
        if (footer != null) {
            written = text.substring(footer.amountStart(), footer.amountEnd());
        } else {
            SingleField field = singleField(text);
            if (field == null || !field.quantityField() || !field.matches(text, quantity, unit, repeats)) return null;
            written = text.substring(field.valueStart(), field.valueEnd());
        }
        String measuredUnit = measuredPackageUnit(written);
        if (measuredUnit == null) return null;
        String recorded = Objects.toString(RxUtil.recordedDispenseText(quantity, unit), "");
        return RxUtil.matchesDispensingQuantity(written.substring(0, written.indexOf(" (")), recorded)
                || RxUtil.matchesDispensingQuantity(written, recorded) ? measuredUnit : null;
    }

    private static String measuredPackageUnit(String written) {
        int numberEnd = dispenseNumberEnd(written);
        if (numberEnd <= 0 || written.indexOf(" (") <= numberEnd) return null;
        String unit = written.substring(numberEnd).strip();
        return isDispenseUnit(unit) ? unit : null;
    }

    /** Attaches a verified package size only to another count of the same container. */
    static String quantityWithPackage(String quantity, String unit, String sourcePackageUnit) {
        String amount = quantityWithUnit(quantity, unit);
        if (sourcePackageUnit == null) return amount;
        int size = sourcePackageUnit.indexOf(" (");
        int number = dispenseNumberEnd(amount);
        if (size < 1 || number == 0) return amount;
        String source = dispenseUnitKey(sourcePackageUnit.substring(0, size).strip());
        String target = dispenseUnitKey(amount.substring(number).strip());
        if (!CONTAINER_UNITS.contains(target) || !CONTAINER_UNITS.contains(source)) return amount;
        boolean same = source.equals(target) || (source + "s").equals(target) || (target + "s").equals(source)
                || (source + "es").equals(target) || (target + "es").equals(source);
        return same ? amount + sourcePackageUnit.substring(size) : amount;
    }

    /** Keeps a measured package in a reusable favourite when the separate storage fields contain only a count and container. */
    public static String favoriteDirections(String text, String quantity, String unit, Integer repeats,
                                           boolean noSubstitutions, String carriedPackageUnit) {
        // A written refill count, including zero, may be the only record of what was prescribed.
        if (repeats == null && requiresRefillReconciliation(text, null)) {
            throw new ConflictingInstructionsException();
        }
        // The written footer can be the only place the favourite can store a bottle or package size.
        if (writtenPackageUnit(text, quantity, unit, repeats) != null) return text;
        String directions = removeFrom(text, quantity, unit, repeats, null, noSubstitutions);
        String amount = quantityWithPackage(quantity, unit, carriedPackageUnit);
        if (amount.equals(quantityWithUnit(quantity, unit))) return directions;
        String footer = forIssue(false, amount, null, repeats);
        return StringUtils.isBlank(directions) ? footer : directions + "\n" + footer;
    }

    /** Formats only the dispensing fields recorded on the order, including an explicit zero. */
    public static String forIssue(boolean mitte, String quantity, String unit, Integer repeats) {
        return forIssue(null, mitte, quantity, unit, repeats, null);
    }

    /** Includes a package measurement from the verified written footer when the order fields omit it. */
    public static String forIssue(String directions, boolean mitte, String quantity, String unit, Integer repeats) {
        return forIssue(directions, mitte, quantity, unit, repeats, null);
    }

    /** Uses the new directions' package size first, then the verified measurement from the staged source. */
    public static String forIssue(String directions, boolean mitte, String quantity, String unit, Integer repeats,
                                  String carriedPackageUnit) {
        String written = writtenPackageUnit(directions, quantity, unit, repeats);
        String amount = quantityWithPackage(quantity, unit, written != null ? written : carriedPackageUnit);
        String writtenQuantity = amount.isEmpty() ? "" : (mitte ? "Mitte:" : "Qty:") + amount;
        if (repeats == null) return writtenQuantity;
        return (writtenQuantity.isEmpty() ? "" : writtenQuantity + " ") + "Repeats:" + repeats;
    }

    /** Copies authored directions and notes while leaving generation of the new dispensing line to the writer. */
    public static String directionsForIssue(String text, String quantity, String unit, Integer repeats) {
        requireConsistentDispensing(text, quantity, unit, repeats);
        if (text == null) return "";
        Footer footer = echoedFooter(text, quantity, unit, repeats, true);
        int start, end;
        if (footer == null) {
            SingleField single = singleField(text, true);
            if (single == null || !single.matches(text, quantity, unit, repeats)) return text;
            start = single.labelStart();
            end = single.quantityField() ? single.valueEnd() : afterRefillCount(text, single.valueEnd());
        } else {
            start = footer.start();
            end = afterRefillCount(text, footer.repeatEnd());
        }
        String directions = text.substring(0, start).stripTrailing();
        String after = text.substring(end).strip();
        return after.isEmpty() ? directions : directions.isEmpty() ? after : directions + "\n" + after;
    }

    private static int afterRefillCount(String text, int digitsEnd) {
        return digitsEnd < text.length() && REFILL_TERMINATORS.indexOf(text.charAt(digitsEnd)) >= 0 ? digitsEnd + 1 : digitsEnd;
    }

    private static Footer footerOnLine(String text, int lastLineStart, int end, boolean allowEmptyRepeats,
            Pattern quantityLabel, Pattern repeatField) {
        Matcher repeats = repeatField.matcher(text).region(lastLineStart, end);
        if (!repeats.find() || (repeats.start(1) == repeats.end(1) && !allowEmptyRepeats)) return null;

        int amountEnd = quantityLineEnd(text, lastLineStart, repeats.start());
        if (amountEnd < 0) return null;
        Matcher labels = quantityLabel.matcher(text).region(lineStart(text, amountEnd), amountEnd);
        int footerStart = -1;
        int amountStart = -1;
        while (labels.find()) {
            footerStart = labels.start();
            amountStart = labels.end();
        }
        if (footerStart < 0) return null;
        while (amountStart < amountEnd && Character.isWhitespace(text.charAt(amountStart))) amountStart++;
        while (amountEnd > amountStart && Character.isWhitespace(text.charAt(amountEnd - 1))) amountEnd--;
        return new Footer(footerStart, amountStart, amountEnd, repeats.start(1), repeats.end(1), end);
    }

    private static int endBeforeLimitedUseCodes(String text, int end, boolean standalone) {
        while (end > 0) {
            int start = lineStart(text, end);
            int firstCode = text.indexOf(LIMITED_USE_LABEL, start, end);
            if (firstCode < 0 || (standalone && !text.substring(start, firstCode).isBlank())
                    || !hasOnlyLimitedUseCodes(text, firstCode, end)) break;
            end = stripEnd(text, firstCode);
        }
        return end;
    }

    private static boolean hasOnlyLimitedUseCodes(String text, int start, int end) {
        int index = start;
        while (index < end) {
            if (!text.startsWith(LIMITED_USE_LABEL, index)) return false;
            index = skipHorizontalSpace(text, index + LIMITED_USE_LABEL.length(), end);
            int digits = index;
            while (index < end && text.charAt(index) >= '0' && text.charAt(index) <= '9') index++;
            if (digits == index) return false;
            index = skipHorizontalSpace(text, index, end);
        }
        return true;
    }

    private static int skipHorizontalSpace(String text, int index, int end) {
        while (index < end) {
            char ch = text.charAt(index);
            if (ch != '\t' && ch != '\u180E' && Character.getType(ch) != Character.SPACE_SEPARATOR) break;
            index++;
        }
        return index;
    }

    private static int beforeLineBreak(String text, int lineStart) {
        if (lineStart >= 2 && text.charAt(lineStart - 1) == '\n' && text.charAt(lineStart - 2) == '\r') {
            return lineStart - 2;
        }
        return lineStart - 1;
    }

    private static int lineStart(String text, int end) {
        while (end > 0 && text.charAt(end - 1) != '\n' && text.charAt(end - 1) != '\r') end--;
        return end;
    }

    private static int stripEnd(String text, int end) {
        while (end > 0 && Character.isWhitespace(text.charAt(end - 1))) end--;
        return end;
    }

    private static boolean isDispenseAmount(String amount, String storedQuantity, String storedUnitName) {
        if (matchesStoredDispenseAmount(amount, storedQuantity, storedUnitName)) {
            return true;
        }
        int numberEnd = dispenseNumberEnd(amount);
        return numberEnd > 0 && isDispenseUnit(amount.substring(numberEnd).strip());
    }

    /** Keeps larger or ambiguous written counts available for review without assigning them a number. */
    private static String numberedPackage(String text) {
        if (text == null) return null;
        Matcher prefix = PACKAGE_COUNT_PREFIX.matcher(text);
        if (!prefix.lookingAt() || text.charAt(prefix.end() - 1) == '-') return null;
        String unit = text.substring(prefix.end()).stripTrailing();
        if (!RxUtil.isDispenseUnit(unit)) return null;
        int count = writtenCount(text.substring(0, prefix.end()).stripTrailing());
        return count < 0 ? text : count + " " + unit;
    }

    /** Recognizes a complete English count up to 999 for comparison with an existing dispensing field. */
    private static int writtenCount(String words) {
        String[] tokens = Ascii.toLowerCase(words).split("[\\h-]++", 6);
        int first = QUANTITY_WORDS.indexOf(tokens[0]);
        int offset = 0;
        int hundred = 0;
        if (tokens.length >= 2 && first > 0 && first < 10 && "hundred".equals(tokens[1])) {
            hundred = first * 100;
            if (tokens.length == 2) return hundred;
            offset = "and".equals(tokens[2]) ? 3 : 2;
        }
        int remaining = tokens.length - offset;
        if (remaining < 1 || remaining > 2) return -1;
        int small = QUANTITY_WORDS.indexOf(tokens[offset]);
        if (remaining == 1 && small >= 0 && (hundred == 0 || small > 0)) return hundred + small;
        int tens = QUANTITY_TENS.indexOf(tokens[offset]);
        if (tens < 0) return -1;
        int units = remaining == 1 ? 0 : QUANTITY_WORDS.indexOf(tokens[offset + 1]);
        if (remaining == 2 && (units < 1 || units > 9)) return -1;
        return hundred + 10 * (tens + 2) + units;
    }

    private static boolean matchesStoredDispenseAmount(String amount, String storedQuantity, String storedUnitName) {
        if (StringUtils.isBlank(storedQuantity)) {
            return amount.isEmpty();
        }
        String actual = plainDispenseText(amount);
        String qty = plainDispenseText(storedQuantity);
        String unit = plainDispenseText(storedUnitName);
        String recorded = StringUtils.isEmpty(unit) ? qty : quantityWithUnit(qty, unit);
        if (Objects.equals(actual, recorded) || StringUtils.isNotEmpty(unit) && Objects.equals(actual, qty + unit)) return true;
        String writtenPackage = numberedPackage(actual);
        String recordedPackage = numberedPackage(recorded);
        if (writtenPackage == null && recordedPackage == null) return false;
        String left = Objects.requireNonNullElse(writtenPackage, actual);
        String right = Objects.requireNonNullElse(recordedPackage, recorded);
        return Strings.CI.equals(left, right) || RxUtil.matchesDispensingQuantity(left, right);
    }

    // FindSecBugs IMPROPER_UNICODE: NFC compares recorded dispensing fields only. Authored directions retain their spelling.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "NFC compares recorded dispensing fields only. Authored directions retain their spelling.")
    private static String plainDispenseText(String text) {
        if (text == null) return null;
        String comparison = RxUtil.normalizeDispenseSpacing(Normalizer.normalize(text, Normalizer.Form.NFC));
        return DoseText.withPlainNumbers(StringUtils.normalizeSpace(comparison));
    }

    private static int dispenseNumberEnd(String amount) {
        int end = DoseText.numberEnd(amount, 0);
        if (end > 0 && end + 1 < amount.length() && amount.charAt(end) == '/'
                && StringUtils.isNumeric(amount.substring(0, end))) {
            int denomEnd = end + 1;
            while (denomEnd < amount.length() && amount.charAt(denomEnd) >= '0' && amount.charAt(denomEnd) <= '9') {
                denomEnd++;
            }
            if (denomEnd > end + 1 && (denomEnd == amount.length()
                    || (amount.charAt(denomEnd) != '/' && amount.charAt(denomEnd) != '.'))) {
                return denomEnd;
            }
        }
        return end;
    }

    private static final Set<String> CONTAINER_UNITS = Set.of(
            "bottle", "bottles", "tube", "tubes", "vial", "vials",
            "amp", "amps", "ampoule", "ampoules", "ampule", "ampules",
            "syringe", "syringes", "pen", "pens", "cartridge", "cartridges",
            "inhaler", "inhalers", "sachet", "sachets", "packet", "packets",
            "pkg", "pkgs", "pack", "packs", "package", "packages",
            "box", "boxes", "jar", "jars", "can", "cans", "canister", "canisters",
            "bag", "bags", "pouch", "pouches", "blister", "blisters", "blister pack", "blister packs",
            "prefilled syringe", "prefilled syringes", "pre-filled/ml",
            "kit", "kits", "tray", "trays", "carton", "cartons",
            "applicator", "applicators", "dropper", "droppers", "pump", "pumps",
            "flacon", "flacons", "boite", "boites", "bo\u00EEte", "bo\u00EEtes");

    private static final Set<String> DISPENSE_UNITS = Set.of(
            "tab", "tabs", "tablet", "tablets",
            "cap", "caps", "capsule", "capsules",
            "caplet", "caplets", "pill", "pills",
            "lozenge", "lozenges", "troche", "troches",
            "supp", "supps", "suppository", "suppositories",
            "patch", "patches", "wafer", "wafers", "film", "films", "strip", "strips",
            "gum", "gums", "pellet", "pellets", "granule", "granules",
            "insert", "inserts", "implant", "implants", "ring", "rings", "disk", "disks", "sponge", "sponges",
            "puff", "puffs", "spray", "sprays",
            "act", "actuation", "actuations", "inh", "inhalation", "inhalations",
            "dose", "doses", "drop", "drops", "gtt", "gtts",
            "pad", "pads", "wipe", "wipes", "swab", "swabs", "stick", "sticks", "scoop", "scoops",
            "unit", "units", "iu", "u", "each", "ea", "pc", "pcs", "piece", "pieces",
            "ml", "l", "dl", "mcl", "ul", "\u03BCl", "cc",
            "g", "gm", "gram", "grams", "mg", "mcg", "μg", "kg", "oz", "tsp", "tbsp",
            "comprime", "comprimes", "comprim\u00E9", "comprim\u00E9s",
            "gelule", "gelules", "g\u00E9lule", "g\u00E9lules");

    private static final Set<String> SUPPLY_TIME_UNITS = Set.of(
            "d", "day", "days", "w", "wk", "wks", "week", "weeks", "m", "mo", "mos", "month", "months",
            "jour", "jours", "semaine", "semaines", "mois");

    private static boolean isProductUnit(String unit) {
        return CONTAINER_UNITS.contains(unit) || DISPENSE_UNITS.contains(unit);
    }

    /** Vocabulary lookup key only. Stored units and written evidence retain their original spelling. */
    // FindSecBugs IMPROPER_UNICODE: compare the written unit using canonical accents and the two accepted micro signs.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "NFC and root-locale casing are used only for comparison; the authored prescription text is preserved")
    static String dispenseUnitKey(String unit) {
        // NFC maps the Kelvin sign to K. Keep that distinct from a prescribed kilogram.
        if (unit.indexOf('\u212A') >= 0) return unit;
        return RxUtil.normalizeDispenseSpacing(Normalizer.normalize(unit, Normalizer.Form.NFC))
                .strip().toLowerCase(Locale.ROOT).replace('µ', 'μ');
    }

    static boolean isDispenseUnit(String unit) {
        if (unit.isEmpty()) return true;
        String normalized = dispenseUnitKey(unit);
        int qualifier = normalized.indexOf('(');
        if (qualifier < 0) return isProductUnit(normalized) || SUPPLY_TIME_UNITS.contains(normalized);
        // A count followed by another count can be clinical dosing prose, e.g. "tablets (2 tabs)".
        if (!normalized.endsWith(")") || !CONTAINER_UNITS.contains(normalized.substring(0, qualifier).stripTrailing())) return false;
        String size = normalized.substring(qualifier + 1, normalized.length() - 1).strip();
        int numberEnd = DoseText.numberEnd(size, 0);
        return numberEnd > 0 && isProductUnit(size.substring(numberEnd).strip());
    }
}
