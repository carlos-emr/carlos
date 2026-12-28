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
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.CarlosProperties;
import jakarta.servlet.ServletContext;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.FileSystemResourceLoader;
import org.springframework.mock.web.MockServletContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockPageContext;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("CustomInterfaceTag")
@Tag("unit")
class CustomInterfaceTagUnitTest {

    @Test
    void shouldLoadBillingScriptOnly_whenTheThemeProvidesIt(@TempDir Path webapp) throws Exception {
        var context = new MockServletContext(webapp.toUri().toString(), new FileSystemResourceLoader());
        context.setContextPath("/carlos");
        var page = new MockPageContext(context);
        var tag = new CustomInterfaceTag();
        tag.setPageContext(page);
        tag.setName("default");
        tag.setSection("billing");

        tag.doStartTag();
        assertThat(page.getContentAsString()).isEmpty();

        Path theme = Files.createDirectories(webapp.resolve("js/custom/default"));
        Files.createFile(theme.resolve("billing.js"));
        tag.doStartTag();
        assertThat(page.getContentAsString()).containsOnlyOnce("src=\"/carlos/js/custom/default/billing.js?");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldOmitTheScript_whenTheThemeResourceIsMissingOrInvalid(boolean invalid) throws Exception {
        var context = mock(ServletContext.class);
        String path = "/js/custom/default/billing.js";
        if (invalid) when(context.getResource(path)).thenThrow(new MalformedURLException("unsupported resource path"));
        var tag = new CustomInterfaceTag();
        tag.setSection("billing");
        var page = new MockPageContext(context);
        tag.setPageContext(page);
        try (var properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(mock(CarlosProperties.class));
            assertThat(tag.doStartTag()).isEqualTo(CustomInterfaceTag.SKIP_BODY);
            verify(context).getResource(path);
            assertThat(page.getContentAsString()).isEmpty();
        }
    }

    @Test
    void shouldEncodeCommandParameter_whenAppendingIssueNoteUrl() {
        CustomInterfaceTag tag = new CustomInterfaceTag();
        StringBuilder output = new StringBuilder();

        ReflectionTestUtils.invokeMethod(
                tag, "appendIssueNoteUrl", output, "1&x='", "SocHistory", "socHistoryLabel");

        String expectedCommand = SafeEncode.forJavaScript(SafeEncode.forUriComponent("div1&x='"));
        assertThat(output.toString())
                .contains("&cmd=" + expectedCommand)
                .doesNotContain("&cmd=div1&x='");
    }

    @Test
    void shouldEmitQuotedObjectKey_whenAppendingIssueNoteUrl() {
        CustomInterfaceTag tag = new CustomInterfaceTag();
        StringBuilder output = new StringBuilder();

        ReflectionTestUtils.invokeMethod(
                tag, "appendIssueNoteUrl", output, "R1C1", "SocHistory", "socHistoryLabel");

        // The issueNoteUrls map keys must stay quoted string literals so a
        // metacharacter-bearing position cannot break the object syntax.
        assertThat(output.toString()).startsWith("\"divR1C1\":");
    }

    @Test
    void shouldEscapeObjectKey_whenPositionContainsQuote() {
        CustomInterfaceTag tag = new CustomInterfaceTag();
        StringBuilder output = new StringBuilder();

        ReflectionTestUtils.invokeMethod(
                tag, "appendIssueNoteUrl", output, "R1\"C1", "SocHistory", "socHistoryLabel");

        assertThat(output.toString())
                .startsWith("\"div" + SafeEncode.forJavaScript("R1\"C1") + "\":")
                .doesNotContain("div" + "R1\"C1");
    }
}
