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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The result Teleplan's reply states, read from its last line. A reply that states no result (none came, or the
 * exchange failed once the request was sent) is neither a success nor a failure, and asking which is never fails:
 * callers such as the password change and the log on must treat it as unconfirmed.
 *
 * @since 2026-12-09
 */
@DisplayName("TeleplanResponse result")
@Tag("unit")
@Tag("billing")
class TeleplanResponseUnitTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "SUCCESS, true, false",
            "FAILURE, false, true",
            "EXPIRED.PASSWORD, false, false"})
    @DisplayName("should report the result Teleplan's reply states")
    void shouldReportTheStatedResult_whenTheReplyStatesOne(String result, boolean success, boolean failure) {
        TeleplanResponse reply = new TeleplanResponse();
        reply.processLastLine("#TID=001;Result=" + result + ";Filename=;Msgs=Synthetic message;");

        assertThat(reply.getResult()).isEqualTo(result);
        assertThat(reply.isSuccess()).isEqualTo(success);
        assertThat(reply.isFailure()).isEqualTo(failure);
    }

    @Test
    @DisplayName("should read every field of a whole trailer, messages holding semicolons included")
    void shouldReadEveryField_whenTheTrailerIsWhole() {
        TeleplanResponse reply = new TeleplanResponse();
        reply.processLastLine("#TID=042;Result=FAILURE;Filename=TPBULET-I.txt;Msgs=Synthetic; second part;");

        assertThat(reply.getTransactionNo()).isEqualTo("042");
        assertThat(reply.getResult()).isEqualTo("FAILURE");
        assertThat(reply.getFilename()).isEqualTo("TPBULET-I.txt");
        assertThat(reply.getMsgs()).isEqualTo("Synthetic; second part");
    }

    /**
     * The fields were once set one by one as the trailer was read, so a trailer missing its {@code #TID} failed with
     * {@code Result=SUCCESS} already set, and a Send took that half-read reply as Teleplan's acceptance of its upload
     * (CodeRabbit on #7019). A line that is not a whole trailer sets no field and fails nothing.
     */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "Result=SUCCESS;Filename=;Msgs=;",
            "#TID=001;Result=SUCCESS;Msgs=;",
            "#TID=001;Filename=;Msgs=;",
            "#TID=001;Result=SUCCESS;Filename=;Msgs=cut short",
            "#TID=001Result=SUCCESS;Filename=;Msgs=;",
            "</html>",
            ""})
    @DisplayName("should set no field from a line that is not a whole trailer")
    void shouldSetNoField_whenTheLastLineIsNotAWholeTrailer(String line) {
        TeleplanResponse reply = new TeleplanResponse();
        reply.processLastLine(line);

        assertThat(reply.getResult()).isNull();
        assertThat(reply.isSuccess()).isFalse();
        assertThat(reply.getTransactionNo()).isNull();
        assertThat(reply.getFilename()).isNull();
        assertThat(reply.getMsgs()).isNull();
    }

    @Test
    @DisplayName("should report neither success nor failure when the reply states no result")
    void shouldReportNeitherSuccessNorFailure_whenTheReplyStatesNoResult() {
        TeleplanResponse reply = new TeleplanResponse();

        assertThat(reply.getResult()).isNull();
        assertThat(reply.isSuccess()).isFalse();
        assertThat(reply.isFailure()).isFalse();
    }
}
