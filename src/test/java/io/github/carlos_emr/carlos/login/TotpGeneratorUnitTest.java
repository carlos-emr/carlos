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
package io.github.carlos_emr.carlos.login;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@Isolated("Temporarily changes JVM locale defaults")
class TotpGeneratorUnitTest {
    private final TotpGenerator generator = new TotpGenerator();
    // RFC 6238 appendix B publishes this test key; it is not an application credential.
    @SuppressWarnings("PMD.HardCodedCryptoKey")
    private final SecretKeySpec key = new SecretKeySpec(
            "12345678901234567890".getBytes(StandardCharsets.US_ASCII), "HmacSHA1");

    @Test
    void shouldMatchRfc6238Sha1Vectors_withSixDigitDefault() throws Exception {
        Locale previous = Locale.getDefault();
        Locale previousFormat = Locale.getDefault(Locale.Category.FORMAT);
        Locale previousDisplay = Locale.getDefault(Locale.Category.DISPLAY);
        try {
            Locale.setDefault(Locale.US);
            long[] seconds = {59, 1111111109, 1111111111, 1234567890, 2000000000, 20000000000L};
            // RFC 6238 appendix B gives eight digits; the application keeps the last six.
            String[] expected = {"287082", "081804", "050471", "005924", "279037", "353130"};
            for (int i = 0; i < seconds.length; i++) {
                assertThat(generator.generateOneTimePasswordString(key, Instant.ofEpochSecond(seconds[i])))
                        .as("RFC 6238 at %s seconds", seconds[i]).isEqualTo(expected[i]);
            }
        } finally {
            Locale.setDefault(previous);
            Locale.setDefault(Locale.Category.FORMAT, previousFormat);
            Locale.setDefault(Locale.Category.DISPLAY, previousDisplay);
        }
    }

    @Test
    void shouldSwitchCodes_atThirtySecondBoundaries() throws Exception {
        Instant boundary = Instant.ofEpochSecond(60);
        assertThat(generator.generateOneTimePasswordString(key, boundary.minusMillis(1)))
                .isEqualTo(generator.generateOneTimePasswordString(key, Instant.ofEpochSecond(30)));
        assertThat(generator.generateOneTimePasswordString(key, boundary))
                .isEqualTo(generator.generateOneTimePasswordString(key, boundary.plusSeconds(29)));
        assertThat(generator.generateOneTimePasswordString(key, boundary))
                .isNotEqualTo(generator.generateOneTimePasswordString(key, boundary.minusMillis(1)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ar-EG", "fa-IR", "th-TH-u-nu-thai", "en-CA", "fr-CA"})
    void shouldKeepProtocolDigitsAscii_withDifferentDefaultLocales(String languageTag) throws Exception {
        Locale previous = Locale.getDefault();
        Locale previousFormat = Locale.getDefault(Locale.Category.FORMAT);
        Locale previousDisplay = Locale.getDefault(Locale.Category.DISPLAY);
        try {
            Locale.setDefault(Locale.forLanguageTag(languageTag));
            long[] seconds = {59, 1111111109, 1111111111, 1234567890, 2000000000, 20000000000L};
            String[] expected = {"287082", "081804", "050471", "005924", "279037", "353130"};
            for (int index = 0; index < seconds.length; index++) {
                assertThat(generator.generateOneTimePasswordString(key, Instant.ofEpochSecond(seconds[index])))
                        .as("RFC 6238 at %s seconds with %s", seconds[index], languageTag)
                        .isEqualTo(expected[index]).matches("[0-9]{6}");
            }
        } finally {
            Locale.setDefault(previous);
            Locale.setDefault(Locale.Category.FORMAT, previousFormat);
            Locale.setDefault(Locale.Category.DISPLAY, previousDisplay);
        }
    }
}
