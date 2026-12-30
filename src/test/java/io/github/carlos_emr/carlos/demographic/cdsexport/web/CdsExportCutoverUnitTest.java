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
package io.github.carlos_emr.carlos.demographic.cdsexport.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

/** The release must expose only the current chart and installed-form exporters. */
class CdsExportCutoverUnitTest {
    private static final Path WEB = Path.of("src/main/webapp/WEB-INF");
    private static final String OLD_CHART = "demographic/DemographicExport";
    private static final String OLD_FORM = "demographic/eRourkeExport";

    @Test
    void shouldRegisterOnlyCurrentExports_inTheActionMappings() throws IOException {
        var classes = WEB.resolve("classes");
        assertThat(Files.readString(classes.resolve("struts-demographic.xml")))
                .containsOnlyOnce("name=\"form/cdsExport\"")
                .containsOnlyOnce("name=\"form/cdsExportSubmit\"");
        assertThat(Files.readString(classes.resolve("struts-form.xml")))
                .containsOnlyOnce("name=\"form/exportForms\"");
        try (var configs = Files.newDirectoryStream(classes, "struts*.xml")) {
            for (var config : configs) {
                assertThat(Files.readString(config)).as(config.toString())
                        .doesNotContain(OLD_CHART, OLD_FORM, "DemographicExportAction42Action", "RourkeExport2Action");
            }
        }
    }

    @Test
    void shouldOfferBothReplacements_inEachAdministrationMenu() throws IOException {
        for (var menu : List.of("admin/admin.jsp", "administration/leftNav.jspf")) {
            assertThat(Files.readString(WEB.resolve("jsp").resolve(menu))).as(menu)
                    .containsOnlyOnce("/form/cdsExport\"")
                    .containsOnlyOnce("/form/exportForms\"")
                    .doesNotContain(OLD_CHART, OLD_FORM);
        }
    }

    @Test
    void shouldNeverFallBackToAnOldExport_onEitherPatientPage() throws IOException {
        for (var page : List.of("edit.jsp", "edit-form-clinical.jsp")) {
            assertThat(Files.readString(WEB.resolve("jsp/demographic").resolve(page))).as(page)
                    .contains("CdsExportWebService.maySubmitFromChart(", "/form/cdsExport#patient=")
                    .doesNotContain(OLD_CHART, OLD_FORM);
        }
    }

    @Test
    void shouldRemoveRetiredViews_andCompiledActions() {
        for (var view : List.of("demographicExport.jsp", "rourkeExport.jsp")) {
            assertThat(WEB.resolve("jsp/demographic").resolve(view)).doesNotExist();
        }
        for (var action : List.of("DemographicExportAction42Action", "RourkeExport2Action")) {
            String resource = "io/github/carlos_emr/carlos/demographic/pageUtil/" + action + ".class";
            assertThat(getClass().getClassLoader().getResource(resource)).as(action).isNull();
        }
    }

    @Test
    void shouldRemoveTheRetiredEncryptionSetting_fromTheApplicationDefaults() throws IOException {
        assertThat(Files.readString(Path.of("src/main/resources/carlos.properties")))
                .doesNotContain("demographic.export.encryptedOnly");
    }

    @Test
    void shouldExcludeRetiredXmlBindings_fromTheBuildAndLocalRepository() throws IOException {
        assertThat(Files.readString(Path.of("pom.xml"))).doesNotContainPattern("<groupId>\\s*cds\\s*</groupId>");
        assertThat(Files.readString(Path.of("dependencies-lock.json")))
                .doesNotContainPattern("\"groupId\"\\s*:\\s*\"cds\"");
        var repo = Path.of("local_repo/cds");
        if (Files.exists(repo)) {
            try (var paths = Files.walk(repo)) {
                assertThat(paths.filter(Files::isRegularFile)).isEmpty();
            }
        }
    }
}
