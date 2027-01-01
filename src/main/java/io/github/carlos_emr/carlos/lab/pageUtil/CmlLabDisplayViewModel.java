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
 * View model for {@code lab/CA/ON/CMLDisplay.jsp} (Ontario CML lab report display).
 *
 * @since 2027-01-01
 */
public record CmlLabDisplayViewModel(
        String segmentId,
        String safeSegmentId,
        String providerNo,
        boolean hasProviderNo,
        boolean hasSearchProviderNo,
        boolean versionChainReliable,
        boolean hasDemographic,
        String demographicNo,
        String patientLastName,
        String patientFirstName,
        String patientDob,
        String patientAge,
        String patientSex,
        boolean healthNumberIsMdsId,
        String healthNumber,
        String homePhone,
        String serviceDate,
        String reportStatusLabel,
        String docNum,
        String accessionNum,
        String docName,
        String reqTableId,
        String linkReqUrl,
        String nextAppointment,
        String forwardPickerUrl,
        String msgUrl,
        String ticklerUrl,
        String searchPatientUrl,
        List<VersionLink> versions,
        boolean showStatusSection,
        List<VersionStatus> statuses,
        List<ResultGroup> groups) {

    /** Creates an immutable view model. */
    public CmlLabDisplayViewModel {
        versions = versions == null ? List.of() : List.copyOf(versions);
        statuses = statuses == null ? List.of() : List.copyOf(statuses);
        groups = groups == null ? List.of() : List.copyOf(groups);
    }

    /** One version navigation link. */
    public record VersionLink(String label, boolean current, String url) {
    }

    /** Acknowledgements for one version. */
    public record VersionStatus(boolean showVersionLabel, String versionLabel, List<AckRow> acks) {

        /** Creates an immutable version status block. */
        public VersionStatus {
            acks = acks == null ? List.of() : List.copyOf(acks);
        }
    }

    /** One provider acknowledgement row. */
    public record AckRow(String providerName, String status, boolean acknowledged, String timestamp, String commentText) {
    }

    /** One CML result group section. */
    public record ResultGroup(String groupName, List<ResultRow> rows) {

        /** Creates an immutable result group. */
        public ResultGroup {
            rows = rows == null ? List.of() : List.copyOf(rows);
        }
    }

    /** One CML result or description row. */
    public record ResultRow(
            boolean isLabResult,
            String lineClass,
            String testName,
            String testHistoryUrl,
            String result,
            String abn,
            String referenceRange,
            String units,
            String collectionDate,
            String locationId,
            String description) {
    }
}
