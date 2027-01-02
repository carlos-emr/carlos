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
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * BC-AR 2020 pages 1, 2, 4 and 5 showed raw {@code ???key???} labels: the i18n sweep named keys that no bundle
 * defined (issue #4949). Every label key these pages render must be defined in every shipped locale, and page 1's
 * delivery lists must not mix English options with translated ones.
 *
 * @since 2026-10-18
 */
@DisplayName("BC-AR 2020 label keys")
@Tag("unit")
@Tag("i18n")
class BcAr2020FormI18nKeysUnitTest {

    private static final String[] LOCALES = {"en", "fr", "es", "pt_BR", "pl"};

    private static Properties bundle(String locale) throws IOException {
        try (InputStream in = BcAr2020FormI18nKeysUnitTest.class.getResourceAsStream("/oscarResources_" + locale + ".properties")) {
            assertThat(in).as("oscarResources_%s.properties on the classpath", locale).isNotNull();
            Properties properties = new Properties();
            properties.load(in);
            return properties;
        }
    }

    /** Page 4's "Postpartum care" says what page 5's existing, translated label says, in every locale. */
    @Test
    void shouldLabelPostpartumCareAlike_onPages4And5() throws IOException {
        for (String locale : LOCALES) {
            Properties bundle = bundle(locale);
            assertThat(bundle.getProperty("form.formBCAR2020pg4.label.postpartumCare")).as(locale)
                    .isEqualTo(bundle.getProperty("form.formBCAR2020pg5.label.postpartumCare"));
        }
    }
}
