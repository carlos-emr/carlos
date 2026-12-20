/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.cms.service;

import io.github.carlos_emr.carlos.integration.cms.dto.CmsReply;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Reading CMS replies: the topic of {@code createHubTopic}, an empty acknowledgement, CMS's own
 * error and a FHIR OperationOutcome.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("cms")
class CmsResponseParserUnitTest {

    private final CmsResponseParser parser = new CmsResponseParser();

    @Test
    @DisplayName("should read the topic of a createHubTopic reply")
    void shouldReadTopic_fromCreateHubTopicReply() {
        CmsReply reply = parser.parse("{\"status\":\"Success\",\"code\":200,\"id\":\"\",\"hub.topic\":\"CD96AB\","
                + "\"hub.event\":\"\",\"lob.id\":\"9C25\",\"success\":true,\"failure\":false,\"errorCodes\":[],"
                + "\"hasReason\":false,\"hasErrorCodes\":false}");

        assertThat(reply.readable()).isTrue();
        assertThat(reply.success()).isTrue();
        assertThat(reply.hubTopic()).isEqualTo("CD96AB");
        assertThat(reply.code()).isEqualTo("200");
        assertThat(reply.saysFailed()).isFalse();
    }

    @Test
    @DisplayName("should treat no body as an empty reply and other text as unreadable")
    void shouldReadEmptyAndUnreadable_bodies() {
        assertThat(parser.parse(null)).isEqualTo(CmsReply.EMPTY);
        assertThat(parser.parse("  ")).isEqualTo(CmsReply.EMPTY);
        assertThat(parser.parse("<html>")).isEqualTo(CmsReply.UNREADABLE);
        assertThat(parser.parse("[1,2]")).isEqualTo(CmsReply.UNREADABLE);
    }

    @Test
    @DisplayName("should keep valid error codes and a redacted reason")
    void shouldReadError_withCodesAndReason() {
        CmsReply reply = parser.parse("{\"status\":\"Bad Request\",\"code\":400,"
                + "\"reason\":\"patient 1234567890 invalid\",\"errorCodes\":[\"CMS_ERROR_INVALID_PATIENT\","
                + "\"bad code\",{\"code\":\"ERROR_REQUIRED_TIMESTAMP\"},\"CMS_ERROR_INVALID_PATIENT\"]}");

        assertThat(reply.errorCodes()).containsExactly("CMS_ERROR_INVALID_PATIENT", "ERROR_REQUIRED_TIMESTAMP");
        assertThat(reply.reason()).isEqualTo("patient [removed] invalid");
        assertThat(reply.isServiceError()).isTrue();
        assertThat(reply.saysFailed()).isTrue();
    }

    @Test
    @DisplayName("should read a failure flag as failure")
    void shouldReadFailureFlag_asFailure() {
        assertThat(parser.parse("{\"failure\":true}").success()).isFalse();
        assertThat(parser.parse("{\"success\":false}").saysFailed()).isTrue();
    }

    @Test
    @DisplayName("should read an OperationOutcome's codes and first diagnostic")
    void shouldReadOperationOutcome_asError() {
        CmsReply reply = parser.parse("{\"resourceType\":\"OperationOutcome\",\"issue\":[{\"severity\":\"error\","
                + "\"code\":\"invalid\",\"details\":{\"coding\":[{\"code\":\"CMS_ERROR_PARSE\"}]},"
                + "\"diagnostics\":\"could not parse\"}]}");

        assertThat(reply.errorCodes()).containsExactly("CMS_ERROR_PARSE");
        assertThat(reply.reason()).isEqualTo("could not parse");
        assertThat(reply.saysFailed()).isTrue();
    }

    @Test
    @DisplayName("should keep no more than twenty codes and cut a long reason")
    void shouldBoundCodesAndReason_forLargeReply() {
        StringBuilder codes = new StringBuilder();
        for (int i = 0; i < 30; i++) {
            codes.append(i == 0 ? "" : ",").append("\"CODE_").append(i).append('"');
        }
        CmsReply reply = parser.parse("{\"reason\":\"" + "x".repeat(5000) + "\",\"errorCodes\":[" + codes + "]}");

        assertThat(reply.errorCodes()).hasSize(CmsResponseParser.MAX_CODES);
        assertThat(reply.reason()).hasSize(CmsResponseParser.MAX_REASON);
    }
}
