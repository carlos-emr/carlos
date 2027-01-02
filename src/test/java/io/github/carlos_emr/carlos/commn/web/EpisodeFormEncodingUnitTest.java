/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.commn.web;

import io.github.carlos_emr.carlos.utility.SafeEncode;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
class EpisodeFormEncodingUnitTest {
    @Test
    void shouldEncodeStoredTextBeforeEmbeddingItInEpisodeEditorJavaScript() throws Exception {
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/episode/episodeForm.jsp"));
        assertThat(jsp)
                .contains("data-saved-coding-system=\"${carlos:forHtmlAttribute(page.codingSystem)}\"")
                .contains("value=\"${carlos:forHtmlAttribute(page.codingSystem)}\"")
                .contains("value=\"${carlos:forHtmlAttribute(page.description)}\"")
                .contains("value=\"${carlos:forHtmlAttribute(page.code)}\"")
                .contains("${page.status eq 'Current' ? 'selected=\"selected\"' : ''}")
                .doesNotContain("<script")
                .doesNotContain("<%=");
        for (String getter : new String[]{"getCode", "getStatus", "getDescription", "getCodingSystem"}) {
            assertThat(jsp).doesNotContain("<%=episode." + getter + "()%>");
        }
        String js = Files.readString(Path.of("src/main/webapp/js/episode/episodeForm.js"));
        assertThat(js)
                .contains("root.dataset.savedCodingSystem")
                .contains("new Option(savedSystem, savedSystem, false, true)");
        String list = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/episode/episodeList.jsp"));
        assertThat(list)
                .contains("${carlos:forUriComponent(row.id)}")
                .contains("<carlos:encode value=\"${row.description}\"/>")
                .contains("<carlos:encode value=\"${row.startDate}\"/>")
                .contains("<carlos:encode value=\"${row.endDate}\"/>")
                .contains("<carlos:encode value=\"${row.code}\"/>")
                .contains("<carlos:encode value=\"${row.codingSystem}\"/>")
                .contains("<carlos:encode value=\"${row.status}\"/>")
                .doesNotContain("<%=episode.getDescription() %>")
                .doesNotContain("<%=");
    }

    @ParameterizedTest
    @ValueSource(strings = {"O'Neil follow-up", "');window.__episodePayloadExecuted=1;//",
            "</script><script>window.__episodePayloadExecuted=2</script>", "first\r\nsecond\u2028third\u2029fourth"})
    void shouldKeepStoredEpisodeTextWithinItsJavaScriptString(String value) {
        String encoded = SafeEncode.forJavaScript(value);
        assertThat(encoded).doesNotContain("'", "</script", "\r", "\n", "\u2028", "\u2029");
    }
}
