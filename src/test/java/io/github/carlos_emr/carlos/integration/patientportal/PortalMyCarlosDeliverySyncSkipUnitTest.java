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
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalService.Current;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalTypes.Bytes;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The delivery status feed passes over an event about something CARLOS has no record of, once it is
 * too old to belong to an approval request still in progress, and keeps every check for anything
 * CARLOS does know. Before this, one such event (for example after a link's records were removed,
 * or from a patient's second phone that the clinic never accepted) held the feed for the whole
 * clinic. It also covers the patient's own stop and resume (binding events), which name no device
 * or delivery and go through the same known/unknown rule, and an event about a copy CARLOS holds
 * whose receipt or details fail the check: that copy alone is marked "Needs checking".
 *
 * <p>The collector's transactions, DAOs and Portal client are mocked here, so this runs in every
 * build; PortalMyCarlosDeliverySyncMariaIntegrationTest covers the same rule on a real database
 * when its owned test credentials are given. FAKE identifiers only.
 *
 * @since 2026-11-10
 */
@Tag("unit")
@Tag("fast")
@DisplayName("myCarlos delivery feed: events CARLOS has no record of")
class PortalMyCarlosDeliverySyncSkipUnitTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String CLINIC = "clinic-a";
    private static final long NOW = 1792454400L;
    private static final String KNOWN_RECIPIENT = "rcp-FAKE0001aaaaaaaaaaaa";
    private static final String UNKNOWN_RECIPIENT = "rcp-FAKE0009zzzzzzzzzzzz";
    private static final String KID = "A".repeat(43);
    private static final String DELIVERY = "00000000-0000-4000-8000-0000000000aa";
    private static final String CIPHERTEXT = "c".repeat(64);

    private final PortalMyCarlosDeviceApprovalTransactions transactions = mock(PortalMyCarlosDeviceApprovalTransactions.class);
    private final PortalMyCarlosDeliveryEventDao events = mock(PortalMyCarlosDeliveryEventDao.class);
    private final PortalMyCarlosDeliveryOutboxDao outbox = mock(PortalMyCarlosDeliveryOutboxDao.class);
    private final PortalMyCarlosDeliveryOutboxService sender = mock(PortalMyCarlosDeliveryOutboxService.class);
    private final PortalMyCarlosAcceptedDeviceDao devices = mock(PortalMyCarlosAcceptedDeviceDao.class);
    private final PortalMyCarlosPatientBindingDao bindings = mock(PortalMyCarlosPatientBindingDao.class);
    private final PortalMyCarlosDeliveryClient client = mock(PortalMyCarlosDeliveryClient.class);
    private final PortalMyCarlosDeliveryCipher cipher = mock(PortalMyCarlosDeliveryCipher.class);
    private final PropertyDao properties = mock(PropertyDao.class);

    // The checkpoint row and what the collector wrote, as the DAO would hold them.
    private long committed;
    private long acknowledged;
    private String writerId;
    private Long writerUntil;
    private byte[] page;
    private final List<Property> collectorRows = new ArrayList<>();
    private final List<String> recorded = new ArrayList<>();
    private final List<String> quarantined = new ArrayList<>();
    private final List<Long> acks = new ArrayList<>();
    private final List<String> audited = new ArrayList<>();
    private final List<String> choices = new ArrayList<>();
    private final List<String> refusedAudits = new ArrayList<>();

    @BeforeEach
    void wireFakeCollectorState() throws Exception {
        when(transactions.withApprovalState(any())).thenAnswer(call -> ((Supplier<?>) call.getArgument(0)).get());
        when(events.checkpoint(CLINIC)).thenAnswer(call ->
                new PortalMyCarlosDeliveryEventDao.Checkpoint(committed, acknowledged, writerId, writerUntil));
        doAnswer(call -> { writerId = call.getArgument(1); writerUntil = call.getArgument(2); return null; })
                .when(events).writer(eq(CLINIC), anyString(), anyLong());
        when(events.keepPage(eq(CLINIC), anyLong(), anyString(), any(), anyLong(), any())).thenReturn(1L);
        doAnswer(call -> {
            PortalMyCarlosDeliveryClient.Event event = call.getArgument(1);
            recorded.add(event.sequence() + ":" + event.kind() + ":" + call.getArgument(3));
            return null;
        }).when(events).event(eq(CLINIC), any(), eq(1L), anyBoolean());
        doAnswer(call -> { quarantined.add(call.getArgument(1)); return null; }).when(events).quarantinePage(eq(1L), anyString());
        doAnswer(call -> {
            assertEquals(committed, (long) call.getArgument(2));
            committed = call.getArgument(3);
            return null;
        }).when(events).commitThrough(eq(CLINIC), anyString(), anyLong(), anyLong());
        doAnswer(call -> { acknowledged = call.getArgument(2); writerId = null; writerUntil = null; return null; })
                .when(events).acknowledged(eq(CLINIC), anyString(), anyLong());
        doAnswer(call -> { writerId = null; writerUntil = null; return null; }).when(events).releaseWriter(eq(CLINIC), anyString());
        when(properties.findByNameForUpdate("mycarlos.delivery.collector.binding.v1")).thenAnswer(call -> List.copyOf(collectorRows));
        doAnswer(call -> { collectorRows.add(call.getArgument(0)); return null; }).when(properties).persist(any(Property.class));
        when(client.configuredFor(eq(CLINIC), any())).thenReturn(true);
        when(client.fetchEvents(anyLong())).thenAnswer(call -> page);
        when(client.acknowledge(anyLong())).thenAnswer(call -> { long through = call.getArgument(0); acks.add(through); return through; });
        when(cipher.seal(any(), any())).thenReturn(new byte[41]);
        when(bindings.findByClinicRecipientForUpdate(eq(CLINIC), anyString())).thenReturn(Optional.empty());
        when(bindings.findByClinicRecipientForUpdate(CLINIC, KNOWN_RECIPIENT))
                .thenReturn(Optional.of(mock(PortalMyCarlosPatientBinding.class)));
        when(devices.findByKidForUpdate(anyString())).thenReturn(Optional.empty());
        when(outbox.find(eq(CLINIC), anyString(), anyString())).thenReturn(Optional.empty());
        when(outbox.findForDelivery(eq(CLINIC), anyString())).thenReturn(List.of());
    }

    private PortalMyCarlosDeliverySyncService collector(java.util.function.Consumer<PortalMyCarlosDeviceApprovalService.Audit> removals) {
        var settings = PatientPortalSettings.fromProperties(Map.of(PatientPortalSettings.BASE_URL_KEY, "https://portal.example.test",
                PatientPortalSettings.CLINIC_ID_KEY, CLINIC, PatientPortalSettings.SERVICE_TOKEN_KEY, "FAKE-service-token-only-00000001",
                PatientPortalSettings.STAFF_ASSERTION_KEY, PortalTestKeys.PRIVATE_KEY, PatientPortalSettings.STAFF_ASSERTION_KEY_ID, "FAKE-staff",
                PatientPortalSettings.CERTIFICATE_PINS_KEY, PortalTestKeys.UNUSED_TLS_PIN));
        Current current = Current.fromValidated(settings, "https://portal.example.test", true, true);
        return new PortalMyCarlosDeliverySyncService(transactions, events, outbox, sender, devices, bindings, client, cipher,
                () -> current, Clock.fixed(Instant.ofEpochSecond(NOW), ZoneOffset.UTC), properties,
                eventAudit(), removals);
    }

    private PortalMyCarlosDeliverySyncService collector() {
        var settings = PatientPortalSettings.fromProperties(Map.of(PatientPortalSettings.BASE_URL_KEY, "https://portal.example.test",
                PatientPortalSettings.CLINIC_ID_KEY, CLINIC, PatientPortalSettings.SERVICE_TOKEN_KEY, "FAKE-service-token-only-00000001",
                PatientPortalSettings.STAFF_ASSERTION_KEY, PortalTestKeys.PRIVATE_KEY, PatientPortalSettings.STAFF_ASSERTION_KEY_ID, "FAKE-staff",
                PatientPortalSettings.CERTIFICATE_PINS_KEY, PortalTestKeys.UNUSED_TLS_PIN));
        Current current = Current.fromValidated(settings, "https://portal.example.test", true, true);
        return new PortalMyCarlosDeliverySyncService(transactions, events, outbox, sender, devices, bindings, client, cipher,
                () -> current, Clock.fixed(Instant.ofEpochSecond(NOW), ZoneOffset.UTC), properties, eventAudit());
    }

    /** Records every audit the collector writes after a collection commits, one list per kind. */
    private PortalMyCarlosDeliverySyncService.EventAudit eventAudit() {
        return new PortalMyCarlosDeliverySyncService.EventAudit() {
                    @Override public void skipped(String clinic, long sequence, String kind) {
                        audited.add(clinic + ":" + sequence + ":" + kind);
                    }
                    @Override public void sendingChoice(String clinic, long sequence, String kind, int demographicNo, String by) {
                        choices.add(clinic + ":" + sequence + ":" + kind + ":" + demographicNo + ":" + by);
                    }
                    @Override public void receiptRefused(String clinic, long sequence, String kind, long outboxRowId, boolean marked) {
                        refusedAudits.add(clinic + ":" + sequence + ":" + kind + ":" + outboxRowId + ":" + (marked ? "marked" : "kept"));
                    }
                };
    }

    private static ObjectNode envelope(long sequence, String kind, long occurredAt, String recipient) {
        var event = JSON.createObjectNode();
        event.put("sequence", Long.toString(sequence));
        event.put("kind", kind);
        event.put("occurred_at", occurredAt);
        event.put("recipient_id", recipient);
        event.put("device_key_id", KID);
        return event;
    }
    private static ObjectNode deviceRemoved(long sequence, long occurredAt, String recipient) {
        var event = envelope(sequence, "device_removed", occurredAt, recipient);
        event.putNull("delivery_id");
        event.putObject("payload");
        return event;
    }
    private static ObjectNode anchor(long sequence, long occurredAt, String recipient) {
        var event = envelope(sequence, "anchor", occurredAt, recipient);
        event.putNull("delivery_id");
        var payload = event.putObject("payload");
        payload.put("vault_head_link", "a".repeat(64));
        // Well-formed only: a passed-over anchor's proof is never checked.
        payload.put("request_assertion", "e30." + "A".repeat(86));
        return event;
    }
    private static ObjectNode expired(long sequence, long occurredAt, String recipient) {
        var event = envelope(sequence, "expired", occurredAt, recipient);
        event.put("delivery_id", DELIVERY);
        var payload = event.putObject("payload");
        payload.put("ciphertext_sha256", CIPHERTEXT);
        payload.put("size", 4096);
        payload.put("created_at", NOW - 86400);
        payload.put("expires_at", NOW - 86400 + 3600);
        return event;
    }
    private void portalSends(ObjectNode... list) throws Exception {
        var root = JSON.createObjectNode();
        root.putArray("events").addAll(List.of(list));
        root.put("last_sequence", list[list.length - 1].get("sequence").textValue());
        root.putNull("next_cursor");
        page = JSON.writeValueAsBytes(root);
    }

    @Test
    @DisplayName("should pass over settled events CARLOS has no record of, record them unverified and audit them")
    void shouldPassOverSettledEvents_whenCarlosHasNoRecordOfThem() throws Exception {
        portalSends(deviceRemoved(1, NOW - 3600, UNKNOWN_RECIPIENT), expired(2, NOW - 3600, UNKNOWN_RECIPIENT));
        assertEquals(PortalMyCarlosDeliverySyncService.Result.COLLECTED, collector().poll());
        assertEquals(2, committed);
        assertEquals(List.of(2L), acks);
        assertEquals(2, acknowledged);
        assertEquals(List.of("1:device_removed:false", "2:expired:false"), recorded);
        assertEquals(List.of("clinic-a:1:device_removed", "clinic-a:2:expired"), audited);
        assertTrue(quarantined.isEmpty());
        // Nothing is applied, a removal included: a device CARLOS never accepted gets no block.
        verify(outbox, never()).fenceDevice(anyString(), anyString());
        verify(outbox, never()).terminal(any(), anyString());
    }

    @Test
    @DisplayName("should pass over a settled anchor CARLOS has no record of without applying anything")
    void shouldPassOverSettledAnchor_whenCarlosHasNoRecordOfIt() throws Exception {
        portalSends(anchor(1, NOW - 3600, UNKNOWN_RECIPIENT));
        assertEquals(PortalMyCarlosDeliverySyncService.Result.COLLECTED, collector().poll());
        assertEquals(List.of(1L), acks);
        assertEquals(List.of("1:anchor:false"), recorded);
        assertEquals(List.of("clinic-a:1:anchor"), audited);
        verify(outbox, never()).fenceDevice(anyString(), anyString());
    }

    @Test
    @DisplayName("should keep every check for a delivery CARLOS holds under another device key")
    void shouldKeepEveryCheck_forADeliveryHeldUnderAnotherKey() throws Exception {
        when(outbox.findForDelivery(CLINIC, DELIVERY))
                .thenReturn(List.of(mock(PortalMyCarlosDeliveryOutboxDao.Row.class)));
        portalSends(expired(1, NOW - 86400, UNKNOWN_RECIPIENT));
        assertEquals(PortalMyCarlosDeliverySyncService.Result.QUARANTINED, collector().poll());
        assertEquals(0, committed);
        assertTrue(acks.isEmpty());
        assertEquals(List.of("unknown_binding"), quarantined);
        assertTrue(audited.isEmpty());
    }

    @Test
    @DisplayName("should keep every check for an accepted device named under a recipient CARLOS has no binding for")
    void shouldKeepEveryCheck_forAnAcceptedDeviceBoundElsewhere() throws Exception {
        when(devices.findByKidForUpdate(KID)).thenReturn(Optional.of(mock(PortalMyCarlosAcceptedDevice.class)));
        portalSends(deviceRemoved(1, NOW - 86400, UNKNOWN_RECIPIENT));
        assertEquals(PortalMyCarlosDeliverySyncService.Result.QUARANTINED, collector().poll());
        assertEquals(0, committed);
        assertTrue(acks.isEmpty());
        assertEquals(List.of("unknown_binding"), quarantined);
        assertTrue(audited.isEmpty());
        verify(outbox, never()).fenceDevice(anyString(), anyString());
    }

    @Test
    @DisplayName("should record on a current accepted device that Portal removed it, and audit that in the same collection")
    void shouldRecordThePortalRemoval_whenTheAcceptedDeviceIsStillCurrentInCarlos() throws Exception {
        var key = PortalMyCarlosDeliveryProducerUnitTest.fixture().at("/keys/device");
        var device = mock(PortalMyCarlosAcceptedDevice.class);
        var removedDevice = mock(PortalMyCarlosAcceptedDevice.class);
        when(device.kid()).thenReturn(key.get("device_key_id").textValue());
        when(device.x25519()).thenReturn(new Bytes(PortalMyCarlosDeviceApprovalCodec.exact32(key.get("x25519_public_key").textValue())));
        when(device.ed25519()).thenReturn(new Bytes(PortalMyCarlosDeviceApprovalCodec.exact32(key.get("ed25519_public_key").textValue())));
        when(device.current()).thenReturn(true);
        when(device.id()).thenReturn(11L);
        when(device.acceptedAt()).thenReturn(Instant.ofEpochSecond(NOW - 172800));
        when(device.removed(any(), isNull(), any())).thenReturn(removedDevice);
        var binding = mock(PortalMyCarlosPatientBinding.class);
        when(binding.id()).thenReturn(7L);
        when(binding.demographicNo()).thenReturn(6001);
        when(bindings.findByClinicRecipientForUpdate(CLINIC, KNOWN_RECIPIENT)).thenReturn(Optional.of(binding));
        when(device.bindingId()).thenReturn(7L);
        when(devices.findByKidForUpdate(KID)).thenReturn(Optional.of(device));
        List<PortalMyCarlosDeviceApprovalService.Audit> removals = new ArrayList<>();
        portalSends(deviceRemoved(1, NOW - 86400, KNOWN_RECIPIENT));

        assertEquals(PortalMyCarlosDeliverySyncService.Result.COLLECTED, collector(removals::add).poll());

        verify(outbox).fenceDevice(CLINIC, KID);
        var removal = UUID.nameUUIDFromBytes(("mycarlos-portal-removal\0" + CLINIC + "\0" + 1).getBytes(StandardCharsets.UTF_8));
        verify(device).removed(removal, null, Instant.ofEpochSecond(NOW - 86400));
        verify(devices).markRemoved(device, removedDevice);
        assertEquals(List.of(new PortalMyCarlosDeviceApprovalService.Audit(CLINIC, 7L, 11L, 6001, "removed", null, "source=portal")),
                removals);
        assertTrue(audited.isEmpty());
    }

    @Test
    @DisplayName("should leave the cursor where it was when a portal removal's audit cannot be written, and apply it again")
    void shouldCollectThePortalRemovalAgain_whenItsAuditEntryCannotBeWritten() throws Exception {
        var key = PortalMyCarlosDeliveryProducerUnitTest.fixture().at("/keys/device");
        var device = mock(PortalMyCarlosAcceptedDevice.class);
        var removedDevice = mock(PortalMyCarlosAcceptedDevice.class);
        when(device.kid()).thenReturn(key.get("device_key_id").textValue());
        when(device.x25519()).thenReturn(new Bytes(PortalMyCarlosDeviceApprovalCodec.exact32(key.get("x25519_public_key").textValue())));
        when(device.ed25519()).thenReturn(new Bytes(PortalMyCarlosDeviceApprovalCodec.exact32(key.get("ed25519_public_key").textValue())));
        when(device.current()).thenReturn(true);
        when(device.id()).thenReturn(11L);
        when(device.acceptedAt()).thenReturn(Instant.ofEpochSecond(NOW - 172800));
        when(device.removed(any(), isNull(), any())).thenReturn(removedDevice);
        var binding = mock(PortalMyCarlosPatientBinding.class);
        when(binding.id()).thenReturn(7L);
        when(binding.demographicNo()).thenReturn(6001);
        when(bindings.findByClinicRecipientForUpdate(CLINIC, KNOWN_RECIPIENT)).thenReturn(Optional.of(binding));
        when(device.bindingId()).thenReturn(7L);
        when(devices.findByKidForUpdate(KID)).thenReturn(Optional.of(device));
        portalSends(deviceRemoved(1, NOW - 86400, KNOWN_RECIPIENT));
        var failure = new IllegalStateException("FAKE log table unavailable for FAKE-PATIENT-6001");

        try (var log = LogCapture.forLogger(PortalMyCarlosDeliverySyncService.class)) {
            // Twice: a lasting failure stalls every check, and each stalled check says so once.
            for (int check = 1; check <= 2; check++) {
                var thrown = assertThrows(PortalMyCarlosDeliveryFeedStalledException.class,
                        () -> collector(audit -> { throw failure; }).poll());
                assertSame(failure, thrown.getCause());
                // The entry is written in the collection's transaction, before the cursor: the failure stops the commit.
                assertEquals(0L, committed, "the cursor has not moved past the removal");
                assertTrue(acks.isEmpty(), "nothing was acknowledged to the portal");
                assertNull(writerId, "the collector is given back, so the next check retries at once");
            }
            var warnings = log.events().stream().filter(event -> event.getLevel() == org.apache.logging.log4j.Level.WARN)
                    .map(event -> event.getMessage().getFormattedMessage()).toList();
            assertEquals(2, warnings.size(), "one warning per stalled check: " + warnings);
            for (String warning : warnings) {
                assertTrue(warning.startsWith("myCarlos delivery feed stalled:"), warning);
                assertTrue(warning.endsWith("exceptionClass=java.lang.IllegalStateException"), warning);
                assertFalse(warning.contains("FAKE"), "the failure's own message stays out of the log: " + warning);
            }
            assertTrue(log.events().stream().allMatch(event -> event.getThrown() == null), "no stack trace with the cause's message");
        }

        // The audit log works again: the same event is collected and applied once.
        List<PortalMyCarlosDeviceApprovalService.Audit> removals = new ArrayList<>();
        assertEquals(PortalMyCarlosDeliverySyncService.Result.COLLECTED, collector(removals::add).poll());

        assertEquals(1L, committed);
        assertEquals(List.of(new PortalMyCarlosDeviceApprovalService.Audit(CLINIC, 7L, 11L, 6001, "removed", null, "source=portal")),
                removals);
    }

    @Test
    @DisplayName("should not record a portal removal twice, nor over a staff removal CARLOS already made")
    void shouldLeaveTheRecordAlone_whenCarlosAlreadyRemovedTheDevice() throws Exception {
        var key = PortalMyCarlosDeliveryProducerUnitTest.fixture().at("/keys/device");
        var device = mock(PortalMyCarlosAcceptedDevice.class);
        when(device.kid()).thenReturn(key.get("device_key_id").textValue());
        when(device.x25519()).thenReturn(new Bytes(PortalMyCarlosDeviceApprovalCodec.exact32(key.get("x25519_public_key").textValue())));
        when(device.ed25519()).thenReturn(new Bytes(PortalMyCarlosDeviceApprovalCodec.exact32(key.get("ed25519_public_key").textValue())));
        when(device.current()).thenReturn(false);
        when(devices.findByKidForUpdate(KID)).thenReturn(Optional.of(device));
        List<PortalMyCarlosDeviceApprovalService.Audit> removals = new ArrayList<>();
        portalSends(deviceRemoved(1, NOW - 86400, KNOWN_RECIPIENT));

        assertEquals(PortalMyCarlosDeliverySyncService.Result.COLLECTED, collector(removals::add).poll());

        verify(outbox).fenceDevice(CLINIC, KID);
        verify(device, never()).removed(any(), any(), any());
        verify(devices, never()).markRemoved(any(), any());
        assertTrue(removals.isEmpty());
    }

    @Test
    @DisplayName("should still block sends to an accepted device whose removal Portal reports")
    void shouldBlockSendsToAnAcceptedDevice_whenPortalReportsItsRemoval() throws Exception {
        var key = PortalMyCarlosDeliveryProducerUnitTest.fixture().at("/keys/device");
        var device = mock(PortalMyCarlosAcceptedDevice.class);
        when(device.kid()).thenReturn(key.get("device_key_id").textValue());
        when(device.x25519()).thenReturn(new Bytes(PortalMyCarlosDeviceApprovalCodec.exact32(key.get("x25519_public_key").textValue())));
        when(device.ed25519()).thenReturn(new Bytes(PortalMyCarlosDeviceApprovalCodec.exact32(key.get("ed25519_public_key").textValue())));
        when(devices.findByKidForUpdate(KID)).thenReturn(Optional.of(device));
        portalSends(deviceRemoved(1, NOW - 86400, KNOWN_RECIPIENT));
        assertEquals(PortalMyCarlosDeliverySyncService.Result.COLLECTED, collector().poll());
        assertEquals(List.of(1L), acks);
        assertEquals(List.of("1:device_removed:false"), recorded);
        assertTrue(audited.isEmpty());
        verify(outbox).fenceDevice(CLINIC, KID);
    }

    @Test
    @DisplayName("should hold an unknown event while the approval request it may belong to can still be open")
    void shouldHoldUnknownEvent_whileItsRequestMayStillBeOpen() throws Exception {
        portalSends(deviceRemoved(1, NOW - 60, UNKNOWN_RECIPIENT));
        assertEquals(PortalMyCarlosDeliverySyncService.Result.QUARANTINED, collector().poll());
        assertEquals(0, committed);
        assertTrue(acks.isEmpty());
        assertEquals(List.of("unknown_binding"), quarantined);
        assertTrue(recorded.isEmpty());
        assertTrue(audited.isEmpty());
    }

    @ParameterizedTest(name = "an event {0} s old is passed over: {1}")
    @CsvSource({"900, true", "899, false"})
    @DisplayName("should pass over an unknown event from exactly the settled age, and hold one a second younger")
    void shouldPassOverUnknownEvent_fromExactlyTheSettledAge(long age, boolean passedOver) throws Exception {
        assertEquals(900, PortalMyCarlosDeliverySyncService.UNKNOWN_SETTLED_SECONDS);
        portalSends(deviceRemoved(1, NOW - age, UNKNOWN_RECIPIENT));
        assertEquals(passedOver ? PortalMyCarlosDeliverySyncService.Result.COLLECTED : PortalMyCarlosDeliverySyncService.Result.QUARANTINED,
                collector().poll());
        assertEquals(passedOver ? 1 : 0, committed);
        assertEquals(passedOver ? List.of(1L) : List.of(), acks);
        assertEquals(passedOver ? List.of("clinic-a:1:device_removed") : List.of(), audited);
        assertEquals(passedOver ? List.of() : List.of("unknown_binding"), quarantined);
        verify(outbox, never()).fenceDevice(anyString(), anyString());
    }

    @Test
    @DisplayName("should pass over a settled anchor and removal of a second device the clinic never accepted")
    void shouldPassOverSettledDeviceEvents_forAnUnacceptedDeviceOfAKnownRecipient() throws Exception {
        portalSends(anchor(1, NOW - 3600, KNOWN_RECIPIENT), deviceRemoved(2, NOW - 3600, KNOWN_RECIPIENT));
        assertEquals(PortalMyCarlosDeliverySyncService.Result.COLLECTED, collector().poll());
        assertEquals(2, committed);
        assertEquals(List.of(2L), acks);
        assertEquals(List.of("1:anchor:false", "2:device_removed:false"), recorded);
        assertEquals(List.of("clinic-a:1:anchor", "clinic-a:2:device_removed"), audited);
        assertTrue(quarantined.isEmpty());
        verify(outbox, never()).fenceDevice(anyString(), anyString());
    }

    @Test
    @DisplayName("should hold a young event of an unaccepted device while its approval may still be open")
    void shouldHoldYoungDeviceEvent_forAnUnacceptedDeviceOfAKnownRecipient() throws Exception {
        portalSends(anchor(1, NOW - 30, KNOWN_RECIPIENT));
        assertEquals(PortalMyCarlosDeliverySyncService.Result.QUARANTINED, collector().poll());
        portalSends(deviceRemoved(1, NOW - 30, KNOWN_RECIPIENT));
        assertEquals(PortalMyCarlosDeliverySyncService.Result.QUARANTINED, collector().poll());
        assertEquals(0, committed);
        assertTrue(acks.isEmpty());
        assertEquals(List.of("unknown_binding", "unknown_binding"), quarantined);
        assertTrue(audited.isEmpty());
    }

    @Test
    @DisplayName("should keep every check for a delivery event of a recipient CARLOS knows, however old")
    void shouldKeepEveryCheck_forADeliveryEventOfAKnownRecipient() throws Exception {
        portalSends(expired(1, NOW - 86400, KNOWN_RECIPIENT));
        assertEquals(PortalMyCarlosDeliverySyncService.Result.QUARANTINED, collector().poll());
        assertEquals(0, committed);
        assertTrue(acks.isEmpty());
        assertEquals(List.of("unknown_binding"), quarantined);
        assertTrue(audited.isEmpty());
    }

    @Test
    @DisplayName("should apply a delivery CARLOS holds even when its recipient has no binding")
    void shouldApplyKnownDelivery_whenItsRecipientHasNoBinding() throws Exception {
        var row = mock(PortalMyCarlosDeliveryOutboxDao.Row.class);
        var snapshot = mock(PortalMyCarlosDeliverySnapshot.class);
        when(outbox.findForDelivery(CLINIC, DELIVERY)).thenReturn(List.of(row));
        when(outbox.find(CLINIC, DELIVERY, KID)).thenReturn(Optional.of(row));
        when(sender.load(row)).thenReturn(snapshot);
        when(snapshot.recipientId()).thenReturn(UNKNOWN_RECIPIENT);
        when(snapshot.ciphertextSha256()).thenReturn(CIPHERTEXT);
        when(snapshot.createdAt()).thenReturn(NOW - 86400);
        when(snapshot.expiresAt()).thenReturn(NOW - 86400 + 3600);
        when(snapshot.sealedSize()).thenReturn(4096);
        portalSends(expired(1, NOW - 3600, UNKNOWN_RECIPIENT));
        assertEquals(PortalMyCarlosDeliverySyncService.Result.COLLECTED, collector().poll());
        verify(outbox).terminal(row, "expired");
        assertEquals(List.of("1:expired:false"), recorded);
        assertTrue(audited.isEmpty());
    }

    // A copy CARLOS holds whose event fails the check: only that copy is marked "Needs checking", the feed goes on.

    private static final String SECOND_DELIVERY = "00000000-0000-4000-8000-0000000000bb";

    private static ObjectNode pickedUp(long sequence, long occurredAt, String recipient, String delivery) {
        var event = envelope(sequence, "picked_up", occurredAt, recipient);
        event.put("delivery_id", delivery);
        var payload = event.putObject("payload");
        payload.put("ciphertext_sha256", CIPHERTEXT);
        payload.put("size", 4096);
        payload.put("created_at", NOW - 86400);
        payload.put("expires_at", NOW - 86400 + 3600);
        // Well-formed only: these tests decide the receipt check through the mocked sender.
        payload.put("receipt", "e30." + "A".repeat(86));
        payload.put("request_assertion", "e30." + "A".repeat(86));
        return event;
    }
    private static ObjectNode expiredDelivery(long sequence, long occurredAt, String recipient, String delivery) {
        var event = expired(sequence, occurredAt, recipient);
        event.put("delivery_id", delivery);
        return event;
    }
    /** A copy CARLOS holds under KID for {@code delivery}, whose snapshot matches the events built above. */
    private PortalMyCarlosDeliveryOutboxDao.Row heldCopy(String delivery, long rowId) {
        var row = mock(PortalMyCarlosDeliveryOutboxDao.Row.class);
        var snapshot = mock(PortalMyCarlosDeliverySnapshot.class);
        when(row.id()).thenReturn(rowId);
        when(row.state()).thenReturn("waiting");
        when(outbox.find(CLINIC, delivery, KID)).thenReturn(Optional.of(row));
        when(outbox.findForDelivery(CLINIC, delivery)).thenReturn(List.of(row));
        when(sender.load(row)).thenReturn(snapshot);
        when(snapshot.recipientId()).thenReturn(KNOWN_RECIPIENT);
        when(snapshot.ciphertextSha256()).thenReturn(CIPHERTEXT);
        when(snapshot.createdAt()).thenReturn(NOW - 86400);
        when(snapshot.expiresAt()).thenReturn(NOW - 86400 + 3600);
        when(snapshot.sealedSize()).thenReturn(4096);
        return row;
    }

    @Test
    @DisplayName("should mark only the copy with a bad receipt Needs checking and go on to the next delivery's event")
    void shouldMarkOnlyThatCopyNeedsChecking_whenItsReceiptFailsTheCheck() throws Exception {
        var bad = heldCopy(DELIVERY, 7L);
        var good = heldCopy(SECOND_DELIVERY, 8L);
        when(sender.checkReceipt(org.mockito.ArgumentMatchers.same(bad), anyString()))
                .thenThrow(new IllegalArgumentException("FAKE receipt that fails its check"));
        portalSends(pickedUp(1, NOW - 60, KNOWN_RECIPIENT, DELIVERY), expiredDelivery(2, NOW - 30, KNOWN_RECIPIENT, SECOND_DELIVERY));
        assertEquals(PortalMyCarlosDeliverySyncService.Result.COLLECTED, collector().poll());
        assertEquals(2, committed);
        assertEquals(List.of(2L), acks);
        assertTrue(quarantined.isEmpty());
        assertEquals(List.of("1:picked_up:false", "2:expired:false"), recorded);
        verify(outbox).needsChecking(bad);
        verify(sender, never()).keepReceipt(any(), anyString());
        verify(outbox).terminal(good, "expired");
        verify(outbox, never()).needsChecking(good);
        // Audited after commit with the feed sequence and the outbox row id only.
        assertEquals(List.of("clinic-a:1:picked_up:7:marked"), refusedAudits);
        assertTrue(audited.isEmpty());
    }

    @Test
    @DisplayName("should mark a copy Needs checking when the event's details do not match the copy CARLOS holds")
    void shouldMarkCopyNeedsChecking_whenEventDetailsDoNotMatchIt() throws Exception {
        var row = heldCopy(DELIVERY, 7L);
        var tampered = expiredDelivery(1, NOW - 60, KNOWN_RECIPIENT, DELIVERY);
        ((ObjectNode) tampered.get("payload")).put("size", 4097);
        portalSends(tampered);
        assertEquals(PortalMyCarlosDeliverySyncService.Result.COLLECTED, collector().poll());
        verify(outbox).needsChecking(row);
        verify(outbox, never()).terminal(any(), anyString());
        assertEquals(List.of("1:expired:false"), recorded);
        assertEquals(List.of("clinic-a:1:expired:7:marked"), refusedAudits);
    }

    @ParameterizedTest(name = "a copy in state {0} keeps it")
    @CsvSource({"picked_up", "fenced", "removed", "expired", "error"})
    @DisplayName("should leave a copy that already reached an outcome as it is, and audit the refusal as kept")
    void shouldKeepTheCopysOutcome_whenAnEventForItFailsTheCheckAfterwards(String state) throws Exception {
        var row = heldCopy(DELIVERY, 7L);
        when(row.state()).thenReturn(state);
        var tampered = expiredDelivery(1, NOW - 60, KNOWN_RECIPIENT, DELIVERY);
        ((ObjectNode) tampered.get("payload")).put("size", 4097);
        portalSends(tampered);
        assertEquals(PortalMyCarlosDeliverySyncService.Result.COLLECTED, collector().poll());
        verify(outbox, never()).needsChecking(any());
        verify(outbox, never()).terminal(any(), anyString());
        assertEquals(List.of(1L), acks);
        assertEquals(List.of("1:expired:false"), recorded);
        assertEquals(List.of("clinic-a:1:expired:7:kept"), refusedAudits);
    }

    @ParameterizedTest(name = "state {0} may be marked: {1}")
    @CsvSource({"staged, true", "waiting, true", "picked_up, false", "fenced, false", "removed, false", "expired, false",
            "error, false"})
    @DisplayName("should mark only an active copy Needs checking")
    void shouldMarkOnlyAnActiveCopy_forEveryOutboxState(String state, boolean marks) {
        assertEquals(marks, PortalMyCarlosDeliveryOutboxDao.marksNeedsChecking(state));
    }

    @Test
    @DisplayName("should still quarantine a receipt for a delivery CARLOS does not hold, and mark nothing")
    void shouldQuarantineReceipt_forADeliveryCarlosDoesNotHold() throws Exception {
        portalSends(pickedUp(1, NOW - 86400, KNOWN_RECIPIENT, DELIVERY));
        assertEquals(PortalMyCarlosDeliverySyncService.Result.QUARANTINED, collector().poll());
        assertEquals(0, committed);
        assertTrue(acks.isEmpty());
        assertEquals(List.of("unknown_binding"), quarantined);
        verify(outbox, never()).needsChecking(any());
        assertTrue(refusedAudits.isEmpty());
    }

    @Test
    @DisplayName("should still quarantine when CARLOS cannot read its own copy, and mark nothing")
    void shouldQuarantine_whenCarlosCannotReadItsOwnCopy() throws Exception {
        var row = heldCopy(DELIVERY, 7L);
        when(sender.load(row)).thenThrow(new IllegalStateException("FAKE snapshot that cannot be opened"));
        portalSends(expiredDelivery(1, NOW - 60, KNOWN_RECIPIENT, DELIVERY));
        assertEquals(PortalMyCarlosDeliverySyncService.Result.QUARANTINED, collector().poll());
        assertEquals(List.of("invalid_proof"), quarantined);
        assertTrue(acks.isEmpty());
        verify(outbox, never()).needsChecking(any());
        assertTrue(refusedAudits.isEmpty());
    }

    @Test
    @DisplayName("should quarantine, and mark nothing, when the receipt check cannot read CARLOS's own copy")
    void shouldQuarantine_whenTheReceiptCheckCannotReadCarlosOwnCopy() throws Exception {
        // The first load passes; the check reads the copy again (and a picked-up copy's kept receipt), and that
        // read fails on CARLOS's side. It is not the portal's event that is wrong, so nothing is marked.
        var row = heldCopy(DELIVERY, 7L);
        when(sender.checkReceipt(org.mockito.ArgumentMatchers.same(row), anyString()))
                .thenThrow(new PortalMyCarlosDeliveryOutboxService.LocalCopyUnreadable(
                        new IllegalStateException("FAKE snapshot that cannot be opened the second time")));
        portalSends(pickedUp(1, NOW - 60, KNOWN_RECIPIENT, DELIVERY));
        assertEquals(PortalMyCarlosDeliverySyncService.Result.QUARANTINED, collector().poll());
        assertEquals(List.of("invalid_proof"), quarantined);
        assertTrue(acks.isEmpty());
        verify(outbox, never()).needsChecking(any());
        verify(sender, never()).keepReceipt(any(), anyString());
        assertTrue(refusedAudits.isEmpty());
    }

    @Test
    @DisplayName("should write no refused-receipt audit when the collection holding it does not commit")
    void shouldNotAuditRefusedReceipt_whenCollectionFails() throws Exception {
        heldCopy(DELIVERY, 7L);
        when(sender.checkReceipt(any(), anyString())).thenThrow(new IllegalArgumentException("FAKE receipt that fails its check"));
        portalSends(pickedUp(1, NOW - 60, KNOWN_RECIPIENT, DELIVERY));
        org.mockito.Mockito.doThrow(new IllegalStateException("FAKE commit failure")).when(events)
                .commitThrough(anyString(), anyString(), anyLong(), anyLong());
        assertThrows(IllegalStateException.class, () -> collector().poll());
        assertTrue(refusedAudits.isEmpty());
        assertTrue(acks.isEmpty());
    }

    // The patient's own stop and resume (binding events: no device, no delivery, no proof).

    private static ObjectNode bindingEvent(long sequence, String kind, long occurredAt, String recipient, String by) {
        var event = envelope(sequence, kind, occurredAt, recipient);
        event.putNull("device_key_id");
        event.putNull("delivery_id");
        event.putObject("payload").put("by", by);
        return event;
    }
    private void knownBinding(int demographic) {
        var binding = mock(PortalMyCarlosPatientBinding.class);
        when(binding.recipientId()).thenReturn(KNOWN_RECIPIENT);
        when(binding.demographicNo()).thenReturn(demographic);
        when(bindings.findByClinicRecipientForUpdate(CLINIC, KNOWN_RECIPIENT)).thenReturn(Optional.of(binding));
    }

    @Test
    @DisplayName("should record the patient's stop for a binding CARLOS knows and fence that patient's copies")
    void shouldStopSendingToPatient_whenPortalReportsTheirStop() throws Exception {
        knownBinding(4242);
        when(outbox.stopSending(anyString(), anyString(), org.mockito.ArgumentMatchers.anyInt(), anyString(), anyLong(), anyLong()))
                .thenReturn(true);
        portalSends(bindingEvent(1, "sending_stopped", NOW - 30, KNOWN_RECIPIENT, "patient"));
        assertEquals(PortalMyCarlosDeliverySyncService.Result.COLLECTED, collector().poll());
        verify(outbox).stopSending(CLINIC, KNOWN_RECIPIENT, 4242, "patient", 1L, NOW - 30);
        verify(outbox, never()).resumeSending(anyString(), anyString(), anyString(), anyLong(), anyLong());
        verify(outbox, never()).fenceDevice(anyString(), anyString());
        verify(devices, never()).findByKidForUpdate(any());
        assertEquals(List.of("1:sending_stopped:false"), recorded);
        assertEquals(List.of(1L), acks);
        assertTrue(quarantined.isEmpty());
        assertTrue(audited.isEmpty());
        assertEquals(List.of("clinic-a:1:sending_stopped:4242:patient"), choices);
    }

    @Test
    @DisplayName("should apply a stop and the resume after it in feed order")
    void shouldApplyStopThenResume_inFeedOrder() throws Exception {
        knownBinding(4242);
        when(outbox.stopSending(anyString(), anyString(), org.mockito.ArgumentMatchers.anyInt(), anyString(), anyLong(), anyLong()))
                .thenReturn(true);
        when(outbox.resumeSending(anyString(), anyString(), anyString(), anyLong(), anyLong())).thenReturn(true);
        portalSends(bindingEvent(1, "sending_stopped", NOW - 60, KNOWN_RECIPIENT, "device"),
                bindingEvent(2, "sending_resumed", NOW - 30, KNOWN_RECIPIENT, "patient"));
        assertEquals(PortalMyCarlosDeliverySyncService.Result.COLLECTED, collector().poll());
        var order = org.mockito.Mockito.inOrder(outbox);
        order.verify(outbox).stopSending(CLINIC, KNOWN_RECIPIENT, 4242, "device", 1L, NOW - 60);
        order.verify(outbox).resumeSending(CLINIC, KNOWN_RECIPIENT, "patient", 2L, NOW - 30);
        assertEquals(List.of("1:sending_stopped:false", "2:sending_resumed:false"), recorded);
        assertEquals(List.of(2L), acks);
        assertEquals(List.of("clinic-a:1:sending_stopped:4242:device", "clinic-a:2:sending_resumed:4242:patient"), choices);
    }

    @Test
    @DisplayName("should not audit a stop or resume that changed nothing")
    void shouldNotAuditChoice_whenNothingChanged() throws Exception {
        knownBinding(4242);
        portalSends(bindingEvent(1, "sending_stopped", NOW - 60, KNOWN_RECIPIENT, "patient"),
                bindingEvent(2, "sending_resumed", NOW - 30, KNOWN_RECIPIENT, "patient"));
        // The mock DAO answers false: a repeated stop, then a resume with nothing to lift.
        assertEquals(PortalMyCarlosDeliverySyncService.Result.COLLECTED, collector().poll());
        verify(outbox).stopSending(CLINIC, KNOWN_RECIPIENT, 4242, "patient", 1L, NOW - 60);
        verify(outbox).resumeSending(CLINIC, KNOWN_RECIPIENT, "patient", 2L, NOW - 30);
        assertTrue(choices.isEmpty());
        assertEquals(List.of(2L), acks);
    }

    @Test
    @DisplayName("should write no stop audit when the collection holding the stop does not commit")
    void shouldNotAuditStop_whenCollectionFails() throws Exception {
        knownBinding(4242);
        when(outbox.stopSending(anyString(), anyString(), org.mockito.ArgumentMatchers.anyInt(), anyString(), anyLong(), anyLong()))
                .thenReturn(true);
        portalSends(bindingEvent(1, "sending_stopped", NOW - 30, KNOWN_RECIPIENT, "patient"));
        org.mockito.Mockito.doThrow(new IllegalStateException("FAKE commit failure")).when(events)
                .commitThrough(anyString(), anyString(), anyLong(), anyLong());
        assertThrows(IllegalStateException.class, () -> collector().poll());
        assertTrue(choices.isEmpty());
        assertTrue(acks.isEmpty());
    }

    @Test
    @DisplayName("should pass over a settled stop for a recipient CARLOS has no binding for")
    void shouldPassOverSettledStop_whenCarlosHasNoBinding() throws Exception {
        portalSends(bindingEvent(1, "sending_stopped", NOW - 3600, UNKNOWN_RECIPIENT, "patient"));
        assertEquals(PortalMyCarlosDeliverySyncService.Result.COLLECTED, collector().poll());
        assertEquals(List.of("1:sending_stopped:false"), recorded);
        assertEquals(List.of("clinic-a:1:sending_stopped"), audited);
        verify(outbox, never()).stopSending(anyString(), anyString(), org.mockito.ArgumentMatchers.anyInt(), anyString(), anyLong(), anyLong());
        assertTrue(choices.isEmpty());
        verify(devices, never()).findByKidForUpdate(any());
    }

    @Test
    @DisplayName("should hold a young stop for a recipient CARLOS has no binding for, as any unknown event")
    void shouldHoldYoungStop_whenCarlosHasNoBindingYet() throws Exception {
        portalSends(bindingEvent(1, "sending_stopped", NOW - 60, UNKNOWN_RECIPIENT, "patient"));
        assertEquals(PortalMyCarlosDeliverySyncService.Result.QUARANTINED, collector().poll());
        assertEquals(List.of("unknown_binding"), quarantined);
        assertTrue(recorded.isEmpty());
        assertTrue(acks.isEmpty());
        verify(outbox, never()).stopSending(anyString(), anyString(), org.mockito.ArgumentMatchers.anyInt(), anyString(), anyLong(), anyLong());
    }

    @Test
    @DisplayName("should acknowledge the passed-over prefix and hold the first event that may still become known")
    void shouldAcknowledgePassedOverPrefix_beforeAYoungUnknownEvent() throws Exception {
        portalSends(deviceRemoved(1, NOW - 3600, UNKNOWN_RECIPIENT), deviceRemoved(2, NOW - 30, UNKNOWN_RECIPIENT));
        assertEquals(PortalMyCarlosDeliverySyncService.Result.QUARANTINED, collector().poll());
        assertEquals(1, committed);
        assertEquals(List.of(1L), acks);
        assertEquals(List.of("1:device_removed:false"), recorded);
        assertEquals(List.of("clinic-a:1:device_removed"), audited);
        assertEquals(List.of("unknown_binding"), quarantined);
    }
}
