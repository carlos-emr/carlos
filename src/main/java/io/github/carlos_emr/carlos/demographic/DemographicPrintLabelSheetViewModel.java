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
 * Derived from WEB-INF/jsp/demographic/demographicprintdemographic.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic;

import java.util.List;

/**
 * Display state for the printable HTML label sheet ({@code demographicprintdemographic.jsp}).
 *
 * @param lastName String patient last name
 * @param firstName String patient first name
 * @param chartNo String chart number
 * @param address String street address
 * @param city String city
 * @param province String province code
 * @param postal String postal code
 * @param phone String home phone
 * @param phone2 String business/work phone
 * @param dob String formatted birth date
 * @param age String age text
 * @param sex String sex code
 * @param hin String health insurance line
 * @param providerName String MRP name
 * @param blocks List of positioned label blocks in render order
 * @since 2027-01-01
 */
public record DemographicPrintLabelSheetViewModel(
        String lastName,
        String firstName,
        String chartNo,
        String address,
        String city,
        String province,
        String postal,
        String phone,
        String phone2,
        String dob,
        String age,
        String sex,
        String hin,
        String providerName,
        List<LabelBlock> blocks) {

    /** Copies the label blocks list so the view model remains immutable. */
    public DemographicPrintLabelSheetViewModel {
        blocks = List.copyOf(blocks);
    }

    /**
     * One rendered label block placed at absolute pixel coordinates.
     *
     * @param kind int template kind from 1 to 5
     * @param leftPx int left coordinate in pixels
     * @param topPx int top coordinate in pixels
     */
    public record LabelBlock(int kind, int leftPx, int topPx) {
    }
}
