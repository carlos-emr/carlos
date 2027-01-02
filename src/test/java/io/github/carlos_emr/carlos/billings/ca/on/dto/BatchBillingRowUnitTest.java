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
 */
package io.github.carlos_emr.carlos.billings.ca.on.dto;

import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The value of a box on the batch billing page and the entry that it names. */
@Tag("unit")
@Tag("billing")
class BatchBillingRowUnitTest {

    @ParameterizedTest
    @ValueSource(strings = {"A007A;250;42;999998", ";;42;", "A007A;;42;999998"})
    void shouldGiveTheSameValue_afterReadingIt(String value) {
        assertThat(BatchBillingRow.parse(value).value()).isEqualTo(value);
    }

    @Test
    void shouldLeaveOutWhatIsMissing_inTheValueOfTheBox() {
        assertThat(new BatchBillingRow(null, null, 42, null).value()).isEqualTo(";;42;");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "A007A;42;999998", "A007A;250;42;999998;x", "A007A;250;one;999998",
            "A007A;250;-1;999998", "A007A;250;99999999999;999998"})
    void shouldRefuseAValue_whichNoBoxHas(String value) {
        assertThatThrownBy(() -> BatchBillingRow.parse(value)).isInstanceOf(BillingValidationException.class)
                .hasMessage("A selected row of the batch cannot be read.");
    }
}
