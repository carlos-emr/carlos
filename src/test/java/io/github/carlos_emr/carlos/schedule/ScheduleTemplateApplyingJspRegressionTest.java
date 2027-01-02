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
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA
 * 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.schedule;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Locks schedule template UI deletes to the CSRF-protected rendered form.
 *
 * @since 2026-05-19
 */
@DisplayName("Schedule template applying JSP regressions")
@Tag("unit")
@Tag("schedule")
class ScheduleTemplateApplyingJspRegressionTest {

    private static final Path TEMPLATE_APPLYING_JSP =
            projectRoot().resolve("src/main/webapp/WEB-INF/jsp/schedule/scheduletemplateapplying.jsp");
    private static final Path TEMPLATE_APPLYING_JS =
            projectRoot().resolve("src/main/webapp/js/schedule/scheduletemplateapplying.js");
    private static final Path TEMPLATE_APPLYING_ASSEMBLER = projectRoot().resolve(
            "src/main/java/io/github/carlos_emr/carlos/schedule/web/ScheduleTemplateApplyingViewModelAssembler.java");
    private static final Path TEMPLATE_APPLYING_CONTROLLER = projectRoot().resolve(
            "src/main/java/io/github/carlos_emr/carlos/schedule/web/ScheduleTemplateApplyingController.java");
    private static final Pattern POST_SCHEDULE_FORM = Pattern.compile(
            "<form\\s+method=\"post\"\\s+name=\"schedule\"",
            Pattern.CASE_INSENSITIVE);

    @Test
    @DisplayName("delete should reuse the rendered POST form so CSRFGuard can include its token")
    void shouldReuseRenderedPostForm_forDelete() throws IOException {
        String jsp = Files.readString(TEMPLATE_APPLYING_JSP, StandardCharsets.UTF_8);
        String js = Files.readString(TEMPLATE_APPLYING_JS, StandardCharsets.UTF_8);
        String assembler = Files.readString(TEMPLATE_APPLYING_ASSEMBLER, StandardCharsets.UTF_8);

        assertThat(jsp).containsPattern(POST_SCHEDULE_FORM)
                .contains("/js/schedule/scheduletemplateapplying.js")
                .doesNotContain("msgScheduleConflict");
        assertThat(js).contains("const form = document.forms['schedule'];")
                .containsPattern("if \\(!form\\) \\{\\s+return;\\s+\\}")
                .contains("form.method = 'post';")
                .contains("form.action = settings.deleteUrl;")
                .contains("setFormValue(form, 'provider_no', settings.providerNo);")
                .contains("setFormValue(form, 'provider_name', settings.providerName);")
                .contains("setFormValue(form, 'sdate', select.options[select.selectedIndex].value);")
                .doesNotContain("document.createElement('form')");
        assertThat(assembler).contains("contextPath + \"/schedule/TemplatePeriodDelete\"");
    }

    @Test
    @DisplayName("delete helper should update existing named controls before appending hidden inputs")
    void shouldUpdateExistingNamedControls_forDeleteFields() throws IOException {
        String js = Files.readString(TEMPLATE_APPLYING_JS, StandardCharsets.UTF_8);

        assertThat(js).containsPattern("Array\\.prototype\\.slice\\.call\\(form\\.elements\\)")
                .containsPattern("return control\\.name === name;")
                .containsPattern("controls\\[0]\\.value = value;")
                .containsPattern("if \\(controls\\[i]\\.type === 'hidden'\\)");
    }

    @Test
    @DisplayName("page should use the current request locale for the HTML language")
    void shouldUseRequestLocale_forHtmlLanguage() throws IOException {
        String jsp = Files.readString(TEMPLATE_APPLYING_JSP, StandardCharsets.UTF_8);
        String assembler = Files.readString(TEMPLATE_APPLYING_ASSEMBLER, StandardCharsets.UTF_8);

        assertThat(jsp).contains("<html lang=\"${carlos:forHtmlAttribute(page.htmlLang)}\">")
                .doesNotContain("${pageContext.request.locale.language}")
                .doesNotContain("<html lang=\"en\">");
        assertThat(assembler).contains("locale.toLanguageTag()");
    }

    @Test
    void shouldRenderItsOwnProviderAndPublishTheCompletedTemplateSelection() throws IOException {
        String jsp = Files.readString(TEMPLATE_APPLYING_JSP, StandardCharsets.UTF_8);
        String assembler = Files.readString(TEMPLATE_APPLYING_ASSEMBLER, StandardCharsets.UTF_8);
        String controller = Files.readString(TEMPLATE_APPLYING_CONTROLLER, StandardCharsets.UTF_8);

        assertThat(assembler).contains("RscheduleBean rule = new RscheduleBean()",
                "rule.provider_no = providerNo", "if (selectedRule == null)");
        assertThat(controller).contains("ScheduleCalendarCache.selectTemplate(")
                .contains("withTemplateSelection(templateSelection)");
        assertThat(jsp).contains("name=\"templateSelection\"",
                "value=\"${carlos:forHtmlAttribute(page.templateSelection)}\"")
                .doesNotContain("<jsp:useBean")
                .doesNotContain("overlap");
    }

    private static Path projectRoot() {
        return Path.of(System.getProperty(
                "maven.multiModuleProjectDirectory",
                System.getProperty("user.dir")));
    }
}
