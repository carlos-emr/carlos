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
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.row;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.FormLedger;
import java.nio.charset.StandardCharsets;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The digest stands beside a receipt in the database. A receipt of an earlier release has to be recognized, so the bytes are
 * written out here.
 */
@Tag("unit")
class CommandDigestUnitTest {
    private final FakeClinic site = new FakeClinic();

    /** Each part with its length in bytes. */
    private static String digest(String... parts) {
        return DigestUtils.sha256Hex(Stream.of(parts).map(part -> part.getBytes(StandardCharsets.UTF_8).length + ";" + part).collect(Collectors.joining()));
    }

    @Test
    void shouldGiveTheSameDigest_asEarlierReleases() throws FormRefusal {
        FormPlan plan = site.install("""
                {"id": "fake-digest", "pages": [{"items": [{"id": "note", "type": "string", "text": "FAKE note"}, {"id": "size", "type": "decimal", "text": "FAKE size"},
                   {"id": "tests", "type": "group", "text": "FAKE tests", "items": [{"id": "test", "type": "string", "text": "FAKE test"}]}]}]}
                """);

        site.save(edit(site.open("fake-digest", "new").token()).set("note", "FAKE caf\u00E9").set("size", null).rows("tests", row("new-1", "test", "FAKE")));

        assertThat(site.receipts()).singleElement().extracting(FormLedger.Receipt::command).isEqualTo(digest("String:save", "String:fake-digest", "String:" + plan.manifest(),
                "Integer:" + FakeClinic.PATIENT, "-:", "-:", "-:", "String:save", "-:", "Boolean:false", "Boolean:false", "l:0", "l:0",
                "m:2", "String:note", "VALUE:FAKE caf\u00E9", "String:size", "NULL:", "m:1", "String:tests", "l:1", "String:new-1", "m:1", "String:test", "VALUE:FAKE"));
    }
}
