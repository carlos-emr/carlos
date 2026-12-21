/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.eform.actions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.apache.struts2.ActionSupport;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.utility.SpringUtils;

@Tag("integration")
@Tag("eform")
@Tag("update")
class UnRemEForm2ActionIntegrationTest extends CarlosWebTestBase {

    @Test
    void shouldRedirectOnlyForRestorableRows_whenPostingFromTheDeletedList() {
        allowPrivilege("_eform", SecurityInfoManager.WRITE);
        mockRequest.setMethod("POST");
        var dao = mock(EFormDataDao.class);
        when(dao.restoreDeleted(19)).thenReturn(true);
        try (var beans = mockStatic(SpringUtils.class)) {
            beans.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(mockSecurityInfoManager);
            beans.when(() -> SpringUtils.getBean(EFormDataDao.class)).thenReturn(dao);
            var action = new UnRemEForm2Action();
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(400);
            verifyNoInteractions(dao);

            mockRequest.setParameter("fdid", "18");
            mockResponse.reset();
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(409);

            mockRequest.setParameter("fdid", "19");
            mockResponse.reset();
            assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
            assertThat(mockResponse.getStatus()).isEqualTo(200);
        }
    }
}
