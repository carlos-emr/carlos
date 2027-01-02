/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility.tld;

import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockPageContext;
import org.springframework.mock.web.MockServletContext;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What {@link MessageListTag} draws.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@DisplayName("MessageListTag")
class MessageListTagUnitTest {

    @ParameterizedTest
    @NullAndEmptySource
    @DisplayName("should draw nothing at all without messages")
    void shouldDrawNothing_withoutMessages(List<String> messages) throws Exception {
        assertThat(draw(messages, "errorMessage")).isEmpty();
    }

    @Test
    @DisplayName("should list the messages in their order")
    void shouldListMessages_inTheirOrder() throws Exception {
        assertThat(draw(List.of("First", "Second"), "alert alert-danger")).isEqualToIgnoringNewLines(
                "<ul class=\"alert alert-danger\"><li><span>First</span></li><li><span>Second</span></li></ul>");
    }

    @Test
    @DisplayName("should show markup in a message as text")
    void shouldEncodeMessages_withMarkup() throws Exception {
        assertThat(draw(List.of("\"<b>FAKE</b>\" & co"), "errorMessage"))
                .contains("<li><span>\"&lt;b&gt;FAKE&lt;/b&gt;\" &amp; co</span></li>");
    }

    @Test
    @DisplayName("should show an empty entry for a missing text")
    void shouldShowEmptyEntry_forMissingText() throws Exception {
        assertThat(draw(Arrays.asList("First", null), "errorMessage"))
                .contains("<li><span></span></li>").doesNotContain("null");
    }

    @Test
    @DisplayName("should list the errors of the fields after the others")
    void shouldListFieldErrors_inTheSameList() throws Exception {
        Map<String, List<String>> fields = new LinkedHashMap<>();
        fields.put("name", List.of("<b>Name</b>"));
        fields.put("rows", List.of("Rows", "Too many"));

        assertThat(draw(List.of("General"), fields, "errorMessage")).isEqualToIgnoringNewLines("<ul class=\"errorMessage\">"
                + "<li><span>General</span></li><li><span>&lt;b&gt;Name&lt;/b&gt;</span></li><li><span>Rows</span></li>"
                + "<li><span>Too many</span></li></ul>");
        assertThat(draw(null, fields, "errorMessage")).startsWith("<ul class=\"errorMessage\"><li><span>&lt;b&gt;Name");
        assertThat(draw(null, Map.of(), "errorMessage")).isEmpty();
    }

    private static String draw(Collection<String> messages, String cssClass) throws Exception {
        return draw(messages, null, cssClass);
    }

    private static String draw(Collection<String> messages, Map<String, List<String>> fields, String cssClass)
            throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockPageContext page = new MockPageContext(new MockServletContext(), new MockHttpServletRequest(), response);
        MessageListTag tag = new MessageListTag();
        tag.setJspContext(page);
        tag.setValue(messages);
        tag.setFields(fields);
        tag.setCssClass(cssClass);
        tag.doTag();
        page.getOut().flush();
        return response.getContentAsString();
    }
}
