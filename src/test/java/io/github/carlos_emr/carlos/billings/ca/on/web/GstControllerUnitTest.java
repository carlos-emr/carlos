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

import java.math.BigDecimal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.GstReportViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.GstControlViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.GstReportViewModel;
import io.github.carlos_emr.carlos.billings.ca.service.GstSettingsService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("billing")
@DisplayName("The goods and services tax")
class GstControllerUnitTest {

    private final GstReportViewModelAssembler report = mock(GstReportViewModelAssembler.class);
    private final GstSettingsService settings = mock(GstSettingsService.class);
    private final GstController controller = new GstController(report, settings);
    private final PageMessages messages = PageRequests.messages();
    private final Model model = new ExtendedModelMap();

    @BeforeEach
    void setUp() {
        when(settings.getCurrentPercent()).thenReturn(new BigDecimal("13.00"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"showReport", "showRate", "changeRate"})
    void shouldNeedTheRightToAdministerBilling_forEveryPage(String handler) {
        DeclaredRights.assertNeeds(controller, handler, "w", "_admin.billing");
    }

    @Test
    void shouldShowTheReport_withItsModel() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        LoggedInInfo user = new LoggedInInfo();
        GstReportViewModel shown = mock(GstReportViewModel.class);
        when(report.assemble(request, user)).thenReturn(shown);

        assertThat(controller.showReport(request, user, model)).isEqualTo("admin/gstreport");

        assertThat(model.getAttribute("gstReportModel")).isSameAs(shown);
    }

    @Test
    void shouldShowTheStoredRate_whenThePageIsOpened() {
        assertThat(controller.showRate(model)).isEqualTo("admin/gstControl");

        assertThat(model.getAttribute("gstControlModel")).isEqualTo(new GstControlViewModel("13.00"));
    }

    @ParameterizedTest
    @CsvSource({"0,0", "13,13", "100,100", "' 13 ',13"})
    void shouldSaveTheRate_whenItIsAWholeNumberUpToHundred(String typed, String saved) throws Exception {
        assertThat(change(typed)).isEqualTo("admin/gstControl");

        verify(settings).setCurrentPercent(new BigDecimal(saved));
        assertThat(messages.hasErrors()).isFalse();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"101", "-1", "5.5", "100.5", " 13.5", "1000", "1e2", "\u0663", "not-a-number"})
    void shouldSaveNothingAndSaySo_whenTheRateIsAnythingElse(String typed) throws Exception {
        change(typed);

        verify(settings, never()).setCurrentPercent(any());
        assertThat(messages.fieldErrors().get("gstPercent"))
                .containsExactly("Enter the GST percent as a whole number, for example 5 or 13. Nothing was saved.");
        assertThat(model.getAttribute("gstControlModel")).isEqualTo(new GstControlViewModel("13.00"));
    }

    /** As the page servlet does it: the rules of the form are checked before the handler runs. */
    private String change(String typed) throws Exception {
        return PageRequests.call(controller, "changeRate", new MockHttpServletRequest(), new MockHttpServletResponse(),
                new GstRateForm(typed), messages, model);
    }
}
