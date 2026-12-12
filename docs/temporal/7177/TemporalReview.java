/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
/*
 * CARLOS release/2026.08 | synthetic EPSILON temporal contract v1 | JDK 25
 * Launch from this directory with java TemporalReview.java --self-test
 * Use --inputs for the proposed test adapter. Use --verify FILE for its post-reload TSV.
 * This independent test reference has no database or CARLOS dependencies.
 * It cannot certify clinical rules, a full HL7 parser, database lineage or a site.
 * Synthetic fixtures ONLY. Never put patient data in the TSV.
 */
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.time.*;
import java.util.*;

public final class TemporalReview {
    // IDs identify synthetic test positions. Patient/OBR/OBX/value ordinals are one-based.
    // Each row models one OBX-14 with OBR-7 absent. "-" in raw means no supplied field.
    // sourceZone is independently trusted only when named. Clinic day always uses Toronto.
    static final String INPUT = "case_id\tpatient\tobr\tobx\tvalue_rep\traw\tsource_zone";
    static final String OUTPUT = INPUT + "\traw_sha256\tstatus\tprecision\tsupplied_offset\tutc\tclinic_day";
    static final String TORONTO = "America/Toronto";
    static final ZoneId CLINIC = ZoneId.of(TORONTO);
    static final int MAX_BYTES = 65536;
    sealed interface Answer permits Resolved, Unresolved {}
    record Resolved(String precision, String offset, Instant utc, LocalDate day) implements Answer {}
    record Unresolved(String status, String precision, String offset) implements Answer {}
    record Sample(String input, Answer answer) {}
    static Sample exact(String fields, String precision, String offset, String instant, String day) {
        return new Sample(fields.replace('|','\t'), new Resolved(precision, offset, Instant.parse(instant), LocalDate.parse(day)));
    }
    static Sample other(String fields, String status, String precision, String offset) {
        return new Sample(fields.replace('|','\t'), new Unresolved(status,precision,offset));
    }

    // Literal answers are reviewed separately from the future converter. Do not regenerate from it.
    static final List<Sample> CASES = List.of(
        exact("foldA|P1|1|1|1|20251102013000-0400|America/Toronto","SECOND","-04:00","2025-11-02T05:30:00Z","2025-11-02"),
        exact("foldB|P1|1|2|1|20251102013000-0500|America/Toronto","SECOND","-05:00","2025-11-02T06:30:00Z","2025-11-02"),
        other("overlap|P1|1|3|1|20251102013000|America/Toronto","AMBIGUOUS","SECOND","-"),
        other("gap|P1|1|4|1|20250309023000|America/Toronto","GAP","SECOND","-"),
        exact("fraction|P1|2|1|1|20250102010000.1234+0000|-","FRACTION_4","+00:00","2025-01-02T01:00:00.123400Z","2025-01-01"),
        exact("local|P1|2|2|1|20250701120000|America/Toronto","SECOND","-","2025-07-01T16:00:00Z","2025-07-01"),
        other("absent|P1|2|3|1|-|-","MISSING","UNKNOWN","-"),
        other("bad|P1|2|4|1|20250229|-","INVALID","UNKNOWN","-"),
        other("leap|P2|1|1|1|20240229|-","PARTIAL","DAY","-"),
        other("hour|P2|1|2|1|2025051214|America/Toronto","PARTIAL","HOUR","-"),
        other("minute|P2|1|3|1|202505121409-0400|-","PARTIAL","MINUTE","-04:00"),
        other("noZone|P2|1|4|1|20250512140944|-","ZONE_UNKNOWN","SECOND","-"),
        other("conflict|P2|2|1|1|20250701120000-0500|America/Toronto","CONFLICT","SECOND","-05:00"),
        exact("preEpoch|P2|2|2|1|19691231235959+0000|-","SECOND","+00:00","1969-12-31T23:59:59Z","1969-12-31"),
        exact("future|P2|2|3|1|21060207062816+0000|-","SECOND","+00:00","2106-02-07T06:28:16Z","2106-02-07"),
        exact("midnight|P2|2|4|1|20240101000000-0500|America/Toronto","SECOND","-05:00","2024-01-01T05:00:00Z","2024-01-01")
    );
    static String hash(String raw) {
        if (raw.equals("-")) return "-";
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }
    static String expected(Sample s) {
        String tail = switch (s.answer()) {
            case Resolved(var precision, var offset, var utc, var day) ->
                String.join("\t","RESOLVED",precision,offset,utc.toString(),day.toString());
            case Unresolved(var status, var precision, var offset) ->
                String.join("\t",status,precision,offset,"-","-");
        };
        return s.input()+"\t"+hash(s.input().split("\t",-1)[5])+"\t"+tail;
    }
    static void require(boolean ok) { if (!ok) throw new IllegalStateException("Fixture invariant failed"); }
    static String id(String line) { return line.split("\t",-1)[0]; }
    // Use complete keyed rows. Count equality alone cannot detect swaps.
    static boolean matches(List<String> rows) {
        if (rows.size()!=CASES.size()+1 || !OUTPUT.equals(rows.getFirst())) return false;
        Map<String,String> remaining = new HashMap<>();
        for (var s: CASES) require(remaining.put(id(s.input()), expected(s))==null);
        for (var line: rows.subList(1,rows.size())) {
            if (!line.equals(remaining.remove(id(line)))) return false;
        }
        return remaining.isEmpty();
    }
    static List<String> changed(List<String> rows, int row, String field, String value) {
        var copy = new ArrayList<>(rows);
        int col = Arrays.asList(OUTPUT.split("\t")).indexOf(field);
        var fields = copy.get(row).split("\t",-1);
        require(!fields[col].equals(value));
        fields[col]=value;
        copy.set(row, String.join("\t", fields));
        return copy;
    }
    static void selfTest() {
        var ok = new ArrayList<String>();
        ok.add(OUTPUT);
        for (var s : CASES) {
            ok.add(expected(s));
            if (s.answer() instanceof Resolved r) require(r.utc().atZone(CLINIC).toLocalDate().equals(r.day()));
        }
        require(matches(ok));
        var reversed = new ArrayList<>(ok);
        Collections.reverse(reversed.subList(1,reversed.size()));
        require(matches(reversed));
        var fold = LocalDateTime.parse("2025-11-02T01:30:00");
        require(CLINIC.getRules().getValidOffsets(fold).size()==2);
        for (int i=0;i<2;i++) {
            var r=(Resolved)CASES.get(i).answer();
            require(ZonedDateTime.ofStrict(fold,ZoneOffset.of(r.offset()),CLINIC).toInstant().equals(r.utc()));
        }
        require(CLINIC.getRules().getValidOffsets(LocalDateTime.parse("2025-03-09T02:30:00")).isEmpty());
        for (var e: Map.of("2025-03-09",23,"2025-11-02",25).entrySet()) {
            var day=LocalDate.parse(e.getKey());
            require(Duration.between(day.atStartOfDay(CLINIC),day.plusDays(1).atStartOfDay(CLINIC)).equals(Duration.ofHours(e.getValue())));
        }
        var duplicate = new ArrayList<>(ok);
        duplicate.set(2,ok.get(1));
        var extra = new ArrayList<>(ok);
        extra.add(ok.get(1));
        var swap = changed(changed(ok,1,"utc","2025-11-02T06:30:00Z"),2,"utc","2025-11-02T05:30:00Z");
        var wrong = List.of(List.<String>of(), ok.subList(0,ok.size()-1), duplicate, extra, swap,
            changed(ok,1,"patient","P2"), changed(ok,2,"obx","1"), changed(ok,1,"value_rep","2"),
            changed(ok,1,"raw_sha256","-"), changed(ok,1,"raw","20251102013000"),
            changed(ok,2,"supplied_offset","-04:00"), changed(ok,3,"status","RESOLVED"),
            changed(ok,4,"utc","2025-03-09T07:30:00Z"), changed(ok,5,"utc","2025-01-02T01:00:00.123Z"),
            changed(ok,5,"clinic_day","2025-01-02"), changed(ok,7,"utc","2026-12-11T00:00:00Z"),
            changed(ok,9,"utc","2024-02-29T00:00:00Z"), changed(ok,11,"precision","SECOND"),
            changed(ok,14,"utc","1970-01-01T00:00:00Z"), changed(ok,0,"utc","timestamp"));
        for(var altered:wrong) require(!matches(altered));
        System.out.printf("PASS checker self-test only. %d synthetic cases, %d corrupt outputs rejected, Toronto zone rules checked.%n",CASES.size(),wrong.size());
    }
    static List<String> read(Path path) throws IOException {
        if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)) throw new IOException();
        try (var stream=Files.newInputStream(path)) {
            var bytes=stream.readNBytes(MAX_BYTES+1);
            if (bytes.length>MAX_BYTES) throw new IOException();
            for(byte b:bytes) if((b<32 && b!=9 && b!=10 && b!=13) || b==127) throw new IOException();
            return new String(bytes,StandardCharsets.US_ASCII).lines().toList();
        }
    }
    public static void main(String[] args) {
        if(args.length==1 && args[0].equals("--self-test")) { selfTest(); return; }
        if(args.length==1 && args[0].equals("--inputs")) {
            System.out.println(INPUT);
            CASES.forEach(s -> System.out.println(s.input()));
            if(System.out.checkError()) System.exit(2);
            return;
        }
        if(args.length==2 && args[0].equals("--verify")) {
            try {
                if (matches(read(Path.of(args[1])))) {
                    System.out.println("PASS synthetic result contract only. Independent database and clinical checks still required.");
                    return;
                }
                System.err.println("FAIL synthetic result mismatch, incomplete result or unexpected schema.");
                System.exit(1);
            } catch(IOException | InvalidPathException e) {
                System.err.println("FAIL unreadable or invalid synthetic input file.");
                System.exit(2);
            }
        }
        System.err.println("Usage: java TemporalReview.java --self-test | --inputs | --verify actual.tsv");
        System.exit(2);
    }
}
