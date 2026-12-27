/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.prescript.data;

import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.utility.DoseText;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.DateUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The patient's medication list with one entry per product and regimen (#4420).
 *
 * <p>Every "unique" medication view reads this list: the E-Chart Medications panel, the
 * consultation "Current Medications", the chart prints, the flowsheets, the drug profile, the
 * lab graph and the REST Rx summary. They expect one line per medication the patient is on, so
 * a renewal must replace the earlier copy rather than add a line. A drug prescribed again by
 * searching for it, rather than with ReRx, leaves the earlier row unarchived, and CDS-imported
 * history is never archived; keying on dated fields made each such renewal a new entry.
 *
 * <p>Two rows are the same entry when they name the same product and the same regimen: dose,
 * dose range, frequency, route, method, form and PRN, or the written instructions when the
 * regimen was entered as free text. Two concurrent regimens of one product (#4270) therefore
 * stay apart. Dates, quantity, repeats, duration, dispensing details, prescriber, pharmacy,
 * comments and term flags are prescription history, not regimen, and do not split an entry.
 *
 * <p>Of the rows that make up one entry the newest current, unarchived row is listed; when
 * none is current and unarchived, the newest row is. A newer archived copy therefore does not
 * hide a sibling the patient is still taking, and a discontinued renewal is not replaced by an
 * expired predecessor. Deleted rows never appear, and rows that do not identify their product
 * are never merged. The full history stays available through
 * {@link RxPrescriptionData#getPrescriptionsByPatient(int)}.
 *
 * @since 2026-10-08
 */
public final class UniqueMedicationList {

    private static final Set<String> STOPPED_STATUSES =
            Set.of("SUSPENDED", "ABORTED", "COMPLETED", "OBSOLETE", "NULLIFIED");

    /** The quantity line that {@code RxWriteScript2Action} appends to every written instruction. */
    private static final Pattern DISPENSE_LINE = Pattern.compile("^(?:qty|mitte)\\s*:.*$",
            Pattern.CASE_INSENSITIVE);

    private UniqueMedicationList() {
    }

    /**
     * Selects one row per product and regimen.
     *
     * @param drugs the patient's drug rows in any order, never null (a DAO result); not modified
     * @return the selected rows, newest (highest id) first
     */
    public static List<Drug> select(List<Drug> drugs) {
        List<Drug> newestFirst = new ArrayList<>(drugs);
        newestFirst.sort(new Drug.ComparatorIdDesc());

        Map<Object, Drug> chosen = new LinkedHashMap<>();
        for (Drug drug : newestFirst) {
            if (drug == null || drug.isDeleted()) {
                continue;
            }
            // Imported NEW/SUSPENDED/UNKNOWN history stays visible in its category/history view,
            // but must not become a "Current Medications" line through the legacy fallback.
            if (drug.getCdsCurrentness() != null && !isActive(drug)) {
                continue;
            }
            // An unidentified product is its own entry: equal blanks do not make two drugs the same.
            Object key = hasProductIdentity(drug) ? Entry.from(drug) : new Object();
            Drug current = chosen.get(key);
            if (current == null || (!isActive(current) && isActive(drug))) {
                chosen.put(key, drug);
            }
        }

        List<Drug> result = new ArrayList<>(chosen.values());
        result.sort(new Drug.ComparatorIdDesc());
        return result;
    }

    /** One current row per regimen without the inactive history fallback. */
    public static List<Drug> currentForDisplay(List<Drug> drugs) {
        return select(drugs).stream().filter(UniqueMedicationList::isActive).toList();
    }

    /** An explicit import keeps separate products and sites even if their rendered directions overlap. */
    public static List<String> currentImportLines(List<Drug> drugs) {
        record Line(Object regimen, String directions) {}
        Map<Line, String> lines = new LinkedHashMap<>();
        for (Drug drug : drugs) {
            if (!isActive(drug)) continue;
            String text = displayText(drug).replace('\n', ' ').replace('\r', ' ');
            if (text.isBlank()) continue;
            Object regimen = hasProductIdentity(drug) ? Entry.from(drug) : new Object();
            lines.putIfAbsent(new Line(regimen, text), text);
        }
        return List.copyOf(lines.values());
    }

    /** Text for chart views, including legacy records without written instructions. */
    public static String displayText(Drug drug) {
        if (io.github.carlos_emr.carlos.util.StringUtils.filled(drug.getSpecial())) return drug.getSpecial();
        String name = productName(drug);
        String doseUnit = doseUnit(io.github.carlos_emr.carlos.util.StringUtils.filled(drug.getCustomName()),
                drug.getUnit(), drug.getDrugForm(), drug.getDosage(), drug.getCdsDoseText());
        return recordedRegimen(name, drug.getDosage(), drug.getUnit(), doseUnit,
                recordedDose(drug.getTakeMin(), drug.getTakeMax(), drug.getCdsDoseText(), doseUnit),
                drug.getRoute(), drug.getFreqCode(), drug.isPrn());
    }

    /** Legacy and imported records may use a zero DIN for unrelated products. */
    static String productIdentifier(Drug drug) {
        String identifier = StringUtils.trimToNull(drug.getRegionalIdentifier());
        return io.github.carlos_emr.carlos.util.StringUtils.filled(identifier) && !identifier.matches("0+")
                ? identifier : null;
    }

    /** Product identity without directions or note text for views that only identify a medication. */
    static String productName(Drug drug) {
        return java.util.stream.Stream.of(drug.getCustomName(), drug.getBrandName(), drug.getGenericName(),
                productIdentifier(drug), drug.getAtc())
                .filter(io.github.carlos_emr.carlos.util.StringUtils::filled).findFirst().orElse("");
    }

    public static boolean partialDate(String precision) {
        return PartialDate.YEARONLY.equals(precision) || PartialDate.YEARMONTH.equals(precision);
    }

    /** Older records use the year one in place of a missing date. */
    public static Date recordedDate(Date date) {
        return date == null || DateUtils.toCalendar(date).get(Calendar.YEAR) <= 1 ? null : date;
    }

    /** A partial date is displayable at its recorded precision. Its padded day is not an exact start. */
    public static Date recordedStart(Drug drug, boolean partialStart) {
        return drug.getStartDateUnknown() && !partialStart ? null : recordedDate(drug.getRxDate());
    }

    /**
     * Native courses can have an end calculated from a padded or unknown start. Only show an
     * exact day when it has a reliable basis. Discontinuations carry an independent date.
     */
    public static Date recordedEnd(Drug drug, boolean partialStart) {
        Date scheduled = recordedDate(drug.scheduledEndDate());
        Date start = drug.getRxDate();
        // A detailed edit can supply just an end date. A missing start cannot have
        // generated a calculated end, even if the unknown-start flag was preserved.
        if (scheduled != null && start != null && drug.getCdsCurrentness() == null) {
            boolean uncertainStart = partialStart || drug.getStartDateUnknown() || recordedDate(start) == null;
            if (uncertainStart && RxPrescriptionData.Prescription.matchesCalculatedEnd(drug, scheduled)) {
                scheduled = null;
            }
        }
        if (!drug.isDiscontinued()) return scheduled;
        Date archived = recordedDate(drug.getArchivedDate());
        if (Drug.REPRESCRIBED.equals(drug.getArchivedReason())) {
            // A replacement can shorten an existing interval. Its creation date alone
            // cannot establish a treatment end, e.g. for an open-ended CDS import.
            if (scheduled == null || archived == null) return scheduled;
        } else if (archived == null || scheduled == null || sameDateWithoutDuration(drug)) {
            // An explicit discontinuation supplies an independent stop.
            return archived;
        }
        return scheduled.before(archived) ? scheduled : archived;
    }

    /**
     * A native save can copy the start date when duration is absent. Explicit same-day
     * orders from the REST API have the same representation. Preserve the recorded date
     * without treating it as proof of duration or an expiry for a countdown.
     */
    public static boolean uncertainDuration(Drug drug) {
        return (!drug.isDiscontinued() || Drug.REPRESCRIBED.equals(drug.getArchivedReason()))
                && sameDateWithoutDuration(drug);
    }

    private static boolean sameDateWithoutDuration(Drug drug) {
        Date scheduled = drug.scheduledEndDate();
        return drug.getCdsCurrentness() == null && scheduled != null && drug.getRxDate() != null
                && DateUtils.isSameDay(drug.getRxDate(), scheduled)
                && !RxPrescriptionData.Prescription.hasRecordedDuration(drug.getDuration());
    }

    /** Avoid a definite status when classification depends on an unreliable end date. */
    public static boolean uncertainStatus(Drug drug, boolean partialStart) {
        if (drug.isArchived() || drug.isCustomNote() || drug.getCdsCurrentness() != null || drug.getEndDate() == null) {
            return false;
        }
        if (!sameDateWithoutDuration(drug) && recordedEnd(drug, partialStart) != null) return false;
        return isActive(drug) != isActiveCourse(drug.isLongTerm(), recordedStart(drug, false), null,
                drug.isPastMed(), drug.getRxStatus());
    }

    /** A profile reports when a row was archived, even when its scheduled end was in the future. */
    public static Date profileStatusDate(Drug drug, boolean partialStart) {
        if (drug.isArchived()) return recordedDate(drug.getArchivedDate());
        if (drug.getCdsCurrentness() != null || sameDateWithoutDuration(drug)) return null;
        return recordedEnd(drug, partialStart);
    }

    /** A catalogue product's unit can describe the strength, even when its strength field is blank. */
    static String doseUnit(boolean custom, String unit, String form, String strength, String explicitDose) {
        if (!custom && StringUtils.isBlank(explicitDose) && !RxUtil.isCountedForm(StringUtils.trimToEmpty(unit))
                && !org.apache.commons.lang3.Strings.CI.equals(StringUtils.trimToNull(unit), StringUtils.trimToNull(form))) {
            return null;
        }
        return RxUtil.recordedDoseUnit(unit, form, strength, explicitDose);
    }

    /** Legacy numeric fields use zero and -1 for missing bounds. Never turn them into a dose. */
    static String recordedDose(float low, float high, String explicit, String doseUnit) {
        if (StringUtils.isNotBlank(explicit)) return RxUtil.recordedDoseText(explicit, doseUnit);
        if (RxUtil.isOnlyRecordedDoseBound(low, high)) return "min " + RxUtil.recordedDoseText(DoseText.of(low), doseUnit);
        if (RxUtil.isOnlyRecordedDoseBound(high, low)) return "max " + RxUtil.recordedDoseText(DoseText.of(high), doseUnit);
        return low > 0 && high >= low && Float.isFinite(high)
                ? RxUtil.recordedDoseText(DoseText.range(low, high), doseUnit) : null;
    }

    /** Keep the selected course's identity, dates and restrictions. Never borrow older dispensing instructions. */
    static String recordedRegimen(String name, String strength, String unit, String doseUnit, String dose,
                                  String route, String frequency, boolean prn) {
        String amount = dose == null ? null : "Dose: " + dose;
        String product = doseUnit == null ? RxUtil.recordedDoseText(strength, unit) : strength;
        return java.util.stream.Stream.of(name, product, amount, route, frequency, prn ? "PRN" : null)
                .filter(StringUtils::isNotBlank).collect(Collectors.joining(" "));
    }

    private static boolean hasProductIdentity(Drug drug) {
        return gcn(drug) != null
                || StringUtils.isNotBlank(drug.getCustomName())
                || StringUtils.isNotBlank(drug.getBrandName())
                || StringUtils.isNotBlank(drug.getGenericName())
                || StringUtils.isNotBlank(drug.getRegionalIdentifier());
    }

    /**
     * An archive takes effect immediately, even on the last day of a course.
     * Imported rows use their CDS status. An absent end date alone does not imply expiry.
     */
    public static boolean isActive(Drug drug) {
        if (drug.isArchived() || drug.isCustomNote()) return false;
        if (drug.getCdsCurrentness() != null) return drug.isCurrent();
        return isActiveCourse(drug.isLongTerm(), drug.getStartDateUnknown() ? null : drug.getRxDate(),
                drug.getEndDate(), drug.isPastMed(), drug.getRxStatus());
    }

    /** Shared by stored drugs and their prescription views, including chart printouts. */
    static boolean isActiveCourse(boolean longTerm, Date startDate, Date endDate, boolean past, String status) {
        // An explicit stop overrides maintenance status and remaining days on the prescription.
        String state = StringUtils.trimToEmpty(status).toUpperCase(Locale.ROOT);
        if (STOPPED_STATUSES.contains(state)) return false;
        // Past medication can also mean an existing home treatment explicitly marked Active.
        boolean historical = past && !"ACTIVE".equals(state);
        if (endDate == null) {
            // Do not infer an open-ended course from a planned or historical entry.
            return !historical && !"NEW".equals(state)
                    && (startDate == null || DateUtils.truncatedCompareTo(startDate, new Date(), Calendar.DATE) <= 0);
        }
        if (longTerm && !historical) return true;
        // Compare calendar days, including the whole last day of the course.
        return !DateUtils.truncate(new Date(), Calendar.DATE).after(endDate);
    }

    /** GCN {@code 0} is the "no code" value custom and drugref entries carry. */
    private static String gcn(Drug drug) {
        String gcn = StringUtils.trimToNull(drug.getGcnSeqNo());
        return "0".equals(gcn) ? null : gcn;
    }

    /**
     * The product and regimen of one row. Text is trimmed and blank text is treated as absent,
     * because legacy rows store the same "nothing" as null, empty or spaces.
     */
    private record Entry(List<Object> product, List<Object> regimen) {
        private static Entry from(Drug drug) {
            return new Entry(
                    values(gcn(drug), text(drug.getBrandName()), text(drug.getCustomName()),
                            strengthText(drug.getGenericName()), text(drug.getAtc()), text(drug.getRegionalIdentifier()),
                            strengthText(drug.getDosage()), text(drug.getUnit()), text(drug.getDrugForm())),
                    // Not unitName: RxWriteScript2Action stores the quantity's unit (and the Mitte marker) there.
                    values(drug.getTakeMin(), drug.getTakeMax(), text(drug.getFreqCode()), text(drug.getRoute()),
                            text(drug.getMethod()), drug.isPrn(), freeTextRegimen(drug)));
        }

        /**
         * The written instructions, when they are the only record of the regimen. Parsed
         * instructions also hold free-text duration and the prescriber's wording, which change
         * between renewals of one regimen, so they count only when nothing was parsed or the course has multiple steps. The
         * quantity line is dispensing detail and is dropped either way.
         */
        private static String freeTextRegimen(Drug drug) {
            String special = StringUtils.defaultString(drug.getSpecial());
            // Parsed fields describe only the first step of a taper.
            if (!drug.isCustomInstructions() && StringUtils.isNotBlank(drug.getFreqCode())) {
                if (!RxUtil.hasMultipleDosingSteps(special)) return null;
                special = RxUtil.renewalDirections(drug);
                if (!RxUtil.hasMultipleDosingSteps(special)) return null;
            }
            String instructions = Arrays.stream(special.split("\\R"))
                    .map(String::trim)
                    .filter(line -> !line.isEmpty() && !DISPENSE_LINE.matcher(line).matches())
                    .collect(Collectors.joining("\n"));
            return instructions.isEmpty() ? null : instructions;
        }

        private static String text(String value) {
            return StringUtils.trimToNull(value);
        }

        /**
         * Text that states the product strength: the generic name and the dosage. Until #6185 the
         * strength was stored with a trailing zero ("amoxicillin 250.0mg capsule", "250.0mg") and
         * since then without ("250mg"). A renewal written after the change is the same product as
         * the prescription written before it, so the two are compared with the zero left out.
         */
        private static String strengthText(String value) {
            return DoseText.withPlainNumbers(text(value));
        }

        private static List<Object> values(Object... values) {
            // List.of/copyOf reject the nulls that absent fields map to. The backing array is private.
            return Collections.unmodifiableList(Arrays.asList(values));
        }
    }
}
