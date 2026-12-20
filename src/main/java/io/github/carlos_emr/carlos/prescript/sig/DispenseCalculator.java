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
 */
package io.github.carlos_emr.carlos.prescript.sig;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;

import static io.github.carlos_emr.carlos.prescript.sig.SigVocabulary.*;

/**
 * Pure, stateless prescription dispense-quantity and duration arithmetic over {@link ExactAmount}
 * and canonical CARLOS frequency and duration codes.
 *
 * @since 2026-12-15
 */
public final class DispenseCalculator {

    /** Shared stateless default calculator instance. */
    public static final DispenseCalculator DEFAULT = new DispenseCalculator();

    /**
     * Exact ratio for periodic frequencies ({@code Q1Week}, {@code Q2Week}, {@code twice weekly},
     * {@code Q1Month}, {@code Q3Month}) so quantity and duration conversions stay exact in both directions.
     *
     * @param doses        int number of administrations per period
     * @param days         int length of the period in days
     * @param durationUnit String default duration unit ({@code "W"} or {@code "M"})
     * @since 2026-12-15
     */
    public record PeriodicFrequency(int doses, int days, String durationUnit) {}

    /**
     * Returns the number of calendar days represented by a duration unit code ({@code D}=1,
     * {@code W}=7, {@code M}=30), or {@code 0} when unrecognized.
     *
     * @param durationUnit String duration unit code, possibly {@code null}
     * @return double days per unit ({@code 1}, {@code 7}, {@code 30}, or {@code 0})
     */
    public static double findNDays(String durationUnit) {
        String normalized = Objects.toString(durationUnit, "").strip().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "D" -> 1d;
            case "W" -> 7d;
            case "M" -> 30d;
            default -> 0d;
        };
    }

    /**
     * Returns the number of administrations per day for a frequency code or written rate,
     * or {@code 0.0} when unrecognized.
     *
     * @param frequency String canonical frequency code or written rate, possibly {@code null}
     * @return Double administrations per day
     */
    public static Double findNPerDay(String frequency) {
        String trimmed = Objects.toString(frequency, "").strip();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        double nPerDay = switch (lower) {
            case "od", "qam", "qpm", "qhs" -> 1d;
            case "bid", "q12h" -> 2d;
            case "tid", "q8h" -> 3d;
            case "qid", "q6h" -> 4d;
            case "q4h", "q4-6h" -> 6d;
            case "q3-4h" -> 8d;
            case "q2h" -> 12d;
            case "q1h", "q1-2h" -> 24d;
            default -> 0d;
        };
        if (nPerDay > 0d) {
            return nPerDay;
        }
        Matcher counted = WRITTEN_FREQUENCY.matcher(trimmed);
        if (counted.matches() && periodUnit(counted.group(3)) == 'D') {
            return (double) doseCount(counted.group(1), counted.group(2));
        }
        PeriodicFrequency period = periodicFrequency(trimmed);
        if (period != null) {
            return (double) period.doses() / period.days();
        }
        return 0d;
    }

    /**
     * Resolves a periodic (non-daily) frequency such as {@code Q1Week}, {@code Q2Week},
     * {@code twice weekly}, {@code Q1Month}, or {@code Q3Month}.
     *
     * @param frequency String frequency code or written rate, possibly {@code null}
     * @return PeriodicFrequency periodic descriptor, or {@code null} for daily or unknown frequencies
     */
    public static PeriodicFrequency periodicFrequency(String frequency) {
        if (frequency == null) {
            return null;
        }
        String code = frequency.strip().toLowerCase(Locale.ROOT);
        Matcher counted = WRITTEN_FREQUENCY.matcher(code);
        if (counted.matches()) {
            int doses = doseCount(counted.group(1), counted.group(2));
            if (doses == 0) {
                return null;
            }
            return switch (periodUnit(counted.group(3))) {
                case 'W' -> new PeriodicFrequency(doses, 7, "W");
                case 'M' -> new PeriodicFrequency(doses, 30, "M");
                default -> null;
            };
        }
        return switch (code) {
            case "q1week" -> new PeriodicFrequency(1, 7, "W");
            case "q2week" -> new PeriodicFrequency(1, 14, "W");
            case "q1month" -> new PeriodicFrequency(1, 30, "M");
            case "q3month" -> new PeriodicFrequency(1, 90, "M");
            default -> null;
        };
    }

    /**
     * Computes the exact dispense total (unrounded rational) for {@code maximumDose} over
     * {@code duration} in {@code durationUnit} at {@code frequency}.
     *
     * @param maximumDose  ExactAmount dose per administration (already scaled by site count)
     * @param duration     String numeric duration text
     * @param durationUnit String duration unit ({@code D}, {@code W}, {@code M})
     * @param frequency    String canonical frequency code
     * @return ExactAmount exact total dispensable units
     */
    public static ExactAmount exactDispenseTotal(ExactAmount maximumDose, String duration,
            String durationUnit, String frequency) {
        BigDecimal days = new BigDecimal(duration).multiply(BigDecimal.valueOf(findNDays(durationUnit)));
        return exactDispenseTotal(maximumDose, days, frequency);
    }

    /**
     * Computes the exact dispense total (unrounded rational) for {@code maximumDose} over
     * {@code days} active treatment days at {@code frequency}.
     *
     * @param maximumDose ExactAmount dose per administration (already scaled by site count)
     * @param days        BigDecimal active treatment days
     * @param frequency   String canonical frequency code
     * @return ExactAmount exact total dispensable units
     */
    public static ExactAmount exactDispenseTotal(ExactAmount maximumDose, BigDecimal days, String frequency) {
        PeriodicFrequency period = periodicFrequency(frequency);
        BigDecimal administrations = period == null
                ? days.multiply(BigDecimal.valueOf(findNPerDay(frequency)))
                : days.multiply(BigDecimal.valueOf(period.doses()))
                        .divide(BigDecimal.valueOf(period.days()), 0, RoundingMode.CEILING);
        return new ExactAmount(maximumDose.numerator().multiply(administrations), maximumDose.denominator());
    }

    /**
     * Computes the whole duration units ({@code D}, {@code W}, {@code M}) funded by a bare quantity
     * given an exact per-administration dose and frequency.
     *
     * @param quantity        BigDecimal numeric quantity
     * @param doseNumerator   BigDecimal dose numerator
     * @param doseDenominator BigDecimal dose denominator
     * @param frequency       String canonical frequency code
     * @param durationUnit    String duration unit ({@code D}, {@code W}, {@code M})
     * @return String whole duration count as plain string, or {@code null} when incalculable
     */
    public static String wholeDurationUnits(BigDecimal quantity, BigDecimal doseNumerator,
            BigDecimal doseDenominator, String frequency, String durationUnit) {
        double nDays = durationUnit == null ? 0d : findNDays(durationUnit);
        if (quantity == null || doseNumerator == null || doseDenominator == null
                || doseNumerator.signum() <= 0 || doseDenominator.signum() <= 0
                || nDays == 0d || frequency == null) {
            return null;
        }
        BigDecimal effectiveQuantity = quantity.multiply(doseDenominator);
        PeriodicFrequency period = periodicFrequency(frequency);
        if (period != null) {
            BigDecimal administrations = effectiveQuantity.divide(doseNumerator, 0, RoundingMode.FLOOR);
            return administrations.multiply(BigDecimal.valueOf(period.days()))
                    .divide(BigDecimal.valueOf((long) nDays * period.doses()), 0, RoundingMode.FLOOR)
                    .min(BigDecimal.valueOf(Integer.MAX_VALUE)).toPlainString();
        }
        double nPerDay = findNPerDay(frequency);
        if (nPerDay == 0d) {
            return null;
        }
        BigDecimal unitsPerDurationUnit = doseNumerator.multiply(BigDecimal.valueOf(nPerDay))
                .multiply(BigDecimal.valueOf(nDays));
        return effectiveQuantity.divide(unitsPerDurationUnit, MathContext.DECIMAL64)
                .setScale(6, RoundingMode.HALF_UP)
                .setScale(0, RoundingMode.FLOOR)
                .min(BigDecimal.valueOf(Integer.MAX_VALUE))
                .toPlainString();
    }

    /**
     * Computes whole duration units covered by a bare decimal quantity string using exact rational
     * dose arithmetic.
     *
     * @param quantity     String plain decimal quantity text
     * @param dose         ExactAmount exact dose per administration (already scaled by sites)
     * @param frequency    String canonical frequency code
     * @param durationUnit String target duration unit ({@code D}, {@code W}, {@code M})
     * @return String whole duration count, or {@code null} when incalculable
     */
    public static String durationCoveredBy(String quantity, ExactAmount dose, String frequency, String durationUnit) {
        if (quantity == null || dose == null || frequency == null || durationUnit == null) {
            return null;
        }
        if (periodicFrequency(frequency) != null) {
            return wholeDurationUnits(new BigDecimal(quantity), dose.numerator(), dose.denominator(), frequency, durationUnit);
        }
        ExactAmount required = exactDispenseTotal(dose, "1", durationUnit, frequency);
        if (required.numerator().signum() <= 0) {
            return null;
        }
        BigDecimal available = new BigDecimal(quantity).multiply(required.denominator());
        BigDecimal duration = available.divide(required.numerator(), 0, RoundingMode.FLOOR);
        return duration.min(BigDecimal.valueOf(Integer.MAX_VALUE)).toPlainString();
    }

    /**
     * Returns {@code true} when {@code word} is a counted dosage form ({@code tab}, {@code capsules},
     * {@code puffs}, {@code drops}, etc.).
     *
     * @param word String dosage form word, possibly {@code null}
     * @return boolean {@code true} if the word denotes a counted dosage form
     */
    public static boolean isCountedForm(String word) {
        return SigVocabulary.isCountedForm(word);
    }

    /**
     * Returns {@code true} when the written instruction states an explicit dispensing count
     * (e.g. {@code dispense 30 tablets}) that disagrees with the proposed count.
     *
     * <p>Reads the {@link SigText} normal form. Directions above {@link SigText#MAX_LENGTH} are saved
     * as written with nothing parsed (owner decision D3), so no count is read from them and they
     * never conflict: this check runs before a prescription is issued and must not block that save.
     *
     * @param written  String written prescription text
     * @param proposed BigDecimal proposed quantity amount, or {@code null}
     * @param unit     String recorded dispensing unit (may be {@code null} for bare counts)
     * @return boolean {@code true} when a written tablet/capsule count conflicts with {@code proposed}
     */
    public static boolean conflictingDispenseCount(String written, BigDecimal proposed, String unit) {
        if (written == null || proposed == null) {
            return false;
        }
        SigText sigText = SigText.of(written);
        if (sigText.tooLong()) {
            return false;
        }
        Matcher supply = WRITTEN_DISPENSE_COUNT.matcher(sigText.text());
        if (!supply.find()) {
            return false;
        }
        if (unit != null && !DISPENSING_UNIT.matcher(unit).matches()) {
            return false;
        }
        do {
            if (proposed.compareTo(new BigDecimal(supply.group(1))) != 0) {
                return true;
            }
        } while (supply.find());
        return false;
    }

    /**
     * Returns {@code true} when {@code written} contains any explicit {@code dispense N tabs/caps} count.
     *
     * @param written String written prescription text
     * @return boolean {@code true} if an explicit dispense count is present
     */
    public static boolean hasWrittenDispenseCount(String written) {
        return written != null && WRITTEN_DISPENSE_COUNT.matcher(written).find();
    }

    /**
     * Returns the number of doses a written rate states, from the parts of a
     * {@code WRITTEN_FREQUENCY} match: {@code once}, {@code twice} or {@code thrice}, or a count.
     *
     * @param multiplier String {@code once}, {@code twice} or {@code thrice}, or {@code null} when a count is written
     * @param count      String the written count (digits or a number word), read when {@code multiplier} is {@code null}
     * @return int the dose count, or {@code 0} when the count is not a supported number
     */
    static int doseCount(String multiplier, String count) {
        if (multiplier != null) {
            return switch (multiplier.toLowerCase(Locale.ROOT)) {
                case "once" -> 1;
                case "twice" -> 2;
                default -> 3;
            };
        }
        String number = convertWordToNumerical(count);
        return DOSE_COUNT.matcher(number).matches() ? Integer.parseInt(number) : 0;
    }

    /**
     * Returns the period of a written rate ({@code D}, {@code W} or {@code M}) from the period word
     * of a {@code WRITTEN_FREQUENCY} match.
     *
     * @param period String the written period word ({@code daily}, {@code a week}, ...)
     * @return char upper-case first letter of the period
     */
    static char periodUnit(String period) {
        return Character.toUpperCase(period.charAt(0));
    }
}
