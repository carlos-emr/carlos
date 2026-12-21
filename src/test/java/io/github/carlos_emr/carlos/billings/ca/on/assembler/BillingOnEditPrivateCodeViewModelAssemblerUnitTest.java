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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingCodeAttribute;
import io.github.carlos_emr.carlos.billings.ca.on.service.ServiceCodeLoader;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnEditPrivateCodeViewModel;

/**
 * The private code edit page shows a searched code's stored GST flag as "1" or "0" and its stored service date (D1).
 *
 * @since 2026-12-10
 */
@Tag("unit")
@Tag("billing")
class BillingOnEditPrivateCodeViewModelAssemblerUnitTest {

    private static final Path JSP = Path.of("src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingONEditPrivateCode.jsp");

    @ParameterizedTest
    @CsvSource({"true,1", "false,0", "null,0"})
    void shouldRenderGstFlagAsOneOrZero_whenStoredFlagLoaded(String storedText, String expected) {
        String stored = "null".equals(storedText) ? null : storedText;
        ServiceCodeLoader loader = mock(ServiceCodeLoader.class);
        when(loader.getPrivateBillingCodeDesc()).thenReturn(List.of());
        when(loader.getBillingCodeAttr("_X1")).thenReturn(List.of(
                new BillingCodeAttribute("_X1", "Desc", "10.00", "0.00", "2026-01-15", stored)));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("submit", "Search");
        request.setParameter("service_code", "X1");

        BillingOnEditPrivateCodeViewModel model =
                new BillingOnEditPrivateCodeViewModelAssembler(loader).assemble(request, null);

        assertThat(model.getFormFields()).containsEntry("gstFlag", expected)
                .containsEntry("billingservice_date", "2026-01-15");
    }

    @Test
    void shouldRenderStoredGstFlagAndDate_forPageContract() throws IOException {
        String jsp = Files.readString(JSP, StandardCharsets.UTF_8);

        assertThat(jsp).contains("value=\"<carlos:encode value='${privateCodeModel.formFields[\\\"billingservice_date\\\"]}'")
                .contains("<c:if test=\"${gstChecked}\">checked</c:if>")
                .doesNotContain("value=\"\" id=\"gstFlag\"");
    }
}
