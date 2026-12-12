/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.temporal;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Framing and original time components for the EPSILON v2.3 ORU rehearsal.
 * The clinical handler still owns measurement mapping. Reject unsupported
 * delimiters and trailers rather than silently dropping a suffix.
 */
public final class EpsilonEnvelope {
    public static final int MAX_BYTES = 8 * 1024 * 1024;
    private static final int MAX_SEGMENTS = 50_000;

    public enum Role { MESSAGE, SERVICE, COLLECTION, RECEIPT, STATUS, OBSERVATION }

    /** Ordinals are one-based. Zero denotes an inapplicable coordinate. */
    public record Clock(int order, int observation, Role role, String raw) {
        public ClinicalMoment interpret(Optional<ZoneId> sender) {
            return EpsilonTimestampParser.parse(raw, sender);
        }
        @Override public String toString() { return "Clock[" + role + "]"; }
    }

    /** Preserve repetition counts even where the legacy handler sees only the first value. */
    public record Result(Clock clock, String identifier, List<String> values, String status) {
        public Result { values = List.copyOf(values); }

        /** Empty fields and the HL7 explicit null marker cannot identify a replacement value. */
        public boolean singleFinalValue() {
            return "F".equals(status) && values.size() == 1 && present(identifier) && present(values.getFirst());
        }

        private static boolean present(String raw) {
            return !raw.isBlank() && !"\"\"".equals(raw.strip());
        }

        @Override public String toString() { return "Result[protected]"; }
    }

    /** A single patient group with its own original MSH and no neighbouring PID. */
    public record Fragment(int message, int patient, String body, List<Clock> clocks,
                           List<Result> results, boolean restricted) {
        public Fragment {
            clocks = List.copyOf(clocks);
            results = List.copyOf(results);
        }

        public Clock reportClock() {
            Clock service = clocks.get(1);
            return service.raw() == null || service.raw().isEmpty() ? clocks.getFirst() : service;
        }

        @Override public String toString() { return "Fragment[protected]"; }
    }

    private final byte[] bytes;
    private final List<Fragment> fragments;

    private EpsilonEnvelope(byte[] source, List<Fragment> groups) {
        bytes = source;
        fragments = List.copyOf(groups);
    }

    public List<Fragment> fragments() { return fragments; }
    public byte[] bytes() { return bytes.clone(); }

    /** Consume and validate the entire file before the first call to the router. */
    public static EpsilonEnvelope read(InputStream input, long length) throws IOException {
        require(length > 0 && length <= MAX_BYTES);
        byte[] bytes = input.readNBytes((int) length + 1);
        require(bytes.length == length);
        return parse(bytes);
    }

    public static EpsilonEnvelope parse(byte[] source) throws IOException {
        require(source.length > 0 && source.length <= MAX_BYTES);
        byte[] bytes = source.clone();
        String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        require(text.endsWith("\r") || text.endsWith("\n"));
        require(text.chars().noneMatch(ch -> ch < 32 && ch != '\r' && ch != '\n' && ch != '\t'));
        List<Fragment> fragments = new ArrayList<>();
        String header = null;
        Group group = null;
        int message = 0;
        int patient = 0;
        int count = 0;
        boolean blocked = false;
        int start = 0;
        long headers = 0;
        for (String line : (Iterable<String>) text.lines()::iterator) {
            require(++count <= MAX_SEGMENTS && line.length() >= 4 && line.charAt(3) == '|');
            require(line.length() <= 65_535);
            String[] fields = line.split("[|]", -1);
            if ("MSH".equals(fields[0]) || "PID".equals(fields[0])) {
                if (group != null) fragments.add(group.finish());
                group = null;
                if ("MSH".equals(fields[0])) {
                    require(header == null || patient > 0);
                    require("^~\\&".equals(field(fields, 1)) && "ORU^R01".equals(field(fields, 8))
                            && "2.3".equals(field(fields, 11)) && !blank(field(fields, 9)));
                    String charset = field(fields, 17);
                    require(blank(charset) || "UNICODE UTF-8".equals(charset) || "UTF-8".equals(charset));
                    header = line;
                    patient = 0;
                    message++;
                    start = fragments.size();
                    blocked = !blank(field(fields, 7));
                    continue;
                }
                require(header != null && (!blank(field(fields, 3)) || !blank(field(fields, 2))));
                // Bound expansion when many patient groups share a long header.
                headers += header.length();
                require(headers <= MAX_BYTES);
                group = new Group(message, ++patient, header);
            }
            require(group != null);
            // A restriction anywhere in a message withholds ALL its patient groups.
            if (("ZPD".equals(fields[0]) && !blank(field(fields, 3)))
                    || ("OBX".equals(fields[0]) && !blank(field(fields, 13)))) blocked = true;
            if (blocked) {
                for (int i = start; i < fragments.size(); i++) {
                    Fragment old = fragments.get(i);
                    if (!old.restricted()) fragments.set(i, new Fragment(old.message(), old.patient(),
                            old.body(), old.clocks(), old.results(), true));
                }
                start = fragments.size();
                group.restricted = true;
            }
            group.add(line, fields);
        }
        require(group != null);
        fragments.add(group.finish());
        return new EpsilonEnvelope(bytes, fragments);
    }

    private static final class Group {
        private final int message;
        private final int patient;
        private final StringBuilder body = new StringBuilder();
        private final List<Clock> clocks = new ArrayList<>();
        private final List<Result> results = new ArrayList<>();
        private int order;
        private int observation;
        private boolean restricted;

        Group(int message, int patient, String header) {
            this.message = message;
            this.patient = patient;
            body.append(header).append("\r\n");
            clocks.add(new Clock(0, 0, Role.MESSAGE, field(header.split("[|]", -1), 6)));
        }

        void add(String line, String[] fields) throws IOException {
            body.append(line).append("\r\n");
            switch (fields[0]) {
                case "PID", "NTE", "PV1", "ORC", "ZPD" -> { /* Kept for the clinical parser. */ }
                case "OBR" -> {
                    require(order == 0 || observation > 0);
                    observation = 0;
                    order++;
                    clocks.add(new Clock(order, 0, Role.SERVICE, field(fields, 6)));
                    clocks.add(new Clock(order, 0, Role.COLLECTION, field(fields, 7)));
                    clocks.add(new Clock(order, 0, Role.RECEIPT, field(fields, 14)));
                    clocks.add(new Clock(order, 0, Role.STATUS, field(fields, 22)));
                }
                case "OBX" -> {
                    require(order > 0 && !blank(field(fields, 3)) && fields.length > 5);
                    Clock time = new Clock(order, ++observation, Role.OBSERVATION, field(fields, 14));
                    clocks.add(time);
                    results.add(new Result(time, fields[3].split("\\^", 2)[0],
                            List.of(fields[5].split("~", -1)), field(fields, 11)));
                }
                default -> throw new IOException("Unsupported EPSILON segment");
            }
        }

        Fragment finish() throws IOException {
            require(order > 0 && observation > 0);
            return new Fragment(message, patient, body.toString(), clocks, results, restricted);
        }
    }

    private static String field(String[] fields, int index) {
        return index < fields.length ? fields[index] : null;
    }

    private static boolean blank(String value) { return value == null || value.isBlank(); }

    private static void require(boolean valid) throws IOException {
        if (!valid) throw new IOException("Incomplete or unsupported EPSILON envelope");
    }
}
