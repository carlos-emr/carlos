/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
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
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayContacts2Action;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayDx2Action;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayMsg2Action;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayPregnancy2Action;
import io.github.carlos_emr.carlos.event.EventService;
import io.github.carlos_emr.carlos.form.BCAR2020FormSaveService;
import io.github.carlos_emr.carlos.form.FrmBCAR20202Action;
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
import io.github.carlos_emr.carlos.messenger.pageUtil.MsgDisplayMessages2Action;
import io.github.carlos_emr.carlos.prescript.gate.ViewAddRxComment2Action;
import io.github.carlos_emr.carlos.prevention.pageUtil.AddPrevention2Action;
import io.github.carlos_emr.carlos.report.pageUtil.PrintAppointmentReceipt2Action;
import io.github.carlos_emr.carlos.schedule.web.ScheduleDateSave2Action;
import io.github.carlos_emr.carlos.security.MfaActions2Action;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.tickler.TicklerData;
import io.github.carlos_emr.carlos.tickler.pageUtil.AddTickler2Action;
import io.github.carlos_emr.carlos.tickler.pageUtil.DbTicklerMain2Action;
import io.github.carlos_emr.carlos.tickler.pageUtil.EditTickler2Action;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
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
        replaceSpringUtilsBean(BillingFormConfigurationService.class, mock(BillingFormConfigurationService.class));
        replaceSpringUtilsBean(DemographicProviderReassignmentService.class, mock(DemographicProviderReassignmentService.class));
        replaceSpringUtilsBean(DocumentAttachmentManager.class, mock(DocumentAttachmentManager.class));
        replaceSpringUtilsBean(EFormRenderApprovalService.class, mock(EFormRenderApprovalService.class));
        replaceSpringUtilsBean(PdfPreviewCapabilityService.class, mock(PdfPreviewCapabilityService.class));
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
