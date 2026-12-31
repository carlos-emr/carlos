/*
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

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.admin.service.ProviderNumberRefusal;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.model.ProviderBillCenter;
import io.github.carlos_emr.carlos.commn.model.ProviderSite;
import io.github.carlos_emr.carlos.commn.model.ProviderSitePK;
import io.github.carlos_emr.carlos.log.LogAction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("admin")
@DisplayName("Add a provider record")
class ProviderRecordAddUnitTest extends ProviderRecordControllerTestSupport {

    @Override
    boolean adding() {
        return true;
    }

    private String submitWithAutomaticNumbering() throws Exception {
        CarlosProperties automatic = spy(CarlosProperties.getInstance());
        doReturn(true).when(automatic).isProviderNoAuto();
        request.setParameter("provider_no", "-new-");
        try (MockedStatic<CarlosProperties> settings = mockStatic(CarlosProperties.class, CALLS_REAL_METHODS)) {
            settings.when(CarlosProperties::getInstance).thenReturn(automatic);
            return submit();
        }
    }

    @Test
    void shouldRefuseTheAdd_whenAllGeneratedNumbersAreOccupied() throws Exception {
        when(numbers.isValid(anyString())).thenReturn(true);
        when(providers.providerExists(anyString())).thenReturn(true);

        assertThat(submitWithAutomaticNumbering()).isEqualTo(REFUSED);

        assertThat(response.getStatus()).isEqualTo(400);
        verify(providers, times(20)).providerExists(anyString());
        assertNothingStored();
    }

    @Test
    void shouldRetryGeneratedNumbers_whenReservedOrAlreadyInUse() throws Exception {
        when(numbers.isValid(anyString())).thenReturn(false, true);
        when(providers.providerExists(anyString())).thenReturn(true, false);

        assertStored(submitWithAutomaticNumbering());

        ArgumentCaptor<String> candidates = ArgumentCaptor.forClass(String.class);
        verify(numbers, times(3)).isValid(candidates.capture());
        assertThat(candidates.getAllValues()).allMatch(number -> number.matches("[1-9][0-9]{5}"));
        assertThat(stored().getProviderNo()).isEqualTo(candidates.getValue());
    }

    /** A row under the placeholder of the form belongs to nobody, and the next new provider could not get one. */
    @Test
    void shouldFileTheBillingCentreUnderTheStoredNumber_whereCarlosChoosesIt() throws Exception {
        when(numbers.isValid(anyString())).thenReturn(true);
        request.setParameter("billcenter", "FC");

        assertStored(submitWithAutomaticNumbering());

        ArgumentCaptor<ProviderBillCenter> centre = ArgumentCaptor.forClass(ProviderBillCenter.class);
        verify(billCentres).persist(centre.capture());
        assertThat(centre.getValue().getBillCenterCode()).isEqualTo("FC");
        assertThat(centre.getValue().getProviderNo()).isEqualTo(stored().getProviderNo()).isNotEqualTo("-new-");
    }

    @Test
    void shouldWriteNoContactField_whenNoneWasChanged() throws Exception {
        request.setParameter("phone", "");
        request.setParameter("xml_p_fax", "");

        assertStored(submit());

        assertThat(stored().getPhone()).isNull();
        assertThat(stored().getComments()).isNull();
        verifyNoInteractions(originals, history);
    }

    @Test
    void shouldStoreNothing_whenTheNumberIsInUse() throws Exception {
        when(providers.providerExists("107")).thenReturn(true);
        request.setParameter("billcenter", "FC");

        assertThat(submit()).isEqualTo("admin/provideraddarecord");

        assertThat(request.getAttribute("page")).isInstanceOfSatisfying(ProviderNumberRefusal.class, refusal ->
                assertThat(refusal.detail()).isEqualTo("admin.provideraddrecord.msgAlreadyExists"));
        verify(providers, never()).saveProvider(any());
        verifyNoInteractions(billCentres, providerSites);
        logActionMock.verifyNoInteractions();
    }

    /** Everything that belongs to the record is stored, or nothing of it. */
    @Test
    void shouldRollBackTheProvider_whenTheBillingCentreCannotBeStored() {
        request.setParameter("billcenter", "FC");
        doThrow(new IllegalStateException("FAKE failure")).when(billCentres).persist(any());

        assertThatThrownBy(this::submit).isInstanceOf(IllegalStateException.class).hasMessage("FAKE failure");

        assertThat(transactions.rollbacks).isEqualTo(1);
        assertThat(transactions.commits).isZero();
        logActionMock.verifyNoInteractions();
    }

    /** A provider who had this number before may have left sites behind. */
    @Test
    void shouldGiveOnlyTheTickedSites_whereTheNumberHadOthers() throws Exception {
        ProviderSite left = new ProviderSite();
        left.setId(new ProviderSitePK("107", 1));
        when(providerSites.findByProviderNo("107")).thenReturn(List.of(left));
        request.setParameter("sites", "", "2");

        try (MockedStatic<IsPropertiesOn> settings = mockStatic(IsPropertiesOn.class, CALLS_REAL_METHODS)) {
            settings.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);
            assertStored(submit());
        }

        verify(providerSites).remove(new ProviderSitePK("107", 1));
        ArgumentCaptor<ProviderSite> added = ArgumentCaptor.forClass(ProviderSite.class);
        verify(providerSites).persist(added.capture());
        assertThat(added.getValue().getId()).isEqualTo(new ProviderSitePK("107", 2));
    }

    @Test
    void shouldAuditTheStoredNumber_afterTheSave() throws Exception {
        request.setRemoteAddr("192.0.2.10");

        assertStored(submit());

        logActionMock.verify(() -> LogAction.addLog("999998", "add", "adminAddUser", "107", "192.0.2.10"));
        verifyNoInteractions(notices);
    }
}
