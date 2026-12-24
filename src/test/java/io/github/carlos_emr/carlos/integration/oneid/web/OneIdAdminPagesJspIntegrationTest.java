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
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What the ONE ID administration pages show after a posted value was refused.
 * The real pages are compiled and rendered. FAKE data only.
 */
@Tag("integration")
@Tag("oneid")
@DisplayName("ONE ID administration pages: refusals")
class OneIdAdminPagesJspIntegrationTest {

    private static final String UAO = "/WEB-INF/jsp/admin/oneid/uao.jsp";
    private static final String RECOVERY = "/WEB-INF/jsp/admin/oneid/recovery.jsp";
    private static final List<String> LANGUAGES = List.of("en", "fr", "es", "pl", "pt-BR");

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void start() throws Exception {
        server = JspRenderServer.builder(directory).jsp(UAO, RECOVERY).start();
    }

    @AfterAll
    static void stop() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"providerUnknown", "uaoUpiTooLong", "friendlyNameTooLong", "assignmentNotFound"})
    @DisplayName("should say in the administrator's language why an assignment was refused")
    void shouldSayWhyTheAssignmentWasRefused_forEachLanguage(String error) throws Exception {
        assertExplainedInEveryLanguage(UAO, "oneIdUaoErrorKey", "oneid.admin.uao.error." + error);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"noLink", "refused"})
    @DisplayName("should say in the operator's language why a link was not removed")
    void shouldSayWhyTheLinkWasNotRemoved_forEachLanguage(String error) throws Exception {
        assertExplainedInEveryLanguage(RECOVERY, "oneIdRecoveryErrorKey", "oneid.admin.recovery.unlink." + error);
    }

    private static void assertExplainedInEveryLanguage(String page, String attribute, String key) throws Exception {
        Set<String> texts = new HashSet<>();
        for (String language : LANGUAGES) {
            Document html = server.request(page).header("Accept-Language", language)
                    .render(request -> request.setAttribute(attribute, key)).assertOk().document();
            assertThat(html.select(".alert-danger[role=alert]")).as(language).hasSize(1);
            String text = html.selectFirst(".alert-danger").text();
            assertThat(text).as(language).isNotBlank().doesNotContain("???");
            texts.add(text);
        }
        assertThat(texts).as("one translation for each language").hasSameSizeAs(LANGUAGES);
    }
}
