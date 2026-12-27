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
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.edit;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Several copies to one question, with the cases that the browser is tested with as well. */
@Tag("unit")
class CopyCasesUnitTest {
    private static JsonNode file;

    static Stream<Arguments> cases() throws Exception {
        file = AuthoredForm.JSON.readTree(CopyCasesUnitTest.class.getResource("/native-forms/copy-cases.json"));
        return StreamSupport.stream(file.get("cases").spliterator(), false).map(one -> Arguments.of(one.get("name").textValue(), one));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void shouldTakeTheFirstActiveCopy_forEachSharedCase(String name, JsonNode expected) throws Exception {
        var site = new FakeClinic();
        var form = AuthoredForm.JSON.createObjectNode().put("id", "fake-copies");
        var items = form.putArray("pages").addObject().putArray("items");
        file.get("questions").properties().forEach(entry -> items.addObject().put("id", entry.getKey()).put("type", entry.getValue().textValue()).put("text", "FAKE " + entry.getKey()));
        form.putObject("behaviour").set("copies", file.get("copies"));
        site.install(form.toString());

        var edit = edit(site.open("fake-copies", "new").token());
        expected.get("answers").properties().forEach(entry -> edit.set(entry.getKey(), entry.getValue().textValue()));
        if (expected.get("locked").booleanValue()) {
            // The clinician cannot answer a question that a copy decides.
            var other = edit(site.open("fake-copies", "new").token()).set("mail", "FAKE typed");
            expected.get("answers").properties().forEach(entry -> other.set(entry.getKey(), entry.getValue().textValue()));
            assertThat(site.refused(other).issues()).extracting(issue -> issue.item()).contains("mail");
        }
        var mail = site.save(edit).record().answers().values().get("mail");
        assertThat(AnswerValues.isRecorded(mail) ? mail.text() : null).isEqualTo(expected.get("mail").textValue());
    }
}
