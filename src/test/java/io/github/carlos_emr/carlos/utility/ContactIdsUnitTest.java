/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
class ContactIdsUnitTest {
    @Test
    void shouldParseNumericLinksWithoutInitializingTheContactDirectory() {
        assertThat(ContactIds.numeric("007")).isEqualTo(7);
        assertThat(ContactIds.numeric("2147483647")).isEqualTo(Integer.MAX_VALUE);
        assertThat(ContactIds.numeric("2147483648")).isNull();
        assertThat(ContactIds.numeric("1a")).isNull();
        assertThat(ContactIds.numeric("-1")).isNull();
        assertThat(ContactIds.numeric("")).isNull();
        assertThat(ContactIds.numeric(null)).isNull();
    }
}
