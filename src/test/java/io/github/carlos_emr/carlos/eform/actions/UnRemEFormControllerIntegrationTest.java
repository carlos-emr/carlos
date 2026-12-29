/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.eform.actions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.eform.EFormInstanceService;
import io.github.carlos_emr.carlos.eform.EFormInstanceService.EFormInstanceException;
import io.github.carlos_emr.carlos.eform.EFormInstanceService.InstanceAccessDeniedException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("integration")
@Tag("eform")
@Tag("update")
class UnRemEFormControllerIntegrationTest extends CarlosWebTestBase {

    @Test
    void shouldRedirectOnlyForRestorableRows_whenPostingFromTheDeletedList() {
        allowPrivilege("_eform", SecurityInfoManager.WRITE);
        mockRequest.setMethod("POST");
        var service = mock(EFormInstanceService.class);
        doThrow(new EFormInstanceException(EFormInstanceException.Reason.RETIRED))
                .when(service).restore(any(), eq(18));
        try (var beans = mockStatic(SpringUtils.class)) {
            beans.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(mockSecurityInfoManager);
            beans.when(() -> SpringUtils.getBean(EFormInstanceService.class)).thenReturn(service);
            var action = newController(UnRemEFormController.class);
            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(400);
            verifyNoInteractions(service);

            mockRequest.setParameter("fdid", "18");
            mockResponse.reset();
            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(409);

            mockRequest.setParameter("fdid", "19");
            mockResponse.reset();
            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo("redirect:/eform/efmpatientformlistdeleted");
            assertThat(mockResponse.getStatus()).isEqualTo(200);
            verify(service).restore(any(), eq(19));
        }
    }

    @Test
    void shouldPropagateSecurityException_whenInstanceAuthorizationDeniesRestore() {
        allowPrivilege("_eform", SecurityInfoManager.WRITE);
        mockRequest.setMethod("POST");
        mockRequest.setParameter("fdid", "25");
        var service = mock(EFormInstanceService.class);
        doThrow(new InstanceAccessDeniedException("Access to this patient record is restricted"))
                .when(service).restore(any(), eq(25));
        try (var beans = mockStatic(SpringUtils.class)) {
            beans.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(mockSecurityInfoManager);
            beans.when(() -> SpringUtils.getBean(EFormInstanceService.class)).thenReturn(service);
            var action = newController(UnRemEFormController.class);
            assertThatThrownBy(() -> action.execute(mockRequest, mockResponse))
                    .isInstanceOf(InstanceAccessDeniedException.class);
            verify(service).restore(any(), eq(25));
        }
    }
}
