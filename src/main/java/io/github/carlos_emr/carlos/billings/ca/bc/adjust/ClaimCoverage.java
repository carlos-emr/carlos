/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Modifications by CARLOS Contributors, 2026: rewritten from BillingReProcessBillController.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.adjust;

import java.util.Objects;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanClaimFields;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.demographic.data.DemographicData;
import io.github.carlos_emr.carlos.entities.Billingmaster;

/**
 * Who pays for a claim, and the number that names the patient there.
 *
 * @param local        whether the BC health number of the chart names the patient
 * @param insurer      the insurer for Teleplan (P100); empty for a plain claim of BC
 * @param registration the registration number to store (P102)
 * @since 2003-03-14
 */
record ClaimCoverage(boolean local, String insurer, String registration) {

    private static final String INSTITUTION = "IN";

    /** @param chosen the insurer that the user chose, or the stored one */
    static ClaimCoverage of(Demographic patient, String chosen, Billingmaster claim) {
        String bcInsurer = TeleplanClaimFields.insurerForBcPatient(chosen);
        String cardType = bcInsurer.isEmpty()
                ? TeleplanClaimFields.billedCardType(patient.getHcType(), patient.getHin(), claim)
                : Objects.toString(patient.getHcType(), "");
        if (TeleplanClaimFields.namesOtherInsurer(cardType, CarlosProperties.getInstance().getProperty("billregion"))) {
            return new ClaimCoverage(false, cardType, otherInsurerRegistration(patient, cardType, claim));
        }
        // Teleplan zeroes P14 for IN and cannot derive P102 from the BC PHN as it does for PP and WC.
        // Only an existing institutional registration can be carried forward.
        String registration = INSTITUTION.equals(bcInsurer) && bcInsurer.equals(claim.getOinInsurerCode())
                ? claim.getOinRegistrationNo() : "";
        return new ClaimCoverage(true, bcInsurer, registration);
    }

    /** Keep the number the claim was billed with when the chart names the same insurer but has lost the number. */
    private static String otherInsurerRegistration(Demographic patient, String cardType, Billingmaster claim) {
        if (TeleplanClaimFields.holdsNumber(patient.getHin())) {
            return patient.getHin().trim() + Objects.toString(patient.getVer(), "").trim();
        }
        return cardType.equals(claim.getOinInsurerCode()) ? claim.getOinRegistrationNo() : "";
    }

    boolean isInstitutional() {
        return INSTITUTION.equals(insurer);
    }

    boolean namesPatient() {
        return (local && !isInstitutional()) || TeleplanClaimFields.holdsNumber(registration);
    }

    /** Copies the chart into the claim. */
    void enter(Demographic patient, Billingmaster claim) {
        String birthday = DemographicData.getDob(patient);
        claim.setBirthDate(birthday);
        if (!namesPatient()) {
            // This claim is not sent. Its own insurer and number say more than the chart does.
            return;
        }
        if (local) {
            claim.setPhn(Objects.toString(patient.getHin(), "").trim());
            claim.setNameVerify(patient.getFirstName(), patient.getLastName());
        } else {
            claim.setPhn("0000000000");
            claim.setNameVerify("0000");
        }
        claim.setOinRegistrationNo(registration);
        claim.setOinInsurerCode(insurer);
        claim.setOinBirthdate(unlessLocal(birthday));
        claim.setOinFirstName(unlessLocal(patient.getFirstName()));
        claim.setOinSecondName("");
        claim.setOinSurname(unlessLocal(patient.getLastName()));
        claim.setOinSexCode(unlessLocal(patient.getSex()));
        claim.setOinAddress(unlessLocal(patient.getAddress()));
        claim.setOinAddress2(unlessLocal(patient.getCity()));
        claim.setOinAddress3("");
        claim.setOinAddress4("");
        claim.setOinPostalcode(unlessLocal(patient.getPostal()));
    }

    private String unlessLocal(String value) {
        return local ? "" : value;
    }
}
