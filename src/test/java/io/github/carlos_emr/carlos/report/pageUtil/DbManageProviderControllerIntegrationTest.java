/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.ReportProviderDao;
import io.github.carlos_emr.carlos.commn.model.ReportProvider;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Privilege contract for saving the Visit Report provider list.
 *
 * @since 2026-12-09
 */
@DisplayName("DbManageProviderController - privilege contract")
@Tag("integration")
@Tag("report")
class DbManageProviderControllerIntegrationTest extends CarlosWebTestBase {

    @Mock
    private ReportProviderDao mockReportProviderDao;

    @BeforeEach
    void setUpAction() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), any()))
                .thenReturn(false);
        replaceSpringUtilsBean(ReportProviderDao.class, mockReportProviderDao);
        when(mockReportProviderDao.findByAction("visitreport")).thenReturn(List.of());
        mockRequest.setMethod("POST");
        addRequestParameter("action", "visitreport");
        addRequestParameter("provider0", "999998|A");
    }

    @Test
    @DisplayName("should save the provider list for a full administrator without _admin.reporting")
    void shouldSaveProviders_whenAdminWriteGranted() throws Exception {
        // An administrator who is also a doctor: the doctor role's "o" on _admin.reporting wins,
        // but _admin write must still admit them.
        allowPrivilege("_admin", "w");

        assertThat(executeAction(newController(DbManageProviderController.class))).isEqualTo(PageSupport.SUCCESS);

        ArgumentCaptor<ReportProvider> saved = ArgumentCaptor.forClass(ReportProvider.class);
        verify(mockReportProviderDao).persist(saved.capture());
        assertThat(saved.getValue().getProviderNo()).isEqualTo("999998");
        assertThat(saved.getValue().getTeam()).isEqualTo("A");
    }

    @Test
    @DisplayName("should save the provider list for a reporting administrator")
    void shouldSaveProviders_whenAdminReportingWriteGranted() throws Exception {
        allowPrivilege("_admin.reporting", "w");

        assertThat(executeAction(newController(DbManageProviderController.class))).isEqualTo(PageSupport.SUCCESS);

        verify(mockReportProviderDao).persist(any(ReportProvider.class));
    }

    @Test
    @DisplayName("should refuse with the paren-form message when neither right is held")
    void shouldRefuse_whenNoAdminRightHeld() {
        allowPrivilege("_report", "w");
        DbManageProviderController action = newController(DbManageProviderController.class);

        assertThatThrownBy(() -> executeAction(action))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.reporting)");
        verify(mockReportProviderDao, never()).findByAction(anyString());
        verify(mockReportProviderDao, never()).persist(any(ReportProvider.class));
    }
}
