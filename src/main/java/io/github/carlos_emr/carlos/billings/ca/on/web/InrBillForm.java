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
 * A patient whose INR management is to be billed, and what is billed.
 *
 * @param demoid the number of the patient
 * @since 2026-12-29
 */
public record InrBillForm(String demoid, String demo_name, String demo_hin, String demo_dob, String provider_no,
        String provider_ohip_no, String provider_rma_no, String diag_code, String service_code, String service_desc,
        String service_amount, String service_unit) {

    /** Names no value: it carries the name and the health number of a patient. */
    @Override
    public String toString() {
        return "InrBillForm";
    }
}
