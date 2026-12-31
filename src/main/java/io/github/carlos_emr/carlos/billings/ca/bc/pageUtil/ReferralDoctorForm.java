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
 * Modifications by CARLOS Contributors, 2026: rewritten from AddReferralDoc2Action.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import io.github.carlos_emr.carlos.commn.model.Billingreferral;

/**
 * The form for a referral doctor.
 *
 * @param id          the stored doctor, {@code null} for a new one
 * @param referral_no the number under which the doctor bills
 */
public record ReferralDoctorForm(Integer id, String referral_no, String last_name, String first_name, String specialty,
                                 String address1, String address2, String city, String province, String postal,
                                 String phone, String fax) {

    static ReferralDoctorForm of(Billingreferral doctor) {
        return new ReferralDoctorForm(doctor.getBillingreferralNo(), doctor.getReferralNo(), doctor.getLastName(),
                doctor.getFirstName(), doctor.getSpecialty(), doctor.getAddress1(), doctor.getAddress2(), doctor.getCity(),
                doctor.getProvince(), doctor.getPostal(), doctor.getPhone(), doctor.getFax());
    }

    /** Everything but the billing number, the phone and the fax. */
    void putInto(Billingreferral doctor) {
        doctor.setLastName(last_name);
        doctor.setFirstName(first_name);
        doctor.setSpecialty(specialty);
        doctor.setAddress1(address1);
        doctor.setAddress2(address2);
        doctor.setCity(city);
        doctor.setProvince(province);
        doctor.setPostal(postal);
    }
}
