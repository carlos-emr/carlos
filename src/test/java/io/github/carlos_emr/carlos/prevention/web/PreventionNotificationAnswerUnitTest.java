/*
 * Copyright (C) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prevention.web;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

/** The numbered fields of the settings page: which prevention an answer is about, and whether it still fits. */
@DisplayName("The answers about the notifications of preventions")
@Tag("unit")
@Tag("prevention")
class PreventionNotificationAnswerUnitTest {

    @Test
    void shouldReadAnAnswerForEachPrevention_byItsPlaceInTheConfiguration() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("onOff0", "FAKE Flu");
        request.addParameter("onOff1", "0");
        request.addParameter("onOff3", "FAKE of an older page");

        List<PreventionNotificationAnswer> answers = PreventionNotificationAnswer.read(request,
                List.of(Map.of("name", "FAKE Flu"), Map.of("name", "FAKE Td"), Map.of("name", "FAKE PAP")));

        assertThat(answers).containsExactly(new PreventionNotificationAnswer("FAKE Flu", "FAKE Flu"),
                new PreventionNotificationAnswer("FAKE Td", "0"), new PreventionNotificationAnswer("FAKE PAP", null));
        assertThat(answers).extracting(PreventionNotificationAnswer::notifies).containsExactly(false, true, false);
        assertThat(answers).extracting(PreventionNotificationAnswer::isValid).containsExactly(true, true, false);
    }

    @Test
    void shouldBeInvalid_whenTheNumberMeansAnotherPrevention() {
        assertThat(new PreventionNotificationAnswer("FAKE Td", "FAKE Flu").isValid()).isFalse();
        assertThat(new PreventionNotificationAnswer("FAKE Td", "").isValid()).isFalse();
    }
}
