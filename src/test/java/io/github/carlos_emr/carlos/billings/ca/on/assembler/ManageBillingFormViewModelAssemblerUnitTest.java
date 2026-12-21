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
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.billings.ca.on.dto.PremiumRow;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.ManageBillingFormViewModel.PremiumDeleteRow;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServicePremiumDao;
import io.github.carlos_emr.carlos.commn.dao.CtlDiagCodeDao;
import io.github.carlos_emr.carlos.commn.model.CtlBillingServicePremium;

/**
 * Premium tab of Manage Billing Form (#7154 D7): every active premium code is listed once,
 * three to a row, including codes that have no fee row.
 *
 * @since 2026-12-10
 */
@Tag("unit")
@Tag("billing")
class ManageBillingFormViewModelAssemblerUnitTest {

    private CtlBillingServicePremiumDao premiumDao;
    private ManageBillingFormViewModelAssembler assembler;

    @BeforeEach
    void setUp() {
        premiumDao = mock(CtlBillingServicePremiumDao.class);
        assembler = new ManageBillingFormViewModelAssembler(
                mock(CtlBillingServiceDao.class), mock(CtlDiagCodeDao.class), premiumDao);
    }

    private static CtlBillingServicePremium premium(String code) {
        CtlBillingServicePremium p = new CtlBillingServicePremium();
        p.setServiceCode(code);
        return p;
    }

    @Test
    void shouldListEveryActivePremiumCodeOnce_whenCodesHaveSeveralFeeRows() {
        when(premiumDao.findByStatus("A")).thenReturn(List.of(
                premium("D001D"), premium("A001A"), premium("B001B"), premium("A001A"), premium("C001C")));
        when(premiumDao.search_ctlpremium("A")).thenReturn(List.of(
                new PremiumRow("A001A", "New"), new PremiumRow("A001A", "Old"),
                new PremiumRow("B001B", "B desc"), new PremiumRow("C001C", "C desc"),
                new PremiumRow("D001D", "D desc")));

        assertThat(assembler.buildPremiumDeleteRows()).containsExactly(
                new PremiumDeleteRow("A001A", "New", "B001B", "B desc", "C001C", "C desc"),
                new PremiumDeleteRow("D001D", "D desc", "", "", "", ""));
    }

    @Test
    void shouldShowAllCodes_whenFewerThanFourActive() {
        when(premiumDao.findByStatus("A")).thenReturn(List.of(premium("A001A"), premium("B001B")));
        when(premiumDao.search_ctlpremium("A")).thenReturn(List.of(
                new PremiumRow("A001A", "A desc"), new PremiumRow("B001B", "B desc")));

        assertThat(assembler.buildPremiumDeleteRows()).containsExactly(
                new PremiumDeleteRow("A001A", "A desc", "B001B", "B desc", "", ""));
    }

    @Test
    void shouldListPremiumCode_whenItHasNoFeeRow() {
        when(premiumDao.findByStatus("A")).thenReturn(List.of(premium("E001E")));
        when(premiumDao.search_ctlpremium("A")).thenReturn(List.of());

        assertThat(assembler.buildPremiumDeleteRows()).containsExactly(
                new PremiumDeleteRow("E001E", "", "", "", "", ""));
    }

    @Test
    void shouldSkipPremiumWithNullServiceCode_whenListingActiveCodes() {
        when(premiumDao.findByStatus("A")).thenReturn(List.of(premium(null), premium("A001A")));
        when(premiumDao.search_ctlpremium("A")).thenReturn(List.of(new PremiumRow("A001A", "A desc")));

        assertThat(assembler.buildPremiumDeleteRows()).containsExactly(
                new PremiumDeleteRow("A001A", "A desc", "", "", "", ""));
    }

    @Test
    void shouldReturnNoRows_whenNoActivePremiumCodes() {
        when(premiumDao.findByStatus("A")).thenReturn(List.of());
        when(premiumDao.search_ctlpremium("A")).thenReturn(List.of());

        assertThat(assembler.buildPremiumDeleteRows()).isEmpty();
    }

    @Test
    void shouldSkipEmptyPremiumCells_forPageContract() throws Exception {
        String jspf = Files.readString(
                Path.of("src/main/webapp/WEB-INF/jsp/billing/CA/ON/manageBillingform_premium.jspf"),
                StandardCharsets.UTF_8);

        assertThat(jspf).contains("<c:if test=\"${not empty row.code2}\">");
        assertThat(jspf).contains("<c:if test=\"${not empty row.code3}\">");
    }
}
