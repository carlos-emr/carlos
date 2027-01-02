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
package io.github.carlos_emr.carlos.billings.ca.bc.Teleplan;

import java.io.File;
import java.nio.file.Files;
import java.util.OptionalInt;
import java.util.concurrent.atomic.AtomicReference;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanResponseLogDao;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Get Sequence # ({@link TeleplanService#getSequenceNumber}): the probe uploads a header-only file with the last
 * possible sequence number and reads the last committed number from Teleplan's refusal. A probe Teleplan does not
 * answer (no reply with a result, as {@link TeleplanAPI#putMSPFile} reports a failed or redirected request) answers
 * empty, so the caller keeps the stored sequence, instead of failing with a NullPointerException. The probe file is
 * removed whatever the upload does. Teleplan is a mock; the data centre and messages are synthetic.
 *
 * @since 2026-12-09
 */
@DisplayName("TeleplanService sequence number probe")
@Tag("unit")
@Tag("billing")
class TeleplanServiceSequenceNumberUnitTest {

    private static final String DATA_CENTRE = "T0000";

    private final TeleplanAPI teleplan = mock(TeleplanAPI.class);
    /** The probe file the upload was given, and what it held when the upload read it. */
    private final AtomicReference<File> uploaded = new AtomicReference<>();
    private final AtomicReference<String> uploadedText = new AtomicReference<>();

    @Test
    @DisplayName("should answer empty when Teleplan does not answer the probe")
    void shouldAnswerEmpty_whenTeleplanDoesNotAnswerTheProbe() throws Exception {
        teleplanAnswers(null);

        assertThat(new TeleplanService(mock(TeleplanResponseLogDao.class)).getSequenceNumber(teleplan, DATA_CENTRE)).isEmpty();

        assertThat(uploadedText.get()).startsWith("VS1" + DATA_CENTRE + "9999999");
        assertThat(uploaded.get()).doesNotExist();
    }

    @Test
    @DisplayName("should answer zero when Teleplan accepts the probe")
    void shouldAnswerZero_whenTeleplanAcceptsTheProbe() throws Exception {
        TeleplanResponse accepted = mock(TeleplanResponse.class);
        when(accepted.isSuccess()).thenReturn(true);
        teleplanAnswers(accepted);

        assertThat(new TeleplanService(mock(TeleplanResponseLogDao.class)).getSequenceNumber(teleplan, DATA_CENTRE)).isEqualTo(OptionalInt.of(0));
        assertThat(uploaded.get()).doesNotExist();
    }

    @Test
    @DisplayName("should answer the last committed number when Teleplan refuses the probe")
    void shouldAnswerTheLastCommittedNumber_whenTeleplanRefusesTheProbe() throws Exception {
        TeleplanResponse refused = mock(TeleplanResponse.class);
        when(refused.getMsgs()).thenReturn("TETA-022 SEQ NUMBER ERROR. EXPECTED: 0262113 LAST COMMITTED:0262112");
        teleplanAnswers(refused);

        assertThat(new TeleplanService(mock(TeleplanResponseLogDao.class)).getSequenceNumber(teleplan, DATA_CENTRE))
                .isEqualTo(OptionalInt.of(262112));
        assertThat(uploaded.get()).doesNotExist();
    }

    /** A refusal naming no last committed number is still an error, as before: there is no number to store. */
    @ParameterizedTest
    @ValueSource(strings = {"Synthetic refusal", ""})
    @DisplayName("should refuse when Teleplan's refusal names no last committed number")
    void shouldRefuse_whenTheRefusalNamesNoLastCommittedNumber(String message) throws Exception {
        TeleplanResponse refused = mock(TeleplanResponse.class);
        when(refused.getMsgs()).thenReturn(message);
        teleplanAnswers(refused);

        assertThatThrownBy(() -> new TeleplanService(mock(TeleplanResponseLogDao.class)).getSequenceNumber(teleplan, DATA_CENTRE))
                .hasMessageStartingWith("Unexpected message");
        assertThat(uploaded.get()).doesNotExist();
    }

    @Test
    @DisplayName("should remove the probe file when the upload fails")
    void shouldRemoveTheProbeFile_whenTheUploadFails() throws Exception {
        when(teleplan.putMSPFile(any(File.class))).thenAnswer(invocation -> {
            uploaded.set(invocation.getArgument(0));
            throw new IllegalStateException("synthetic upload failure");
        });

        assertThatThrownBy(() -> new TeleplanService(mock(TeleplanResponseLogDao.class)).getSequenceNumber(teleplan, DATA_CENTRE))
                .hasMessage("synthetic upload failure");
        assertThat(uploaded.get()).isNotNull().doesNotExist();
    }

    /** Has the upload record the probe file and its text, then answer {@code reply}. */
    private void teleplanAnswers(TeleplanResponse reply) throws Exception {
        when(teleplan.putMSPFile(any(File.class))).thenAnswer(invocation -> {
            File probe = invocation.getArgument(0);
            uploaded.set(probe);
            uploadedText.set(Files.readString(probe.toPath()));
            return reply;
        });
    }
}
