/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.util;

import io.github.carlos_emr.CarlosProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link CarlosPropertiesCheck} locking down explicit null/blank handling and the
 * legacy fallback truth table without relying on thrown exceptions for control flow.
 *
 * @since 2026-12-25
 */
@Tag("unit")
@Tag("fast")
@Isolated
@DisplayName("CarlosPropertiesCheck")
class CarlosPropertiesCheckUnitTest {

    private static final String TEST_KEY = "carlos.properties.check.unit.test.key";
    private String originalValue;

    @BeforeEach
    void setUp() {
        originalValue = CarlosProperties.getInstance().getProperty(TEST_KEY);
        CarlosProperties.getInstance().remove(TEST_KEY);
    }

    @AfterEach
    void tearDown() {
        if (originalValue == null) {
            CarlosProperties.getInstance().remove(TEST_KEY);
        } else {
            CarlosProperties.getInstance().setProperty(TEST_KEY, originalValue);
        }
    }

    @Test
    @DisplayName("should skip body when property is unset and value is null without reverse or defaultVal")
    void shouldSkipBody_whenPropertyUnsetAndValueNull() throws Exception {
        CarlosPropertiesCheck tag = new CarlosPropertiesCheck();
        tag.setProperty(TEST_KEY);

        assertThat(tag.doStartTag()).isEqualTo(jakarta.servlet.jsp.tagext.Tag.SKIP_BODY);
    }

    @Test
    @DisplayName("should include body when property is unset and defaultVal is true")
    void shouldIncludeBody_whenPropertyUnsetAndDefaultValTrue() throws Exception {
        CarlosPropertiesCheck tag = new CarlosPropertiesCheck();
        tag.setProperty(TEST_KEY);
        tag.setDefaultVal("true");

        assertThat(tag.doStartTag()).isEqualTo(jakarta.servlet.jsp.tagext.Tag.EVAL_BODY_INCLUDE);
    }

    @Test
    @DisplayName("should include body when property is unset and reverse is true")
    void shouldIncludeBody_whenPropertyUnsetAndReverseTrue() throws Exception {
        CarlosPropertiesCheck tag = new CarlosPropertiesCheck();
        tag.setProperty(TEST_KEY);
        tag.setReverse("true");

        assertThat(tag.doStartTag()).isEqualTo(jakarta.servlet.jsp.tagext.Tag.EVAL_BODY_INCLUDE);
    }

    @Test
    @DisplayName("should apply fallback truth table when property name is null or blank")
    void shouldApplyFallbackTruthTable_whenPropertyNameIsNullOrBlank() throws Exception {
        CarlosPropertiesCheck nullPropTag = new CarlosPropertiesCheck();
        assertThat(nullPropTag.doStartTag()).isEqualTo(jakarta.servlet.jsp.tagext.Tag.SKIP_BODY);

        CarlosPropertiesCheck blankPropDefaultTrue = new CarlosPropertiesCheck();
        blankPropDefaultTrue.setProperty("   ");
        blankPropDefaultTrue.setDefaultVal("true");
        assertThat(blankPropDefaultTrue.doStartTag()).isEqualTo(jakarta.servlet.jsp.tagext.Tag.EVAL_BODY_INCLUDE);

        CarlosPropertiesCheck blankPropReverseTrue = new CarlosPropertiesCheck();
        blankPropReverseTrue.setProperty("");
        blankPropReverseTrue.setReverse("true");
        assertThat(blankPropReverseTrue.doStartTag()).isEqualTo(jakarta.servlet.jsp.tagext.Tag.EVAL_BODY_INCLUDE);
    }

    @Test
    @DisplayName("should evaluate exact value equality and invert when reverse is true")
    void shouldEvaluateExactEquality_whenPropertyIsConfigured() throws Exception {
        CarlosProperties.getInstance().setProperty(TEST_KEY, "yes");

        CarlosPropertiesCheck matching = new CarlosPropertiesCheck();
        matching.setProperty(TEST_KEY);
        matching.setValue("yes");
        assertThat(matching.doStartTag()).isEqualTo(jakarta.servlet.jsp.tagext.Tag.EVAL_BODY_INCLUDE);

        CarlosPropertiesCheck matchingReversed = new CarlosPropertiesCheck();
        matchingReversed.setProperty(TEST_KEY);
        matchingReversed.setValue("yes");
        matchingReversed.setReverse("true");
        assertThat(matchingReversed.doStartTag()).isEqualTo(jakarta.servlet.jsp.tagext.Tag.SKIP_BODY);

        CarlosPropertiesCheck nonMatchingReversed = new CarlosPropertiesCheck();
        nonMatchingReversed.setProperty(TEST_KEY);
        nonMatchingReversed.setValue("no");
        nonMatchingReversed.setReverse("true");
        assertThat(nonMatchingReversed.doStartTag()).isEqualTo(jakarta.servlet.jsp.tagext.Tag.EVAL_BODY_INCLUDE);

        CarlosPropertiesCheck nullExpectedValue = new CarlosPropertiesCheck();
        nullExpectedValue.setProperty(TEST_KEY);
        assertThat(nullExpectedValue.doStartTag()).isEqualTo(jakarta.servlet.jsp.tagext.Tag.SKIP_BODY);
    }
}
