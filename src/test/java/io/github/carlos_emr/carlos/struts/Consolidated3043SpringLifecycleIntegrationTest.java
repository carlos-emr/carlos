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

import io.github.carlos_emr.carlos.admin.web.ManageFlowsheetsController;
import io.github.carlos_emr.carlos.admin.web.UnLockController;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentCutRecordController;
import io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentDeleteRecordController;
import io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentUpdateRecordController;
import io.github.carlos_emr.carlos.appt.status.service.AppointmentStatusMgr;
import io.github.carlos_emr.carlos.appt.status.service.impl.AppointmentStatusMgrImpl;
import io.github.carlos_emr.carlos.appt.status.web.AppointmentStatusController;
import io.github.carlos_emr.carlos.billings.ca.on.web.ManageBillingFormServiceController;
import io.github.carlos_emr.carlos.billings.ca.on.web.ManageCssController;
import io.github.carlos_emr.carlos.casemgmt.web.CaseManagementEntryController;
import io.github.carlos_emr.carlos.casemgmt.web.CaseManagementViewController;
import io.github.carlos_emr.carlos.documentManager.actions.DmsInboxManageController;
import io.github.carlos_emr.carlos.documentManager.actions.DocumentPreviewController;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayContactsController;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayDxController;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayMsgController;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayPregnancyController;
import io.github.carlos_emr.carlos.form.FrmBCAR2020Controller;
import io.github.carlos_emr.carlos.login.Login2Action;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.messenger.pageUtil.MsgDisplayMessagesController;
import io.github.carlos_emr.carlos.prescript.gate.ViewAddRxCommentController;
import io.github.carlos_emr.carlos.prevention.pageUtil.AddPreventionController;
import io.github.carlos_emr.carlos.report.pageUtil.PrintAppointmentReceiptController;
import io.github.carlos_emr.carlos.schedule.web.ScheduleDateSaveController;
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
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.context.support.GenericWebApplicationContext;

import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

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

        AppointmentStatusController action = newController(AppointmentStatusController.class);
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

            try (GenericWebApplicationContext pages = PageServletFixture.createContext(
                    new MockServletContext(), brokenContext, List.of(AppointmentStatusController.class))) {
                assertThatThrownBy(() -> pages.getBean(AppointmentStatusController.class))
                        .isInstanceOf(BeanCreationException.class)
                        .hasRootCauseMessage("Appointment status service initialization failed");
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
    void shouldBuildMigratedControllers_againstSpringContext() {
        assertThat(new TicklerData()).isNotNull();
        List<Class<?>> controllers = List.of(
                AddTicklerController.class, DbTicklerMainController.class, EditTicklerController.class,
                UnLockController.class, ManageFlowsheetsController.class, AppointmentCutRecordController.class,
                AppointmentDeleteRecordController.class, AppointmentUpdateRecordController.class,
                ScheduleDateSaveController.class, PrintAppointmentReceiptController.class,
                ManageBillingFormServiceController.class, ManageCssController.class, CaseManagementViewController.class,
                CaseManagementEntryController.class, DmsInboxManageController.class, DocumentPreviewController.class,
                EctDisplayContactsController.class, EctDisplayDxController.class, EctDisplayMsgController.class,
                EctDisplayPregnancyController.class, FrmBCAR2020Controller.class, Login2Action.class,
                MfaController.class, MsgDisplayMessagesController.class, ViewAddRxCommentController.class,
                AddPreventionController.class);
        try (var beans = new GenericApplicationContext(applicationContext)) {
            // test-context-full.xml scans @Repository DAOs and defines the core managers; a service that it leaves out, or a DAO
            // that it has under two names, is a mock here. PageControllerWiringUnitTest checks the beans of the application.
            controllers.stream().flatMap(controller -> Stream.of(controller.getConstructors()[0].getParameters()))
                    .filter(parameter -> parameter.getType() != ObjectProvider.class && !hasItsBean(parameter))
                    .forEach(parameter -> registerMockBean(beans, parameter.getType(), parameter.getAnnotation(Qualifier.class)));
            beans.refresh();
            try (GenericWebApplicationContext pages =
                    PageServletFixture.createContext(new MockServletContext(), beans, controllers)) {
                assertThat(controllers).allSatisfy(controller -> assertThat(pages.getBean(controller)).isNotNull());
            }
        }
    }

    /** Whether the test context has the bean of this parameter: the one it names, or the only one of its type. */
    private boolean hasItsBean(Parameter parameter) {
        Qualifier wanted = parameter.getAnnotation(Qualifier.class);
        return wanted == null ? applicationContext.getBeanNamesForType(parameter.getType()).length == 1
                : applicationContext.containsBean(wanted.value());
    }

    /** One mock for each type, and one more for each name that a parameter asks for. */
    private static <T> void registerMockBean(GenericApplicationContext beans, Class<T> type, Qualifier wanted) {
        if (wanted != null) {
            registerMockBean(beans, type, null);
        }
        String name = wanted == null ? type.getName() : wanted.value();
        if (!beans.containsBeanDefinition(name)) {
            beans.registerBean(name, type, () -> mock(type), definition -> definition.setPrimary(wanted == null));
        }
    }
}
