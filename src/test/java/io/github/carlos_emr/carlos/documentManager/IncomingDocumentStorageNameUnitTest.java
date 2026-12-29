/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.documentManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Unique stored names for filed incoming PDFs, and recovery of their display names.
 *
 * @since 2026-12-07
 */
@Tag("unit")
@Tag("document")
class IncomingDocumentStorageNameUnitTest {

    private static final String STAMP = IncomingDocumentStorageName.stamp(LocalDateTime.of(2026, 12, 7, 9, 5, 3, 42_000_000));

    @Test
    void shouldStampToTheMillisecond_forTheFilingTime() {
        assertThat(STAMP).isEqualTo("20261207090503042");
    }

    @ParameterizedTest
    @ValueSource(strings = {"scan.pdf", "紹介状.pdf", "Fax AB Résumé.pdf", "20240101120000.pdf", "a-b_c.d.pdf"})
    void shouldRoundTripTheDisplayName_forEveryAttempt(String display) {
        String first = IncomingDocumentStorageName.candidate(display, STAMP, 0);
        String retry = IncomingDocumentStorageName.candidate(display, STAMP, 7);

        assertThat(first).isEqualTo(STAMP + "~" + display);
        assertThat(retry).isEqualTo(STAMP + "-7~" + display);
        assertThat(IncomingDocumentStorageName.displayName(first)).isEqualTo(display);
        assertThat(IncomingDocumentStorageName.displayName(retry)).isEqualTo(display);
    }

    @ParameterizedTest
    @ValueSource(strings = {"scan.pdf", "20261206215841紹介状.pdf", "scan_999.pdf", "2026120709050304~x.pdf", "a~b.pdf", ""})
    void shouldLeaveOtherStoredNamesUnchanged_forLegacyAndOtherUploadPaths(String stored) {
        assertThat(IncomingDocumentStorageName.displayName(stored)).isEqualTo(stored);
    }

    @Test
    void shouldReturnNull_forAMissingStoredName() {
        assertThat(IncomingDocumentStorageName.displayName(null)).isNull();
    }

    @Test
    void shouldShortenTheStemAndKeepTheExtension_whenTheStoredNameWouldExceedTheFilesystemLimit() {
        String display = "紹".repeat(120) + ".pdf";

        String stored = IncomingDocumentStorageName.candidate(display, STAMP, 9999);

        assertThat(stored.getBytes(StandardCharsets.UTF_8).length)
                .isLessThanOrEqualTo(IncomingDocumentStorageName.MAX_STORED_NAME_BYTES);
        assertThat(stored).startsWith(STAMP + "-9999~紹").endsWith(".pdf");
        assertThat(IncomingDocumentStorageName.displayName(stored)).matches("紹+\\.pdf");
        // Whole code points only: no replacement characters from a split multi-byte sequence.
        assertThat(stored).doesNotContain("�");
    }

    @Test
    void shouldLeaveRoomForEveryPageCacheName_whenTheDisplayNameIsAtTheLongest() {
        String stored = IncomingDocumentStorageName.candidate("a".repeat(400) + ".pdf", STAMP, 9999);
        // The widest name ManageDocumentController.cacheName can derive: both numbers at their widest int form.
        String widestCacheName = stored + "_" + Integer.MIN_VALUE + "_" + Integer.MIN_VALUE + "dpi.png";

        assertThat(stored).endsWith(".pdf");
        assertThat(stored.getBytes(StandardCharsets.UTF_8)).hasSize(IncomingDocumentStorageName.MAX_STORED_NAME_BYTES);
        assertThat(widestCacheName.getBytes(StandardCharsets.UTF_8))
                .hasSize(IncomingDocumentStorageName.FILESYSTEM_NAME_BYTES);
        assertThat((stored + "_1.png").getBytes(StandardCharsets.UTF_8).length)
                .isLessThan(IncomingDocumentStorageName.FILESYSTEM_NAME_BYTES);
    }

    @Test
    void shouldKeepAnExactlyFittingName_whenAtTheByteLimit() {
        String prefix = STAMP + "~";
        String display = "a".repeat(IncomingDocumentStorageName.MAX_STORED_NAME_BYTES - prefix.length() - 4) + ".pdf";

        assertThat(IncomingDocumentStorageName.candidate(display, STAMP, 0)).isEqualTo(prefix + display);
    }

    @ParameterizedTest
    @ValueSource(strings = {"no-extension", ".a-dotted-name-with-no-real-extension", ".pdf-but-the-suffix-is-far-too-long-to-keep"})
    void shouldShortenTheWholeName_whenItHasNoShortExtension(String suffix) {
        String display = "a".repeat(300) + suffix;

        String stored = IncomingDocumentStorageName.candidate(display, STAMP, 0);

        assertThat(stored.getBytes(StandardCharsets.UTF_8)).hasSize(IncomingDocumentStorageName.MAX_STORED_NAME_BYTES);
        assertThat(IncomingDocumentStorageName.displayName(stored)).matches("a+");
    }

    @Test
    void shouldFallBackToAGenericStem_whenOnlyWhitespaceWouldRemain() {
        String display = " ".repeat(300) + ".pdf";

        assertThat(IncomingDocumentStorageName.candidate(display, STAMP, 0)).isEqualTo(STAMP + "~document.pdf");
    }

    @ParameterizedTest
    @ValueSource(strings = {" ", "a~b.pdf"})
    void shouldRefuseADisplayNameThatCannotBeRecovered_whenItIsBlankOrHoldsTheSeparator(String display) {
        assertThatThrownBy(() -> IncomingDocumentStorageName.candidate(display, STAMP, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRefuseAnInvalidStampOrAttempt_forTheFilingContract() {
        assertThatThrownBy(() -> IncomingDocumentStorageName.candidate("scan.pdf", null, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> IncomingDocumentStorageName.candidate("scan.pdf", "2026", 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> IncomingDocumentStorageName.candidate("scan.pdf", STAMP, -1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> IncomingDocumentStorageName.candidate("scan.pdf", STAMP, 10_000))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> IncomingDocumentStorageName.candidate(null, STAMP, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
