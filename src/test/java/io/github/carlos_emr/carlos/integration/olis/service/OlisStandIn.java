/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.service;

import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryProfile;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryRequest;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * Answers polling queries by the published rules of the OLIS interface specification R01.33: the start time is
 * mandatory, a practitioner query spans at most 31 days, both ends of the period are included, an order is found
 * by its {@code OBR-22}, and a continuation pointer works for ten minutes, together with the original query.
 */
final class OlisStandIn {

    private static final DateTimeFormatter HL7_TIME =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmssZ").withZone(ZoneId.of("America/Toronto"));

    /** One order with a test for every change time. {@code valueType} is the {@code OBX-2} the laboratory sent. */
    record Report(String orderNumber, List<Instant> changes, String valueType, int size) {
    }

    private record OpenResult(OlisHl7QueryRequest query, List<Report> rest, Instant issuedAt) {
    }

    private record Trouble(Predicate<OlisHl7QueryRequest> when, Supplier<OlisSoapResponse> answer) {
    }

    final List<OlisHl7QueryRequest> queries = new ArrayList<>();
    private final List<Report> reports = new ArrayList<>();
    /** What OLIS says to a pointer it no longer knows; the specification does not name the answer. */
    String unknownPointerStatus = "AE";
    /** The largest answer that CARLOS takes, counted in {@link Report#size()}. */
    int largestAnswer = Integer.MAX_VALUE;
    /** OLIS may put fewer reports on a page than it was asked for. */
    int ownPageSize = Integer.MAX_VALUE;
    UnaryOperator<String> alteration = UnaryOperator.identity();

    private final Clock clock;
    private final Map<String, OpenResult> openResults = new HashMap<>();
    private final List<Trouble> troubles = new ArrayList<>();
    private int pointers;
    private int forgetting;

    OlisStandIn(Clock clock) {
        this.clock = clock;
    }

    void release(String orderNumber, Instant... changes) {
        release(new Report(orderNumber, List.of(changes), "ST", 1));
    }

    void release(Report report) {
        reports.add(report);
    }

    /** Answers the next query that matches in another way, once. */
    void onceWhen(Predicate<OlisHl7QueryRequest> when, Supplier<OlisSoapResponse> answer) {
        troubles.add(new Trouble(when, answer));
    }

    /** Drops the stored results just before the next pointer arrives. */
    void forgetPointersOnce() {
        forgetting++;
    }

    static OlisSoapResponse timeout() {
        throw new OlisTransportException("TIMEOUT", "SOAP_TIMEOUT", "FAKE timeout");
    }

    OlisSoapResponse answer(OlisHl7QueryRequest query) {
        queries.add(query);
        for (Trouble trouble : troubles) {
            if (trouble.when().test(query)) {
                troubles.remove(trouble);
                return trouble.answer().get();
            }
        }
        String pointer = query.getContinuationPointer();
        List<Report> found;
        if (pointer != null) {
            if (forgetting > 0) {
                forgetting--;
                openResults.clear();
            }
            OpenResult open = openResults.remove(pointer);
            if (open == null || !clock.instant().isBefore(open.issuedAt().plus(Duration.ofMinutes(10)))) {
                return payload(acknowledged("NF".equals(unknownPointerStatus) ? "AA" : unknownPointerStatus,
                        unknownPointerStatus));
            }
            if (!samePeriodAndSize(open.query(), query)) {
                return payload(acknowledged("AE", "AE"));
            }
            found = open.rest();
        } else {
            if (query.getStartTimestamp() == null) {
                return payload(acknowledged("AE", "AE"));
            }
            if (query.getProfile() == OlisHl7QueryProfile.Z04 && query.getEndTimestamp().isAfter(
                    query.getStartTimestamp().plus(Duration.ofDays(31)))) {
                return payload(acknowledged("AR", "AR") + "ERR|^^^324&FAKE range too long&HL70357\r");
            }
            found = reports.stream()
                    .filter(report -> report.changes().stream().anyMatch(change ->
                            !change.isBefore(query.getStartTimestamp()) && !change.isAfter(query.getEndTimestamp())))
                    .toList();
        }
        if (found.isEmpty()) {
            return payload(acknowledged("AA", "NF"));
        }
        List<Report> page = found.subList(0, Math.min(Math.min(query.getMaxQuantity(), ownPageSize), found.size()));
        if (page.stream().mapToInt(Report::size).sum() > largestAnswer) {
            throw new OlisTransportException("SOAP_RESPONSE_TOO_LARGE", "RESPONSE_TOO_LARGE", "FAKE size refusal");
        }
        StringBuilder message = new StringBuilder(acknowledged("AA", "OK"));
        page.forEach(report -> message.append(segments(report)));
        if (page.size() < found.size()) {
            String next = "FAKE-POINTER-" + ++pointers;
            openResults.put(next, new OpenResult(query, found.subList(page.size(), found.size()), clock.instant()));
            message.append("DSC|").append(next).append('\r');
        }
        return payload(message.toString());
    }

    private static boolean samePeriodAndSize(OlisHl7QueryRequest first, OlisHl7QueryRequest next) {
        return first.getStartTimestamp().equals(next.getStartTimestamp())
                && first.getEndTimestamp().equals(next.getEndTimestamp())
                && first.getMaxQuantity() == next.getMaxQuantity();
    }

    private OlisSoapResponse payload(String message) {
        return new OlisSoapResponse(true, 200, "FAKE-TX", alteration.apply(message), null, null, 1L);
    }

    private String acknowledged(String acknowledgement, String queryStatus) {
        return "MSH|^~\\&|^OLIS^X500||CARLOS|FAKE-CLINIC|" + HL7_TIME.format(clock.instant())
                + "||ERP^Z99^ERP_R09|FAKE-MSG|P|2.3.1\r"
                + "MSA|" + acknowledgement + "|FAKE-MSG\r"
                + "QAK|FAKE-QUERY|" + queryStatus + "\r";
    }

    private static String segments(Report report) {
        StringBuilder order = new StringBuilder(
                "PID|1||9999999903^^^^JHN^^^^ON&Ontario&HL70347||FAKE-POLL^FAKE-ONE||19800102|F\rPV1|1|Z\r");
        int test = 0;
        for (Instant change : report.changes()) {
            String changed = HL7_TIME.format(change);
            test++;
            order.append("ORC||||" + report.orderNumber() + "^^2.16.840.1.113883.3.239.14:4001^ISO|||||" + changed + "\r"
                    + "OBR|" + test + "|" + report.orderNumber() + "-" + test + "^^2.16.840.1.113883.3.239.14:4001^ISO||"
                    + "TR10481-0^FAKE Test^HL79901|||" + changed + "|||||||||||||||" + changed + "|||F\r"
                    + "ZBR||\r"
                    + "OBX|1|" + report.valueType() + "|718-7^FAKE Result^HL79902|1|FAKE value of "
                    + report.orderNumber() + "||||||F|||" + changed + "\r"
                    + "ZBX|" + changed + "|\r"
                    + "BLG|||SELF|\r");
        }
        return order.toString();
    }
}
