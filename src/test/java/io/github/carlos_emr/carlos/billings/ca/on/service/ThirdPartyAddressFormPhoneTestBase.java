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
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillToAddressController;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnThirdPartyAddressEditViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.web.ThirdPartyAddressController;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnThirdPartyAddressEditViewModel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.ui.ConcurrentModel;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

abstract class ThirdPartyAddressFormPhoneTestBase {
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/");
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final Billing3rdPartyAddressDao dao = mock(Billing3rdPartyAddressDao.class);
    private final BillingThirdPartyService service = new BillingThirdPartyService(null, dao, null, null,
            mock(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class),
            mock(org.springframework.transaction.PlatformTransactionManager.class));
    private OnThirdPartyAddressEditViewModel shown;

    protected abstract boolean bc();

    private void submit(String telephone, boolean editing) {
        request.setParameter("company_name", "FAKE Company");
        request.setParameter("attention", "FAKE Attention");
        request.setParameter("telephone", telephone);
        var editor = new OnThirdPartyAddressEditViewModelAssembler(service);
        var page = new ConcurrentModel();
        int id = Integer.parseInt(Objects.requireNonNullElse(request.getParameter("id"), "37"));
        if (bc()) {
            var controller = new BillToAddressController(service, editor,
                    org.mockito.Mockito.mock(io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BcThirdPartyAddressSearchViewModelAssembler.class));
            if (editing) controller.saveAddress(id, "FAKE Company", request, response, page);
            else controller.addAddress("FAKE Company", request, response, page);
        } else {
            var controller = new ThirdPartyAddressController(service, editor, null);
            if (editing) controller.saveAddress(id, "FAKE Company", request, response, page);
            else controller.addAddress("FAKE Company", request, response, page);
        }
        shown = (OnThirdPartyAddressEditViewModel) page.getAttribute("addrModel");
    }

    @ParameterizedTest
    @CsvSource({"6045550100,+16045550100", "(604) 555-0100,+16045550100", "1-604-555-0100 x22,+16045550100;ext=22"})
    void shouldSaveTheStoredForm_forEachUsualStyle(String typed, String stored) {
        var row = new Billing3rdPartyAddress();
        ReflectionTestUtils.setField(row, "id", 37);
        when(dao.find(37)).thenReturn(row);
        submit(typed, true);
        verify(dao).merge(row);
        assertThat(row.telephoneAsNumber().stored()).isEqualTo(stored);
    }

    @Test
    void shouldAcknowledgeSavedAddress_whenImportedIdIsNegative() {
        var row = new Billing3rdPartyAddress();
        ReflectionTestUtils.setField(row, "id", -37);
        when(dao.find(-37)).thenReturn(row);
        request.setParameter("id", "-37");
        submit("416-555-0100", true);
        verify(dao).merge(row);
        assertThat(shown.getSearchedName()).isNull();
    }

    @Test
    void shouldRefuseAndSaveNothing_whenAChangedValueIsNotANumber() {
        submit("604-555-0100 (mom)", false);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("phoneFormErrors").toString()).contains("telephone");
        assertThat(shown.getAttention()).isEqualTo("FAKE Attention");
        assertThat(shown.getTelephone()).isEqualTo("604-555-0100 (mom)");
        assertThat(shown.getSearchedName()).isEqualTo("FAKE Company");
        verify(dao, never()).persist(any());
        verify(dao, never()).merge(any());
    }

    @Test
    void shouldInsertEmptyStrings_whenNewAddressContactFieldsAreBlank() {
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
    void shouldWriteNoContactField_whenNoneWasChanged() {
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
