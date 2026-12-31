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
package io.github.carlos_emr.carlos.messenger.pageUtil;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@Tag("messenger")
@DisplayName("Receipt of a sent message")
class SentMessageReceiptUnitTest {

    /** SHA-256 over the recipients, the subject, the text and the patient, each after its length in four bytes. */
    private static final String DIGEST = "d6036e7073e92f4e165947aff0ae0bc9a5c817b1cdf819ad3031a5a89a4af90b";

    private static MessageComposeForm form(String archive, String... recipients) {
        return new MessageComposeForm(Arrays.asList(recipients), "FAKE body", "FAKE subject", null, null, archive, List.of("55"));
    }

    @Test
    void shouldKeepTheTextOfEarlierVersions_forAMessageWithWarnings() {
        SentMessageReceipt receipt = SentMessageReceipt.of(form("1", " 999101 ", "5", "999101", "", null),
                Set.of(AfterSendWarning.NOT_ARCHIVED, AfterSendWarning.RECIPIENTS_MISSED), "101: On Call.");

        assertThat(receipt.write(77)).isEqualTo("77:v2." + DIGEST + ".archive-55:0011:101: On Call.");
        assertThat(SentMessageReceipt.read(receipt.write(77))).isEqualTo(receipt);
        assertThat(receipt.isFor(form(null, "5", "999101"))).isTrue();
        assertThat(receipt.isFor(form("1", "5"))).isFalse();
        assertThat(receipt.asksForTheSameAfterwards(form("1", "5"))).isTrue();
        assertThat(receipt.asksForTheSameAfterwards(form(null, "5"))).isFalse();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "77", "77:" + DIGEST})
    void shouldReadNothing_fromATextThatIsNoReceipt(String text) {
        assertThat(SentMessageReceipt.read(text)).isNull();
    }

    @Test
    void shouldReadAnEmptyRecipientLine_whenTheMessageNamedNobody() {
        assertThat(SentMessageReceipt.read("77:v2." + DIGEST + ".send:0000:"))
                .returns("", SentMessageReceipt::recipients).returns(Set.of(), SentMessageReceipt::warnings);
    }

    @Test
    void shouldTellFormsApart_whenTextMovesFromOneFieldToTheNext() {
        MessageComposeForm one = new MessageComposeForm(List.of(), "b", "FAKE a", null, null, null, null);
        MessageComposeForm other = new MessageComposeForm(List.of(), "", "FAKE ab", null, null, null, null);

        assertThat(SentMessageReceipt.digestOf(one)).isNotEqualTo(SentMessageReceipt.digestOf(other));
    }
}
