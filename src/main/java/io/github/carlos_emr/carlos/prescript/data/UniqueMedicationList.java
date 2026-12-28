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
import java.util.Calendar;
import java.util.Date;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

    /** The quantity line that {@code RxWriteScript2Action} appends to every written instruction. */
    private static final Pattern DISPENSE_LINE = Pattern.compile("^(?:qty|mitte)\\s*:.*$",
            Pattern.CASE_INSENSITIVE);

    private UniqueMedicationList() {
    }

    /**
     * The legacy Current profile retains the first row in saved order for each GCN,
     * or each custom name for GCN zero. Apply this once after gathering all linked
     * charts so an already collapsed result cannot be mistaken for a missing chart.
     */
    public static List<Drug> legacyProfile(List<Drug> rows) {
        var products = new HashSet<String>();
        var customNames = new HashSet<String>();
        var result = new ArrayList<Drug>();
        for (Drug drug : rows) {
            String gcn = drug.getGcnSeqNo();
            if ("0".equals(gcn)) {
                String name = drug.getCustomName();
                if (name != null && !customNames.add(name)) continue;
            } else if (gcn != null && !products.add(gcn)) {
                continue;
            }
            result.add(drug);
        }
        return result;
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
            Object key = regimenKey(drug);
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
        Map<Line, Drug> lines = new LinkedHashMap<>();
        for (Drug drug : drugs) {
            if (!isActive(drug)) continue;
            String text = MedicationDisplay.text(drug);
            if (text.isBlank()) continue;
            // A renewal can change the quantity without changing the directions. Keep the newest
            // written line, including its dispensing details, for each distinct set of directions.
            Line key = new Line(regimenKey(drug), directionsWithoutQuantity(text));
            lines.merge(key, drug, (first, next) -> first.getId() >= next.getId() ? first : next);
        }
        return lines.values().stream().map(MedicationDisplay::importLine).toList();
    }

    private static String directionsWithoutQuantity(String special) {
        return Arrays.stream(special.split("\\R"))
                .map(String::trim)
                .filter(line -> !line.isEmpty() && !DISPENSE_LINE.matcher(line).matches())
                .collect(Collectors.joining("\n"));
    }

    /** Include separately stored substitution and refill restrictions in each view of the regimen. */
    public static String displayText(Drug drug) {
        String text = MedicationDisplay.text(drug);
        if (Boolean.TRUE.equals(drug.isCustomNote())) return text;
        return RxPrescriptionData.Prescription.withDispensingRestrictions(text, drug.isNoSubs(),
                drug.getRefillQuantity(), drug.getRefillDuration(), drug.getCdsCurrentness() != null);
    }

    /** Whether the chart and prescribing views should treat this row as current. */
    public static boolean isActive(Drug drug) {
        return MedicationActivity.isActive(drug);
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
        return isActive(drug) != MedicationActivity.isActiveCourse(drug.isLongTerm(), recordedStart(drug, false), null,
                drug.isPastMed(), drug.getRxStatus());
    }

    /** A profile reports when a row was archived, even when its scheduled end was in the future. */
    public static Date profileStatusDate(Drug drug, boolean partialStart) {
        if (drug.isArchived()) return recordedDate(drug.getArchivedDate());
        if (drug.getCdsCurrentness() != null || sameDateWithoutDuration(drug)) return null;
        return recordedEnd(drug, partialStart);
    }

    /** An unidentified product is its own entry. Equal blanks do not make two drugs the same. */
    private static Object regimenKey(Drug drug) {
        return hasProductIdentity(drug) ? Entry.from(drug) : new Object();
    }

    private static boolean hasProductIdentity(Drug drug) {
        return gcn(drug) != null
                || StringUtils.isNotBlank(drug.getCustomName())
                || StringUtils.isNotBlank(drug.getBrandName())
                || StringUtils.isNotBlank(drug.getGenericName())
                || StringUtils.isNotBlank(drug.getRegionalIdentifier());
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
            String instructions = directionsWithoutQuantity(special);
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
