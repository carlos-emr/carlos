/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.method.support.ModelAndViewContainer;

/** What the two resolvers of CARLOS say when Spring calls them without what they need. */
@Tag("unit")
@DisplayName("Arguments made by CARLOS")
class ArgumentResolversUnitTest {

    private final ServletWebRequest request = new ServletWebRequest(new MockHttpServletRequest());

    @Test
    @DisplayName("should put new messages into the model of the page")
    void shouldPublishMessages_inModel() {
        ModelAndViewContainer answer = new ModelAndViewContainer();

        Object messages = new PageMessagesArgumentResolver(PageTexts.load()).resolveArgument(null, answer, request, null);

        assertThat(messages).isInstanceOf(PageMessages.class);
        assertThat(answer.getModel()).containsKeys("actionErrors", "actionMessages", "fieldErrors");
    }

    @Test
    @DisplayName("should not lose messages where there is no model to show them")
    void shouldFail_withoutModel() {
        assertThatIllegalStateException().isThrownBy(() ->
                new PageMessagesArgumentResolver(PageTexts.load()).resolveArgument(null, null, request, null))
                .withMessageContaining("PageMessages");
    }

    @Test
    @DisplayName("should not take a request of another kind for one without a user")
    void shouldFail_withoutServletRequest() {
        assertThatIllegalStateException().isThrownBy(() ->
                new SignedInUserArgumentResolver().resolveArgument(null, null, mock(NativeWebRequest.class), null))
                .withMessageContaining("LoggedInInfo");
    }
}
