/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.patientportal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.commn.model.PatientPortalInviteDelivery;
import io.github.carlos_emr.carlos.commn.model.PatientPortalInviteDelivery.Channel;
import io.github.carlos_emr.carlos.commn.model.PatientPortalInviteDelivery.Outcome;
import io.github.carlos_emr.carlos.commn.model.PatientPortalInviteDelivery.State;
import io.github.carlos_emr.carlos.integration.patientportal.PortalInviteDeliveryService;
import io.github.carlos_emr.carlos.integration.patientportal.PortalInviteException.Reason;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The JSON shape of an invitation delivery attempt and the HTTP status of a refusal, as both the invite and
 * the panel actions serialise them. The row and the service are mocks: this class owns only the mapping.
 */
@DisplayName("InviteDeliveryJson")
class InviteDeliveryJsonUnitTest extends CarlosUnitTestBase {

    private static final Date CREATED = Date.from(Instant.parse("2026-09-22T10:00:00Z"));
    private static final Date UPDATED = Date.from(Instant.parse("2026-09-22T10:20:00Z"));
    private static final Date EXPIRES = Date.from(Instant.parse("2026-09-29T10:00:00Z"));

    private final PortalInviteDeliveryService service = mock(PortalInviteDeliveryService.class);

    /** A finished email attempt with every optional field present. */
    private static PatientPortalInviteDelivery row(State state, Long id) {
        PatientPortalInviteDelivery row = mock(PatientPortalInviteDelivery.class);
        when(row.getId()).thenReturn(id);
        when(row.getState()).thenReturn(state);
        when(row.getChannel()).thenReturn(Channel.EMAIL);
        when(row.getPortalInviteId()).thenReturn(501L);
        when(row.getSupersededInviteId()).thenReturn(400L);
        when(row.getRequestedBy()).thenReturn("999998");
        when(row.getOutcome()).thenReturn(Outcome.CONFIRMED_SENT);
        when(row.isRevokeFailed()).thenReturn(false);
        when(row.getCreatedAt()).thenReturn(CREATED);
        when(row.getUpdatedAt()).thenReturn(UPDATED);
        when(row.getExpiresAt()).thenReturn(EXPIRES);
        return row;
    }

    private ObjectNode write(PatientPortalInviteDelivery row, boolean onCurrentConnection, boolean recoverable,
            Set<Long> deadCodeDeliveryIds) {
        when(service.isOnCurrentConnection(row)).thenReturn(onCurrentConnection);
        when(service.isRecoverable(row)).thenReturn(recoverable);
        return InviteDeliveryJson.write(new ObjectMapper().createObjectNode(), row, service, deadCodeDeliveryIds);
    }

    private static List<String> decisions(ObjectNode node) {
        List<String> values = new ArrayList<>();
        node.get("decisions").forEach(value -> values.add(value.asText()));
        return values;
    }

    @Test
    @DisplayName("should write the state, channel and outcome as lower-case codes")
    void shouldWriteLowerCaseCodes_forAFinishedAttempt() {
        ObjectNode node = write(row(State.SENT, 7L), true, false, Set.of());

        assertThat(node.get("deliveryId").asLong()).isEqualTo(7L);
        assertThat(node.get("state").asText()).isEqualTo("sent");
        assertThat(node.get("finished").asBoolean()).isTrue();
        assertThat(node.get("channel").asText()).isEqualTo("email");
        assertThat(node.get("outcome").asText()).isEqualTo("confirmed_sent");
        assertThat(node.get("requestedBy").asText()).isEqualTo("999998");
        assertThat(node.get("revokeFailed").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("should write the revoke-failed flag and an SMS channel as the row has them")
    void shouldWriteRevokeFailedAndSms_whenTheRowHasThem() {
        PatientPortalInviteDelivery row = row(State.REVOKING, 7L);
        when(row.isRevokeFailed()).thenReturn(true);
        when(row.getChannel()).thenReturn(Channel.SMS);

        ObjectNode node = write(row, true, true, Set.of());

        assertThat(node.get("revokeFailed").asBoolean()).isTrue();
        assertThat(node.get("channel").asText()).isEqualTo("sms");
    }

    @Test
    @DisplayName("should write an unfinished state as not finished")
    void shouldWriteNotFinished_forAnAttemptStillOwingAStep() {
        ObjectNode node = write(row(State.SEND_UNCERTAIN, 7L), true, true, Set.of());

        assertThat(node.get("state").asText()).isEqualTo("send_uncertain");
        assertThat(node.get("finished").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("should write the invite ids and ISO instants when the row has them")
    void shouldWriteInviteIdsAndInstants_whenTheRowHasThem() {
        ObjectNode node = write(row(State.SENT, 7L), true, false, Set.of());

        assertThat(node.get("inviteId").asLong()).isEqualTo(501L);
        assertThat(node.get("supersededInviteId").asLong()).isEqualTo(400L);
        assertThat(node.get("createdAt").asText()).isEqualTo("2026-09-22T10:00:00Z");
        assertThat(node.get("updatedAt").asText()).isEqualTo("2026-09-22T10:20:00Z");
        assertThat(node.get("expiresAt").asText()).isEqualTo("2026-09-29T10:00:00Z");
    }

    @Test
    @DisplayName("should write JSON null for the ids, outcome and instants a row does not have")
    void shouldWriteNull_forTheFieldsARowDoesNotHave() {
        PatientPortalInviteDelivery row = row(State.PREPARING, 7L);
        when(row.getPortalInviteId()).thenReturn(null);
        when(row.getSupersededInviteId()).thenReturn(null);
        when(row.getOutcome()).thenReturn(null);
        when(row.getExpiresAt()).thenReturn(null);

        ObjectNode node = write(row, true, false, Set.of());

        for (String field : List.of("inviteId", "supersededInviteId", "outcome", "expiresAt")) {
            assertThat(node.has(field)).as(field + " is present").isTrue();
            assertThat(node.get(field).isNull()).as(field + " is null").isTrue();
        }
    }

    @Test
    @DisplayName("should say whether the attempt was made on the current portal connection")
    void shouldReportTheConnection_forEachAnswerOfTheService() {
        assertThat(write(row(State.SENT, 7L), true, false, Set.of()).get("onCurrentConnection").asBoolean()).isTrue();
        assertThat(write(row(State.SENT, 7L), false, false, Set.of()).get("onCurrentConnection").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("should list no decisions when the attempt is on another portal connection")
    void shouldListNoDecisions_whenTheAttemptIsOnAnotherConnection() {
        ObjectNode node = write(row(State.SEND_UNCERTAIN, 7L), false, true, Set.of());

        assertThat(decisions(node)).isEmpty();
    }

    @Test
    @DisplayName("should list no decisions until the attempt has been idle long enough to be recovered")
    void shouldListNoDecisions_whenTheAttemptIsNotYetRecoverable() {
        ObjectNode node = write(row(State.SEND_UNCERTAIN, 7L), true, false, Set.of());

        assertThat(decisions(node)).isEmpty();
    }

    @ParameterizedTest(name = "{0} offers {1}")
    @DisplayName("should offer the decisions that apply to the state of a recoverable attempt")
    @CsvSource(delimiter = '|', value = {
            "PREPARING | abandon",
            "PREPARED | abandon",
            "QUEUED | abandon",
            "ABANDONING | abandon",
            "COMMITTED | confirmSent",
            "SEND_UNCERTAIN | confirmSent,confirmNotSent",
            "REVOKING | confirmNotSent"})
    void shouldOfferTheDecisionsOfTheState_forARecoverableAttempt(State state, String expected) {
        ObjectNode node = write(row(state, 7L), true, true, Set.of());

        assertThat(decisions(node)).containsExactlyElementsOf(List.of(expected.split(",")));
    }

    @Test
    @DisplayName("should offer nothing for a state with no decision, even when recoverable")
    void shouldOfferNothing_forAStateWithNoDecision() {
        for (State state : EnumSet.of(State.SENT, State.SEND_FAILED, State.ABANDONED, State.REVOKED,
                State.NOT_ARRIVED)) {
            assertThat(decisions(write(row(state, 7L), true, true, Set.of())))
                    .as("decisions for " + state).isEmpty();
        }
    }

    @Test
    @DisplayName("should offer 'it did not arrive' only for an attempt the caller's read shows dead")
    void shouldOfferNotArrived_onlyWhenTheCallerShowsTheCodeDead() {
        assertThat(decisions(write(row(State.COMMITTED, 7L), true, true, Set.of(7L))))
                .containsExactly("confirmSent", "confirmNotArrived");
        assertThat(decisions(write(row(State.COMMITTED, 7L), true, true, Set.of(8L))))
                .containsExactly("confirmSent");
        assertThat(decisions(write(row(State.COMMITTED, 7L), true, true, Set.of())))
                .containsExactly("confirmSent");
    }

    @Test
    @DisplayName("should not offer 'it did not arrive' for a row that has no id yet")
    void shouldNotOfferNotArrived_whenTheRowHasNoId() {
        ObjectNode node = write(row(State.COMMITTED, null), true, true, Set.of(7L));

        assertThat(decisions(node)).containsExactly("confirmSent");
    }

    @Test
    @DisplayName("should treat the overload without dead codes as none dead")
    void shouldTreatNoDeadCodes_whenTheShortOverloadIsUsed() {
        PatientPortalInviteDelivery row = row(State.COMMITTED, 7L);
        when(service.isOnCurrentConnection(row)).thenReturn(true);
        when(service.isRecoverable(row)).thenReturn(true);

        ObjectNode node = InviteDeliveryJson.write(new ObjectMapper().createObjectNode(), row, service);

        assertThat(decisions(node)).containsExactly("confirmSent");
    }

    @Test
    @DisplayName("should write into and return the node it was given")
    void shouldReturnTheSameNode_itWasGiven() {
        ObjectNode target = new ObjectMapper().createObjectNode();

        ObjectNode returned = InviteDeliveryJson.write(target, row(State.SENT, 7L), service);

        assertThat(returned).isSameAs(target);
        assertThat(target.has("deliveryId")).isTrue();
    }

    @Test
    @DisplayName("should answer 400 for a problem with the patient's chart")
    void shouldAnswer400_forAProblemWithTheChart() {
        for (Reason reason : EnumSet.of(Reason.MISSING_EMAIL, Reason.INVALID_EMAIL,
                Reason.INCOMPLETE_DATE_OF_BIRTH, Reason.INVALID_DATE_OF_BIRTH, Reason.MISSING_HEALTH_CARD,
                Reason.INVALID_HEALTH_CARD)) {
            assertThat(InviteDeliveryJson.statusFor(reason)).as(reason.name()).isEqualTo(400);
        }
    }

    @Test
    @DisplayName("should answer 404 for a delivery that is not found")
    void shouldAnswer404_forADeliveryNotFound() {
        assertThat(InviteDeliveryJson.statusFor(Reason.DELIVERY_NOT_FOUND)).isEqualTo(404);
    }

    @Test
    @DisplayName("should answer 503 when the clinic or the portal cannot send now")
    void shouldAnswer503_whenSendingIsUnavailable() {
        for (Reason reason : EnumSet.of(Reason.NOT_CONFIGURED, Reason.SENDER_UNAVAILABLE,
                Reason.CLINIC_FOOTER_MISSING, Reason.CHANNEL_UNAVAILABLE)) {
            assertThat(InviteDeliveryJson.statusFor(reason)).as(reason.name()).isEqualTo(503);
        }
    }

    @Test
    @DisplayName("should answer 409 when the attempt's state or the chart's consent conflicts with the request")
    void shouldAnswer409_whenTheRequestConflictsWithTheState() {
        for (Reason reason : EnumSet.of(Reason.CONSENT_BLOCKED, Reason.STALE_ATTEMPT_EXISTS,
                Reason.PENDING_INVITE_EXISTS, Reason.INVITE_ALREADY_USED, Reason.INVITE_NOT_PENDING,
                Reason.INVITE_STILL_LIVE, Reason.RECOVERY_TOO_EARLY, Reason.RECOVERY_NOT_ALLOWED,
                Reason.PORTAL_CONNECTION_CHANGED, Reason.STATE_CHANGED)) {
            assertThat(InviteDeliveryJson.statusFor(reason)).as(reason.name()).isEqualTo(409);
        }
    }

    @Test
    @DisplayName("should classify every refusal reason in exactly one of the four groups")
    void shouldClassifyEveryReason_inExactlyOneGroup() {
        Set<Reason> badRequest = EnumSet.of(Reason.MISSING_EMAIL, Reason.INVALID_EMAIL,
                Reason.INCOMPLETE_DATE_OF_BIRTH, Reason.INVALID_DATE_OF_BIRTH, Reason.MISSING_HEALTH_CARD,
                Reason.INVALID_HEALTH_CARD);
        Set<Reason> notFound = EnumSet.of(Reason.DELIVERY_NOT_FOUND);
        Set<Reason> unavailable = EnumSet.of(Reason.NOT_CONFIGURED, Reason.SENDER_UNAVAILABLE,
                Reason.CLINIC_FOOTER_MISSING, Reason.CHANNEL_UNAVAILABLE);
        Set<Reason> conflict = EnumSet.of(Reason.CONSENT_BLOCKED, Reason.STALE_ATTEMPT_EXISTS,
                Reason.PENDING_INVITE_EXISTS, Reason.INVITE_ALREADY_USED, Reason.INVITE_NOT_PENDING,
                Reason.INVITE_STILL_LIVE, Reason.RECOVERY_TOO_EARLY, Reason.RECOVERY_NOT_ALLOWED,
                Reason.PORTAL_CONNECTION_CHANGED, Reason.STATE_CHANGED);

        // A reason added to the enum fails here until it is placed in a group, and so is given a status on purpose.
        Set<Reason> all = EnumSet.noneOf(Reason.class);
        for (Set<Reason> group : List.of(badRequest, notFound, unavailable, conflict)) {
            assertThat(all).as("a reason in two groups").doesNotContainAnyElementsOf(group);
            all.addAll(group);
        }
        assertThat(all).isEqualTo(EnumSet.allOf(Reason.class));
    }
}
