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

package io.github.carlos_emr.carlos.prescript.util;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.managers.PrescriptionWriteException;
import io.github.carlos_emr.carlos.prescript.sig.DispenseCountParser;
import io.github.carlos_emr.carlos.prescript.sig.ExactAmount;
import io.github.carlos_emr.carlos.prescript.sig.ParsedSig;
import io.github.carlos_emr.carlos.prescript.sig.ProductContext;
import io.github.carlos_emr.carlos.prescript.sig.SigClarification;
import io.github.carlos_emr.carlos.prescript.sig.SigDispense;
import io.github.carlos_emr.carlos.prescript.sig.SigParser;
import io.github.carlos_emr.carlos.utility.DoseText;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.prescript.data.RxCodesData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.data.StagedSig;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class RxUtil {

    private static String defaultPattern = "yyyy/MM/dd";
    private static Locale locale = Locale.CANADA;
    private static final Logger logger = MiscUtils.getLogger();
    private static final String LOG_UTILITY_FAILURE = "Prescription utility operation failed ({})";
    private static final String FORM_TABLET = "tablet";
    private static final String FORM_TABLETS = "tablets";
    private static final String FORM_CAPSULE = "capsule";
    private static final String FORM_CAPSULES = "capsules";
    private static final String KEY_INSTRUCTION = "instruction";
    private static final String KEY_SPECIAL_INSTRUCTION = "special_instruction";
    private static final Pattern PICKUP_TIME_PATTERN = Pattern.compile("(?:[01]?\\d|2[0-3]):[0-5]\\d");
    private static final Pattern PICKUP_DATE_PATTERN = Pattern.compile("\\d{4}-\\d{1,2}-\\d{1,2}");
    private static final Pattern LEADING_LEGACY_VERB = Pattern.compile("^(?:take|apply|rub)\\b", Pattern.CASE_INSENSITIVE);
    private static final List<Pattern> LEGACY_DISPENSING_TOKENS = legacyDispensingTokens();

    public static Date StringToDate(String Expression) {
        return StringToDate(Expression, defaultPattern);
    }

    public static Date StringToDate(String Expression, String pattern) {
        try {
            SimpleDateFormat df = new SimpleDateFormat(pattern, locale);

            return df.parse(Expression);
        } catch (Exception _) {
            return null;
        }
    }

    /**
     * Reads a prescription's pick-up time as the card's Pick Up Time box gives it: a 24-hour {@code H:mm}
     * or {@code HH:mm}, which is also how the card shows it again (issue #4799). It was read with the
     * 12-hour {@code hh:mm}, which turned 12:00 to 12:59 into 00:00 to 00:59.
     *
     * @param value the posted time
     * @return the time of day, or {@code null} if it cannot be read
     */
    public static Date parsePickupTime(String value) {
        if (value == null || !PICKUP_TIME_PATTERN.matcher(value.trim()).matches()) {
            return null;
        }
        return StringToDate(value.trim(), "HH:mm");
    }

    /** Reads a real pick-up day without allowing the lenient date parser to roll it into another day. */
    public static Date parsePickupDate(String value) {
        if (value == null || !PICKUP_DATE_PATTERN.matcher(value.trim()).matches()) {
            return null;
        }
        try {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", locale);
            format.setLenient(false);
            return format.parse(value.trim());
        } catch (java.text.ParseException _) {
            return null;
        }
    }

    public static String DateToString(Date Expression) {
        return DateToString(Expression, defaultPattern);
    }

    public static String DateToString(Calendar Expression) {
        if (Expression == null) return DateToString(null, defaultPattern);
        return DateToString(Expression.getTime(), defaultPattern);
    }

    public static String DateToString(Date Expression, String pattern) {
        if (Expression != null) {
            SimpleDateFormat df = new SimpleDateFormat(pattern, locale);

            return df.format(Expression);
        } else {
            return "";
        }
    }

    public static String DateToString(Date Expression, String pattern, Locale locale2) {
        if (Expression != null) {
            SimpleDateFormat df = new SimpleDateFormat(pattern, locale2);

            return df.format(Expression);
        } else {
            return "";
        }
    }

    public static Date Today() {
        return (java.util.GregorianCalendar.getInstance().getTime());
    }

    public static int BoolToInt(boolean Expression) {
        if (Expression == true) {
            return 1;
        } else {
            return 0;
        }
    }

    public static boolean IntToBool(int Expression) {
        return (Expression != 0);
    }

    /**
     * Renders a structured dose as text: the exact plain decimal of {@link DoseText#of(float)}, with
     * no trailing zero, no exponent and no rounding.
     *
     * <p>The Rx page and the quantity callback parse this text back with {@code Double.parseDouble},
     * and the Rx page posts it back as the dose, so the digits are never grouped (a 1000-unit dose
     * rendered as "1,000" made that parse throw), the decimal separator is the dot whatever the
     * server's default locale is, and the text reads back to the same stored float. It was rounded
     * to three decimal places until #6185: a stored 0.0625 was shown as "0.062", and saving the
     * page stored 0.062.
     */
    public static String FloatToString(float value) {
        return DoseText.of(value);
    }

    public static float StringToFloat(String value) {
        return Float.parseFloat(value);
    }

    /** Legacy records use zero or -1 for an unknown dose bound. A positive opposite bound is evidence on its own. */
    public static boolean isOnlyRecordedDoseBound(float bound, float oppositeBound) {
        return Float.isFinite(bound) && bound > 0 && (oppositeBound == 0 || oppositeBound == -1);
    }

    /** A recorded dose unit when the record distinguishes it from the product and the dispense unit. */
    public static String recordedDoseUnit(String unit, String form, String strength, String explicitDose) {
        if (org.apache.commons.lang3.StringUtils.isBlank(unit)
                || org.apache.commons.lang3.Strings.CI.equals("null", unit.strip())) return null;
        if (org.apache.commons.lang3.StringUtils.isNotBlank(explicitDose)
                || org.apache.commons.lang3.StringUtils.isBlank(strength)
                || org.apache.commons.lang3.Strings.CI.equals(unit.strip(), org.apache.commons.lang3.StringUtils.trimToNull(form))
                || isCountedForm(unit.strip())) return unit;
        return null;
    }

    private static final Pattern DOSE_WORD_OR_PERCENT = Pattern.compile("\\p{L}++|%");
    private static final Set<String> AMOUNT_WORDS = Set.of("up", "to", "or", "and", "a", "one", "two", "three",
            "four", "five", "six", "seven", "eight", "nine", "ten", "half", "halves", "quarter", "quarters", "\u00e0");

    /** Adds the recorded dose unit to a bare amount or written range. An already worded dose keeps its own units. */
    public static String recordedDoseText(String dose, String unit) {
        if (!hasUnitName(dose) || !hasUnitName(unit)) return dose;
        String amount = dose.strip();
        if (DoseText.numberEnd(amount, 0) == amount.length()) return recordedDispenseText(dose, unit);
        Matcher words = DOSE_WORD_OR_PERCENT.matcher(dose);
        while (words.find()) {
            if (!AMOUNT_WORDS.contains(lowerCase(words.group()))) return dose;
        }
        return recordedDispenseText(dose, unit);
    }

    public static Object IIf(boolean Expression, Object TruePart, Object FalsePart) {
        if (Expression == true) {
            return TruePart;
        } else {
            return FalsePart;
        }
    }

    public static String joinArray(Object[] array) {
        String ret = "";
        int i;
        for (i = 0; i < array.length; i++) {
            ret += "'" + String.valueOf(array[i]) + "'";
            if (i < array.length - 1) {
                ret += ", ";
            }
        }

        return ret;
    }

    public static String replace(String expression, String searchFor, String replaceWith) {
        if (expression != null) {
            StringBuilder buf = new StringBuilder(expression);

            int pos = -1;

            while (true) {
                pos = buf.indexOf(searchFor, pos);

                if (pos > -1) {
                    buf.delete(pos, pos + searchFor.length());
                    buf.insert(pos, replaceWith);

                    pos += replaceWith.length();
                } else {
                    break;
                }
            }

            return buf.toString();
        } else {
            return null;
        }
    }

    /**
     * Method for calculating creatinine clearance takes age, weight in kg and CREATININE values an returns Clcr
     * age must be greater than zero.
     * weight must be greater than zero
     */
    public static int getClcr(int age, double weight, double sCr, boolean female) throws Exception {
        return (int) Math.round(getClcrUnrounded(age, weight, sCr, female));
    }

    /** Classify renal guidance using the actual value, before presentation rounding. */
    public static double getClcrUnrounded(int age, double weight, double sCr, boolean female) throws Exception {
        if (age < 0) {
            throw new Exception("age must be greater than 0");
        }
        if (weight < 0) {
            throw new Exception("weight must be greater than 0");
        }
        if (sCr < 0) {
            throw new Exception("sCr must be greater than 0");
        }

        double Clcr = (140 - age) * weight / (sCr * 0.8);
        if (female) {
            Clcr = Clcr * 0.85;
        }

        return Clcr;
    }

    public static double findNDays(String durationUnit) {
        return SigDispense.daysInDurationUnit(durationUnit);
    }

    public static Double findNPerDay(String frequency) {
        return SigDispense.dosesPerDay(frequency);
    }

    /**
     * The unit of a quantity typed with one ("2.5 mL" gives "mL"): the text with its amount taken
     * out.
     *
     * <p>Only the amount itself is removed. The amount used to be the first run of digits and every
     * copy of those digits was deleted, so "2.5 mL" left the unit ".5 mL" and was printed as
     * {@code Qty:2 .5 mL} (#6185), and "1 bottle (120 mL)" left "bottle (20 mL)".
     *
     * @param qStr the quantity as typed or stored, which may be {@code null}
     * @return the unit, or {@code null} when the text has no amount or nothing besides it
     */
    public static String getUnitNameFromQuantityText(String qStr) {
        if (qStr == null) {
            return null;
        }
        NumberToken amount = findFirstQuantityAmount(qStr);
        if (amount == null) {
            return null;
        }
        String unit = (qStr.substring(0, amount.start) + qStr.substring(amount.end)).trim();
        return unit.isEmpty() ? null : unit;
    }

    /** Returns the first numeric amount available for legacy quantity displays. */
    public static String getQuantityFromQuantityText(String qStr) {
        if (qStr == null) {
            return null;
        }
        NumberToken amount = findFirstQuantityAmount(qStr);
        return amount == null ? null : DoseText.ofNumericText(amount.value);
    }

    private record DispenseQuantity(String text, String unit, BigDecimal amount) {}

    private static DispenseQuantity parseDispenseQuantity(String input) {
        if (input == null || input.isBlank()) {
            return new DispenseQuantity(null, null, null);
        }
        String trimmed = input.strip();
        NumberToken token = findDecimalAt(trimmed, 0);
        if (token == null) {
            return new DispenseQuantity(input, null, null);
        }
        String unit = trimmed.substring(skipDispenseSpace(trimmed, token.end)).stripTrailing();
        // In "1 bottle (120 mL)" the parenthesis qualifies the package. A
        // second number outside it may be a range, fraction, or grouped amount.
        if (!unit.isEmpty() && !isDispenseUnit(unit)) {
            return new DispenseQuantity(input, null, null);
        }
        BigDecimal amount = new BigDecimal(token.value);
        return new DispenseQuantity(amount.stripTrailingZeros().toPlainString(),
                unit.isEmpty() ? null : unit, amount);
    }

    /** Recognizes a complete dispensing unit or measured package without interpreting free-text directions. */
    public static boolean isDispenseUnit(String unit) {
        return StringUtils.isNotBlank(unit) && PrescriptionDispensingFooter.isDispenseUnit(unit.strip());
    }

    /** Comparison spelling for dispense fields copied from printed or localized prescription text. */
    public static String normalizeDispenseSpacing(String text) {
        return text.replace('\u00a0', ' ').replace('\u2007', ' ').replace('\u202f', ' ');
    }

    /** Skips the separator after a dispensing amount, leaving the following unit exactly as written. */
    public static int skipDispenseSpace(String text, int index) {
        while (index < text.length()) {
            char c = text.charAt(index);
            if (!Character.isWhitespace(c) && Character.getType(c) != Character.SPACE_SEPARATOR) break;
            index++;
        }
        return index;
    }

    /** Returns the dispensing unit recorded with the quantity, including an explicitly matching dose unit. */
    public static String recordedDispenseUnit(String unitName) {
        return hasUnitName(unitName) ? unitName.strip() : null;
    }

    /** Combines recorded dispense fields for text exports while preserving the authored quantity. */
    public static String recordedDispenseText(String quantity, String unit) {
        if (!hasUnitName(quantity)) return null;
        if (!hasUnitName(unit)) return quantity;
        String amount = quantity.stripTrailing();
        String suffix = unit.strip();
        return hasDispensingSuffix(amount, suffix) ? quantity : amount + " " + suffix;
    }

    static boolean hasDispensingSuffix(String amount, String unit) {
        String shown = PrescriptionDispensingFooter.dispenseUnitKey(amount);
        String suffix = PrescriptionDispensingFooter.dispenseUnitKey(unit);
        int start = shown.length() - suffix.length();
        return shown.endsWith(suffix)
                && (start == 0 || !Character.isLetter(shown.codePointBefore(start)));
    }

    /** Extends an integer token across a simple fraction ("1/2") when no further "/" or "." follows. */
    private static int fractionEnd(String text, int start, int numeratorEnd) {
        if (numeratorEnd + 1 >= text.length() || text.charAt(numeratorEnd) != '/') {
            return numeratorEnd;
        }
        for (int i = start; i < numeratorEnd; i++) {
            if (!isDigit(text.charAt(i))) {
                return numeratorEnd;
            }
        }
        int denomEnd = numeratorEnd + 1;
        while (denomEnd < text.length() && isDigit(text.charAt(denomEnd))) {
            denomEnd++;
        }
        if (denomEnd == numeratorEnd + 1) {
            return numeratorEnd;
        }
        if (denomEnd < text.length() && (text.charAt(denomEnd) == '/' || text.charAt(denomEnd) == '.')) {
            return numeratorEnd;
        }
        return denomEnd;
    }

    /**
     * Applies the duration named by a staged Mitte quantity, such as seven days. The legacy
     * duration fields represent whole days, weeks or months. If a fractional amount equals a
     * whole number of days, use that duration. Otherwise use the original quantity to calculate
     * the end date and leave the structured duration empty.
     *
     * @param rx staged prescription with its dispense amount and unit separated
     * @return whether the dispense unit represents a Mitte duration
     */
    public static boolean applyMitteDuration(RxPrescriptionData.Prescription rx) {
        if (!rx.isMitte()) {
            return false;
        }
        if (rx.isDurationSpecifiedByUser() && (courseDays(rx).signum() > 0 || rx.isFavoriteCourse() && rx.hasRecordedDuration())) {
            return true;
        }
        rx.setDurationSpecifiedByUser(false);
        String unit = mitteDurationUnit(rx);
        Integer duration = Drug.wholeQuantity(rx.getQuantity());
        if (duration == null) {
            ExactAmount days = mitteDurationInDays(rx, unit);
            if (days.numerator().signum() > 0) {
                try {
                    duration = days.numerator().divide(days.denominator(), 0, RoundingMode.UNNECESSARY).intValueExact();
                    unit = "D";
                } catch (ArithmeticException _) {
                    // The structured fields cannot represent this number of days exactly.
                }
            }
        }
        if (duration != null && duration <= 0) duration = null;
        rx.setDuration(Objects.toString(duration, null));
        rx.setDurationUnit(duration == null ? null : unit);
        return true;
    }

    /**
     * Calculates the period covered by a time-based supply and all authorized repeats.
     * Round up once because the stored end date has day precision.
     *
     * @param rx prescription with its dispense amount and unit separated
     * @return days covered, or zero if the dispense quantity does not state a positive duration
     */
    public static int mitteEndDateDays(RxPrescriptionData.Prescription rx) {
        if (!rx.isMitte()) {
            return 0;
        }
        ExactAmount days = mitteDurationInDays(rx, mitteDurationUnit(rx));
        long fills = 1L + Math.max(0, rx.getRepeat());
        return new ExactAmount(days.numerator().multiply(BigDecimal.valueOf(fills)), days.denominator()).ceilingUnits();
    }

    private static BigDecimal courseDays(RxPrescriptionData.Prescription rx) {
        String duration = StringUtils.trimToEmpty(rx.getDuration());
        if (!isStringToNumber(duration)) return BigDecimal.ZERO;
        int daysPerUnit = (int) findNDays(StringUtils.defaultString(rx.getDurationUnit()));
        return new BigDecimal(duration).multiply(BigDecimal.valueOf(daysPerUnit));
    }

    private static String mitteDurationUnit(RxPrescriptionData.Prescription rx) {
        // isMitte recognizes day, week and month spellings and abbreviations.
        return String.valueOf(Character.toUpperCase(rx.getUnitName().charAt(0)));
    }

    private static ExactAmount mitteDurationInDays(RxPrescriptionData.Prescription rx, String unit) {
        String quantity = DoseText.ofNumericText(rx.getQuantity());
        // The formatter leaves exponents that exceed its plain-decimal limit untouched.
        if (!isBareQuantity(quantity) || quantity.indexOf('e') >= 0 || quantity.indexOf('E') >= 0) {
            return ExactAmount.ZERO;
        }
        ExactAmount amount = ExactAmount.parse(quantity);
        if (amount.numerator().signum() <= 0) {
            return ExactAmount.ZERO;
        }
        return new ExactAmount(amount.numerator().multiply(BigDecimal.valueOf((int) findNDays(unit))), amount.denominator());
    }

    /**
     * Derives the duration from the quantity when the directions state none: the quantity divided
     * by the units taken per duration unit (dose per administration, administrations per day, days
     * per unit). A duration the directions state is returned as parsed. The parser resets the
     * quantity before reading the directions, so the typed quantity is captured first and restored
     * when the parser calculated none.
     *
     * @return the duration in the parsed duration unit, or null when a quantity unit (a Mitte
     *         quantity), a missing quantity or a zero dose leaves it incalculable, or without a prescription
     */
    public static String findDuration(RxPrescriptionData.Prescription rx) {
        if (rx == null) return null;
        String typedQuantity = rx.getQuantity();
        String typedUnit = rx.getUnitName();
        StagedSig.QuantityOrigin priorOrigin = rx.getStagedSig().quantityOrigin();
        String priorDefault = rx.getDefaultQuantity();
        boolean suggested = priorOrigin.isSuggested();
        DispenseQuantity quantity = parseDispenseQuantity(typedQuantity);
        instrucParser(rx);
        boolean hasTypedUnit = hasUnitName(typedUnit);
        boolean restoredTyped = false;
        if (quantity.text() != null && ((!suggested && !"0".equals(quantity.text()))
                || calculatedNoQuantity(rx) || quantity.amount() == null
                || quantity.unit() != null || hasTypedUnit)) {
            restoredTyped = true;
            if (hasTypedUnit) {
                rx.setQuantity(typedQuantity);
                rx.setUnitName(typedUnit);
            } else {
                applyQuantityText(rx, typedQuantity);
            }
            if (suggested) {
                rx.restoreQuantityOriginAndDefault(priorOrigin, priorDefault);
            }
        }
        if (rx.isDurationSpecifiedByUser()) {
            return rx.getDuration();
        }
        if (quantity.amount() == null || quantity.unit() != null || hasTypedUnit || rx.getPrn()) {
            return null;
        }
        return wholeDurationUnits(restoredTyped ? typedQuantity : rx.getQuantity(), rx, rx.getDurationUnit());
    }

    /** Finds the first numeric amount, including a decimal or simple fraction, in recorded quantity text. */
    private static NumberToken findFirstQuantityAmount(String text) {
        for (int index = 0; index < text.length(); index++) {
            NumberToken token = findDecimalAt(text, index);
            if (token != null) {
                int end = fractionEnd(text, token.start, token.end);
                return end == token.end ? token : new NumberToken(text, token.start, end);
            }
        }
        return null;
    }

    public static String wholeDurationUnits(RxPrescriptionData.Prescription rx, String durationUnit) {
        return rx == null ? null : wholeDurationUnits(rx.getQuantity(), rx, durationUnit);
    }

    private static String durationCoveredBy(String quantity, ExactAmount dose, String frequency, String durationUnit) {
        return SigDispense.durationCoveredBy(quantity, dose, frequency, durationUnit);
    }

    /** True when the unit name is non-blank and not the legacy placeholder string {@code "null"}. */
    public static boolean hasUnitName(String unitName) {
        return unitName != null && !unitName.isBlank()
                && !org.apache.commons.lang3.Strings.CI.equals("null", unitName.strip());
    }

    /**
     * Parsed leading decimal or simple fraction amount (normalized via {@link DoseText#ofNumericText})
     * and recognized dispense unit split from a single quantity string.
     *
     * @param amount String normalized leading numeric or fractional amount
     * @param unit String recognized dispense unit
     * @since 2026-11-28
     */
    public record QuantityParts(String amount, String unit) {
    }

    /**
     * Reports whether quantity text gives an amount alone, such as {@code 2.5} or {@code 1/2}.
     *
     * @param text quantity text, which can be null
     * @return whether the full text is a decimal or simple fraction
     */
    public static boolean isBareQuantity(String text) {
        if (StringUtils.isBlank(text)) {
            return false;
        }
        String trimmed = text.strip();
        int start = trimmed.startsWith("+") || trimmed.startsWith("-") ? 1 : 0;
        int end = DoseText.numberEnd(trimmed, start);
        return end > start && fractionEnd(trimmed, start, end) == trimmed.length();
    }

    /**
     * Splits a leading decimal or simple fraction amount and clean dispense unit (such as
     * {@code "2.5 mL"}, {@code "1/2 bottle"}, or {@code "1 bottle (120 mL)"}) when the suffix passes
     * {@link Drug#isEmbeddedDispenseUnit}.
     *
     * @param text String quantity text to inspect, which may be {@code null}
     * @return QuantityParts when {@code text} splits cleanly into amount and dispense unit, otherwise {@code null}
     */
    public static QuantityParts splitLeadingQuantityAndUnit(String text) {
        if (StringUtils.isBlank(text)) {
            return null;
        }
        String trimmed = text.strip();
        int end = DoseText.numberEnd(trimmed, 0);
        if (end == 0) {
            return null;
        }
        end = fractionEnd(trimmed, 0, end);
        if (end == trimmed.length()) {
            return null;
        }
        String unit = trimmed.substring(skipDispenseSpace(trimmed, end));
        if (!Drug.isEmbeddedDispenseUnit(unit) || !isDispenseUnit(unit)) {
            return null;
        }
        return new QuantityParts(DoseText.ofNumericText(trimmed.substring(0, end)), unit);
    }

    /**
     * Applies submitted quantity text onto a staged prescription, splitting a clean leading decimal
     * or simple fraction amount and dispense unit while preserving ambiguous ranges
     * ({@code "1 to 2 bottles"}) or word-only quantities ({@code "one bottle"}) unsplit.
     *
     * @param rx RxPrescriptionData.Prescription staged prescription to update
     * @param quantityText String submitted quantity text
     */
    public static void applyQuantityText(RxPrescriptionData.Prescription rx, String quantityText) {
        String trimmed = StringUtils.trimToEmpty(quantityText);
        if (trimmed.isEmpty()) {
            rx.setQuantity("0");
            rx.setUnitName(null);
            return;
        }
        QuantityParts split = splitLeadingQuantityAndUnit(trimmed);
        if (split != null) {
            rx.setQuantity(split.amount());
            rx.setUnitName(split.unit());
            applyMitteDuration(rx);
            return;
        }
        rx.setQuantity(DoseText.ofNumericText(trimmed));
        rx.setUnitName(null);
    }

    /**
     * Applies the prescriber's configured default quantity onto a staged prescription, splitting any
     * embedded dispense unit (such as {@code "30 mL"}) while preserving {@link StagedSig.QuantityOrigin#DEFAULT}
     * and the original trimmed default string.
     *
     * @param rx         RxPrescriptionData.Prescription staged prescription to update
     * @param defaultQty String configured default quantity, possibly {@code null}
     */
    public static void applyDefaultQuantity(RxPrescriptionData.Prescription rx, String defaultQty) {
        if (rx == null) {
            return;
        }
        applyQuantityText(rx, defaultQty);
        rx.restoreQuantityOriginAndDefault(StagedSig.QuantityOrigin.DEFAULT, StringUtils.trimToNull(defaultQty));
    }

    /**
     * Normalizes a carried-over prescription's stored quantity and unit before staging: splits a
     * clean embedded unit when {@code sourceUnitName} is blank (or matches the embedded unit),
     * normalizes pure numeric quantities with {@link DoseText#ofNumericText}, and preserves
     * non-numeric/fractional quantities together with any existing {@code sourceUnitName}.
     *
     * @param rx RxPrescriptionData.Prescription target staged prescription
     * @param sourceQuantity String stored quantity value, which may be {@code null}
     * @param sourceUnitName String stored dispense unit, which may be {@code null}
     */
    public static void normalizeCarriedQuantity(RxPrescriptionData.Prescription rx,
                                                String sourceQuantity,
                                                String sourceUnitName) {
        String unitName = sourceUnitName == null ? null : sourceUnitName.strip();
        String quantity = sourceQuantity;
        QuantityParts split = splitLeadingQuantityAndUnit(quantity);
        if (split != null) {
            if (StringUtils.isBlank(unitName)) {
                quantity = split.amount();
                unitName = split.unit();
            } else if (PrescriptionDispensingFooter.dispenseUnitKey(split.unit())
                    .equals(PrescriptionDispensingFooter.dispenseUnitKey(unitName.strip()))) {
                quantity = split.amount();
                unitName = unitName.strip();
            }
        }
        String normalized = DoseText.ofNumericText(quantity);
        rx.setCarriedDispenseDisplay(normalized, unitName, PrescriptionDispensingFooter.writtenPackageUnit(
                rx.getSpecial(), sourceQuantity, sourceUnitName, rx.getRecordedRepeat()));
        // Historical rows have no explicit-course flag. A recorded course that differs from
        // the original time-based supply must survive renewal and subsequent quantity edits.
        BigDecimal recordedDays = courseDays(rx);
        if (recordedDays.signum() > 0 && rx.isMitte()) {
            ExactAmount suppliedDays = mitteDurationInDays(rx, mitteDurationUnit(rx));
            if (suppliedDays.denominator().multiply(recordedDays)
                    .compareTo(suppliedDays.numerator()) != 0 || directionsStateCourse(rx)) {
                rx.setDurationSpecifiedByUser(true);
            }
        } else if (recordedDays.signum() > 0 && hasRecordedCountedCourse(rx, recordedDays)) {
            rx.setDurationSpecifiedByUser(true);
        }
    }

    private static boolean hasRecordedCountedCourse(RxPrescriptionData.Prescription rx, BigDecimal recordedDays) {
        ParsedSig directions = readStoredDirections(rx);
        if (directions.durationSpecifiedByUser()) return true;
        DispenseQuantity supply = parseDispenseQuantity(rx.getQuantity());
        if (supply.unit() != null || supply.amount() == null) return false;
        // Compare in days before rounding can hide surplus tablets in a pack. Ten daily doses
        // cover more than a recorded week. Named weekdays still require complete verified weeks.
        String unit = directions.calendarDependent() ? "W" : "D";
        String covered = wholeDurationUnits(rx.getQuantity(), supply, rx, unit, directions);
        return covered != null && recordedDays.compareTo(
                new BigDecimal(covered).multiply(BigDecimal.valueOf((int) findNDays(unit)))) != 0;
    }

    /** Whether the length covers the refills too: 30 tablets with 2 repeats for {@code 1 tab daily x 90 days}. */
    public static boolean coversAllFills(RxPrescriptionData.Prescription rx) {
        // A renewal loads the saved course without a new parse. Check its duration against the
        // written order before deciding whether repeats extend the treatment window.
        if (rx != null && rx.getRepeat() > 0 && confirmsRefillOrder(trimSpecial(rx), rx)) {
            return true;
        }
        if (!hasRefillableCountedCourse(rx)) {
            return false;
        }
        String quantity = rx.getQuantity();
        DispenseQuantity parsed = parseDispenseQuantity(quantity);
        if (parsed.unit() != null || parsed.amount() == null || parsed.amount().signum() <= 0) {
            return false;
        }
        ParsedSig directions = readStoredDirections(rx);
        if (directions.calendarDependent()) {
            // A named weekday cannot be reduced to an average daily rate. Only compare
            // whole, verified cycles of the saved schedule with the written course.
            // A refill may split a week. Check the combined supply against the complete pattern.
            BigDecimal total = parsed.amount().multiply(BigDecimal.valueOf(1L + rx.getRepeat()));
            DispenseQuantity allFills = new DispenseQuantity(total.toPlainString(), null, total);
            String weeks = wholeDurationUnits(allFills.text(), allFills, rx, "W", directions);
            return weeks != null && new BigDecimal(weeks).multiply(BigDecimal.valueOf(7))
                    .compareTo(courseDays(rx)) == 0;
        }
        String coveredDays = wholeDurationUnits(quantity, parsed, rx, "D", directions);
        if (coveredDays == null || new BigDecimal(coveredDays).signum() <= 0) {
            return false;
        }
        int sites = directions.suggestionSites();
        if (sites == 0) {
            return false;
        }
        return fillsCoverCourseRange(rx, directions, sites, ExactAmount.parse(quantity));
    }

    private static boolean hasRefillableCountedCourse(RxPrescriptionData.Prescription rx) {
        if (rx == null || rx.getRepeat() <= 0 || rx.getPrn()
                || hasUnitName(rx.getUnitName()) || rx.isMitte()
                || !isBareQuantity(rx.getQuantity()) || !isStringToNumber(rx.getDuration())) {
            return false;
        }
        return findNDays(StringUtils.defaultString(rx.getDurationUnit())) > 0;
    }

    private static boolean fillsCoverCourseRange(RxPrescriptionData.Prescription rx, ParsedSig directions,
                                                 int sites, ExactAmount oneFillQty) {
        ExactAmount maxDose = effectiveDoseAmount(rx, directions, false);
        if (maxDose == null || maxDose.numerator().signum() <= 0) {
            return false;
        }
        ExactAmount courseLength = ExactAmount.parse(rx.getDuration().strip());
        ExactAmount neededAtMax = previewDispenseAmount(
                maxDose, sites, rx.getFrequencyCode(), null, courseLength, rx.getDurationUnit(), rx);
        if (neededAtMax == null || neededAtMax.numerator().signum() <= 0) {
            return false;
        }
        ExactAmount totalQty = oneFillQty.times(BigDecimal.valueOf(1L + rx.getRepeat()));
        if (totalQty.isAbove(neededAtMax)) {
            return false;
        }
        ExactAmount minDose = effectiveDoseAmount(rx, directions, true);
        ExactAmount lowerDose = minDose != null && minDose.numerator().signum() > 0 && !minDose.isAbove(maxDose)
                ? minDose : maxDose;
        ExactAmount neededAtMin = lowerDose.sameValue(maxDose) ? neededAtMax
                : previewDispenseAmount(lowerDose, sites, rx.getFrequencyCode(), null, courseLength, rx.getDurationUnit(), rx);
        if (neededAtMin == null || neededAtMin.numerator().signum() <= 0) {
            return false;
        }
        // Require total fills to cover at least 80% of the recorded course so bare container counts
        // (e.g., "1" or "2" inhalers on a 30-day Rx) cannot falsely collapse refills.
        return !neededAtMin.times(8).isAbove(totalQty.times(10));
    }

    private static ExactAmount effectiveDoseAmount(RxPrescriptionData.Prescription rx, ParsedSig directions, boolean min) {
        ExactAmount exact = min ? rx.getExactTakeMinAmount() : rx.getExactTakeMaxAmount();
        if (exact != null) {
            return exact;
        }
        float stored = min ? rx.getTakeMin() : rx.getTakeMax();
        if (!Float.isFinite(stored) || stored <= 0f) {
            return null;
        }
        ExactAmount parsed = min ? directions.minDose() : directions.maxDose();
        if (!parsed.isZero()) {
            RxPrescriptionData.Prescription probe = new RxPrescriptionData.Prescription(0, null, 0);
            probe.setTakeMax(parsed.numerator(), parsed.denominator());
            if (Float.compare(probe.getTakeMax(), stored) == 0) {
                return parsed;
            }
        }
        return ExactAmount.of(new BigDecimal(Float.toString(stored)));
    }

    private static boolean directionsStateCourse(RxPrescriptionData.Prescription rx) {
        return readStoredDirections(rx).durationSpecifiedByUser();
    }

    /** True when the parser left no calculated quantity behind: null, empty or "0". */
    private static boolean calculatedNoQuantity(RxPrescriptionData.Prescription rx) {
        String quantity = rx.getQuantity();
        return quantity == null || quantity.isEmpty() || "0".equals(quantity);
    }

    /**
     * The whole number of duration units a quantity lasts: the quantity divided by the units taken
     * per duration unit (dose per administration, administrations per day, days per unit), rounded
     * down. A weekly or monthly frequency divides by its exact interval in days, so three doses
     * every three months last nine months, not eight. A number of doses within one part in a million
     * of a whole number is that number, so a dose stored as a float (a third of a tablet) does not
     * fall just short of it. Shared with the quantity callback of the Rx page.
     *
     * @param quantity the dispense quantity as a decimal
     * @param dosePerAdministration the stored dose per administration
     * @param frequency the administration frequency code
     * @param durationUnit the day, week or month code
     * @return the duration, at most {@link Integer#MAX_VALUE}, or null when the dose, frequency
     *         or duration unit cannot be used
     */
    public static String wholeDurationUnits(double quantity, double dosePerAdministration, String frequency,
            String durationUnit) {
        return Double.isFinite(quantity) && quantity >= 0 && Double.isFinite(dosePerAdministration) && dosePerAdministration > 0d
                ? SigDispense.durationCoveredBy(BigDecimal.valueOf(quantity), BigDecimal.valueOf(dosePerAdministration),
                        frequency, durationUnit)
                : null;
    }

    /** Derives duration only from an unambiguous dispense count, converting float doses via their decimal spelling. */
    public static String wholeDurationUnits(String quantity, float dosePerAdministration, String frequency,
            String durationUnit) {
        DispenseQuantity parsed = parseDispenseQuantity(quantity);
        return parsed.unit() == null && parsed.amount() != null && Float.isFinite(dosePerAdministration) && dosePerAdministration > 0f
                ? SigDispense.durationCoveredBy(parsed.amount(), new BigDecimal(Float.toString(dosePerAdministration)),
                        frequency, durationUnit)
                : null;
    }

    /**
     * Derives duration using the exact authored dose when parsing recorded one. Legacy float-only
     * records keep their numeric value; this method never infers a fraction from a float.
     *
     * @param quantity String unambiguous dispense count
     * @param rx Prescription staged medication containing dose and frequency
     * @param durationUnit String duration unit code
     * @return String whole duration, or null when the calculation is unavailable
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of internal duration and frequency codes, not a security decision")
    public static String wholeDurationUnits(String quantity, RxPrescriptionData.Prescription rx, String durationUnit) {
        if (rx == null) return null;
        DispenseQuantity parsedQuantity = parseDispenseQuantity(quantity);
        if (parsedQuantity.unit() != null || parsedQuantity.amount() == null) return null;
        return wholeDurationUnits(quantity, parsedQuantity, rx, durationUnit, readStoredDirections(rx));
    }

    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of internal duration and frequency codes, not a security decision")
    private static String wholeDurationUnits(String quantity, DispenseQuantity parsedQuantity,
            RxPrescriptionData.Prescription rx, String durationUnit, ParsedSig directions) {
        int sites = directions.suggestionSites();
        if (sites == 0) return null;
        if (directions.calendarDependent() && (!"W".equalsIgnoreCase(durationUnit)
                || !directions.frequencyCode().equalsIgnoreCase(rx.getFrequencyCode()))) return null;
        if (!directions.calendarDependent() && rx.getTakeMaxNumerator() != null && rx.getTakeMaxDenominator() != null) {
            ExactAmount dose = new ExactAmount(rx.getTakeMaxNumerator(), rx.getTakeMaxDenominator());
            return durationCoveredBy(parsedQuantity.text(), dose.times(sites),
                    rx.getFrequencyCode(), durationUnit);
        }
        if (!directions.maxDose().isZero() && Float.isFinite(rx.getTakeMax())) {
            // The stored dose is a rounded number. When the directions still say that dose, theirs is exact.
            RxPrescriptionData.Prescription probe = new RxPrescriptionData.Prescription(0, null, 0);
            probe.setTakeMin(directions.minDose().numerator(), directions.minDose().denominator());
            probe.setTakeMax(directions.maxDose().numerator(), directions.maxDose().denominator());
            if (probe.getTakeMin() == rx.getTakeMin() && probe.getTakeMax() == rx.getTakeMax()) {
                if (directions.calendarDependent()) {
                    return SigDispense.wholeWeeksCoveredBy(parsedQuantity.amount(),
                            directions.maxDose().times(sites), directions.frequencyCode());
                }
                return durationCoveredBy(parsedQuantity.text(), directions.maxDose().times(sites),
                        rx.getFrequencyCode(), durationUnit);
            }
        }
        return directions.calendarDependent() ? null
                : wholeDurationUnits(quantity, rx.getTakeMax() * sites, rx.getFrequencyCode(), durationUnit);
    }

    /**
     * How long the quantity on the card lasts. While dose and frequency are those of the directions, the directions
     * are counted; after an edit of either, the saved fields are.
     *
     * @param rx Prescription staged medication
     * @return SigParser.Length the covered duration and unit, or {@code null} when incalculable
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of internal frequency codes, not a security decision")
    public static SigParser.Length lengthCoveredBy(RxPrescriptionData.Prescription rx) {
        DispenseQuantity quantity = parseDispenseQuantity(rx.getQuantity());
        if (quantity.unit() != null || quantity.amount() == null) return null;
        ParsedSig directions = readStoredDirections(rx);
        RxPrescriptionData.Prescription read = new RxPrescriptionData.Prescription(0, null, 0);
        read.setTakeMin(directions.minDose().numerator(), directions.minDose().denominator());
        read.setTakeMax(directions.maxDose().numerator(), directions.maxDose().denominator());
        boolean asWritten = read.getTakeMin() == rx.getTakeMin() && read.getTakeMax() == rx.getTakeMax()
                && directions.frequencyCode().equalsIgnoreCase(StringUtils.defaultString(rx.getFrequencyCode()));
        SigParser.Length length = asWritten
                ? readLengthCoveredBy(trimSpecial(rx), productContextOf(rx), quantity.amount()) : null;
        if (length != null || !(rx.getTakeMin() > 0 && rx.getTakeMax() >= rx.getTakeMin())) return length;
        String unit = StringUtils.defaultIfBlank(directions.durationUnit(), "D");
        String covered = wholeDurationUnits(rx.getQuantity(), quantity, rx, unit, directions);
        return covered == null ? null : new SigParser.Length(covered, unit);
    }

    /** Compare the proposed number of tablets or capsules with the written dispensing count. */
    static boolean conflictingDispenseCount(String written, String quantity, String unit) {
        if (written == null) return false;
        DispenseQuantity proposed = parseDispenseQuantity(quantity);
        String recordedUnit = hasUnitName(unit) ? unit.strip() : proposed.unit();
        return DispenseCountParser.conflicts(written, proposed.amount(), recordedUnit);
    }

    /**
     * What the stored directions of a prescription come to: the text without the product heading and the dispensing
     * footer that CARLOS writes around them. The prescribing pages read the number of sites
     * ({@link ParsedSig#suggestionSites()}) and their name ({@link ParsedSig#pairedPlace()}) from it.
     *
     * @param rx RxPrescriptionData.Prescription staged prescription
     * @return ParsedSig the reading, for this prescription's product
     */
    public static ParsedSig readStoredDirections(RxPrescriptionData.Prescription rx) {
        return readDirections(trimSpecial(rx), productContextOf(rx));
    }

    /**
     * Checks whether the written directions support a PRN flag filled in during renewal.
     *
     * @param directions String directions without the product heading or dispensing footer
     * @return boolean whether the parser recognized as-needed use
     */
    public static boolean directionsSpecifyPrn(String directions) {
        return readDirections(directions, ProductContext.EMPTY).prn();
    }

    /** Whether the first recorded dose and frequency omit further steps of the written regimen. */
    public static boolean hasMultipleDosingSteps(String directions) {
        return checkRegimen(directions, SigParser::hasMultipleDosingSteps);
    }

    /** Whether the chart must compare directions as well as the structured dose and frequency. */
    public static boolean needsWrittenRegimen(String directions) {
        return chartRegimen(directions) != null;
    }

    /** Compare the missing parts of the regimen, keeping the original text if the parser cannot read it. */
    public static SigParser.ChartRegimen chartRegimen(String directions) {
        try {
            return SigParser.chartRegimen(directions);
        } catch (RuntimeException unreadable) {
            logger.error("Chart regimen could not be read ({})", unreadable.getClass().getSimpleName());
            return new SigParser.ChartRegimen(directions);
        }
    }

    private static boolean checkRegimen(String directions, java.util.function.Predicate<String> needsText) {
        try {
            return needsText.test(directions);
        } catch (RuntimeException unreadable) {
            // A failed parse must not hide distinct written courses on the chart.
            logger.error("Dosing steps could not be read ({})", unreadable.getClass().getSimpleName());
            return true;
        }
    }

    /**
     * Number of places the stored dose goes into, for converting between that dose and a supply.
     *
     * <p>Zero is an answer, not an absence: the directions were read, and dose and frequency alone do not say how long a
     * supply lasts (a taper, a question that is still open, different doses in the morning and at bedtime, a daily
     * maximum, a written dispense count). Whenever {@link #eyeDirectionClarification} asks something about the same
     * text, this is {@code 0}, because both answers come from one reading.
     *
     * @param rx RxPrescriptionData.Prescription staged prescription, possibly with a product heading and dispensing
     *           footer; {@code null} counts as directions that must not be converted
     * @return int {@code 2} for a dose for each eye, ear or nostril, {@code 1} for a single place, {@code 0} to withhold
     */
    public static int quantitySuggestionSites(RxPrescriptionData.Prescription rx) {
        return rx == null ? 0 : readStoredDirections(rx).suggestionSites();
    }

    /**
     * The question that has to be answered before directions are saved, such as whether {@code OD} means the right eye
     * or once daily. It says nothing about whether a quantity can be suggested: see {@link #quantitySuggestionSites}.
     *
     * @param instructions String proposed directions, which may differ from the ones the prescription holds;
     *                     {@code null} needs no question
     * @param rx           RxPrescriptionData.Prescription the prescription, for its product
     * @return String the question for the prescriber, or {@code null}
     */
    public static String eyeDirectionClarification(String instructions, RxPrescriptionData.Prescription rx) {
        return eyeDirectionClarification(instructions, rx, (Locale) null);
    }

    /**
     * Localized variant of {@link #eyeDirectionClarification(String, RxPrescriptionData.Prescription)} (S22).
     *
     * @param instructions String proposed directions, which may differ from the ones the prescription holds;
     *                     {@code null} needs no question
     * @param rx           RxPrescriptionData.Prescription the prescription, for its product
     * @param request      ServletRequest providing the user's locale, or {@code null} for English
     * @return String the localized question for the prescriber, or {@code null}
     */
    public static String eyeDirectionClarification(String instructions, RxPrescriptionData.Prescription rx,
            jakarta.servlet.ServletRequest request) {
        Locale resolved = request == null
                ? null : io.github.carlos_emr.carlos.utility.LocaleUtils.resolveBundleLocale(request);
        return eyeDirectionClarification(instructions, rx, resolved);
    }

    private static final String UNREADABLE_CLARIFICATION_KEY = "WriteScript.clarification.UNREADABLE";
    private static final String UNREADABLE_CLARIFICATION_FALLBACK =
            "Directions could not be checked automatically. Review the written directions before saving.";

    /**
     * Returns the localized fail-closed message shown when directions could not be checked due to an
     * unexpected parser failure ({@link ParsedSig#UNREADABLE}), falling back to English when the locale
     * is {@code null} or the bundle lookup misses.
     *
     * @param locale Locale negotiated bundle locale, or {@code null} for English
     * @return String localized fail-closed review message
     */
    public static String unreadableDirectionsMessage(Locale locale) {
        if (locale == null) {
            return UNREADABLE_CLARIFICATION_FALLBACK;
        }
        String localized = io.github.carlos_emr.carlos.utility.LocaleUtils.getMessage(
                locale, UNREADABLE_CLARIFICATION_KEY);
        return localized == null || localized.isBlank() || localized.equals(UNREADABLE_CLARIFICATION_KEY)
                ? UNREADABLE_CLARIFICATION_FALLBACK : localized;
    }

    /**
     * Localized variant of {@link #eyeDirectionClarification(String, RxPrescriptionData.Prescription)} using a
     * resolved {@link Locale} without requiring a servlet request.
     *
     * @param instructions String proposed directions, which may differ from the ones the prescription holds;
     *                     {@code null} needs no question
     * @param rx           RxPrescriptionData.Prescription the prescription, for its product
     * @param locale       Locale negotiated bundle locale, or {@code null} for English
     * @return String the localized question for the prescriber, or {@code null}
     */
    public static String eyeDirectionClarification(String instructions, RxPrescriptionData.Prescription rx,
            Locale locale) {
        if (instructions == null) {
            return null;
        }
        ParsedSig parsed = readDirections(instructions, productContextOf(rx), singleFillCount(rx));
        if (parsed == ParsedSig.UNREADABLE) {
            return unreadableDirectionsMessage(locale);
        }
        SigClarification question = parsed.saveBlocker();
        if (question == SigClarification.DISPENSING && confirmsRefillOrder(instructions, rx)) {
            return null;
        }
        return question == null ? null : clarificationMessage(question, locale);
    }

    /** Only a single fill of a known solid can supply the missing unit in "Dispense 60". */
    private static BigDecimal singleFillCount(RxPrescriptionData.Prescription rx) {
        return rx == null || rx.getRepeat() != 0 ? null : proposedFillCount(rx);
    }

    /** Compare the written per-fill amount, repeats and complete course with the current card together. */
    public static boolean confirmsRefillOrder(String written, RxPrescriptionData.Prescription rx) {
        if (rx == null || rx.getRepeat() <= 0 || rx.getPrn() || rx.hasEditedDosingField()
                || rx.getStagedSig().structuredDirectionsEdited()) return false;
        BigDecimal fill = proposedFillCount(rx);
        if (fill == null) return false;
        try {
            return SigParser.confirmsRefillOrder(written, productContextOf(rx), fill, rx.getRepeat(), courseDays(rx));
        } catch (RuntimeException unreadable) {
            logger.error("Refill order could not be read ({})", unreadable.getClass().getSimpleName());
            return false;
        }
    }

    private static BigDecimal proposedFillCount(RxPrescriptionData.Prescription rx) {
        if (rx.isCustomNote() || StringUtils.isNotBlank(rx.getDispenseInterval())
                || Objects.requireNonNullElse(rx.getRefillQuantity(), 0) != 0
                || Objects.requireNonNullElse(rx.getRefillDuration(), 0) != 0) {
            return null;
        }
        // Use the same form classification as the editor for qualified catalog names such as
        // TABLET (ENTERIC-COATED). Preserve exact count aliases when no form label is available.
        String label = administrationUnit(rx.getDrugForm());
        String form = comparableDispensingUnit(StringUtils.defaultIfBlank(label, rx.getDrugForm()));
        if (!FORM_TABLET.equals(form) && !FORM_CAPSULE.equals(form)) {
            return null;
        }
        DispenseQuantity printed = parseDispenseQuantity(rx.getDispenseQuantityText());
        return printed.unit() == null || isSameDispensingUnit(printed.unit(), form) ? printed.amount() : null;
    }

    /**
     * Returns the localized text for a {@link SigClarification} code, falling back to its English default (S22).
     *
     * @param clarification SigClarification code
     * @param request       ServletRequest providing the user's locale, or {@code null} for English
     * @return String localized clarification prompt
     */
    public static String clarificationMessage(SigClarification clarification, jakarta.servlet.ServletRequest request) {
        Locale resolved = request == null
                ? null : io.github.carlos_emr.carlos.utility.LocaleUtils.resolveBundleLocale(request);
        return clarificationMessage(clarification, resolved);
    }

    /**
     * Returns the localized text for a {@link SigClarification} code for {@code locale}, falling back to English (S22).
     *
     * @param clarification SigClarification code
     * @param locale        Locale negotiated bundle locale, or {@code null} for English
     * @return String localized clarification prompt
     */
    public static String clarificationMessage(SigClarification clarification, Locale locale) {
        if (clarification == null) {
            return "";
        }
        if (locale == null) {
            return clarification.message();
        }
        String key = "WriteScript.clarification." + clarification.name();
        String localized = io.github.carlos_emr.carlos.utility.LocaleUtils.getMessage(locale, key);
        return localized == null || localized.isBlank() || localized.equals(key) ? clarification.message() : localized;
    }

    /**
     * Parses the prescription's free-text instructions into dose, route, frequency,
     * duration and quantity fields via {@link SigParser}, preserving the original instructions.
     *
     * <p>Every structured field is reset first, so a field the directions do not state is left
     * empty rather than stale. A quantity is written only when the parser could calculate one and
     * the prescription has no recorded quantity unit; otherwise the prescription holds the reason
     * ({@code getNoQuantityReason()}). Clarifications are added to the prescription's policy
     * violations.
     *
     * @param rx RxPrescriptionData.Prescription prescription to update in place; {@code null} is ignored
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of the parsed route code with the recorded one, not a security or authorization decision.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of the parsed route code with the recorded one, not a security or authorization decision")
    public static void instrucParser(RxPrescriptionData.Prescription rx) {
        if (rx == null) {
            return;
        }
        String special = rx.getSpecial();
        String written = special == null ? "" : special;
        ProductContext ctx = productContextOf(rx);
        ParsedSig parsed = readDirections(written, ctx);
        boolean unreadable = parsed == ParsedSig.UNREADABLE;

        setEmptyValues(rx);
        rx.setSpecial(written);
        List<String> policyViolations = new ArrayList<>(RxInstructionPolicy.checkInstructions(written.trim()));
        if (unreadable) {
            policyViolations.add(unreadableDirectionsMessage(Locale.ENGLISH));
        }
        for (SigClarification clarification : parsed.clarifications()) {
            policyViolations.add(clarification.message());
        }
        rx.recordParseFeedback(
                parsed.noQuantityReason(),
                parsed.unreadText(),
                parsed.quantityUnit(),
                parsed.atMost(),
                String.join("; ", parsed.skippedWords()),
                parsed.clarifications(),
                policyViolations,
                unreadable);

        rx.setTakeMax(parsed.administrationMax().numerator(), parsed.administrationMax().denominator());
        rx.setTakeMin(parsed.administrationMin().numerator(), parsed.administrationMin().denominator());
        rx.setMethod(parsed.method());
        String parsedRoute = parsed.route();
        if (!parsedRoute.isEmpty() && !parsedRoute.equalsIgnoreCase(rx.getRoute())) {
            rx.setRoute(parsedRoute);
        }
        rx.setFrequencyCode(parsed.administrationFrequency());
        rx.setDuration(parsed.duration());
        rx.setDurationUnit(parsed.durationUnit());
        rx.setDurationSpecifiedByUser(parsed.durationSpecifiedByUser());
        rx.setPrn(parsed.prn());
        if (!ctx.hasQuantityUnit() && !parsed.suggestedQuantityText().isEmpty()) {
            rx.suggestQuantity(parsed.suggestedQuantityText());
        }
        if (rx.isCustomNote()) {
            rx.setQuantity(null);
            rx.setUnitName(null);
        }
    }

    /**
     * Checks all strength sources used for a calculation before a product edit replaces them.
     *
     * @param rx Prescription staged medication
     * @return boolean whether the parser recognizes a strength on this product
     */
    public static boolean hasKnownProductStrength(RxPrescriptionData.Prescription rx) {
        return rx != null && SigParser.hasKnownStrength(productContextOf(rx));
    }

    /**
     * Resolves the canonical administration unit label ({@code Tabs}, {@code Caps}, {@code Drops}, {@code mL},
     * {@code Patch}, {@code Puffs}, {@code Sprays}, {@code Supp}, {@code gm}, or empty string) from a staged
     * prescription's full product context (form, strength, unit, names, and catalog route/ATC).
     *
     * @param rx Prescription staged card, possibly {@code null}
     * @return String canonical administration unit label, or empty string when none is safe
     */
    public static String administrationUnit(RxPrescriptionData.Prescription rx) {
        return rx == null ? "" : SigDispense.administrationUnit(productContextOf(rx));
    }

    /**
     * Resolves the canonical administration unit label from a raw drug form string alone.
     *
     * @param drugForm String drug form text, possibly {@code null}
     * @return String canonical administration unit label, or empty string when none is safe
     */
    public static String administrationUnit(String drugForm) {
        return StringUtils.isBlank(drugForm) ? "" : SigDispense.administrationUnit(ProductContext.ofForm(drugForm));
    }

    /**
     * Whether a unit label names a drug strength or concentration rather than an administration count.
     *
     * @param unit String unit label, possibly {@code null}
     * @return boolean {@code true} for strength or concentration units
     */
    public static boolean isStrengthUnit(String unit) {
        return SigDispense.isStrengthUnit(unit);
    }

    /**
     * Whether {@code doseUnit} matches a simple (non-concentration, non-hourly) strength unit on the product's
     * recorded {@code dosage} text (including attached-unit DrugRef forms such as {@code "500.0mg"} or
     * {@code "1.0g"}), or on {@code catalogUnit} when {@code dosage} is blank.
     *
     * @param dosage      String catalog dosage strength text, possibly {@code null}
     * @param catalogUnit String catalog unit fallback used only when {@code dosage} is blank, possibly {@code null}
     * @param doseUnit    String candidate dose unit label to match, possibly {@code null}
     * @return boolean {@code true} when {@code doseUnit} matches a simple catalog strength unit
     */
    public static boolean matchesSimpleCatalogStrengthUnit(String dosage, String catalogUnit, String doseUnit) {
        return SigDispense.matchesSimpleCatalogStrengthUnit(dosage, catalogUnit, doseUnit);
    }

    /**
     * Normalizes a dose or dispensing unit label into a canonical comparable token.
     *
     * @param unit String unit label, possibly {@code null}
     * @return String canonical comparable unit token
     */
    public static String comparableDispensingUnit(String unit) {
        return SigDispense.comparableDispensingUnit(unit);
    }

    /**
     * Whether two dispensing or administration unit labels represent the same unit.
     *
     * @param first  String first unit label, possibly {@code null}
     * @param second String second unit label, possibly {@code null}
     * @return boolean {@code true} when both normalize to the same canonical unit
     */
    public static boolean isSameDispensingUnit(String first, String second) {
        return SigDispense.isSameDispensingUnit(first, second);
    }

    /**
     * Computes the exact unrounded rational dispense amount for a single-step legacy editor preview using the
     * directions parser's own schedule and course arithmetic.
     *
     * @param dose              ExactAmount dose per administration at one site
     * @param sites             int administration site multiplier ({@code 1} or {@code 2})
     * @param frequency         String frequency code or wording
     * @param dailyRateOverride ExactAmount optional clinic {@code ctl_frequency} daily rate
     * @param duration          ExactAmount course length value
     * @param durationUnit      String duration unit ({@code D}, {@code W}, or {@code M})
     * @param rx                Prescription optional staged card supplying stored directions and product context
     * @return ExactAmount exact unrounded dispense amount, or {@code null} when incalculable
     */
    public static ExactAmount previewDispenseAmount(ExactAmount dose, int sites, String frequency,
                                                    ExactAmount dailyRateOverride, ExactAmount duration,
                                                    String durationUnit, RxPrescriptionData.Prescription rx) {
        String storedDirections = rx == null ? null : trimSpecial(rx);
        ProductContext ctx = rx == null ? ProductContext.ofForm("") : productContextOf(rx);
        return SigDispense.dispenseAmount(new SigDispense.DispenseRequest(
                dose, sites, frequency, dailyRateOverride, duration, durationUnit, storedDirections, ctx));
    }

    /** The only way into the parser: directions that it fails on count as directions that were not understood. */
    private static ParsedSig readDirections(String written, ProductContext product) {
        return readDirections(written, product, null);
    }

    private static ParsedSig readDirections(String written, ProductContext product, BigDecimal singleFillCount) {
        try {
            return SigParser.parse(written, product, singleFillCount);
        } catch (RuntimeException unreadable) {
            logger.error("Directions could not be read ({})", unreadable.getClass().getSimpleName());
            return ParsedSig.UNREADABLE;
        }
    }

    private static SigParser.Length readLengthCoveredBy(String written, ProductContext product, BigDecimal quantity) {
        try {
            return SigParser.lengthCoveredBy(written, product, quantity);
        } catch (RuntimeException unreadable) {
            logger.error("Direction length could not be read ({})", unreadable.getClass().getSimpleName());
            return null;
        }
    }

    private static ProductContext productContextOf(RxPrescriptionData.Prescription rx) {
        if (rx == null) {
            return ProductContext.ofForm("");
        }
        String names = Stream.of(rx.getCustomName(), rx.getBrandName(), rx.getGenericName(), rx.getDrugPrescribed())
                .filter(StringUtils::isNotBlank).distinct().collect(Collectors.joining("\n"));
        return new ProductContext(
                rx.getDrugForm(), rx.getDosage(), rx.getUnit(), rx.getUnitName(), rx.isCustomNote(), names,
                rx.isKnownStrengthRequired(), catalogRouteHint(rx));
    }

    /**
     * Extracts catalog-level ophthalmic/otic organ hints from immutable ATC codes ({@code S01*}, {@code S02*},
     * {@code S03*}) and the dedicated immutable {@link RxPrescriptionData.Prescription#getCatalogRoute()} field,
     * never letting parsed SIG route resets wipe catalog metadata or product renames leak it.
     */
    private static String catalogRouteHint(RxPrescriptionData.Prescription rx) {
        String atc = StringUtils.trimToEmpty(rx.getAtcCode());
        String organ = StagedSig.extractOrganCatalogRoute(rx.getCatalogRoute());
        if (atc.isEmpty()) {
            return organ;
        }
        return organ.isEmpty() ? atc : atc + " " + organ;
    }

    private static void setEmptyValues(RxPrescriptionData.Prescription rx) {
        rx.clearParsedRoute();
        rx.setTakeMax(0f);
        rx.setTakeMin(0f);
        rx.setMethod("");
        rx.setFrequencyCode("");
        rx.setDuration("0");
        rx.setDurationUnit("");
        rx.setPrn(false);
        rx.setQuantity("0");
        rx.setSpecial("");
    }

    /**
     * Returns {@code true} when the whole of {@code s}, ignoring surrounding whitespace, is one
     * unsigned decimal number: digits with an optional fraction ({@code 2}, {@code 0.5}) or a
     * leading-dot decimal ({@code .5}). A sign, an exponent, a grouping comma, a fraction
     * ({@code 1/2}), a trailing dot ({@code 5.}) and any other text make it {@code false}.
     *
     * @param s String candidate number, possibly {@code null}
     * @return boolean {@code true} for an unsigned decimal that spans the trimmed input;
     *         {@code false} for {@code null}, blank, or anything else
     */
    public static boolean isStringToNumber(String s) {
        if (s == null) {
            return false;
        }
        String trimmed = s.trim();
        NumberToken token = findDecimalAt(trimmed, 0);
        return token != null && token.start == 0 && token.end == trimmed.length();
    }

    /** True for a dosage-form word that is counted out one by one ("tabs", "capsule", "puffs"). */
    public static boolean isCountedForm(String word) {
        return SigDispense.isCountedForm(word);
    }

    private static String lowerCase(String word) {
        return word == null ? null : word.toLowerCase(Locale.ROOT);
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static NumberToken findDecimalAt(String text, int start) {
        if (start < 0 || start >= text.length()) {
            return null;
        }
        int index = start;
        while (index < text.length() && isDigit(text.charAt(index))) {
            index++;
        }
        if (index < text.length() && text.charAt(index) == '.') {
            int decimalPoint = index;
            index++;
            int fractionStart = index;
            while (index < text.length() && isDigit(text.charAt(index))) {
                index++;
            }
            if (index > fractionStart) {
                return new NumberToken(text, start, index);
            }
            return decimalPoint > start ? new NumberToken(text, start, decimalPoint) : null;
        }
        return index > start ? new NumberToken(text, start, index) : null;
    }

    private static class NumberToken {
        final int start;
        final int end;
        final String value;

        NumberToken(String text, int start, int end) {
            this.start = start;
            this.end = end;
            this.value = text.substring(start, end);
        }
    }

    private static final List<String> QTY_LABELS = List.of(
            "Qty:", "Mitte:", "Qty/Mitte:", "Qt\u00e9/Mitte:", "Cant/Mitte:", "Ilo\u015b\u0107/Mitte:", "Qtd/Mitte:");
    private static final List<String> REPEAT_LABELS = List.of(
            "Repeats:", "R\u00e9p\u00e9titions:", "Repite:", "ponownie:", "Repeti\u00e7\u00f5es:");

    private static final Pattern WRITTEN_QUANTITY = dispensingLabel(QTY_LABELS);
    private static final Pattern WRITTEN_REPEATS = dispensingLabel(REPEAT_LABELS);
    private static final Pattern REPEAT_VALUE = Pattern.compile("[ \\t]*+([0-9]++)(?:[ \\t]++No Subs)?[ \\t]*+(?=[\\r\\n]|\\z|(?<=[ \\t])LU Code:)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DISPENSING_PROSE = Pattern.compile("\\b(?:dispens(?:e|ing)|supply|refills?|repeats?|quantity|mitte)\\b",
            Pattern.CASE_INSENSITIVE);

    private static Pattern dispensingLabel(List<String> labels) {
        return Pattern.compile("(?<![\\p{L}\\p{N}_])(?:" + String.join("|", labels) + ")", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.CANON_EQ);
    }

    /** Reconciles a generated dispensing footer using the source dispensing unit established from prescription history. */
    public static String reconcileDispensingInstructions(Drug original, Drug replacement, String originalDispenseUnit) {
        String text = reconcileDispensingFields(original, replacement, originalDispenseUnit);
        if (text != null && (WRITTEN_QUANTITY.matcher(text).find() || WRITTEN_REPEATS.matcher(text).find())) return text;
        // The renewal API returns editable directions without the verified old dispensing line.
        // Publish its package size on the new order only if the submitted container still matches.
        String sourcePackage = PrescriptionDispensingFooter.writtenPackageUnit(original.getSpecial(),
                original.getQuantity(), originalDispenseUnit, original.getRepeat());
        String amount = PrescriptionDispensingFooter.quantityWithPackage(replacement.getQuantity(),
                replacement.getUnitName(), sourcePackage);
        if (amount.equals(PrescriptionDispensingFooter.quantityWithUnit(replacement.getQuantity(), replacement.getUnitName()))) return text;
        String footer = PrescriptionDispensingFooter.forIssue(false, amount, null, replacement.getRepeat());
        if (StringUtils.isNotBlank(text)) return text + "\n" + footer;
        // Drug.setSpecial converts empty REST directions to null. A verified package can still be present.
        if (!renewalDirections(original, originalDispenseUnit).isEmpty()) return text;
        String remaining = PrescriptionDispensingFooter.removeFrom(original.getSpecial(), replacement.getQuantity(),
                replacement.getUnitName(), replacement.getRepeat(), null,
                Boolean.TRUE.equals(original.getNoSubs()) && Boolean.TRUE.equals(replacement.getNoSubs()));
        return "".equals(remaining) ? original.getSpecial() : footer;
    }

    private static String reconcileDispensingFields(Drug original, Drug replacement, String originalDispenseUnit) {
        String text = replacement.getSpecial();
        String oldQuantity = recordedDispenseText(original.getQuantity(), originalDispenseUnit);
        String quantity = recordedDispenseText(replacement.getQuantity(), replacement.getUnitName());
        if (Objects.equals(oldQuantity, quantity) && Objects.equals(original.getRepeat(), replacement.getRepeat())) {
            if (!Objects.equals(original.getSpecial(), text)) {
                PrescriptionDispensingFooter.requireConsistentDispensing(text, replacement.getQuantity(),
                        replacement.getUnitName(), replacement.getRepeat());
            }
            return text;
        }

        String originalText = Objects.toString(original.getSpecial(), "");
        if (text == null || text.isBlank()) {
            if (WRITTEN_QUANTITY.matcher(originalText).find() || WRITTEN_REPEATS.matcher(originalText).find()
                    || DISPENSING_PROSE.matcher(originalText).find()) throw PrescriptionWriteException.dispensingReconciliationRequired();
            return text;
        }
        Set<String> originalLines = new HashSet<>(originalText.lines().map(String::strip).toList());
        var single = PrescriptionDispensingFooter.singleField(text);
        if (single != null) {
            String outside = text.substring(0, single.labelStart()) + "\n" + text.substring(single.end());
            if (outside.lines().map(String::strip).anyMatch(line -> originalLines.contains(line) && hasDispensingRestriction(line)))
                throw PrescriptionWriteException.dispensingReconciliationRequired();
            if (!text.equals(originalText) && single.matchesOnlyRecordedField(text, replacement.getQuantity(),
                    replacement.getUnitName(), replacement.getRepeat())) return text;
            var originalField = PrescriptionDispensingFooter.singleField(originalText);
            if (originalField == null || single.quantityField() != originalField.quantityField()
                    || !originalField.matchesOnlyRecordedField(originalText, original.getQuantity(), originalDispenseUnit, original.getRepeat())
                    || !single.matchesOnlyRecordedField(text, original.getQuantity(), originalDispenseUnit, original.getRepeat())
                    || quantity != null && FooterQuantity.parse(quantity, FooterQuantitySyntax.PLAIN) == null)
                throw PrescriptionWriteException.dispensingReconciliationRequired();
            try {
                return single.replace(text, replacement.getQuantity(), replacement.getUnitName(), replacement.getRepeat());
            } catch (PrescriptionDispensingFooter.ConflictingInstructionsException conflict) {
                throw PrescriptionWriteException.dispensingReconciliationRequired();
            }
        }
        if (text.equals(originalText)) {
            String echoed;
            try {
                echoed = PrescriptionDispensingFooter.updateEchoed(text, original.getQuantity(), originalDispenseUnit,
                        original.getRepeat(), replacement.getQuantity(), replacement.getUnitName(), replacement.getRepeat());
            } catch (PrescriptionDispensingFooter.ConflictingInstructionsException historicalConflict) {
                // The client echoed a saved instruction. Return the legacy write refusal so it can be reviewed.
                throw PrescriptionWriteException.dispensingReconciliationRequired();
            }
            if (!text.equals(echoed)) {
                if (quantity == null || replacement.getRepeat() == null || FooterQuantity.parse(quantity, FooterQuantitySyntax.PLAIN) == null) {
                    throw PrescriptionWriteException.dispensingReconciliationRequired();
                }
                for (String line : originalLines) {
                    if (hasDispensingRestriction(line) && !WRITTEN_QUANTITY.matcher(line).find() && !WRITTEN_REPEATS.matcher(line).find()) {
                        throw PrescriptionWriteException.dispensingReconciliationRequired();
                    }
                }
                return echoed;
            }
        }
        // References to a quantity within newly authored prose are not dispensing fields.
        boolean hasWrittenFields = WRITTEN_REPEATS.matcher(text).find()
                || text.lines().anyMatch(line -> matchLabelPrefix(line.stripLeading(), WRITTEN_QUANTITY) > 0);
        DispensingFooter footer = hasWrittenFields ? dispensingFooter(text) : null;
        String outsideFooter = footer == null ? text : text.substring(0, footer.labelStart()) + "\n" + text.substring(footer.countEnd());
        if (outsideFooter.lines().map(String::strip).anyMatch(line -> originalLines.contains(line) && hasDispensingRestriction(line))) {
            throw PrescriptionWriteException.dispensingReconciliationRequired();
        }
        if (footer == null) return text;
        if (!text.equals(originalText) && !footer.wasCopiedFrom(text, originalText)) {
            PrescriptionDispensingFooter.requireAuthoredFields(text.substring(footer.amountStart(), footer.amountEnd()),
                    text.substring(footer.countStart(), footer.countEnd()), replacement.getQuantity(), replacement.getUnitName(),
                    replacement.getRepeat());
            return text;
        }
        return footer.reconcile(text, oldQuantity, quantity, original.getRepeat(), replacement.getRepeat());
    }

    private static boolean hasDispensingRestriction(String line) {
        return DISPENSING_PROSE.matcher(line).find()
                && (line.codePoints().anyMatch(Character::isDigit) || REFILL_RESTRICTION.matcher(line).find());
    }

    private static final Pattern REFILL_RESTRICTION = Pattern.compile("\\b(?:no|zero|once|twice)\\b", Pattern.CASE_INSENSITIVE);

    private record DispensingFooter(int labelStart, int amountStart, int amountEnd, int countStart, int countEnd) {
        private boolean wasCopiedFrom(String text, String originalText) {
            DispensingFooter original;
            try {
                original = dispensingFooter(originalText);
            } catch (PrescriptionWriteException ambiguousOriginal) {
                // An incomplete historical footer cannot establish that the submitted pair was copied.
                return false;
            }
            return original != null
                    && text.substring(amountStart, amountEnd).equals(originalText.substring(original.amountStart, original.amountEnd))
                    && text.substring(countStart, countEnd).equals(originalText.substring(original.countStart, original.countEnd));
        }

        String reconcile(String text, String oldQuantity, String quantity, Integer oldCount, Integer newCount) {
            String writtenQty = text.substring(amountStart, amountEnd);
            String writtenCount = text.substring(countStart, countEnd);
            boolean matchesNew = quantity != null && !quantity.isEmpty() && matchesDispensingQuantity(writtenQty, quantity);
            if (matchesNew && writtenCount.equals(Objects.toString(newCount, ""))) return text;
            int lineStart = Math.max(text.lastIndexOf('\n', labelStart), text.lastIndexOf('\r', labelStart)) + 1;
            String prefix = text.substring(lineStart, labelStart).strip();
            if (!PrescriptionDispensingFooter.allowsInlineFooter(prefix)
                    || quantity == null || newCount == null
                    || FooterQuantity.parse(writtenQty, FooterQuantitySyntax.PLAIN) == null || FooterQuantity.parse(quantity, FooterQuantitySyntax.PLAIN) == null
                    || !matchesNew && (oldQuantity == null || oldQuantity.isEmpty() || !matchesDispensingQuantity(writtenQty, oldQuantity))
                    || !writtenCount.equals(Objects.toString(oldCount, "")) && !writtenCount.equals(newCount.toString())) {
                throw PrescriptionWriteException.dispensingReconciliationRequired();
            }
            return text.substring(0, amountStart) + quantity + text.substring(amountEnd, countStart)
                    + newCount + text.substring(countEnd);
        }
    }

    /** A different product must carry its own matching written footer when one is supplied. */
    public static void validateWrittenDispensing(Drug drug) {
        String text = drug.getSpecial();
        if (text == null) return;
        var single = PrescriptionDispensingFooter.singleField(text);
        if (single != null) {
            if (!single.matchesOnlyRecordedField(text, drug.getQuantity(), drug.getUnitName(), drug.getRepeat()))
                throw PrescriptionWriteException.dispensingReconciliationRequired();
            return;
        }
        DispensingFooter footer = dispensingFooter(text);
        if (footer == null) return;
        String recorded = recordedDispenseText(drug.getQuantity(), drug.getUnitName());
        if (recorded == null || !matchesDispensingQuantity(text.substring(footer.amountStart(), footer.amountEnd()), recorded)
                || !Objects.equals(text.substring(footer.countStart(), footer.countEnd()), Objects.toString(drug.getRepeat(), null))) {
            throw PrescriptionWriteException.dispensingReconciliationRequired();
        }
    }

    private static DispensingFooter dispensingFooter(String text) {
        Matcher qty = WRITTEN_QUANTITY.matcher(text);
        Matcher repeats = WRITTEN_REPEATS.matcher(text);
        boolean hasQuantity = qty.find();
        boolean hasRepeats = repeats.find();
        if (!hasQuantity && !hasRepeats) return null;
        if (!hasQuantity || !hasRepeats || qty.end() >= repeats.start()) throw PrescriptionWriteException.dispensingReconciliationRequired();

        int labelStart = qty.start();
        String amount = text.substring(qty.end(), repeats.start()).strip();
        int amountStart = text.indexOf(amount, qty.end());
        Matcher count = REPEAT_VALUE.matcher(text).region(repeats.end(), text.length());
        if (qty.find() || repeats.find() || !count.lookingAt() || amount.isEmpty()) {
            throw PrescriptionWriteException.dispensingReconciliationRequired();
        }
        return new DispensingFooter(labelStart, amountStart, amountStart + amount.length(), count.start(1), count.end(1));
    }

    /**
     * Checks the final line against the actual quantity and repeats, including free-text pack sizes.
     *
     * @param line String last line of the prescription
     * @param drug Drug recorded medication
     * @return boolean whether the recorded fields confirm a complete dispensing line
     */
    public static boolean isRecordedDispensingLine(String line, Drug drug) {
        String recorded = recordedDispenseText(drug.getQuantity(), drug.getUnitName());
        return drug.getRepeat() != null && StringUtils.isNotBlank(recorded)
                && isDispensingTrailer(line, recorded, drug.getRepeat(), true);
    }

    /** Removes a complete generated one-line or two-line dispensing footer from normalized directions. */
    public static String stripDispensingTrailer(String text, String recordedQuantity) {
        return stripDispensingTrailer(text, recordedQuantity, null, false);
    }

    private static String stripDispensingTrailer(String text, String recordedQuantity, Integer expectedRepeats,
            boolean renewal) {
        if (text == null) return null;
        String withoutSingle = PrescriptionDispensingFooter.withoutSingleField(text, recordedQuantity, null, expectedRepeats,
                null, true);
        if (!Objects.equals(text, withoutSingle)) return withoutSingle;
        String withoutTrailingSpace = text.stripTrailing();
        int lastBreak = withoutTrailingSpace.lastIndexOf('\n');
        String last = withoutTrailingSpace.substring(lastBreak + 1);
        if (isDispensingTrailer(last, recordedQuantity, expectedRepeats, renewal)) {
            return lastBreak < 0 ? "" : text.substring(0, lastBreak);
        }
        int repeatPrefix = matchLabelPrefix(last, WRITTEN_REPEATS);
        if (lastBreak >= 0 && repeatPrefix > 0 && isRepeatsClause(last.substring(repeatPrefix).strip(), expectedRepeats)) {
            int prevBreak = withoutTrailingSpace.lastIndexOf('\n', lastBreak - 1);
            String prev = withoutTrailingSpace.substring(prevBreak + 1, lastBreak);
            int qtyPrefix = matchLabelPrefix(prev, WRITTEN_QUANTITY);
            if (qtyPrefix > 0 && isQtyClause(prev.substring(qtyPrefix).strip(), recordedQuantity, renewal)) {
                return prevBreak < 0 ? "" : text.substring(0, prevBreak);
            }
        }
        // Older cards sometimes placed the generated footer at the end of the dosing line.
        if (renewal && LEADING_LEGACY_VERB.matcher(last.stripLeading()).lookingAt()) {
            for (String label : QTY_LABELS) {
                int index = last.lastIndexOf(" " + label);
                if (index >= 0 && isDispensingTrailer(last.substring(index + 1),
                        recordedQuantity, expectedRepeats, true)) {
                    return withoutTrailingSpace.substring(0, lastBreak + 1 + index);
                }
            }
        }
        return text;
    }

    private static int matchLabelPrefix(String line, Pattern label) {
        Matcher match = label.matcher(line);
        return match.lookingAt() ? match.end() : 0;
    }

    private static boolean isDispensingTrailer(String line, String recordedQuantity, Integer expectedRepeats, boolean renewal) {
        int qtyPrefix = matchLabelPrefix(line, WRITTEN_QUANTITY);
        if (qtyPrefix == 0) return false;
        for (String repeatLabel : REPEAT_LABELS) {
            String token = " " + repeatLabel;
            int repeatsIndex = line.lastIndexOf(token);
            if (repeatsIndex < qtyPrefix) continue;
            String qtyPart = line.substring(qtyPrefix, repeatsIndex).strip();
            String repeatsPart = line.substring(repeatsIndex + token.length()).strip();
            if (isRepeatsClause(repeatsPart, expectedRepeats) && isQtyClause(qtyPart, recordedQuantity, renewal)) return true;
        }
        return false;
    }

    private static boolean isRepeatsClause(String repeatsPart, Integer expectedRepeats) {
        String count = org.apache.commons.lang3.Strings.CI.removeEnd(repeatsPart, " No Subs").stripTrailing();
        return expectedRepeats == null ? isPlainInteger(count) : expectedRepeats.toString().equals(count);
    }

    private static boolean isQtyClause(String qtyPart, String recordedQuantity, boolean renewal) {
        String recorded = Objects.toString(recordedQuantity, "").strip();
        if (renewal && !recorded.isEmpty()) {
            return qtyPart.equals(recorded);
        }
        return matchesDispensingQuantity(qtyPart, recorded);
    }

    /** Matches complete, recognized dispensing amounts exactly, including equivalent fractions. */
    static boolean matchesDispensingQuantity(String qtyPart, String recorded) {
        return matchesDispensingQuantity(qtyPart, recorded, false);
    }

    static boolean matchesDispensingQuantity(String qtyPart, String recorded, boolean allowBareWrittenCount) {
        FooterQuantity written = FooterQuantity.parse(qtyPart, recorded.isEmpty()
                ? FooterQuantitySyntax.LEGACY_SEPARATED : FooterQuantitySyntax.LEGACY_COMPACT);
        if (written == null) return false;
        if (recorded.isEmpty()) return true;
        FooterQuantity stored = FooterQuantity.parse(recorded, FooterQuantitySyntax.LEGACY_COMPACT);
        return stored != null && (allowBareWrittenCount && written.unit().isEmpty()
                || comparableFooterUnit(stored.unit()).equals(comparableFooterUnit(written.unit())))
                && written.amount().compareValueTo(stored.amount()) == 0;
    }

    /** Equates established count-unit spellings only when comparing verified dispensing fields. */
    private static String comparableFooterUnit(String unit) {
        int size = unit.indexOf(" (");
        String form = size < 0 ? unit : unit.substring(0, size);
        String canonical = switch (form) {
            case "tab", "tabs", FORM_TABLETS -> FORM_TABLET;
            case "cap", "caps", FORM_CAPSULES -> FORM_CAPSULE;
            case "patches" -> "patch";
            case "boxes" -> "box";
            case "suppositories" -> "suppository";
            default -> form.endsWith("s") && form.length() > 1 && isDispenseUnit(form.substring(0, form.length() - 1))
                    ? form.substring(0, form.length() - 1) : form;
        };
        return size < 0 ? canonical : canonical + unit.substring(size);
    }

    /** End of a written count, which may be a decimal, grouped number, fraction or mixed number. */
    private static int recordedQuantityEnd(String text) {
        int end = digitRunEnd(text, 0);
        if (end > 0) {
            int numeratorStart = end;
            while (text.startsWith(" ", numeratorStart) || text.startsWith("\t", numeratorStart)) numeratorStart++;
            int slash = end;
            if (numeratorStart > end) {
                slash = digitRunEnd(text, numeratorStart);
                if (slash == numeratorStart) return end;
            }
            if (text.startsWith("/", slash)) {
                int fractionEnd = digitRunEnd(text, slash + 1);
                if (fractionEnd > slash + 1) return fractionEnd;
            }
            if (end <= 3) {
                while (text.startsWith(",", end) && digitRunEnd(text, end + 1) - end > 3) end += 4;
            }
        }
        if (text.startsWith(".", end)) {
            int decimalEnd = digitRunEnd(text, end + 1);
            if (decimalEnd > end + 1) return decimalEnd;
        }
        return end;
    }

    private static int digitRunEnd(String text, int start) {
        int end = start;
        while (end < text.length() && isDigit(text.charAt(end))) end++;
        return end;
    }

    private enum FooterQuantitySyntax { PLAIN, LEGACY_SEPARATED, LEGACY_COMPACT }

    /** The exact amount and recognized package in a generated dispensing footer. */
    private record FooterQuantity(ExactAmount amount, String unit) {
        static FooterQuantity parse(String text, FooterQuantitySyntax syntax) {
            text = normalizeDispenseSpacing(text).stripLeading();
            int end = recordedQuantityEnd(text);
            if (syntax != FooterQuantitySyntax.PLAIN) end = Math.max(end, DoseText.numberEnd(text, 0));
            // An attached unit may confirm a recorded field. On its own it can also be authored dose text.
            if (end == 0 || syntax != FooterQuantitySyntax.LEGACY_COMPACT
                    && end < text.length() && !Character.isWhitespace(text.charAt(end))) return null;
            String unit = PrescriptionDispensingFooter.dispenseUnitKey(text.substring(end).strip());
            if (!unit.isEmpty() && !isDispenseUnit(unit)) return null;

            String number = text.substring(0, end);
            if (number.indexOf('/') >= 0) {
                int wholeEnd = org.apache.commons.lang3.StringUtils.indexOfAny(number, ' ', '\t');
                if (wholeEnd >= 0) {
                    number = parseFooterMixedFraction(number, wholeEnd);
                    if (number == null) return null;
                }
                ExactAmount fraction = ExactAmount.parse(number);
                return fraction.isZero() ? null : new FooterQuantity(fraction, unit);
            }
            try {
                BigDecimal decimal = new BigDecimal(number.replace(",", ""));
                return new FooterQuantity(new ExactAmount(decimal, BigDecimal.ONE), unit);
            } catch (IllegalArgumentException _) {
                // A malformed decimal or an out-of-bounds amount cannot confirm a dispensing field.
                return null;
            }
        }

        private static String parseFooterMixedFraction(String number, int wholeEnd) {
            String whole = number.substring(0, wholeEnd).trim();
            if (!isPlainInteger(whole)) {
                return null;
            }
            String rest = number.substring(wholeEnd).trim();
            if (rest.regionMatches(true, 0, "and ", 0, 4)) {
                rest = rest.substring(4).trim();
            }
            int slash = rest.indexOf('/');
            if (slash <= 0 || slash == rest.length() - 1) {
                return null;
            }
            String numPart = rest.substring(0, slash);
            String denPart = rest.substring(slash + 1);
            if (!isPlainInteger(numPart) || !isPlainInteger(denPart)) {
                return null;
            }
            BigInteger numerator = new BigInteger(numPart);
            BigInteger denominator = new BigInteger(denPart);
            if (numerator.signum() <= 0 || numerator.compareTo(denominator) >= 0) {
                return null;
            }
            BigInteger improper = new BigInteger(whole).multiply(denominator).add(numerator);
            return improper + "/" + denominator;
        }
    }

    private static boolean isPlainInteger(String value) {
        if (value.isEmpty()) return false;
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch < '0' || ch > '9') return false;
        }
        return true;
    }

    /**
     * Removes drug names and structured prescription metadata from the free-text instructions.
     *
     * @param rx prescription containing the text and metadata to remove
     * @return remaining instructions, or an empty string when no text is present
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public static String trimSpecial(RxPrescriptionData.Prescription rx) {
        return renewalDirections(rx.getSpecial(), rx.getSpecialInstruction(), rx.getRecordedQuantity(),
                rx.getRecordedUnitName(), rx.getRecordedRepeat(), rx.getNosubs(), rx.getDosage(), rx.getBrandName(), rx.getGenericName(), rx.getCustomName());
    }

    /** Reads the directions for the REST renewal from the same recorded envelope as the staged editor. */
    public static String renewalDirections(Drug drug) {
        return renewalDirections(drug, drug.getUnitName());
    }

    public static String renewalDirections(Drug drug, String effectiveDispenseUnit) {
        return renewalDirections(drug.getSpecial(), drug.getSpecialInstruction(), drug.getQuantity(),
                effectiveDispenseUnit, drug.getRepeat(), Boolean.TRUE.equals(drug.getNoSubs()), drug.getDosage(), drug.getBrandName(), drug.getGenericName(), drug.getCustomName());
    }

    private static String renewalDirections(String special, String pharmacy, String amount, String unit, Integer repeats,
            boolean substitutionRecorded, String dosage, String... names) {
        if (special == null || special.isBlank()) return "";
        special = special.replace("\r\n", "\n").replace('\r', '\n');
        String quantity = recordedDispenseText(amount, unit);
        String withoutFooter = PrescriptionDispensingFooter.removeFrom(special, amount, unit, repeats, pharmacy, substitutionRecorded);
        boolean removedFooter = !special.equals(withoutFooter);
        special = removedFooter ? withoutFooter : stripDispensingTrailer(special, quantity, repeats, true);
        if (!removedFooter && hasUnitName(pharmacy)) {
            String note = pharmacy.replace("\r\n", "\n").replace('\r', '\n').stripTrailing();
            special = org.apache.commons.lang3.StringUtils.removeEnd(special.stripTrailing(), "\n" + note);
            if (special.equals(note)) special = "";
        }

        // Match the generated product heading only. A name or a dosing verb in an authored note is clinical text.
        String directions = special.strip();
        int endOfLine = directions.indexOf('\n');
        String first = endOfLine < 0 ? directions : directions.substring(0, endOfLine);
        for (String name : names) {
            if (name == null || name.isBlank()) continue;
            String drugName = name.strip();
            if (first.equals(drugName) || first.startsWith(drugName + " ") && dosage != null
                    && first.substring(drugName.length()).strip().equals(dosage.strip())) {
                return endOfLine < 0 ? "" : directions.substring(endOfLine + 1).strip();
            }
            if (first.startsWith(drugName + " ")) {
                String afterName = directions.substring(drugName.length()).stripLeading();
                if (LEADING_LEGACY_VERB.matcher(afterName).lookingAt()) return afterName;
            }
        }
        return special.trim();

    }

    /**
     * Retains compatibility with legacy diagnostic callers without logging clinical data.
     *
     * @param bean prescription session; its clinical contents are not inspected
     * @deprecated prescription contents must not be written to application logs
     */
    @Deprecated
    public static void printStashContent(RxSessionBean bean) {
        // Deliberate compatibility no-op: staged prescriptions contain clinical information.
    }

    /**
     * Fills a new card that has no earlier prescription to copy from.
     *
     * @param defaultQuantity the prescriber's own default quantity; passed in because a value kept
     *                        here would be shared by every prescriber on the server
     */
    public static void setDefaultSpecialQuantityRepeat(RxPrescriptionData.Prescription rx, String defaultQuantity) {

        String defaultRx = RxSettings.get("default_instruction");
        if (defaultRx != null) {
            rx.setSpecial(defaultRx);
        } else {
            rx.setSpecial("");
        }
        // A free-text note has no dispensable quantity, regardless of the drug default (#5353).
        if (rx.isCustomNote()) {
            rx.setQuantity("0");
        } else {
            rx.suggestDefaultQuantity(defaultQuantity);
        }
        rx.setRepeat(0);

    }

    private static void setResultSpecialQuantityRepeat(RxPrescriptionData.Prescription rx, Drug d) {
        // Imported quantities can carry their unit in the quantity text instead of the unit column.
        rx.setRepeat(d.getRepeat() == null ? 0 : d.getRepeat());
        rx.setSpecial(d.getSpecial());
        normalizeCarriedQuantity(rx, d.getQuantity(), d.getUnitName());
        rx.setSpecial(trimSpecial(rx));
    }

    private static List<HashMap<String, String>> drugsTableQuery(String parameter, String value, int patient, String provider) {
        List<HashMap<String, String>> retList = new ArrayList<HashMap<String, String>>();

        DrugDao dao = (DrugDao) SpringUtils.getBean(DrugDao.class);
        for (Object[] i : dao.findByParameter(parameter, value, patient, provider)) {
            HashMap<String, String> hm = new HashMap<String, String>();
            hm.put(KEY_INSTRUCTION, String.valueOf(i[0]));
            hm.put(KEY_SPECIAL_INSTRUCTION, String.valueOf(i[1]));
            retList.add(hm);
        }

        return retList;
    }

    /** Use only the signed-in prescriber's directions for the patient authorized by the controller. */
    public static List<HashMap<String, String>> getPreviousInstructions(
            RxPrescriptionData.Prescription rx, int patient, String provider) {
        if (rx == null || patient <= 0 || provider == null || provider.isBlank()) return new ArrayList<>();
        List<HashMap<String, String>> rows;
        if (rx.isCustom()) {
            rows = drugsTableQuery("customName", rx.getCustomName(), patient, provider);
        } else {
            rows = drugsTableQuery("regional_identifier", rx.getRegionalIdentifier(), patient, provider);
            if (rows.isEmpty()) rows = drugsTableQuery("BN", rx.getBrandName(), patient, provider);
        }
        return rows.isEmpty() ? rows : trimMedHistoryList(rx, rows);
    }

    // FindSecBugs IMPROPER_UNICODE: comparison with the literal "null" that legacy rows and the page store for an absent name, not a security or authorization decision.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "comparison with the literal null that legacy rows and the page store for an absent name, not a security or authorization decision")
    private static List<HashMap<String, String>> trimMedHistoryList(RxPrescriptionData.Prescription rx, List<HashMap<String, String>> l) {

        String customName = rx.getCustomName();
        String bn = rx.getBrandName();
        List<HashMap<String, String>> retList = new ArrayList<HashMap<String, String>>();
        if (l.size() > 0 || rx != null) {
            try {
                for (HashMap<String, String> hm : l) {
                    String ins = hm.get(KEY_INSTRUCTION);
                    String specIns = hm.get(KEY_SPECIAL_INSTRUCTION);
                    if (ins != null && ins.length() > 0) {
                        if (customName != null && !customName.equalsIgnoreCase("null"))
                            ins = ins.replace(customName, "");
                        if (bn != null && !bn.equalsIgnoreCase("null")) ins = ins.replace(bn, "");
                        if (specIns != null && !specIns.equalsIgnoreCase("null")) ins = ins.replace(specIns, "");
                    }
                    if (ins != null) ins = ins.replace("\n", " ").trim();
                    if (specIns != null) specIns = specIns.replace("\n", " ").trim();
                    HashMap<String, String> h = new HashMap<String, String>();
                    h.put(KEY_INSTRUCTION, removeQuantityMitteRepeat(ins));
                    h.put(KEY_SPECIAL_INSTRUCTION, specIns);
                    retList.add(h);
                }
            } catch (Exception e) {
                logger.error(LOG_UTILITY_FAILURE, e.getClass().getSimpleName());
            }
            retList = commonUniqueMedHistory(retList);
        }

        return retList;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static List<HashMap<String, String>> commonUniqueMedHistory(List<HashMap<String, String>> l) {

        if (l != null && l.size() > 0) {
            HashMap<HashMap, Integer> elementCount = new HashMap<HashMap, Integer>();
            List<HashMap<String, String>> retList = new ArrayList<HashMap<String, String>>();
            for (HashMap<String, String> hm : l) {
                if (!elementCount.containsKey(hm)) elementCount.put(hm, 1);
                else elementCount.put(hm, elementCount.get(hm) + 1);
            }
            List<Integer> count = new ArrayList(elementCount.values());
            Collections.sort(count); //ascending order
            try {
                for (int i = count.size() - 1; i >= 0; i--) {
                    Set set = elementCount.keySet();
                    Iterator iter = set.iterator();
                    while (iter.hasNext()) {
                        HashMap key = (HashMap) iter.next();
                        Integer value = elementCount.get(key);
                        if (value == count.get(i)) {
                            retList.add(key);
                            elementCount.remove(key);
                            break;
                        }
                    }
                }
            } catch (Exception e) {
                logger.error(LOG_UTILITY_FAILURE, e.getClass().getSimpleName());
            }
            return retList;
        } else return l;
    }

    /**
     * The {@code Repeats:}, {@code Qty:} and {@code Mitte:} tokens of a legacy dispensing footer,
     * each with its optional amount (and, for the last two, the unit word that follows it).
     */
    // FindSecBugs REDOS: every quantifier is possessive and the alternatives of the amount begin with different characters (a digit or a dot), so no position is rescanned and matching is linear.
    @SuppressFBWarnings(value = "REDOS", justification = "every quantifier is possessive and the alternatives of the amount begin with different characters, so no position is rescanned and matching is linear")
    private static List<Pattern> legacyDispensingTokens() {
        return List.of(
                Pattern.compile("Repeats:\\s*+(?:\\d++(?:\\.\\d*+)?|\\.\\d*+)?\\s*+"),
                Pattern.compile("Qty:\\s*+(?:\\d++(?:\\.\\d*+)?|\\.\\d*+)?\\s*+\\w*+"),
                Pattern.compile("Mitte:\\s*+(?:\\d++(?:\\.\\d*+)?|\\.\\d*+)?\\s*+\\w*+"));
    }

    private static String removeQuantityMitteRepeat(String s) {
        for (Pattern token : LEGACY_DISPENSING_TOKENS) {
            s = token.matcher(s).replaceAll("");
        }
        return s.trim();
    }

    /**
     * Fills a new card from the prescriber's latest prescription of the same drug for this patient, or
     * from the defaults when there is none.
     *
     * @param defaultQuantity the prescriber's own default quantity
     */
    public static void setSpecialQuantityRepeat(RxPrescriptionData.Prescription rx, String defaultQuantity) {
        DrugDao dao = (DrugDao) SpringUtils.getBean(DrugDao.class);
        Drug previous = findPreviousDrug(dao, rx);
        if (previous != null) {
            setResultSpecialQuantityRepeat(rx, previous);
        } else {
            setDefaultSpecialQuantityRepeat(rx, defaultQuantity);
        }
    }

    private static Drug findPreviousDrug(DrugDao dao, RxPrescriptionData.Prescription rx) {
        if (rx.getRegionalIdentifier() != null && rx.getRegionalIdentifier().length() > 1) {
            p("if1");
            p(rx.getRegionalIdentifier());
            List<Drug> drugs = dao.findByRegionBrandDemographicAndProvider(
                    rx.getRegionalIdentifier(), rx.getBrandName(), rx.getDemographicNo(), rx.getProviderNo());
            return drugs.isEmpty() ? null : drugs.get(0);
        }
        p("else2");
        if (rx.getBrandName() != null && rx.getBrandName().length() > 1) {
            p("if2");
            return dao.findByBrandNameDemographicAndProvider(
                    rx.getBrandName(), rx.getDemographicNo(), rx.getProviderNo());
        }
        p("if3");
        if (rx.getCustomName() != null && rx.getCustomName().length() > 1) {
            p("customName is not null");
            return dao.findByCustomNameDemographicIdAndProviderNo(
                    rx.getCustomName(), rx.getDemographicNo(), rx.getProviderNo());
        }
        return null;
    }

    public static boolean checkDiscontinuedBefore(RxPrescriptionData.Prescription rx) {
        DrugDao dao = SpringUtils.getBean(DrugDao.class);
        var candidates = dao.findByDemographicId(rx.getDemographicNo()).stream()
                .filter(drug -> sameMedicationProduct(rx, drug))
                .filter(drug -> activeMedicationEvent(drug) || needsArchiveWarning(drug))
                .toList();
        // If any relevant event on a day lacks a time, use row IDs for the entire day.
        // Mixing time and ID comparisons pairwise makes the latest event depend on query order.
        var dateOnlyDays = candidates.stream().filter(RxUtil::hasCalendarDatePrecision)
                .map(RxUtil::medicationEventDay).collect(java.util.stream.Collectors.toSet());
        Comparator<Drug> order = Comparator.comparing(RxUtil::medicationEventDay, Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparingLong(row -> {
                    Date date = medicationEventDate(row);
                    return date == null || dateOnlyDays.contains(medicationEventDay(row)) ? 0 : date.getTime();
                }).thenComparing(Drug::getId, Comparator.nullsFirst(Integer::compareTo));
        Drug latest = candidates.stream().max(order).orElse(null);
        boolean show = latest != null && !activeMedicationEvent(latest);
        rx.setLastArchDate(show && latest.getArchivedDate() != null ? DateToString(latest.getArchivedDate()) : null);
        rx.setLastArchReason(show ? org.apache.commons.lang3.StringUtils.defaultIfBlank(latest.getArchivedReason(), Drug.UNKNOWN) : null);
        return show;
    }

    private static boolean needsArchiveWarning(Drug drug) {
        if (!drug.isArchived()) return false;
        String reason = drug.getArchivedReason();
        if (Drug.REPRESCRIBED.equals(reason) || Drug.DELETED.equals(reason)) return false;
        // A CDS historical course may be completed. Older clinic records may use free text
        // or leave the reason blank, and still require the prescriber to review the archive.
        return drug.isDiscontinued() || reason == null || !reason.startsWith("cds:");
    }

    private static boolean activeMedicationEvent(Drug drug) {
        return !drug.isArchived() && (drug.getCdsCurrentness() == null
                ? !drug.isExpired() || drug.isLongTerm() : drug.isCurrent());
    }

    private static java.time.LocalDate medicationEventDay(Drug row) {
        Date date = medicationEventDate(row);
        return date == null ? null : java.time.Instant.ofEpochMilli(date.getTime())
                .atZone(java.time.ZoneId.systemDefault()).toLocalDate();
    }

    private static boolean hasCalendarDatePrecision(Drug row) {
        return !(row.isArchived() && row.getArchivedDate() != null)
                && (row.getWrittenDate() != null || row.getRxDate() != null);
    }

    private static Date medicationEventDate(Drug row) {
        if (row.isArchived() && row.getArchivedDate() != null) return row.getArchivedDate();
        if (row.getWrittenDate() != null) return row.getWrittenDate();
        return row.getRxDate() != null ? row.getRxDate() : row.getCreateDate();
    }

    static boolean sameMedicationProduct(RxPrescriptionData.Prescription rx, Drug drug) {
        String requestedDin = cleanIdentityValue(rx.getRegionalIdentifier());
        String storedDin = cleanIdentityValue(drug.getRegionalIdentifier());
        if (requestedDin != null && storedDin != null) {
            return requestedDin.equals(storedDin);
        }
        if (!DrugStrength.sameIdentityText(cleanIdentityValue(rx.getDosage()), cleanIdentityValue(drug.getDosage()))
                || !Objects.equals(identityForm(rx.getDrugForm()), identityForm(drug.getDrugForm()))) return false;
        String brand = cleanIdentityValue(rx.getBrandName()), otherBrand = cleanIdentityValue(drug.getBrandName());
        String generic = ingredientName(rx.getGenericName(), rx.getDosage(), rx.getDrugForm());
        String otherGeneric = ingredientName(drug.getGenericName(), drug.getDosage(), drug.getDrugForm());
        String custom = cleanIdentityValue(rx.getCustomName()), otherCustom = cleanIdentityValue(drug.getCustomName());
        if (differentRecordedNames(brand, otherBrand) || differentRecordedNames(generic, otherGeneric)
                || differentRecordedNames(custom, otherCustom)) return false;
        for (String left : Arrays.asList(brand, generic, custom)) {
            if (left == null) continue;
            for (String right : Arrays.asList(otherBrand, otherGeneric, otherCustom)) {
                if (right != null && DrugStrength.sameIdentityText(left, right)) return true;
            }
        }
        return false;
    }

    /** DrugRef includes recorded strength and form after the generic ingredient on staged cards. */
    private static String ingredientName(String name, String dosage, String form) {
        String value = DrugStrength.identityText(cleanIdentityValue(name));
        if (value == null) return null;
        int lastSpace = value.lastIndexOf(' ');
        String fullForm = DrugStrength.identityText(cleanIdentityValue(form));
        if (fullForm != null && org.apache.commons.lang3.Strings.CI.endsWith(value, " " + fullForm)) {
            value = value.substring(0, value.length() - fullForm.length()).stripTrailing();
        } else if (lastSpace > 0 && form != null && Objects.equals(identityForm(value.substring(lastSpace + 1)), identityForm(form))) {
            value = value.substring(0, lastSpace).stripTrailing();
        }
        String strength = DrugStrength.identityText(cleanIdentityValue(dosage));
        if (strength != null && org.apache.commons.lang3.Strings.CI.endsWith(value, " " + strength)) {
            value = value.substring(0, value.length() - strength.length()).stripTrailing();
        }
        return value;
    }

    private static boolean differentRecordedNames(String first, String second) {
        return first != null && second != null && !DrugStrength.sameIdentityText(first, second);
    }

    private static String identityForm(String form) {
        String value = cleanIdentityValue(form);
        if (value == null) return null;
        return switch (lowerCase(value)) {
            case "tab", "tabs", FORM_TABLET, FORM_TABLETS -> FORM_TABLET;
            case "cap", "caps", FORM_CAPSULE, FORM_CAPSULES -> FORM_CAPSULE;
            default -> lowerCase(value);
        };
    }

    private static String cleanIdentityValue(String value) {
        if (value == null) return null;
        String trimmed = value.strip();
        return trimmed.isEmpty() || org.apache.commons.lang3.Strings.CI.equals("null", trimmed) ? null : trimmed;
    }

    //check to see if a represcription of a med is clicked twice.
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public static boolean isRxUniqueInStash(final RxSessionBean beanRx, final RxPrescriptionData.Prescription rx) {
        boolean unique = true;
        if (rx.isCustom()) {
            for (int j = 0; j < beanRx.getStashSize(); j++) {
                try {
                    RxPrescriptionData.Prescription rxTemp = beanRx.getStashItem(j);
                    //p(""+rxTemp.isCustom());
                    //p(rxTemp.getCustomName());
                    //p(prescript.getCustomName());
                    //p(""+rxTemp.isCustomNote());
                    //p(""+prescript.isCustomNote());
                    //p(""+rxTemp.getRandomId());
                    //p(""+prescript.getRandomId());
                    if (rxTemp.isCustom() && StringUtils.isNotBlank(rx.getCustomName())
                            && rx.getCustomName().equals(rxTemp.getCustomName())
                            && rxTemp.isCustomNote() == rx.isCustomNote() && rxTemp.getRandomId() != rx.getRandomId()) {
                        p("1unique turning false");
                        unique = false;
                    }
                } catch (Exception e) {
                    logger.error(LOG_UTILITY_FAILURE, e.getClass().getSimpleName());
                }
            }
        } else {
            for (int j = 0; j < beanRx.getStashSize(); j++) {
                try {
                    RxPrescriptionData.Prescription rxTemp = beanRx.getStashItem(j);
                    //p(prescript.getBrandName());
                    //p(rxTemp.getBrandName());

                    //p(""+rxTemp.getRandomId());
                    //p(""+prescript.getRandomId());
                    if (rx.getBrandName() != null && !rx.getBrandName().equalsIgnoreCase("null") && rx.getBrandName().equals(rxTemp.getBrandName()) && rxTemp.getRandomId() != rx.getRandomId()) { //GCN_SWQNO changes when drugref database is updated
                        p("2unique turning false");
                        unique = false;
                    }
                } catch (Exception e) {
                    logger.error(LOG_UTILITY_FAILURE, e.getClass().getSimpleName());
                }
            }
        }
        if (unique) {
            p("unique is true");
        }
        return unique;
    }

    public static String getSpecialInstructions() {
        return Arrays.stream(new RxCodesData().getSpecialInstructions())
                .filter(Objects::nonNull).filter(text -> !text.isBlank()).distinct().limit(50)
                .collect(java.util.stream.Collectors.joining("*"));
    }

    public static <T> HashMap<Long, T> createKeyValPair(List<T> lst) {
        HashMap<Long, T> ret = new HashMap<Long, T>();
        for (T t : lst) {
            // Draw until the key is unused: a repeated key silently replaced an earlier entry (#3908).
            long rand;
            do {
                rand = io.github.carlos_emr.carlos.prescript.pageUtil.RxStashIds.next(
                        io.github.carlos_emr.carlos.prescript.pageUtil.RxStashIds.DEFAULT_BOUND);
            } while (ret.containsKey(rand));
            ret.put(rand, t);
        }
        return ret;
    }

    /**
     * Retains the legacy diagnostic API without recording potentially clinical values.
     *
     * @param str legacy diagnostic label
     * @param s legacy diagnostic value
     * @deprecated clinical debug values must not be written to application logs
     */
    @Deprecated
    public static void p(String str, String s) {
        // Deliberate compatibility no-op: callers may supply clinical information.
    }

    /**
     * Retains the legacy diagnostic API without recording potentially clinical text.
     *
     * @param str legacy diagnostic text
     * @deprecated clinical debug text must not be written to application logs
     */
    @Deprecated
    public static void p(String str) {
        // Deliberate compatibility no-op: callers may supply clinical information.
    }

    public static final java.util.Date combineDateTime(final java.util.Date date,
                                                       final java.util.Date time) {

        Calendar cdate = Calendar.getInstance();
        Calendar timeMerge = Calendar.getInstance();

        cdate.setTime(date);
        timeMerge.setTime(time);

        cdate.set(Calendar.HOUR_OF_DAY, timeMerge.get(Calendar.HOUR_OF_DAY));
        cdate.set(Calendar.MINUTE, timeMerge.get(Calendar.MINUTE));
        cdate.set(Calendar.SECOND, 00);

        return cdate.getTime();
    }
}
