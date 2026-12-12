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
package io.github.carlos_emr.carlos.demographic.cdsimport.service;

import com.google.common.base.Ascii;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsAllergyDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsClinicalDiagnosticDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsImmunizationDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsMedicationDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsMedicationDto.Currentness;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsRecordDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsTemporalDto;
import io.github.carlos_emr.carlos.commn.model.CdsClinicalException;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeExtensionContract;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsTemporal;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsMedicationDose;
import java.io.IOException;
import io.github.carlos_emr.carlos.demographic.cdsimport.command.CdsImportCommand;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsInputException;
import io.github.carlos_emr.carlos.utility.DoseText;
import io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/** Pure clinical interpretation of one bounded source occurrence; never performs a database write. */
@Service
public class CdsClinicalNormalizationService {
    private static final Pattern MEDICATION_DURATION = Pattern.compile(
            "([0-9]+)\\s*(D|DAYS?|W|WEEKS?|M|MONTHS?|Y|YEARS?)?", Pattern.CASE_INSENSITIVE);
    /** The native {@code drugs.unitName} capacity, and the exporter's DosageUnitOfMeasure bound. */
    private static final int QUANTITY_UNIT_CAPACITY = 50;
    private final CdsFieldParser fields;

    public CdsClinicalNormalizationService(CdsFieldParser fields) {
        this.fields = fields;
    }

    /** Exact native archive state from the shared versioned carrier; unknown vendor content stays opaque. */
    public boolean medicationArchived(CdsRecordDto record) throws IOException {
        requireSection(record, "MedicationsAndTreatments");
        return new CdsMedicationResidualReader(fields).read(record).archived();
    }

    public CdsMedicationDto medication(CdsRecordDto record) throws IOException {
        return medication(record, null);
    }

    public CdsMedicationDto medication(CdsRecordDto record, CdsImportCommand command)
            throws IOException {
        requireSection(record, "MedicationsAndTreatments");
        List<CdsClinicalDiagnosticDto> diagnostics = new ArrayList<>();
        String status = text(record, "PrescriptionStatus", 10);
        if (status != null && !CdsNativeExtensionContract.PRESCRIPTION_STATUSES.contains(status)) {
            throw new CdsClinicalException("CDS_RX_STATUS_UNRECOGNIZED", "PrescriptionStatus");
        }
        String treatment = text(record, "TreatmentType", 50);
        if (treatment != null && !CdsNativeExtensionContract.MEDICATION_TREATMENTS.contains(treatment)) {
            throw new CdsClinicalException("CDS_TREATMENT_TYPE_UNRECOGNIZED", "TreatmentType");
        }
        Boolean past = indicator(record, "PastMedications", false);
        Currentness currentness = currentness(status, past);
        if (currentness == Currentness.UNKNOWN) {
            diagnostics.add(
                    new CdsClinicalDiagnosticDto(
                            "CDS_RX_CURRENTNESS_UNKNOWN", "PrescriptionStatus"));
        }
        String durationText = text(record, "Duration", 1024);
        String duration = null, durationUnit = null;
        if (durationText != null) {
            var match = MEDICATION_DURATION.matcher(durationText.strip());
            if (!match.matches()) {
                throw new CdsClinicalException("CDS_NUMERIC_VALUE_REQUIRES_REVIEW", "Duration");
            }
            duration = match.group(1);
            durationUnit = match.group(2) == null ? "D"
                    : Ascii.toUpperCase(match.group(2).substring(0, 1));
        }
        // #6198: a CARLOS sender's complete native row restores the quantity unit and the
        // as-needed flag, which CDS has no element for, only when the standard elements the
        // exporter wrote from the same row agree with it.
        var nativeState = new CdsMedicationResidualReader(fields).read(record);
        var carried = nativeState.source();
        String standardQuantity;
        try {
            standardQuantity = text(record, "Quantity", 1024);
        } catch (CdsInputException invalid) {
            if (!"CDS_TARGET_TEXT_CAPACITY_EXCEEDED".equals(invalid.code())) throw invalid;
            throw new CdsInputException(invalid.code(), "MedicationsAndTreatments/Quantity", invalid.protectedDetail());
        }
        var dispensing = nativeState.dispensing();
        String sourceQuantityUnit = dispensing == null ? null : dispensing.quantityUnit(standardQuantity);
        String quantityUnit = RxUtil.hasUnitName(sourceQuantityUnit) ? sourceQuantityUnit : null;
        var archive = nativeState.archiveRegimen();
        String quantity;
        if (archive == null) {
            // Other receivers may write the dispensing unit directly in the standard Quantity.
            // Accept only an unambiguous amount followed by a recognized dispensing unit.
            var written = dispensing == null && standardQuantity != null ? WRITTEN_QUANTITY.matcher(standardQuantity) : null;
            if (written != null && written.matches() && io.github.carlos_emr.carlos.prescript.util.RxUtil.isDispenseUnit(written.group(2))) {
                quantity = written.group(1);
                quantityUnit = written.group(2);
                if (quantityUnit.codePointCount(0, quantityUnit.length()) > QUANTITY_UNIT_CAPACITY)
                    throw new CdsClinicalException("CDS_TARGET_TEXT_CAPACITY_EXCEEDED", "Quantity");
            } else if (dispensing != null && (quantityUnit != null || dispensing.quantity() != null
                    && (standardQuantity != null || !fitsStandardQuantity(dispensing.quantity(), null)))) {
                quantity = carriedQuantity(standardQuantity, dispensing.quantity(), sourceQuantityUnit);
            } else {
                quantity = numericText(standardQuantity, "Quantity", false);
            }
        } else {
            if (carried != null || dispensing != null && (!java.util.Objects.equals(dispensing.quantity(), archive.quantity())
                    || !java.util.Objects.equals(quantityUnit, archive.dispenseUnit())
                    || archive.unconfirmedDispenseUnit() != null && !blank(dispensing.unitName())
                            && !archive.unconfirmedDispenseUnit().equals(dispensing.unitName()))
                    || archive.unconfirmedDispenseUnit() != null && (archive.dispenseUnit() != null
                    || archive.unconfirmedDispenseUnit().isBlank()
                    || archive.unconfirmedDispenseUnit().codePointCount(0, archive.unconfirmedDispenseUnit().length()) > QUANTITY_UNIT_CAPACITY)
                    || archive.dispenseUnit() != null && archive.dispenseUnit().codePointCount(0, archive.dispenseUnit().length()) > QUANTITY_UNIT_CAPACITY
                    || archive.quantity() != null && archive.quantity().codePointCount(0, archive.quantity().length()) > 1024) {
                throw new CdsClinicalException("CDS_MEDICATION_NATIVE_STATE_REQUIRES_REVIEW", "ResidualInfo");
            }
            quantity = archive.quantity();
            quantityUnit = archive.dispenseUnit();
            String printed = io.github.carlos_emr.carlos.prescript.util.RxUtil.recordedDispenseText(quantity, quantityUnit);
            if (!CdsNativeExtensionContract.ArchiveRegimen.matchesElement(printed, standardQuantity, 1024)) {
                throw new CdsClinicalException("CDS_MEDICATION_NATIVE_FIELD_REQUIRES_REVIEW", "Quantity");
            }
        }
        String dose = text(record, "Dosage", 120);
        if (dose != null && CdsMedicationDose.parse(dose).isEmpty()) {
            diagnostics.add(new CdsClinicalDiagnosticDto("CDS_DOSE_PRESERVED_AS_TEXT", "Dosage"));
        }
        String name = text(record, "DrugName", 120);
        String din = text(record, "DrugIdentificationNumber", 20);
        if (archive == null && name != null && (name.endsWith(CdsMedicationResidualReader.HISTORICAL_NAME_SUFFIX)
                || nativeState.hasRecordedName() && name.codePointCount(0, name.length()) == 120)) {
            throw new CdsClinicalException("CDS_MEDICATION_NATIVE_FIELD_REQUIRES_REVIEW", "DrugName");
        }
        if ((name == null || name.isBlank()) && (din == null || din.isBlank())) {
            throw new CdsClinicalException("CDS_RX_IDENTITY_REQUIRES_REVIEW", "DrugName");
        }
        String first = text(record, "PrescribedBy/Name/FirstName", 50);
        String last = text(record, "PrescribedBy/Name/LastName", 50);
        String prescriber =
                first == null && last == null
                        ? null
                        : String.join(" ", first == null ? "" : first, last == null ? "" : last)
                                .strip();
        if (prescriber != null && prescriber.codePointCount(0, prescriber.length()) > 101) {
            throw new CdsClinicalException(
                    "CDS_TARGET_TEXT_CAPACITY_EXCEEDED", "PrescribedBy/Name");
        }
        String strengthAmount = null, strengthUnit = null;
        boolean strengthSourceOnly = false;
        try {
            strengthAmount = text(record, "Strength/Amount", 32768);
            strengthUnit = text(record, "Strength/UnitOfMeasure", 32768);
        } catch (CdsInputException exceedsNativeBudget) {
            if (!"CDS_TARGET_TEXT_CAPACITY_EXCEEDED".equals(exceedsNativeBudget.code()))
                throw exceedsNativeBudget;
            strengthSourceOnly = true;
            strengthAmount = null;
            strengthUnit = null;
            diagnostics.add(
                    new CdsClinicalDiagnosticDto(
                            "CDS_RX_STRENGTH_COMPLETE_VALUE_IN_SOURCE", "Strength"));
        }
        String doseUnit = text(record, "DosageUnitOfMeasure", 50);
        String form = text(record, "Form", 120),
                route = text(record, "Route", 120),
                frequency = text(record, "Frequency", 120);
        Integer repeats = integer(text(record, "NumberOfRefills", 100), "NumberOfRefills");
        Boolean asNeeded = dispensing == null ? null : carriedAsNeeded(dispensing);
        boolean conflictingPrn = Boolean.TRUE.equals(asNeeded)
                && !(frequency != null && Ascii.toUpperCase(frequency).contains("PRN")
                        || treatment != null && treatment.startsWith("PRN "));
        if (conflictingPrn) {
            if (dispensing == carried) {
                throw new CdsClinicalException("CDS_MEDICATION_NATIVE_FIELD_REQUIRES_REVIEW", "Frequency");
            }
            diagnostics.add(new CdsClinicalDiagnosticDto("CDS_MEDICATION_NATIVE_FIELD_REQUIRES_REVIEW", "Frequency"));
        }
        String description = text(record, "DrugDescription", 2000);
        // M6: the native strength column holds only the standard Strength. A description naming
        // other strengths (a combination product such as "875 mg / 125 mg", where Strength is
        // the first ingredient) means the native strength is incomplete, so the prescription is
        // not renewable until reconciled. The same strength restated per dosage unit ("500
        // mg/capsule") is not another strength (#6197).
        boolean otherStrengths = describesOtherStrengths(description, strengthAmount, strengthUnit);
        if (otherStrengths)
            diagnostics.add(
                    new CdsClinicalDiagnosticDto(
                            "CDS_RX_DESCRIPTION_NAMES_OTHER_STRENGTHS", "DrugDescription"));
        // A CARLOS sender writes Strength only from the drug database's first ingredient amount
        // (CdsExportNativeMedicationMapper.strengthElement). A prescription without one (a custom
        // drug, or a product whose first amount Strength cannot hold) carries its stored strength
        // text, which is also its DrugDescription; that text is restored to drugs.dosage once
        // DrugDescription proves it, so the receiving chart shows the strength the sender's did.
        String strengthText =
                strengthAmount == null && strengthUnit == null && !strengthSourceOnly
                        ? carriedStrength(record, nativeState.currentRow(), description, diagnostics)
                        : null;
        // A CARLOS sender writes a value holding a character XML 1.0 cannot carry with U+FFFD and
        // carries the stored row; the exact text is restored where the row proves the element.
        var shown = new LinkedHashMap<String, String>();
        shown.put("DrugName", name);
        shown.put("Dosage", dose);
        shown.put("DosageUnitOfMeasure", doseUnit);
        shown.put("Form", form);
        shown.put("Route", route);
        shown.put("Frequency", frequency);
        shown.put("Notes", text(record, "Notes", 32768));
        shown.put("PrescriptionInstructions", text(record, "PrescriptionInstructions", 32768));
        shown.put("DispenseInterval", text(record, "DispenseInterval", 10));
        shown.put("ProtocolIdentifier", text(record, "ProtocolIdentifier", 20));
        shown.put(
                "PriorPrescriptionReferenceIdentifier",
                text(record, "PriorPrescriptionReferenceIdentifier", 20));
        var exact =
                new CdsCarriedTextResolver(fields)
                        .medication(record, nativeState.currentRow(), shown, diagnostics::add);
        name = exact.get("DrugName");
        dose = exact.get("Dosage");
        doseUnit = exact.get("DosageUnitOfMeasure");
        if (!RxUtil.hasUnitName(doseUnit)) doseUnit = null;
        form = exact.get("Form");
        route = exact.get("Route");
        frequency = exact.get("Frequency");
        String notes = exact.get("Notes");
        String pharmacyInstructions = exact.get("PrescriptionInstructions");
        CdsMedicationDto.WrittenDirections writtenDirections = null;
        if (archive != null) {
            if (!archiveNameMatches(archive, name, shown.get("Notes")))
                throw new CdsClinicalException("CDS_MEDICATION_NATIVE_FIELD_REQUIRES_REVIEW", "DrugName");
            if (!archiveIdentityMatches(archive.din(), din, 20))
                throw new CdsClinicalException("CDS_MEDICATION_NATIVE_FIELD_REQUIRES_REVIEW", "DrugIdentificationNumber");
            if (!CdsNativeExtensionContract.ArchiveRegimen.matchesDirections(
                            archive.patientDirections(), shown.get("PrescriptionInstructions"))
                    && !(shown.get("PrescriptionInstructions") != null && CdsNativeExtensionContract.ArchiveRegimen.matchesDirections(
                            CdsNativeExtensionContract.ArchiveRegimen.combinedDirections(archive.patientDirections(), archive.pharmacyInstructions()),
                            shown.get("PrescriptionInstructions")))) {
                throw new CdsClinicalException("CDS_MEDICATION_NATIVE_FIELD_REQUIRES_REVIEW", "PrescriptionInstructions");
            }
            if (archive.recordedStrength() != null) {
                var projection = CdsNativeExtensionContract.ArchiveStrength.from(archive.recordedStrength(), form);
                if (strengthSourceOnly || !java.util.Objects.equals(strengthAmount, projection == null ? null : projection.amount())
                        || !java.util.Objects.equals(strengthUnit, projection == null ? null : projection.unit())) {
                    throw new CdsClinicalException("CDS_MEDICATION_NATIVE_FIELD_REQUIRES_REVIEW", "Strength");
                }
                strengthText = archive.recordedStrength();
            }
            if (CdsNativeExtensionContract.MEDICATION_LONG_NAME.equals(name)
                    && archive.name().codePointCount(0, archive.name().length()) > 120) {
                String heading = java.util.Objects.equals(notes, shown.get("Notes")) ? archiveNameHeading(archive.name())
                        : CdsNativeExtensionContract.MEDICATION_LONG_NAME_LABEL + archive.name();
                if (heading.equals(notes)) notes = null;
                else if (notes.startsWith(heading + "\n")) notes = notes.substring(heading.length() + 1);
                else throw new CdsClinicalException("CDS_MEDICATION_NATIVE_FIELD_REQUIRES_REVIEW", "Notes");
            }
            name = archive.name();
            din = archive.din();
            if (archive.frequency() != null) {
                var schedule = archive.frequency();
                if (schedule.recorded() != null && (!CdsNativeExtensionContract.storable(schedule.recorded())
                        || schedule.recorded().codePointCount(0, schedule.recorded().length()) > 120)
                        || !CdsNativeExtensionContract.ArchiveRegimen.matchesElement(schedule.standard(), frequency, 120))
                    throw new CdsClinicalException("CDS_MEDICATION_NATIVE_FIELD_REQUIRES_REVIEW", "Frequency");
                frequency = schedule.recorded();
                asNeeded = schedule.asNeeded();
            }
            pharmacyInstructions = archive.pharmacyInstructions();
            writtenDirections = new CdsMedicationDto.WrittenDirections(archive.patientDirections());
        }
        String ingredients = nativeState.medicationComponents();
        if (blank(ingredients)) ingredients = null;
        boolean unprovenIngredients = nativeState.invalidCurrentComponents() || ingredients != null && (strengthSourceOnly
                || !provenIngredients(record, nativeState, shown.get("DrugName"), din, description, strengthAmount, strengthUnit));
        if (archive != null && archive.medicationComponents() != null) {
            String archivedComponents = archive.medicationComponents();
            var details = MedicationDetails.read(null, null, null, archivedComponents);
            unprovenIngredients |= details.isComponentDataInvalid() || strengthSourceOnly
                    || archive.recordedStrength() == null && (strengthAmount != null || strengthUnit != null)
                            && !firstIngredientMatches(details, strengthAmount, strengthUnit)
                    || ingredients != null && !ingredients.equals(archivedComponents);
            ingredients = archivedComponents;
        }
        if (unprovenIngredients) {
            ingredients = null;
            diagnostics.add(new CdsClinicalDiagnosticDto("CDS_RX_COMPONENTS_REQUIRE_REVIEW", "ResidualInfo"));
        }
        boolean unknownUnitOrigin = archive != null && archive.unconfirmedDispenseUnit() != null;
        if (dispensing != null && quantityUnit == null && RxUtil.hasUnitName(dispensing.unitName())) {
            boolean matchesDoseUnit = dispensing.unitName().equals(dispensing.unit());
            unknownUnitOrigin |= dispensing.unconfirmedUnit() || (matchesDoseUnit ? dispensing.copied() == null : "1".equals(dispensing.copied()));
        }
        if (unknownUnitOrigin) diagnostics.add(new CdsClinicalDiagnosticDto(CdsMedicationDto.UNCONFIRMED_DISPENSE_UNIT, "Quantity"));
        boolean requiresReconciliation =
                conflictingPrn || unknownUnitOrigin || archive != null && archive.requiresReconciliation() || dispensing != null && dispensing.incomplete()
                        || archive != null && archive.recordedStrength() != null && strengthAmount == null
                        || unprovenIngredients || strengthSourceOnly
                        || otherStrengths
                        || blank(name)
                        || strengthText == null
                                && (blank(strengthAmount) || blank(strengthUnit))
                        || blank(dose)
                        || blank(doseUnit)
                        || blank(route)
                        || blank(frequency) && !Boolean.TRUE.equals(asNeeded)
                        || blank(quantity)
                        || repeats == null;
        if (requiresReconciliation)
            diagnostics.add(
                    new CdsClinicalDiagnosticDto(
                            "CDS_RX_RECONCILIATION_REQUIRED", "MedicationsAndTreatments"));
        return new CdsMedicationDto(
                name,
                din,
                description,
                strengthAmount,
                strengthUnit,
                dose,
                doseUnit,
                form,
                route,
                frequency,
                duration,
                durationUnit,
                integer(text(record, "RefillDuration", 1024), "RefillDuration"),
                quantity,
                integer(text(record, "RefillQuantity", 1024), "RefillQuantity"),
                repeats,
                indicator(record, "LongTermMedication", false),
                past,
                indicator(record, "PatientCompliance", false),
                directIndicator(
                        text(record, "SubstitutionNotAllowed", 1), "SubstitutionNotAllowed"),
                directIndicator(
                        text(record, "NonAuthoritativeIndicator", 1), "NonAuthoritativeIndicator"),
                treatment,
                status,
                currentness,
                prescriber,
                text(record, "PrescribedBy/OHIPPhysicianId", 20),
                first,
                last,
                notes,
                pharmacyInstructions,
                exact.get("DispenseInterval"),
                exact.get("ProtocolIdentifier"),
                exact.get("PriorPrescriptionReferenceIdentifier"),
                text(record, "PrescriptionIdentifier", 50),
                date(record, "PrescriptionWrittenDate", command),
                date(record, "StartDate", command),
                strengthSourceOnly,
                requiresReconciliation,
                diagnostics,
                quantityUnit,
                asNeeded,
                strengthText,
                ingredients,
                writtenDirections);
    }

    /** Attach ingredients to a native row only when the standard medication still identifies the carried product. */
    private boolean provenIngredients(CdsRecordDto record, CdsMedicationResidualReader.NativeState nativeState,
            String name, String din, String description, String amount, String unit) throws IOException {
        var ingredients = MedicationDetails.read(
                null, null, null, nativeState.medicationComponents());
        if (nativeState.currentRow() == null || ingredients.isComponentDataInvalid()) return false;
        CdsCarriedValuesReader.Values source;
        try {
            source = CdsCarriedValuesReader.read(() -> fields.openToken(record, nativeState.currentRow()),
                    java.util.Map.of("fields/customName", 2048, "fields/BN", 2048, "fields/regional_identifier", 100,
                            "fields/dosage", 2 * STRENGTH_TEXT_BUDGET, "reference/regional_identifier", 100,
                            "medicationProduct/fingerprint", 64), 0);
        } catch (IllegalArgumentException malformed) {
            return false;
        }
        var row = source.values();
        String fingerprint = row.get("medicationProduct/fingerprint");
        if (source.longer().contains("medicationProduct/fingerprint")) return false;
        if (fingerprint != null) return fingerprint.equals(CdsNativeExtensionContract.ingredientFingerprint(
                name, din, description, amount, unit, nativeState.medicationComponents()));
        boolean hasReference = row.get("reference/regional_identifier") != null
                || source.longer().contains("reference/regional_identifier");
        String carriedName = org.apache.commons.lang3.StringUtils.firstNonBlank(row.get("fields/customName"), row.get("fields/BN"));
        if (name == null && din == null
                || name != null && !java.util.Objects.equals(name, carriedName)
                    && !CdsNativeExtensionContract.isElementTextOf(name, carriedName)
                || din != null && !din.equals(row.get("fields/regional_identifier"))
                || din == null && hasReference) return false;
        String dosage = row.get("fields/dosage");
        if (description != null) {
            if (!CdsNativeExtensionContract.isElementTextOf(description, dosage)) return false;
        } else if (dosage != null && !dosage.isEmpty() && dosage.codePointCount(0, dosage.length()) <= DRUG_DESCRIPTION_LENGTH) {
            return false;
        }
        if (amount == null && unit == null) return !hasReference;
        return firstIngredientMatches(ingredients, amount, unit);
    }

    private static boolean firstIngredientMatches(
            MedicationDetails ingredients, String amount, String unit) {
        if (ingredients.getComponents() == null || ingredients.getComponents().isEmpty()) return false;
        var first = ingredients.getComponents().getFirst();
        return amount != null && unit != null
                && CdsNativeExtensionContract.isElementTextOf(DoseText.ofNumericText(amount),
                        DoseText.ofNumericText(first.getStrength()))
                && CdsNativeExtensionContract.isElementTextOf(unit, first.getUnit());
    }

    /**
     * The most characters a restored strength text may have: the importer's budget for one
     * strength value, the one it reads Strength/Amount and Strength/UnitOfMeasure with.
     */
    private static final int STRENGTH_TEXT_BUDGET = 32768;

    /**
     * The stored strength text ({@code drugs.dosage}) of a CARLOS sender's carried current row,
     * when the record proves it: DrugDescription is that text by the exporter's element rule
     * ({@code CdsNativeExtensionContract.isElementTextOf}), or DrugDescription is absent because
     * the text is longer than its 2,000 characters. A carrier holding no strength text restores
     * nothing; one holding another text, an unreadable carrier, or a text longer than the
     * importer's strength budget restores nothing and is reported
     * ({@code CDS_MEDICATION_EXACT_TEXT_NOT_APPLIED} on DrugDescription). Nothing is guessed.
     */
    private String carriedStrength(
            CdsRecordDto record,
            io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsFieldDto carrier,
            String description,
            List<CdsClinicalDiagnosticDto> diagnostics)
            throws IOException {
        if (carrier == null) return null;
        // UTF-16 units: a DrugDescription and its stored text have the same number of them.
        int units = description == null ? 2 * STRENGTH_TEXT_BUDGET : description.length();
        CdsCarriedValuesReader.Values read;
        try {
            read =
                    CdsCarriedValuesReader.read(
                            () -> fields.openToken(record, carrier),
                            java.util.Map.of("fields/dosage", units),
                            0);
        } catch (IllegalArgumentException malformed) {
            diagnostics.add(
                    new CdsClinicalDiagnosticDto(
                            CdsCarriedTextResolver.MEDICATION_NOT_APPLIED, "DrugDescription"));
            return null;
        }
        String stored = read.values().get("fields/dosage");
        boolean longer = read.longer().contains("fields/dosage");
        if (!longer && (stored == null || stored.isEmpty())) return null;
        boolean proven;
        if (stored == null) proven = false;
        else if (description != null)
            proven = CdsNativeExtensionContract.isElementTextOf(description, stored);
        else {
            // No DrugDescription: the exporter leaves it out only for a text longer than it.
            String element = CdsNativeExtensionContract.xmlElementText(stored);
            proven =
                    stored.codePointCount(0, stored.length()) <= STRENGTH_TEXT_BUDGET
                            && CdsNativeExtensionContract.storable(stored)
                            && element.codePointCount(0, element.length())
                                    > DRUG_DESCRIPTION_LENGTH;
        }
        if (proven) return stored;
        diagnostics.add(
                new CdsClinicalDiagnosticDto(
                        CdsCarriedTextResolver.MEDICATION_NOT_APPLIED, "DrugDescription"));
        return null;
    }

    /** DrugDescription's length as the CARLOS exporter keeps it. */
    private static final int DRUG_DESCRIPTION_LENGTH = 2000;

    private static final java.util.regex.Pattern WRITTEN_QUANTITY = writtenQuantityPattern();

    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "REDOS",
            justification = "Full match on a capacity-checked Quantity. Decimal digits, the optional decimal point and horizontal separator are disjoint and possessive.")
    private static java.util.regex.Pattern writtenQuantityPattern() {
        return java.util.regex.Pattern.compile("([0-9]++(?:\\.[0-9]++)?+)\\h++(\\S.*+)");
    }

    private static String archiveNameHeading(String name) {
        return CdsNativeExtensionContract.MEDICATION_LONG_NAME_LABEL
                + CdsNativeExtensionContract.xmlElementText(name).replace("\r\n", "\n").replace('\r', '\n');
    }

    private static boolean archiveNameMatches(CdsNativeExtensionContract.ArchiveRegimen archive, String published, String notes) {
        String name = archive.name();
        if (name == null) return published == null && !archive.longBrandName();
        int length = name.codePointCount(0, name.length());
        if (!CdsNativeExtensionContract.storable(name) || name.indexOf('\0') >= 0
                || length > (archive.longBrandName() ? 255 : 120)
                || name.endsWith(CdsMedicationResidualReader.HISTORICAL_NAME_SUFFIX)) return false;
        if (length > 120 && CdsNativeExtensionContract.MEDICATION_LONG_NAME.equals(published)) {
            String heading = archiveNameHeading(name);
            return heading.equals(notes) || notes != null && notes.startsWith(heading + "\n");
        }
        String projection = CdsNativeExtensionContract.ArchiveRegimen.displayedName(name, 120);
        if (CdsNativeExtensionContract.ArchiveRegimen.matchesElement(projection, published, 120)) return true;
        return archive.longBrandName() && CdsMedicationResidualReader.matchesHistoricalBrandName(name, published);
    }

    private static boolean archiveIdentityMatches(String recorded, String published, int capacity) {
        return recorded == null ? published == null
                : recorded.codePointCount(0, recorded.length()) <= capacity
                        && CdsNativeExtensionContract.storable(recorded)
                        && CdsNativeExtensionContract.ArchiveRegimen.matchesElement(recorded, published, capacity)
                        && (published != null || recorded.isBlank());
    }

    private static boolean fitsStandardQuantity(String amount, String unit) {
        if (!isUnsignedNumber(amount, false)) return false;
        String shown = unit == null ? amount : amount + " " + unit.strip();
        return shown.codePointCount(0, shown.length()) <= CdsNativeExtensionContract.MEDICATION_QUANTITY_MAXIMUM;
    }

    /** A missing element can carry a stored amount only when the sender could not project it. */
    private static String carriedQuantity(String standard, String amount, String unit) {
        if (unit != null && (unit.codePointCount(0, unit.length()) > QUANTITY_UNIT_CAPACITY
                        || !CdsNativeExtensionContract.storable(unit))
                || amount != null && (amount.codePointCount(0, amount.length()) > 1024 || !CdsNativeExtensionContract.storable(amount)))
            throw new CdsClinicalException("CDS_MEDICATION_NATIVE_STATE_REQUIRES_REVIEW", "ResidualInfo");
        if (standard == null && (amount == null || amount.isEmpty())) return null;
        if (amount != null) {
            if (standard == null && !fitsStandardQuantity(amount, unit)) return amount;
            String shown = unit == null ? amount : amount + " " + unit.strip();
            if (isUnsignedNumber(amount, false) && CdsNativeExtensionContract.isElementTextOf(standard, shown)) return amount;
        }
        throw new CdsClinicalException("CDS_MEDICATION_NATIVE_FIELD_REQUIRES_REVIEW", "Quantity");
    }

    /**
     * The exact native as-needed flag. The CARLOS exporter always shows a set flag in the
     * standard elements (a PRN Frequency such as "PRN" or "BID PRN", or a PRN TreatmentType), so a
     * set flag beside elements that name no PRN is contradictory and requires review. An unset
     * flag beside a PRN frequency is an ordinary saved prescription (the box left unticked) and
     * is restored as recorded. A captured SQL NULL restores nothing.
     */
    private static Boolean carriedAsNeeded(CdsMedicationResidualReader.SourceContext carried) {
        if (carried.prn() == null) return null;
        return switch (carried.prn()) {
                    case "1" -> true;
                    case "0" -> false;
                    default ->
                            throw new CdsClinicalException(
                                    "CDS_MEDICATION_NATIVE_STATE_REQUIRES_REVIEW", "ResidualInfo");
                };
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    public CdsAllergyDto allergy(CdsRecordDto record) throws IOException {
        return allergy(record, null);
    }

    public CdsAllergyDto allergy(CdsRecordDto record, CdsImportCommand command) throws IOException {
        requireSection(record, "AllergiesAndAdverseReactions");
        String property =
                vocabulary(
                        text(record, "PropertyOfOffendingAgent", 2),
                        Set.of("DR", "ND", "UK"),
                        "PropertyOfOffendingAgent");
        String reactionType =
                vocabulary(text(record, "ReactionType", 2), Set.of("AL", "AR"), "ReactionType");
        String severity =
                vocabulary(text(record, "Severity", 2), Set.of("NO", "MI", "MO", "LT"), "Severity");
        String description = text(record, "OffendingAgentDescription", 120);
        String code = text(record, "Code/CodeValue", 20);
        String codeSystem = text(record, "Code/CodeType", 3);
        var nativeState = new CdsAllergyResidualReader(fields).read(record);
        if (nativeState.atc() != null) {
            // One native coding slot cannot represent two independent coding authorities.
            if (code != null || codeSystem != null)
                throw new CdsClinicalException("CDS_ALLERGY_CODE_CONFLICT_REQUIRES_REVIEW", "Code");
            code = nativeState.atc();
            codeSystem = "ATC";
        }
        if ((description == null || description.isBlank()) && (code == null || code.isBlank())) {
            throw new CdsClinicalException(
                    "CDS_ALLERGY_AGENT_REQUIRES_REVIEW", "OffendingAgentDescription");
        }
        // The CARLOS severity carrier exists only because the standard Severity has no value
        // for it; a record asserting both is contradictory, never resolved by precedence.
        if (nativeState.nativeSeverity() != null && severity != null)
            throw new CdsClinicalException("CDS_ALLERGY_NATIVE_FIELD_REQUIRES_REVIEW", "Severity");
        // A reaction longer than the standard element travels only in CARLOS.Allergy.Reaction.v1
        // (its Notes repeat it for other receivers); the carrier restores it exactly, and a record
        // asserting both a standard Reaction and the carrier is contradictory.
        String reaction = text(record, "Reaction", 120);
        // A CARLOS sender writes a value holding a character XML 1.0 cannot carry with U+FFFD and
        // carries the stored row; the exact text is restored where the row proves the element.
        var restoreWarnings = new ArrayList<CdsClinicalDiagnosticDto>();
        var shown = new LinkedHashMap<String, String>();
        shown.put("OffendingAgentDescription", description);
        shown.put("Reaction", reaction);
        var exact =
                new CdsCarriedTextResolver(fields)
                        .allergy(record, nativeState.sourceRow(), shown, restoreWarnings::add);
        description = exact.get("OffendingAgentDescription");
        reaction = exact.get("Reaction");
        if (nativeState.reaction() != null) {
            if (reaction != null)
                throw new CdsClinicalException(
                        "CDS_ALLERGY_NATIVE_FIELD_REQUIRES_REVIEW", "Reaction");
            reaction = nativeState.reaction();
        }
        return new CdsAllergyDto(
                description,
                property,
                code,
                codeSystem,
                reactionType,
                reaction,
                severity,
                text(record, "LifeStage", 1),
                text(record, "Notes", 32768),
                date(record, "StartDate", command),
                date(record, "RecordedDate", command),
                nativeState.archived(),
                nativeState.ageOfOnset(),
                nativeState.onsetOfReaction(),
                nativeState.atc() != null,
                // Default (decision 9): a source archive marker is not restored natively.
                nativeState.archived(),
                nativeState.nativeSeverity(),
                restoreWarnings);
    }

    public CdsImmunizationDto immunization(CdsRecordDto record) throws IOException {
        return immunization(record, null);
    }

    public CdsImmunizationDto immunization(CdsRecordDto record, CdsImportCommand command)
            throws IOException {
        requireSection(record, "Immunizations");
        String name = text(record, "ImmunizationName", 120);
        if (name == null || name.isBlank()) {
            throw new CdsClinicalException("CDS_IMMUNIZATION_NAME_REQUIRED", "ImmunizationName");
        }
        String type = text(record, "ImmunizationType", 100),
                manufacturer = text(record, "Manufacturer", 120),
                lot = text(record, "LotNumber", 120),
                route = text(record, "Route", 120),
                site = text(record, "Site", 120),
                dose = text(record, "Dose", 120),
                code = text(record, "ImmunizationCode/value", 20),
                codeSystem = text(record, "ImmunizationCode/CodingSystem", 250);
        boolean refused = indicator(record, "RefusedFlag", true);
        String instructions = text(record, "Instructions", 250), notes = text(record, "Notes", 32768);
        CdsTemporalDto date = date(record, "Date", command);
        // #6198: a CARLOS sender's complete native row restores the free-text administering
        // provider and the reminder date, which CDS has no Immunizations element for.
        var carried = new CdsImmunizationResidualReader(fields).read(record);
        // A value holding a character XML 1.0 cannot carry is written with U+FFFD; the exact text
        // is restored where the sender's stored row proves the element.
        var restoreWarnings = new ArrayList<CdsClinicalDiagnosticDto>();
        var shown = new LinkedHashMap<String, String>();
        shown.put("ImmunizationName", name);
        shown.put("Manufacturer", manufacturer);
        shown.put("LotNumber", lot);
        shown.put("Route", route);
        shown.put("Site", site);
        shown.put("Dose", dose);
        shown.put("Instructions", instructions);
        shown.put("Notes", notes);
        var exact =
                new CdsCarriedTextResolver(fields)
                        .immunization(
                                record,
                                new CdsImmunizationResidualReader(fields).sourceRow(record),
                                shown,
                                restoreWarnings::add);
        name = exact.get("ImmunizationName");
        manufacturer = exact.get("Manufacturer");
        lot = exact.get("LotNumber");
        route = exact.get("Route");
        site = exact.get("Site");
        dose = exact.get("Dose");
        instructions = exact.get("Instructions");
        notes = exact.get("Notes");
        String providerName = null, reminderDate = null, nativeType = null;
        if (carried != null) {
            // The carrier must describe this event: its native status is the RefusedFlag the
            // exporter wrote from it (given and completed externally N; refused and ineligible Y).
            boolean nativeRefused =
                    switch (carried.refused() == null ? "" : carried.refused()) {
                        case "0", "3" -> false;
                        case "1", "2" -> true;
                        default ->
                                throw new CdsClinicalException(
                                        "CDS_IMMUNIZATION_NATIVE_STATE_REQUIRES_REVIEW",
                                        "ResidualInfo");
                    };
            if (nativeRefused != refused)
                throw new CdsClinicalException(
                        "CDS_IMMUNIZATION_NATIVE_FIELD_REQUIRES_REVIEW", "RefusedFlag");
            // Only the form's "Other" provider (-1) is a free-text name; a CARLOS provider number
            // belongs to the sender and is never restored. Two recorded names are not resolved
            // by first/last precedence.
            if ("-1".equals(carried.providerNo()) && !carried.providerNames().isEmpty()) {
                if (carried.providerNames().size() != 1)
                    throw new CdsClinicalException(
                            "CDS_IMMUNIZATION_NATIVE_STATE_REQUIRES_REVIEW", "ResidualInfo");
                providerName = carried.providerNames().getFirst();
            }
            reminderDate = reminderDate(carried.nextDate(), command);
            // The sender's own prevention type, which ImmunizationType does not always name: an
            // untyped entry (a type outside CT-020, an Rh injection, a type the sender's
            // configuration does not define) would otherwise become the catch-all type. A type
            // longer than the receiving column is not restored; the configuration maps the
            // element as for any sender.
            String sent = carried.preventionType();
            if (sent != null
                    && !sent.isEmpty()
                    && sent.codePointCount(0, sent.length())
                            <= CdsImmunizationDto.NATIVE_TYPE_CAPACITY) nativeType = sent;
        }
        return new CdsImmunizationDto(
                name,
                type,
                manufacturer,
                lot,
                route,
                site,
                dose,
                code,
                codeSystem,
                refused,
                instructions,
                notes,
                date,
                providerName,
                reminderDate,
                restoreWarnings,
                nativeType);
    }

    /**
     * The native reminder date ({@code preventions.next_date}, captured as {@code yyyy-MM-dd}),
     * shifted by the authorized synthetic-copy days like every other clinical date so a shifted
     * chart never keeps a real reminder date. MySQL's zero date is how a legacy row records no
     * reminder (the prevention form shows it empty); any other value that is not a civil date in
     * years 1-9999, before or after the shift, requires review.
     */
    private static String reminderDate(String captured, CdsImportCommand command) {
        if (captured == null || captured.equals("0000-00-00")) return null;
        java.time.LocalDate date;
        try {
            date =
                    java.time.LocalDate.parse(
                            captured,
                            java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd")
                                    .withResolverStyle(java.time.format.ResolverStyle.STRICT));
            if (command != null && command.timeshiftDays() != 0)
                date = date.plusDays(command.timeshiftDays());
        } catch (java.time.DateTimeException malformed) {
            date = null;
        }
        if (date == null || date.getYear() < 1 || date.getYear() > 9999)
            throw new CdsClinicalException(
                    "CDS_IMMUNIZATION_NATIVE_STATE_REQUIRES_REVIEW", "ResidualInfo");
        return date.toString();
    }

    public CdsTemporalDto date(CdsRecordDto record, String field) throws IOException {
        return date(record, field, null);
    }

    /** Supports both the actual direct date/dateTime leaves and structured date-choice types. */
    public CdsTemporalDto date(CdsRecordDto record, String field, CdsImportCommand command)
            throws IOException {
        String direct = fields.firstToken(record, field, 128);
        String year = fields.firstToken(record, field + "/YearOnly", 64);
        String month = fields.firstToken(record, field + "/YearMonth", 64);
        String day = fields.firstToken(record, field + "/FullDate", 64);
        String time = fields.firstToken(record, field + "/FullDateTime", 128);
        if (direct != null) {
            if (year != null || month != null || day != null || time != null) {
                throw new CdsClinicalException("CDS_DATE_CHOICE_CONFLICT", field);
            }
            if (direct.contains("T")) time = direct;
            else day = direct;
        }
        CdsTemporalDto value = CdsTemporal.parse(year, month, day, time, field);
        return command == null ? value : CdsTemporal.shift(value, command.timeshiftDays(), field);
    }

    /** CT035 and PastMedications are independent; missing dates are deliberately irrelevant. */
    public static Currentness currentness(String status, Boolean past) {
        if (CdsNativeExtensionContract.conflictingMedicationStatus(status, past))
            throw new CdsClinicalException("CDS_MEDICATION_STATE_CONFLICT", "PastMedications");
        if ("Active".equals(status)) return Currentness.CURRENT;
        if ("Suspended".equals(status)) return Currentness.SUSPENDED;
        if ("New".equals(status)) return Currentness.NEW;
        if (Set.of("Aborted", "Completed", "Obsolete", "Nullified")
                .contains(status == null ? "" : status)) {
            return Currentness.HISTORICAL;
        }
        return Boolean.TRUE.equals(past) ? Currentness.HISTORICAL : Currentness.UNKNOWN;
    }

    public static Boolean directIndicator(String value, String field) {
        if (value == null) return null;
        return switch (value) {
            case "Y", "y" -> true;
            case "N", "n" -> false;
            default -> throw new CdsClinicalException("CDS_INDICATOR_INVALID", field);
        };
    }

    private Boolean indicator(CdsRecordDto record, String field, boolean required)
            throws IOException {
        String simple = fields.firstToken(record, field + "/ynIndicatorsimple", 1);
        String bool = fields.firstToken(record, field + "/boolean", 5);
        if (simple != null && bool != null)
            throw new CdsClinicalException("CDS_INDICATOR_CHOICE_CONFLICT", field);
        if (simple != null) return directIndicator(simple, field);
        if (bool != null) {
            return switch (bool) {
                case "true", "1" -> true;
                case "false", "0" -> false;
                default -> throw new CdsClinicalException("CDS_INDICATOR_INVALID", field);
            };
        }
        if (required) throw new CdsClinicalException("CDS_INDICATOR_REQUIRED", field);
        return null;
    }

    private String text(CdsRecordDto record, String field, int capacity) throws IOException {
        return fields.firstText(record, field, capacity);
    }

    private static String vocabulary(String value, Set<String> supported, String field) {
        if (value != null && !supported.contains(value))
            throw new CdsClinicalException("CDS_CODE_INVALID", field);
        return value;
    }

    // Possessive quantifiers throughout (#5706 ReDoS review): an amount is never followed by more
    // of itself and whitespace is never followed by whitespace, so giving characters back can
    // never produce a match; it only made a long run of digits or spaces cost its square.
    private static final String STRENGTH_AMOUNT = "[0-9]++(?:[.,][0-9]++)?+";
    private static final String STRENGTH_UNIT =
            "[A-Za-z%\u00b5\u03bc][A-Za-z0-9%\u00b5\u03bc]*";

    // "/5 mL", "/capsule" or " per hour". The amount owns the whitespace after it,
    // so no two whitespace runs are adjacent. Written as "(amount)?\\s*" after "\\s*", a run of n
    // spaces could be divided n ways before the unit failed, and a 32,768-character
    // Strength/UnitOfMeasure took seconds to refuse. Groups: per-quantity amount (optional),
    // per-quantity unit.
    private static final String STRENGTH_PER =
            "(?:(?:\\s*+/\\s*+|\\s++(?i:per)\\s++)(?:(" + STRENGTH_AMOUNT + ")\\s*+)?(" + STRENGTH_UNIT + "))?";

    // A strength is an amount and a unit, optionally per a quantity: a measured quantity
    // ("250 mg/5 mL", a concentration) or one dosage unit ("500 mg/capsule"). Groups: amount,
    // unit, per-quantity amount (optional), per-quantity unit.
    private static final Pattern STRENGTH_TOKEN = strengthToken();

    /** The standard Strength/UnitOfMeasure, which may itself be per a quantity ("mg/5 mL"). */
    private static final Pattern STRENGTH_UNIT_TEXT = strengthUnitText();

    // The lookbehind starts a token only at the first digit of a digit run. A later digit of the
    // same run could only repeat the attempt that just failed, which made find() quadratic in the
    // length of the run; the tokens found are the same.
    // FindSecBugs REDOS: linear by construction. Amounts and whitespace are possessive, the lookbehind stops a digit run being rescanned from each of its digits, and no two adjacent quantifiers can match the same character.
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "REDOS", justification = "linear by construction: amounts and whitespace are possessive, the lookbehind stops a digit run being rescanned from each of its digits, and no two adjacent quantifiers can match the same character")
    private static Pattern strengthToken() {
        return Pattern.compile(
                "(?<![0-9])(" + STRENGTH_AMOUNT + ")\\s*+(" + STRENGTH_UNIT + ")" + STRENGTH_PER);
    }

    // FindSecBugs REDOS: linear by construction. Matched whole from the start of the unit text; amounts and whitespace are possessive and no two adjacent quantifiers can match the same character.
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "REDOS", justification = "linear by construction: matched whole from the start of the unit text; amounts and whitespace are possessive and no two adjacent quantifiers can match the same character")
    private static Pattern strengthUnitText() {
        return Pattern.compile("(" + STRENGTH_UNIT + ")" + STRENGTH_PER);
    }

    /**
     * Words naming one dosage unit (#6197). "500 mg/capsule", "500mg / tab" or "500 mg/1 tablet"
     * restates the per-unit strength 500 mg and names no other strength. A measured quantity
     * ("/5 mL"), a rate ("/h"), another ingredient ("/125 mg") or more than one unit ("/2
     * tablets") is not a dosage unit, so such a description still names another strength.
     */
    private static final Set<String> DOSAGE_UNITS =
            Set.of(
                    "tablet", "tablets", "tab", "tabs", "capsule", "capsules", "cap", "caps",
                    "caplet", "caplets", "pill", "pills", "lozenge", "lozenges", "troche",
                    "troches", "suppository", "suppositories", "supp", "supps", "patch",
                    "patches", "dose", "doses", "puff", "puffs", "actuation", "actuations",
                    "spray", "sprays", "vial", "vials", "ampoule", "ampoules", "ampule",
                    "ampules", "amp", "amps", "sachet", "sachets", "packet", "packets");

    /**
     * True when the description names a strength other than the standard Strength (M6). A
     * combination ("875 mg / 125 mg") or a concentration ("250 mg/5 mL" beside Strength 250 mg,
     * whose native column would lose the volume) is another strength. The same amount and unit
     * restated per one dosage unit ("500 mg/capsule", "500 mg per tablet") is not.
     */
    static boolean describesOtherStrengths(String description, String amount, String unit) {
        if (description == null || blank(amount) || blank(unit)) return false;
        String standard = standardStrengthKey(amount.strip(), unit.strip());
        if (standard == null) return false;
        var matcher = STRENGTH_TOKEN.matcher(description);
        while (matcher.find()) {
            String token =
                    strengthKey(
                            matcher.group(1), matcher.group(2), matcher.group(3), matcher.group(4));
            if (token != null && !token.equals(standard)) return true;
        }
        return false;
    }

    // FindSecBugs MODIFICATION_AFTER_VALIDATION: The matcher parses the strength grammar, it is not a security check; the whitespace-stripped text only becomes a comparison key and reaches no sink.
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "MODIFICATION_AFTER_VALIDATION", justification = "the matcher parses the strength grammar, it is not a security check; the whitespace-stripped text only becomes a comparison key and reaches no sink")
    private static String standardStrengthKey(String amount, String unit) {
        var parsed = STRENGTH_UNIT_TEXT.matcher(unit);
        if (parsed.matches())
            return strengthKey(amount, parsed.group(1), parsed.group(2), parsed.group(3));
        // A unit outside the strength grammar ("MG (base)") is compared as exact text, so any
        // strength the description names reads as another one.
        String number = strengthAmount(amount);
        return number == null ? null : number + " " + Ascii.toLowerCase(unit.replaceAll("\\s+", ""));
    }

    private static String strengthKey(
            String amount, String unit, String perAmount, String perUnit) {
        String number = strengthAmount(amount);
        if (number == null) return null;
        String key = number + " " + Ascii.toLowerCase(unit);
        if (perUnit == null) return key;
        String per = Ascii.toLowerCase(perUnit);
        String count = perAmount == null ? null : strengthAmount(perAmount);
        if (perAmount != null && count == null) return null;
        if (DOSAGE_UNITS.contains(per) && (count == null || count.equals("1"))) return key;
        return key + "/" + (count == null ? "" : count) + per;
    }

    private static String strengthAmount(String amount) {
        try {
            return new BigDecimal(amount.replace(',', '.')).stripTrailingZeros().toPlainString();
        } catch (NumberFormatException notNumeric) {
            return null;
        }
    }

    /** CDS quantities use ASCII digits. A decimal quantity may have one point between digits. */
    private static boolean isUnsignedNumber(String value, boolean integral) {
        boolean pointAllowed = !integral;
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch >= '0' && ch <= '9') continue;
            if (!pointAllowed || ch != '.' || i == 0 || i + 1 == value.length()) return false;
            pointAllowed = false;
        }
        return !value.isEmpty();
    }

    private static String numericText(String value, String field, boolean integral) {
        if (value == null) return null;
        if (!isUnsignedNumber(value, integral)) {
            throw new CdsClinicalException("CDS_NUMERIC_VALUE_REQUIRES_REVIEW", field);
        }
        return value;
    }

    private static Integer integer(String value, String field) {
        if (value == null) return null;
        numericText(value, field, true);
        try {
            return new BigDecimal(value).intValueExact();
        } catch (ArithmeticException overflow) {
            throw new CdsClinicalException("CDS_TARGET_NUMBER_CAPACITY_EXCEEDED", field);
        }
    }

    private static void requireSection(CdsRecordDto record, String section) {
        if (!record.section().equals(section))
            throw new IllegalArgumentException("Wrong CDS clinical section");
    }
}
