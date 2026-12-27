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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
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
                result.add(group.chosen);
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
        private Drug chosen;
        private final List<Entry> members = new ArrayList<>();

        private Group(Drug drug, Entry entry) {
            this.chosen = drug;
            this.members.add(entry);
        }

        private boolean matches(Entry candidate) {
            for (Entry member : members) {
                if (!member.sameRegimen(candidate)) {
                    return false;
                }
            }
            return !members.isEmpty();
        }

        private void add(Drug drug, Entry entry) {
            members.add(entry);
            if (!isActive(chosen) && isActive(drug)) {
                chosen = drug;
            }
        }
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
        String name = java.util.stream.Stream.of(drug.getCustomName(), drug.getBrandName(), drug.getGenericName(),
                drug.getRegionalIdentifier(), drug.getAtc())
                .filter(io.github.carlos_emr.carlos.util.StringUtils::filled).findFirst().orElse("");
        String doseUnit = doseUnit(io.github.carlos_emr.carlos.util.StringUtils.filled(drug.getCustomName()),
                drug.getUnit(), drug.getDrugForm(), drug.getDosage(), drug.getCdsDoseText());
        return recordedRegimen(name, drug.getDosage(), drug.getUnit(), doseUnit,
                recordedDose(drug.getTakeMin(), drug.getTakeMax(), drug.getCdsDoseText(), doseUnit),
                drug.getRoute(), drug.getFreqCode(), drug.isPrn());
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
    private record Entry(
            List<Object> product,
            float takeMin,
            float takeMax,
            String freqCode,
            String route,
            String method,
            boolean prn,
            String freeText,
            String writtenDirections,
            String prnDirections) {

        private static Entry from(Drug drug) {
            String written = writtenDirections(drug);
            String freq = text(drug.getFreqCode());
            String directions = RxUtil.renewalDirections(drug);
            // Parsed fields describe only the first step of a taper. Compare later steps
            // without letting the pharmacy note or repeat count split identical courses.
            String freeText = written;
            if (!drug.isCustomInstructions() && freq != null) {
                freeText = RxUtil.hasMultipleDosingSteps(directions) ? directions : null;
            }
            return new Entry(
                    values(gcn(drug), text(drug.getBrandName()), text(drug.getCustomName()),
                            strengthText(drug.getGenericName()), text(drug.getAtc()), text(drug.getRegionalIdentifier()),
                            strengthText(drug.getDosage()), text(drug.getUnit()), text(drug.getDrugForm())),
                    // Not unitName: RxWriteScript2Action stores the quantity's unit (and the Mitte marker) there.
                    drug.getTakeMin(), drug.getTakeMax(), freq, text(drug.getRoute()),
                    text(drug.getMethod()), drug.isPrn(), freeText, written,
                    drug.isPrn() ? directions : null);
        }

        private boolean sameRegimen(Entry other) {
            if (Float.compare(takeMin, other.takeMin) == 0
                    && Float.compare(takeMax, other.takeMax) == 0
                    && java.util.Objects.equals(freqCode, other.freqCode)
                    && java.util.Objects.equals(route, other.route)
                    && java.util.Objects.equals(method, other.method)
                    && prn == other.prn
                    && java.util.Objects.equals(freeText, other.freeText)) {
                return true;
            }
            // A renewal written with the exact same directions after a parser upgrade may fill
            // structured columns that were empty before; collapse when none contradict each other.
            return writtenDirections != null
                    && writtenDirections.equals(other.writtenDirections)
                    && compatiblePrn(other)
                    && compatibleDose(takeMin, other.takeMin)
                    && compatibleDose(takeMax, other.takeMax)
                    && compatibleText(freqCode, other.freqCode)
                    && compatibleText(route, other.route)
                    && compatibleText(method, other.method);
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
            return Float.isFinite(value) && value <= 0f;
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
            String instructions = Arrays.stream(special.split("\\R"))
                    .map(String::trim)
                    .filter(line -> !line.isEmpty() && !PrescriptionDispensingFooter.isDispensingLine(line))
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
