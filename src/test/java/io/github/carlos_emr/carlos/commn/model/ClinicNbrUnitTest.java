/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Clean-room unit test for the normalization of {@link ClinicNbr}.
 *
 * @since 2026-12-19
 */
@DisplayName("RMA code of the clinic")
@Tag("unit")
class ClinicNbrUnitTest {

    @Test
    void shouldTrimAndCoalesceBlankFieldsWithActiveDefault_whenClinicNbrConstructed() {
        ClinicNbr entry = new ClinicNbr("  4567  ", "   ");
        assertThat(entry.getNbrValue()).isEqualTo("4567");
        assertThat(entry.getNbrString()).isNull();
        assertThat(entry.getNbrStatus()).isEqualTo(ClinicNbr.STATUS_ACTIVE);

        entry.setNbrString("  Main Clinic  ");
        assertThat(entry.getNbrString()).isEqualTo("Main Clinic");
    }
}
