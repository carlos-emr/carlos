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
package io.github.carlos_emr.carlos.lab.ca.all.parsers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Unit tests for {@link MessageHandler#isOBXEmbeddedDocument(int, int)}: embedded documents are
 * detected by the OBX value type, never by the shape of the result text (#3946).
 *
 * @since 2026-09-26
 */
@Tag("unit")
@Tag("fast")
@Tag("lab")
class MessageHandlerEmbeddedDocumentUnitTest {

    @ParameterizedTest
    @ValueSource(strings = {"HH", "LL", "AA", "C", ">", "<"})
    void shouldDistinguishCriticalAndNormalObservationsInTheSameReport(String criticalFlag) throws Exception {
        String message = String.join("\r",
                "MSH|^~\\&|LAB|TEST|CARLOS|TEST|20261023090000||ORU^R01|SYNTHETIC|P|2.3",
                "PID|1||1234||SYNTHETIC^PATIENT",
                "OBR|1||TEST01|PANEL^Chemistry",
                "OBX|1|NM|TEST1^First observation||12|mg/L||" + criticalFlag + "|||F",
                "OBX|2|NM|TEST2^Second observation||5|mg/L||N|||F");
        for (MessageHandler handler : List.of(new CDLHandler(), new CLSHandler())) {
            handler.init(message);
            assertThat(handler.getOBXAbnormalFlag(0, 0)).isEqualTo(criticalFlag);
            assertThat(handler.isOBXAbnormal(0, 0)).isTrue();
            assertThat(handler.getOBXAbnormalFlag(0, 1)).isEqualTo("N");
            assertThat(handler.isOBXAbnormal(0, 1)).isFalse();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"U", "D", "W", "R", "N~R", "W~N"})
    void shouldFlagChangesAndResistance_whenReadingObx8(String flag) throws Exception {
        String message = String.join("\r",
                "MSH|^~\\&|LAB|TEST|CARLOS|TEST|20261023090000||ORU^R01|SYNTHETIC|P|2.3",
                "PID|1||1234||SYNTHETIC^PATIENT",
                "OBR|1||TEST01|PANEL^Panel",
                "OBX|1|ST|TEST1^First||Result|||" + flag + "|||F",
                "OBX|2|ST|TEST2^Second||Result|||S|||F");
        for (MessageHandler handler : List.of(new CMLHandler(), new CDLHandler())) {
            handler.init(message);
            assertThat(handler.getOBXAbnormalFlag(0, 0)).isEqualTo(flag);
            assertThat(handler.isOBXAbnormal(0, 0)).isTrue();
            assertThat(handler.isOBXAbnormal(0, 1)).isFalse();
            assertThat(MessageHandler.measurementFlag(handler, 0, 0, flag)).isEqualTo("A");
            assertThat(MessageHandler.measurementFlag(handler, 0, 1, "")).isEqualTo("U");
        }
    }

    @Test
    void keepsOrderAndObservationCommentsAndTransmittedCriticalFlags() throws Exception {
        PATHL7Handler handler = new PATHL7Handler();
        handler.init(PathL7EmbeddedDocumentMessage.message());
        var order = handler.msg.getRESPONSE().getORDER_OBSERVATION(0);
        order.getNTE(0).getComment(0).setValue("Specimen");
        order.getNTE(1).getComment(0).setValue("Corrected comment");
        var observation = order.getOBSERVATION(0);
        observation.getNTE(0).getComment(0).setValue("Repeat");
        observation.getNTE(0).getComment(1).setValue("tomorrow");
        observation.getNTE(1).getComment(0).setValue("Call clinic");
        assertThat(handler.getOBRCommentCount(0)).isEqualTo(2);
        assertThat(handler.getOBRComment(0, 1)).isEqualTo("Corrected comment");
        assertThat(handler.getOBXCommentCount(0, 0)).isEqualTo(2);
        assertThat(handler.getOBXComment(0, 0, 0)).isEqualTo("Repeat\ntomorrow");
        assertThat(handler.getOBXComment(0, 0, 1)).isEqualTo("Call clinic");
        for (String flag : new String[]{"HH", "LL", "AA", ">", "<"}) {
            assertThat(MessageHandler.isAbnormalFlag(flag)).isTrue();
        }
        assertThat(MessageHandler.isAbnormalFlag("N")).isFalse();
    }

    @Test
    @DisplayName("should detect ED by value type, ignoring surrounding whitespace")
    void shouldDetectEmbeddedDocument_byOBXValueType() {
        MessageHandler handler = mock(MessageHandler.class, CALLS_REAL_METHODS);
        when(handler.getOBXValueType(0, 0)).thenReturn("ED");
        when(handler.getOBXValueType(0, 1)).thenReturn(" ED ");
        when(handler.getOBXValueType(0, 2)).thenReturn("FT");
        when(handler.getOBXValueType(0, 3)).thenReturn(null);
        when(handler.getOBXValueType(0, 4)).thenReturn("NA");

        assertThat(handler.isOBXEmbeddedDocument(0, 0)).isTrue();
        assertThat(handler.isOBXEmbeddedDocument(0, 1)).isTrue();
        assertThat(handler.isOBXEmbeddedDocument(0, 2)).isFalse();
        assertThat(handler.isOBXEmbeddedDocument(0, 3)).isFalse();
        assertThat(handler.isOBXEmbeddedDocument(0, 4)).isFalse();
        assertThat(handler.getOBXDocumentEncoding(0, 0)).isNull();
    }

    @Test
    @DisplayName("should flag only the ED segment of a PATHL7 message that mixes results and a PDF")
    void shouldFlagOnlyEdSegment_whenMessageMixesResultsAndDocument() throws Exception {
        PATHL7Handler handler = new PATHL7Handler();
        handler.init(PathL7EmbeddedDocumentMessage.message());

        assertThat(handler.getOBRCount()).isEqualTo(2);
        assertThat(handler.isOBXEmbeddedDocument(0, 0)).isFalse();
        // Long, base64-alphabet-only free text is still a result.
        assertThat(handler.isOBXEmbeddedDocument(0, 1)).isFalse();
        assertThat(handler.isOBXEmbeddedDocument(1, 0)).isTrue();
        assertThat(handler.getOBXDocumentEncoding(1, 0)).isEqualTo("Base64");
        assertThat(handler.getOBXDocumentEncoding(0, 0)).isNull();
        assertThat(Base64.getDecoder().decode(handler.getOBXResult(1, 0)))
                .isEqualTo(PathL7EmbeddedDocumentMessage.PDF);
        assertThat(new String(PathL7EmbeddedDocumentMessage.PDF, StandardCharsets.US_ASCII)).startsWith("%PDF");
    }

    @Test
    void shouldUseFallback_whenEdObservationHasNoValues() throws Exception {
        PATHL7Handler handler = new PATHL7Handler();
        handler.init(PathL7EmbeddedDocumentMessage.message());
        var obx = handler.msg.getRESPONSE().getORDER_OBSERVATION(1).getOBSERVATION(0).getOBX();
        obx.clear();
        obx.getValueType().setValue("ED");
        assertThat(obx.getObx5_ObservationValue()).isEmpty();
        assertThat(handler.getOBXDocumentEncoding(1, 0)).isNull();
    }

    @Test
    void shouldUseFallback_whenEdObservationContainsAnotherDataType() throws Exception {
        PATHL7Handler handler = new PATHL7Handler();
        handler.init(PathL7EmbeddedDocumentMessage.message());
        var obx = handler.msg.getRESPONSE().getORDER_OBSERVATION(1).getOBSERVATION(0).getOBX();
        obx.getObservationValue(0).setData(new ca.uhn.hl7v2.model.v23.datatype.ST(handler.msg));
        assertThat(handler.isOBXEmbeddedDocument(1, 0)).isTrue();
        assertThat(handler.getOBXDocumentEncoding(1, 0)).isNull();
    }
}
