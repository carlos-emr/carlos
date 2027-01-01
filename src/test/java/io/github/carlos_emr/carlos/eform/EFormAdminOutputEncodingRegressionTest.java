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
package io.github.carlos_emr.carlos.eform;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the output encoding of administrator-entered names on the eForm administration screens
 * (issue #4184, finding 121).
 *
 * @since 2026-10-19
 */
@DisplayName("eForm administration output encoding")
@Tag("unit")
@Tag("eform")
@Tag("security")
class EFormAdminOutputEncodingRegressionTest {

    private static final String JSP_DIR = "src/main/webapp/WEB-INF/jsp/eform/";
    private static final Path FOOTER_JS = Path.of("src/main/webapp/js/eform/eformAdminFooter.js");

    private static String read(String relative) throws IOException {
        return Files.readString(Path.of(JSP_DIR + relative), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("should encode role names in the upload form's role select for attribute and body")
    void shouldEncodeRoleNames_inUploadRoleSelect() throws IOException {
        String upload = read("partials/upload.jsp");

        assertThat(upload)
                .doesNotContain("<%=roleList.get(i) %>")
                .contains("<option value=\"<%= io.github.carlos_emr.carlos.utility.SafeEncode"
                        + ".forHtmlAttribute(roleList.get(i)) %>\">")
                .contains("SafeEncode.forHtmlContent(roleList.get(i))");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"efmmanageindependent.jsp", "efmmanageindependentdeleted.jsp"})
    @DisplayName("should encode patient-independent instance names and subjects")
    void shouldEncodeIndependentInstanceNames_forCurrentAndDeletedLists(String jsp) throws IOException {
        String page = read(jsp);

        assertThat(page)
                .doesNotContain("<%=curform.get(\"formName\")%>")
                .doesNotContain("<%=curform.get(\"formSubject\")%>")
                .contains("<carlos:encode value=\"${curform.formName}\"/>")
                .contains("<carlos:encode value=\"${curform.formSubject}\"/>");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"efmmanageindependent.jsp", "efmmanageindependentdeleted.jsp"})
    @DisplayName("should encode the saving provider's stored name on the patient-independent lists")
    void shouldEncodeProviderName_forCurrentAndDeletedIndependentLists(String jsp) throws IOException {
        String page = read(jsp);

        assertThat(page)
                .doesNotContain("<%=providerDao.getProviderNameLastFirst((String) curform.get(\"providerNo\"))%>")
                .contains("<carlos:encode value=\"${curform.providerName}\"/>");
    }

    @Test
    @DisplayName("should render group delete confirmations with DOM text nodes and attribute encoding")
    void shouldRenderConfirmModalSafely_forGroupDelete() throws IOException {
        String groups = read("efmmanageformgroups.jsp");
        String footerJs = Files.readString(FOOTER_JS, StandardCharsets.UTF_8);

        assertThat(footerJs)
                .doesNotContain(".html(")
                .contains("strong.textContent = anchor.dataset.confirmSubject;");
        assertThat(groups)
                .contains("data-confirm-subject=\"${carlos:forHtmlAttribute(group.groupName)}\"")
                .doesNotContain("data-confirm=\"<i");
    }
}
