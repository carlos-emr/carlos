/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.commn.model;

import java.util.Date;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link ProviderLabRoutingModel}.
 *
 * @since 2026-12-18
 */
@DisplayName("ProviderLabRoutingModel Unit Tests")
@Tag("unit")
class ProviderLabRoutingModelUnitTest {

    @Test
    void shouldApplySameNormalizationInSixArgConstructorAsSetters_whenConstructedWithWhitespace() {
        Date ts = new Date(1_700_000_000_000L);
        ProviderLabRoutingModel model = new ProviderLabRoutingModel(
                "  999998  ", 123, "  N  ", "  Keep Spaces  ", ts, "  HL7  ");

        assertThat(model.getProviderNo()).isEqualTo("999998");
        assertThat(model.getLabNo()).isEqualTo(123);
        assertThat(model.getStatus()).isEqualTo("N");
        assertThat(model.getComment()).isEqualTo("  Keep Spaces  ");
        assertThat(model.getTimestamp()).isEqualTo(ts);
        assertThat(model.getLabType()).isEqualTo("HL7");

        ProviderLabRoutingModel blanks = new ProviderLabRoutingModel(null, 456, "   ", null, null, "");
        assertThat(blanks.getProviderNo()).isEmpty();
        assertThat(blanks.getStatus()).isNull();
        assertThat(blanks.getComment()).isEmpty();
        assertThat(blanks.getLabType()).isNull();
    }
}
