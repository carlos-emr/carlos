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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.util.List;
import java.util.Locale;
import java.util.Properties;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.GenerateRaDescriptionViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.GenerateRaSummaryViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnRaSummaryViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnRaSummaryTotalsService;
import io.github.carlos_emr.carlos.billings.ca.on.service.RaHeaderTotalsPersister;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.GenerateRaDescriptionViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.GenerateRaSummaryViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnRaSummaryViewModel;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("billing")
@DisplayName("The summaries of a remittance advice")
class RemittanceAdviceSummaryControllerUnitTest {

    private final GenerateRaDescriptionViewModelAssembler messages = mock(GenerateRaDescriptionViewModelAssembler.class);
    private final GenerateRaSummaryViewModelAssembler summaries = mock(GenerateRaSummaryViewModelAssembler.class);
    private final OnRaSummaryViewModelAssembler providerSummaries = mock(OnRaSummaryViewModelAssembler.class);
    private final RaHeaderTotalsPersister totals = mock(RaHeaderTotalsPersister.class);
    private final OnRaSummaryTotalsService providerTotals = mock(OnRaSummaryTotalsService.class);
    private final RemittanceAdviceSummaryController controller = new RemittanceAdviceSummaryController(messages, summaries,
            providerSummaries, totals, providerTotals);
    private final HttpServletRequest request = new MockHttpServletRequest();
    private final LoggedInInfo user = new LoggedInInfo();
    private final Model model = new ExtendedModelMap();

    @ParameterizedTest
    @ValueSource(strings = {"showMessages", "showSummaryOfProvider", "showSummary", "showSummaryInDetail"})
    void shouldNeedTheRightToWriteBills_forEveryPage(String handler) {
        DeclaredRights.assertNeeds(controller, handler, "w", "_billing");
    }

    @Test
    void shouldReadTheFileFirst_forTheMessages() {
        GenerateRaDescriptionViewModel shown = mock(GenerateRaDescriptionViewModel.class);
        when(messages.assemble(request, user)).thenReturn(shown);

        assertThat(controller.showMessages("17", request, user, Locale.CANADA_FRENCH, model))
                .isEqualTo("billing/CA/ON/genRADesc");

        InOrder order = inOrder(totals, messages);
        order.verify(totals).refreshDescriptionHeaderAndPremiums(user, 17, Locale.CANADA_FRENCH);
        order.verify(messages).assemble(request, user);
        assertThat(model.getAttribute("raDescModel")).isSameAs(shown);
    }

    @Test
    void shouldSaveTheTotals_thatASummaryShows() {
        GenerateRaSummaryViewModel shown = mock(GenerateRaSummaryViewModel.class);
        when(summaries.assemble(request, user)).thenReturn(shown);

        assertThat(controller.showSummary(request, user, model)).isEqualTo("billing/CA/ON/genRASummary");
        assertThat(controller.showSummaryInDetail(request, user, model)).isEqualTo("billing/CA/ON/genRASummaryDetail");

        verify(totals, times(2)).mergeSummaryTotals(shown);
        assertThat(model.getAttribute("raSummaryModel")).isSameAs(shown);
    }

    @Nested
    @DisplayName("The summary of one provider")
    class SummaryOfProvider {

        /** The rows of the bills found, and always one more with their sums. */
        private final OnRaSummaryViewModel summary = OnRaSummaryViewModel.builder().raNo("17")
                .selectedProviderOhip("123456").summaryRows(List.of(new Properties(), new Properties())).build();

        @Test
        void shouldSaveItsTotals_whenAProviderIsNamed() {
            when(providerSummaries.assemble("17", "123456")).thenReturn(summary);

            assertThat(controller.showSummaryOfProvider("17", "123456", model)).isEqualTo("billing/CA/ON/onGenRASummary");

            verify(providerTotals).mergeTotals(summary);
            assertThat(model.getAttribute("model")).isSameAs(summary);
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", "  ", "all"})
        void shouldKeepTheStoredTotals_whenNoProviderIsNamed(String provider) {
            when(providerSummaries.assemble("17", provider)).thenReturn(summary);

            controller.showSummaryOfProvider("17", provider, model);

            verifyNoInteractions(providerTotals);
            assertThat(model.getAttribute("model")).isSameAs(summary);
        }

        @Test
        void shouldKeepTheStoredTotals_whenTheProviderHasNoBillInTheAdvice() {
            OnRaSummaryViewModel empty = OnRaSummaryViewModel.builder().raNo("17")
                    .summaryRows(List.of(new Properties())).build();
            when(providerSummaries.assemble("17", "123456")).thenReturn(empty);

            controller.showSummaryOfProvider("17", "123456", model);

            verifyNoInteractions(providerTotals);
            assertThat(model.getAttribute("model")).isSameAs(empty);
        }
    }
}
