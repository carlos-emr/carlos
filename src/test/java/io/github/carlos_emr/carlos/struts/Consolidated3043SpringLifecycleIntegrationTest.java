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
package io.github.carlos_emr.carlos.struts;

import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.admin.service.DemographicProviderReassignmentService;
import io.github.carlos_emr.carlos.admin.web.ManageFlowsheetsController;
import io.github.carlos_emr.carlos.admin.web.UnLockController;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentCutRecordController;
import io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentDeleteRecordController;
import io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentUpdateRecordController;
import io.github.carlos_emr.carlos.appt.status.service.AppointmentStatusMgr;
import io.github.carlos_emr.carlos.appt.status.service.impl.AppointmentStatusMgrImpl;
import io.github.carlos_emr.carlos.appt.status.web.AppointmentStatusController;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFormConfigurationService;
import io.github.carlos_emr.carlos.billings.ca.on.web.ManageBillingFormServiceController;
import io.github.carlos_emr.carlos.billings.ca.on.web.ManageCssController;
import io.github.carlos_emr.carlos.casemgmt.service.ClientImageManager;
import io.github.carlos_emr.carlos.casemgmt.service.NoteService;
import io.github.carlos_emr.carlos.casemgmt.web.CaseManagementEntryController;
import io.github.carlos_emr.carlos.casemgmt.web.CaseManagementViewController;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020Dao;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.documentManager.PdfPreviewCapabilityService;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.documentManager.actions.DmsInboxManageController;
import io.github.carlos_emr.carlos.documentManager.actions.DocumentPreviewController;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayContactsController;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayDxController;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayMsgController;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayPregnancyController;
import io.github.carlos_emr.carlos.event.EventService;
import io.github.carlos_emr.carlos.form.BCAR2020FormSaveService;
import io.github.carlos_emr.carlos.form.FrmBCAR2020Controller;
import io.github.carlos_emr.carlos.login.Login2Action;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.FormsManager;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.MfaManager;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.managers.UserSessionManager;
import io.github.carlos_emr.carlos.messenger.pageUtil.MsgDisplayMessagesController;
import io.github.carlos_emr.carlos.prescript.gate.ViewAddRxCommentController;
import io.github.carlos_emr.carlos.prevention.pageUtil.AddPreventionController;
import io.github.carlos_emr.carlos.report.pageUtil.PrintAppointmentReceiptController;
import io.github.carlos_emr.carlos.schedule.web.ScheduleDateSaveController;
import io.github.carlos_emr.carlos.security.AccountAccessRevocationService;
import io.github.carlos_emr.carlos.security.MfaController;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.tickler.TicklerData;
import io.github.carlos_emr.carlos.tickler.pageUtil.AddTicklerController;
import io.github.carlos_emr.carlos.tickler.pageUtil.DbTicklerMainController;
import io.github.carlos_emr.carlos.tickler.pageUtil.EditTicklerController;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.aopalliance.intercept.MethodInterceptor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.support.GenericWebApplicationContext;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/**
 * Verifies Spring {@code @Service} scanning for {@link AppointmentStatusMgrImpl}, test-context
 * bean wiring, and how controllers are built across the live Spring context.
 *
 * @since 2026-12-04
 */
@DisplayName("Issue #3043 Spring lifecycle integration tests")
@Tag("integration")
@Tag("struts")
@Isolated("Temporarily configures the legacy SpringUtils bean factory")
class Consolidated3043SpringLifecycleIntegrationTest extends CarlosWebTestBase {

    @Test
    void shouldDiscoverAppointmentStatusMgrImpl_viaSpringComponentScan() {
        try (AnnotationConfigApplicationContext scanContext = new AnnotationConfigApplicationContext()) {
            scanContext.scan("io.github.carlos_emr.carlos.appt.status.service.impl");
            scanContext.refresh();

            AppointmentStatusMgr discovered = scanContext.getBean(AppointmentStatusMgr.class);
            assertThat(discovered).isInstanceOf(AppointmentStatusMgrImpl.class);
        }

        AppointmentStatusMgr contextBean = applicationContext.getBean(AppointmentStatusMgr.class);
        AppointmentStatusMgr springUtilsBean = SpringUtils.getBean(AppointmentStatusMgr.class);
        assertThat(contextBean).isInstanceOf(AppointmentStatusMgrImpl.class);
        assertThat(springUtilsBean).isSameAs(contextBean);

        AppointmentStatusController action = new AppointmentStatusController();
        assertThat(action.getApptStatusMgr()).isSameAs(contextBean);
    }

    @Test
    void shouldFailToBuildAppointmentStatusAction_whenConfiguredServiceCannotBeCreated() {
        try (GenericApplicationContext brokenContext = new GenericApplicationContext()) {
            brokenContext.registerBean("securityInfoManager", SecurityInfoManager.class, () -> mockSecurityInfoManager);
            brokenContext.registerBean("appointmentStatusMgr", AppointmentStatusMgr.class, () -> {
                throw new IllegalStateException("Appointment status service initialization failed");
            }, definition -> definition.setLazyInit(true));
            brokenContext.refresh();

            var originalBeanFactory = SpringUtils.getBeanFactory();
            ReflectionTestUtils.setField(SpringUtils.class, "beanFactory", brokenContext.getBeanFactory());
            try {
                assertThatThrownBy(AppointmentStatusController::new)
                        .isInstanceOf(BeanCreationException.class)
                        .hasRootCauseMessage("Appointment status service initialization failed");
                try (GenericWebApplicationContext pages = PageServletFixture.createContext(
                        new MockServletContext(), brokenContext, List.of(AppointmentStatusController.class))) {
                    assertThatThrownBy(() -> pages.getBean(AppointmentStatusController.class))
                            .hasRootCauseMessage("Appointment status service initialization failed");
                }
            } finally {
                ReflectionTestUtils.setField(SpringUtils.class, "beanFactory", originalBeanFactory);
            }
        }
    }

    @Test
    void shouldAskSecurityAboutTheUserOfEachRequest_whenTwoUsersOpenTheSamePage() throws Exception {
        List<LoggedInInfo> privilegeChecks = new ArrayList<>();
        ProxyFactory securityProxy = new ProxyFactory();
        securityProxy.setInterfaces(SecurityInfoManager.class);
        securityProxy.setTarget(mockSecurityInfoManager);
        securityProxy.addAdvice((MethodInterceptor) invocation -> {
            if ("hasPrivilege".equals(invocation.getMethod().getName())) {
                privilegeChecks.add((LoggedInInfo) invocation.getArguments()[0]);
            }
            return invocation.proceed();
        });
        replaceSpringUtilsBean(SecurityInfoManager.class, (SecurityInfoManager) securityProxy.getProxy());
        LoggedInInfo firstUser = mock(LoggedInInfo.class);
        LoggedInInfo secondUser = mock(LoggedInInfo.class);

        try (PageServletFixture pages = new PageServletFixture(applicationContext, AddTicklerController.class)) {
            for (LoggedInInfo user : List.of(firstUser, secondUser)) {
                MockHttpServletRequest request = pages.request("POST", "/tickler/AddTickler");
                LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
                assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/close.html");
            }
        }

        assertThat(privilegeChecks).containsExactly(firstUser, secondUser);
    }

    @Test
    void shouldInstantiateMigratedActionsWithNoArgConstructors_againstSpringContext() {
        // test-context-full.xml scans @Repository DAOs and explicitly defines core managers;
        // register optional service/non-@Repository helpers omitted from the shared test context
        // and bind PMmodule SecUserRoleDao to its real Spring bean (pmSecUserRoleDao).
        replaceSpringUtilsBean(SecUserRoleDao.class, applicationContext.getBean("pmSecUserRoleDao", SecUserRoleDao.class));
        replaceSpringUtilsBean(TicklerAttachmentService.class, mock(TicklerAttachmentService.class));
        replaceSpringUtilsBean(ScheduleManager.class, mock(ScheduleManager.class));
        replaceSpringUtilsBean(EventService.class, mock(EventService.class));
        replaceSpringUtilsBean(NoteService.class, mock(NoteService.class));
        replaceSpringUtilsBean(ClientImageManager.class, mock(ClientImageManager.class));
        replaceSpringUtilsBean(ProviderManager.class, mock(ProviderManager.class));
        replaceSpringUtilsBean(MessagingManager.class, mock(MessagingManager.class));
        replaceSpringUtilsBean(BCAR2020FormSaveService.class, mock(BCAR2020FormSaveService.class));
        replaceSpringUtilsBean(FormBCAR2020Dao.class, mock(FormBCAR2020Dao.class));
        replaceSpringUtilsBean(SecurityManager.class, mock(SecurityManager.class));
        replaceSpringUtilsBean(UserSessionManager.class, mock(UserSessionManager.class));
        replaceSpringUtilsBean(MfaManager.class, mock(MfaManager.class));
        replaceSpringUtilsBean(AccountAccessRevocationService.class, mock(AccountAccessRevocationService.class));
        replaceSpringUtilsBean(BillingFormConfigurationService.class, mock(BillingFormConfigurationService.class));
        replaceSpringUtilsBean(DemographicProviderReassignmentService.class, mock(DemographicProviderReassignmentService.class));
        replaceSpringUtilsBean(DocumentAttachmentManager.class, mock(DocumentAttachmentManager.class));
        replaceSpringUtilsBean(EFormRenderApprovalService.class, mock(EFormRenderApprovalService.class));
        replaceSpringUtilsBean(PdfPreviewCapabilityService.class, mock(PdfPreviewCapabilityService.class));
        replaceSpringUtilsBean(FormsManager.class, mock(FormsManager.class));
        replaceSpringUtilsBean(ConsultationManager.class, mock(ConsultationManager.class));

        assertThat(SpringUtils.getBean(SecurityInfoManager.class)).isNotNull();
        assertThat(SpringUtils.getBean(TicklerManager.class)).isNotNull();

        assertThat(new AddTicklerController()).isNotNull();
        assertThat(new DbTicklerMainController()).isNotNull();
        assertThat(new EditTicklerController()).isNotNull();
        assertThat(new TicklerData()).isNotNull();
        assertThat(new UnLockController()).isNotNull();
        assertThat(new ManageFlowsheetsController()).isNotNull();
        assertThat(new AppointmentCutRecordController()).isNotNull();
        assertThat(new AppointmentDeleteRecordController()).isNotNull();
        assertThat(new AppointmentUpdateRecordController()).isNotNull();
        assertThat(new ScheduleDateSaveController()).isNotNull();
        assertThat(new PrintAppointmentReceiptController()).isNotNull();
        assertThat(new ManageBillingFormServiceController()).isNotNull();
        assertThat(new ManageCssController()).isNotNull();
        assertThat(new CaseManagementViewController()).isNotNull();
        assertThat(new CaseManagementEntryController()).isNotNull();
        assertThat(new DmsInboxManageController()).isNotNull();
        assertThat(new DocumentPreviewController()).isNotNull();
        assertThat(new EctDisplayContactsController()).isNotNull();
        assertThat(new EctDisplayDxController()).isNotNull();
        assertThat(new EctDisplayMsgController()).isNotNull();
        assertThat(new EctDisplayPregnancyController()).isNotNull();
        assertThat(new FrmBCAR2020Controller()).isNotNull();
        assertThat(new Login2Action()).isNotNull();
        assertThat(new MfaController()).isNotNull();
        assertThat(new MsgDisplayMessagesController()).isNotNull();
        assertThat(new ViewAddRxCommentController()).isNotNull();
        assertThat(new AddPreventionController()).isNotNull();
    }
}
