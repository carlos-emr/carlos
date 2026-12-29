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
package io.github.carlos_emr.carlos.form.engine.report;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Properties;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** A phrase that is missing in one language stops the print in that language, so no key may be missing in any of the files. */
@Tag("unit")
@DisplayName("The engine's own phrases on paper")
class ReportWordsUnitTest {
    private static final Path SOURCES = Path.of("src/main/java/io/github/carlos_emr/carlos/form/engine/report");
    private static final Path WORDS = Path.of("src/main/resources/native-forms");
    private static final Pattern CALL = Pattern.compile("\\bword\\(([^;]*)");
    private static final Pattern KEY = Pattern.compile("\"([A-Za-z]+)\"");

    private static Properties words(String suffix) throws IOException {
        var words = new Properties();
        try (var in = Files.newBufferedReader(WORDS.resolve("report" + suffix + ".properties"))) { words.load(in); }
        return words;
    }

    @Test
    void shouldHaveAPhrase_forEveryKeyInTheProgram() throws IOException {
        var keys = new TreeSet<String>();
        try (var files = Files.list(SOURCES)) {
            for (Path file : files.toList()) {
                var calls = CALL.matcher(Files.readString(file));
                while (calls.find()) {
                    // The first argument, which may choose between two keys.
                    var key = KEY.matcher(calls.group(1).split(",", 2)[0]);
                    while (key.find()) keys.add(key.group(1));
                }
            }
        }
        assertThat(keys).contains("unread", "yes", "no", "contradicts").isSubsetOf(words("").stringPropertyNames());
    }

    @ParameterizedTest
    @ValueSource(strings = {"_es", "_fr", "_pl", "_pt_BR"})
    void shouldHaveTheSamePlaces_inEveryLanguage(String language) throws IOException {
        Properties english = words("");
        Properties translated = words(language);
        assertThat(translated.stringPropertyNames()).isEqualTo(english.stringPropertyNames());
        for (String key : english.stringPropertyNames()) assertThat(places(translated.getProperty(key))).as(key).isEqualTo(places(english.getProperty(key)));
    }

    private static TreeSet<String> places(String phrase) {
        var places = new ArrayList<String>();
        var found = Pattern.compile("\\{(\\d+)").matcher(phrase);
        while (found.find()) places.add(found.group(1));
        return new TreeSet<>(places);
    }
}
