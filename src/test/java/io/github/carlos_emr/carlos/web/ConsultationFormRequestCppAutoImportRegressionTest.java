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
package io.github.carlos_emr.carlos.web;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Source regression coverage for CPP auto-import in consultation requests.
 *
 * @since 2026-05-30
 */
@DisplayName("Consultation request CPP auto-import")
@Tag("unit")
@Tag("web")
@Tag("regression")
class ConsultationFormRequestCppAutoImportRegressionTest {
    private static final String BASEDIR_PROPERTY = "basedir";
    private static final Path JSP_ROOT = resolveProjectPath(Path.of("src/main/webapp/WEB-INF/jsp"));
    private static final Path JS_ROOT = resolveProjectPath(Path.of("src/main/webapp/js"));
    private static final Path JAVA_ROOT = resolveProjectPath(Path.of("src/main/java"));
    private static final Path RESOURCES_ROOT = resolveProjectPath(Path.of("src/main/resources"));
    private static final String ASSEMBLER_PATH =
            "io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/CarlosConsultationFormRequestViewModelAssembler.java";
    private static final String REQUEST_JS_PATH = "encounter/carlosConsultationFormRequest.js";

    @Test
    @DisplayName("should gate every CPP auto-import section with independent properties")
    void shouldGateEveryCppAutoImportSection_withIndependentProperties() throws Exception {
        String assembler = Files.readString(JAVA_ROOT.resolve(ASSEMBLER_PATH));

        assertThat(assembler)
                .contains("CONSULTATION_AUTO_INCLUDE_PAST_MEDICAL_HISTORY")
                .contains("CONSULTATION_AUTO_INCLUDE_SOCIAL_HISTORY")
                .contains("CONSULTATION_AUTO_INCLUDE_FAMILY_HISTORY")
                .contains("CONSULTATION_AUTO_INCLUDE_ONGOING_CONCERNS")
                .contains("CONSULTATION_AUTO_INCLUDE_REMINDERS")
                .contains("props.getProperty(\"CONSULTATION_AUTO_INCLUDE_PAST_MEDICAL_HISTORY\", \"false\")")
                .contains("props.getProperty(\"CONSULTATION_AUTO_INCLUDE_SOCIAL_HISTORY\", \"false\")")
                .contains("props.getProperty(\"CONSULTATION_AUTO_INCLUDE_FAMILY_HISTORY\", \"false\")")
                .contains("props.getProperty(\"CONSULTATION_AUTO_INCLUDE_ONGOING_CONCERNS\", \"false\")")
                .contains("props.getProperty(\"CONSULTATION_AUTO_INCLUDE_REMINDERS\", \"false\")")
                .contains("new AutoImportSection(\"MedHistory\", \"Past Medical History\")")
                .contains("new AutoImportSection(\"SocHistory\", \"Social History\")")
                .contains("new AutoImportSection(\"FamHistory\", \"Family History\")")
                .contains("new AutoImportSection(\"Concerns\", \"Ongoing Concerns\")")
                .contains("new AutoImportSection(\"Reminders\", \"Reminders\")");
    }

    @Test
    @DisplayName("should define default CPP auto-import properties in carlos.properties")
    void shouldDefineDefaultCppAutoImportProperties_inCarlosProperties() throws Exception {
        String properties = Files.readString(RESOURCES_ROOT.resolve("carlos.properties"));

        assertThat(properties)
                .contains("CONSULTATION_AUTO_INCLUDE_PAST_MEDICAL_HISTORY=false")
                .contains("CONSULTATION_AUTO_INCLUDE_SOCIAL_HISTORY=false")
                .contains("CONSULTATION_AUTO_INCLUDE_FAMILY_HISTORY=false")
                .contains("CONSULTATION_AUTO_INCLUDE_ONGOING_CONCERNS=false")
                .contains("CONSULTATION_AUTO_INCLUDE_REMINDERS=false");
    }

    @Test
    @DisplayName("should auto-import CPP sections only on initial new request render")
    void shouldAutoImportCppSections_onlyOnInitialNewRequestRender() throws Exception {
        String assembler = Files.readString(JAVA_ROOT.resolve(ASSEMBLER_PATH));
        String js = Files.readString(JS_ROOT.resolve(REQUEST_JS_PATH));

        assertThat(assembler)
                .contains("if (canWriteConsult && effectiveRequestId == null && demo != null && request.getAttribute(\"validateError\") == null)")
                .contains("autoImportSections = collectAutoImportSections(props);");
        assertThat(js)
                .contains("function autoImportClinicalHistory()")
                .contains("if (settings.readOnlyConsult) return;")
                .contains("const sections = settings.autoImportSections || [];")
                .contains("if (clinicalField && clinicalField.value.trim().length > 0) return;")
                .contains("autoImportClinicalHistory();");
    }

    @Test
    @DisplayName("should format auto-imported CPP sections with editable labels")
    void shouldFormatAutoImportedCppSections_withEditableLabels() throws Exception {
        String js = Files.readString(JS_ROOT.resolve(REQUEST_JS_PATH));

        assertThat(js)
                .contains("function appendAutoImportedClinicalSection(target, label, note)")
                .contains("const section = '**' + label + ':** ' + note.trim();")
                .contains("appendAutoImportedClinicalSection('#clinicalInformation', section.label, payload.note);");
    }

    @Test
    @DisplayName("should prefill other medications from current modern CPP notes")
    void shouldPrefillOtherMedications_fromCurrentModernCppNotes() throws Exception {
        String assembler = Files.readString(JAVA_ROOT.resolve(ASSEMBLER_PATH));
        String jsp = readJsp("encounter/oscarConsultationRequest/ConsultationFormRequest.jsp");

        assertThat(assembler)
                .contains("new CppTextLoader(caseManagementManager, securityInfoManager)")
                .contains(".load(request, user, demo, CaseManagementManager.IssueType.OMEDS)")
                .contains("cppUnavailable = true;")
                .contains("request.setAttribute(\"consultationCppUnavailable\", Boolean.TRUE);")
                .doesNotContain("EctInfo.getFamilyHistory()", "new EctInformation(");
        assertThat(jsp)
                .contains("<c:if test=\"${page.consultationCppUnavailable}\">")
                .contains("encounter.oscarConsultationRequest.cppPrefillUnavailable")
                .doesNotContain("EctInfo.getFamilyHistory()", "new EctInformation(");
    }

    private static String readJsp(String relativePath) throws Exception {
        return Files.readString(JSP_ROOT.resolve(relativePath));
    }

    private static Path resolveProjectPath(Path relativePath) {
        Path current = Path.of(System.getProperty(BASEDIR_PROPERTY, System.getProperty("user.dir")))
                .toAbsolutePath()
                .normalize();
        for (int traversalDepth = 0; current != null && traversalDepth < 6; traversalDepth++) {
            Path candidate = current.resolve(relativePath).normalize();
            if (Files.isRegularFile(candidate) || Files.isDirectory(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Unable to locate " + relativePath + " from "
                + System.getProperty(BASEDIR_PROPERTY, System.getProperty("user.dir")));
    }
}
