/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.fax.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.apache.hc.core5.http.NameValuePair;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Unit tests for SRFax API request construction in {@link SRFaxProviderClient}.
 *
 * <p>Uses a test subclass that overrides the {@code protected postForm(String, List)} seam to
 * capture the endpoint and form parameters each operation builds, and to return canned JSON
 * responses. No sockets are opened; only dummy credentials are used.</p>
 *
 * <p>Pins the SRFax API contract per operation: {@code Queue_Fax} with normalized caller ID /
 * destination numbers, unread-only {@code Get_Fax_Inbox} polling, {@code Retrieve_Fax} download
 * without a mark-as-viewed side effect, {@code Update_Viewed_Status} for mark-as-read, and
 * {@code Stop_Fax} cancellation semantics (including the already-completed outcome).</p>
 *
 * @since 2026-08-21
 * @see SRFaxProviderClient
 */
@Tag("unit")
@Tag("fax")
@Tag("srfax")
@DisplayName("SRFaxProviderClient request construction")
class SRFaxProviderClientRequestConstructionUnitTest extends CarlosUnitTestBase {

    private static final String DUMMY_ACCESS_ID = "test-access-id";
    private static final String DUMMY_ACCESS_PWD = "test-access-pwd";

    private final ObjectMapper objectMapper = new ObjectMapper();

    private CapturingSRFaxProviderClient client;
    private FaxConfig config;

    /**
     * Test subclass that intercepts the postForm() transport seam, recording the request that
     * production code built and returning a canned parsed response instead of doing HTTP.
     */
    private static final class CapturingSRFaxProviderClient extends SRFaxProviderClient {
        private String capturedEndpoint;
        private List<NameValuePair> capturedParams;
        private JsonNode cannedResponse;

        @Override
        protected JsonNode postForm(String endpoint, List<NameValuePair> params) {
            this.capturedEndpoint = endpoint;
            this.capturedParams = params;
            return cannedResponse;
        }

        @Override
        protected JsonNode postDocument(String endpoint, List<NameValuePair> params, Path file, String legacyDocument)
                throws FaxProviderException {
            try (var input = FaxDocumentEntity.openDocument(file, legacyDocument)) {
                var captured = new java.util.ArrayList<NameValuePair>(params);
                captured.add(new org.apache.hc.core5.http.message.BasicNameValuePair("sFileContent_1",
                        Base64.getEncoder().encodeToString(input.readAllBytes())));
                return postForm(endpoint, captured);
            } catch (java.io.IOException e) {
                throw new FaxProviderException("Test document read failed", e);
            }
        }

        @Override
        protected FaxDownload downloadDocument(String endpoint, List<NameValuePair> params) throws FaxProviderException {
            postForm(endpoint, params);
            try {
                return FaxDownload.read(new org.apache.hc.core5.http.io.entity.StringEntity(cannedResponse.toString(),
                        org.apache.hc.core5.http.ContentType.APPLICATION_JSON), new ObjectMapper(), "Result");
            } catch (java.io.IOException e) {
                throw new FaxProviderException("Test response read failed", e);
            }
        }
    }

    @BeforeEach
    void setUp() {
        client = new CapturingSRFaxProviderClient();

        // Mocked FaxConfig bypasses the EncryptionUtils dependency in getFaxPasswd()
        // (setFaxPasswd() encrypts; the getter decrypts). Dummy credentials only.
        config = mock(FaxConfig.class);
        when(config.getProviderType()).thenReturn(FaxConfig.ProviderType.SRFAX);
        when(config.getFaxUser()).thenReturn(DUMMY_ACCESS_ID);
        when(config.getFaxPasswd()).thenReturn(DUMMY_ACCESS_PWD);
        when(config.getFaxNumber()).thenReturn("1(905)555-1234");
        when(config.getSenderEmail()).thenReturn("fax-test@example.com");
    }

    private void respondWith(String json) throws Exception {
        client.cannedResponse = objectMapper.readTree(json);
    }

    /** Returns the first captured form parameter value for the given name, or null. */
    private String param(String name) {
        assertThat(client.capturedParams).as("captured form parameters").isNotNull();
        return client.capturedParams.stream()
                .filter(p -> p.getName().equals(name))
                .map(NameValuePair::getValue)
                .findFirst()
                .orElse(null);
    }

    private boolean hasParam(String name) {
        return client.capturedParams != null
                && client.capturedParams.stream().anyMatch(p -> p.getName().equals(name));
    }

    // --- Queue_Fax (sendFax) ---

    @Test
    @DisplayName("should send Queue_Fax params with normalized caller ID and destination")
    void shouldSendQueueFaxParams_withNormalizedNumbers(@TempDir Path tempDir) throws Exception {
        // Given
        Path document = tempDir.resolve("test-fax.pdf");
        byte[] documentBytes = "%PDF-1.4 test".getBytes(StandardCharsets.UTF_8);
        Files.write(document, documentBytes);

        FaxJob faxJob = new FaxJob();
        faxJob.setDestination("905-555-9999");
        faxJob.setFile_name("test-fax.pdf");

        respondWith("{\"Status\":\"Success\",\"Result\":\"12345678\"}");

        // When
        FaxJob result = client.sendFax(config, faxJob, document);

        // Then - request contract
        assertThat(param("action")).isEqualTo("Queue_Fax");
        assertThat(param("access_id")).isEqualTo(DUMMY_ACCESS_ID);
        assertThat(param("access_pwd")).isEqualTo(DUMMY_ACCESS_PWD);
        assertThat(param("sResponseFormat")).isEqualTo("JSON");
        assertThat(param("sFaxType")).isEqualTo("SINGLE");
        // Config number "1(905)555-1234" normalizes to a 10-digit caller ID
        assertThat(param("sCallerID")).isEqualTo("9055551234");
        // Destination "905-555-9999" normalizes to an 11-digit dialable number
        assertThat(param("sToFaxNumber")).isEqualTo("19055559999");
        assertThat(param("sFileName_1")).isEqualTo("test-fax.pdf");
        assertThat(param("sFileContent_1"))
                .isEqualTo(Base64.getEncoder().encodeToString(documentBytes));

        // And the provider job id from Result is carried into the returned job
        assertThat(result.getJobId()).isEqualTo(12345678L);
        assertThat(result.getStatus()).isEqualTo(FaxJob.STATUS.SENT);
    }

    @Test
    @DisplayName("should throw FaxProviderException when Queue_Fax Result is non-numeric")
    void shouldThrowFaxProviderException_whenQueueFaxResultIsNonNumeric(@TempDir Path tempDir) throws Exception {
        // Given - SRFax claims Success but the job id cannot be parsed; the job would be
        // untrackable, so the client must fail (non-transient) instead of reporting SENT
        Path document = tempDir.resolve("doc.pdf");
        Files.write(document, "%PDF-1.4".getBytes(StandardCharsets.UTF_8));
        FaxJob faxJob = new FaxJob();
        faxJob.setDestination("905-555-9999");
        faxJob.setFile_name("doc.pdf");

        respondWith("{\"Status\":\"Success\",\"Result\":\"abc\"}");

        // Then
        assertThatThrownBy(() -> client.sendFax(config, faxJob, document))
                .isInstanceOfSatisfying(FaxProviderException.class, e -> assertThat(e.isOutcomeUnknown()).isTrue())
                .hasMessageContaining("non-numeric");
    }

    @Test
    @DisplayName("should throw FaxProviderException when Queue_Fax Result is missing")
    void shouldThrowFaxProviderException_whenQueueFaxResultMissing(@TempDir Path tempDir) throws Exception {
        // Given - Success status but no Result: no job id was returned at all
        Path document = tempDir.resolve("doc.pdf");
        Files.write(document, "%PDF-1.4".getBytes(StandardCharsets.UTF_8));
        FaxJob faxJob = new FaxJob();
        faxJob.setDestination("905-555-9999");
        faxJob.setFile_name("doc.pdf");

        respondWith("{\"Status\":\"Success\"}");

        // Then
        assertThatThrownBy(() -> client.sendFax(config, faxJob, document))
                .isInstanceOfSatisfying(FaxProviderException.class, e -> assertThat(e.isOutcomeUnknown()).isTrue())
                .hasMessageContaining("no job id");
    }

    // --- Get_Fax_Inbox (listInboundFaxes) ---

    @Test
    @DisplayName("should request unread-only faxes when listing the inbox")
    void shouldRequestUnreadOnly_whenListingInbox() throws Exception {
        // Given - unread-only pull is the SRFax duplicate-prevention policy
        respondWith("{\"Status\":\"Success\",\"Result\":[]}");

        // When
        List<FaxJob> faxes = client.listInboundFaxes(config);

        // Then
        assertThat(param("action")).isEqualTo("Get_Fax_Inbox");
        assertThat(param("sViewedStatus")).isEqualTo("UNREAD");
        assertThat(param("access_id")).isEqualTo(DUMMY_ACCESS_ID);
        assertThat(faxes).isEmpty();
    }

    /** Lists one inbox row with the given extra fields and returns the wall-clock time of its fax here. */
    private java.time.LocalDateTime receivedAt(String fields) throws Exception {
        respondWith("{\"Status\":\"Success\",\"Result\":[{\"FileName\":\"20150430124505-6104-19_1|777\","
                + "\"CallerID\":\"5555550100\"" + fields + "}]}");
        return java.time.LocalDateTime.ofInstant(client.listInboundFaxes(config).getFirst().getStamp().toInstant(),
                java.time.ZoneId.systemDefault());
    }

    @ParameterizedTest
    @CsvSource({
            "Apr 30/15 02:45 PM, 2015-04-30T14:45",
            "Dec 05/2025 11:59 pm, 2025-12-05T23:59",
            "Jan 1/26 12:05 AM, 2026-01-01T00:05"})
    @DisplayName("should date a received fax by the provider's arrival time, not by the import")
    void shouldDateTheFaxByItsArrival_whenListedLater(String date, java.time.LocalDateTime arrival) throws Exception {
        // The epoch time is shifted to the account's zone, so it must not decide the day.
        assertThat(receivedAt(",\"Date\":\"" + date + "\",\"EpochTime\":1430423105")).isEqualTo(arrival);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "", ",\"Date\":null", ",\"Date\":\"\"", ",\"Date\":\"04/05/2015 14:45\"", ",\"Date\":\"Apr 31/15 02:45 PM\"",
            ",\"Date\":\"Apr 30/99 02:45 PM\""})
    @DisplayName("should fall back to the listing time when the arrival time is missing, unreadable or in the future")
    void shouldUseTheListingTime_whenTheArrivalTimeIsUnusable(String fields) throws Exception {
        assertThat(receivedAt(fields)).isCloseTo(java.time.LocalDateTime.now(),
                org.assertj.core.api.Assertions.within(1, java.time.temporal.ChronoUnit.MINUTES));
    }

    @Test
    @DisplayName("should give a fax without a file name the same name at every poll")
    void shouldKeepTheNameOfAnUnnamedFax_betweenPolls() throws Exception {
        respondWith("{\"Status\":\"Success\",\"Result\":[{\"CallerID\":\"5555550100\","
                + "\"Date\":\"Apr 30/15 02:45 PM\",\"EpochTime\":1430423105}]}");

        String first = client.listInboundFaxes(config).getFirst().getFile_name();
        Thread.sleep(5);

        assertThat(first).isNotBlank();
        assertThat(client.listInboundFaxes(config).getFirst().getFile_name()).isEqualTo(first);
    }

    // --- Retrieve_Fax (downloadFax) ---

    @Test
    @DisplayName("should not send mark-as-viewed when downloading a fax")
    void shouldNotSendMarkAsViewed_whenDownloadingFax() throws Exception {
        // Given - download must be side-effect free; mark-as-read is a separate later phase
        FaxJob fax = new FaxJob();
        fax.setFile_name("20260821124500-1234-1_1|555777");

        respondWith("{\"Status\":\"Success\",\"Result\":\"QkFTRTY0LURPQw==\"}");

        // When
        FaxJob downloaded = client.downloadFax(config, fax);

        // Then
        assertThat(param("action")).isEqualTo("Retrieve_Fax");
        assertThat(param("sFaxFileName")).isEqualTo("20260821124500-1234-1_1|555777");
        assertThat(param("sDirection")).isEqualTo("IN");
        assertThat(param("sFaxFormat")).isEqualTo("PDF");
        assertThat(hasParam("sMarkasViewed")).as("download must not flip the viewed flag").isFalse();
        try {
            assertThat(downloaded.getDocument()).isNull();
            assertThat(Files.readString(downloaded.getDocumentPath())).isEqualTo("BASE64-DOC");
        } finally {
            Files.deleteIfExists(downloaded.getDocumentPath());
        }
    }

    // --- Update_Viewed_Status (markFaxAsRead) ---

    @Test
    @DisplayName("should use Update_Viewed_Status action when marking fax as read")
    void shouldUseUpdateViewedStatusAction_whenMarkingFaxAsRead() throws Exception {
        // Given - mark-as-read flips the flag without re-downloading the document
        FaxJob fax = new FaxJob();
        fax.setFile_name("20260821124500-1234-1_1|555777");

        respondWith("{\"Status\":\"Success\",\"Result\":\"true\"}");

        // When
        client.markFaxAsRead(config, fax);

        // Then
        assertThat(param("action")).isEqualTo("Update_Viewed_Status");
        assertThat(param("sFaxFileName")).isEqualTo("20260821124500-1234-1_1|555777");
        assertThat(param("sDirection")).isEqualTo("IN");
        assertThat(param("sMarkasViewed")).isEqualTo("Y");
    }

    // --- Stop_Fax (cancelFax) ---

    @Test
    @DisplayName("should send Stop_Fax with sFaxDetailsID when cancelling")
    void shouldSendStopFaxWithFaxDetailsId_whenCancelling() throws Exception {
        // Given
        FaxJob faxJob = new FaxJob();
        faxJob.setJobId(987654L);

        respondWith("{\"Status\":\"Success\",\"Result\":\"Fax Cancelled\"}");

        // When
        FaxJob cancelled = client.cancelFax(config, faxJob);

        // Then
        assertThat(param("action")).isEqualTo("Stop_Fax");
        assertThat(param("sFaxDetailsID")).isEqualTo("987654");
        assertThat(cancelled.getStatus()).isEqualTo(FaxJob.STATUS.CANCELLED);
        assertThat(cancelled.getStatusString()).isEqualTo("Fax Cancelled");
    }

    @Test
    @DisplayName("should return SENT when cancel reports the transmission already completed")
    void shouldReturnSentStatus_whenCancelReportsTransmissionCompleted() throws Exception {
        // Given - SRFax reports Status=Success even when the fax already went out and could
        // NOT be cancelled; the job must not be falsely recorded as cancelled
        FaxJob faxJob = new FaxJob();
        faxJob.setJobId(987654L);

        respondWith("{\"Status\":\"Success\",\"Result\":\"Fax transmission completed\"}");

        // When
        FaxJob result = client.cancelFax(config, faxJob);

        // Then
        assertThat(result.getStatus()).isEqualTo(FaxJob.STATUS.SENT);
        assertThat(result.getStatusString()).isEqualTo("Fax transmission completed");
    }

    @Test
    @DisplayName("should throw FaxProviderException when cancelling a job without a provider job id")
    void shouldThrowFaxProviderException_whenCancellingJobWithoutProviderJobId() {
        // Given - a job never queued with SRFax has no FaxDetailsID to cancel
        FaxJob faxJob = new FaxJob();

        // Then - fails before any transport call is made
        assertThatThrownBy(() -> client.cancelFax(config, faxJob))
                .isInstanceOf(FaxProviderException.class)
                .hasMessageContaining("no provider job id");
        assertThat(client.capturedEndpoint).as("no request may be sent without a job id").isNull();
    }

    // --- Credential hygiene ---

    @Test
    @DisplayName("should not leak credentials in exception messages")
    void shouldNotLeakCredentials_inExceptionMessages() throws Exception {
        // Given - a provider-reported failure; its message surfaces in Manage Faxes / logs
        respondWith("{\"Status\":\"Failed\",\"Result\":\"Access denied\"}");

        // Then - neither access_id nor access_pwd may appear in the exception text
        assertThatThrownBy(() -> client.listInboundFaxes(config))
                .isInstanceOf(FaxProviderException.class)
                .satisfies(e -> {
                    assertThat(e.getMessage()).doesNotContain(DUMMY_ACCESS_ID);
                    assertThat(e.getMessage()).doesNotContain(DUMMY_ACCESS_PWD);
                });
    }

    // --- Number normalization helpers ---

    /**
     * Direct tests of the package-visible normalization helpers used by sendFax():
     * {@code toCallerId10} (SRFax requires a 10-digit caller ID) and {@code toDialableNumber}
     * (North American destinations normalize to 11 digits; longer international digit
     * strings pass through for provider-side validation).
     */
    @Nested
    @DisplayName("number normalization helpers")
    class NumberNormalizationTests {

        @ParameterizedTest(name = "\"{0}\" -> \"{1}\"")
        @CsvSource({
                "9055551234,       9055551234",
                "19055551234,      9055551234",
                "1(905)555-1234,   9055551234",
                "905-555-1234,     9055551234",
                "+1 905 555 1234,  9055551234"
        })
        @DisplayName("should normalize caller ID to ten digits")
        void shouldNormalizeCallerId_toTenDigits(String raw, String expected) throws Exception {
            assertThat(client.toCallerId10(raw)).isEqualTo(expected);
        }

        @ParameterizedTest(name = "\"{0}\" rejected")
        @ValueSource(strings = {"12345", "905555123", "123456789012", "29055551234", "", "abc"})
        @DisplayName("should throw FaxProviderException for caller ID that cannot normalize to ten digits")
        void shouldThrowFaxProviderException_forUnnormalizableCallerId(String raw) {
            assertThatThrownBy(() -> client.toCallerId10(raw))
                    .isInstanceOf(FaxProviderException.class)
                    .hasMessageContaining("10 digits");
        }

        @Test
        @DisplayName("should throw FaxProviderException for null caller ID")
        void shouldThrowFaxProviderException_forNullCallerId() {
            assertThatThrownBy(() -> client.toCallerId10(null))
                    .isInstanceOf(FaxProviderException.class)
                    .hasMessageContaining("10 digits");
        }

        @ParameterizedTest(name = "\"{0}\" -> \"{1}\"")
        @CsvSource({
                "9055559999,          19055559999",
                "19055559999,         19055559999",
                "905-555-9999,        19055559999",
                "(905) 555-9999,      19055559999",
                "+1 905 555 9999,     19055559999",
                "442071234567,        442071234567",
                "011442071234567,     011442071234567"
        })
        @DisplayName("should normalize NA destinations and pass through dialed digit strings")
        void shouldNormalizeDestination_withInternationalPassThrough(String raw, String expected) throws Exception {
            assertThat(client.toDialableNumber(raw)).isEqualTo(expected);
        }

        @ParameterizedTest(name = "\"{0}\" -> \"{1}\"")
        @CsvSource({
                "+44 20 7123 4567,    011442071234567",
                "+7 495 123 4567,     01174951234567",
                "+61 2 9876 5432,     01161298765432"
        })
        @DisplayName("should convert E.164 international destinations to the 011-dialed form")
        void shouldConvertPlusPrefixedDestination_toDialedInternationalForm(String raw, String expected) throws Exception {
            // SRFax requires international numbers dialed as from a land line (011 + CC + number);
            // a bare +CC digit string is a format the provider rejects regardless of account
            // international enablement, so the '+' must become the 011 prefix, not be discarded.
            assertThat(client.toDialableNumber(raw)).isEqualTo(expected);
        }

        @ParameterizedTest(name = "\"{0}\" rejected")
        @ValueSource(strings = {"905555", "1234567890123456", "", "abc"})
        @DisplayName("should throw FaxProviderException for destination outside the dialable digit range")
        void shouldThrowFaxProviderException_forUnnormalizableDestination(String raw) {
            assertThatThrownBy(() -> client.toDialableNumber(raw))
                    .isInstanceOf(FaxProviderException.class)
                    .hasMessageContaining("10-15 digits");
        }

        @ParameterizedTest(name = "\"{0}\" rejected")
        @ValueSource(strings = {"+1234", "+1234567890123456"})
        @DisplayName("should throw FaxProviderException for E.164 destination outside the international digit range")
        void shouldThrowFaxProviderException_forUnnormalizableInternationalDestination(String raw) {
            assertThatThrownBy(() -> client.toDialableNumber(raw))
                    .isInstanceOf(FaxProviderException.class)
                    .hasMessageContaining("8-15 digits");
        }

        @Test
        @DisplayName("should throw FaxProviderException for null destination")
        void shouldThrowFaxProviderException_forNullDestination() {
            assertThatThrownBy(() -> client.toDialableNumber(null))
                    .isInstanceOf(FaxProviderException.class)
                    .hasMessageContaining("10-15 digits");
        }
    }
}
