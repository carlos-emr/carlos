/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link ReferenceRange#split(String)}.
 *
 * @since 2026-12-26
 */
@Tag("unit")
@Tag("lab")
@DisplayName("ReferenceRange unit tests")
class ReferenceRangeUnitTest {

    @Test
    void shouldReturnEmptyLimits_whenInputIsNullOrBlank() {
        assertThat(ReferenceRange.split(null)).containsExactly("", "", "");
        assertThat(ReferenceRange.split("")).containsExactly("", "", "");
        assertThat(ReferenceRange.split("   ")).containsExactly("", "", "");
    }

    @Test
    void shouldSplitNumericAndDirectionalRanges_whenRangeIsValid() {
        assertThat(ReferenceRange.split(" 3.5 - 5.0 ")).containsExactly("", "3.5", "5.0");
        assertThat(ReferenceRange.split("> 10")).containsExactly("", "10", "");
        assertThat(ReferenceRange.split("< 5.5")).containsExactly("", "", "5.5");
        assertThat(ReferenceRange.split("Negative")).containsExactly("Negative", "", "");
    }
}
