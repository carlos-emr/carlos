/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import io.github.carlos_emr.carlos.app.mvc.form.FormShape;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The form fields every page controller takes and the values it hands to its pages, compared with the
 * recorded list.
 *
 * <p>Both fail in silence: a posted value without a {@code @FormField} mark is dropped, and a page shows
 * nothing for a value without {@code @PageAttribute}. A change is made on purpose: run this test with
 * {@code -Dcarlos.updateRouteSnapshot=true} and commit the list together with the change.</p>
 *
 * @since 2026-12-29
 */
@Tag("unit")
@DisplayName("Form fields and page values")
class PageDataUnitTest {

    private static final Path LIST = Path.of("src/test/resources/mvc/page-data.tsv");

    @Test
    @DisplayName("should match the recorded list")
    void shouldMatchRecordedList_forEveryController() throws IOException {
        List<String> rows = rows();
        List<String> recorded = Files.readAllLines(LIST);
        List<String> introduction = recorded.stream().takeWhile(line -> line.startsWith("#")).toList();
        if (Boolean.getBoolean("carlos.updateRouteSnapshot")) {
            List<String> list = new ArrayList<>(introduction);
            list.addAll(rows);
            Files.write(LIST, list);
        }

        assertThat(recorded.subList(introduction.size(), recorded.size())).containsExactlyElementsOf(rows);
    }

    private static List<String> rows() {
        List<String> rows = new ArrayList<>();
        for (Class<?> controller : PageControllers.all()) {
            Map<String, Class<?>> names = FormShape.of(controller).names();
            TreeSet<String> takes = new TreeSet<>();
            names.forEach((name, type) -> {
                boolean otherCase = Character.isUpperCase(name.charAt(0))
                        && names.containsKey(Character.toLowerCase(name.charAt(0)) + name.substring(1));
                if (!otherCase) {
                    takes.add(name + ":" + type.getSimpleName());
                }
            });
            TreeSet<String> gives = new TreeSet<>(PageAttributes.names(controller));
            if (!takes.isEmpty() || !gives.isEmpty()) {
                rows.add(String.join("\t", controller.getName(), joined(takes), joined(gives)));
            }
        }
        return rows;
    }

    private static String joined(TreeSet<String> names) {
        return names.isEmpty() ? "-" : String.join(" ", names);
    }
}
