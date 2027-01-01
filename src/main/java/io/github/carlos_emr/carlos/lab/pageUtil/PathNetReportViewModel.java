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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.util.List;

/**
 * View model for {@code lab/CA/BC/report.jsp} (single PathNet report window).
 *
 * @param pid String PathNet report identifier
 * @param signed boolean {@code true} when report status is {@code S}
 * @param signerName String display name or provider number of signer
 * @param signedOn String formatted timestamp when signed
 * @param patient Patient demographic header, or {@code null} when no PID row exists
 * @param orders List of OBR order headers
 * @param results List of result sections/rows
 * @param notes List of existing message note texts (one form per row)
 * @since 2027-01-01
 */
public record PathNetReportViewModel(
        String pid,
        boolean signed,
        String signerName,
        String signedOn,
        Patient patient,
        List<Order> orders,
        List<ResultItem> results,
        List<String> notes) {

    /** Creates an immutable view model. */
    public PathNetReportViewModel {
        orders = orders == null ? List.of() : List.copyOf(orders);
        results = results == null ? List.of() : List.copyOf(results);
        notes = notes == null ? List.of() : List.copyOf(notes);
    }

    /** Patient demographics block. */
    public record Patient(
            String name,
            String dateOfBirth,
            String phn,
            String age,
            String sex,
            String address,
            String phone) {
    }

    /** OBR order metadata block. */
    public record Order(
            String labLabel,
            List<String> orderingProviders,
            String requestedOn,
            List<String> copiesTo,
            String observedOn) {

        /** Creates an immutable order record. */
        public Order {
            orderingProviders = orderingProviders == null ? List.of() : List.copyOf(orderingProviders);
            copiesTo = copiesTo == null ? List.of() : List.copyOf(copiesTo);
        }
    }

    /** One OBX/OBR rendering item. */
    public record ResultItem(
            boolean showSectionHeader,
            String sectionName,
            boolean showServiceHeader,
            String serviceId,
            String lastModified,
            String resultStatus,
            String headerNote,
            boolean showColumnHeader,
            boolean hasObxRow,
            String testName,
            String abnormalFlag,
            boolean abnormal,
            String observationResult,
            String referenceRange,
            String units,
            String fullNote,
            String previewNote,
            boolean odd) {
    }
}
