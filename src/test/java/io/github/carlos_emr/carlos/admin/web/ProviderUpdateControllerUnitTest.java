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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderArchive;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class ProviderUpdateControllerUnitTest extends ProviderRecordPhoneFormTestSupport {
    @Override PageSupport action() { return newController(ProviderUpdateController.class); }
    @Override boolean creating() { return false; }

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
        assertThat(submit()).isEqualTo("phoneError");
        assertThat(request.getAttribute("phoneFormErrors"))
                .isEqualTo(java.util.Map.of("xml_p_fax", "phone.error.providerXmlConflict"));
        assertThat(existing.getComments()).isEqualTo(comments);
        verifyNoInteractions(history, originals);
        verify(providers, never()).updateProvider(any());
    }

    @Test
    void shouldAllowAnUnrelatedEdit_whenAnIncompleteTagIsUntouched() throws Exception {
        String comments = "<xml_p_fax>truncated<xml_p_cell>+16045550102</xml_p_cell>";
        existing.setComments(comments);
        request.setParameter("xml_p_fax", "");
        request.setParameter("phone", "604-555-0103");
        assertThat(submit()).isEqualTo(PageSupport.SUCCESS);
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
        assertThat(submit()).isEqualTo(PageSupport.SUCCESS);
        verify(existing, never()).setPhone(any());
        verify(existing, never()).setWorkPhone(any());
        verify(existing, never()).setComments(any());
        verifyNoInteractions(originals);
        assertThat(existing.getWorkPhone()).isNull();
    }

    @Test
    void shouldKeepCompleteReadableHistory_whenEditingTheProvider() throws Exception {
        existing.setPhone("6045550123 x1234567890");
        existing.setWorkPhone("+44 1632 960123");
        existing.setComments("<xml_p_cell>+16045550124;ext=1234567890</xml_p_cell><custom>keep</custom>");
        request.setParameter("phone", "");
        assertThat(submit()).isEqualTo(PageSupport.SUCCESS);
        var snapshot = ArgumentCaptor.forClass(ProviderArchive.class);
        verify(history).persist(snapshot.capture());
        assertThat(snapshot.getValue().getPhone()).isEqualTo("604-555-0123 ext. 1234567890");
        assertThat(snapshot.getValue().getWorkPhone()).isEqualTo("+44 1632 960123");
        assertThat(snapshot.getValue().getComments())
                .isEqualTo("<xml_p_cell>604-555-0124 ext. 1234567890</xml_p_cell><custom>keep</custom>");
        assertThat(existing.getPhone()).isEmpty();
    }

    @Test
    void shouldRunPostSaveHookInSameTransactionAndRollBack_whenDeactivationRevocationFails() throws Exception {
        request.setParameter("phone", "604-555-0123");
        try (var context = mockStatic(CurrentRequest.class)) {
            context.when(CurrentRequest::getRequest).thenReturn(request);
            context.when(CurrentRequest::getResponse).thenReturn(response);
            assertThat(PageRequests.call(action(), "execute")).isEqualTo(PageSupport.SUCCESS);
            var form = ProviderRecordPhoneForm.check(request, false);
            var activeInHook = new java.util.concurrent.atomic.AtomicBoolean(false);
            org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, () -> form.save(() -> {
                activeInHook.set(org.springframework.transaction.support.TransactionSynchronizationManager
                        .isActualTransactionActive());
                throw new IllegalStateException("mobile withdrawal failed");
            }));
            assertThat(activeInHook.get()).isTrue();
        }
    }
}
