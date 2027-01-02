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
package io.github.carlos_emr.carlos.report.letter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Architecture guardrails for patient letter templates: JasperReports must never appear anywhere in
 * the letter template, listing, upload, download, preview, or generation classes.
 *
 * @since 2026-12-04
 */
@Tag("unit")
@Tag("report")
@DisplayName("Patient letter architecture")
class PatientLetterArchitectureUnitTest {

    private static final Path PROJECT_ROOT = Path.of(System.getProperty("basedir", "."));
    private static final Path LETTER_PACKAGE = PROJECT_ROOT.resolve(
            "src/main/java/io/github/carlos_emr/carlos/report/letter");
    private static final Path PAGE_UTIL = PROJECT_ROOT.resolve(
            "src/main/java/io/github/carlos_emr/carlos/report/pageUtil");
    private static final Path REPORT_DATA = PROJECT_ROOT.resolve(
            "src/main/java/io/github/carlos_emr/carlos/report/data");

    private static List<Path> letterClassFiles() throws IOException {
        List<Path> files = new ArrayList<>();
        if (Files.isDirectory(LETTER_PACKAGE)) {
            try (Stream<Path> walk = Files.walk(LETTER_PACKAGE)) {
                walk.filter(Files::isRegularFile)
                        .filter(p -> p.getFileName().toString().endsWith(".java"))
                        .sorted()
                        .forEach(files::add);
            }
        }
        files.add(REPORT_DATA.resolve("PatientLetterBatchService.java"));
        if (Files.isDirectory(PAGE_UTIL)) {
            try (Stream<Path> list = Files.list(PAGE_UTIL)) {
                list.filter(Files::isRegularFile)
                        .filter(p -> {
                            String name = p.getFileName().toString();
                            return name.contains("PatientLetter") && name.endsWith(".java");
                        })
                        .sorted()
                        .forEach(files::add);
            }
        }
        return files;
    }

    @Test
    void shouldNotReferenceJasperReports_forLetterTemplateClasses() throws IOException {
        List<String> violations = new ArrayList<>();
        List<Path> files = letterClassFiles();
        // The controllers are found by their names: a new way of naming them must not drop them from this check.
        assertThat(files).filteredOn(file -> file.startsWith(PAGE_UTIL)).extracting(file -> file.getFileName().toString())
                .contains("PatientLetterTemplatesController.java", "PatientLettersController.java");
        assertThat(files).contains(LETTER_PACKAGE.resolve("PatientLetterTemplateService.java"));
        for (Path file : files) {
            String source = Files.readString(file, StandardCharsets.UTF_8);
            if (source.contains("net.sf.jasperreports")) {
                violations.add(PROJECT_ROOT.relativize(file).toString());
            }
        }
        assertThat(violations).isEmpty();
    }

    @Test
    void shouldNeverBuildHtmlFromStrings_inLetterHtmlComposer() throws IOException {
        Path composer = LETTER_PACKAGE.resolve("PatientLetterHtmlComposer.java");
        String source = Files.readString(composer, StandardCharsets.UTF_8);
        List<String> forbidden = List.of(
                ".html(", ".append(", ".prepend(", ".before(", ".after(", ".wrap(", "parseBodyFragment");
        List<String> found = forbidden.stream().filter(source::contains).toList();
        assertThat(found).isEmpty();
    }
}
