/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.mds.web;

import java.util.List;

/**
 * Immutable view model backing {@code oscarMDS/SegmentDisplay.jsp}.
 *
 * @param segmentId String selected MDS report identifier
 * @param multiLabId String comma-separated version chain resolved server-side
 * @param providerNo String viewing provider number
 * @param searchProviderNo String inbox filter provider number (empty when opened from e-chart)
 * @param calledFromEChart boolean true when {@code searchProviderNo} was absent
 * @param status String inbox review status filter
 * @param demoNo String matched demographic identifier (empty when unmatched)
 * @param hasDemo boolean true when matched to a patient demographic
 * @param showAcknowledge boolean true when provider may acknowledge this report
 * @param nextAppointment String next scheduled appointment label
 * @param patientName String patient name from MDS PID segment
 * @param dob String formatted date of birth
 * @param age String calculated age
 * @param sex String patient sex
 * @param healthNumberLabelKey String i18n key for health number vs MDS ID
 * @param healthNumber String health number with leading prefix stripped
 * @param homePhone String home phone
 * @param workPhone String work phone
 * @param patientLocation String patient location
 * @param reportDate String formatted report date
 * @param reportStatus String report status (Final/Partial)
 * @param clientNo String referring client number
 * @param accessionNo String accession number
 * @param referringDoctor String referring provider display name
 * @param admittingDoctor String report-to provider display name
 * @param consultingDoctor String cc provider display name
 * @param loadFailed boolean true when any part of the current report failed to load
 * @param patientSearchUrl String app-relative URL for SearchPatient popup
 * @param apptHistoryUrl String app-relative URL for DemographicApptHistory popup
 * @param msgUrl String app-relative URL for SendDemoMessage popup
 * @param ticklerUrl String app-relative URL for ForwardDemographicTickler popup
 * @param versions List&lt;VersionLink&gt; report version links (empty when single version)
 * @param statusHistory List&lt;VersionStatus&gt; routing status lines in reverse chronological version order
 * @param sections List&lt;ReportSection&gt; microbiology and standard result sections
 * @since 2026-12-31
 */
public record MdsSegmentDisplayViewModel(
        String segmentId,
        String multiLabId,
        String providerNo,
        String searchProviderNo,
        boolean calledFromEChart,
        String status,
        String demoNo,
        boolean hasDemo,
        boolean showAcknowledge,
        String nextAppointment,
        String patientName,
        String dob,
        String age,
        String sex,
        String healthNumberLabelKey,
        String healthNumber,
        String homePhone,
        String workPhone,
        String patientLocation,
        String reportDate,
        String reportStatus,
        String clientNo,
        String accessionNo,
        String referringDoctor,
        String admittingDoctor,
        String consultingDoctor,
        boolean loadFailed,
        String patientSearchUrl,
        String apptHistoryUrl,
        String msgUrl,
        String ticklerUrl,
        List<VersionLink> versions,
        List<VersionStatus> statusHistory,
        List<ReportSection> sections) {

    /**
     * Version selector link shown when multiple MDS versions share a chain.
     *
     * @param versionNumber int 1-based version number
     * @param current boolean true when this version is currently displayed
     * @param url String app-relative link URL
     */
    public record VersionLink(int versionNumber, boolean current, String url) {
    }

    /**
     * Routing status summary for one report version.
     *
     * @param versionNumber int 1-based version number
     * @param showVersionLabel boolean true when more than one version exists
     * @param loadFailedOlder boolean true when a prior version failed to load
     * @param entries List&lt;StatusEntry&gt; routing statuses for the version
     */
    public record VersionStatus(int versionNumber, boolean showVersionLabel, boolean loadFailedOlder,
                                List<StatusEntry> entries) {
    }

    /**
     * Single provider routing status line.
     *
     * @param providerName String provider display name
     * @param status String descriptive routing status
     * @param acknowledged boolean true when status equals {@code Acknowledged}
     * @param timestamp String formatted routing timestamp
     * @param commentText String formatted comment text
     */
    public record StatusEntry(String providerName, String status, boolean acknowledged, String timestamp,
                              String commentText) {
    }

    /**
     * One MDS report header section (microbiology culture or standard chemistry/hematology).
     *
     * @param index int 0-based section index
     * @param reportFlag String section title flag
     * @param microbiology boolean true when {@code MICROBIOLOGY CULTURE}
     * @param headings List&lt;String&gt; report heading lines
     * @param deletedOnly boolean true when no displayable result rows remain
     * @param blocks List&lt;SectionBlock&gt; ordered organism-sensitivity matrices and result rows
     */
    public record ReportSection(int index, String reportFlag, boolean microbiology, List<String> headings,
                                boolean deletedOnly, List<SectionBlock> blocks) {
    }

    /**
     * Either an organism sensitivity table or a single test result (with optional notes).
     *
     * @param sensitivityMatrix boolean true when rendering an organism/antibiotic matrix
     * @param organisms List&lt;String&gt; organism header note strings
     * @param antibioticRows List&lt;AntibioticRow&gt; antibiotic sensitivity rows
     * @param trailingColspan int remaining columns after organism columns
     * @param resultRow ResultRow standard result row (null when {@code sensitivityMatrix} is true)
     */
    public record SectionBlock(boolean sensitivityMatrix, List<String> organisms,
                               List<AntibioticRow> antibioticRows, int trailingColspan, ResultRow resultRow) {
    }

    /**
     * One antibiotic row in a microbiology sensitivity matrix.
     *
     * @param name String antibiotic name
     * @param values List&lt;String&gt; result values aligned with organism columns
     */
    public record AntibioticRow(String name, List<String> values) {
    }

    /**
     * One standard or microbiology non-sensitivity result row.
     *
     * @param cssClass String row CSS classification
     * @param alternateRow boolean true on odd zebra-striped rows
     * @param testName String test name
     * @param valuesUrl String app-relative link to {@code ViewLabValues}
     * @param lineContinued boolean true when the observation value is blank and notes continue the first row
     * @param observationValue String measured value
     * @param abnormalFlags String abnormal indicator flag
     * @param referenceRange String reference interval
     * @param units String unit of measure
     * @param timeStamp String group completion timestamp (standard sections only)
     * @param labId String performing laboratory ID
     * @param resultStatus String result status label
     * @param notes List&lt;String&gt; associated note lines
     */
    public record ResultRow(String cssClass, boolean alternateRow, String testName, String valuesUrl,
                            boolean lineContinued, String observationValue, String abnormalFlags,
                            String referenceRange, String units, String timeStamp, String labId,
                            String resultStatus, List<String> notes) {
    }
}
