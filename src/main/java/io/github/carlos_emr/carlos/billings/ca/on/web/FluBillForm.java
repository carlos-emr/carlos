/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.billings.ca.on.web;

/**
 * A flu shot to bill.
 *
 * @param functionid the number of the patient
 * @param providers  who bills: the six characters of the OHIP number, {@code ##} and the number of the provider
 * @param rd         the referring doctor, and {@code rdohip} their OHIP number; {@code null} as a word stands for none
 */
public record FluBillForm(Integer functionid, String demo_name, String demo_hin, String demo_dob, String demo_sex,
                          String demo_hctype, String rd, String rdohip, String providers, String apptProvider,
                          Integer clinicNo, String clinic_ref_code, Integer appointment_no, String apptDate,
                          String start_time, String docdate, String svcCode, String dxCode, String xml_billtype,
                          String xml_visittype) {

    /** Names no value: it carries the name and the health number of a patient. */
    @Override
    public String toString() {
        return "FluBillForm";
    }
}
