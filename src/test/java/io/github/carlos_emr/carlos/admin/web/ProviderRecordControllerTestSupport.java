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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.admin.service.PrivilegeChangeNotificationService;
import io.github.carlos_emr.carlos.admin.service.ProviderRecordPersister;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.ProviderArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderBillCenterDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.ProviderNumberValidator;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import io.github.carlos_emr.carlos.security.AccountAccessRevocationService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** A provider form from the request to the rows: the real checks and services, and mocks only for the database. */
abstract class ProviderRecordControllerTestSupport extends CarlosUnitTestBase {

    static final String REFUSED = "common/phoneFormError";

    final MockHttpServletRequest request = new MockHttpServletRequest("POST", "");
    final MockHttpServletResponse response = new MockHttpServletResponse();
    final Provider existing = spy(new Provider());
    final RecordingTransactionManager transactions = new RecordingTransactionManager();
    UserAdminTargetValidator targets;
    ProviderNumberValidator numbers;
    ProviderDao providers;
    ProviderArchiveDao history;
    PhoneOriginalDao originals;
    ProviderBillCenterDao billCentres;
    ProviderSiteDao providerSites;
    UserPropertyDAO properties;
    AccountAccessRevocationService access;
    PrivilegeChangeNotificationService notices;

    /** Whether the form adds a provider. Otherwise it changes the existing one. */
    abstract boolean adding();

    @BeforeEach
    void prepareRequest() {
        targets = createAndRegisterMock(UserAdminTargetValidator.class);
        when(targets.mayAdministerProvider(any(), any())).thenReturn(true);
        when(targets.mayAssignSites(any(), any())).thenReturn(true);
        numbers = createAndRegisterMock(ProviderNumberValidator.class);
        when(numbers.isValid("107")).thenReturn(true);
        when(numbers.isValidExisting("107")).thenReturn(true);
        providers = createAndRegisterMock(ProviderDao.class);
        existing.setProviderNo("107");
        when(providers.getProvider("107")).thenReturn(existing);
        history = createAndRegisterMock(ProviderArchiveDao.class);
        originals = createAndRegisterMock(PhoneOriginalDao.class);
        billCentres = createAndRegisterMock(ProviderBillCenterDao.class);
        providerSites = createAndRegisterMock(ProviderSiteDao.class);
        properties = createAndRegisterMock(UserPropertyDAO.class);
        access = createAndRegisterMock(AccountAccessRevocationService.class);
        notices = createAndRegisterMock(PrivilegeChangeNotificationService.class);
        PageServletFixture.signIn(request.getSession());
        request.setParameter("provider_no", "107");
    }

    /** Sends the form to its handler. */
    String submit() throws Exception {
        ProviderRecordPersister records = transactions.around(newController(ProviderRecordPersister.class));
        return PageRequests.call(newController(ProviderRecordController.class, records), adding() ? "add" : "update",
                request, response);
    }

    void assertStored(String page) {
        assertThat(page).isEqualTo(adding() ? "admin/providerAddRecordSaved" : "admin/providerupdate");
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(transactions.commits).isEqualTo(1);
    }

    /** The provider as it went to the database. */
    Provider stored() {
        ArgumentCaptor<Provider> provider = ArgumentCaptor.forClass(Provider.class);
        if (adding()) {
            verify(providers).saveProvider(provider.capture());
        } else {
            verify(providers).updateProvider(provider.capture());
        }
        return provider.getValue();
    }

    void assertNothingStored() {
        verifyNoInteractions(history, originals, billCentres, providerSites, properties, access, notices);
        verify(providers, never()).saveProvider(any());
        verify(providers, never()).updateProvider(any());
        assertThat(transactions.commits).isZero();
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldRefuseTheWrite_whenTheProviderNumberIsMissing() throws Exception {
        request.removeParameter("provider_no");

        assertThat(submit()).isEqualTo(REFUSED);

        assertThat(response.getStatus()).isEqualTo(400);
        assertNothingStored();
        verifyNoInteractions(providers);
    }

    @Test
    void shouldRefuseTheWrite_whenProviderActivityExceedsThreeCharacters() throws Exception {
        request.setParameter("provider_activity", "FAKE");

        assertThat(submit()).isEqualTo(REFUSED);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("phoneFormMessages")).asList().isNotEmpty();
        assertNothingStored();
    }

    @Test
    void shouldSaveProviderActivity_whenThreeCharactersOrFewer() throws Exception {
        request.setParameter("provider_activity", "YES");

        assertStored(submit());

        assertThat(stored().getProviderActivity()).isEqualTo("YES");
    }

    @ParameterizedTest
    @ValueSource(strings = {"6045550123", "(604) 555-0123", "1-604-555-0123 x22"})
    void shouldSaveTheStoredForm_forEachUsualStyle(String number) throws Exception {
        request.setParameter("phone", number);
        request.setParameter("xml_p_fax", number);

        assertStored(submit());

        String expected = "+16045550123" + (number.endsWith("22") ? ";ext=22" : "");
        assertThat(stored().phoneAsNumber().stored()).isEqualTo(expected);
        assertThat(stored().getComments()).isEqualTo("<xml_p_fax>" + expected + "</xml_p_fax>");
    }

    @Test
    void shouldRefuseAndSaveNothing_whenAChangedValueIsNotANumber() throws Exception {
        request.setParameter("phone", "6045550123");
        request.setParameter("xml_p_fax", "604-555-0123 (mom)");

        assertThat(submit()).isEqualTo(REFUSED);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("phoneRetryValues"))
                .isEqualTo(Map.of("phone", "6045550123", "xml_p_fax", "604-555-0123 (mom)"));
        assertThat(request.getAttribute("phoneFormErrors")).isEqualTo(Map.of("xml_p_fax", "phone.error.noteNoNotesBox"));
        assertNothingStored();
    }

    @Test
    @SuppressWarnings("unchecked") // The attributes hold what PhoneFormErrors.retry(..) puts there.
    void shouldSaveTheClinicChangeAndCredentialClear_withoutClearingAnOmittedFax() throws Exception {
        existing.setComments("<xml_p_nbr>12</xml_p_nbr><xml_p_fax>+16045550100</xml_p_fax>"
                + "<xml_p_slppassword>FAKE-old</xml_p_slppassword>");
        request.setParameter("xml_p_nbr", "34");
        request.setParameter("workphone", "604-555-0123 (desk)");
        request.setParameter("xml_p_cell", "");
        request.setParameter("xml_p_slppassword", "");

        assertThat(submit()).isEqualTo(REFUSED);
        var inputs = (Map<String, String>) request.getAttribute("phoneRetryValues");
        var hidden = (Map<String, List<String>>) request.getAttribute("phoneRetryHidden");
        assertThat(inputs).containsEntry("xml_p_cell", "").doesNotContainKey("xml_p_fax");
        assertThat(hidden).containsEntry("xml_p_nbr", List.of("34"))
                .containsEntry("xml_p_slppassword", List.of(""));
        assertThat(request.getAttribute("phoneRetryProviderPassword")).isNull();

        request.removeAllParameters();
        inputs.forEach(request::setParameter);
        hidden.forEach((name, values) -> request.setParameter(name, values.toArray(String[]::new)));
        request.setParameter("workphone", "604-555-0123");
        response.setStatus(200);
        assertStored(submit());

        String xml = stored().getComments();
        assertThat(xml).contains("<xml_p_nbr>34</xml_p_nbr>").doesNotContain("xml_p_slppassword");
        if (!adding()) {
            assertThat(xml).contains("<xml_p_fax>+16045550100</xml_p_fax>");
        }
    }

    @Test
    void shouldNotEchoTheCredential_whenNonemptyPasswordNeedsReentry() throws Exception {
        request.setParameter("workphone", "604-555-0123 (desk)");
        request.setParameter("xml_p_slppassword", "FAKE-entered-secret");

        assertThat(submit()).isEqualTo(REFUSED);

        assertThat(request.getAttribute("phoneRetryProviderPassword")).isEqualTo(true);
        assertThat(request.getAttribute("phoneRetryHidden").toString()).doesNotContain("xml_p_slppassword",
                "FAKE-entered-secret");
    }

    @Test
    void shouldArchiveBothFixedTagsOnce_inTheSameProviderTransaction() throws Exception {
        String before = "<custom>kept</custom>";
        existing.setComments(before);
        request.setParameter("xml_p_fax", "604=555-0123");
        request.setParameter("xml_p_cell", "604=555-0124");
        doAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            assertThat(call.<List<PhoneOriginalRow>>getArgument(0)).singleElement().satisfies(row -> {
                assertThat(row.field()).isEqualTo("comments");
                assertThat(row.rowKey()).isEqualTo("107");
                assertThat(row.before()).contains("<xml_p_fax>604=555-0123</xml_p_fax>",
                        "<xml_p_cell>604=555-0124</xml_p_cell>");
                assertThat(row.after()).contains("<xml_p_fax>+16045550123</xml_p_fax>",
                        "<xml_p_cell>+16045550124</xml_p_cell>");
                if (!adding()) {
                    assertThat(row.before()).startsWith(before);
                    assertThat(row.after()).startsWith(before);
                }
                assertThat(row.detailJson()).contains("xml_p_fax", "xml_p_cell");
            });
            return null;
        }).when(originals).save(any(), eq("107"));

        assertStored(submit());

        verify(originals).save(any(), eq("107"));
        assertThat(transactions.begun).isEqualTo(1);
    }
}
