/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies bidirectional 1:1 parity between the Java dispensing/strength unit tables in
 * {@code prescript.sig.DoseUnit} (exposed through {@link RxUtil}) and the browser mirrors in
 * {@code src/main/webapp/share/javascript/rx-legacy-sig.js}.
 *
 * @since 2026-12-25
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("Java and JS legacy prescription unit table parity")
class RxLegacyUnitParityUnitTest {

    private static final Path JS_SOURCE = Path.of("src/main/webapp/share/javascript/rx-legacy-sig.js");
    private static final Path DOSE_UNIT_SOURCE = Path.of(
            "src/main/java/io/github/carlos_emr/carlos/prescript/sig/DoseUnit.java");

    private static final Pattern JS_STRENGTH_BLOCK = Pattern.compile(
            "const\\s+STRENGTH_UNITS\\s*=\\s*new\\s+Set\\(\\[([\\s\\S]*?)\\]\\);");
    private static final Pattern JS_U_DENOM_BLOCK = Pattern.compile(
            "const\\s+U_SLASH_DENOMINATORS\\s*=\\s*new\\s+Set\\(\\[([\\s\\S]*?)\\]\\);");
    private static final Pattern JS_U_DENOM_VALUE = Pattern.compile(
            "^\\s*(?:\\d+(?:\\.\\d+)?|\\.\\d+)?\\s*([a-z]+)(?:\\s|$|/)");
    private static final Pattern JS_GROUPS_BLOCK = Pattern.compile(
            "const\\s+CANONICAL_DISPENSING_UNITS\\s*=[\\s\\S]*?const\\s+groups\\s*=\\s*\\[([\\s\\S]*?)\\];");
    private static final Pattern JS_GROUP_ENTRY = Pattern.compile("\\['([^']+)',\\s*'([^']+)'\\]");
    private static final Pattern SINGLE_QUOTED = Pattern.compile("'([^']+)'");
    private static final Pattern JAVA_WORDS_CALL = Pattern.compile(
            "words\\((?:map,\\s*)?([A-Z_]+),\\s*(\\d+),\\s*(\"[^\"]+\"(?:\\s*\\+\\s*\"[^\"]+\")*)\\);");
    private static final Pattern DOUBLE_QUOTED = Pattern.compile("\"([^\"]+)\"");
    private static final Pattern JAVA_CONTAINER_ENTRY = Pattern.compile(
            "Map\\.entry\\(\"([^\"]+)\",\\s*\"([^\"]+)\"\\)");
    private static final Pattern UNICODE_ESCAPE = Pattern.compile("\\\\u([0-9a-fA-F]{4})");

    @Test
    void shouldMatchCanonicalDispensingUnits_betweenJavaAndLegacyJs() throws IOException {
        Map<String, String> jsTable = parseJsCanonicalDispensingUnits(readSource(JS_SOURCE));
        assertThat(jsTable).hasSizeGreaterThan(50);

        String doseUnitJava = readSource(DOSE_UNIT_SOURCE);
        Set<String> allJavaUnitWords = parseDoseUnitWords(doseUnitJava);
        Map<String, String> javaContainers = parseSingularContainers(doseUnitJava);
        assertThat(allJavaUnitWords).hasSizeGreaterThan(80);
        assertThat(javaContainers).hasSizeGreaterThan(10);

        Map<String, String> jsEvaluated = new LinkedHashMap<>();
        Map<String, String> javaEvaluated = new LinkedHashMap<>();

        // Every entry declared in JS must match Java RxUtil.comparableDispensingUnit.
        for (Map.Entry<String, String> entry : jsTable.entrySet()) {
            jsEvaluated.put(entry.getKey(), entry.getValue());
            javaEvaluated.put(entry.getKey(), RxUtil.comparableDispensingUnit(entry.getKey()));
        }
        assertThat(jsEvaluated).as("JS CANONICAL_DISPENSING_UNITS vs RxUtil.comparableDispensingUnit")
                .containsExactlyInAnyOrderEntriesOf(javaEvaluated);

        // Every word in DoseUnit.WORDS and SINGULAR_CONTAINERS must normalize identically on both sides.
        Set<String> allTokens = new LinkedHashSet<>(allJavaUnitWords);
        allTokens.addAll(javaContainers.keySet());
        allTokens.addAll(javaContainers.values());

        Map<String, String> jsByToken = new LinkedHashMap<>();
        Map<String, String> javaByToken = new LinkedHashMap<>();
        for (String token : allTokens) {
            String normalized = Normalizer.normalize(token.strip(), Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
            jsByToken.put(token, jsTable.getOrDefault(normalized, normalized));
            javaByToken.put(token, RxUtil.comparableDispensingUnit(token));
        }
        assertThat(jsByToken).as("All DoseUnit/container tokens normalized by JS vs Java")
                .containsExactlyInAnyOrderEntriesOf(javaByToken);
    }

    @Test
    void shouldMatchStrengthUnits_betweenJavaAndLegacyJs() throws IOException {
        String jsSource = readSource(JS_SOURCE);
        Set<String> jsStrengthUnits = parseJsSet(jsSource, JS_STRENGTH_BLOCK, "STRENGTH_UNITS");
        Set<String> jsUDenominators = parseJsSet(jsSource, JS_U_DENOM_BLOCK, "U_SLASH_DENOMINATORS");
        assertThat(jsStrengthUnits).hasSizeGreaterThanOrEqualTo(20);
        assertThat(jsUDenominators).hasSizeGreaterThanOrEqualTo(20);

        String doseUnitJava = readSource(DOSE_UNIT_SOURCE);
        Set<String> allJavaUnitWords = parseDoseUnitWords(doseUnitJava);
        assertThat(allJavaUnitWords).hasSizeGreaterThan(80);

        Set<String> candidates = new LinkedHashSet<>(allJavaUnitWords);
        candidates.addAll(jsStrengthUnits);
        candidates.addAll(Set.of("micg", "ug", "\u00b5g", "\u03bcg", "%", "% w/v", "mg/5mL", "UNIT/ML", "mEq/mL",
                "U/mL", "u/5mL", "U", "u/foo", "U/0.5mL", "U/hr", "U/act", "u/ml2"));

        Map<String, Boolean> jsResults = new LinkedHashMap<>();
        Map<String, Boolean> javaResults = new LinkedHashMap<>();
        for (String candidate : candidates) {
            jsResults.put(candidate, isJsKnownStrengthUnit(candidate, jsStrengthUnits, jsUDenominators));
            javaResults.put(candidate, RxUtil.isStrengthUnit(candidate));
        }
        assertThat(jsResults).as("JS isKnownStrengthUnit vs Java RxUtil.isStrengthUnit")
                .containsExactlyInAnyOrderEntriesOf(javaResults);
        assertThat(javaResults.get("U/mL")).isTrue();
        assertThat(javaResults.get("u/5mL")).isTrue();
        assertThat(javaResults.get("U")).isFalse();
        assertThat(javaResults.get("u/foo")).isFalse();
    }

    private static String readSource(Path path) throws IOException {
        assertThat(path).exists();
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static Map<String, String> parseJsCanonicalDispensingUnits(String jsSource) {
        Matcher block = JS_GROUPS_BLOCK.matcher(jsSource);
        assertThat(block.find()).as("CANONICAL_DISPENSING_UNITS groups block in rx-legacy-sig.js").isTrue();
        Map<String, String> table = new LinkedHashMap<>();
        Matcher entry = JS_GROUP_ENTRY.matcher(block.group(1));
        while (entry.find()) {
            String canonical = unescapeUnicode(entry.group(1));
            for (String word : unescapeUnicode(entry.group(2)).split(" ")) {
                if (!word.isEmpty()) {
                    table.put(word, canonical);
                }
            }
        }
        return table;
    }

    private static Set<String> parseJsSet(String jsSource, Pattern blockPattern, String name) {
        Matcher block = blockPattern.matcher(jsSource);
        assertThat(block.find()).as(name + " set in rx-legacy-sig.js").isTrue();
        Set<String> units = new LinkedHashSet<>();
        Matcher token = SINGLE_QUOTED.matcher(block.group(1));
        while (token.find()) {
            units.add(unescapeUnicode(token.group(1)));
        }
        return units;
    }

    private static Set<String> parseDoseUnitWords(String javaSource) {
        Set<String> words = new LinkedHashSet<>();
        Matcher call = JAVA_WORDS_CALL.matcher(javaSource);
        while (call.find()) {
            StringBuilder joined = new StringBuilder();
            Matcher literal = DOUBLE_QUOTED.matcher(call.group(3));
            while (literal.find()) {
                joined.append(unescapeUnicode(literal.group(1)));
            }
            for (String word : joined.toString().split(" ")) {
                if (!word.isEmpty()) {
                    words.add(word);
                }
            }
        }
        return words;
    }

    private static Map<String, String> parseSingularContainers(String javaSource) {
        Map<String, String> map = new LinkedHashMap<>();
        Matcher entry = JAVA_CONTAINER_ENTRY.matcher(javaSource);
        while (entry.find()) {
            map.put(entry.group(1), entry.group(2));
        }
        return map;
    }

    private static boolean isJsKnownStrengthUnit(String unit, Set<String> strengthUnits,
            Set<String> uSlashDenominators) {
        String lower = Normalizer.normalize(unit == null ? "" : unit.strip(), Normalizer.Form.NFC)
                .toLowerCase(Locale.ROOT);
        if (lower.isEmpty()) {
            return false;
        }
        int slash = lower.indexOf('/');
        String base = (slash >= 0 ? lower.substring(0, slash) : lower).strip();
        if (base.isEmpty()) {
            return false;
        }
        if (base.equals("%") || base.startsWith("% ")) {
            return true;
        }
        if (base.equals("u") && slash >= 0) {
            Matcher matcher = JS_U_DENOM_VALUE.matcher(lower.substring(slash + 1));
            return matcher.find() && uSlashDenominators.contains(matcher.group(1));
        }
        String normalizedToken = switch (base) {
            case "micg", "ug", "\u00b5g", "\u03bcg" -> "MCG";
            default -> base.toUpperCase(Locale.ROOT);
        };
        return strengthUnits.contains(normalizedToken);
    }

    private static String unescapeUnicode(String raw) {
        Matcher matcher = UNICODE_ESCAPE.matcher(raw);
        StringBuilder out = new StringBuilder(raw.length());
        while (matcher.find()) {
            char codeUnit = (char) Integer.parseInt(matcher.group(1), 16);
            matcher.appendReplacement(out, Matcher.quoteReplacement(String.valueOf(codeUnit)));
        }
        matcher.appendTail(out);
        return out.toString();
    }
}
