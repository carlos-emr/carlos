/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import ca.uhn.hl7v2.DefaultHapiContext;
import ca.uhn.hl7v2.HL7Exception;
import ca.uhn.hl7v2.model.v26.datatype.XTN;
import ca.uhn.hl7v2.model.v26.message.ADT_A01;
import io.github.carlos_emr.carlos.phone.PhoneNumber;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@DisplayName("HL7 v2 XTN phone adapter")
class XtnPhoneUnitTest {

    private static XTN newXtn() throws HL7Exception {
        ADT_A01 message = new ADT_A01(new DefaultHapiContext().getModelClassFactory());
        return message.getPID().getPhoneNumberHome(0);
    }

    @Test
    void shouldFillComponentTwelve_forReadableNumber() throws HL7Exception {
        XTN xtn = newXtn();
        XtnPhoneComposer.fillUnformatted(xtn, PhoneNumber.fromStored("+16045551234;ext=22"));
        assertThat(xtn.getUnformattedTelephoneNumber().getValue()).isEqualTo("604-555-1234 ext. 22");
    }

    @Test
    void shouldFillComponentTwelve_forNumberOutsideNorthAmerica() throws HL7Exception {
        XTN xtn = newXtn();
        XtnPhoneComposer.fillUnformatted(xtn, PhoneNumber.fromStored("+442079460958"));
        assertThat(xtn.getUnformattedTelephoneNumber().getValue()).isEqualTo("+44 20 7946 0958");
    }

    @Test
    void shouldFillComponentTwelve_withTextForUnreadable() throws HL7Exception {
        XTN xtn = newXtn();
        XtnPhoneComposer.fillUnformatted(xtn, PhoneNumber.fromStored("unlisted"));
        assertThat(xtn.getUnformattedTelephoneNumber().getValue()).isEqualTo("unlisted");
    }

    @Test
    void shouldLeaveComponentTwelveEmpty_forEmptyNumber() throws HL7Exception {
        XTN xtn = newXtn();
        XtnPhoneComposer.fillUnformatted(xtn, PhoneNumber.empty());
        assertThat(xtn.getUnformattedTelephoneNumber().getValue()).isNull();
        XtnPhoneComposer.fillUnformatted(xtn, null);
        assertThat(xtn.getUnformattedTelephoneNumber().getValue()).isNull();
    }

    @Test
    void shouldUseComponentOne_whenPresent() {
        assertThat(XtnPhoneParser.typedValue("(604) 555-0142", "", "", "", "", "")).isEqualTo("(604) 555-0142");
        assertThat(XtnPhoneParser.typedValue("(604) 555-0142", "1", "416", "5550143", "9", "other"))
                .isEqualTo("(604) 555-0142");
    }

    @Test
    void shouldJoinComponentsFiveToEight_whenComponentOneIsEmpty() {
        assertThat(XtnPhoneParser.typedValue("", "1", "604", "5550142", "22", "")).isEqualTo("+1 604 5550142 x22");
        assertThat(XtnPhoneParser.typedValue(null, "44", "20", "79460958", "", null)).isEqualTo("+44 20 79460958");
        assertThat(XtnPhoneParser.typedValue("", "", "604", "5550142", "", "")).isEqualTo("604 5550142");
    }

    @Test
    void shouldUseComponentTwelve_whenOnlyItIsPresent() {
        assertThat(XtnPhoneParser.typedValue("", "", "", "", "", "604-555-0142 ext. 22"))
                .isEqualTo("604-555-0142 ext. 22");
    }

    @Test
    void shouldPreferComponentOne_whenComponentOneAndTwelveArePresent() {
        assertThat(XtnPhoneParser.typedValue("604-555-0142", "", "", "", "", "unlisted"))
                .isEqualTo("604-555-0142");
    }

    @Test
    void shouldReturnEmpty_whenEveryComponentIsEmpty() {
        assertThat(XtnPhoneParser.typedValue("", "", "", "", "", "")).isEmpty();
        assertThat(XtnPhoneParser.typedValue(null, null, null, null, null, null)).isEmpty();
    }

    @Test
    void shouldUseComponentTwelve_whenOnlyCountryCodeIsGiven() {
        assertThat(XtnPhoneParser.typedValue("", "1", "", "", "", "604-555-0123")).isEqualTo("604-555-0123");
    }

    @Test
    void shouldUseComponentTwelve_whenOnlyExtensionIsGiven() {
        assertThat(XtnPhoneParser.typedValue("", "", "", "", "22", "604-555-0123")).isEqualTo("604-555-0123");
    }

    @Test
    void shouldReturnEmpty_whenOnlyCountryCodeIsGiven() {
        assertThat(XtnPhoneParser.typedValue("", "1", "", "", "", "")).isEmpty();
    }
}
