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
import io.github.carlos_emr.carlos.admin.web.ManageFlowsheets2Action;
import io.github.carlos_emr.carlos.admin.web.UnLock2Action;
import io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentCutRecord2Action;
import io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentDeleteRecord2Action;
import io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentUpdateRecord2Action;
import io.github.carlos_emr.carlos.appt.status.service.AppointmentStatusMgr;
import io.github.carlos_emr.carlos.appt.status.service.impl.AppointmentStatusMgrImpl;
import io.github.carlos_emr.carlos.appt.status.web.AppointmentStatus2Action;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFormConfigurationService;
import io.github.carlos_emr.carlos.billings.ca.on.web.ManageBillingFormService2Action;
import io.github.carlos_emr.carlos.billings.ca.on.web.ManageCss2Action;
import io.github.carlos_emr.carlos.casemgmt.service.ClientImageManager;
import io.github.carlos_emr.carlos.casemgmt.service.NoteService;
import io.github.carlos_emr.carlos.casemgmt.web.CaseManagementEntry2Action;
import io.github.carlos_emr.carlos.casemgmt.web.CaseManagementView2Action;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020Dao;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.documentManager.PdfPreviewCapabilityService;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.documentManager.actions.DmsInboxManage2Action;
import io.github.carlos_emr.carlos.documentManager.actions.DocumentPreview2Action;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayContacts2Action;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayDx2Action;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayMsg2Action;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayPregnancy2Action;
import io.github.carlos_emr.carlos.event.EventService;
import io.github.carlos_emr.carlos.form.BCAR2020FormSaveService;
import io.github.carlos_emr.carlos.form.FrmBCAR20202Action;
import io.github.carlos_emr.carlos.login.Login2Action;
import io.github.carlos_emr.carlos.managers.CanadianVaccineCatalogueManager;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.FormsManager;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.MfaManager;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.managers.UserSessionManager;
import io.github.carlos_emr.carlos.messenger.pageUtil.MsgDisplayMessages2Action;
import io.github.carlos_emr.carlos.prescript.gate.ViewAddRxComment2Action;
import io.github.carlos_emr.carlos.prevention.pageUtil.AddPrevention2Action;
import io.github.carlos_emr.carlos.report.pageUtil.PrintAppointmentReceipt2Action;
import io.github.carlos_emr.carlos.schedule.web.ScheduleDateSave2Action;
import io.github.carlos_emr.carlos.security.AccountAccessRevocationService;
import io.github.carlos_emr.carlos.security.MfaActions2Action;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.tickler.TicklerData;
import io.github.carlos_emr.carlos.tickler.pageUtil.AddTickler2Action;
import io.github.carlos_emr.carlos.tickler.pageUtil.DbTicklerMain2Action;
import io.github.carlos_emr.carlos.tickler.pageUtil.EditTickler2Action;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.aopalliance.intercept.MethodInterceptor;
import org.apache.struts2.ActionContext;
import org.apache.struts2.spring.StrutsSpringObjectFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathFactory;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/**
 * Verifies Spring {@code @Service} scanning for {@link AppointmentStatusMgrImpl}, test-context
 * bean wiring, and no-arg Struts action instantiation across the live Spring context.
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

        AppointmentStatus2Action action = new AppointmentStatus2Action();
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
                StrutsSpringObjectFactory factory = new StrutsSpringObjectFactory();
                factory.setApplicationContext(brokenContext);
                assertThatThrownBy(AppointmentStatus2Action::new)
                        .isInstanceOf(BeanCreationException.class)
                        .hasRootCauseMessage("Appointment status service initialization failed");
                assertThatThrownBy(() -> factory.buildBean(AppointmentStatus2Action.class.getName(), Map.of(), true))
                        .hasRootCauseMessage("Appointment status service initialization failed");
            } finally {
                ReflectionTestUtils.setField(SpringUtils.class, "beanFactory", originalBeanFactory);
            }
        }
    }

    @Test
    void shouldBuildSeparateMappedTicklerActions_andInvokeAdvisedSecurityForEachRequest() throws Exception {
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

        String actionClass = mappedTicklerActionClassName();
        StrutsSpringObjectFactory factory = new StrutsSpringObjectFactory();
        factory.setApplicationContext(applicationContext);
        LoggedInInfo firstUser = mock(LoggedInInfo.class);
        LoggedInInfo secondUser = mock(LoggedInInfo.class);
        ActionContext firstContext = ticklerRequestContext(firstUser);
        ActionContext secondContext = ticklerRequestContext(secondUser);

        firstContext.bind();
        Object firstAction = factory.buildBean(actionClass, Map.of(), true);
        secondContext.bind();
        Object secondAction = factory.buildBean(actionClass, Map.of(), true);
        assertThat(firstAction).isInstanceOf(AddTickler2Action.class).isNotSameAs(secondAction);
        assertThat(secondAction).isInstanceOf(AddTickler2Action.class);

        firstContext.bind();
        assertThat(((AddTickler2Action) firstAction).execute()).isEqualTo("close");
        secondContext.bind();
        assertThat(((AddTickler2Action) secondAction).execute()).isEqualTo("close");
        assertThat(privilegeChecks).containsExactly(firstUser, secondUser);
    }

    private static String mappedTicklerActionClassName() throws Exception {
        DocumentBuilderFactory xml = DocumentBuilderFactory.newDefaultInstance();
        xml.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        xml.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        xml.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        var source = Path.of("src/main/webapp/WEB-INF/classes/struts-scheduling.xml");
        var document = xml.newDocumentBuilder().parse(source.toFile());
        return XPathFactory.newDefaultInstance().newXPath()
                .evaluate("string(/struts/package/action[@name='tickler/AddTickler']/@class)", document);
    }

    private static ActionContext ticklerRequestContext(LoggedInInfo loggedInInfo) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/tickler/AddTickler");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        return ActionContext.of()
                .withServletRequest(request)
                .withServletResponse(new MockHttpServletResponse());
    }

    @Test
    void shouldInstantiateMigratedActionsWithNoArgConstructors_againstSpringContext() {
        // test-context-full.xml scans @Repository DAOs and explicitly defines core managers;
        // register optional service/non-@Repository helpers omitted from the shared test context
        // and bind PMmodule SecUserRoleDao to its real Spring bean (pmSecUserRoleDao).
        replaceSpringUtilsBean(SecUserRoleDao.class, applicationContext.getBean("pmSecUserRoleDao", SecUserRoleDao.class));
        replaceSpringUtilsBean(TicklerAttachmentService.class, mock(TicklerAttachmentService.class));
        replaceSpringUtilsBean(CanadianVaccineCatalogueManager.class, mock(CanadianVaccineCatalogueManager.class));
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
        replaceSpringUtilsBean(EchartDisplayPreferenceResolver.class, mock(EchartDisplayPreferenceResolver.class));
        replaceSpringUtilsBean(FormsManager.class, mock(FormsManager.class));
        replaceSpringUtilsBean(ConsultationManager.class, mock(ConsultationManager.class));

        assertThat(SpringUtils.getBean(SecurityInfoManager.class)).isNotNull();
        assertThat(SpringUtils.getBean(TicklerManager.class)).isNotNull();

        assertThat(new AddTickler2Action()).isNotNull();
        assertThat(new DbTicklerMain2Action()).isNotNull();
        assertThat(new EditTickler2Action()).isNotNull();
        assertThat(new TicklerData()).isNotNull();
        assertThat(new UnLock2Action()).isNotNull();
        assertThat(new ManageFlowsheets2Action()).isNotNull();
        assertThat(new AppointmentCutRecord2Action()).isNotNull();
        assertThat(new AppointmentDeleteRecord2Action()).isNotNull();
        assertThat(new AppointmentUpdateRecord2Action()).isNotNull();
        assertThat(new ScheduleDateSave2Action()).isNotNull();
        assertThat(new PrintAppointmentReceipt2Action()).isNotNull();
        assertThat(new ManageBillingFormService2Action()).isNotNull();
        assertThat(new ManageCss2Action()).isNotNull();
        assertThat(new CaseManagementView2Action()).isNotNull();
        assertThat(new CaseManagementEntry2Action()).isNotNull();
        assertThat(new DmsInboxManage2Action()).isNotNull();
        assertThat(new DocumentPreview2Action()).isNotNull();
        assertThat(new EctDisplayContacts2Action()).isNotNull();
        assertThat(new EctDisplayDx2Action()).isNotNull();
        assertThat(new EctDisplayMsg2Action()).isNotNull();
        assertThat(new EctDisplayPregnancy2Action()).isNotNull();
        assertThat(new FrmBCAR20202Action()).isNotNull();
        assertThat(new Login2Action()).isNotNull();
        assertThat(new MfaActions2Action()).isNotNull();
        assertThat(new MsgDisplayMessages2Action()).isNotNull();
        assertThat(new ViewAddRxComment2Action()).isNotNull();
        assertThat(new AddPrevention2Action()).isNotNull();
    }
}
