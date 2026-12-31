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

import ca.uhn.hl7v2.model.Message;
import ca.uhn.hl7v2.parser.PipeParser;
import ca.uhn.hl7v2.util.Terser;
import ca.uhn.hl7v2.validation.impl.NoValidation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("MDSHandler")
@Tag("unit")
class MDSHandlerUnitTest {

    @Test
    void shouldKeepCommentsRaw_whenCommentContainsMarkupCharacters() throws Exception {
        String hl7 = String.join("\r",
                "MSH|^~\\&|MDS|LAB|CARLOS|CLINIC|202606121200||ORU^R01|MSGID1|P|2.3",
                "PID|1||12345^^^MDS||Doe^Jane||19800101|F",
                "OBR|1||ACC123|TEST^Test panel",
                "OBX|1|ST|1234^Result||5.0|mmol/L|||||F",
                "NTE|1|L|^result <5 and rising",
                "");
        PipeParser parser = new PipeParser();
        parser.setValidationContext(new NoValidation());
        Message message = parser.parse(hl7);
        MDSHandler handler = new MDSHandler();
        handler.msg = message;
        handler.terser = new Terser(message);
        handler.rawHL7Body = hl7;
        handler.obrGroups = new ArrayList();
        ArrayList<String> obxPaths = new ArrayList<>();
        obxPaths.add("/RESPONSE/ORDER_OBSERVATION(0)/OBSERVATION(0)/OBX");
        handler.obrGroups.add(obxPaths);

        String comment = handler.getOBXComment(0, 0, 0);

        assertThat(comment).isEqualTo("result <5 and rising");
        assertThat(comment).doesNotContain("&lt;");
    }

    @ParameterizedTest(name = "OBX-8 [{0}] -> abnormal={1}")
    @CsvSource({"'', false", "N, false", "N~N, false", "H, true", "LL, true", "N~LL, true", "N~R, true"})
    void shouldTreatNormalFlagsAsNonAbnormal_inIsOBXAbnormal(String flag, boolean expectedAbnormal) throws Exception {
        String hl7 = String.join("\r",
                "MSH|^~\\&|MDS|LAB|CARLOS|CLINIC|202606121200||ORU^R01|FAKE-MDS|P|2.3",
                "PID|1||99999^^^MDS||FAKE^Patient||19800101|F",
                "OBR|1||FAKEACC|TEST^Test panel",
                "OBX|1|NM|1234^Result||5.0|mmol/L|3.5-5.0|" + flag + "|||F",
                "");
        PipeParser parser = new PipeParser();
        parser.setValidationContext(new NoValidation());
        Message message = parser.parse(hl7);
        MDSHandler handler = new MDSHandler();
        handler.msg = message;
        handler.terser = new Terser(message);
        handler.rawHL7Body = hl7;
        handler.obrGroups = new ArrayList();
        ArrayList<String> obxPaths = new ArrayList<>();
        obxPaths.add("/RESPONSE/ORDER_OBSERVATION(0)/OBSERVATION(0)/OBX");
        handler.obrGroups.add(obxPaths);

        assertThat(handler.isOBXAbnormal(0, 0)).isEqualTo(expectedAbnormal);
    }

    @Test
    void shouldReadEveryOrder_whenPlacerNumbersAndResultStatusAreMissing() throws Exception {
        MDSHandler handler = new MDSHandler();
        handler.init(String.join("\r",
                "MSH|^~\\&|MDS|LAB|CARLOS|CLINIC|202606121200||ORU^R01|FAKE-MDS|P|2.3",
                "PID|1||99999^^^MDS||FAKE^Patient||19800101|F",
                "OBR|1||FIRST|TEST^First",
                "OBX|1|NM|1234^Result||5.0|mmol/L",
                "OBR|2||SECOND|TEST^Second",
                "OBX|1|NM|1234^Result||6.0|mmol/L|||||F",
                "OBR|3|ORDER|THIRD|TEST^Third",
                "OBX|1|NM|1234^Result||7.0|mmol/L|||||F"));
        assertThat(handler.getOBRCount()).isEqualTo(3);
        assertThat(handler.getOBXResultStatus(0, 0)).isEmpty();
        assertThat(handler.getOBXResult(1, 0)).isEqualTo("6.0");
        assertThat(handler.getOBXResultStatus(2, 0)).isEqualTo("Final");
        assertThat(handler.getOBXFinalResultCount()).isEqualTo(102);

        handler.init(String.join("\r",
                "MSH|^~\\&|MDS|LAB|CARLOS|CLINIC|202606121300||ORU^R01|FAKE-NEXT|P|2.3",
                "PID|1||99999^^^MDS||FAKE^Patient||19800101|F",
                "OBR|1||ONLY|TEST^Only",
                "OBX|1|NM|1234^Result||8.0|mmol/L|||||F"));
        assertThat(handler.getOBRCount()).isOne();
        assertThat(handler.getOBXResult(0, 0)).isEqualTo("8.0");
    }
}
