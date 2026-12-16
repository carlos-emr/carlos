/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendOpener.Stage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Which signed refusals close the upload request they answered (issue #282, point 8 of the request window). */
@Tag("unit")
@Tag("patient-portal")
class PortalMyCarlosSendRefusalUnitTest {
    private static final JsonNode FIXTURE = fixture();

    private static JsonNode fixture() {
        try (var input = PortalMyCarlosSendRefusalUnitTest.class.getResourceAsStream("/mycarlos/send-contract-v1.json")) {
            if (input == null) {
                throw new IllegalStateException("shared send fixture is not installed");
            }
            return new ObjectMapper().readTree(input);
        } catch (IOException unreadable) {
            throw new IllegalStateException("shared send fixture is unreadable", unreadable);
        }
    }

    private static List<String> list(String name) {
        List<String> out = new ArrayList<>();
        FIXTURE.get(name).forEach(item -> out.add(item.asText()));
        return out;
    }

    @Test
    @DisplayName("should close on exactly the fixture's list, in its order")
    void shouldCloseOn_theFixturesList() {
        assertThat(PortalMyCarlosSendRefusal.CLOSE_THE_REQUEST).isEqualTo(list("refusals_that_close_the_request"));
        assertThat(list("refusal_reasons")).containsAll(PortalMyCarlosSendRefusal.CLOSE_THE_REQUEST);
    }

    @Test
    @DisplayName("should close only for an authenticated answer to an open request of this recipient, for a listed reason")
    void shouldClose_onlyForAnAuthenticatedAnswer() {
        List<String> closing = list("refusals_that_close_the_request");
        for (String reason : list("refusal_reasons")) {
            for (Stage stage : Stage.values()) {
                boolean authenticated = stage.compareTo(Stage.ENVELOPE) >= 0;
                assertThat(stage.authenticated()).as(stage.name()).isEqualTo(authenticated);
                assertThat(PortalMyCarlosSendRefusal.closesRequest(stage, reason, true)).as(stage + " " + reason)
                        .isEqualTo(authenticated && closing.contains(reason));
                assertThat(PortalMyCarlosSendRefusal.closesRequest(stage, reason, false)).as(stage + " " + reason)
                        .isFalse();
            }
        }
        // A reason not on the list, including one added later, leaves the request.
        assertThat(PortalMyCarlosSendRefusal.closesRequest(Stage.OPENED, "recall_too_late", true)).isFalse();
        assertThat(PortalMyCarlosSendRefusal.closesRequest(Stage.OPENED, "some_future_reason", true)).isFalse();
    }
}
