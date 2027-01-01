/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.operation;

import io.github.carlos_emr.carlos.commn.dao.CdsImportPreparationDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportConfigurationService;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportedDispenseUnitResolver;
import io.github.carlos_emr.carlos.managers.PrescriptionManager;
import io.github.carlos_emr.carlos.prescript.util.ReviewedMedication;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.utility.DoseText;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;

/** Medications of the chart as rows, with the texts that a medication review compares. */
@Component
class MedicationReader {
    private static final Pattern AS_NEEDED = Pattern.compile("\\bPRN\\b", Pattern.CASE_INSENSITIVE);

    private final PrescriptionManager prescriptions;
    private final DrugDao drugs;
    private final ChartDetailLoader details;
    private final CdsImportPreparationDao preparations;
    private final CdsImportConfigurationService configuration;

    MedicationReader(PrescriptionManager prescriptions, DrugDao drugs, ChartDetailLoader details,
            CdsImportPreparationDao preparations, CdsImportConfigurationService configuration) {
        this.prescriptions = prescriptions;
        this.drugs = drugs;
        this.details = details;
        this.preparations = preparations;
        this.configuration = configuration;
    }

    /**
     * @param scope {@code current}: not stopped, also when the last prescription has ended; {@code longTerm}: of these the
     *              long-term ones; {@code all}: each medication the patient ever had, once, with its latest order
     */
    List<Drug> read(OperationContext context, String scope) {
        var found = switch (scope) {
            case "current" -> prescriptions.getActiveMedications(context.user(), Integer.valueOf(context.demographicNo()));
            case "longTerm" -> prescriptions.getLongTermDrugs(context.user(), context.demographicNo());
            case "all" -> prescriptions.getUniqueDrugsByPatient(context.user(), context.demographicNo());
            default -> throw new IllegalArgumentException("Unknown scope");
        };
        // The manager answers a missing privilege with null.
        if (found == null) throw new SecurityException("missing required sec object (_demographic)");
        if (found.stream().anyMatch(drug -> !Objects.equals(drug.getDemographicId(), context.demographicNo()))) {
            throw new IllegalStateException("A medication belongs to another chart");
        }
        return found;
    }

    /** {@code position}: as arranged on the prescription page; {@code newest}: last ordered first. */
    static Comparator<Drug> order(String order) {
        var position = Comparator.comparing(Drug::getPosition, Comparator.nullsLast(Comparator.<Integer>naturalOrder()));
        return switch (order) {
            case "position" -> position.thenComparing(Drug::getId);
            case "positionDescending" -> Comparator.comparing(Drug::getPosition, Comparator.nullsLast(Comparator.<Integer>reverseOrder()))
                    .thenComparing(Drug::getRxDate, Comparator.nullsLast(Comparator.reverseOrder())).thenComparing(Drug::getId, Comparator.reverseOrder());
            case "newest" -> Comparator.comparing(Drug::getCreateDate, Comparator.nullsLast(Comparator.<java.util.Date>reverseOrder()))
                    .thenComparing(Drug::getId, Comparator.reverseOrder());
            default -> throw new IllegalArgumentException("Unknown order");
        };
    }

    /** Fields that every use can have, one builder per medication. */
    List<Row> describe(List<Drug> found, boolean capitals) {
        // Only an import can store a start date of which the day is not known.
        var partial = details.partialDates(PartialDate.DRUGS, PartialDate.DRUGS_STARTDATE,
                found.stream().filter(drug -> drug.getCdsCurrentness() != null).map(Drug::getId).toList());
        return found.stream().map(drug -> {
            var start = ChartDate.of(drug.getRxDate(), partial.get(drug.getId()));
            var amount = amount(drug);
            var cdsDose = Row.blankToNull(drug.getCdsDoseText());
            return new Row().text("id", drug.getId().toString()).text("name", name(drug)).text("instructions", drug.getSpecial())
                    .text("summary", Row.oneLine(drug.getSpecial(), capitals))
                    .text("dose", Objects.requireNonNullElse(cdsDose, amount)).text("schedule", schedule(drug, amount, cdsDose))
                    .text("frequency", drug.getFreqCode()).text("route", drug.getRoute())
                    .put("startDate", start.day()).text("startText", start.text()).date("endDate", drug.getEndDate())
                    .put("longTerm", drug.getLongTerm()).put("prn", drug.isPrn()).put("inEffect", inEffect(drug))
                    .text("duration", drug.getDuration()).text("durationUnit", drug.getDurUnit()).text("quantity", drug.getQuantity())
                    .text("repeats", Objects.toString(drug.getRepeat(), null)).put("noSubs", drug.getNoSubs()).put("imported", drug.getCdsCurrentness() != null)
                    .text("atc", drug.getAtc()).text("provider", drug.getProviderNo());
        }).toList();
    }

    /** Numeric dose from the recorded bounds, omitting absent, non-finite, negative sentinels (e.g. {@code -1}) and one-sided zeros. */
    private static String amount(Drug drug) {
        Float min = drug.recordedTakeMin();
        Float max = drug.recordedTakeMax();
        if (min == null || max == null) return "";
        float low = min;
        float high = max;
        if (!Float.isFinite(low) || !Float.isFinite(high) || low < 0f || high < 0f || (low == 0f) != (high == 0f)) {
            return "";
        }
        return DoseText.range(low, high);
    }

    /** Null when an imported medication says that nobody knows it. A stopped one counts as stopped, whatever reason was stored. */
    static Boolean inEffect(Drug drug) {
        return drug.isArchived() ? Boolean.FALSE : "UNKNOWN".equals(drug.getCdsCurrentness()) ? null : Boolean.valueOf(drug.isCurrent());
    }

    private static String name(Drug drug) {
        var brand = known(drug.getBrandName());
        var custom = known(drug.getCustomName());
        return brand != null ? brand : custom != null ? custom : known(drug.getGenericName());
    }

    /** Some imported rows hold the word null. */
    private static String known(String name) {
        var text = Row.blankToNull(name);
        return "null".equals(text) ? null : text;
    }

    /** Amount, frequency and PRN as one text, for example {@code 1-2 BID PRN}. */
    private static String schedule(Drug drug, String amount, String cdsDose) {
        var code = Objects.requireNonNullElse(Row.blankToNull(drug.getFreqCode()), "");
        boolean meaningless = "0".equals(amount) && (code.isEmpty() || cdsDose != null);
        var text = (amount.isEmpty() || meaningless ? code : amount + " " + code).strip();
        return !drug.isPrn() || AS_NEEDED.matcher(text).find() ? text : (text + " PRN").strip();
    }

    /**
     * Adds product, directions and reason of each medication, what contradicts itself in the order, and a version that changes
     * with any of them. The wording is the one of the medication history form, which also explains incomplete orders.
     */
    void review(List<Drug> found, List<Row> rows) {
        var units = CdsImportedDispenseUnitResolver.resolveWithHistory(found, drugs::findByDemographicId,
                preparations, configuration);
        var reasons = details.medicationReasons(found.stream().map(Drug::getId).toList());
        for (int i = 0; i < found.size(); i++) {
            var drug = found.get(i);
            var state = units.state(drug);
            var text = texts(drug, state);
            var reason = reasons.get(drug.getId());
            boolean unconfirmed = state == CdsImportedDispenseUnitResolver.State.UNCONFIRMED;
            var version = Digest.of(drug.getId(), drug.getRowVersion(), text.getWhat(), text.getHow(), reason, unconfirmed,
                    text.getRecordedMinimumOnly(), text.getRecordedMaximumOnly(), text.getConflictingWrittenQuantity(),
                    text.getConflictingChartQuantity(), text.getConflictingWrittenRepeats(), text.getRepeat());
            rows.get(i).text("product", text.getWhat()).text("directions", text.getHow()).text("reason", reason)
                    .put("unitUnconfirmed", unconfirmed).text("minimumOnly", text.getRecordedMinimumOnly()).text("maximumOnly", text.getRecordedMaximumOnly())
                    .text("writtenQuantity", text.getConflictingWrittenQuantity()).text("chartQuantity", text.getConflictingChartQuantity())
                    .text("writtenRepeats", text.getConflictingWrittenRepeats()).text("chartRepeats", text.getConflictingWrittenRepeats() == null ? null : text.getRepeat())
                    .text("version", version);
        }
    }

    private static ReviewedMedication texts(Drug drug, CdsImportedDispenseUnitResolver.State state) {
        var text = new ReviewedMedication();
        BeanUtils.copyProperties(drug, text);
        text.setId(drug.getId().toString());
        text.setPrn(Boolean.toString(drug.isPrn()));
        text.setRepeat(Objects.toString(drug.getRepeat(), null));
        text.setTakeMin(bound(drug.getTakeMin()));
        text.setTakeMax(bound(drug.getTakeMax()));
        text.useChartProduct(drug.getBrandName(), drug.getMedicationComponents());
        var imported = Row.blankToNull(drug.getCdsDoseText());
        var unit = RxUtil.recordedDoseUnit(drug.getUnit(), drug.getDrugForm(), drug.getDosage(), drug.getCdsDoseText());
        // The unit of a catalogue product is the strength, not what the patient takes, unless both are the same.
        if (!drug.isCustom() && imported == null && !same(drug.getUnit(), drug.getDrugForm())) unit = null;
        text.usePrescriptionDirections(drug.getBrandName(), drug.getSpecialInstruction(), imported == null ? unit : null, drug.isPrn(),
                RxUtil.recordedDispenseUnit(state.effectiveUnit(drug)));
        if (text.getHow().isBlank() && imported != null) text.useRecordedDoseText(drug.getCdsDoseText(), unit, drug.isPrn());
        return text;
    }

    /** 0 and -1 are stored when there is no amount. */
    private static String bound(float amount) {
        return amount == 0 || amount == -1 ? "" : DoseText.of(amount);
    }

    private static boolean same(String first, String second) {
        var one = Row.blankToNull(first);
        var other = Row.blankToNull(second);
        return one == null ? other == null : one.equalsIgnoreCase(other);
    }

    /** Version of a whole list. The order of the rows does not matter. */
    static String version(List<Map<String, Object>> rows) {
        return Digest.of(rows.stream().map(row -> row.get("version")).sorted(Comparator.comparing(Object::toString)).toArray());
    }
}
