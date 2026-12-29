/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.operation;

import static java.util.stream.Collectors.toMap;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * An operation does not know the language of its reader, so it says only a key and the engine has the words. Read from the source,
 * because a sentence is otherwise noticed only when a clinician in another language is refused something.
 */
@Tag("unit")
class OperationSentencesTest {
    private static final Path ENGINE = Path.of("src/main/java/io/github/carlos_emr/carlos/form/engine");
    private static final String PREFIX = "form.engine.operation.";
    private static final Pattern STRING = Pattern.compile("\"(?:[^\"\\\\\n]|\\\\.)*\"");
    /** Comments and text blocks have words, but not for the clinician. A character is no word, and could be a quotation mark. */
    private static final Pattern ASIDE = Pattern.compile("\"\"\".*?\"\"\"|/\\*.*?\\*/|//[^\n]*|'(?:[^'\\\\]|\\\\.)'|(" + STRING + ")", Pattern.DOTALL);
    private static final Pattern SAID = Pattern.compile("(?:new OperationFailure|Remark[.]of|OperationFailure[.]about|return about)\\(");
    /** For whoever writes a package or runs the site, and never shown: programming errors, faults of a package, missing rights, the log and the audit. */
    private static final Pattern TECHNICAL = Pattern.compile("(?:IllegalArgument|IllegalState|UnsupportedOperation|Security)Exception\\(|getLogger\\(\\)|requireNonNull\\(|\\brequire\\(|\\baudit\\(|\"missing required sec object |SELECT |\"UPDATE \\w+ SET ");
    /** What laboratories and the clinic have stored is compared with these. */
    private static final Set<String> STORED = Set.of("\"CHANGED TO FINAL\"", "\"ENTERED - NOT VERIFIED\"", "\"Blood Pressure\"");

    /** @param key null when it is not written out at this place */
    private record Said(String file, String key, long arguments) { }

    private static Map<String, String> sources(String directory) throws IOException {
        try (var files = Files.walk(ENGINE.resolve(directory))) {
            return files.filter(file -> file.toString().endsWith(".java")).collect(toMap(file -> file.getFileName().toString(), OperationSentencesTest::code));
        }
    }

    private static String code(Path file) {
        try {
            return ASIDE.matcher(Files.readString(file)).replaceAll(found -> found.group(1) == null ? "' '" : Matcher.quoteReplacement(found.group(1)));
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static Properties words(String language) throws IOException {
        var texts = new Properties();
        try (var file = Files.newInputStream(Path.of("src/main/resources/oscarResources_" + language + ".properties"))) {
            texts.load(file);
        }
        return texts;
    }

    /** The arguments of a call, from behind its opening bracket. */
    private static List<String> arguments(String code) {
        var found = new ArrayList<String>();
        int depth = 0;
        int from = 0;
        for (int at = 0; ; at++) {
            char sign = code.charAt(at);
            if (sign == '"') {
                var text = STRING.matcher(code).region(at, code.length());
                assertThat(text.lookingAt()).isTrue();
                at = text.end() - 1;
            } else if ("([{".indexOf(sign) >= 0) {
                depth++;
            } else if (depth == 0 && (sign == ')' || sign == ',')) {
                found.add(code.substring(from, at).strip());
                from = at + 1;
                if (sign == ')') return found;
            } else if (")]}".indexOf(sign) >= 0) {
                depth--;
            }
        }
    }

    private static Stream<Said> said(String file, String code) {
        return SAID.matcher(code).results().map((MatchResult call) -> {
            var arguments = new ArrayList<>(arguments(code.substring(call.end())));
            boolean isAboutInput = call.group().contains("about");
            // The caller gives the only argument, the names of the questions.
            if (isAboutInput) arguments.addFirst(arguments.removeLast());
            var key = arguments.getFirst();
            return new Said(file, STRING.matcher(key).matches() ? key.substring(1, key.length() - 1) : null, arguments.size() - 1L);
        });
    }

    private static List<Said> said() throws IOException {
        var found = new ArrayList<Said>();
        for (var directory : List.of("operation", "lifecycle")) sources(directory).forEach((file, code) -> said(file, code).forEach(found::add));
        return found;
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "es", "pt_BR", "pl"})
    void shouldHaveWords_forEverySentenceOfAnOperation(String language) throws IOException {
        var texts = words(language);
        var said = said().stream().filter(one -> one.key() != null).toList();
        assertThat(said).hasSizeGreaterThan(50).extracting(Said::key).contains("measurementRemoved", "dueDateUnusable", "entry.stateKept", "entry.closed", "noUnit", "withheld", "claimAnswer");
        for (var one : said) {
            var text = texts.getProperty(PREFIX + one.key());
            assertThat(text).as("%s: %s", one.file(), one.key()).isNotBlank().doesNotContain("\ufffd");
            var places = Pattern.compile("[{]([0-9])}").matcher(text).results().map(place -> Long.valueOf(place.group(1))).collect(Collectors.toSet());
            // The name of the entry comes first.
            assertThat(places).as("%s: places of %s", one.file(), one.key()).isEqualTo(Stream.iterate(0L, place -> place + 1).limit(one.arguments() + (one.key().startsWith("entry.") ? 1 : 0)).collect(Collectors.toSet()));
        }
    }

    /** What decides the key at another place cannot be compared with the words, so it stays in the two classes that carry it on. */
    @Test
    void shouldWriteOutTheKey_whereverAnOperationSaysSomething() throws IOException {
        assertThat(said().stream().filter(one -> one.key() == null).map(Said::file).collect(Collectors.toSet()))
                .isEqualTo(Set.of("OperationFailure.java", "MeasurementRead.java"));
        assertThatThrownBy(() -> new OperationFailure("The form cannot be saved.")).isInstanceOf(IllegalArgumentException.class).hasMessageNotContaining("form");
    }

    @Test
    void shouldHaveNoSentence_inTheSourceOfAnOperation() throws IOException {
        var found = new ArrayList<String>();
        sources("operation").forEach((file, code) -> statements(code).filter(statement -> !TECHNICAL.matcher(statement).find()).forEach(statement ->
                STRING.matcher(statement).results().map(MatchResult::group).filter(text -> hasWords(text) && !STORED.contains(text)).forEach(text -> found.add(file + ": " + text))));
        assertThat(found).isEmpty();
    }

    /** Linear-time check for two Unicode letter runs of length >= 2 separated by optional ',' or ':' and a space. */
    private static boolean hasWords(String text) {
        int len = text.length();
        int i = 0;
        while (i < len) {
            int start = i;
            while (i < len && Character.isLetter(text.codePointAt(i))) {
                i += Character.charCount(text.codePointAt(i));
            }
            if (text.codePointCount(start, i) >= 2) {
                int next = i;
                if (next < len && (text.charAt(next) == ',' || text.charAt(next) == ':')) next++;
                if (next < len && text.charAt(next) == ' ') {
                    next++;
                    int secondStart = next;
                    while (next < len && Character.isLetter(text.codePointAt(next))) {
                        next += Character.charCount(text.codePointAt(next));
                    }
                    if (text.codePointCount(secondStart, next) >= 2) return true;
                }
            }
            if (i == start) i += Character.charCount(text.codePointAt(i));
        }
        return false;
    }

    private static Stream<String> statements(String code) {
        var found = new ArrayList<String>();
        var strings = STRING.matcher(code);
        int from = 0;
        for (int at = 0; at < code.length(); at++) {
            if (code.charAt(at) == '"' && strings.find(at)) at = strings.end() - 1;
            else if (";{}".indexOf(code.charAt(at)) >= 0) {
                found.add(code.substring(from, at));
                from = at + 1;
            }
        }
        return found.stream();
    }

    /** A text that nothing says would still be translated and read again and again. */
    @Test
    void shouldUseEveryKey_thatHasWords() throws IOException {
        var code = String.join("\n", sources("lifecycle").values());
        var said = said().stream().map(Said::key).collect(Collectors.toCollection(HashSet::new));
        assertThat(words("en").stringPropertyNames().stream().filter(key -> key.startsWith(PREFIX)).map(key -> key.substring(PREFIX.length()))
                .filter(key -> !said.contains(key) && !code.contains("\"operation." + key + '"'))).isEmpty();
    }
}
