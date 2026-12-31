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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;

/**
 * The form for one specialist of the consultation directory.
 *
 * @param institution null if the list has no option for the stored institution, which is kept then
 * @param department  null if the list has no option for the stored department, which is kept then
 */
public record ConsultationSpecialistForm(String firstName, String lastName, String proLetters, String address,
        String annotation, String phone, String fax, String privatePhoneNumber, String cellPhoneNumber,
        String pagerNumber, String salutation, String website, String email, String specType, String referralNo,
        Integer institution, Integer department, boolean hideFromView, Integer eformId) {

    static ConsultationSpecialistForm of(ProfessionalSpecialist specialist) {
        return new ConsultationSpecialistForm(specialist.getFirstName(), specialist.getLastName(),
                specialist.getProfessionalLetters(), specialist.getStreetAddress(), specialist.getAnnotation(),
                specialist.getPhoneNumber(), specialist.getFaxNumber(), specialist.getPrivatePhoneNumber(),
                specialist.getCellPhoneNumber(), specialist.getPagerNumber(), specialist.getSalutation(),
                specialist.getWebSite(), specialist.getEmailAddress(), specialist.getSpecialtyType(),
                specialist.getReferralNo(), specialist.getInstitutionId(), specialist.getDepartmentId(),
                specialist.getHideFromView(), specialist.getEformId());
    }

    /** The form for another specialist of the same clinic: somebody who adds one often adds several. */
    ConsultationSpecialistForm forTheNextOne() {
        return new ConsultationSpecialistForm(null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, institution, department, hideFromView, eformId);
    }

    /** Everything but the phone numbers, which have checks and a history of their own. */
    void copyTo(ProfessionalSpecialist specialist) {
        specialist.setFirstName(firstName);
        specialist.setLastName(lastName);
        specialist.setProfessionalLetters(proLetters);
        specialist.setStreetAddressFromForm(address);
        specialist.setAnnotation(annotation);
        specialist.setSalutation(salutation);
        specialist.setWebSite(website);
        specialist.setEmailAddress(email);
        specialist.setSpecialtyType(specType);
        specialist.setReferralNo(referralNo);
        specialist.setInstitutionId(chosenOrStored(institution, specialist.getInstitutionId()));
        specialist.setDepartmentId(chosenOrStored(department, specialist.getDepartmentId()));
        specialist.setHideFromView(hideFromView);
        specialist.setEformId(eformId);
    }

    private static Integer chosenOrStored(Integer chosen, Integer stored) {
        if (chosen != null) {
            return chosen;
        }
        return stored == null ? 0 : stored;
    }
}
