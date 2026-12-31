/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Pins the bill types the Ontario Billing Correction page offers to the codes the claim entities
 * accept.
 *
 * <p>The correction save writes the chosen bill type through the strict status setters. A bill
 * type the page offers but {@link BillingStatus#KNOWN} lacks therefore cannot be saved, and
 * neither can any other edit to a claim already stored with it. "H | Capitated" and
 * "X | Bad Debt" were in that state (issue #6935, row C9).</p>
 */
@DisplayName("Ontario Billing Correction bill types")
@Tag("unit")
@Tag("billing")
class BillingStatusCorrectionPageUnitTest {

    private static final Path CORRECTION_PAGE =
            Path.of("src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingONCorrection.jsp");
    private static final Pattern STATUS_SELECT =
            Pattern.compile("<select[^>]*\\bname=\"status\"[^>]*>(.*?)</select>", Pattern.DOTALL);
    private static final Pattern OPTION_VALUE = Pattern.compile("<option\\s+value=\"([^\"]*)\"");

    @Test
    void shouldAcceptEveryBillType_offeredByTheCorrectionPage() throws IOException {
        Set<String> offered = offeredBillTypes();

        // Guards the parse itself: an empty or tiny set would make the next assertion vacuous.
        assertThat(offered).contains(BillingStatus.OPEN, BillingStatus.SETTLED, "H", "X");
        assertThat(offered).isSubsetOf(BillingStatus.KNOWN);
    }

    @ParameterizedTest
    @ValueSource(strings = {BillingStatus.CAPITATED, BillingStatus.BAD_DEBT})
    void shouldSaveHeaderAndItem_whenBillTypeIsCapitatedOrBadDebt(String status) {
        BillingONCHeader1 header = new BillingONCHeader1();
        BillingONItem item = new BillingONItem();
        long warningsBefore = BillingStatus.unknownStatusWarningCount();

        assertThatCode(() -> header.setStatusStrict(status)).doesNotThrowAnyException();
        assertThatCode(() -> item.setStatusStrict(status)).doesNotThrowAnyException();
        header.setStatus(status);
        item.setStatus(status);

        assertThat(header.getStatus()).isEqualTo(status);
        assertThat(item.getStatus()).isEqualTo(status);
        assertThat(BillingStatus.unknownStatusWarningCount()).isEqualTo(warningsBefore);
    }

    @ParameterizedTest
    @ValueSource(strings = {BillingStatus.CAPITATED, BillingStatus.BAD_DEBT})
    void shouldLeaveUnbillAvailable_forCapitatedAndBadDebtClaims(String status) {
        assertThat(BillingStatus.isSubmittedOrSettled(status)).isFalse();
    }

    private static Set<String> offeredBillTypes() throws IOException {
        Matcher select = STATUS_SELECT.matcher(Files.readString(CORRECTION_PAGE));
        assertThat(select.find()).as("the bill type <select name=\"status\">").isTrue();
        Set<String> values = new LinkedHashSet<>();
        Matcher option = OPTION_VALUE.matcher(select.group(1));
        while (option.find()) {
            if (!option.group(1).isEmpty()) {
                values.add(option.group(1));
            }
        }
        return values;
    }

    @ParameterizedTest
    @ValueSource(strings = {"NL", "NF"})
    void shouldSelectStoredProvince_whenCorrectingNewfoundlandInvoice(String province) throws IOException {
        String page = Files.readString(CORRECTION_PAGE);
        int start = page.indexOf("<select name=\"hc_type\"");
        assertThat(start).isNotNegative();
        assertThat(page.substring(start, page.indexOf("</select>", start)))
                .contains("<option value=\"" + province + "\" ${__hc eq '" + province + "' ? 'selected' : ''}>");
    }
}
