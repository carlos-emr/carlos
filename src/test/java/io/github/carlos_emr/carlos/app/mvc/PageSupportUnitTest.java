/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

/** Messages and translated texts of a controller. */
@Tag("unit")
@DisplayName("Page support")
class PageSupportUnitTest {

    private final PageSupport page = new PageSupport();

    @Test
    @DisplayName("should collect messages in their order")
    void shouldCollectMessages_byKind() {
        assertThat(page.hasErrors()).isFalse();
        page.addActionMessage("note");
        assertThat(page.hasErrors()).isFalse();
        page.addFieldError("name", "missing");
        page.addFieldError("name", "wrong");
        assertThat(page.hasActionErrors()).isFalse();
        assertThat(page.hasErrors()).isTrue();
        page.addActionError("first");
        page.addActionError("second");

        assertThat(page.hasActionErrors()).isTrue();
        assertThat(page.getActionErrors()).containsExactly("first", "second");
        assertThat(page.getActionMessages()).containsExactly("note");
        assertThat(page.getFieldErrors()).isEqualTo(Map.of("name", List.of("missing", "wrong")));
    }

    @Test
    @DisplayName("should hand out copies")
    void shouldHandOutCopies_ofMessages() {
        page.getActionErrors().add("lost");

        assertThat(page.getActionErrors()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"en|The file \"FAKE.txt\" is empty.", "en-CA|The file \"FAKE.txt\" is empty.",
            "fr-CA|Le fichier \u00ab FAKE.txt \u00bb est vide.", "pt-BR|O arquivo \"FAKE.txt\" est\u00e1 vazio."})
    @DisplayName("should use the language of the page request")
    void shouldTranslate_forLanguageOfRequest(String language, String expected) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addPreferredLocale(Locale.forLanguageTag(language));
        try (PageRequestContext context = PageRequestContext.open(request, new MockHttpServletResponse(), null)) {
            assertThat(page.getText("upload.refused.emptyFile", List.of("FAKE.txt"))).isEqualTo(expected);
            assertThat(page.getText("upload.refused.emptyFile", new String[] {"FAKE.txt"})).isEqualTo(expected);

            context.language(Locale.FRENCH);
            assertThat(page.getText("upload.refused.unreadable")).startsWith("Les fichiers n'ont pas");
        }
    }

    @Test
    @DisplayName("should fall back to the key or the given text")
    void shouldFallBack_forUnknownKey() {
        assertThat(page.getText("no.such.key")).isEqualTo("no.such.key");
        assertThat(page.getText("no.such.key", "It''s missing")).isEqualTo("It's missing");
        assertThat(page.getText("no.such.key", List.of("argument"))).isEqualTo("no.such.key");
    }

    @Test
    @DisplayName("should accept a missing argument")
    void shouldTranslate_withoutArgument() {
        try (PageRequestContext context =
                     PageRequestContext.open(new MockHttpServletRequest(), new MockHttpServletResponse(), null)) {
            context.language(Locale.ENGLISH);
            assertThat(page.getText("upload.refused.emptyFile")).isEqualTo("The file \"{0}\" is empty.");
            assertThat(page.getText("upload.refused.emptyFile", Arrays.asList((Object) null)))
                    .isEqualTo("The file \"null\" is empty.");
        }
    }

    @Test
    @DisplayName("should go on working in a partial mock, whose fields are never set")
    void shouldCollectMessages_inPartialMock() {
        PageSupport mock = org.mockito.Mockito.mock(PageSupport.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        mock.addActionError("first");

        assertThat(mock.getActionErrors()).containsExactly("first");
    }
}
