/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The bundle's list-item wrapper is removed; the user-supplied text inside it is left for encoding. */
@Tag("unit")
@Tag("security")
@DisplayName("ActionMessageText")
class ActionMessageTextUnitTest {

    @Test
    void shouldRemoveTheBundleListItem_whenTheWholeMessageIsWrapped() {
        assertThat(ActionMessageText.withoutListItem("<li>Display name is invalid</li>"))
                .isEqualTo("Display name is invalid");
        assertThat(ActionMessageText.withoutListItem("  <LI>Type cannot be more than 255 characters</LI>\n"))
                .isEqualTo("Type cannot be more than 255 characters");
    }

    @Test
    void shouldKeepTypedMarkupForTheEncoder_whenTheArgumentContainsTags() {
        String message = "<li>The display name <img src=x onerror=alert(1)> (no matching measurement type found) is invalid</li>";

        String text = ActionMessageText.withoutListItem(message);

        assertThat(text).isEqualTo("The display name <img src=x onerror=alert(1)> (no matching measurement type found) is invalid");
        assertThat(SafeEncode.forHtmlContent(text)).doesNotContain("<img").contains("&lt;img");
    }

    @Test
    void shouldReturnTheMessageUnchanged_whenItHasNoWrapper() {
        assertThat(ActionMessageText.withoutListItem("Saved")).isEqualTo("Saved");
        assertThat(ActionMessageText.withoutListItem("<li>only an opening tag")).isEqualTo("<li>only an opening tag");
    }

    @Test
    void shouldReturnEmptyText_forNull() {
        assertThat(ActionMessageText.withoutListItem(null)).isEmpty();
    }
}
