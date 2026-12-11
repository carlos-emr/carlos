/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.math.BigDecimal;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONExt;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mockStatic;

/**
 * Unit tests for {@link BillingOnCorrectionVersion}: what changes the version of an Ontario bill
 * on the correction page, and what must not (#7154 A18).
 *
 * @since 2026-12-10
 */
@Tag("unit")
@Tag("billing")
class BillingOnCorrectionVersionUnitTest {

    @Test
    void shouldChangeTheVersion_whenAnItemFeeChanges() {
        String before = BillingOnCorrectionVersion.of(bill(item(7, "30.00", "O"), item(8, "50.00", "O")),
                null, null, null);

        String after = BillingOnCorrectionVersion.of(bill(item(7, "31.00", "O"), item(8, "50.00", "O")),
                null, null, null);

        assertThat(after).isNotEqualTo(before);
    }

    @Test
    void shouldChangeTheVersion_whenADeletedLineIsRestored() {
        String deleted = BillingOnCorrectionVersion.of(bill(item(7, "30.00", "D"), item(8, "50.00", "O")),
                null, null, null);

        String restored = BillingOnCorrectionVersion.of(bill(item(7, "30.00", "O"), item(8, "50.00", "O")),
                null, null, null);

        assertThat(restored).isNotEqualTo(deleted);
    }

    @Test
    void shouldKeepTheVersion_whenOnlyPaidChanges() {
        BillingONCHeader1 unpaid = bill(item(7, "30.00", "O"), item(8, "50.00", "O"));
        unpaid.setPaid(new BigDecimal("0.00"));
        BillingONCHeader1 paid = bill(item(7, "30.00", "O"), item(8, "50.00", "O"));
        paid.setPaid(new BigDecimal("30.00"));

        assertThat(BillingOnCorrectionVersion.of(paid, null, null, null))
                .isEqualTo(BillingOnCorrectionVersion.of(unpaid, null, null, null));
    }

    @Test
    void shouldKeepTheVersion_forTheSameItemsInAnotherOrder() {
        String inIdOrder = BillingOnCorrectionVersion.of(bill(item(7, "30.00", "O"), item(8, "50.00", "O")),
                null, null, null);

        String reversed = BillingOnCorrectionVersion.of(bill(item(8, "50.00", "O"), item(7, "30.00", "O")),
                null, null, null);

        assertThat(reversed).isEqualTo(inIdOrder);
    }

    @Test
    void shouldKeepTheVersion_whenTheTotalIsStoredAtAnotherScale() {
        BillingONCHeader1 twoPlaces = bill(item(7, "30.00", "O"));
        twoPlaces.setTotal(new BigDecimal("80.00"));
        BillingONCHeader1 noPlaces = bill(item(7, "30.00", "O"));
        noPlaces.setTotal(new BigDecimal("80"));

        assertThat(BillingOnCorrectionVersion.of(noPlaces, null, null, null))
                .isEqualTo(BillingOnCorrectionVersion.of(twoPlaces, null, null, null));
    }

    @Test
    void shouldChangeTheVersion_whenTheTotalChanges() {
        BillingONCHeader1 before = bill(item(7, "30.00", "O"));
        BillingONCHeader1 after = bill(item(7, "30.00", "O"));
        after.setTotal(new BigDecimal("81.00"));

        assertThat(BillingOnCorrectionVersion.of(after, null, null, null))
                .isNotEqualTo(BillingOnCorrectionVersion.of(before, null, null, null));
    }

    @Test
    void shouldChangeTheVersion_whenTheCommentChanges() {
        BillingONCHeader1 before = bill(item(7, "30.00", "O"));
        BillingONCHeader1 after = bill(item(7, "30.00", "O"));
        after.setComment("other");

        assertThat(BillingOnCorrectionVersion.of(after, null, null, null))
                .isNotEqualTo(BillingOnCorrectionVersion.of(before, null, null, null));
    }

    @Test
    void shouldChangeTheVersion_whenTheUseBillToStatusChanges() {
        BillingONCHeader1 bill = bill(item(7, "30.00", "O"), item(8, "50.00", "O"));

        String active = BillingOnCorrectionVersion.of(bill, null, null, ext("on", '1'));
        String inactive = BillingOnCorrectionVersion.of(bill, null, null, ext("on", '0'));
        String absent = BillingOnCorrectionVersion.of(bill, null, null, null);

        assertThat(active).isNotEqualTo(inactive).isNotEqualTo(absent);
        assertThat(inactive).isNotEqualTo(absent);
    }

    @Test
    void shouldChangeTheVersion_whenTheBillToOrDueDateChanges() {
        BillingONCHeader1 bill = bill(item(7, "30.00", "O"));

        String acme = BillingOnCorrectionVersion.of(bill, ext("Acme", '1'), ext("2026-04-01", '1'), null);
        String other = BillingOnCorrectionVersion.of(bill, ext("Other", '1'), ext("2026-04-01", '1'), null);
        String later = BillingOnCorrectionVersion.of(bill, ext("Acme", '1'), ext("2026-05-01", '1'), null);

        assertThat(other).isNotEqualTo(acme);
        assertThat(later).isNotEqualTo(acme);
    }

    @Test
    void shouldKeepTheFieldsApart_whenTwoExtensionValuesSwapTheirText() {
        // Length-prefixed fields: the same text split differently between two rows is another bill.
        BillingONCHeader1 bill = bill(item(7, "30.00", "O"));

        String split = BillingOnCorrectionVersion.of(bill, ext("ab", '1'), ext("c", '1'), null);
        String moved = BillingOnCorrectionVersion.of(bill, ext("a", '1'), ext("bc", '1'), null);

        assertThat(moved).isNotEqualTo(split);
    }

    @Test
    void shouldReturnAHexDigest_whenTheStoredAdmissionDateIsUnparseable() {
        BillingONCHeader1 bill = bill(item(7, "30.00", "O"), item(8, "50.00", "O"));
        ReflectionTestUtils.setField(bill, "admissionDate", "garbage");

        assertThat(BillingOnCorrectionVersion.of(bill, null, null, null)).matches("[0-9a-f]{64}");
    }

    @Test
    void shouldReturnAHexDigest_whenTheBillHasNullTotalAndNullItemFields() {
        BillingONCHeader1 bill = new BillingONCHeader1();
        BillingONItem blank = new BillingONItem();
        bill.addBillingItem(blank);
        bill.addBillingItem(item(7, "30.00", "O"));

        assertThat(BillingOnCorrectionVersion.of(bill, null, null, null)).matches("[0-9a-f]{64}");
    }

    @Test
    void shouldFailLoudly_whenSha256IsUnavailable() {
        BillingONCHeader1 bill = bill(item(7, "30.00", "O"));
        try (MockedStatic<MessageDigest> digests = mockStatic(MessageDigest.class)) {
            digests.when(() -> MessageDigest.getInstance("SHA-256"))
                    .thenThrow(new NoSuchAlgorithmException("SHA-256"));

            assertThatThrownBy(() -> BillingOnCorrectionVersion.of(bill, null, null, null))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("SHA-256 is unavailable");
        }
    }

    /** Bill 42, a stored claim with the header fields the correction page edits. */
    private static BillingONCHeader1 bill(BillingONItem... items) {
        BillingONCHeader1 bill = new BillingONCHeader1();
        ReflectionTestUtils.setField(bill, "id", 42);
        bill.setStatus("O");
        bill.setPayProgram("HCP");
        bill.setVisitType("00");
        bill.setFaciltyNum("0001");
        bill.setBillingDate(java.sql.Date.valueOf("2026-03-04"));
        bill.setAdmissionDate(java.sql.Date.valueOf("2026-03-01"));
        bill.setProviderNo("999998");
        bill.setProviderOhipNo("123456");
        bill.setProviderRmaNo("0001");
        bill.setComment("");
        bill.setProvince("ON");
        bill.setLocation("P1");
        bill.setTotal(new BigDecimal("80.00"));
        bill.setPaid(new BigDecimal("0.00"));
        for (BillingONItem item : items) {
            bill.addBillingItem(item);
        }
        return bill;
    }

    private static BillingONItem item(int id, String fee, String status) {
        BillingONItem item = new BillingONItem();
        ReflectionTestUtils.setField(item, "id", id);
        item.setServiceCode(id == 7 ? "A007A" : "K005A");
        item.setServiceCount("1");
        item.setFee(fee);
        item.setDx("250");
        item.setServiceDate(java.sql.Date.valueOf("2026-03-04"));
        item.setStatus(status);
        return item;
    }

    private static BillingONExt ext(String value, char status) {
        BillingONExt ext = new BillingONExt();
        ext.setValue(value);
        ext.setStatus(status);
        return ext;
    }
}
