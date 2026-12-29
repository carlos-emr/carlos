/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.providers.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.casemgmt.model.ProviderExt;
import io.github.carlos_emr.carlos.commn.dao.ProviderExtDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.providers.data.ProSignatureData;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class ProEditSignatureControllerUnitTest extends CarlosWebTestBase {
    private ProviderExtDao register() {
        ProviderExtDao dao = mock(ProviderExtDao.class);
        replaceSpringUtilsBean(ProviderExtDao.class, dao);
        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_pref"), eq("w"), isNull())).thenReturn(true);
        return dao;
    }

    @Test void shouldRejectSignatureWrite_whenPreferencePrivilegeIsMissing() throws Exception {
        ProviderExtDao dao = register();
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_pref"), eq("w"), isNull()))
                .thenReturn(false);
        mockRequest.setMethod("POST");
        ProEditSignatureController action = newController(ProEditSignatureController.class);
        ProEditSignatureForm form = new ProEditSignatureForm();
        form.setSignature("Must not be persisted");

        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", mockSecurityInfoManager, mockRequest))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_pref)");
        verifyNoInteractions(dao);
    }

    @Test void shouldPreserveSignature_whenRequestIsGet() throws Exception {
        ProviderExtDao dao = register();
        mockRequest.setMethod("GET");
        DeclaredMethods.refuse(newController(ProEditSignatureController.class), "execute", mockRequest, mockResponse);
        assertThat(mockResponse.getStatus()).isEqualTo(405);
        verifyNoInteractions(dao);
    }

    @Test void shouldUpdateExistingRow_whenStoredSignatureIsNull() {
        ProviderExtDao dao = register();
        ProviderExt existing = new ProviderExt();
        existing.setProviderNo("999998");
        existing.setSignature(null);
        when(dao.find("999998")).thenReturn(existing);
        new ProSignatureData().enterSignature("999998", "Synthetic Signature");
        assertThat(existing.getSignature()).isEqualTo("Synthetic Signature");
        verify(dao).merge(existing);
        verify(dao, never()).persist(any());
    }

    @Test void shouldCreateProviderExtension_whenFirstSignatureSaved() {
        ProviderExtDao dao = register();
        new ProSignatureData().enterSignature("999998", "Synthetic Signature");
        verify(dao).persist(argThat((ProviderExt p) -> "999998".equals(p.getProviderNo()) && "Synthetic Signature".equals(p.getSignature())));
        verify(dao, never()).merge(any());
    }
}
