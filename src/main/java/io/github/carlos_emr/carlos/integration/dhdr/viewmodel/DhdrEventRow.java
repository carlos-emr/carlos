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
package io.github.carlos_emr.carlos.integration.dhdr.viewmodel;

/**
 * One dispensing event as the DHDR page shows it (DHDR04.01 a to p and DHDR06.01 b to h for a
 * drug; DHDR07.01 a to h for a pharmacy service). Every text field is already written as it is
 * shown and is empty, never {@code null}, when the event did not carry it; the page writes each
 * one as text.
 *
 * @param id                  String this row's identifier within the reply, for the page's own use
 * @param groupKey            String the key the summary views group by (DHDR04.02, DHDR07.02)
 * @param service             boolean whether this is a pharmacy service
 * @param category            String the category, shown only when it is not "drug" or "service"
 * @param status              String how the event is marked when DHDR does not say that it took place,
 *                            such as "Reversed (entered in error)"; empty for a completed one
 * @param notCompleted        boolean whether DHDR says the event was reversed or not completed: it is
 *                            shown struck out, is not counted and does not stand for its group
 * @param dispensedDate       String a: the dispensed date
 * @param dispensedDay        String the dispensed day, {@code yyyy-MM-dd}, for the date filter
 * @param dispensedSort       long the dispensed date for ordering; {@link Long#MIN_VALUE} when absent
 * @param pickupDate          String b: the pickup date
 * @param genericName         String c: the generic name
 * @param genericSort         String the name to sort and filter by: the generic name, else for a
 *                            service its description, in lower case
 * @param productName         String the product's own name, usually its brand name, shown beside the generic
 *                            name and in its place when DHDR sent none
 * @param ingredients         String the ingredients of a compound, each with its strength
 * @param strength            String d: the strength, or the product description when the event
 *                            carries only that
 * @param strengthIsProductDescription boolean whether {@code strength} is a product description
 * @param dosageForm          String e: the dosage form
 * @param dose                String f: the dose
 * @param frequency           String g: the frequency, worded
 * @param instructions        String the pharmacy's own wording of the instructions
 * @param route               String the route of administration
 * @param patientInstruction  String the instruction meant for the patient, when it says something else
 *                            than {@code instructions}
 * @param daysSupply          String h: the days' supply
 * @param quantity            String i: the quantity
 * @param refillsRemaining    String j: the refills remaining
 * @param quantityRemaining   String k: the quantity remaining
 * @param prescriberFirstName String l: the prescriber's first name
 * @param prescriberLastName  String m: the prescriber's last name
 * @param prescriber          String the prescriber as "Last, First", for filtering
 * @param prescriberPhone     String n: the prescriber's phone number
 * @param pharmacyName        String o: the pharmacy
 * @param pharmacyFax         String p: the pharmacy's fax number
 * @param drugIdentifier      String detail b: the DIN or PIN
 * @param drugIdentifierType  String "DIN" or "PIN", or empty
 * @param reasonsForUse       String detail c: the reasons for use
 * @param rxNumber            String detail d: the current prescription number
 * @param otherRxNumber       String a second identifier of the dispense, when one was sent
 * @param prescriberId        String detail e: the prescriber's licence number
 * @param regulatoryBody      String detail f: the body that issued it
 * @param pharmacist          String detail g: the dispensing pharmacist
 * @param pharmacyPhone       String detail h: the pharmacy's phone number
 * @param serviceType         String service c: the service type code
 * @param serviceDescription  String service d: the service description
 * @param patient             DhdrEventPatient what is wrong with the event's patient, or {@code null}
 *                            when DHDR sent it for the patient of the chart
 * @since 2026-12-08
 */
public record DhdrEventRow(
        String id,
        String groupKey,
        boolean service,
        String category,
        String status,
        boolean notCompleted,
        String dispensedDate,
        String dispensedDay,
        long dispensedSort,
        String pickupDate,
        String genericName,
        String genericSort,
        String productName,
        String ingredients,
        String strength,
        boolean strengthIsProductDescription,
        String dosageForm,
        String dose,
        String frequency,
        String instructions,
        String route,
        String patientInstruction,
        String daysSupply,
        String quantity,
        String refillsRemaining,
        String quantityRemaining,
        String prescriberFirstName,
        String prescriberLastName,
        String prescriber,
        String prescriberPhone,
        String pharmacyName,
        String pharmacyFax,
        String drugIdentifier,
        String drugIdentifierType,
        String reasonsForUse,
        String rxNumber,
        String otherRxNumber,
        String prescriberId,
        String regulatoryBody,
        String pharmacist,
        String pharmacyPhone,
        String serviceType,
        String serviceDescription,
        DhdrEventPatient patient) {
}
