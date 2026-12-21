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
package io.github.carlos_emr.carlos.appointment.search;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for the {@link SearchConfig} encrypt/decrypt methods.
 *
 * <p>Validates the AES/GCM/NoPadding cipher round-trip, IV randomness,
 * null-key passthrough behaviour, and tamper detection.</p>
 *
 * @since 2026-04-14
 */
@Tag("unit")
@Tag("fast")
@Tag("appointment")
@DisplayName("SearchConfig AES/GCM encrypt/decrypt")
class SearchConfigUnitTest {

    private SearchConfig config;

    @BeforeEach
    void setUp() throws Exception {
        config = new SearchConfig();
        config.genSecKey();
    }

    @Test
    @DisplayName("should round-trip encrypt then decrypt with AES/GCM cipher")
    void shouldRoundTrip_withAesGcmCipher() throws Exception {
        String plaintext = "appointmentType:42:providerA";
        String ct1 = config.encrypt(plaintext);
        String ct2 = config.encrypt(plaintext);

        assertThat(ct1).isNotEqualTo(ct2);                        // IV randomness
        assertThat(config.decrypt(ct1)).isEqualTo(plaintext);
        assertThat(config.decrypt(ct2)).isEqualTo(plaintext);
    }

    @Test
    @DisplayName("should refuse issuing or reading an offer without a key")
    void shouldRefuseBooking_whenSecretKeyIsNull() {
        SearchConfig noKeyConfig = new SearchConfig();
        String plaintext = "someValue";

        assertThatThrownBy(() -> noKeyConfig.encrypt(plaintext)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> noKeyConfig.decrypt(plaintext)).isInstanceOf(IllegalStateException.class);
        AppointmentType type = new AppointmentType();
        type.setId(1L);
        assertThatThrownBy(() -> noKeyConfig.getBookingType(type, "123")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("should handle empty string round-trip")
    void shouldHandleEmptyString_whenEncryptingAndDecrypting() throws Exception {
        String empty = "";
        String encrypted = config.encrypt(empty);
        assertThat(config.decrypt(encrypted)).isEqualTo(empty);
    }

    @Test
    @DisplayName("should handle unicode content round-trip")
    void shouldHandleUnicode_whenEncryptingAndDecrypting() throws Exception {
        String unicode = "provider:日本語テスト:42";
        String encrypted = config.encrypt(unicode);
        assertThat(config.decrypt(encrypted)).isEqualTo(unicode);
    }

    @Test
    @DisplayName("should reject tampered ciphertext with an exception")
    void shouldRejectTamperedCiphertext_whenDecrypting() throws Exception {
        String encrypted = config.encrypt("appointmentType:1:providerB");
        byte[] decoded = java.util.Base64.getDecoder().decode(encrypted);
        decoded[decoded.length - 1] ^= 0xFF;
        String tampered = java.util.Base64.getEncoder().encodeToString(decoded);

        assertThatThrownBy(() -> config.decrypt(tampered))
                .isInstanceOf(Exception.class);
    }

    @Test
    @DisplayName("should reject ciphertext that is too short")
    void shouldRejectShortCiphertext_whenDecrypting() throws Exception {
        String tooShort = java.util.Base64.getEncoder().encodeToString(new byte[10]);

        assertThatThrownBy(() -> config.decrypt(tooShort))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Ciphertext too short");
    }

    private static final String XML = """
            <clinic><timezone>America/Toronto</timezone>
            <appointment_type id="8" name="exam" mappingOscarApptType="1"/>
            <appointment_code code="A" duration="15"/>
            <allowedProvider providerNo="777111"><allowed_appointment id="8" appointment_codes="A"/></allowedProvider>
            </clinic>""";

    private SearchConfig reload(String provider, String encodedKey, String xml) throws Exception {
        return SearchConfig.forBooking(provider, xml.getBytes(java.nio.charset.StandardCharsets.UTF_8), encodedKey);
    }

    @Test
    void shouldReloadOffers_afterRestartAndRefreshConfigurationAfterKeyRotation() throws Exception {
        String key = io.github.carlos_emr.carlos.utility.EncryptionUtils.generateSecretKey();
        SearchConfig first = reload("777111", key, XML);
        String offer = first.getBookingType(first.getAppointmentType(8L), "777111").getId();
        assertThat(reload("777111", key, XML).getAppointmentTypeId(offer)).isEqualTo(8L);
        assertThat(reload("777112", key, XML).getAppointmentTypeId(offer)).isNull();
        assertThat(reload("777111", key, XML.replace("15", "30")).getAppointmentTypeId(offer)).isNull();
        String replacement = io.github.carlos_emr.carlos.utility.EncryptionUtils.generateSecretKey();
        SearchConfig next = reload("777111", replacement, XML);
        assertThat(next.getAppointmentTypeId(offer)).isNull();
        assertThat(next.getAppointmentType(8L).getName()).isEqualTo("exam");
        assertThat(next.decrypt(next.encrypt("current"))).isEqualTo("current");
    }

    @Test
    void shouldRejectBooking_whenKeyOrConfigurationIsInvalid() throws Exception {
        String key = io.github.carlos_emr.carlos.utility.EncryptionUtils.generateSecretKey();
        for (String invalid : java.util.List.of("0", "-5")) {
            String xml = XML.replace("appointment_codes=", "duration=\"" + invalid + "\" appointment_codes=");
            assertThatThrownBy(() -> reload("777111", key, xml)).isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Invalid provider duration");
        }
        assertThatThrownBy(() -> reload("777111", null, XML)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> reload("777111", "AA==", XML)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> reload("777111", key, XML.replace("15", "0"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> reload("777111", key, XML.replace("America/Toronto", "no-such-zone")))
                .isInstanceOf(java.time.DateTimeException.class);
        assertThatThrownBy(() -> reload("777111", key, XML.replace("code=\"A\"", "code=\"B\"")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldKeepTheOfferedDurationAndLocalStart_whenRoundTrippingAnAppointment() throws Exception {
        var start = new java.util.GregorianCalendar(java.util.TimeZone.getTimeZone("GMT-04:00"));
        start.set(2026, java.util.Calendar.AUGUST, 12, 9, 0, 0);
        start.set(java.util.Calendar.MILLISECOND, 0);
        var slot = new TimeSlot("222", "Clinic", start, 'A');
        slot.setAppointmentType(1L);
        slot.setDemographicNo(7);
        assertThat(config.decryptTimeSlot(config.encrypt(slot)).getDurationMinutes()).isNull();
        slot.setDurationMinutes(30);
        var read = config.decryptTimeSlot(config.encrypt(slot));
        assertThat(read.getDurationMinutes()).isEqualTo(30);
        assertThat(read.getDemographicNo()).isEqualTo(7);
        assertThat(read.getAvailableApptTime().getTime()).isEqualTo(start.getTime());
        assertThat(read.getAvailableApptTime().getTimeZone()).isEqualTo(start.getTimeZone());
    }
}
