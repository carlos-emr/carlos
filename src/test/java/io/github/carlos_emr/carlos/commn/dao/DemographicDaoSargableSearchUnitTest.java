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
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Unit tests for anchored literal regex detection in {@link DemographicDaoImpl}.
 *
 * @since 2026-12-25
 */
@DisplayName("DemographicDaoImpl Sargable Search Unit Tests")
@Tag("unit")
@Tag("dao")
class DemographicDaoSargableSearchUnitTest {

    @ParameterizedTest
    @ValueSource(strings = {
        "^FAKE",
        "^O'Brien-Test",
        "^12345",
        "^A"
    })
    void shouldAcceptAnchoredLiteralPrefix_whenNoRegexOrLikeMetacharactersPresent(String pattern) {
        assertThat(DemographicDaoImpl.isAnchoredLiteralRegex(pattern)).isTrue();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        "^",
        "FAKE",
        "^FA.KE",
        "^FA*KE",
        "^FA+KE",
        "^FA?KE",
        "^FA[K]E",
        "^FA(K)E",
        "^FA{1}KE",
        "^FA|KE",
        "^FA\\KE",
        "^FAKE$",
        "^^FAKE",
        "^FA%KE",
        "^FA_KE"
    })
    void shouldRejectNonAnchoredOrMetacharacterPattern_whenCheckingPrefixRewrite(String pattern) {
        assertThat(DemographicDaoImpl.isAnchoredLiteralRegex(pattern)).isFalse();
    }
}
