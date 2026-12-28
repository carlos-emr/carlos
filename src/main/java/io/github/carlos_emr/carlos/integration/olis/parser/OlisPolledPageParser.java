/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.parser;

import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser.OlisHl7ParseResult;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Parses the answer to a polling query, which holds the orders of many patients. A single value that a laboratory
 * sent in a wrong form makes the whole message unreadable. This parser then finds the orders that cannot be read,
 * names them, and reads the message without them.
 */
public final class OlisPolledPageParser {

    private final OlisHl7v251ResponseParser parser;

    /**
     * An order that cannot be read.
     *
     * @param orderNumber          the number OLIS and the laboratory know it by, empty if it has none
     * @param lastUpdatedTimestamp newest {@code OBR-22}, written as {@link OlisNormalizedReport#lastUpdatedTimestamp()}
     */
    public record UnreadableOrder(String orderNumber, String lastUpdatedTimestamp) {
    }

    /** What could be read of an answer, and which orders are missing from it. */
    public record PolledPage(OlisHl7ParseResult readable, List<UnreadableOrder> unreadable) {
    }

    /**
     * Constructs the parser.
     *
     * @param parser reads a message that is sound as a whole
     */
    public OlisPolledPageParser(OlisHl7v251ResponseParser parser) {
        this.parser = Objects.requireNonNull(parser, "parser");
    }

    /**
     * Parses one page of an answer.
     *
     * @param payload the HL7 message
     * @return the reports that can be read, and the orders that cannot
     * @throws OlisParseException if the message is empty, too large, or unreadable outside its orders
     */
    public PolledPage parse(String payload) {
        try {
            return new PolledPage(parser.parse(payload), List.of());
        } catch (OlisParseException refused) {
            if (!"OLIS_HL7_SYNTAX_ERROR".equals(refused.getErrorCode())
                    && !OlisHealthCardIdentifiers.ISSUER_CONFLICT.equals(refused.getErrorCode())) {
                throw refused;
            }
            return parseWithoutUnreadableOrders(payload, refused);
        }
    }

    private PolledPage parseWithoutUnreadableOrders(String payload, OlisParseException refused) {
        Page page = new Page(payload);
        List<UnreadableOrder> unreadable = new ArrayList<>();
        StringBuilder readable = new StringBuilder(page.header);
        for (Patient patient : page.patients) {
            StringBuilder orders = new StringBuilder();
            for (Order order : patient.orders.values()) {
                if (isReadable(String.join("", page.header, patient.lines, order.lines))) {
                    orders.append(order.lines);
                } else {
                    unreadable.add(new UnreadableOrder(order.number, order.lastUpdatedTimestamp));
                }
            }
            if (!orders.isEmpty()) {
                readable.append(patient.lines).append(orders);
            }
        }
        if (unreadable.isEmpty()) {
            throw refused;
        }
        // An unreadable header makes every order look unreadable; then this call refuses the message.
        return new PolledPage(parser.parse(readable.append(page.pointer).toString(), page.patients.size() > 1),
                List.copyOf(unreadable));
    }

    private boolean isReadable(String message) {
        try {
            parser.parse(message);
            return true;
        } catch (OlisParseException unreadable) {
            return false;
        }
    }

    /** The lines of a message, put together by patient and order as {@link OlisHl7v251ResponseParser} does. */
    private static final class Page {
        private final StringBuilder header = new StringBuilder();
        private final List<Patient> patients = new ArrayList<>();
        private String pointer = "";

        Page(String payload) {
            String[] lines = payload.stripLeading().split("[\r\n]+");
            String separator = Pattern.quote(lines[0].substring(3, 4));
            Patient patient = null;
            for (String line : lines) {
                String[] fields = line.split(separator, -1);
                switch (fields[0].trim()) {
                    case "DSC" -> pointer = line + '\r';
                    case "PID" -> {
                        patient = new Patient();
                        patient.lines.append(line).append('\r');
                        patients.add(patient);
                    }
                    case "ORC", "OBR", "OBX" -> {
                        if (patient == null) {
                            patient = new Patient();
                            patients.add(patient);
                        }
                        patient.addToOrder(fields, line);
                    }
                    default -> {
                        if (patient == null) {
                            header.append(line).append('\r');
                        } else {
                            (patient.current == null ? patient.lines : patient.current.lines).append(line).append('\r');
                        }
                    }
                }
            }
        }
    }

    private static final class Patient {
        private final StringBuilder lines = new StringBuilder();
        private final Map<String, Order> orders = new LinkedHashMap<>();
        private Order current;

        /** Test requests with the same {@code ORC-4} are one report; one without belongs to the order before it. */
        void addToOrder(String[] fields, String line) {
            String placerGroup = "ORC".equals(fields[0].trim()) ? firstComponent(fields, 4) : "";
            if (current == null) {
                current = new Order();
                orders.put(placerGroup, current);
            } else if (!placerGroup.isEmpty() && !orders.containsKey(placerGroup)) {
                if (orders.size() == 1 && orders.containsKey("")) {
                    orders.remove("");
                } else {
                    current = new Order();
                }
                orders.put(placerGroup, current);
            } else if (!placerGroup.isEmpty()) {
                current = orders.get(placerGroup);
            }
            current.add(fields, placerGroup, line);
        }
    }

    private static final class Order {
        private final StringBuilder lines = new StringBuilder();
        private String number = "";
        private String lastUpdatedTimestamp = "";

        void add(String[] fields, String placerGroup, String line) {
            lines.append(line).append('\r');
            if (!placerGroup.isEmpty()) {
                number = placerGroup;
            }
            if ("OBR".equals(fields[0].trim())) {
                if (number.isEmpty()) {
                    number = firstComponent(fields, 2).isEmpty() ? firstComponent(fields, 3) : firstComponent(fields, 2);
                }
                String changed = fields.length > 22
                        ? OlisHl7v251ResponseParser.normalizeHl7Timestamp(fields[22]) : "";
                if (changed.compareTo(lastUpdatedTimestamp) > 0) {
                    lastUpdatedTimestamp = changed;
                }
            }
        }
    }

    private static String firstComponent(String[] fields, int index) {
        return index < fields.length ? fields[index].split("\\^", 2)[0].trim() : "";
    }
}
