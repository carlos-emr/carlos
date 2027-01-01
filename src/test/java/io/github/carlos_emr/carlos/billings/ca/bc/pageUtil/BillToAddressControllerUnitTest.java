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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Properties;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnThirdPartyAddressEditViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingThirdPartyService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnThirdPartyAddressEditViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;

/**
 * The addresses of the bill-to pages of British Columbia. What the editor answers in each case is in
 * {@code ThirdPartyAddressControllerUnitTest}; both provinces use the same service and view model.
 */
@DisplayName("BC bill-to address book")
@Tag("unit")
@Tag("billing")
class BillToAddressControllerUnitTest {

    private static final String SEARCH = "/billing/CA/BC/ViewOnSearch3rdBillAddr";
    private static final String EDITOR = "/billing/CA/BC/OnAddEdit3rdAddr";
    private static final Map<String, String> FORM =
            Map.of("id", "37", "searchedName", "FAKE Company", "company_name", "FAKE Company", "city", "FAKE City");

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final BillingThirdPartyService addresses = mock(BillingThirdPartyService.class);
    private final ClinicSettings settings = new ClinicSettings().set("billregion", "BC");
    private final PageServletFixture pages = PageServletFixture.with(rights, BillToAddressController.class,
            () -> new BillToAddressController(addresses, new OnThirdPartyAddressEditViewModelAssembler(addresses),
                    mock(BcThirdPartyAddressSearchViewModelAssembler.class)));

    @BeforeEach
    void allow() {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(true);
        when(addresses.get3rdAddrNameList()).thenReturn(List.of());
        when(addresses.saveSearchedAddress(any(), any(), any(), any())).thenCallRealMethod();
    }

    @AfterEach
    void close() {
        pages.close();
        settings.close();
    }

    private MockHttpServletRequest form(String address, Map<String, String> values) {
        MockHttpServletRequest request = pages.signedIn("POST", address);
        values.forEach(request::setParameter);
        return request;
    }

    private String messageOf(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse answer = pages.send(request);

        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/BC/onAddEdit3rdAddr.jsp");
        return ((OnThirdPartyAddressEditViewModel) request.getAttribute("addrModel")).getMessage();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldShowTheSearch_whenItIsOpenedAndWhenItSearches(String method) throws Exception {
        assertThat(pages.send(pages.signedIn(method, SEARCH)).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/billing/CA/BC/onSearch3rdBillAddr.jsp");
    }

    @Test
    void shouldAskForAName_whenTheEditorIsOpened() throws Exception {
        assertThat(messageOf(form(EDITOR, Map.of())))
                .isEqualTo("Type in a name and search first to see if it is available.");
    }

    @Test
    void shouldOfferToAddTheName_whenTheSearchDoesNotFindIt() throws Exception {
        when(addresses.get3rdAddrProp("FAKE Company")).thenReturn(new Properties());

        assertThat(messageOf(form(EDITOR + "Search", FORM))).isEqualTo("It is a NEW name. You can add it.");
    }

    @ParameterizedTest
    @CsvSource({"Save,37,updated", "Add,,added"})
    void shouldStoreTheAddress_whenTheNameWasSearched(String operation, Integer id, String done) throws Exception {
        when(addresses.saveAddressForm(any(), any(), eq(id), any())).thenReturn(37);

        assertThat(messageOf(form(EDITOR + operation, FORM))).startsWith("FAKE Company is " + done + ".");
        verify(addresses).saveAddressForm(any(), any(), eq(id), any());
    }

    @ParameterizedTest
    @CsvSource({"submit,Search", "submit,Save", "action,addFAKE Company", "action,editFAKE Company"})
    void shouldAnswer400_whenTheEditorIsAskedForAnOperation(String parameter, String value) throws Exception {
        assertThat(pages.send(form(EDITOR, Map.of(parameter, value))).getStatus()).isEqualTo(400);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Search", "Save", "Add"})
    void shouldAnswer405_forGet(String operation) throws Exception {
        assertThat(pages.send(pages.signedIn("GET", EDITOR + operation)).getStatus()).isEqualTo(405);
    }

    @ParameterizedTest
    @ValueSource(strings = {SEARCH, EDITOR, EDITOR + "Search", EDITOR + "Save", EDITOR + "Add"})
    void shouldAnswer403_withoutTheRight(String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(false);

        assertThat(pages.send(form(address, FORM)).getStatus()).isEqualTo(403);
        verify(addresses, never()).saveAddressForm(any(), any(), any(), any());
    }
}
