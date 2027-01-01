/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.viewmodel;

import java.util.List;

/**
 * Structured representation of an Ontario MOH {@code L}-series report ({@code ES} enrolment summary or
 * {@code OU} outside-use / service detail), rendered directly with JSTL and CARLOS encoding.
 *
 * @param kind     CSS suffix ({@code es} or {@code ou})
 * @param title    report title from {@code REPORT-DTL/REPORT-NAME}, or {@code null} when absent
 * @param metadata header label/value pairs from {@code REPORT-DTL}
 * @param groups   report groups in document order
 * @since 2027-01-01
 */
public record MohLReportContent(
        String kind,
        String title,
        List<Field> metadata,
        List<Group> groups) {

    public MohLReportContent {
        kind = kind == null ? "" : kind;
        title = title == null ? "" : title;
        metadata = metadata == null ? List.of() : List.copyOf(metadata);
        groups = groups == null ? List.of() : List.copyOf(groups);
    }

    /** A definition-list label/value pair. */
    public record Field(String label, String value) { }

    /** One {@code GROUP} section of a report. */
    public record Group(boolean hasDetails, List<Field> details, List<Provider> providers) {
        public Group {
            details = details == null ? List.of() : List.copyOf(details);
            providers = providers == null ? List.of() : List.copyOf(providers);
        }
    }

    /** One {@code PROVIDER} section inside a group. */
    public record Provider(
            boolean hasDetails,
            List<Field> details,
            List<MemberRow> memberRows,
            String memberTotal,
            List<ServiceRow> serviceRows) {
        public Provider {
            details = details == null ? List.of() : List.copyOf(details);
            memberRows = memberRows == null ? List.of() : List.copyOf(memberRows);
            serviceRows = serviceRows == null ? List.of() : List.copyOf(serviceRows);
        }
    }

    /** One {@code MEMBER-DTL} row of an enrolment summary ({@code ES}) report. */
    public record MemberRow(String memberType, String total) { }

    /** One {@code SERVICE-DTL1} row of an outside-use ({@code OU}) report. */
    public record ServiceRow(
            String patientName,
            String healthNumber,
            String birthDate,
            String sex,
            String serviceDate,
            String serviceCode,
            String serviceDescription,
            String amount) { }
}
