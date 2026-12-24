/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.dto;

import java.util.List;

/**
 * One event DHDR returned: a drug dispense or a pharmacy service (DHDR04.01, DHDR06.01,
 * DHDR07.01). Every item is as the repository returned it; an item it did not return is
 * {@code null} or an empty list, never a guess.
 *
 * @param reference                    String the dispense's own id, or its entry address when it has none
 * @param pharmacyService              boolean whether the event is a pharmacy service
 * @param category                     String the dispense category code as returned, or {@code null}
 * @param status                       DispenseStatus what became of the dispense, or {@code null} when DHDR
 *                                     sent no status or one that says nothing
 * @param dispensed                    DhdrEventDate the dispensed date, or {@code null}
 * @param pickedUp                     DhdrEventDate the pickup date, or {@code null}
 * @param genericName                  String the generic name, or {@code null}
 * @param productName                  String the product's own name, usually its brand name, or {@code null}.
 *                                     It is never put in {@code genericName}, which groups and filters
 * @param ingredients                  List&lt;String&gt; the ingredients a compound lists, each with its strength
 * @param strength                     String the strength, or {@code null}
 * @param strengthIsProductDescription boolean whether {@code strength} holds the whole product
 *                                     description because neither strength nor form was returned
 * @param dosageForm                   String the dosage form, or {@code null}
 * @param dosages                      List&lt;DhdrDosage&gt; the dosage instructions
 * @param daysSupply                   DhdrAmount the days' supply, or {@code null}
 * @param quantity                     DhdrAmount the dispensed quantity, or {@code null}
 * @param refillsRemaining             String the refills remaining, or {@code null}
 * @param quantityRemaining            DhdrAmount the quantity remaining, or {@code null}
 * @param prescriber                   DhdrPrescriber the prescriber, or {@code null}
 * @param pharmacy                     DhdrPharmacy the pharmacy, or {@code null}
 * @param pharmacistName               String the dispensing pharmacist's name, or {@code null}
 * @param drugIdentifier               String the DIN or PIN, or {@code null}
 * @param drugIdentifierType           DrugIdentifierType which of the two it is, or {@code null}
 * @param reasonsForUse                List&lt;String&gt; the therapeutic reasons
 * @param rxNumbers                    List&lt;String&gt; the dispense's identifiers, the first being the Rx number
 * @param serviceType                  String the pharmacy service type code, or {@code null}
 * @param serviceDescription           String the pharmacy service description, or {@code null}
 * @param groupKey                     String events with the same key belong to one group (DHDR04.02, DHDR07.02)
 * @param patient                      DhdrPatientIdentity the Patient of the event's document, or {@code null}
 * @since 2026-12-08
 */
public record DhdrDispenseEvent(
        String reference,
        boolean pharmacyService,
        String category,
        DispenseStatus status,
        DhdrEventDate dispensed,
        DhdrEventDate pickedUp,
        String genericName,
        String productName,
        List<String> ingredients,
        String strength,
        boolean strengthIsProductDescription,
        String dosageForm,
        List<DhdrDosage> dosages,
        DhdrAmount daysSupply,
        DhdrAmount quantity,
        String refillsRemaining,
        DhdrAmount quantityRemaining,
        DhdrPrescriber prescriber,
        DhdrPharmacy pharmacy,
        String pharmacistName,
        String drugIdentifier,
        DrugIdentifierType drugIdentifierType,
        List<String> reasonsForUse,
        List<String> rxNumbers,
        String serviceType,
        String serviceDescription,
        String groupKey,
        DhdrPatientIdentity patient) {

    /** What became of a dispense, as DHDR reports it. */
    public enum DispenseStatus {
        /** It took place. */
        COMPLETED,
        /** The pharmacy reversed it, or its record was deleted: it does not say what the patient received. */
        REVERSED,
        /** Any other state DHDR reports, such as cancelled, declined, stopped or on hold. */
        NOT_COMPLETED
    }

    /** Which kind of product number {@code drugIdentifier} is. */
    public enum DrugIdentifierType {
        /** A Health Canada Drug Identification Number. */
        DIN,
        /** An Ontario provincial or local Product Identification Number. */
        PIN
    }

    /** Copies the lists so the value stays immutable. */
    public DhdrDispenseEvent {
        ingredients = ingredients == null ? List.of() : List.copyOf(ingredients);
        dosages = dosages == null ? List.of() : List.copyOf(dosages);
        reasonsForUse = reasonsForUse == null ? List.of() : List.copyOf(reasonsForUse);
        rxNumbers = rxNumbers == null ? List.of() : List.copyOf(rxNumbers);
    }

    /**
     * @return boolean whether DHDR says the dispense was reversed or not completed. Such an event is
     *         listed and marked, but never counted. An event without a status is not one of them:
     *         nothing says that it did not take place.
     */
    public boolean notCompleted() {
        return status == DispenseStatus.REVERSED || status == DispenseStatus.NOT_COMPLETED;
    }

    /**
     * @return long the ordering value of the dispensed date; an event without one sorts last
     *         among "most recent first"
     */
    public long dispensedSortKey() {
        return dispensed == null ? Long.MIN_VALUE : dispensed.sortKey();
    }

    /**
     * @return Builder a builder with every item absent
     */
    public static Builder builder() {
        return new Builder();
    }

    /** Collects the items of one event while its resources are read. */
    public static final class Builder {
        private String reference;
        private boolean pharmacyService;
        private String category;
        private DispenseStatus status;
        private DhdrEventDate dispensed;
        private DhdrEventDate pickedUp;
        private String genericName;
        private String productName;
        private List<String> ingredients = List.of();
        private String strength;
        private boolean strengthIsProductDescription;
        private String dosageForm;
        private List<DhdrDosage> dosages = List.of();
        private DhdrAmount daysSupply;
        private DhdrAmount quantity;
        private String refillsRemaining;
        private DhdrAmount quantityRemaining;
        private DhdrPrescriber prescriber;
        private DhdrPharmacy pharmacy;
        private String pharmacistName;
        private String drugIdentifier;
        private DrugIdentifierType drugIdentifierType;
        private List<String> reasonsForUse = List.of();
        private List<String> rxNumbers = List.of();
        private String serviceType;
        private String serviceDescription;
        private String groupKey;
        private DhdrPatientIdentity patient;

        private Builder() {
        }

        public Builder reference(String value) {
            this.reference = value;
            return this;
        }

        public Builder pharmacyService(boolean value) {
            this.pharmacyService = value;
            return this;
        }

        public Builder category(String value) {
            this.category = value;
            return this;
        }

        public Builder status(DispenseStatus value) {
            this.status = value;
            return this;
        }

        public Builder dispensed(DhdrEventDate value) {
            this.dispensed = value;
            return this;
        }

        public Builder pickedUp(DhdrEventDate value) {
            this.pickedUp = value;
            return this;
        }

        public Builder genericName(String value) {
            this.genericName = value;
            return this;
        }

        public Builder productName(String value) {
            this.productName = value;
            return this;
        }

        public Builder ingredients(List<String> value) {
            this.ingredients = value;
            return this;
        }

        public Builder strength(String value) {
            this.strength = value;
            return this;
        }

        public Builder strengthIsProductDescription(boolean value) {
            this.strengthIsProductDescription = value;
            return this;
        }

        public Builder dosageForm(String value) {
            this.dosageForm = value;
            return this;
        }

        public Builder dosages(List<DhdrDosage> value) {
            this.dosages = value;
            return this;
        }

        public Builder daysSupply(DhdrAmount value) {
            this.daysSupply = value;
            return this;
        }

        public Builder quantity(DhdrAmount value) {
            this.quantity = value;
            return this;
        }

        public Builder refillsRemaining(String value) {
            this.refillsRemaining = value;
            return this;
        }

        public Builder quantityRemaining(DhdrAmount value) {
            this.quantityRemaining = value;
            return this;
        }

        public Builder prescriber(DhdrPrescriber value) {
            this.prescriber = value;
            return this;
        }

        public Builder pharmacy(DhdrPharmacy value) {
            this.pharmacy = value;
            return this;
        }

        public Builder pharmacistName(String value) {
            this.pharmacistName = value;
            return this;
        }

        public Builder drugIdentifier(String value, DrugIdentifierType type) {
            this.drugIdentifier = value;
            this.drugIdentifierType = value == null ? null : type;
            return this;
        }

        public Builder reasonsForUse(List<String> value) {
            this.reasonsForUse = value;
            return this;
        }

        public Builder rxNumbers(List<String> value) {
            this.rxNumbers = value;
            return this;
        }

        public Builder serviceType(String value) {
            this.serviceType = value;
            return this;
        }

        public Builder serviceDescription(String value) {
            this.serviceDescription = value;
            return this;
        }

        public Builder groupKey(String value) {
            this.groupKey = value;
            return this;
        }

        public Builder patient(DhdrPatientIdentity value) {
            this.patient = value;
            return this;
        }

        /**
         * @return DhdrDispenseEvent the event
         */
        public DhdrDispenseEvent build() {
            return new DhdrDispenseEvent(reference, pharmacyService, category, status, dispensed, pickedUp,
                    genericName, productName, ingredients, strength, strengthIsProductDescription, dosageForm, dosages,
                    daysSupply, quantity, refillsRemaining, quantityRemaining, prescriber, pharmacy,
                    pharmacistName, drugIdentifier, drugIdentifierType, reasonsForUse, rxNumbers,
                    serviceType, serviceDescription, groupKey, patient);
        }
    }
}
