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

import java.util.Arrays;
import java.util.HexFormat;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** An open window and a stored revision are compared with these values, so a new release has to find the same ones. They were computed with Python's hashlib. */
@Tag("unit")
class FingerprintUnitTest {
    @Test
    void shouldStayTheSame_forKnownTexts() {
        assertThat(Fingerprint.of(Arrays.asList("ID", "7", "note", null, "\u00E9", ""))).isEqualTo("40498261c6d68608bfd8c827f0811657400997db26f0cee5671f8965aa3ab49a");
        assertThat(Fingerprint.of(Arrays.asList("ID", "7", "note", "", null, "\u00E9"))).isEqualTo("4ff4482809dd80b92e25bceb0230d1a92fa1fe87dccd8152b038536c504559f7");
        assertThat(HexFormat.of().formatHex(Fingerprint.sha256("\u00E9"))).isEqualTo("4a99557e4033c3539de2eb65472017cad5f9557f7a0625a09f1c3f6e2ba69c4c");
    }
}
