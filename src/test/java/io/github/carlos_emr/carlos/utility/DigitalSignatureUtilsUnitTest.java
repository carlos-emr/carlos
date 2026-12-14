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
package io.github.carlos_emr.carlos.utility;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.commn.dao.DigitalSignatureDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link DigitalSignatureUtils#storeDigitalSignatureFromTempFileToDB}.
 *
 * <p>Pins the behaviour of the {@code readAllBytes()} read: the persisted signature image must be a
 * byte-for-byte copy of the collected file, for both a small payload (the previous fixed 256&nbsp;KB
 * array persisted trailing padding) and a payload larger than that array (which would have been
 * truncated). The image is PHI, so an exact copy matters clinically and legally.</p>
 *
 * <p>The temp file is written to the real {@code java.io.tmpdir} under a request id issued to the
 * test's session (and deleted afterward) because {@link DigitalSignatureUtils#getTempFilePath}
 * derives the path from that system property; the persisting DAO is mocked via
 * {@link CarlosUnitTestBase}. Also covers how request ids are issued to a session and checked.</p>
 *
 * @since 2026-06-01
 */
@DisplayName("DigitalSignatureUtils.storeDigitalSignatureFromTempFileToDB")
class DigitalSignatureUtilsUnitTest extends CarlosUnitTestBase {

    private static final int DEMOGRAPHIC_ID = 1373;

    private LoggedInInfo loggedInInfo;
    private MockHttpSession session;
    private final List<Path> writtenFiles = new ArrayList<>();

    @Test
    void shouldKeepUploadReceiptsAndPadLocksBoundedPerSession() {
        MockHttpSession uploads = new MockHttpSession();
        var receipts = DigitalSignatureUtils.uploadReceipts(uploads);
        List<DigitalSignatureUtils.UploadIdentity> identities = new ArrayList<>();
        Object lastLock = null;
        for (int i = 0; i < DigitalSignatureUtils.MAX_ISSUED_REQUEST_IDS; i++) {
            String id = DigitalSignatureUtils.generateSignatureRequestId(uploads);
            lastLock = receipts.lockFor(uploads, id);
            var key = new DigitalSignatureUtils.UploadIdentity(id, DEMOGRAPHIC_ID, "999998", 1, null, "digest");
            receipts.remember(uploads, key, i + 1);
            identities.add(key);
        }
        var latest = identities.getLast();
        assertThat(receipts.lockFor(uploads, latest.requestId())).isSameAs(lastLock);

        String nextPad = DigitalSignatureUtils.generateSignatureRequestId(uploads);
        assertThat(receipts.lockFor(uploads, nextPad)).isNotSameAs(lastLock);
        var next = new DigitalSignatureUtils.UploadIdentity(nextPad, DEMOGRAPHIC_ID, "999998", 1, null, "digest");
        receipts.remember(uploads, next, 777);

        assertThat(receipts.lookup(uploads, identities.getFirst())).isEqualTo(new DigitalSignatureUtils.UploadLookup(false, null));
        assertThat(receipts.lookup(uploads, latest).signatureId()).isEqualTo(DigitalSignatureUtils.MAX_ISSUED_REQUEST_IDS);
        assertThat(DigitalSignatureUtils.uploadReceipts(uploads).lookup(uploads, next).signatureId()).isEqualTo(777);
        var otherSession = new MockHttpSession();
        assertThat(DigitalSignatureUtils.uploadReceipts(otherSession).lookup(otherSession, next))
                .isEqualTo(new DigitalSignatureUtils.UploadLookup(false, null));
        receipts.remember(uploads, identities.getFirst(), 888);
        assertThat(receipts.lookup(uploads, latest).signatureId()).isEqualTo(DigitalSignatureUtils.MAX_ISSUED_REQUEST_IDS);
    }

    @BeforeEach
    void setUp() {
        session = new MockHttpSession();
        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(loggedInInfo.getSession()).thenReturn(session);

        SystemPreferencesDao systemPreferencesDao = createAndRegisterMock(SystemPreferencesDao.class);
        when(systemPreferencesDao.isReadBooleanPreference(
                SystemPreferences.CLINIC_SETTINGS_KEYS.enable_digital_signatures)).thenReturn(true);

        // storeDigitalSignatureFromTempFileToDB persists via SpringUtils.getBean(DigitalSignatureDao.class).
        createAndRegisterMock(DigitalSignatureDao.class);
    }

    @AfterEach
    void cleanUpFiles() throws IOException {
        for (Path p : writtenFiles) {
            Files.deleteIfExists(p);
        }
    }

    @Test
    @DisplayName("should issue random 32-character hex request IDs")
    void shouldIssueRandomHexRequestIds_forEachCall() {
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < 50; i++) {
            ids.add(DigitalSignatureUtils.generateSignatureRequestId(session));
        }

        assertThat(ids)
                .hasSize(50)
                .allMatch(id -> id.matches("[0-9a-f]{32}"));
    }

    @Test
    @DisplayName("should accept a request ID only in the session it was issued to")
    void shouldAcceptRequestId_onlyInItsOwnSession() {
        String issued = DigitalSignatureUtils.generateSignatureRequestId(session);

        assertThat(DigitalSignatureUtils.isIssued(session, issued)).isTrue();
        assertThat(DigitalSignatureUtils.isIssued(new MockHttpSession(), issued)).isFalse();
        assertThat(DigitalSignatureUtils.isIssued(null, issued)).isFalse();
    }

    @Test
    @DisplayName("should refuse request IDs that were never issued")
    void shouldRefuseRequestIds_whenNeverIssued() {
        DigitalSignatureUtils.generateSignatureRequestId(session);

        assertThat(DigitalSignatureUtils.isIssued(session, "00000000000000000000000000000000")).isFalse();
        assertThat(DigitalSignatureUtils.isIssued(session, "9999981700000000000")).isFalse();
        assertThat(DigitalSignatureUtils.isIssued(session, "")).isFalse();
        assertThat(DigitalSignatureUtils.isIssued(session, null)).isFalse();
    }

    @Test
    @DisplayName("should refuse any request ID in a session never issued one, and store nothing in it")
    void shouldRefuseRequestId_whenSessionWasNeverIssuedOne() {
        MockHttpSession fresh = new MockHttpSession();

        assertThat(DigitalSignatureUtils.isIssued(fresh, "0123456789abcdef".repeat(2))).isFalse();
        assertThat(fresh.getAttribute(DigitalSignatureUtils.ISSUED_REQUEST_IDS_ATTRIBUTE)).isNull();
    }

    @Test
    @DisplayName("should keep only the most recent request IDs in a session")
    void shouldKeepOnlyRecentRequestIds_whenManyAreIssued() {
        String first = DigitalSignatureUtils.generateSignatureRequestId(session);
        String last = first;
        for (int i = 0; i < DigitalSignatureUtils.MAX_ISSUED_REQUEST_IDS; i++) {
            last = DigitalSignatureUtils.generateSignatureRequestId(session);
        }

        assertThat(DigitalSignatureUtils.isIssued(session, first)).isFalse();
        assertThat(DigitalSignatureUtils.isIssued(session, last)).isTrue();
    }

    @Test
    @DisplayName("should refuse to issue a request ID without a session")
    void shouldRefuseToIssueRequestId_withoutSession() {
        assertThatThrownBy(() -> DigitalSignatureUtils.generateSignatureRequestId(null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRefuseRequestId_afterSessionInvalidation() {
        String issued = DigitalSignatureUtils.generateSignatureRequestId(session);
        session.invalidate();
        assertThat(DigitalSignatureUtils.isIssued(session, issued)).isFalse();
    }

    @Test
    void shouldRetainAllRequestIds_whenTabsOpenConcurrently() throws Exception {
        java.util.List<java.util.concurrent.Future<String>> pending = new java.util.ArrayList<>();
        try (var executor = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 64; i++) {
                pending.add(executor.submit(() -> DigitalSignatureUtils.generateSignatureRequestId(session)));
            }
        }
        Set<String> issued = new HashSet<>();
        for (var result : pending) issued.add(result.get());
        assertThat(issued).hasSize(64).allMatch(id -> DigitalSignatureUtils.isIssued(session, id));
    }

    @Test
    @DisplayName("should include signature request ID in temp filename")
    void shouldIncludeRequestId_inTempFilename() {
        String result = DigitalSignatureUtils.getTempFilePath("abc123");
        assertThat(result).contains("signature_abc123.jpg");
    }

    @Test
    @DisplayName("should use system temp directory for signature temp path")
    void shouldUseSystemTempDir_forSignatureTempPath() {
        String result = DigitalSignatureUtils.getTempFilePath("test");
        assertThat(result).startsWith(System.getProperty("java.io.tmpdir"));
    }

    @Test
    @DisplayName("should expose expected signature request ID key")
    void shouldExposeExpectedSignatureRequestIdKey() {
        assertThat(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY).isEqualTo("signatureRequestId");
    }

    @Test
    @DisplayName("should persist the exact signature bytes for a small payload")
    void shouldPersistExactBytes_forSmallPayload() throws IOException {
        byte[] expected = "small-signature-bytes".getBytes(StandardCharsets.UTF_8);

        DigitalSignature result = storeSignature(expected);

        assertThat(result).isNotNull();
        assertThat(result.getSignatureImage()).isEqualTo(expected);
    }

    @Test
    @DisplayName("should persist the exact signature bytes for a payload larger than the old fixed buffer")
    void shouldPersistExactBytes_forLargePayload() throws IOException {
        // Larger than the removed fixed 256 KB array, so a truncating read would lose the tail.
        byte[] expected = new byte[300_000];
        for (int i = 0; i < expected.length; i++) {
            expected[i] = (byte) (i % 256);
        }

        DigitalSignature result = storeSignature(expected);

        assertThat(result).isNotNull();
        assertThat(result.getSignatureImage()).hasSameSizeAs(expected);
        assertThat(result.getSignatureImage()).isEqualTo(expected);
    }

    @Test
    @DisplayName("should store nothing for a request ID not issued to the session")
    void shouldStoreNothing_whenRequestIdWasNotIssued() throws IOException {
        String foreign = DigitalSignatureUtils.generateSignatureRequestId(new MockHttpSession());
        Path file = Paths.get(DigitalSignatureUtils.getTempFilePath(foreign));
        writtenFiles.add(file);
        Files.write(file, "foreign-signature".getBytes(StandardCharsets.UTF_8));

        assertThat(DigitalSignatureUtils.storeDigitalSignatureFromTempFileToDB(loggedInInfo, foreign, DEMOGRAPHIC_ID))
                .isNull();
    }

    /**
     * Writes {@code bytes} to the temp path the production code will read, then runs the store method.
     * Uses a fresh request id issued to the test session, so concurrent tests do not collide on the
     * shared temp directory.
     */
    private DigitalSignature storeSignature(byte[] bytes) throws IOException {
        String signatureRequestId = DigitalSignatureUtils.generateSignatureRequestId(session);
        Path file = Paths.get(DigitalSignatureUtils.getTempFilePath(signatureRequestId));
        writtenFiles.add(file);
        Files.write(file, bytes);
        return DigitalSignatureUtils.storeDigitalSignatureFromTempFileToDB(loggedInInfo, signatureRequestId, DEMOGRAPHIC_ID);
    }
}
