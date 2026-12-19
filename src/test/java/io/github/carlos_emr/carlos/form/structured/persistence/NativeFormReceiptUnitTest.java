/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
package io.github.carlos_emr.carlos.form.structured.persistence;

import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger.Actor;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger.Receipt;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger.Release;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("form")
@Tag("unit")
class NativeFormReceiptUnitTest {
    private static Receipt receipt(int result, byte[] digest) {
        return new Receipt(new Actor(7, "999998"), "formBCAR2020", 42, 11, result,
                new Release("bc-ar", "2020", "a".repeat(64)), digest);
    }

    @Test
    void comparesDigestBytesAndProtectsTheStoredValueFromMutation() {
        var bytes = new byte[32];
        var original = receipt(12, bytes);
        var receipts = Set.of(original);
        bytes[0] = 1;
        original.digest()[1] = 2;

        var reloaded = receipt(12, new byte[32]);
        assertThat(original).isEqualTo(reloaded).hasSameHashCodeAs(reloaded);
        assertThat(receipts).contains(reloaded).doesNotContain(receipt(12, bytes), receipt(13, new byte[32]));
    }
}
