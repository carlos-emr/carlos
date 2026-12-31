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
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.admin.service.ProviderNumberRefusal;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.ProviderArchive;
import io.github.carlos_emr.carlos.commn.model.ProviderSite;
import io.github.carlos_emr.carlos.commn.model.ProviderSitePK;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("admin")
@DisplayName("Update a provider record")
class ProviderRecordUpdateUnitTest extends ProviderRecordControllerTestSupport {

    @Override
    boolean adding() {
        return false;
    }

    private String submitWithSites() throws Exception {
        try (MockedStatic<IsPropertiesOn> settings = mockStatic(IsPropertiesOn.class, CALLS_REAL_METHODS)) {
            settings.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);
            return submit();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "<xml_p_fax>truncated<xml_p_cell>+16045550102</xml_p_cell>",
            "<xml_p_fax>old<xml_p_cell>+16045550102</xml_p_cell></xml_p_fax>",
            "</xml_p_fax><xml_p_cell>+16045550102</xml_p_cell>"
    })
    void shouldRefuseAnAmbiguousXmlEdit_beforeWritingAnyProviderData(String comments) throws Exception {
        existing.setComments(comments);
        request.setParameter("phone", "604=555-0101");
        request.setParameter("xml_p_fax", "604-555-0103");

        assertThat(submit()).isEqualTo(REFUSED);

        assertThat(request.getAttribute("phoneFormErrors")).isEqualTo(Map.of("xml_p_fax", "phone.error.providerXmlConflict"));
        assertThat(existing.getComments()).isEqualTo(comments);
        assertNothingStored();
    }

    @Test
    void shouldAllowAnUnrelatedEdit_whenAnIncompleteTagIsUntouched() throws Exception {
        String comments = "<xml_p_fax>truncated<xml_p_cell>+16045550102</xml_p_cell>";
        existing.setComments(comments);
        request.setParameter("xml_p_fax", "");
        request.setParameter("phone", "604-555-0103");

        assertStored(submit());

        assertThat(stored()).isSameAs(existing);
        assertThat(existing.getComments()).isEqualTo(comments);
        assertThat(existing.getPhone()).isEqualTo("604-555-0103");
    }

    @Test
    void shouldWriteNoContactField_whenNoneWasChanged() throws Exception {
        existing.setPhone("legacy desk");
        existing.setComments("<xml_p_fax>legacy fax</xml_p_fax>");
        clearInvocations(existing);
        request.setParameter("phone", "legacy desk");
        request.setParameter("workphone", "");
        request.setParameter("xml_p_fax", "legacy fax");

        assertStored(submit());

        verify(existing, never()).setPhone(any());
        verify(existing, never()).setWorkPhone(any());
        verify(existing, never()).setComments(any());
        verifyNoInteractions(originals);
        assertThat(existing.getWorkPhone()).isNull();
    }

    @Test
    void shouldKeepCompleteReadableHistory_whenEditingTheProvider() throws Exception {
        existing.setLastName("FAKE-Before");
        existing.setPhone("6045550123 x1234567890");
        existing.setWorkPhone("+44 1632 960123");
        existing.setComments("<xml_p_cell>+16045550124;ext=1234567890</xml_p_cell><custom>keep</custom>");
        request.setParameter("last_name", "FAKE-After");
        request.setParameter("phone", "");

        assertStored(submit());

        ArgumentCaptor<ProviderArchive> snapshot = ArgumentCaptor.forClass(ProviderArchive.class);
        verify(history).persist(snapshot.capture());
        assertThat(snapshot.getValue().getLastName()).isEqualTo("FAKE-Before");
        assertThat(snapshot.getValue().getPhone()).isEqualTo("604-555-0123 ext. 1234567890");
        assertThat(snapshot.getValue().getWorkPhone()).isEqualTo("+44 1632 960123");
        assertThat(snapshot.getValue().getComments())
                .isEqualTo("<xml_p_cell>604-555-0124 ext. 1234567890</xml_p_cell><custom>keep</custom>");
        assertThat(existing.getLastName()).isEqualTo("FAKE-After");
        assertThat(existing.getPhone()).isEmpty();
    }

    @Test
    void shouldStoreTheOfficialNames_withTheProvider() throws Exception {
        request.setParameter("officialFirstName", "FAKE-One");
        request.setParameter("officialSecondName", "");
        request.setParameter("officialLastName", "FAKE-Three");

        assertStored(submit());

        verify(properties).saveProp("107", UserProperty.OFFICIAL_FIRST_NAME, "FAKE-One");
        verify(properties).saveProp("107", UserProperty.OFFICIAL_SECOND_NAME, "");
        verify(properties).saveProp("107", UserProperty.OFFICIAL_LAST_NAME, "FAKE-Three");
    }

    /** Somebody who no longer works here must not keep a sign-in. If it cannot be ended, the provider stays active. */
    @Test
    void shouldRollBackTheChange_whenTheSignInsCannotBeEnded() {
        existing.setStatus("1");
        request.setParameter("status", "0");
        doAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            throw new IllegalStateException("FAKE failure");
        }).when(access).revokeIfDeactivated(any(), any(), any(), any(), any());

        assertThatThrownBy(this::submit).isInstanceOf(IllegalStateException.class).hasMessage("FAKE failure");

        assertThat(transactions.rollbacks).isEqualTo(1);
        assertThat(transactions.commits).isZero();
        verifyNoInteractions(notices);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldEndTheSignIns_ofAProviderWhoIsNoLongerActive() throws Exception {
        existing.setStatus("1");
        request.setParameter("status", "0");

        assertStored(submit());

        verify(access).revokeIfDeactivated(any(LoggedInInfo.class), eq("107"), eq("1"), eq("0"), same(request.getSession()));
        // The end of the sign-ins tells ONE ID and SMART itself.
        verifyNoInteractions(notices);
    }

    @Test
    void shouldTellOneIdAndSmart_whenTheProviderStaysActive() throws Exception {
        existing.setStatus("1");
        request.setParameter("status", "1");
        request.setRemoteAddr("192.0.2.10");

        assertStored(submit());

        verify(notices).providerChanged(eq("107"), any(LoggedInInfo.class), eq("192.0.2.10"));
        logActionMock.verify(() -> LogAction.addLog("999998", "update", "adminUpdateUser", "107", "192.0.2.10"));
        assertThat(request.getAttribute("page")).isEqualTo(new ProviderUpdateViewModel("107", null));
    }

    @Test
    void shouldTellNobody_whenTheChangeWasNotCommitted() {
        transactions.rollBackOnCommit = true;

        assertThatThrownBy(this::submit).isInstanceOf(IllegalStateException.class);

        verifyNoInteractions(notices);
        logActionMock.verifyNoInteractions();
    }

    /** The page sends one empty value beside the boxes. Without it nobody knows whether the list was on the page. */
    @Test
    void shouldKeepTheSites_whenTheFormArrivesWithoutTheList() {
        assertThatThrownBy(this::submitWithSites).isInstanceOfSatisfying(ResponseStatusException.class,
                refused -> assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));

        assertNothingStored();
    }

    @Test
    void shouldChangeNothing_whenTheNumberIsOutsideTheRangeOfTheSite() throws Exception {
        Site site = new Site();
        site.setProviderIdFrom(200);
        site.setProviderIdTo(299);
        when(createAndRegisterMock(SiteDao.class).getById(1)).thenReturn(site);
        request.setParameter("provider_type", "nurse");
        request.setParameter("billcenter", "FC");
        request.setParameter("sites", "", "1");

        try (MockedStatic<IsPropertiesOn> settings = mockStatic(IsPropertiesOn.class, CALLS_REAL_METHODS)) {
            settings.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);
            settings.when(IsPropertiesOn::isProviderFormalizeEnable).thenReturn(true);
            assertThat(submit()).isEqualTo("admin/providerupdate");
        }

        assertThat(request.getAttribute("page")).isInstanceOfSatisfying(ProviderUpdateViewModel.class, page -> {
            assertThat(page.providerNo()).isEqualTo("107");
            assertThat(page.refusal().range()).isEqualTo(new ProviderNumberRefusal.Range(200, 299));
        });
        assertNothingStored();
    }

    @Test
    void shouldTakeAllSitesAway_whenNoBoxIsTicked() throws Exception {
        ProviderSite first = new ProviderSite();
        first.setId(new ProviderSitePK("107", 1));
        ProviderSite second = new ProviderSite();
        second.setId(new ProviderSitePK("107", 2));
        when(providerSites.findByProviderNo("107")).thenReturn(List.of(first, second));
        request.setParameter("sites", "");

        assertStored(submitWithSites());

        verify(providerSites).remove(first.getId());
        verify(providerSites).remove(second.getId());
        verify(providerSites, never()).persist(any());
    }
}
