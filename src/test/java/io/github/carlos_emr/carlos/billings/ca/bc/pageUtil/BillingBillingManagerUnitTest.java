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

import io.github.carlos_emr.carlos.billings.ca.service.GstSettingsService;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Unit coverage for BC billing manager price/percentage calculations. */
@DisplayName("BillingBillingManager")
@Tag("unit")
@Tag("billing")
class BillingBillingManagerUnitTest extends CarlosUnitTestBase {

    @Test
    void shouldThrowHelpfulException_whenServicePercentageIsMalformed() {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        GstSettingsService gstSettingsService = mock(GstSettingsService.class);
        registerMock(BillingServiceDao.class, billingServiceDao);
        registerMock(GstSettingsService.class, gstSettingsService);
        when(gstSettingsService.getCurrentPercent()).thenReturn(BigDecimal.ZERO);

        BillingService service = new BillingService();
        service.setRegion("BC");
        service.setServiceCode("00100");
        service.setDescription("Office visit");
        service.setValue("10.00");
        service.setGstFlag(false);
        service.setPercentage("not-a-percent");
        when(billingServiceDao.findByServiceCode("00100")).thenReturn(List.of(service));

        BillingBillingManager manager = new BillingBillingManager();
        BillingBillingManager.BillingItem item = manager.new BillingItem("00100", "1");

        assertThatThrownBy(() -> item.fill("msp"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("invalid percentage")
                .hasMessageContaining("00100")
                .hasMessageContaining("not-a-percent")
                .hasCauseInstanceOf(NumberFormatException.class);
    }

    /**
     * A private receipt combines one bill per service line. Receive Payment refuses a line that
     * is not on the bill it is given, so each line must carry its own bill number, not the
     * receipt's first (issue #6938, W2B-D14-01).
     */
    @Test
    void shouldGiveEachLineItsOwnBillNumber_whenLoadingABillView() {
        BillingDao billingDao = mock(BillingDao.class);
        BillingmasterDAO billingmasterDao = mock(BillingmasterDAO.class);
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        GstSettingsService gstSettingsService = mock(GstSettingsService.class);
        registerMock(BillingDao.class, billingDao);
        registerMock(BillingmasterDAO.class, billingmasterDao);
        registerMock(BillingServiceDao.class, billingServiceDao);
        registerMock(GstSettingsService.class, gstSettingsService);
        when(gstSettingsService.getCurrentPercent()).thenReturn(BigDecimal.ZERO);

        Billing secondBill = new Billing();
        secondBill.setBillingtype("Pri");
        when(billingDao.find(202)).thenReturn(secondBill);
        Billingmaster line = new Billingmaster();
        line.setBillingmasterNo(9002);
        line.setBillingNo(202);
        line.setBillingCode("A0001");
        line.setBillingUnit("1");
        line.setBillAmount("25.00");
        when(billingmasterDao.getBillingmasterByBillingNo(202)).thenReturn(List.of(line));

        List<BillingBillingManager.BillingItem> items = new BillingBillingManager().getBillView("202");

        assertThat(items).hasSize(1);
        assertThat(items.get(0).getLineNo()).isEqualTo(9002);
        assertThat(items.get(0).getBillingNo()).isEqualTo("202");
    }

    /** Older and imported bills hold several services under one bill number. */
    @Test
    void shouldGiveEachLineItsOwnService_whenABillHasSeveralLines() {
        BillingmasterDAO billingmasterDao = registerBill("Pri");
        when(billingmasterDao.getBillingmasterByBillingNo(202))
                .thenReturn(List.of(line(9002, "00110", "1", "55.00"), line(9003, "00120", "2", "35.00")));

        List<BillingBillingManager.BillingItem> items = new BillingBillingManager().getBillView("202");

        assertThat(items).extracting("lineNo", "serviceCode", "description", "unit", "dispPrice", "dispLineTotal")
                .containsExactly(
                        tuple(9002, "00110", "FAKE CONSULTATION", 1.0, "55.00", "55.00"),
                        tuple(9003, "00120", "FAKE COUNSELLING", 2.0, "17.50", "35.00"));
    }

    /** The column may be empty, and it is 000 where nobody set it; the bill still charges the amount of the line. */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "000")
    void shouldKeepTheAmountOfALine_whenItHasNoQuantity(String unit) {
        BillingmasterDAO billingmasterDao = registerBill("Pri");
        when(billingmasterDao.getBillingmasterByBillingNo(202))
                .thenReturn(List.of(line(9002, "00110", "1", "55.00"), line(9003, "00120", unit, "35.00")));
        BillingBillingManager manager = new BillingBillingManager();

        ArrayList<BillingBillingManager.BillingItem> items = manager.getBillView("202");

        assertThat(manager.getGrandTotal(items)).isEqualTo("90.00");
        assertThat(items).extracting("serviceCode", "unit", "lineTotal", "dispLineTotal")
                .containsExactly(tuple("00110", 1.0, 55.0, "55.00"), tuple("00120", 0.0, 35.0, "35.00"));
        BillingViewBean receipt = new BillingViewBean();
        receipt.setBillItem(items);
        assertThat(receipt.calculateSubtotal()).isEqualTo(90.0);
        assertThat(receipt.calculateTotal()).isEqualTo(90.0);
    }

    /** A WorkSafeBC bill is billed under the fee item of its form, whatever the claim line says. */
    @Test
    void shouldTakeTheFeeItemOfTheForm_forEveryLineOfAWorkSafeBill() {
        BillingmasterDAO billingmasterDao = registerBill("WCB");
        when(billingmasterDao.getBillingmasterByBillingNo(202))
                .thenReturn(List.of(line(9002, "00100", "3", "55.00"), line(9003, "00120", "2", "35.00")));
        WCB form = new WCB();
        form.setW_feeitem("00110");
        when(billingmasterDao.getWcbByBillingNo(202)).thenReturn(form);

        List<BillingBillingManager.BillingItem> items = new BillingBillingManager().getBillView("202");

        assertThat(items).extracting("serviceCode", "unit")
                .containsExactly(tuple("00110", 1.0), tuple("00110", 1.0));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"12,50", "12.5.0"})
    void shouldNameTheServiceCode_whenItsListPriceIsNotAnAmount(String price) {
        registerBill("Pri");
        BillingService mistyped = service("AFAKE1", "FAKE private service", price);
        when(SpringUtils.getBean(BillingServiceDao.class).findByServiceCode("AFAKE1"))
                .thenReturn(List.of(mistyped));
        BillingBillingManager manager = new BillingBillingManager();
        manager.setBillTtype("Pri");

        assertThatThrownBy(() -> manager.getDups2(new String[0], "FAKE1", "", "", "1", "", ""))
                .isInstanceOf(BillingBillingManager.UnreadablePriceException.class)
                .extracting("serviceCode").isEqualTo("AFAKE1");
    }

    /** A saved bill has its own amount, so a price mistyped since must not close it. */
    @Test
    void shouldStillShowASavedBill_whenTheListPriceIsNoLongerAnAmount() {
        BillingmasterDAO billingmasterDao = registerBill("Pri");
        BillingService mistyped = service("00110", "FAKE CONSULTATION", "12,50");
        when(SpringUtils.getBean(BillingServiceDao.class).findByServiceCode("00110")).thenReturn(List.of(mistyped));
        when(billingmasterDao.getBillingmasterByBillingNo(202)).thenReturn(List.of(line(9002, "00110", "1", "55.00")));

        assertThat(new BillingBillingManager().getBillView("202"))
                .extracting("description", "dispPrice", "dispLineTotal")
                .containsExactly(tuple("FAKE CONSULTATION", "55.00", "55.00"));
    }

    /** Bill 202 of the given type, and a fee schedule with 00110 and 00120. */
    private BillingmasterDAO registerBill(String billingType) {
        BillingDao billingDao = mock(BillingDao.class);
        BillingmasterDAO billingmasterDao = mock(BillingmasterDAO.class);
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        GstSettingsService gstSettingsService = mock(GstSettingsService.class);
        registerMock(BillingDao.class, billingDao);
        registerMock(BillingmasterDAO.class, billingmasterDao);
        registerMock(BillingServiceDao.class, billingServiceDao);
        registerMock(GstSettingsService.class, gstSettingsService);
        when(gstSettingsService.getCurrentPercent()).thenReturn(BigDecimal.ZERO);
        Billing bill = new Billing();
        bill.setBillingtype(billingType);
        when(billingDao.find(Integer.valueOf(202))).thenReturn(bill);
        BillingService consultation = service("00110", "FAKE CONSULTATION", "50.00");
        BillingService counselling = service("00120", "FAKE COUNSELLING", "17.00");
        when(billingServiceDao.findByServiceCode("00110")).thenReturn(List.of(consultation));
        when(billingServiceDao.findByServiceCode("00120")).thenReturn(List.of(counselling));
        return billingmasterDao;
    }

    private static BillingService service(String code, String description, String price) {
        BillingService service = new BillingService();
        service.setRegion("BC");
        service.setServiceCode(code);
        service.setDescription(description);
        service.setValue(price);
        service.setGstFlag(false);
        return service;
    }

    private static Billingmaster line(int number, String code, String unit, String amount) {
        Billingmaster line = new Billingmaster();
        line.setBillingmasterNo(number);
        line.setBillingNo(202);
        line.setBillingCode(code);
        line.setBillingUnit(unit);
        line.setBillAmount(amount);
        return line;
    }
}
