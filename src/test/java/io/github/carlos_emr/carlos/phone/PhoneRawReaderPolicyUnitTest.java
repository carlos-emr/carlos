/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.phone.PhoneField.Store;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Every source that reads a contact column with its own SQL or JPQL is on a reviewed list
 * ({@code src/test/resources/policy/phone-raw-readers.txt}) saying how it handles the stored
 * form. Such code bypasses the entity's getter, so it sees the stored form, not the readable
 * one.
 *
 * <p>For each contact table the scan knows three word sets, all taken from
 * {@link PhoneFields#contact()}:
 * <ul>
 * <li>the table's <em>names</em>: the SQL table name and the simple names of its entity
 * classes (the JPQL names), e.g. {@code provider}, {@code Provider}, {@code ProviderData},
 * {@code SecProvider};</li>
 * <li>its <em>columns</em>: each contact column (for a key/value or XML store, the column that
 * holds them: {@code demographicExt.value}, {@code property.value}, {@code provider.comments})
 * and the name of the entity attribute that maps it ({@code workPhone}, {@code phoneNumber});</li>
 * <li>its <em>literal words</em>: the columns without the generic holders {@code value} and
 * {@code comments}, plus the keys and XML tags ({@code demo_cell}, {@code rxPhone},
 * {@code xml_p_fax}).</li>
 * </ul>
 *
 * <p><b>Rule 1, statements.</b> A line <em>anchors</em> a statement when it holds
 * {@code FROM}, {@code JOIN}, {@code UPDATE} or {@code INTO} followed by one of a table's names
 * (case ignored, optional backtick or quote, the name ending there) and does not start as a
 * comment. The file matches when one of that table's columns appears as a whole word (case
 * ignored; {@code .} may precede it, a letter, digit, {@code $} or {@code -} may not touch it)
 * within five lines before or twenty lines after the anchor. Twenty lines catch a statement
 * built over several string literals and a {@code rs.getString("phone")} shortly after a
 * {@code SELECT *}; requiring the anchor keeps page text that merely says "phone" out. This
 * rule reads {@code src/main/java} ({@code .java}), {@code src/main/webapp} (JSP, JSP
 * fragments, JS, HTML), {@code src/main/resources} ({@code .xml}, including
 * {@code apconfig.xml}, and {@code .jrxml}) and {@code release/} (SQL, JS, RTL, XML, HTML).
 *
 * <p><b>Rule 2, column lists.</b> SQL is also assembled away from its {@code FROM}: projection
 * maps ({@code "d.phone"} in {@code DemographicReportColumns}), column lists for native
 * queries ({@code CdsExportPatientTableReadSupport}) and search or order-by allowlists of
 * attribute names ({@code ContactDaoImpl}). A Java file matches a table by this rule when all
 * three hold:
 * <ol>
 * <li>it builds or runs queries: it calls {@code createNativeQuery}, {@code createQuery},
 * {@code createSQLQuery}, {@code prepareStatement}, {@code executeQuery},
 * {@code getPreparedResultSet} or {@code searchDBRecord}, or uses {@code JdbcTemplate}, or its
 * class name says it does ({@code Dao}, {@code DAO}, {@code Query}, {@code ReadSupport},
 * {@code Columns});</li>
 * <li>a string literal names the table (one of its names as a whole word, case kept);</li>
 * <li>a string literal is exactly one of the table's literal words ({@code "workPhone"}), or
 * holds one after a short alias ({@code "d.phone"}, {@code "pro.faxNumber"}).</li>
 * </ol>
 *
 * <p><b>By hand.</b> What neither rule can see (a property name passed to a query built
 * elsewhere) is listed under {@code [by-hand]} in the same file. Such a line is exempt from
 * the "still matches" rule, but the file must exist, must contain one of the literal words of
 * some contact table as a whole word, and must not be found by the scan (then it belongs in
 * the scanned list). So a by-hand line cannot go stale silently.
 *
 * <p>No scan of this kind is complete (a statement assembled from variables, a column name
 * held only in a constant of another class), which is why the design also checks the database
 * end to end. It is meant to be precise enough that each line of the list can be reviewed.
 */
@Tag("unit")
@DisplayName("Phone raw SQL reader policy")
class PhoneRawReaderPolicyUnitTest {

    private static final Set<String> HANDLINGS =
            Set.of("entity", "object", "digits", "marked", "stored", "conversion", "write-only");

    private static final String BY_HAND = "by-hand";
    private static final String CONFIGURED_SQL = "configured-sql";
    private static final String REPORT = "src/main/java/io/github/carlos_emr/carlos/report/";
    private static final Set<String> CONFIGURED_READERS = Set.of(
            REPORT + "data/RptByExampleData.java", REPORT + "reportByTemplate/ReportTemplateQueryService.java");

    private static final Map<String, List<String>> ROOTS = new LinkedHashMap<>();

    static {
        ROOTS.put("src/main/java", List.of(".java"));
        ROOTS.put("src/main/webapp", List.of(".jsp", ".jspf", ".js", ".html", ".htm"));
        ROOTS.put("src/main/resources", List.of(".xml", ".jrxml"));
        ROOTS.put("release", List.of(".sql", ".js", ".rtl", ".xml", ".html", ".htm", ".jsp"));
    }

    /**
     * A line that starts as a comment ({@code //}, {@code *}, {@code /*}, {@code <!--},
     * {@code <%--}) never anchors: "get chart_no from demographic table" is prose.
     */
    private static final Pattern COMMENT_LINE = Pattern.compile("\\s*(?://|/?\\*|<!--|<%--)");

    /** Rule 2: the file builds or runs queries. */
    private static final Pattern QUERY_CALL = Pattern.compile(
            "createNativeQuery|createQuery|createSQLQuery|JdbcTemplate|prepareStatement|executeQuery"
                    + "|getPreparedResultSet|searchDBRecord");

    /** Rule 2: the class name says it builds queries. */
    private static final Pattern QUERY_ROLE = Pattern.compile("Dao|DAO|Query|ReadSupport|Columns");

    private static final Set<String> HOLDER_COLUMNS = Set.of("value", "comments");

    private static final int LINES_BEFORE = 5;
    private static final int LINES_AFTER = 20;

    /**
     * One contact table's patterns: the rule 1 statement anchor and column words, the rule 2
     * table literal and column literal, and its literal words for checking by-hand lines.
     */
    private record Probe(String table, Pattern anchor, Pattern column, Pattern tableLiteral,
                         Pattern columnLiteral, Pattern literalWord) {
    }

    @Test
    @DisplayName("every source that names a contact column in SQL or JPQL is on the reviewed list")
    void shouldReviewEverySourceThatReadsAContactColumn_forRawSql() throws IOException {
        List<Probe> probes = probes();
        Map<String, Set<String>> found = scan(probes);
        // A scan that found nothing would prove nothing (apconfig.xml alone reads several), and
        // each rule must still see the shape it exists for.
        assertThat(found).as("files found by the scan").containsKeys(
                "src/main/resources/oscar/eform/apconfig.xml",
                "src/main/java/io/github/carlos_emr/carlos/report/data/DemographicReportColumns.java",
                "src/main/java/io/github/carlos_emr/carlos/commn/dao/ContactDaoImpl.java");

        Map<String, String> scanned = new TreeMap<>();
        Map<String, String> byHand = new TreeMap<>();
        Map<String, String> configured = new TreeMap<>();
        List<String> malformed = new ArrayList<>();
        String section = null;
        for (String raw : Files.readAllLines(PhonePolicySupport.RAW_READERS, StandardCharsets.UTF_8)) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            if (line.startsWith("[") && line.endsWith("]")) {
                section = line.substring(1, line.length() - 1);
                if (!section.equals(BY_HAND) && !section.equals(CONFIGURED_SQL)) {
                    malformed.add(line);
                }
                continue;
            }
            String[] parts = line.split("\\|", 3);
            if (parts.length != 3) {
                malformed.add(line);
                continue;
            }
            String path = parts[0].strip();
            String handling = parts[1].strip();
            boolean duplicate = scanned.containsKey(path) || byHand.containsKey(path) || configured.containsKey(path);
            if (!HANDLINGS.contains(handling) || parts[2].isBlank() || duplicate) {
                malformed.add(line);
            } else if (CONFIGURED_SQL.equals(section)) {
                configured.put(path, handling);
            } else {
                (BY_HAND.equals(section) ? byHand : scanned).put(path, handling);
            }
        }
        assertThat(malformed)
                .as("lines of %s must read '<path> | <handling> | <note>' once per path, handling one of %s;"
                        + " allowed sections are [%s] and [%s]", PhonePolicySupport.RAW_READERS,
                        new TreeSet<>(HANDLINGS), BY_HAND, CONFIGURED_SQL)
                .isEmpty();

        assertThat(configured.keySet()).containsExactlyInAnyOrderElementsOf(CONFIGURED_READERS);
        configured.forEach((path, handling) -> {
            assertThat(Paths.get(path)).isRegularFile();
            assertThat(handling).isEqualTo("stored");
        });

        Set<String> unlisted = new TreeSet<>();
        for (Map.Entry<String, Set<String>> hit : found.entrySet()) {
            if (!scanned.containsKey(hit.getKey())) {
                unlisted.add(hit.getKey() + " (reads " + String.join(", ", hit.getValue()) + ")"
                        + (byHand.containsKey(hit.getKey()) ? " [listed by hand; the scan finds it now]" : ""));
            }
        }
        assertThat(unlisted)
                .as("sources with SQL or JPQL naming a contact column that %s does not list above [%s];"
                        + " review how each handles the stored form and add it", PhonePolicySupport.RAW_READERS, BY_HAND)
                .isEmpty();

        Set<String> stale = new TreeSet<>(scanned.keySet());
        stale.removeAll(found.keySet());
        assertThat(stale)
                .as("listed files the scan no longer finds; remove them, or move them under [%s] if they"
                        + " still read a contact column", BY_HAND)
                .isEmpty();

        Set<String> badByHand = new TreeSet<>();
        for (String path : byHand.keySet()) {
            Path file = Paths.get(path);
            if (!Files.isRegularFile(file)) {
                badByHand.add(path + " (no such file)");
            } else if (!namesALiteralWord(Files.readString(file, StandardCharsets.ISO_8859_1), probes)) {
                badByHand.add(path + " (names no contact column, key or attribute)");
            }
        }
        assertThat(badByHand).as("[%s] lines that cannot be checked", BY_HAND).isEmpty();
    }

    /** One probe per contact table, from the field list and the entity classes' attributes. */
    private static List<Probe> probes() {
        Map<String, Set<String>> names = new LinkedHashMap<>();
        Map<String, Set<String>> columns = new LinkedHashMap<>();
        Map<String, Set<String>> literals = new LinkedHashMap<>();
        for (PhoneField field : PhoneFields.contact()) {
            Set<String> tableNames = names.computeIfAbsent(field.table(), t -> new LinkedHashSet<>(List.of(t)));
            Set<String> words = columns.computeIfAbsent(field.table(), t -> new LinkedHashSet<>());
            Set<String> literalWords = literals.computeIfAbsent(field.table(), t -> new LinkedHashSet<>());
            words.add(field.column());
            for (String entity : field.entityClasses()) {
                Class<?> type = PhonePolicySupport.entityClass(entity);
                tableNames.add(type.getSimpleName());
                PhonePolicySupport.locate(type, field.column()).ifPresent(a -> words.add(a.name()));
            }
            assertThat(field.store() == Store.COLUMN || field.store() == Store.DELIMITED_LIST
                    || HOLDER_COLUMNS.contains(field.column()))
                    .as("container column of %s", field).isTrue();
            for (String word : words) {
                if (!HOLDER_COLUMNS.contains(word)) {
                    literalWords.add(word);
                }
            }
            if (field.key() != null) {
                literalWords.add(field.key());
            }
            if (field.xmlTag() != null) {
                literalWords.add(field.xmlTag());
            }
        }
        List<Probe> probes = new ArrayList<>();
        for (String table : names.keySet()) {
            String tableNames = alternation(names.get(table));
            String literalWords = alternation(literals.get(table));
            probes.add(new Probe(table,
                    Pattern.compile("(?i)\\b(?:from|join|update|into)\\s+[`\"]?(?:" + tableNames + ")[`\"]?(?![\\w.])"),
                    Pattern.compile("(?i)(?<![\\w$-])(?:" + alternation(columns.get(table)) + ")(?![\\w$-])"),
                    Pattern.compile("\"[^\"\\n]*(?<![\\w.])(?:" + tableNames + ")(?!\\w)[^\"\\n]*\""),
                    Pattern.compile("\"(?:" + literalWords + ")\"|\"[^\"\\n]*(?<![\\w$])[a-z]{1,3}\\.(?:"
                            + literalWords + ")(?![\\w$])[^\"\\n]*\""),
                    Pattern.compile("(?<![\\w$])(?:" + literalWords + ")(?![\\w$])")));
        }
        return probes;
    }

    private static String alternation(Set<String> words) {
        List<String> quoted = new ArrayList<>();
        for (String word : words) {
            quoted.add(Pattern.quote(word));
        }
        return String.join("|", quoted);
    }

    /** Repository-relative path of each matching file, to the contact tables it reads. */
    private static Map<String, Set<String>> scan(List<Probe> probes) throws IOException {
        Map<String, Set<String>> found = new TreeMap<>();
        for (Map.Entry<String, List<String>> root : ROOTS.entrySet()) {
            Path base = Paths.get(root.getKey());
            assertThat(Files.isDirectory(base)).as("scan root %s exists", base.toAbsolutePath()).isTrue();
            List<Path> files;
            try (Stream<Path> walk = Files.walk(base)) {
                files = walk.filter(Files::isRegularFile)
                        .filter(p -> root.getValue().stream().anyMatch(ext -> p.getFileName().toString().endsWith(ext)))
                        .sorted()
                        .toList();
            }
            for (Path file : files) {
                // Decoding replaces malformed bytes, so a stray Latin-1 page is still read.
                String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                Set<String> tables = new TreeSet<>();
                matchStatements(text.split("\n", -1), probes, tables);
                String name = file.getFileName().toString();
                if (name.endsWith(".java")) {
                    matchColumnLists(text, name.substring(0, name.length() - ".java".length()), probes, tables);
                }
                if (!tables.isEmpty()) {
                    found.put(file.toString().replace('\\', '/'), tables);
                }
            }
        }
        return found;
    }

    /** Rule 1: a statement anchor with a column word near it. */
    private static void matchStatements(String[] lines, List<Probe> probes, Set<String> tables) {
        for (int i = 0; i < lines.length; i++) {
            if (COMMENT_LINE.matcher(lines[i]).lookingAt()) {
                continue;
            }
            for (Probe probe : probes) {
                if (!tables.contains(probe.table()) && probe.anchor().matcher(lines[i]).find()
                        && windowNamesColumn(lines, i, probe.column())) {
                    tables.add(probe.table());
                }
            }
        }
    }

    /** Rule 2: a query-building Java file with literals naming a table and one of its columns. */
    private static void matchColumnLists(String text, String className, List<Probe> probes, Set<String> tables) {
        if (!QUERY_CALL.matcher(text).find() && !QUERY_ROLE.matcher(className).find()) {
            return;
        }
        for (Probe probe : probes) {
            if (!tables.contains(probe.table()) && probe.tableLiteral().matcher(text).find()
                    && probe.columnLiteral().matcher(text).find()) {
                tables.add(probe.table());
            }
        }
    }

    private static boolean windowNamesColumn(String[] lines, int anchor, Pattern column) {
        int from = Math.max(0, anchor - LINES_BEFORE);
        int to = Math.min(lines.length - 1, anchor + LINES_AFTER);
        for (int i = from; i <= to; i++) {
            if (column.matcher(lines[i]).find()) {
                return true;
            }
        }
        return false;
    }

    private static boolean namesALiteralWord(String text, List<Probe> probes) {
        for (Probe probe : probes) {
            if (probe.literalWord().matcher(text).find()) {
                return true;
            }
        }
        return false;
    }
}
