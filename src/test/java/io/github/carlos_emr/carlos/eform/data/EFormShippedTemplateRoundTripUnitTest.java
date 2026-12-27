/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.eform.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.Mockito.mock;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * Saves each eForm template shipped under {@code release/} with a value for every field a browser
 * would submit, and requires every one of those values in the stored form (issue #6988).
 *
 * <p>These are the real forms a clinic loads: the FIT requisition, the thirteen Nipissing
 * developmental screens, the Ontario lab requisition and the Rourke Baby Record. Before the fix
 * the lab requisition lost four of 185 submitted values this way; small synthetic forms lose far
 * more (see {@link EFormSubmittedValueSaveUnitTest}), but this is the check that says whether a
 * form in use is affected. {@code RourkeEformNational.sql} holds the same template as
 * {@code RourkeEform.sql} and is not read twice.</p>
 *
 * <p>The templates live inside SQL {@code INSERT} statements, so they are read out of the string
 * literals here; nothing is loaded into a database.</p>
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("fast")
@DisplayName("eForm shipped template round trip")
class EFormShippedTemplateRoundTripUnitTest extends CarlosUnitTestBase {

    /** Input types that carry no value of their own in a submission made by the Submit button. */
    private static final Set<String> NOT_SUBMITTED = Set.of("submit", "button", "reset", "image", "file");

    @BeforeEach
    void registerDependencies() {
        registerMock(NioFileManager.class, mock(NioFileManager.class));
    }

    /** Each loader with the number of templates it holds, so that a failed read cannot pass. */
    static Stream<Arguments> shippedLoaders() {
        return Stream.of(arguments("FIT.sql", 1), arguments("ndss.sql", 13), arguments("ontarioLab.sql", 1),
                arguments("RourkeEform.sql", 1));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("shippedLoaders")
    @DisplayName("should store every value a browser submits for a shipped eForm")
    void shouldStoreEverySubmittedValue_forEachShippedTemplate(String loader, int expectedTemplates) throws IOException {
        String sql = Files.readString(resolveProjectPath(Path.of("release", loader)), StandardCharsets.UTF_8);
        List<String> templates = stringLiterals(sql).stream()
                .filter(literal -> literal.toLowerCase(Locale.ROOT).contains("<input")).toList();
        assertThat(templates).as("eForm templates in %s", loader).hasSize(expectedTemplates);

        for (int t = 0; t < templates.size(); t++) {
            Map<String, Submitted> submission = submissionFor(Jsoup.parse(templates.get(t)));
            assertThat(submission).as("fields of template %d in %s", t + 1, loader).isNotEmpty();
            ArrayList<String> names = new ArrayList<>(submission.keySet());
            ArrayList<String> values = new ArrayList<>();
            for (Submitted submitted : submission.values()) {
                values.add(submitted.value());
            }
            EForm form = new EForm();
            form.setFormHtml(templates.get(t));

            form.setValues(names, values);

            Document saved = Jsoup.parse(form.getFormHtml());
            Map<String, Element> firstByName = new LinkedHashMap<>();
            for (Element control : saved.select("input[name], textarea[name], select[name]")) {
                firstByName.putIfAbsent(control.attr("name"), control);
            }
            List<String> notStored = new ArrayList<>();
            submission.forEach((name, submitted) -> {
                if (!holds(saved, firstByName.get(name), name, submitted)) {
                    notStored.add(name + " (" + submitted.kind() + ")");
                }
            });
            assertThat(notStored).as("submitted fields missing from saved template %d of %s", t + 1, loader).isEmpty();
        }
    }

    /**
     * {@code eform_values}, the chart templates and the eForm reports keep one value per name, so two
     * boxes that share one cannot be told apart there, whatever the saved form shows.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("shippedLoaders")
    @DisplayName("should give every checkbox of a shipped eForm its own name and id")
    void shouldNameEveryCheckboxOnce_forEachShippedTemplate(String loader, int expectedTemplates) throws IOException {
        String sql = Files.readString(resolveProjectPath(Path.of("release", loader)), StandardCharsets.UTF_8);
        for (String template : stringLiterals(sql).stream()
                .filter(literal -> literal.toLowerCase(Locale.ROOT).contains("<input")).toList()) {
            Document form = Jsoup.parse(template);
            assertThat(repeated(form.select("input[type=checkbox][name]").eachAttr("name"))).as("names").isEmpty();
            assertThat(repeated(form.select("input[type=checkbox][id]").eachAttr("id"))).as("ids").isEmpty();
        }
    }

    private static List<String> repeated(List<String> values) {
        Set<String> seen = new HashSet<>();
        return values.stream().filter(value -> !seen.add(value)).toList();
    }

    @Test
    @DisplayName("should keep the two copies of the Rourke loader the same")
    void shouldShipOneRourkeTemplate_forBothLoaders() throws IOException {
        assertThat(resolveProjectPath(Path.of("release", "RourkeEformNational.sql")))
                .hasSameBinaryContentAs(resolveProjectPath(Path.of("release", "RourkeEform.sql")));
    }

    /** What a browser sends for one field name. */
    private record Submitted(String kind, String value) {
    }

    /**
     * A submission that changes every field: every text field typed in (every fifth one cleared),
     * every other checkbox ticked, the last radio of each group and the last option of each select
     * chosen. Field names are the template's own; the values are placeholders.
     */
    private static Map<String, Submitted> submissionFor(Document template) {
        Map<String, Submitted> submission = new LinkedHashMap<>();
        int position = 0;
        for (Element control : template.select("input[name], textarea[name], select[name]")) {
            String name = control.attr("name");
            if (name.isBlank() || control.hasAttr("disabled")) {
                continue;
            }
            position++;
            String kind = control.normalName().equals("input")
                    ? (control.hasAttr("type") ? control.attr("type").toLowerCase(Locale.ROOT) : "text")
                    : control.normalName();
            if (NOT_SUBMITTED.contains(kind)) {
                continue;
            }
            switch (kind) {
                case "checkbox" -> {
                    if (position % 2 == 1) {
                        submission.putIfAbsent(name, new Submitted(kind, control.hasAttr("value") ? control.attr("value") : "on"));
                    }
                }
                case "radio" -> submission.put(name, new Submitted(kind, control.attr("value")));
                case "select" -> {
                    Element option = control.select("option").last();
                    if (option != null) {
                        submission.putIfAbsent(name,
                                new Submitted(kind, option.hasAttr("value") ? option.attr("value") : option.text()));
                    }
                }
                case "textarea" -> submission.putIfAbsent(name, new Submitted(kind, "typed " + position));
                default -> submission.putIfAbsent(name, new Submitted(kind, position % 5 == 0 ? "" : "v" + position));
            }
        }
        return submission;
    }

    private static boolean holds(Document saved, Element field, String name, Submitted submitted) {
        if (field == null) {
            return false;
        }
        return switch (submitted.kind()) {
            case "checkbox" -> field.hasAttr("checked");
            case "radio" -> saved.select("input[type=radio][checked]").stream()
                    .anyMatch(radio -> name.equals(radio.attr("name")) && submitted.value().equals(radio.attr("value")));
            case "select" -> field.select("option[selected]").stream()
                    .anyMatch(option -> submitted.value().equals(option.hasAttr("value") ? option.attr("value") : option.text()));
            case "textarea" -> submitted.value().equals(field.wholeText());
            default -> submitted.value().equals(field.attr("value"));
        };
    }

    /**
     * The string literals of a MySQL script, unescaped: backslash escapes and doubled quotes, which
     * is all these loaders use. A {@code --} comment line is skipped, since it may hold an
     * apostrophe.
     */
    private static List<String> stringLiterals(String sql) {
        List<String> literals = new ArrayList<>();
        int i = 0;
        while (i < sql.length()) {
            char c = sql.charAt(i);
            if (c == '-' && sql.startsWith("-- ", i)) {
                int end = sql.indexOf('\n', i);
                i = end < 0 ? sql.length() : end + 1;
                continue;
            }
            if (c != '\'') {
                i++;
                continue;
            }
            StringBuilder literal = new StringBuilder();
            i++;
            while (i < sql.length()) {
                char ch = sql.charAt(i++);
                if (ch == '\\' && i < sql.length()) {
                    char escaped = sql.charAt(i++);
                    literal.append(switch (escaped) {
                        case 'n' -> '\n';
                        case 'r' -> '\r';
                        case 't' -> '\t';
                        case '0' -> '\0';
                        default -> escaped;
                    });
                } else if (ch == '\'') {
                    if (i < sql.length() && sql.charAt(i) == '\'') {
                        literal.append('\'');
                        i++;
                    } else {
                        break;
                    }
                } else {
                    literal.append(ch);
                }
            }
            literals.add(literal.toString());
        }
        return literals;
    }

    private static Path resolveProjectPath(Path relativePath) {
        Path current = Path.of(System.getProperty(
                "maven.multiModuleProjectDirectory",
                System.getProperty("user.dir"))).toAbsolutePath();
        while (current != null) {
            Path candidate = current.resolve(relativePath);
            if (Files.exists(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        return relativePath;
    }
}
