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

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnThirdPartyAddressEditViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnThirdPartyBillingAddressSearchViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingThirdPartyService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnThirdPartyAddressEditViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The bill-to address book of Ontario: opening the editor, searching, changing and adding have an address each.
 *
 * @since 2026-04-29
 */
@DisplayName("ThirdPartyAddressController")
@Tag("unit")
@Tag("billing")
class ThirdPartyAddressControllerUnitTest {

    private static final String EDITOR = "/billing/CA/ON/OnAddEdit3rdAddr";
    private static final String COMPANY = "FAKE Company";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final BillingThirdPartyService addresses = mock(BillingThirdPartyService.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, ThirdPartyAddressController.class,
            () -> new ThirdPartyAddressController(addresses, new OnThirdPartyAddressEditViewModelAssembler(addresses),
                    mock(OnThirdPartyBillingAddressSearchViewModelAssembler.class)));

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(true);
        when(addresses.get3rdAddrNameList()).thenReturn(List.of());
        when(addresses.saveSearchedAddress(any(), any(), any(), any())).thenCallRealMethod();
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    @Test
    void shouldAskForASearch_whenEditorIsOpened() throws Exception {
        OnThirdPartyAddressEditViewModel editor = shown(form(""));

        assertThat(editor.getMessage()).isEqualTo("Type in a name and search first to see if it is available.");
        assertThat(editor.getSearchedName()).isNull();
        verifyNothingSaved();
    }

    @Test
    void shouldOfferTheAddress_whenSearchFindsTheName() throws Exception {
        Properties stored = new Properties();
        stored.setProperty("id", "37");
        stored.setProperty("company_name", COMPANY);
        stored.setProperty("city", "FAKE City");
        when(addresses.get3rdAddrProp(COMPANY)).thenReturn(stored);

        OnThirdPartyAddressEditViewModel editor = shown(form("Search", "company_name", COMPANY));

        assertThat(editor.getMessage()).isEqualTo("You can edit the name.");
        assertThat(editor.getSearchedName()).isEqualTo(COMPANY);
        assertThat(editor.getId()).isEqualTo("37");
        assertThat(editor.getCity()).isEqualTo("FAKE City");
    }

    @ParameterizedTest
    @ValueSource(strings = {COMPANY, ""})
    void shouldOfferANewAddress_whenSearchDoesNotFindTheName(String name) throws Exception {
        when(addresses.get3rdAddrProp(name)).thenReturn(new Properties());

        OnThirdPartyAddressEditViewModel editor = shown(form("Search", "company_name", name));

        assertThat(editor.getMessage()).isEqualTo("It is a NEW name. You can add it.");
        assertThat(editor.getSearchedName()).isEqualTo(name);
        assertThat(editor.getId()).isEmpty();
        assertThat(editor.getCompanyName()).isEqualTo(name);
    }

    @Test
    void shouldAskForAName_whenSearchHasNone() throws Exception {
        OnThirdPartyAddressEditViewModel editor = shown(form("Search"));

        assertThat(editor.getMessage()).isEqualTo("Please type in a right name.");
        assertThat(editor.getSearchedName()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"Save,37,updated", "Add,,added"})
    void shouldSaveTheForm_whenNameIsTheSearchedOne(String operation, Integer id, String done) throws Exception {
        when(addresses.saveAddressForm(any(), any(), eq(id), any())).thenReturn(37);

        OnThirdPartyAddressEditViewModel editor = shown(form(operation, "id", "37", "searchedName", COMPANY,
                "company_name", COMPANY, "city", "FAKE City"));

        verify(addresses).saveAddressForm(any(), any(), eq(id), argThat(values -> COMPANY.equals(values.getProperty("company_name"))
                && "FAKE City".equals(values.getProperty("city")) && values.getProperty("fax").isEmpty()));
        assertThat(editor.getMessage()).isEqualTo(COMPANY + " is " + done
                + ". Type in a name and search first to see if it is available.");
        assertThat(editor.getSearchedName()).as("the next save needs a search").isNull();
        assertThat(editor.getCompanyName()).isEqualTo(COMPANY);
        assertThat(editor.getCity()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"Save,37,updated", "Add,'',added"})
    void shouldKeepTheForm_whenAddressCannotBeSaved(String operation, String id, String done) throws Exception {
        when(addresses.saveAddressForm(any(), any(), any(), any())).thenReturn(null);

        OnThirdPartyAddressEditViewModel editor = shown(form(operation, "id", id, "searchedName", COMPANY,
                "company_name", COMPANY, "city", "FAKE City"));

        assertThat(editor.getMessage()).isEqualTo(COMPANY + " is NOT " + done + ". Action failed! Try edit it again.");
        assertThat(editor.getSearchedName()).isEqualTo(COMPANY);
        assertThat(editor.getId()).isEqualTo(id);
        assertThat(editor.getCity()).isEqualTo("FAKE City");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Save", "Add"})
    void shouldSaveNothing_whenNameWasChangedAfterTheSearch(String operation) throws Exception {
        OnThirdPartyAddressEditViewModel editor = shown(form(operation, "id", "37", "searchedName", "FAKE Other",
                "company_name", COMPANY));

        assertThat(editor.getMessage()).isEqualTo("You can NOT save the name - " + COMPANY + ". Please search the name first.");
        assertThat(editor.getCompanyName()).isEqualTo(COMPANY);
        assertThat(editor.getSearchedName()).isNull();
        verifyNothingSaved();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Save", "Add"})
    void shouldSaveNothing_withoutASearch(String operation) throws Exception {
        OnThirdPartyAddressEditViewModel editor = shown(form(operation, "id", "37", "company_name", COMPANY));

        assertThat(editor.getMessage()).isEqualTo("You can NOT save the name. Please search the name first.");
        verifyNothingSaved();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "x"})
    void shouldAnswer400_whenAddressToChangeIsNotNamed(String id) throws Exception {
        MockHttpServletRequest request = form("Save", "searchedName", COMPANY, "company_name", COMPANY);
        if (id != null) {
            request.setParameter("id", id);
        }

        assertThat(pages.send(request).getStatus()).isEqualTo(400);
        verifyNothingSaved();
    }

    @ParameterizedTest
    @CsvSource({"submit,Search", "submit,Save", "action,addFAKE Company", "action,editFAKE Company"})
    void shouldAnswer400_whenOldAddressIsAskedForAnOperation(String parameter, String value) throws Exception {
        assertThat(pages.send(form("", parameter, value, "company_name", COMPANY)).getStatus()).isEqualTo(400);
        verifyNothingSaved();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Search", "Save", "Add"})
    void shouldAnswer405_forGet(String operation) throws Exception {
        MockHttpServletResponse response = pages.send(pages.signedIn("GET", EDITOR + operation));

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Search", "Save", "Add"})
    void shouldAnswer403_withoutTheRight(String operation) throws Exception {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(false);

        assertThat(pages.send(form(operation, "id", "37", "searchedName", COMPANY, "company_name", COMPANY)).getStatus())
                .isEqualTo(403);
        verifyNothingSaved();
    }

    @ParameterizedTest
    @CsvSource({"true,200", "false,403"})
    void shouldShowTheAddresses_toWhoMayReadBills(boolean right, int status) throws Exception {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(false);
        when(rights.hasPrivilege(any(), eq("_billing"), eq("r"), isNull())).thenReturn(right);

        assertThat(pages.send(pages.signedIn("GET", "/billing/CA/ON/ViewOnSearch3rdBillAddr")).getStatus()).isEqualTo(status);
    }

    private MockHttpServletRequest form(String operation, String... fields) {
        MockHttpServletRequest request = pages.signedIn("POST", EDITOR + operation);
        for (int i = 0; i < fields.length; i += 2) {
            request.setParameter(fields[i], fields[i + 1]);
        }
        return request;
    }

    private OnThirdPartyAddressEditViewModel shown(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/ON/onAddEdit3rdAddr.jsp");
        return (OnThirdPartyAddressEditViewModel) request.getAttribute("addrModel");
    }

    private void verifyNothingSaved() {
        verify(addresses, never()).saveAddressForm(any(), any(), any(), any());
    }
}
