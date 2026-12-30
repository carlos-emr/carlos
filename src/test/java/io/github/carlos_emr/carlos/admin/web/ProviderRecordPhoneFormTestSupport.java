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

import java.util.List;
import java.util.Map;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.dao.ProviderArchiveDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.ProviderNumberValidator;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

abstract class ProviderRecordPhoneFormTestSupport extends CarlosUnitTestBase {
    final MockHttpServletRequest request = new MockHttpServletRequest("POST", "");
    final MockHttpServletResponse response = new MockHttpServletResponse();
    final Provider existing = spy(new Provider());
    ProviderDao providers;
    ProviderArchiveDao history;
    PhoneOriginalDao originals;

    abstract ActionSupport action();
    abstract boolean creating();

    @BeforeEach
    void prepareRequest() {
        authorizeEndpoint("w", "_admin");
        var targets = createAndRegisterMock(UserAdminTargetValidator.class);
        when(targets.mayAdministerProvider(any(), any())).thenReturn(true);
        providers = createAndRegisterMock(ProviderDao.class);
        history = createAndRegisterMock(ProviderArchiveDao.class);
        originals = createAndRegisterMock(PhoneOriginalDao.class);
        registerMock(PlatformTransactionManager.class, new RecordingTransactionManager());
        var numbers = createAndRegisterMock(ProviderNumberValidator.class);
        when(numbers.isValid("107")).thenReturn(true);
        when(numbers.isValidExisting("107")).thenReturn(true);
        existing.setProviderNo("107");
        when(providers.getProvider("107")).thenReturn(existing);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
        request.setParameter("provider_no", "107");
    }

    /** Real Struts entry point followed by the JSP's checked save. */
    String submit() throws Exception {
        try (MockedStatic<ServletActionContext> context = mockStatic(ServletActionContext.class)) {
            context.when(ServletActionContext::getRequest).thenReturn(request);
            context.when(ServletActionContext::getResponse).thenReturn(response);
            String route = action().execute();
            if (route.equals(ActionSupport.SUCCESS)) {
                var form = ProviderRecordPhoneForm.check(request, creating());
                form.save();
            }
            return route;
        }
    }

    /** Even a caller that ignores the refusal must not be able to save the form. */
    void assertSaveRefused() {
        var form = ProviderRecordPhoneForm.check(request, creating());
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, form::save);

        verifyNoInteractions(history, originals);
        verify(providers, never()).saveProvider(any());
        verify(providers, never()).updateProvider(any());
    }

    @Test
    void shouldRejectAChangeToTheCheckedNumber_beforeSaving() {
        var form = ProviderRecordPhoneForm.check(request, creating());
        form.provider().setProviderNo("108");

        assertSaveRefused();
    }

    @Test
    void shouldRefuseTheWrite_whenTheProviderNumberIsMissing() throws Exception {
        request.removeParameter("provider_no");

        assertThat(submit()).isEqualTo("phoneError");

        assertThat(response.getStatus()).isEqualTo(400);
        assertSaveRefused();
        verifyNoInteractions(providers);
    }

    @ParameterizedTest
    @ValueSource(strings = {"6045550123", "(604) 555-0123", "1-604-555-0123 x22"})
    void shouldSaveTheStoredForm_forEachUsualStyle(String number) throws Exception {
        request.setParameter("phone", number);
        request.setParameter("xml_p_fax", number);
        assertThat(submit()).isEqualTo(ActionSupport.SUCCESS);
        var captured = org.mockito.ArgumentCaptor.forClass(Provider.class);
        if (creating()) verify(providers).saveProvider(captured.capture());
        else verify(providers).updateProvider(captured.capture());
        String stored = "+16045550123" + (number.endsWith("22") ? ";ext=22" : "");
        assertThat(captured.getValue().phoneAsNumber().stored()).isEqualTo(stored);
        assertThat(captured.getValue().getComments()).isEqualTo("<xml_p_fax>" + stored + "</xml_p_fax>");
    }

    @Test
    void shouldRefuseAndSaveNothing_whenAChangedValueIsNotANumber() throws Exception {
        request.setParameter("phone", "6045550123");
        request.setParameter("xml_p_fax", "604-555-0123 (mom)");
        assertThat(submit()).isEqualTo("phoneError");
        assertThat(request.getParameter("xml_p_fax")).isEqualTo("604-555-0123 (mom)");
        assertThat(request.getAttribute("phoneFormErrors")).isEqualTo(Map.of("xml_p_fax", "phone.error.noteNoNotesBox"));
        assertSaveRefused();
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldSaveTheClinicChangeAndCredentialClear_withoutClearingAnOmittedFax() throws Exception {
        existing.setComments("<xml_p_nbr>12</xml_p_nbr><xml_p_fax>+16045550100</xml_p_fax>"
                + "<xml_p_slppassword>FAKE-old</xml_p_slppassword>");
        request.setParameter("xml_p_nbr", "34");
        request.setParameter("workphone", "604-555-0123 (desk)");
        request.setParameter("xml_p_cell", "");
        request.setParameter("xml_p_slppassword", "");

        assertThat(submit()).isEqualTo("phoneError");
        var inputs = (Map<String, String>) request.getAttribute("phoneRetryValues");
        var hidden = (Map<String, List<String>>) request.getAttribute("phoneRetryHidden");
        assertThat(inputs).containsEntry("xml_p_cell", "").doesNotContainKey("xml_p_fax");
        assertThat(hidden).containsEntry("xml_p_nbr", List.of("34"))
                .containsEntry("xml_p_slppassword", List.of(""));
        assertThat(request.getAttribute("phoneRetryProviderPassword")).isNull();

        request.removeAllParameters();
        request.removeAttribute(ProviderRecordPhoneForm.class.getName());
        inputs.forEach(request::setParameter);
        hidden.forEach((name, values) -> request.setParameter(name, values.toArray(String[]::new)));
        request.setParameter("workphone", "604-555-0123");
        assertThat(submit()).isEqualTo(ActionSupport.SUCCESS);

        var saved = org.mockito.ArgumentCaptor.forClass(Provider.class);
        if (creating()) verify(providers).saveProvider(saved.capture());
        else verify(providers).updateProvider(saved.capture());
        String xml = saved.getValue().getComments();
        assertThat(xml).contains("<xml_p_nbr>34</xml_p_nbr>").doesNotContain("xml_p_slppassword");
        if (!creating()) assertThat(xml).contains("<xml_p_fax>+16045550100</xml_p_fax>");
    }

    @Test
    void shouldNotEchoTheCredential_whenNonemptyPasswordNeedsReentry() throws Exception {
        request.setParameter("workphone", "604-555-0123 (desk)");
        request.setParameter("xml_p_slppassword", "FAKE-entered-secret");

        assertThat(submit()).isEqualTo("phoneError");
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
        doAnswer(inv -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            List<PhoneOriginalRow> rows = inv.getArgument(0);
            assertThat(rows).singleElement().satisfies(row -> {
                assertThat(row.field()).isEqualTo("comments");
                assertThat(row.rowKey()).isEqualTo("107");
                assertThat(row.before()).contains("<xml_p_fax>604=555-0123</xml_p_fax>",
                        "<xml_p_cell>604=555-0124</xml_p_cell>");
                assertThat(row.after()).contains("<xml_p_fax>+16045550123</xml_p_fax>",
                        "<xml_p_cell>+16045550124</xml_p_cell>");
                if (!creating()) {
                    assertThat(row.before()).startsWith(before);
                    assertThat(row.after()).startsWith(before);
                }
                assertThat(row.detailJson()).contains("xml_p_fax", "xml_p_cell");
            });
            return null;
        }).when(originals).save(any(), eq("107"));
        submit();
        verify(originals).save(any(), eq("107"));
    }
}
