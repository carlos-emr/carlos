/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.carlos.commn.dao.Billing3rdPartyAddressDao;
import io.github.carlos_emr.carlos.billing.CA.ON.model.Billing3rdPartyAddress;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.OnAddEdit3rdAddrController;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnThirdPartyAddressEditViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.web.ThirdPartyAddressController;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnThirdPartyAddressEditViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.ui.ConcurrentModel;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

abstract class ThirdPartyAddressFormPhoneTestBase {
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/");
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final Billing3rdPartyAddressDao dao = mock(Billing3rdPartyAddressDao.class);
    private final BillingThirdPartyService service = new BillingThirdPartyService(null, dao, null, null);
    protected abstract boolean bc();

    private void submit(String telephone, boolean editing) throws Exception {
        request.setParameter("submit", "Save"); request.setParameter("company_name", "FAKE Company");
        request.setParameter("attention", "FAKE Attention");
        request.setParameter("telephone", telephone);
        request.setParameter("action", (editing ? "edit" : "add") + "FAKE Company");
        if (editing && request.getParameter("id") == null) request.setParameter("id", "37");
        var security = mock(SecurityInfoManager.class);
        var actor = mock(LoggedInInfo.class);
        when(security.hasPrivilege(eq(actor), eq("_billing"), eq("w"), (String) isNull())).thenReturn(true);
        try (var sessions = mockStatic(LoggedInInfo.class);
             var spring = mockStatic(SpringUtils.class)) {
            sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(actor);
            spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
            spring.when(() -> SpringUtils.getBean(BillingThirdPartyService.class)).thenReturn(service);
            if (bc()) newController(OnAddEdit3rdAddrController.class).execute(request, response);
            else submitInOntario(editing);
        }
    }

    private void submitInOntario(boolean editing) {
        var controller = new ThirdPartyAddressController(service, new OnThirdPartyAddressEditViewModelAssembler(service), null);
        var page = new ConcurrentModel();
        if (editing) controller.saveAddress(Integer.valueOf(request.getParameter("id")), "FAKE Company", request, response, page);
        else controller.addAddress("FAKE Company", request, response, page);
        request.setAttribute("addrModel", page.getAttribute("addrModel"));
    }

    @ParameterizedTest
    @CsvSource({"6045550100,+16045550100", "(604) 555-0100,+16045550100", "1-604-555-0100 x22,+16045550100;ext=22"})
    void shouldSaveTheStoredForm_forEachUsualStyle(String typed, String stored) throws Exception {
        var row = new Billing3rdPartyAddress();
        ReflectionTestUtils.setField(row, "id", 37);
        when(dao.find(37)).thenReturn(row);
        submit(typed, true);
        verify(dao).merge(row);
        assertThat(row.telephoneAsNumber().stored()).isEqualTo(stored);
    }

    @Test
    void shouldAcknowledgeSavedAddress_whenImportedIdIsNegative() throws Exception {
        var row = new Billing3rdPartyAddress();
        ReflectionTestUtils.setField(row, "id", -37);
        when(dao.find(-37)).thenReturn(row);
        request.setParameter("id", "-37");
        submit("416-555-0100", true);
        verify(dao).merge(row);
        var model = (OnThirdPartyAddressEditViewModel) request.getAttribute("addrModel");
        assertThat(model.getAction()).isEqualTo("search");
    }

    @Test
    void shouldRefuseAndSaveNothing_whenAChangedValueIsNotANumber() throws Exception {
        submit("604-555-0100 (mom)", false);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("phoneFormErrors").toString()).contains("telephone");
        var model = (OnThirdPartyAddressEditViewModel) request.getAttribute("addrModel");
        assertThat(model.getAttention()).isEqualTo("FAKE Attention");
        assertThat(model.getTelephone()).isEqualTo("604-555-0100 (mom)");
        assertThat(model.getAction()).isEqualTo("addFAKE Company");
        verify(dao, never()).persist(any());
        verify(dao, never()).merge(any());
    }

    @Test
    void shouldInsertEmptyStrings_whenNewAddressContactFieldsAreBlank() throws Exception {
        doAnswer(write -> {
            var row = write.getArgument(0, Billing3rdPartyAddress.class);
            ReflectionTestUtils.setField(row, "id", 38);
            assertThat(row.getTelephone()).isEmpty();
            assertThat(row.getFax()).isEmpty();
            return null;
        }).when(dao).persist(any());
        request.setParameter("fax", "");
        submit("", false);
        verify(dao).persist(any());
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void shouldWriteNoContactField_whenNoneWasChanged() throws Exception {
        var row = spy(new Billing3rdPartyAddress());
        ReflectionTestUtils.setField(row, "id", 37);
        ReflectionTestUtils.setField(row, "telephone", "legacy");
        when(dao.find(37)).thenReturn(row);
        request.setParameter("fax", "");
        submit("legacy", true);
        verify(dao).merge(row);
        verify(row, never()).setTelephone(any());
        verify(row, never()).setFax(any());
        assertThat(row.getFax()).isNull();
    }
}
