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
import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.utility.DoseText;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.DateUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
 * <p>Of the rows that make up one entry the newest current, unarchived row is listed. An
 * incomplete row that could describe several concurrent regimens yields to a current row that
 * identifies just one. When none is current and unarchived, the newest row is. A newer archived copy does not
 * hide a sibling the patient is still taking, and a discontinued renewal is not replaced by an
 * expired predecessor. Deleted rows never appear, and rows that do not identify their product
 * are never merged. The full history stays available through
 * {@link RxPrescriptionData#getPrescriptionsByPatient(int)}.
 *
 * @since 2026-10-08
 */
public final class UniqueMedicationList {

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

        Map<List<Object>, List<Group>> byProduct = new LinkedHashMap<>();
        List<Drug> unidentified = new ArrayList<>();
        for (Drug drug : newestFirst) {
            if (isExcludedDrug(drug)) {
                continue;
            }
            // An unidentified product is its own entry: equal blanks do not make two drugs the same.
            if (!hasProductIdentity(drug)) {
                unidentified.add(drug);
            } else {
                addToProductGroup(byProduct, drug);
            }
        }

        List<Drug> result = new ArrayList<>(unidentified);
        for (List<Group> groups : byProduct.values()) {
            for (Group group : groups) {
                result.add(group.representative(groups));
            }
        }
        result.sort(new Drug.ComparatorIdDesc());
        return result;
    }

    private static boolean isExcludedDrug(Drug drug) {
        if (drug == null || drug.isDeleted()) {
            return true;
        }
        // Imported NEW/SUSPENDED/UNKNOWN history stays visible in its category/history view,
        // but must not become a "Current Medications" line through the legacy fallback.
        return drug.getCdsCurrentness() != null && !isActive(drug);
    }

    private static void addToProductGroup(Map<List<Object>, List<Group>> byProduct, Drug drug) {
        Entry entry = Entry.from(drug);
        List<Group> groups = byProduct.computeIfAbsent(entry.product(), ignored -> new ArrayList<>());
        Group match = findMatchingGroup(groups, entry);
        if (match == null) {
            groups.add(new Group(drug, entry));
        } else {
            match.add(drug, entry);
        }
    }

    private static Group findMatchingGroup(List<Group> groups, Entry entry) {
        for (Group group : groups) {
            if (group.matches(entry)) {
                return group;
            }
        }
        return null;
    }

    private static final class Group {
        private record Member(Drug drug, Entry entry) {}

        private final List<Member> members = new ArrayList<>();

        private Group(Drug drug, Entry entry) {
            add(drug, entry);
        }

        private boolean matches(Entry candidate) {
            // Every recorded field must agree. Evidence of the same regimen can come from
            // any renewal. An older row with a missing frequency may only match the wording
            // of one renewal because the prescribed course length changed.
            boolean match = false;
            for (Member member : members) {
                Entry entry = member.entry();
                if (!entry.compatibleFields(candidate)) {
                    return false;
                }
                match |= entry.sameRegimen(candidate);
            }
            return match;
        }

        private void add(Drug drug, Entry entry) {
            members.add(new Member(drug, entry));
        }

        // A new row with no frequency might fit both BID and TID. Decide which row to show
        // only once all the regimens are known, so neither recorded frequency disappears.
        private Drug representative(List<Group> groups) {
            Drug newestActive = null;
            for (Member member : members) {
                if (!isActive(member.drug())) continue;
                if (newestActive == null) newestActive = member.drug();
                if (groups.stream().noneMatch(other -> other != this && other.matches(member.entry()))) {
                    return member.drug();
                }
            }
            return newestActive == null ? members.getFirst().drug() : newestActive;
        }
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
            Line key = new Line(regimenKey(drug), directionsWithoutQuantity(drug, text));
            lines.merge(key, drug, (first, next) -> first.getId() >= next.getId() ? first : next);
        }
        return lines.values().stream().map(MedicationDisplay::importLine).toList();
    }

    private static String directionsWithoutQuantity(Drug drug, String special) {
        // Free-text supplies such as "1 large tube" are safe to exclude when the recorded
        // dispensing fields confirm the footer. Keep unverified clinical text in the key.
        String[] lines = special.stripTrailing().split("\\R");
        int end = lines.length;
        if (end > 0 && RxUtil.isRecordedDispensingLine(lines[end - 1].strip(), drug)) {
            end--;
        }
        return Arrays.stream(lines, 0, end)
                .map(String::trim)
                .filter(line -> !line.isEmpty() && !PrescriptionDispensingFooter.isDispensingLine(line))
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

    /**
     * Returns the medication status badge key shared by both prescribing editors.
     *
     * @param drug Drug the medication row
     * @param partial boolean true when the row's start date is partial
     * @param noteRow boolean true when the row is a custom note
     * @return String one of VOIDED, ARCHIVED, SUSPENDED, NEW, HISTORICAL, CURRENT,
     *     UNKNOWN_IMPORTED, UNCERTAIN, INACTIVE, or null when no badge applies
     */
    public static String statusKey(Drug drug, boolean partial, boolean noteRow) {
        if (MedicationTimeline.isVoidedOrder(drug)) {
            return "VOIDED";
        }
        if (drug.isArchived()) {
            return "ARCHIVED";
        }
        String importedStatus = drug.getCdsCurrentness();
        if (importedStatus != null) {
            return switch (importedStatus) {
                case "SUSPENDED", "NEW", "HISTORICAL", "CURRENT" -> importedStatus;
                default -> "UNKNOWN_IMPORTED";
            };
        }
        if (uncertainStatus(drug, partial)) {
            return "UNCERTAIN";
        }
        if (!noteRow && !isActive(drug)) {
            return "INACTIVE";
        }
        return null;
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
    private record Entry(
            List<Object> product,
            float takeMin,
            float takeMax,
            String freqCode,
            String route,
            String method,
            boolean prn,
            Object writtenRegimen,
            String writtenDirections,
            String prnDirections) {

        private static Entry from(Drug drug) {
            String written = writtenDirections(drug);
            String freq = text(drug.getFreqCode());
            String directions = RxUtil.renewalDirections(drug);
            // The saved frequency can omit specific weekdays as well as later steps of a taper.
            // Compare those directions without letting pharmacy notes or repeats split renewals.
            Object regimen = written;
            // A frequency alone cannot distinguish two written doses when either bound is absent.
            if (!drug.isCustomInstructions() && freq != null
                    && !isUnspecifiedDose(drug.getTakeMin()) && !isUnspecifiedDose(drug.getTakeMax())) {
                regimen = RxUtil.chartRegimen(directions);
            }
            // A generated product heading can survive footer removal even when no directions
            // were written. It cannot explain a difference in the structured dosing fields.
            String backfillEvidence = StringUtils.isBlank(directions) ? null : written;
            return new Entry(
                    values(gcn(drug), text(drug.getBrandName()), text(drug.getCustomName()),
                            strengthText(drug.getGenericName()), text(drug.getAtc()), text(drug.getRegionalIdentifier()),
                            strengthText(drug.getDosage()), text(drug.getUnit()), text(drug.getDrugForm())),
                    // Not unitName: the prescribing page stores the quantity's unit (and the Mitte marker) there.
                    drug.getTakeMin(), drug.getTakeMax(), freq, text(drug.getRoute()),
                    text(drug.getMethod()), drug.isPrn(), regimen, backfillEvidence,
                    drug.isPrn() ? directions : null);
        }

        private boolean compatibleFields(Entry other) {
            // A missing bound can be filled only if the resulting range is possible in both rows.
            float minimum = Math.max(takeMin, other.takeMin);
            return allowsMinimum(minimum) && other.allowsMinimum(minimum)
                    && compatiblePrn(other)
                    && compatibleDose(takeMin, other.takeMin)
                    && compatibleDose(takeMax, other.takeMax)
                    && compatibleText(freqCode, other.freqCode)
                    && compatibleText(route, other.route)
                    && compatibleText(method, other.method);
        }

        /** Called only after ruling out contradictions in the recorded fields. */
        private boolean sameRegimen(Entry other) {
            // A parser upgrade can fill empty fields on a renewal with the same directions.
            if (writtenDirections != null && writtenDirections.equals(other.writtenDirections)) {
                return true;
            }
            return Float.compare(takeMin, other.takeMin) == 0
                    && Float.compare(takeMax, other.takeMax) == 0
                    && java.util.Objects.equals(freqCode, other.freqCode)
                    && java.util.Objects.equals(route, other.route)
                    && java.util.Objects.equals(method, other.method)
                    && prn == other.prn
                    && java.util.Objects.equals(writtenRegimen, other.writtenRegimen);
        }

        private boolean allowsMinimum(float minimum) {
            return Float.isFinite(takeMin) && Float.isFinite(takeMax)
                    && (isUnspecifiedDose(takeMax) || minimum <= takeMax);
        }

        private boolean compatiblePrn(Entry other) {
            if (prn == other.prn) {
                return true;
            }
            return prn ? prnBackfilledFrom(other) : other.prnBackfilledFrom(this);
        }

        private boolean prnBackfilledFrom(Entry earlier) {
            boolean filledAnotherField = (isUnspecifiedDose(earlier.takeMin) && !isUnspecifiedDose(takeMin))
                    || (isUnspecifiedDose(earlier.takeMax) && !isUnspecifiedDose(takeMax))
                    || (earlier.freqCode == null && freqCode != null)
                    || (earlier.route == null && route != null)
                    || (earlier.method == null && method != null);
            // A filled route or dose alone cannot explain a change from scheduled to as-needed use.
            return filledAnotherField && RxUtil.directionsSpecifyPrn(prnDirections);
        }

        private static boolean isUnspecifiedDose(float value) {
            return value <= 0f;
        }

        private static boolean compatibleDose(float first, float second) {
            return Float.compare(first, second) == 0 || isUnspecifiedDose(first) || isUnspecifiedDose(second);
        }

        private static boolean compatibleText(String first, String second) {
            return first == null || second == null || first.equals(second);
        }

        /**
         * The written instructions stripped of blank lines and the dispensing footer.
         */
        private static String writtenDirections(Drug drug) {
            String special = StringUtils.defaultString(drug.getSpecial());
            String instructions = directionsWithoutQuantity(drug, special);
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
