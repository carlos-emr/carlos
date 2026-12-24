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
package io.github.carlos_emr.carlos.prescript.sig;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Shows what a change of the parser does to directions that other people wrote, in
 * {@code src/test/resources/prescript/sig/recorded}.
 *
 * <p>Nobody has checked these answers one by one. The files record what the parser said, so that a change of the
 * grammar shows up as a readable difference on tens of thousands of real wordings. If the test fails after an intended
 * change, run it with {@code -Dcarlos.sig.record=true}, which rewrites the files, and read the difference before
 * committing it.
 *
 * @since 2026-12-22
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("Recorded answers for directions that other people wrote")
class SigRecordedAnswersUnitTest {

    private static final String RECORD = "carlos.sig.record";
    private static final int SHOWN = 40;

    static List<Path> files() throws IOException {
        return SigAnswerTable.files("recorded");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("files")
    void shouldGiveTheRecordedAnswer_forEveryDirection(Path file) throws IOException {
        List<SigAnswerTable.Row> rows = SigAnswerTable.rows(file);
        List<String> changed = new ArrayList<>();
        List<String> lines = new ArrayList<>();
        lines.add("directions\t" + String.join("\t", SigAnswerTable.ANSWER));
        for (SigAnswerTable.Row row : rows) {
            String given = SigAnswerTable.answer(SigParser.parse(row.directions(), ProductContext.EMPTY));
            lines.add(row.get("directions") + "\t" + given);
            if (!given.equals(row.answer())) {
                changed.add("%s \"%s\"%n    recorded %s%n    now      %s".formatted(row.place(), row.get("directions"),
                        row.answer().replace("\t", " | "), given.replace("\t", " | ")));
            }
        }
        if (Boolean.getBoolean(RECORD)) {
            Files.writeString(file, String.join("\n", lines) + "\n");
            return;
        }

        assertThat(rows).isNotEmpty();
        assertThat(changed.stream().limit(SHOWN)).as("%d of %d answers changed; -D%s=true records them", changed.size(),
                rows.size(), RECORD).isEmpty();
    }
}
