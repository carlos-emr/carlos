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

import io.github.carlos_emr.carlos.prescript.sig.EyeSiteResolver.EyeDoseClause;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for the span {@link EyeSiteResolver#eyeDoseClause} reports: the trailing course drop
 * count, where the match that set it aside found it.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("EyeSiteResolver course drop count span")
class EyeSiteResolverUnitTest {

    private final EyeSiteResolver eyes = EyeSiteResolver.DEFAULT;

    @Test
    void shouldReportTheCourseCountSpan_whenATrailingDropCountIsWritten() {
        String text = "Instill 1 drop OU BID x 7 days (14 drops)";

        EyeDoseClause clause = eyes.eyeDoseClause(text, List.of());

        assertThat(clause.courseCount()).isEqualTo("14");
        assertThat(clause.courseCountSpan()).isEqualTo(new TextSpan(31, 41));
        assertThat(text.substring(31, 41)).isEqualTo("(14 drops)");
        assertThat(clause.text()).isEqualTo(text.substring(0, 31));
    }

    @Test
    void shouldReportNoCourseCountSpan_whenNoDropCountIsWritten() {
        EyeDoseClause clause = eyes.eyeDoseClause("Instill 1 drop OU BID x 7 days", List.of());

        assertThat(clause.courseCount()).isNull();
        assertThat(clause.courseCountSpan()).isNull();
    }
}
