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
package io.github.carlos_emr.carlos.i18n;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * BC Birth Summary 2008, BC-NewBorn 2008 and BC-AR 2007 showed raw {@code ???key???} labels: the pages name keys that
 * no bundle defined (issue #4949). Every label key these pages render must be defined in every shipped locale.
 *
 * @since 2026-10-18
 */
@DisplayName("BC perinatal form label keys")
@Tag("unit")
@Tag("i18n")
class BcPerinatalFormI18nKeysUnitTest {

    private static Properties bundle(String locale) throws IOException {
        try (InputStream in = BcPerinatalFormI18nKeysUnitTest.class.getResourceAsStream("/oscarResources_" + locale + ".properties")) {
            assertThat(in).as("oscarResources_%s.properties on the classpath", locale).isNotNull();
            Properties properties = new Properties();
            properties.load(in);
            return properties;
        }
    }

    /** The English recovered from the pages before their keys were introduced, with its spelling corrected. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "form.bcbirthsummo.cervixDialated|Cervix Dilated",
            "form.bcbirthsummo.trailOfLabour|Trial of Labour",
            "form.bcbirthsummo.dateFormat|dd/mm/yyyy",
    })
    void shouldSpellTheEnglishLabel_correctly(String key, String english) throws IOException {
        assertThat(bundle("en").getProperty(key)).isEqualTo(english);
    }
}
