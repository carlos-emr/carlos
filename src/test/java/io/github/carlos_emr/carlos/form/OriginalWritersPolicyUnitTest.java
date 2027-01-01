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
package io.github.carlos_emr.carlos.form;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Finds what stores rows for the original forms, so that a new writer cannot go past {@link OriginalFormTable} unnoticed.
 * {@code OriginalWritersMariaDbIntegrationTest} shows for each of them that nothing is stored when it must not be.
 */
@Tag("unit")
@DisplayName("Writers of the original forms")
class OriginalWritersPolicyUnitTest {
    private static final Path SOURCES = Path.of("src/main/java/io/github/carlos_emr/carlos");
    private static final Pattern STORES = Pattern.compile("\\.(persist|merge|saveEntity|saveOrUpdate|batchPersist\\w*|insertImportedRow|insertRow)\\(|new WCB\\(\\)");
    /** Files with such a statement that add no record of a form, or leave the question to the one class that calls them. */
    private static final Map<String, String> REVIEWED = Map.of(
            "commn/dao/forms/Rourke2017Dao.java", "locks and checks the chart in LegacyRourkeRevision before saving",
            "form/ClinicalFormService.java", "only persists through ClinicalFormDao, which checks the mapped table",
            "form/service/EncounterFormMenuPersister.java", "changes the list of forms",
            "form/service/RhImmuneGlobulinPersister.java", "writes the pregnancy and measurements; its form goes through FrmRecordHelp",
            "form/pageUtil/MeasurementFormSaveService.java", "writes measurements; its form goes through FrmRecordHelp",
            "commn/dao/forms/RehabStudyFormDao.java", "is called by RehabStudyFormService, which asks",
            "billings/ca/bc/pageUtil/WCBForm.java", "fills an empty page");

    @Test
    void shouldAskBeforeItStores_forEveryWriterOfAForm() throws IOException {
        var writers = new TreeSet<String>();
        assertThat(Files.readString(SOURCES.resolve("form/Rourke2009ChoiceHistory.java"))).contains(".requireWritable(");
        assertThat(Files.readString(SOURCES.resolve("commn/dao/forms/Rourke2017Dao.java"))).contains("LegacyRourkeRevision.lock2017(");
        for (String directory : new String[] {"form", "commn/dao/forms", "billings/ca/bc/pageUtil", "billings/ca/bc/wcb"}) {
            try (var files = Files.walk(SOURCES.resolve(directory))) {
                for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                    String name = SOURCES.relativize(file).toString().replace('\\', '/');
                    if (name.startsWith("form/engine/")) continue;
                    String source = Files.readString(file);
                    // The pages of a claim store the claim. Only the report is a form.
                    if (directory.startsWith("billings") ? !source.contains("new WCB()") : !STORES.matcher(source).find()) continue;
                    if (!source.contains(".requireWritable(")) writers.add(name);
                }
            }
        }

        assertThat(writers).isEqualTo(new TreeSet<>(REVIEWED.keySet()));
    }

    /** Nobody else calls the two methods that store without a question of their own. */
    @Test
    void shouldHaveOneCaller_forEachUnguardedMethod() throws IOException {
        var callers = new TreeSet<String>();
        try (var files = Files.walk(SOURCES)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                String source = Files.readString(file);
                if (source.contains(".insertImportedRow(") || source.contains("RehabStudyFormDao ")) callers.add(file.getFileName().toString());
            }
        }

        assertThat(callers).containsExactlyInAnyOrder("FormXmlImportService.java", "RehabStudyFormService.java", "RehabStudyFormDao.java");
    }
}
