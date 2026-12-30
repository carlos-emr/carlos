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
package io.github.carlos_emr.carlos.admin.web;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.ProviderNumberValidator;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class ProviderAddARecordControllerUnitTest extends ProviderRecordPhoneFormTestSupport {
    @Override PageSupport action() { return newController(ProviderAddARecordController.class); }
    @Override boolean creating() { return true; }

    private String submitWithAutomaticNumbering() throws Exception {
        var automatic = spy(CarlosProperties.getInstance());
        doReturn(true).when(automatic).isProviderNoAuto();
        request.setParameter("provider_no", "-new-");
        try (var settings = mockStatic(CarlosProperties.class, CALLS_REAL_METHODS)) {
            settings.when(CarlosProperties::getInstance).thenReturn(automatic);
            return submit();
        }
    }

    @Test
    void shouldRefuseTheAdd_whenAllGeneratedNumbersAreOccupied() throws Exception {
        var numbers = createAndRegisterMock(ProviderNumberValidator.class);
        when(numbers.isValid(anyString())).thenReturn(true);
        when(providers.providerExists(anyString())).thenReturn(true);

        assertThat(submitWithAutomaticNumbering()).isEqualTo("phoneError");

        assertThat(response.getStatus()).isEqualTo(400);
        verify(providers, times(20)).providerExists(anyString());
        assertSaveRefused();
    }

    @Test
    void shouldRetryGeneratedNumbers_whenReservedOrAlreadyInUse() throws Exception {
        var numbers = createAndRegisterMock(ProviderNumberValidator.class);
        when(numbers.isValid(anyString())).thenReturn(false, true);
        when(providers.providerExists(anyString())).thenReturn(true, false);

        assertThat(submitWithAutomaticNumbering()).isEqualTo(PageSupport.SUCCESS);

        var candidates = ArgumentCaptor.forClass(String.class);
        verify(numbers, times(3)).isValid(candidates.capture());
        assertThat(candidates.getAllValues()).allMatch(number -> number.matches("[1-9][0-9]{5}"));
        var saved = ArgumentCaptor.forClass(Provider.class);
        verify(providers).saveProvider(saved.capture());
        assertThat(saved.getValue().getProviderNo()).isEqualTo(candidates.getValue());
    }

    @Test
    void shouldWriteNoContactField_whenNoneWasChanged() throws Exception {
        request.setParameter("phone", "");
        request.setParameter("xml_p_fax", "");
        assertThat(submit()).isEqualTo(PageSupport.SUCCESS);
        var saved = ArgumentCaptor.forClass(Provider.class);
        verify(providers).saveProvider(saved.capture());
        assertThat(saved.getValue().getPhone()).isNull();
        assertThat(saved.getValue().getComments()).isNull();
        verifyNoInteractions(originals, history);
    }
}
