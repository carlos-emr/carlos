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
package io.github.carlos_emr.carlos.clinical.summary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The saved-summary keyring file, and sealing with the row, the whole summary key, the patient and the column bound in. */
@Tag("unit")
class SavedSummaryEnvelopeUnitTest {
    private static final String ID = "0f8fad5b-d9cb-469f-a165-70867728950e";
    private static final String OTHER_ID = "7c9e6679-7425-40de-944b-e07fc1f90ae7";
    private static final String SHA = "a".repeat(64);
    private static final byte[] TEXT = "{\"overview\":\"FAKE summary\",\"points\":[]}".getBytes(StandardCharsets.UTF_8);

    private static String key(int fill) {
        byte[] material = new byte[32];
        Arrays.fill(material, (byte) fill);
        return Base64.getEncoder().encodeToString(material);
    }

    private static SavedSummaryKeyring keyring(String text) {
        return SavedSummaryKeyringParser.parse(text.getBytes(StandardCharsets.US_ASCII));
    }

    private static SavedSummaryKeyring one() {
        return keyring("format=1\ncurrent=1\nkey.1=" + key(1) + "\n");
    }

    @Test
    void shouldReadAKeyring_withCommentsAndTwoKeys() {
        var ring = keyring("# saved summaries\nformat=1\r\ncurrent=2\nkey.1=" + key(1) + "\nkey.2=" + key(2) + "\n\n");
        assertThat(ring.currentKeyId()).isEqualTo(2);
        assertThat(ring.keyIds()).containsExactly(1, 2);
        assertThat(ring.toString()).doesNotContain(key(1)).doesNotContain(key(2));
    }

    @Test
    void shouldRefuseABadKeyring_withoutQuotingAValue() {
        String secret = key(7);
        String[] bad = {"", "current=1\nkey.1=" + secret, "format=2\ncurrent=1\nkey.1=" + secret,
                "format=1\nkey.1=" + secret, "format=1\ncurrent=2\nkey.1=" + secret, "format=1\ncurrent=1",
                "format=1\ncurrent=1\nkey.1=" + secret + "\nkey.1=" + secret, "format=1\ncurrent=1\nkey.1=" + secret + "!",
                "format=1\ncurrent=1\nkey.1=" + Base64.getEncoder().encodeToString(new byte[16]),
                "format=1\ncurrent=0\nkey.0=" + secret, "format=1\ncurrent=1\nkey.1=" + secret + "\nsecret=" + secret,
                "format=1\ncurrent=1\nkey.1=" + secret + "\nnot a pair"};
        for (String text : bad) {
            assertThatThrownBy(() -> keyring(text)).as(text.replace(secret, "<key>"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .satisfies(failure -> assertThat(failure.getMessage()).doesNotContain(secret));
        }
    }

    @Test
    void shouldRefuseANonAsciiOrOversizedFile_forTheWholeFile() {
        assertThatThrownBy(() -> SavedSummaryKeyringParser.parse("format=1é".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SavedSummaryKeyringParser.parse(new byte[SavedSummaryKeyringParser.MAX_FILE_BYTES + 1]))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static final int PATIENT = 6002;
    private static final String PROMPT = "c".repeat(64);
    private static final DocumentSummaryKey KEY = new DocumentSummaryKey(56, SHA, "single-document-summary/1", PROMPT,
            "ollama/fake@sha256:01", "en");
    private static final SavedSummaryEnvelope.Column DRAFT = SavedSummaryEnvelope.Column.DRAFT;

    private static DocumentSummaryKey key(int document, String sha, String pipeline, String prompt, String model, String language) {
        return new DocumentSummaryKey(document, sha, pipeline, prompt, model, language);
    }

    @Test
    void shouldOpenWhatItSealed_forTheSameRowKeyPatientAndColumn() {
        var ring = one();
        byte[] sealed = SavedSummaryEnvelope.seal(ring, ID, KEY, PATIENT, DRAFT, TEXT);
        assertThat(new String(sealed, StandardCharsets.ISO_8859_1)).doesNotContain("FAKE summary");
        assertThat(SavedSummaryEnvelope.keyIdOf(sealed)).isEqualTo(1);
        assertThat(SavedSummaryEnvelope.open(ring, ID, KEY, PATIENT, DRAFT, sealed)).isEqualTo(TEXT);
    }

    @Test
    void shouldUseAFreshIv_forEverySeal() {
        var ring = one();
        assertThat(SavedSummaryEnvelope.seal(ring, ID, KEY, PATIENT, DRAFT, TEXT))
                .isNotEqualTo(SavedSummaryEnvelope.seal(ring, ID, KEY, PATIENT, DRAFT, TEXT));
    }

    @Test
    void shouldFailTheIntegrityCheck_whenAnyBoundValueDiffers() {
        var ring = one();
        byte[] sealed = SavedSummaryEnvelope.seal(ring, ID, KEY, PATIENT, DRAFT, TEXT);
        assertIntegrityFailure(() -> SavedSummaryEnvelope.open(ring, OTHER_ID, KEY, PATIENT, DRAFT, sealed));
        assertIntegrityFailure(() -> SavedSummaryEnvelope.open(ring, ID, KEY, PATIENT + 1, DRAFT, sealed));
        assertIntegrityFailure(() -> SavedSummaryEnvelope.open(ring, ID, KEY, PATIENT, SavedSummaryEnvelope.Column.REVIEWED, sealed));
        var edited = new DocumentSummaryKey[] {
            key(57, SHA, KEY.pipelineVersion(), PROMPT, KEY.modelIdentity(), "en"),
            key(56, "b".repeat(64), KEY.pipelineVersion(), PROMPT, KEY.modelIdentity(), "en"),
            key(56, SHA, "single-document-summary/2", PROMPT, KEY.modelIdentity(), "en"),
            key(56, SHA, KEY.pipelineVersion(), "d".repeat(64), KEY.modelIdentity(), "en"),
            key(56, SHA, KEY.pipelineVersion(), PROMPT, "ollama/fake@sha256:02", "en"),
            key(56, SHA, KEY.pipelineVersion(), PROMPT, KEY.modelIdentity(), "fr")};
        for (var other : edited) {
            assertIntegrityFailure(() -> SavedSummaryEnvelope.open(ring, ID, other, PATIENT, DRAFT, sealed));
        }
        byte[] flipped = sealed.clone();
        flipped[flipped.length - 1] ^= 1;
        assertIntegrityFailure(() -> SavedSummaryEnvelope.open(ring, ID, KEY, PATIENT, DRAFT, flipped));
    }

    @Test
    void shouldKeepFieldsApart_whenAValueHoldsTheOldSeparator() {
        // Length-prefixed fields: moving a "|" between the model and the language cannot produce the same bytes.
        var a = key(56, SHA, KEY.pipelineVersion(), PROMPT, "m|x", "en");
        var b = key(56, SHA, KEY.pipelineVersion(), PROMPT, "m", "en");
        assertThat(SavedSummaryEnvelope.associatedData(ID, a, PATIENT, DRAFT))
                .isNotEqualTo(SavedSummaryEnvelope.associatedData(ID, b, PATIENT, DRAFT));
    }

    private static void assertIntegrityFailure(org.assertj.core.api.ThrowableAssert.ThrowingCallable open) {
        assertThatThrownBy(open).isInstanceOf(IllegalArgumentException.class).hasMessage("The saved summary failed its integrity check");
    }

    @Test
    void shouldOpenAnOlderKeysValue_afterRotation() {
        byte[] sealed = SavedSummaryEnvelope.seal(one(), ID, KEY, PATIENT, DRAFT, TEXT);
        var rotated = keyring("format=1\ncurrent=2\nkey.1=" + key(1) + "\nkey.2=" + key(2) + "\n");
        assertThat(SavedSummaryEnvelope.open(rotated, ID, KEY, PATIENT, DRAFT, sealed)).isEqualTo(TEXT);
        assertThat(SavedSummaryEnvelope.keyIdOf(SavedSummaryEnvelope.seal(rotated, ID, KEY, PATIENT, DRAFT, TEXT))).isEqualTo(2);
    }

    @Test
    void shouldRefuseAValue_whenTheKeyringLacksItsKeyOrItIsMalformed() {
        var rotated = keyring("format=1\ncurrent=2\nkey.2=" + key(2) + "\n");
        byte[] sealed = SavedSummaryEnvelope.seal(one(), ID, KEY, PATIENT, DRAFT, TEXT);
        assertThatThrownBy(() -> SavedSummaryEnvelope.open(rotated, ID, KEY, PATIENT, DRAFT, sealed))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("key 1");
        assertThatThrownBy(() -> SavedSummaryEnvelope.open(one(), ID, KEY, PATIENT, DRAFT, new byte[10]))
                .isInstanceOf(IllegalArgumentException.class);
        byte[] wrongVersion = sealed.clone();
        wrongVersion[0] = 2;
        assertThatThrownBy(() -> SavedSummaryEnvelope.open(one(), ID, KEY, PATIENT, DRAFT, wrongVersion))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRefuseMalformedBoundValues_beforeSealing() {
        var ring = one();
        assertThatThrownBy(() -> SavedSummaryEnvelope.seal(ring, ID.toUpperCase(java.util.Locale.ROOT), KEY, PATIENT, DRAFT, TEXT))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SavedSummaryEnvelope.seal(ring, ID, KEY, 0, DRAFT, TEXT)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SavedSummaryEnvelope.seal(ring, ID, null, PATIENT, DRAFT, TEXT)).isInstanceOf(NullPointerException.class);
    }
}
