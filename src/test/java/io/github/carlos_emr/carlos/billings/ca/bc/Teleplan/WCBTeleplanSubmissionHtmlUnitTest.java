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
package io.github.carlos_emr.carlos.billings.ca.bc.Teleplan;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.utility.SafeEncode;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Issue #3950: the Teleplan submission report (TeleplanFileWriter) renders WCB rows through
 * {@link WCBTeleplanSubmission}; worker names and claim values must be encoded there too.
 */
@DisplayName("WCBTeleplanSubmission report HTML encoding")
@Tag("unit")
@Tag("billing")
@Tag("security")
class WCBTeleplanSubmissionHtmlUnitTest {
    private final WCBTeleplanSubmission submission = new WCBTeleplanSubmission(new Demographic(), "901237217300");

    @Test
    void shouldEncodeWorkerNameAndCodes_whenRenderingWcbRow() {
        String html = submission.getHtmlLine("42", "1001", "<script>alert(1)</script>,Jane",
                "<b>phn</b>", "20260612", "<i>19950</i>", "10.00", "250", "", "");

        assertThat(html)
                .contains(SafeEncode.forHtmlContent("<script>alert(1)</script>,Jane"))
                .contains(SafeEncode.forHtmlContent("<b>phn</b>"))
                .contains(SafeEncode.forHtmlContent("<i>19950</i>"))
                .contains("openBrWindow('billingTeleplanCorrectionWCB?billing_no=0000042'")
                .doesNotContain("<script>")
                .doesNotContain("<b>")
                .doesNotContain("<i>");
    }

    @Test
    void shouldReturnLinkedErrorRow_whenDxCodeIsNotNumeric() {
        WCB wcb = new WCB();
        wcb.setW_wcbno("123");
        Billingmaster bm = new Billingmaster();
        bm.setBillingmasterNo(42);
        bm.setDxCode1("<x>");

        String html = submission.validate(wcb, bm);

        assertThat(html)
                .startsWith("<tr bgcolor='red'>")
                .contains("billingTeleplanCorrectionWCB?billing_no=0000042")
                .contains("ICD9 may only contain Numbers");
    }

    @Test
    void shouldReturnEmpty_whenWcbClaimIsValid() {
        WCB wcb = new WCB();
        wcb.setW_wcbno("123");
        Billingmaster bm = new Billingmaster();
        bm.setBillingmasterNo(42);
        bm.setDxCode1("250");

        assertThat(submission.validate(wcb, bm)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"T,'',T,'',000000000000", "T,61235,T,'',T61235000000", "B,61235,T,61236,B61235T61236"})
    void shouldSendNoReferralIndicator_forWcbClaimsWithoutAPractitionerNumber(String flag1, String number1,
            String flag2, String number2, String wire) {
        WCB wcb = new WCB();
        wcb.setW_doi(new java.util.Date(0));
        Billingmaster bm = new Billingmaster();
        bm.setBillingmasterNo(42);
        bm.setBillAmount("10.00");
        bm.setBillingCode("19950");
        bm.setBillingUnit("1");
        bm.setServiceDate("20260612");
        bm.setReferralFlag1(flag1);
        bm.setReferralNo1(number1);
        bm.setReferralFlag2(flag2);
        bm.setReferralNo2(number2);

        assertThat(submission.Line9("1", bm, wcb).substring(107, 119)).isEqualTo(wire);
    }
}
