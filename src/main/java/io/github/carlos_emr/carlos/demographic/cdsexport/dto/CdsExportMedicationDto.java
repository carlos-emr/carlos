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
package io.github.carlos_emr.carlos.demographic.cdsexport.dto;

import java.util.Map;
import java.util.Objects;

/** Exact standard medication values. Native display strings are never split into clinical components. */
public record CdsExportMedicationDto(
        CdsExportDateDto written,
        CdsExportDateDto start,
        String strengthAmount,
        String strengthUnit,
        CdsExportPublicProviderDto prescriber,
        Map<Field, String> fields) {
    /** The native ingredient list belongs to these standard product elements, including each absent field. */
    public String ingredientFingerprint(String ingredients) {
        return io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeExtensionContract.ingredientFingerprint(
                fields.get(Field.DrugName), fields.get(Field.DrugIdentificationNumber), fields.get(Field.DrugDescription),
                strengthAmount, strengthUnit, ingredients);
    }

    public enum Field {
        DrugIdentificationNumber(20),
        DrugName(120),
        NumberOfRefills(100),
        Dosage(120),
        DosageUnitOfMeasure(50),
        Form(120),
        Route(120),
        Frequency(120),
        Duration(1000, 1024),
        RefillDuration(1000, 1024),
        Quantity(io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeExtensionContract.MEDICATION_QUANTITY_MAXIMUM, 1024),
        RefillQuantity(1000, 1024),
        LongTermMedication(1),
        PastMedications(1),
        Notes(32000, 32768),
        PrescriptionInstructions(32000, 32768),
        PatientCompliance(1),
        TreatmentType(50),
        PrescriptionStatus(10),
        NonAuthoritativeIndicator(1),
        PrescriptionIdentifier(50),
        PriorPrescriptionReferenceIdentifier(20),
        DispenseInterval(10),
        DrugDescription(2000),
        SubstitutionNotAllowed(1),
        ProblemCode(10),
        ProtocolIdentifier(20);
        private final int maximum;
        private final int schemaMaximum;

        Field(int maximum) {
            this(maximum, maximum);
        }

        Field(int maximum, int schemaMaximum) {
            this.maximum = maximum;
            this.schemaMaximum = schemaMaximum;
        }

        /**
         * The most characters CARLOS writes in the element: the data dictionary's length (1,000
         * or 32,000 for the 1K and 32K fields), which the native mappers keep.
         */
        public int maximum() {
            return maximum;
        }

        /**
         * The schema's maxLength (1,024 or 32,768 for the 1K and 32K fields), which an imported
         * element retained unchanged may use: it is exported exactly as it was imported.
         */
        public int schemaMaximum() {
            return schemaMaximum;
        }

        public boolean indicator() {
            return this == LongTermMedication
                    || this == PastMedications
                    || this == PatientCompliance;
        }

        public boolean directIndicator() {
            return this == NonAuthoritativeIndicator || this == SubstitutionNotAllowed;
        }
    }

    public CdsExportMedicationDto {
        Objects.requireNonNull(written);
        Objects.requireNonNull(start);
        fields = Map.copyOf(fields);
        if ((strengthAmount == null) != (strengthUnit == null)
                || fields.get(Field.DrugName) == null
                        && fields.get(Field.DrugIdentificationNumber) == null) {
            throw new IllegalArgumentException("CDS_EXPORT_MEDICATION_VALUES_REQUIRES_REVIEW");
        }
    }

    @Override
    public String toString() {
        return "CdsExportMedicationDto[protected]";
    }
}
