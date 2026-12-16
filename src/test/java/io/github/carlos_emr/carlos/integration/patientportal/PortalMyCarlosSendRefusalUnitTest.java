/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

    @Test
    @DisplayName("should sign each check reason as the proposal's row says, and only ever a fixed reason")
    void shouldSignEachCheckReason_asTheProposalSays() {
        Object[][] rows = {
                {Stage.OUTER, "unsupported_version", "unsupported_version"},
                {Stage.OUTER, "expired", "expired"},
                {Stage.OUTER, "too_large", "too_large"},
                {Stage.OUTER, "too_many_attachments", "too_large"},
                {Stage.OUTER, "request_required", "request_required"},
                {Stage.OUTER, "clinic_mismatch", "clinic_mismatch"},
                {Stage.OUTER, "bad_id", "hash_mismatch"},
                {Stage.OUTER, "totals_mismatch", "hash_mismatch"},
                {Stage.OUTER, "bad_time", "hash_mismatch"},
                {Stage.OUTER, "key_revoked", "hash_mismatch"},
                {Stage.OPENING, "key_revoked", "key_revoked"},
                {Stage.OPENING, "key_not_held", "hash_mismatch"},
                {Stage.OPENING, "envelope_hash", "hash_mismatch"},
                {Stage.OPENING, "not_opened", "hash_mismatch"},
                {Stage.SIGNATURE, "device_not_accepted", "device_not_accepted"},
                {Stage.SIGNATURE, "bad_signature", "bad_signature"},
                {Stage.SIGNATURE, "not_base64url", "bad_signature"},
                {Stage.ENVELOPE, "unsupported_version", "unsupported_version"},
                {Stage.ENVELOPE, "type_not_allowed", "type_not_allowed"},
                {Stage.ENVELOPE, "too_large", "too_large"},
                {Stage.ENVELOPE, "request_required", "request_required"},
                {Stage.ENVELOPE, "bad_conversation", "unsupported_version"},
                {Stage.ENVELOPE, "not_canonical", "unsupported_version"},
                {Stage.ENVELOPE, "expired", "unsupported_version"},
                {Stage.PAIR, "pair_request_ref", "chain_mismatch"},
                {Stage.PAIR, "too_large", "chain_mismatch"},
                {Stage.REQUEST, "no_such_request", "no_such_request"},
                {Stage.REQUEST, "request_closed", "request_closed"},
                {Stage.REQUEST, "request_required", "request_required"},
                {Stage.REQUEST, "request_limit_exceeded", "request_limit_exceeded"},
                {Stage.REQUEST, "duplicate_message", "duplicate_message"},
                {Stage.CONTENT, "chain_mismatch", "chain_mismatch"},
                {Stage.CONTENT, "hash_mismatch", "hash_mismatch"},
                {Stage.CONTENT, "type_not_allowed", "type_not_allowed"},
                {Stage.CONTENT, "active_content", "active_content"},
                {Stage.CONTENT, "not_opened", "hash_mismatch"},
                {Stage.CONTENT, "too_large", "hash_mismatch"},
        };
        for (Object[] row : rows) {
            assertThat(PortalMyCarlosSendRefusal.signedReason((Stage) row[0], (String) row[1]))
                    .as(row[0] + " " + row[1]).isEqualTo(row[2]);
        }
        List<String> fixed = list("refusal_reasons");
        for (Stage stage : Stage.values()) {
            if (stage == Stage.OPENED || stage == Stage.REQUEST) continue;
            for (String reason : List.of("anything_else", "unknown_or_missing_field", "scan_rejected", "not_enabled")) {
                assertThat(fixed).as(stage + " " + reason).contains(PortalMyCarlosSendRefusal.signedReason(stage, reason));
            }
        }
        assertThatThrownBy(() -> PortalMyCarlosSendRefusal.signedReason(Stage.OPENED, "expired"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PortalMyCarlosSendRefusal.signedReason(Stage.REQUEST, "bad_id"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PortalMyCarlosSendRefusal.signedReason(Stage.CONTENT, null))
                .isInstanceOf(NullPointerException.class);
    }
}
