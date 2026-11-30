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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import cds.MedicationsAndTreatmentsDocument.MedicationsAndTreatments;
import cdsDt.ResidualInformation;
import cdsDt.ResidualInformation.DataElement;
import com.google.common.base.Ascii;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeExtensionContract;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.util.StringUtils;
import java.math.BigDecimal;

/**
 * Schema-safe medication dose, quantity, and directions fallback writers for legacy OntarioMD CDS 4
 * demographic exports ({@link DemographicExportAction42Action}).
 *
 * <p>Enforces ISMP-safe plain decimal formatting (no trailing zeros, leading zero for fractions),
 * omits structured dosage when no verified administered dose unit is present or when the unit
 * exceeds {@code cdsd:text50} (50 characters), preserves unstated SQL {@code NULL} quantities
 * instead of fabricating {@code 0}, and reuses any existing {@code ResidualInfo} container so the
 * emitted XML conforms to {@code EMR_Data_Migration_Schema.xsd}.</p>
 *
 * @since 2026-11-28
 */
final class Cds4MedicationExportSupport {

    static final int MAX_DOSAGE_UNIT_LENGTH = 50;
    static final int MAX_PRESCRIPTION_INSTRUCTIONS_LENGTH = 32_768;

    private Cds4MedicationExportSupport() {}

    /**
     * Formats a stored dose float as an ISMP-safe plain decimal string without trailing zeros or
     * scientific notation, preserving a leading zero on fractional amounts.
     *
     * @param dose Float the stored dose value
     * @return String formatted plain decimal, {@code "0"} when {@code null}, or {@code Float.toString} when non-finite
     */
    static String plainDosage(Float dose) {
        if (dose == null) {
            return "0";
        }
        if (!Float.isFinite(dose)) {
            return dose.toString();
        }
        return new BigDecimal(Float.toString(dose)).stripTrailingZeros().toPlainString();
    }

    /**
     * Writes structured dosage and dosage unit of measure when a verified dose and unit are
     * available and fit the CDS 4 {@code cdsd:text50} unit limit.
     *
     * @param medication MedicationsAndTreatments target XML element
     * @param prescription RxPrescriptionData.Prescription source prescription
     */
    static void writeMedicationDose(
            MedicationsAndTreatments medication, RxPrescriptionData.Prescription prescription) {
        String explicit = prescription.getCdsDoseText();
        String recordedUnit = RxUtil.recordedDoseUnit(
                prescription.getUnit(), prescription.getDrugForm(), prescription.getDosage(), explicit);
        String unit = CdsNativeExtensionContract.ArchiveRegimen.standardElement(recordedUnit, MAX_DOSAGE_UNIT_LENGTH);
        if (StringUtils.filled(recordedUnit) && !java.util.Objects.equals(recordedUnit, unit)) {
            addResidualText(medication, "Recorded dose unit", recordedUnit);
        }
        if (StringUtils.filled(explicit)) {
            String standard = CdsNativeExtensionContract.ArchiveRegimen.standardElement(explicit, 120);
            if (!java.util.Objects.equals(explicit, standard)) addResidualText(medication, "Recorded administered dose", explicit);
            if (standard == null) return;
            medication.setDosage(standard);
        } else {
            float min = prescription.getTakeMin();
            float max = prescription.getTakeMax();
            if (!Float.isFinite(min) || !Float.isFinite(max)) {
                return;
            }
            boolean minimumOnly = RxUtil.isOnlyRecordedDoseBound(min, max);
            if (minimumOnly || RxUtil.isOnlyRecordedDoseBound(max, min)) {
                String label = minimumOnly ? "Recorded minimum dose only" : "Recorded maximum dose only";
                String amount = plainDosage(minimumOnly ? min : max);
                addResidualText(medication, label, RxUtil.recordedDoseText(amount, recordedUnit));
                return;
            }
            if (unit == null || min <= 0 || max < min) {
                return;
            }
            medication.setDosage(
                    min == max ? plainDosage(min) : plainDosage(min) + "-" + plainDosage(max));
        }
        if (unit != null) {
            medication.setDosageUnitOfMeasure(unit);
        }
    }

    /**
     * Writes structured medication dosage and appends a human-readable summary entry when a dosage
     * element was emitted.
     *
     * @param medication MedicationsAndTreatments target XML element
     * @param prescription RxPrescriptionData.Prescription source prescription
     * @param summary String running export summary text
     * @return String updated summary text
     */
    static String writeMedicationDose(
            MedicationsAndTreatments medication,
            RxPrescriptionData.Prescription prescription,
            String summary) {
        writeMedicationDose(medication, prescription);
        if (medication.isSetDosage()) {
            return addSummary(
                    summary,
                    "Dosage",
                    medication.getDosage() + " " + StringUtils.noNull(medication.getDosageUnitOfMeasure()));
        }
        return summary;
    }

    /**
     * Preserves recorded prescription directions in {@code PrescriptionInstructions} or a single
     * {@code ResidualInfo} container when {@code recorded} is non-blank and not already identical to
     * {@code PrescriptionInstructions}.
     *
     * @param medication MedicationsAndTreatments target XML element
     * @param recorded String recorded prescription directions ({@code drugs.special})
     */
    static void writeRecordedDirectionsFallback(MedicationsAndTreatments medication, String recorded) {
        if (!StringUtils.filled(recorded)) {
            return;
        }
        String published = CdsNativeExtensionContract.ArchiveRegimen.standardElement(recorded, MAX_PRESCRIPTION_INSTRUCTIONS_LENGTH);
        if (!medication.isSetPrescriptionInstructions() && published != null) medication.setPrescriptionInstructions(published);
        if (!recorded.equals(medication.getPrescriptionInstructions())) {
            addResidualText(medication, "Recorded prescription directions", recorded);
        }
    }

    /**
     * Writes {@code Quantity} only when a non-blank quantity was actually recorded on the
     * prescription, omitting SQL {@code NULL} quantities instead of fabricating {@code 0}.
     *
     * @param medication MedicationsAndTreatments target XML element
     * @param prescription RxPrescriptionData.Prescription source prescription
     * @param summary String running export summary text
     * @return String updated summary text
     */
    static String writeQuantity(
            MedicationsAndTreatments medication,
            RxPrescriptionData.Prescription prescription,
            String summary) {
        String unit = RxUtil.recordedDispenseUnit(prescription.getRecordedUnitName());
        String quantity = RxUtil.recordedDispenseText(prescription.getRecordedQuantity(), unit);
        if (StringUtils.filled(quantity)) {
            if (quantity.codePointCount(0, quantity.length()) <= 1024 && xmlTextIsVerbatim(quantity)) {
                medication.setQuantity(quantity);
            } else {
                addResidualText(medication, "Recorded dispense quantity", quantity);
            }
            return addSummary(summary, "Quantity", quantity);
        }
        return summary;
    }

    /** Binds the roles of the two authored texts and the original dispensing fields to this medication. */
    static void writeArchiveRegimen(MedicationsAndTreatments medication, RxPrescriptionData.Prescription prescription) {
        String recordedUnit = prescription.getRecordedUnitName();
        String unit = RxUtil.recordedDispenseUnit(recordedUnit);
        String unconfirmed = prescription.getUnconfirmedDispenseUnit();
        boolean incomplete = Boolean.TRUE.equals(prescription.getCdsProjectionIncomplete()) || unconfirmed != null || statusRequiresReview(prescription);
        String dosage = prescription.getDosage();
        String published = medication.isSetStrength()
                ? medication.getStrength().getAmount() + " " + medication.getStrength().getUnitOfMeasure() : null;
        String exactStrength = StringUtils.filled(dosage) && !dosage.equals(published) ? dosage : null;
        if (exactStrength != null && exactStrength.codePointCount(0, exactStrength.length()) > 32768) {
            incomplete = true;
            exactStrength = null;
        }
        if (prescription.getRecordedQuantity() == null && unit == null && !incomplete && exactStrength == null
                && prescription.getSpecial() == null && prescription.getSpecialInstruction() == null) return;
        var regimen = new CdsNativeExtensionContract.ArchiveRegimen(medication.getDrugName(), medication.getDrugIdentificationNumber(),
                prescription.getRecordedQuantity(), unit == null ? null : recordedUnit,
                prescription.getSpecial(), prescription.getSpecialInstruction(), unconfirmed, incomplete, exactStrength);
        addResidualText(medication, CdsNativeExtensionContract.MEDICATION_ARCHIVE_REGIMEN, regimen.encode());
    }

    /** Keeps separately authored pharmacy instructions identifiable alongside patient directions. */
    static void writePharmacyInstruction(MedicationsAndTreatments medication, String instruction) {
        if (StringUtils.filled(instruction)) addResidualText(medication, "Pharmacy instructions", instruction);
    }

    private static boolean xmlTextIsVerbatim(String text) {
        return text.equals(io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeExtensionContract.xmlElementText(text));
    }

    static void writeCustomDescription(MedicationsAndTreatments medication, String name, String instruction) {
        String safeName = CdsNativeExtensionContract.xmlElementText(name);
        if (!name.equals(safeName) || safeName.codePointCount(0, safeName.length()) > 120) {
            addResidualText(medication, "DrugName", name);
            safeName = safeName.substring(0, safeName.offsetByCodePoints(0, Math.min(120, safeName.codePointCount(0, safeName.length()))));
        }
        medication.setDrugName(safeName);
        String description = instruction == null || instruction.isEmpty() ? name : name + " " + instruction;
        String safe = CdsNativeExtensionContract.xmlElementText(description);
        if (!description.equals(safe) || safe.codePointCount(0, safe.length()) > 2000) {
            addResidualText(medication, "Drug Description", description);
            safe = safe.substring(0, safe.offsetByCodePoints(0, Math.min(2000, safe.codePointCount(0, safe.length()))));
        }
        medication.setDrugDescription(safe);
    }

    private static String standardStatus(String recorded) {
        if (recorded == null) return null;
        for (String status : CdsNativeExtensionContract.PRESCRIPTION_STATUSES) {
            if (Ascii.equalsIgnoreCase(status, recorded)) return status;
        }
        return recorded;
    }

    private static boolean statusRequiresReview(RxPrescriptionData.Prescription prescription) {
        String treatment = CdsNativeExtensionContract.treatmentType(prescription.getETreatmentType());
        String status = standardStatus(prescription.getRxStatus());
        return StringUtils.filled(treatment) && !CdsNativeExtensionContract.MEDICATION_TREATMENTS.contains(treatment)
                || StringUtils.filled(status) && !CdsNativeExtensionContract.PRESCRIPTION_STATUSES.contains(status)
                || CdsNativeExtensionContract.conflictingMedicationStatus(status, prescription.getPastMed());
    }

    static String writeTreatmentAndStatus(MedicationsAndTreatments medication, RxPrescriptionData.Prescription prescription, String summary) {
        String treatment = CdsNativeExtensionContract.treatmentType(prescription.getETreatmentType());
        if (StringUtils.filled(treatment)) {
            if (CdsNativeExtensionContract.MEDICATION_TREATMENTS.contains(treatment)) medication.setTreatmentType(treatment);
            else addResidualText(medication, "Recorded treatment type", treatment);
            summary = addSummary(summary, "Treatment Type", treatment);
        }
        String status = standardStatus(prescription.getRxStatus());
        Boolean past = prescription.getPastMed();
        if (!java.util.Objects.equals(status, prescription.getRxStatus())) addResidualText(medication, "Recorded prescription status spelling", prescription.getRxStatus());
        if (CdsNativeExtensionContract.conflictingMedicationStatus(status, past)) {
            addResidualText(medication, "Recorded past medication flag", past.toString());
            addResidualText(medication, "Conflicting recorded prescription status", status);
        } else {
            if (past != null) medication.addNewPastMedications().setBoolean(past);
            if (CdsNativeExtensionContract.PRESCRIPTION_STATUSES.contains(status == null ? "" : status)) {
                medication.setPrescriptionStatus(status);
            } else if (StringUtils.filled(status)) {
                addResidualText(medication, "Recorded prescription status", status);
            }
        }
        if (prescription.isArchived()) {
            ResidualInformation residual = medication.isSetResidualInfo() ? medication.getResidualInfo() : medication.addNewResidualInfo();
            DataElement archived = residual.addNewDataElement();
            archived.setName(CdsNativeExtensionContract.MEDICATION_ARCHIVED);
            archived.setDataType("boolean");
            archived.setContent("true");
        }
        return StringUtils.filled(status) ? addSummary(summary, "Prescription Status", status) : summary;
    }

    static void addResidualText(MedicationsAndTreatments medication, String label, String text) {
        ResidualInformation residual = medication.isSetResidualInfo() ? medication.getResidualInfo() : medication.addNewResidualInfo();
        DataElement element = residual.addNewDataElement();
        element.setName(label);
        // xs:token collapses XML whitespace. Use an explicitly typed representation when a verbatim string would change.
        if (!text.equals(org.apache.commons.lang3.StringUtils.normalizeSpace(text))
                || !xmlTextIsVerbatim(text)) {
            element.setDataType("base64Binary");
            element.setContent(java.util.Base64.getEncoder().encodeToString(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } else {
            element.setDataType("string");
            element.setContent(text);
        }
    }

    private static String addSummary(String summary, String label, String item) {
        String base = StringUtils.noNull(summary);
        if (StringUtils.filled(base)) {
            base += ",";
        }
        return base + "[" + label + "]:" + item;
    }
}
