/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.on.service.FluBillingPersistenceService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("billing")
@DisplayName("The bill for a flu shot")
class FluBillingAddControllerUnitTest {

    private static final String ADDRESS = "/billing/CA/ON/specialtyBilling/fluBilling/DbAddFluBilling";

    private final FluBillingPersistenceService bills = mock(FluBillingPersistenceService.class);
    private final FluBillingAddController controller = new FluBillingAddController(bills);

    private PageServletFixture servlet() {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        return PageServletFixture.with(rights, FluBillingAddController.class, () -> controller);
    }

    @Test
    void shouldNeedTheRightToChangeBillingSettings_forTheBill() {
        DeclaredRights.assertNeeds(controller, "save", "w", "_admin.billing");
    }

    @ParameterizedTest
    @CsvSource({"true", "false"})
    void shouldSayWhetherTheBillWasSaved_byItsProviderWhoIsSignedIn(boolean saved) throws Exception {
        when(bills.save(any(), eq("999998"))).thenReturn(saved);
        try (PageServletFixture pages = servlet()) {
            MockHttpServletRequest request = pages.signedIn("POST", ADDRESS);
            request.setParameter("functionid", "101");
            request.setParameter("doccreator", "spoofed");

            var response = pages.send(request);

            assertThat(response.getForwardedUrl())
                    .isEqualTo("/WEB-INF/jsp/billing/CA/ON/specialtyBilling/fluBilling/dbAddFluBilling.jsp");
            assertThat(request.getAttribute("billSaved")).isEqualTo(saved);
        }
        ArgumentCaptor<FluBillForm> form = ArgumentCaptor.forClass(FluBillForm.class);
        verify(bills).save(form.capture(), eq("999998"));
        assertThat(form.getValue().functionid()).isEqualTo(101);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldSaveNothing_whenTheRequestIsNoPost(String method) throws Exception {
        try (PageServletFixture pages = servlet()) {
            var response = pages.send(pages.signedIn(method, ADDRESS));

            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        verifyNoInteractions(bills);
    }

    @Test
    void shouldNameNoValue_whenTheFormIsLogged() {
        FluBillForm form = new FluBillForm(101, "FAKE,Patient", "9876543225", "2026-01-01", "F", "ON", "FAKE", "1",
                "123456##999998", "1", 1, "1", 0, "2026-10-05", "09:00", "2026-10-05", "G590A", "896", "O", "00");

        assertThat(form).hasToString("FluBillForm");
    }
}
