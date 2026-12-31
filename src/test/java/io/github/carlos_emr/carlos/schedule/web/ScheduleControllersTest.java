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
package io.github.carlos_emr.carlos.schedule.web;

import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockitoAnnotations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Suite for the 11 schedule 2Action gate classes introduced by PR #1619.
 *
 * <p>Each nested class covers one action with at minimum:
 * <ul>
 *   <li>privilege-deny → SecurityException</li>
 *   <li>privilege-allow → SUCCESS</li>
 *   <li>mutation-on-GET (where applicable) → 405 + NONE</li>
 * </ul>
 *
 * @since 2026-04-12
 */
@DisplayName("Schedule 2Action gate tests")
@Tag("unit")
@Tag("web")
@Tag("schedule")
class ScheduleControllersTest extends CarlosWebTestBase {

    @BeforeEach
    void initMocks() {
        MockitoAnnotations.openMocks(this);
        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);

        String key = LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY";
        setSessionAttribute(key, mockLoggedInInfo);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
    }

    private void denyAll() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), any()))
                .thenReturn(false);
    }

    @Nested
    @DisplayName("ScheduleTemplateSettingController (_admin.schedule r)")
    class TemplateSetting {
        @Test
        @DisplayName("should throw SecurityException when privilege missing")
        void shouldThrow_whenNoPrivilege() throws Exception {
            denyAll();
            var action = newController(ScheduleTemplateSettingController.class);
            assertThatThrownBy(() -> executeAction(action))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("_admin.schedule");
        }

        @Test
        @DisplayName("should return SUCCESS when privilege held")
        void shouldReturnSuccess_whenAllowed() throws Exception {
            allowPrivilege("_admin.schedule", "r");
            assertThat(executeAction(newController(ScheduleTemplateSettingController.class)))
                    .isEqualTo(PageSupport.SUCCESS);
        }
    }

    @Nested
    @DisplayName("ScheduleCreateDateController (_admin.schedule w, POST for bulk generation)")
    class CreateDate {
        @Test
        void shouldThrow_whenNoPrivilege() throws Exception {
            denyAll();
            assertThatThrownBy(() -> executeAction(newController(ScheduleCreateDateController.class, mockSecurityInfoManager)))
                    .isInstanceOf(SecurityException.class);
        }

        @Test
        @DisplayName("should 405 when bFirstDisp=1 and method=GET (bulk write)")
        void shouldReturn405_onBulkWriteViaGet() throws Exception {
            allowPrivilege("_admin.schedule", "w");
            mockRequest.setMethod("GET");
            addRequestParameter("bFirstDisp", "1");
            String result = executeAction(newController(ScheduleCreateDateController.class, mockSecurityInfoManager));
            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        }

        @Test
        @DisplayName("should succeed when bFirstDisp=0 (month navigation)")
        void shouldAllowMonthNavigationOnGet() throws Exception {
            allowPrivilege("_admin.schedule", "w");
            mockRequest.setMethod("GET");
            addRequestParameter("bFirstDisp", "0");
            assertThat(executeAction(newController(ScheduleCreateDateController.class, mockSecurityInfoManager)))
                    .isEqualTo(PageSupport.SUCCESS);
        }

        @Test
        @DisplayName("should 405 when bFirstDisp is absent on GET (absent treated as mutation)")
        void shouldReturn405_whenBFirstDispAbsentOnGet() throws Exception {
            allowPrivilege("_admin.schedule", "w");
            mockRequest.setMethod("GET");
            String result = executeAction(newController(ScheduleCreateDateController.class, mockSecurityInfoManager));
            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        }

        @Test
        @DisplayName("should succeed when bFirstDisp=1 on POST (bulk generation happy path)")
        void shouldSucceed_whenBulkWriteOnPost() throws Exception {
            allowPrivilege("_admin.schedule", "w");
            mockRequest.setMethod("POST");
            addRequestParameter("bFirstDisp", "1");
            assertThat(executeAction(newController(ScheduleCreateDateController.class, mockSecurityInfoManager)))
                    .isEqualTo(PageSupport.SUCCESS);
        }
    }

    @Nested
    @DisplayName("ScheduleTemplateApplyingController (_admin.schedule w, POST for delete)")
    class TemplateApplying {
        @Test
        void shouldThrow_whenNoPrivilege() throws Exception {
            denyAll();
            assertThatThrownBy(() -> executeAction(newController(ScheduleTemplateApplyingController.class, mockSecurityInfoManager)))
                    .isInstanceOf(SecurityException.class);
        }

        @Test
        void shouldReturn405_whenDeleteOnGet() throws Exception {
            allowPrivilege("_admin.schedule", "w");
            mockRequest.setMethod("GET");
            addRequestParameter("delete", "1");
            String result = executeAction(newController(ScheduleTemplateApplyingController.class, mockSecurityInfoManager));
            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        }

        @Test
        void shouldSucceedOnGetForDisplay() throws Exception {
            allowPrivilege("_admin.schedule", "w");
            mockRequest.setMethod("GET");
            assertThat(executeAction(newController(ScheduleTemplateApplyingController.class, mockSecurityInfoManager)))
                    .isEqualTo(PageSupport.SUCCESS);
        }

        @Test
        void shouldSucceed_whenDeleteOnPost() throws Exception {
            allowPrivilege("_admin.schedule", "w");
            mockRequest.setMethod("POST");
            addRequestParameter("delete", "1");
            assertThat(executeAction(newController(ScheduleTemplateApplyingController.class, mockSecurityInfoManager)))
                    .isEqualTo(PageSupport.SUCCESS);
        }
    }

    @Nested
    @DisplayName("ScheduleFlipViewController (_appointment r)")
    class FlipView {
        @Test
        void shouldThrow_whenNoPrivilege() throws Exception {
            denyAll();
            var action = newController(ScheduleFlipViewController.class, mockSecurityInfoManager);
            assertThatThrownBy(() -> executeAction(action))
                    .isInstanceOf(SecurityException.class);
        }

        @Test
        void shouldSucceed_whenAllowed() throws Exception {
            allowPrivilege("_appointment", "r");
            assertThat(executeAction(newController(ScheduleFlipViewController.class, mockSecurityInfoManager)))
                    .isEqualTo(PageSupport.SUCCESS);
        }
    }

    @Nested
    @DisplayName("ScheduleDisplayTemplateController (_admin.schedule w OR _appointment r)")
    class DisplayTemplate {
        @Test
        void shouldThrow_whenNeitherPrivilege() throws Exception {
            denyAll();
            var action = newController(ScheduleDisplayTemplateController.class, mockSecurityInfoManager);
            assertThatThrownBy(() -> executeAction(action))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("_admin.schedule or _appointment");
        }

        @Test
        void shouldSucceed_withScheduleAdminOnly() throws Exception {
            denyAll();
            allowPrivilege("_admin.schedule", "w");
            assertThat(executeAction(newController(ScheduleDisplayTemplateController.class, mockSecurityInfoManager)))
                    .isEqualTo(PageSupport.SUCCESS);
        }

        @Test
        void shouldSucceed_withAppointmentReadOnly() throws Exception {
            denyAll();
            allowPrivilege("_appointment", "r");
            assertThat(executeAction(newController(ScheduleDisplayTemplateController.class, mockSecurityInfoManager)))
                    .isEqualTo(PageSupport.SUCCESS);
        }
    }

    @Nested
    @DisplayName("ScheduleDateFinalController (_admin.schedule w OR _appointment r)")
    class DateFinal {
        @Test
        void shouldThrow_whenNeitherPrivilege() throws Exception {
            denyAll();
            var action = newController(ScheduleDateFinalController.class, mockSecurityInfoManager);
            assertThatThrownBy(() -> executeAction(action))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("_admin.schedule or _appointment");
        }

        @Test
        void shouldSucceed_withScheduleAdminOnly() throws Exception {
            denyAll();
            allowPrivilege("_admin.schedule", "w");
            assertThat(executeAction(newController(ScheduleDateFinalController.class, mockSecurityInfoManager)))
                    .isEqualTo(PageSupport.SUCCESS);
        }

        @Test
        void shouldSucceed_withAppointmentReadOnly() throws Exception {
            denyAll();
            allowPrivilege("_appointment", "r");
            assertThat(executeAction(newController(ScheduleDateFinalController.class, mockSecurityInfoManager)))
                    .isEqualTo(PageSupport.SUCCESS);
        }
    }
}
