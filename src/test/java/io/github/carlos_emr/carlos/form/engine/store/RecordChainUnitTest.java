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
package io.github.carlos_emr.carlos.form.engine.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.github.carlos_emr.carlos.form.engine.store.RecordChain.Link;
import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord.Beginning;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class RecordChainUnitTest {
    private static Beginning release(int record) {
        return new Beginning("manifest " + record, "1.0." + record);
    }

    private static Link link(int record, int base) {
        return new Link(record, base, RecordChain.OWN, release(record));
    }

    private static Code refusal(Runnable question) {
        return catchThrowableOfType(StoreRefusal.class, question::run).code();
    }

    @Test
    void shouldFindBothEnds_whateverTheOrderOfRows() {
        var rows = new ArrayList<>(IntStream.rangeClosed(1, 5000).mapToObj(record -> link(record * 2, record == 1 ? 0 : record * 2 - 2)).toList());
        rows.add(link(3, 0));
        Collections.shuffle(rows, new Random(7));
        var chain = new RecordChain("formFake", rows);

        assertThat(chain.newest(2)).isEqualTo(10_000);
        assertThat(chain.newest(10_000)).isEqualTo(10_000);
        assertThat(chain.beginning(10_000)).isEqualTo(release(2));
        assertThat(chain.newest(3)).isEqualTo(3);
        assertThat(chain.beginning(3)).isEqualTo(release(3));
    }

    @Test
    void shouldNameHighest_whenRecordWasContinuedTwice() {
        var chain = new RecordChain("formFake", List.of(link(1, 0), link(2, 1), link(3, 1), link(4, 2)));

        assertThat(chain.newest(1)).isEqualTo(4);
        assertThat(chain.newest(3)).isEqualTo(3);
        assertThat(chain.beginning(4)).isEqualTo(release(1));
    }

    @Test
    void shouldNameEarlierProgram_onlyWithoutRowOfThisEngine() {
        // 5 has no ledger row, 7 is an import.
        var chain = new RecordChain("formFake", List.of(link(6, 5), new Link(7, 0, "oscar19", release(7)), link(8, 7)));

        assertThat(List.of(chain.beginning(5), chain.beginning(6), chain.beginning(7), chain.beginning(8))).containsOnly(Beginning.EARLIER_PROGRAM);
        assertThat(chain.newest(5)).isEqualTo(6);
        assertThat(chain.newest(7)).isEqualTo(8);
        chain.requireOrder();
    }

    @Test
    void shouldNameOriginOfFirstRevision_afterEveryEdit() {
        var chain = new RecordChain("formFake", List.of(link(6, 5), new Link(7, 0, "oscar19", release(7)), link(8, 7), link(9, 8), link(10, 0), link(11, 10)));

        assertThat(IntStream.rangeClosed(5, 11).mapToObj(chain::origin)).containsExactly("unknown", "unknown", "oscar19", "oscar19", "oscar19", "carlos", "carlos");
        assertThat(IntStream.rangeClosed(5, 11).mapToObj(chain::revisionOrigin)).containsExactly("unknown", "carlos", "oscar19", "carlos", "carlos", "carlos", "carlos");
    }

    @Test
    void shouldRefuse_whenRowsFormCircle() {
        var chain = new RecordChain("formFake", List.of(link(1, 0), link(2, 4), link(3, 2), link(4, 3), link(9, 9)));

        for (int record : new int[] {2, 3, 4, 9}) {
            assertThat(refusal(() -> chain.newest(record))).as("newest of %d", record).isEqualTo(Code.UNAVAILABLE);
            assertThat(refusal(() -> chain.beginning(record))).as("beginning of %d", record).isEqualTo(Code.UNAVAILABLE);
            assertThat(refusal(() -> chain.origin(record))).as("origin of %d", record).isEqualTo(Code.UNAVAILABLE);
        }
        assertThat(refusal(chain::requireOrder)).isEqualTo(Code.UNAVAILABLE);
        assertThat(chain.newest(1)).isEqualTo(1);
        assertThat(chain.beginning(1)).isEqualTo(release(1));
    }
}
