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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.BillingBean;
import io.github.carlos_emr.BillingDataBean;
import io.github.carlos_emr.BillingPatientDataBean;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Each validated BC billing correction is found only by its own key (issue #7114).
 *
 * @since 2026-12-09
 */
@Tag("unit")
@Tag("billing")
@DisplayName("BC correction staging")
class BcCorrectionStagingUnitTest {

    private final MockHttpSession session = new MockHttpSession();

    @Test
    void shouldKeepEachWindowsCorrection_whenTwoInvoicesAreCorrectedAtOnce() {
        String first = stage("101");
        String second = stage("202");

        assertThat(find(first).data().getBilling_no()).isEqualTo("101");
        assertThat(find(second).data().getBilling_no()).isEqualTo("202");
        assertThat(find(first).rowState()).isEqualTo("state-101");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "short", "AAAAAAAAAAAAAAAAAAAAA!", "AAAAAAAAAAAAAAAAAAAAAAA"})
    void shouldFindNoCorrection_whenTheKeyIsMalformed(String key) {
        stage("101");

        assertThat(find(key)).isNull();
    }

    @Test
    void shouldFindNoCorrection_whenTheKeyWasNeverIssued() {
        stage("101");

        assertThat(find("AAAAAAAAAAAAAAAAAAAAAA")).isNull();
        assertThat(BcCorrectionStaging.find(new MockHttpServletRequest())).isNull();
    }

    @Test
    void shouldRemoveOnlyTheNamedCorrection_whenOneIsSubmitted() {
        String submitted = stage("101");
        String other = stage("202");

        MockHttpServletRequest request = request(submitted);
        BcCorrectionStaging.remove(request);

        assertThat(find(submitted)).isNull();
        assertThat(find(other).data().getBilling_no()).isEqualTo("202");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not-a-key", "AAAAAAAAAAAAAAAAAAAAAA"})
    void shouldRemoveNothing_whenTheRequestNamesNoStagedCorrection(String key) {
        String staged = stage("101");

        BcCorrectionStaging.remove(request(key));
        // A request without a session has nothing to remove either.
        MockHttpServletRequest sessionless = new MockHttpServletRequest();
        sessionless.setParameter(BcCorrectionStaging.KEY_PARAMETER, staged);
        BcCorrectionStaging.remove(sessionless);

        assertThat(find(staged).data().getBilling_no()).isEqualTo("101");
    }

    @Test
    void shouldRemoveQuietly_whenTheSessionEndedAfterTheCorrectionCommitted() {
        String key = stage("101");
        // A logout in another tab ended the session after the correction was saved.
        MockHttpSession ended = new MockHttpSession();
        ended.invalidate();
        // A mock: MockHttpServletRequest stops handing out a session once it is invalidated.
        HttpServletRequest submitted = mock(HttpServletRequest.class);
        when(submitted.getParameter(BcCorrectionStaging.KEY_PARAMETER)).thenReturn(key);
        when(submitted.getSession(false)).thenReturn(ended);

        assertThatCode(() -> BcCorrectionStaging.remove(submitted)).doesNotThrowAnyException();
    }

    @Test
    void shouldDropTheOldestCorrection_whenMoreAreStagedThanTheCap() {
        List<String> keys = new ArrayList<>();
        for (int i = 0; i <= BcCorrectionStaging.MAX_ENTRIES; i++) {
            keys.add(stage(Integer.toString(100 + i)));
        }

        assertThat(find(keys.get(0))).isNull();
        assertThat(find(keys.get(keys.size() - 1)).data().getBilling_no())
                .isEqualTo(Integer.toString(100 + BcCorrectionStaging.MAX_ENTRIES));
    }

    @ParameterizedTest
    @CsvSource(ignoreLeadingAndTrailingWhitespace = false,
            value = {"4242,4242", " 4242 ,4242", "0042,42", "0,0", "2147483647,2147483647"})
    void shouldReadTheInvoiceNumber_whenTheTextIsOne(String text, int number) {
        assertThat(BcCorrectionStaging.invoiceNumber(text)).isEqualTo(number);
    }

    /** {@code Long.parseLong} alone would read the Arabic digits as 42. */
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", "-5", "+7", "1.5", "12a", "\u0664\u0662", "2147483648", "10000000000"})
    void shouldReadNoInvoiceNumber_whenTheTextIsNone(String text) {
        assertThat(BcCorrectionStaging.invoiceNumber(text)).isNull();
    }

    private String stage(String billingNo) {
        BillingDataBean data = new BillingDataBean();
        data.setBilling_no(billingNo);
        String key = BcCorrectionStaging.stage(request(null), new BcCorrectionStaging.StagedCorrection(
                new BillingBean(), data, new BillingPatientDataBean(), "state-" + billingNo));
        assertThat(BcCorrectionStaging.isKey(key)).isTrue();
        return key;
    }

    private BcCorrectionStaging.StagedCorrection find(String key) {
        return BcCorrectionStaging.find(request(key));
    }

    private MockHttpServletRequest request(String key) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);
        if (key != null) {
            request.setParameter(BcCorrectionStaging.KEY_PARAMETER, key);
        }
        return request;
    }
}
