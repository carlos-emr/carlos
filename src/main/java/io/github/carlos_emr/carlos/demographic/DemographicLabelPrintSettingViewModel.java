/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026.
 * Derived from WEB-INF/jsp/demographic/demographiclabelprintsetting.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic;

/**
 * Display state for {@code WEB-INF/jsp/demographic/demographiclabelprintsetting.jsp}.
 *
 * @param found boolean whether a matching patient record was loaded
 * @param firstName String patient first name
 * @param lastName String patient last name
 * @param chartNo String chart number
 * @param address String street address
 * @param city String city
 * @param province String ISO-3166-2 display symbol for address labels
 * @param postal String postal code
 * @param phone String home phone
 * @param phone2 String business/work phone
 * @param dob String formatted birth date ({@code yyyy/mm/dd}) or empty when incomplete
 * @param sex String sex code
 * @param hin String formatted health card line
 * @param ageText String age string or empty when birth date is incomplete
 * @param refDoc String referral doctor name extracted from {@code familyDoctor} XML
 * @param providerName String {@code Last,First} MRP name
 * @param label1No String default count for label 1
 * @param label2No String default count for label 2
 * @param label3No String default count for label 3
 * @param label4No String default count for label 4
 * @param label5No String default count for label 5
 * @param labelLeft String default left offset in pixels
 * @param labelTop String default top offset in pixels
 * @param labelHeight String default label height in pixels
 * @param labelGap String default gap between labels in pixels
 * @since 2027-01-01
 */
public record DemographicLabelPrintSettingViewModel(
        boolean found,
        String firstName,
        String lastName,
        String chartNo,
        String address,
        String city,
        String province,
        String postal,
        String phone,
        String phone2,
        String dob,
        String sex,
        String hin,
        String ageText,
        String refDoc,
        String providerName,
        String label1No,
        String label2No,
        String label3No,
        String label4No,
        String label5No,
        String labelLeft,
        String labelTop,
        String labelHeight,
        String labelGap) {
}
