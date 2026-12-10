/*
 * SPDX-License-Identifier: GPL-2.0-or-later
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
 * <p><b>How a file is matched.</b> For each contact table the scan knows two word sets, both
 * taken from {@link PhoneFields#contact()}:
 * <ul>
 * <li>the table's <em>names</em>: the SQL table name and the simple names of its entity
 * classes (the JPQL names), e.g. {@code provider}, {@code Provider}, {@code ProviderData},
 * {@code SecProvider};</li>
 * <li>its <em>columns</em>: each contact column (for a key/value or XML store, the column that
 * holds them: {@code demographicExt.value}, {@code property.value}, {@code provider.comments})
 * and the name of the entity attribute that maps it ({@code workPhone}, {@code phoneNumber}).</li>
 * </ul>
 * A line <em>anchors</em> a statement when it holds {@code FROM}, {@code JOIN}, {@code UPDATE}
 * or {@code INTO} followed by one of a table's names (case ignored, optional backtick or
 * quote, the name ending there) and does not start as a comment. The file matches when one of that table's columns appears as
 * a whole word (case ignored; {@code .} may precede it, a letter, digit, {@code $} or {@code -}
 * may not touch it) within five lines before or twenty lines after the anchor. Twenty lines
 * catch a statement built over several string literals and a {@code rs.getString("phone")}
 * shortly after a {@code SELECT *}; requiring the anchor keeps page text that merely says
 * "phone" out. The scan reads {@code src/main/java} ({@code .java}), {@code src/main/webapp}
 * (JSP, JSP fragments, JS, HTML), {@code src/main/resources} ({@code .xml}, including
 * {@code apconfig.xml}, and {@code .jrxml}) and {@code release/} (SQL, JS, RTL, XML, HTML).
 *
 * <p>It cannot be complete (a statement assembled from variables, a table alias defined far
 * away), which is why the design also checks the database end to end. It is meant to be
 * precise enough that each line of the list can be reviewed.
 */
@Tag("unit")
@DisplayName("Phone raw SQL reader policy")
class PhoneRawReaderPolicyUnitTest {

    private static final Set<String> HANDLINGS =
            Set.of("entity", "object", "digits", "marked", "stored", "conversion", "pending");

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

    private static final int LINES_BEFORE = 5;
    private static final int LINES_AFTER = 20;

    /** One contact table's statement anchor and column words. */
    private record Probe(String table, Pattern anchor, Pattern column) {
    }

    @Test
    @DisplayName("every source that names a contact column in SQL or JPQL is on the reviewed list")
    void shouldReviewEverySourceThatReadsAContactColumn_forRawSql() throws IOException {
        Map<String, Set<String>> found = scan(probes());
        // A scan that found nothing would prove nothing (apconfig.xml alone reads several).
        assertThat(found).as("files found by the scan").containsKey("src/main/resources/oscar/eform/apconfig.xml");

        Map<String, String> listed = new TreeMap<>();
        List<String> malformed = new ArrayList<>();
        for (String raw : Files.readAllLines(PhonePolicySupport.RAW_READERS, StandardCharsets.UTF_8)) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] parts = line.split("\\s*\\|\\s*", 3);
            if (parts.length != 3 || !HANDLINGS.contains(parts[1]) || parts[2].isBlank()
                    || listed.put(parts[0], parts[1]) != null) {
                malformed.add(line);
            }
        }
        assertThat(malformed)
                .as("lines of %s must read '<path> | <handling> | <note>' once per path, handling one of %s",
                        PhonePolicySupport.RAW_READERS, new TreeSet<>(HANDLINGS))
                .isEmpty();

        Set<String> unlisted = new TreeSet<>();
        for (Map.Entry<String, Set<String>> hit : found.entrySet()) {
            if (!listed.containsKey(hit.getKey())) {
                unlisted.add(hit.getKey() + " (reads " + String.join(", ", hit.getValue()) + ")");
            }
        }
        assertThat(unlisted)
                .as("sources with SQL or JPQL naming a contact column that %s does not list;"
                        + " review how each handles the stored form and add it", PhonePolicySupport.RAW_READERS)
                .isEmpty();

        Set<String> stale = new TreeSet<>(listed.keySet());
        stale.removeAll(found.keySet());
        assertThat(stale).as("listed files that no longer read a contact column; remove them").isEmpty();
    }

    /** One probe per contact table, from the field list and the entity classes' attributes. */
    private static List<Probe> probes() {
        Map<String, Set<String>> names = new LinkedHashMap<>();
        Map<String, Set<String>> columns = new LinkedHashMap<>();
        for (PhoneField field : PhoneFields.contact()) {
            Set<String> tableNames = names.computeIfAbsent(field.table(), t -> new LinkedHashSet<>(List.of(t)));
            Set<String> words = columns.computeIfAbsent(field.table(), t -> new LinkedHashSet<>());
            words.add(field.column());
            for (String entity : field.entityClasses()) {
                Class<?> type = PhonePolicySupport.entityClass(entity);
                tableNames.add(type.getSimpleName());
                PhonePolicySupport.locate(type, field.column()).ifPresent(a -> words.add(a.name()));
            }
            assertThat(field.store() == Store.COLUMN || field.store() == Store.DELIMITED_LIST
                    || field.column().equals("value") || field.column().equals("comments"))
                    .as("container column of %s", field).isTrue();
        }
        List<Probe> probes = new ArrayList<>();
        for (String table : names.keySet()) {
            probes.add(new Probe(table,
                    Pattern.compile("(?i)\\b(?:from|join|update|into)\\s+[`\"]?(?:" + alternation(names.get(table))
                            + ")[`\"]?(?![\\w.])"),
                    Pattern.compile("(?i)(?<![\\w$-])(?:" + alternation(columns.get(table)) + ")(?![\\w$-])")));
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
                String[] lines = new String(Files.readAllBytes(file), StandardCharsets.UTF_8).split("\n", -1);
                Set<String> tables = new TreeSet<>();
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
                if (!tables.isEmpty()) {
                    found.put(file.toString().replace('\\', '/'), tables);
                }
            }
        }
        return found;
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
}
