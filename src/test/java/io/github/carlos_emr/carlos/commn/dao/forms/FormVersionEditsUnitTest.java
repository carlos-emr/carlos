/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.commn.dao.forms;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@Tag("form")
class FormVersionEditsUnitTest {
    @Test
    void shouldBindKeysWithTheMappedType_whenFormsUseDifferentColumnWidths() {
        assertThat(FormVersionEdits.keyFor(Integer.class, 42)).isInstanceOf(Integer.class).isEqualTo(42);
        assertThat(FormVersionEdits.keyFor(Long.class, 42)).isInstanceOf(Long.class).isEqualTo(42L);
    }
}
