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

import java.io.IOException;

import org.springframework.mock.web.MockHttpServletRequest;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingCalendarPopupViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingCalendarPopupViewModel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.mock;
import static org.mockito.ArgumentMatchers.any;

/** The calendar window of billing, the age and sex report and the ticklers. */
@Tag("unit")
@Tag("billing")
class BillingCalendarControllerUnitTest {

    private final BillingCalendarController controller =
            new BillingCalendarController(new BillingCalendarPopupViewModelAssembler());
    private final ExtendedModelMap model = new ExtendedModelMap();
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @Test
    void shouldNeedOneOfThreeRights_forTheCalendar() {
        DeclaredRights.assertNeeds(controller, "show", "r", "_billing", "_report", "_tickler");
    }

    @Test
    void shouldShowTheMonth_movedByTheDelta() throws IOException {
        assertThat(controller.show("2026", "12", "1", "admission", model, response))
                .isEqualTo("billing/CA/ON/billingCalendarPopup");

        var calendar = (BillingCalendarPopupViewModel) model.getAttribute("billingCalendarPopupModel");
        assertThat(calendar.getYear()).isEqualTo(2027);
        assertThat(calendar.getMonth()).isEqualTo(1);
        assertThat(calendar.getType()).isEqualTo("admission");
    }

    @ParameterizedTest
    @CsvSource({"bad-year,4,0,Invalid year parameter", "2026,April,0,Invalid month parameter",
            "2026,4,next,Invalid delta parameter"})
    void shouldRefuseAMonth_thatCannotBeRead(String year, String month, String delta, String reason) throws IOException {
        assertThat(controller.show(year, month, delta, "", model, response)).isNull();

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getErrorMessage()).isEqualTo(reason);
        assertThat(model).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"'','','',200", "bad-year,4,0,400", "2026,April,0,400", "2026,4,next,400"})
    void shouldAnswerBadRequest_onlyWhenAMonthCannotBeRead(String year, String month, String delta, int status)
            throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        try (PageServletFixture pages = PageServletFixture.with(rights, BillingCalendarController.class, () -> controller)) {
            MockHttpServletRequest request = pages.signedIn("GET", "/billing/CA/ON/ViewBillingCalendarPopup");
            request.setParameter("year", year);
            request.setParameter("month", month);
            request.setParameter("delta", delta);

            assertThat(pages.send(request).getStatus()).isEqualTo(status);
        }
    }
}
