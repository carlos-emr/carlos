/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** The legacy property and PDF binders use exact column names, including case. */
@Tag("unit")
@Tag("form")
class BcNewbornSignaturesUnitTest {
    @ParameterizedTest
    @CsvSource({"1,Section8DATE", "1,Section8SIGNATURE", "2,Section9Signature", "2,SIGNATURE",
            "3,Section9SignaturePg3", "3,SIGNATUREPg3"})
    void eachSignatureOrExamDateUsesItsOwnColumnForDisplaySubmissionAndPrint(int page, String column)
            throws IOException {
        var jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/form/formBCNewBorn2008pg" + page + ".jsp"));
        String field = "name=\"" + column + "\"";
        int start = jsp.indexOf(field);
        assertTrue(start >= 0, column);
        assertEquals(start, jsp.lastIndexOf(field), column);
        String input = jsp.substring(start, jsp.indexOf("@oscar.formDB", start));
        assertTrue(input.contains("SafeEncode.forHtmlAttribute(props.getProperty(\"" + column + "\","), column);
        var pdf = Files.readString(Path.of("src/main/resources/oscar/form/prop/bcNB2008PrintCfgPg" + page + ".txt"));
        assertTrue(Pattern.compile("(?m)^\\s*" + Pattern.quote(column) + "\\s*:").matcher(pdf).find(), column);
        if (column.equals("Section8DATE")) {
            assertTrue(input.contains("id=\"Section8Date\""));
            assertTrue(jsp.contains("inputField: \"Section8Date\""));
        }
    }
}
