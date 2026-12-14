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

import io.github.carlos_emr.carlos.appt.status.service.AppointmentStatusMgr;
import io.github.carlos_emr.carlos.appt.status.service.impl.AppointmentStatusMgrImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Controller;
import org.springframework.stereotype.Service;

import java.io.Serializable;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Structural regression verification for issue #3043 (migrating legacy {@code *2Action},
 * {@link io.github.carlos_emr.carlos.messenger.tld.MsgNewMessageTag},
 * {@link io.github.carlos_emr.carlos.tickler.TicklerData}, and encounter display helper
 * {@code SpringUtils.getBean} field shims to constructor injection).
 *
 * @since 2026-12-04
 */
@DisplayName("Issue #3043 consolidated field-shim structural regression tests")
@Tag("unit")
@Tag("fast")
class Consolidated3043FieldShimRegressionUnitTest {

    static final List<String> MIGRATED_CLASS_NAMES = List.of(
            "io.github.carlos_emr.carlos.admin.web.AdminSaveMyGroup2Action",
            "io.github.carlos_emr.carlos.admin.web.AuditLogPurge2Action",
            "io.github.carlos_emr.carlos.admin.web.BillingSettings2Action",
            "io.github.carlos_emr.carlos.admin.web.DemographicMergeRecord2Action",
            "io.github.carlos_emr.carlos.admin.web.FixRolesOnNotes2Action",
            "io.github.carlos_emr.carlos.admin.web.GroupNoAcl2Action",
            "io.github.carlos_emr.carlos.admin.web.LogReport2Action",
            "io.github.carlos_emr.carlos.admin.web.LotNrAddRecord2Action",
            "io.github.carlos_emr.carlos.admin.web.LotNrDeleteRecord2Action",
            "io.github.carlos_emr.carlos.admin.web.LotNrSearchResults2Action",
            "io.github.carlos_emr.carlos.admin.web.ManageFlowsheets2Action",
            "io.github.carlos_emr.carlos.admin.web.ManageFlowsheetsUpload2Action",
            "io.github.carlos_emr.carlos.admin.web.ProviderAddARecord2Action",
            "io.github.carlos_emr.carlos.admin.web.ProviderAddRole2Action",
            "io.github.carlos_emr.carlos.admin.web.ProviderPrivilege2Action",
            "io.github.carlos_emr.carlos.admin.web.ProviderRole2Action",
            "io.github.carlos_emr.carlos.admin.web.ProviderTemplate2Action",
            "io.github.carlos_emr.carlos.admin.web.ProviderUpdate2Action",
            "io.github.carlos_emr.carlos.admin.web.ResourceBaseUrl2Action",
            "io.github.carlos_emr.carlos.admin.web.SecuritySearchResults2Action",
            "io.github.carlos_emr.carlos.admin.web.UnLock2Action",
            "io.github.carlos_emr.carlos.admin.web.UpdateDemographicProvider2Action",
            "io.github.carlos_emr.carlos.appointment.gate.ViewAppointment2Action",
            "io.github.carlos_emr.carlos.appointment.gate.ViewAppointmentSelfPost2Action",
            "io.github.carlos_emr.carlos.appointment.gate.ViewAppointmentWrite2Action",
            "io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentAddRecord2Action",
            "io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentCutRecord2Action",
            "io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentDeleteRecord2Action",
            "io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentUpdateRecord2Action",
            "io.github.carlos_emr.carlos.appt.status.web.AppointmentStatus2Action",
            "io.github.carlos_emr.carlos.appt.web.AppointmentType2Action",
            "io.github.carlos_emr.carlos.billing.CA.ON.util.DisplayInvoiceLogo2Action",
            "io.github.carlos_emr.carlos.billings.ca.on.web.InrBillingRecordUpdate2Action",
            "io.github.carlos_emr.carlos.billings.ca.on.web.ManageBillingFormAdd2Action",
            "io.github.carlos_emr.carlos.billings.ca.on.web.ManageBillingFormBillTypeSave2Action",
            "io.github.carlos_emr.carlos.billings.ca.on.web.ManageBillingFormDelete2Action",
            "io.github.carlos_emr.carlos.billings.ca.on.web.ManageBillingFormDiag2Action",
            "io.github.carlos_emr.carlos.billings.ca.on.web.ManageBillingFormPremium2Action",
            "io.github.carlos_emr.carlos.billings.ca.on.web.ManageBillingFormPremiumDelete2Action",
            "io.github.carlos_emr.carlos.billings.ca.on.web.ManageBillingFormService2Action",
            "io.github.carlos_emr.carlos.billings.ca.on.web.ManageBillingLocationSave2Action",
            "io.github.carlos_emr.carlos.billings.ca.on.web.ManageCss2Action",
            "io.github.carlos_emr.carlos.billings.ca.on.web.MoveMohFiles2Action",
            "io.github.carlos_emr.carlos.casemgmt.web.CaseManagementEntry2Action",
            "io.github.carlos_emr.carlos.casemgmt.web.CaseManagementView2Action",
            "io.github.carlos_emr.carlos.documentManager.actions.AddEditDocument2Action",
            "io.github.carlos_emr.carlos.documentManager.actions.AddEditHtml2Action",
            "io.github.carlos_emr.carlos.documentManager.actions.CombinePDF2Action",
            "io.github.carlos_emr.carlos.documentManager.actions.DmsInboxManage2Action",
            "io.github.carlos_emr.carlos.documentManager.actions.DocumentPreview2Action",
            "io.github.carlos_emr.carlos.documentManager.actions.DocumentUpload2Action",
            "io.github.carlos_emr.carlos.documentManager.actions.FaxDocument2Action",
            "io.github.carlos_emr.carlos.documentManager.actions.ManageDocument2Action",
            "io.github.carlos_emr.carlos.documentManager.actions.SplitDocument2Action",
            "io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayAction",
            "io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayContacts2Action",
            "io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayDx2Action",
            "io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayDxAction",
            "io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayEconsult2Action",
            "io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayHRM2Action",
            "io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayMeasurements2Action",
            "io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayMsg2Action",
            "io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayPregnancy2Action",
            "io.github.carlos_emr.carlos.form.FrmBCAR20202Action",
            "io.github.carlos_emr.carlos.form.pageUtil.FrmFormRHPrevention2Action",
            "io.github.carlos_emr.carlos.integration.dhir.SubmitImmunization2Action",
            "io.github.carlos_emr.carlos.login.Login2Action",
            "io.github.carlos_emr.carlos.messenger.config.pageUtil.MsgMessengerAdmin2Action",
            "io.github.carlos_emr.carlos.messenger.config.pageUtil.MsgMessengerCreateGroup2Action",
            "io.github.carlos_emr.carlos.messenger.gate.ViewAttachmentFrameset2Action",
            "io.github.carlos_emr.carlos.messenger.pageUtil.ImportDemographic2Action",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgAdjustAttachments2Action",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgClearMessage2Action",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgCreateMessage2Action",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgDisplayDemographicMessages2Action",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgDisplayMessages2Action",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgHandleMessages2Action",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgPreviewPDF2Action",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgReDisplayMessages2Action",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgSendDemographicMessage2Action",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgTransferPostItems2Action",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgTransferSelectItems2Action",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgViewAttachment2Action",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgViewCreateMessage2Action",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgViewMessage2Action",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgViewMessageByPosition2Action",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgViewPDF2Action",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgViewPDFAttachment2Action",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgWriteToEncounter2Action",
            "io.github.carlos_emr.carlos.messenger.tld.MsgNewMessageTag",
            "io.github.carlos_emr.carlos.prescript.gate.ViewAddRxComment2Action",
            "io.github.carlos_emr.carlos.prescript.gate.ViewChartDrugProfile2Action",
            "io.github.carlos_emr.carlos.prescript.gate.ViewCompleteMedRec2Action",
            "io.github.carlos_emr.carlos.prescript.gate.ViewDisplayMedHistory2Action",
            "io.github.carlos_emr.carlos.prescript.gate.ViewDisplayRxRecord2Action",
            "io.github.carlos_emr.carlos.prescript.gate.ViewDrugPrice2Action",
            "io.github.carlos_emr.carlos.prescript.gate.ViewEditFavorites2Action",
            "io.github.carlos_emr.carlos.prescript.gate.ViewInteractionDisplay2Action",
            "io.github.carlos_emr.carlos.prescript.gate.ViewLimitedUseCode2Action",
            "io.github.carlos_emr.carlos.prescript.gate.ViewListDrugs2Action",
            "io.github.carlos_emr.carlos.prescript.gate.ViewManagePharmacy22Action",
            "io.github.carlos_emr.carlos.prescript.gate.ViewPreview22Action",
            "io.github.carlos_emr.carlos.prescript.gate.ViewPrint2Action",
            "io.github.carlos_emr.carlos.prescript.gate.ViewPrintDrugProfile22Action",
            "io.github.carlos_emr.carlos.prescript.gate.ViewRenalDosing2Action",
            "io.github.carlos_emr.carlos.prescript.gate.ViewSetDefaultAddr2Action",
            "io.github.carlos_emr.carlos.prescript.gate.ViewShowPreviousPrints2Action",
            "io.github.carlos_emr.carlos.prescript.gate.ViewSideLinksEditFavorites22Action",
            "io.github.carlos_emr.carlos.prescript.gate.ViewSideLinksNoEditFavorites22Action",
            "io.github.carlos_emr.carlos.prescript.gate.ViewSideLinksNoEditFavorites2Action",
            "io.github.carlos_emr.carlos.prescript.gate.ViewStaticScript2Action",
            "io.github.carlos_emr.carlos.prescript.gate.ViewTopLinks2Action",
            "io.github.carlos_emr.carlos.prescript.gate.ViewUpdateForm2Action",
            "io.github.carlos_emr.carlos.prescript.gate.ViewUpdateHiddenResources2Action",
            "io.github.carlos_emr.carlos.prescript.gate.ViewViewPharmacy2Action",
            "io.github.carlos_emr.carlos.prevention.gate.AbstractPreventionGate2Action",
            "io.github.carlos_emr.carlos.prevention.pageUtil.AddPrevention2Action",
            "io.github.carlos_emr.carlos.prevention.pageUtil.PreventionReport2Action",
            "io.github.carlos_emr.carlos.prevention.web.VaccineCatalogue2Action",
            "io.github.carlos_emr.carlos.provider.web.DisplayPersonalInfoAppointment2Action",
            "io.github.carlos_emr.carlos.report.pageUtil.PrintAppointmentReceipt2Action",
            "io.github.carlos_emr.carlos.schedule.web.ScheduleCreateDate2Action",
            "io.github.carlos_emr.carlos.schedule.web.ScheduleDateFinal2Action",
            "io.github.carlos_emr.carlos.schedule.web.ScheduleDatePopup2Action",
            "io.github.carlos_emr.carlos.schedule.web.ScheduleDateSave2Action",
            "io.github.carlos_emr.carlos.schedule.web.ScheduleDisplayTemplate2Action",
            "io.github.carlos_emr.carlos.schedule.web.ScheduleEditTemplate2Action",
            "io.github.carlos_emr.carlos.schedule.web.ScheduleFlipView2Action",
            "io.github.carlos_emr.carlos.schedule.web.ScheduleHolidaySetting2Action",
            "io.github.carlos_emr.carlos.schedule.web.ScheduleTemplateApplying2Action",
            "io.github.carlos_emr.carlos.schedule.web.ScheduleTemplateCodeSetting2Action",
            "io.github.carlos_emr.carlos.schedule.web.ScheduleTemplateSetting2Action",
            "io.github.carlos_emr.carlos.security.MfaActions2Action",
            "io.github.carlos_emr.carlos.tickler.TicklerData",
            "io.github.carlos_emr.carlos.tickler.gate.ViewAddTickler2Action",
            "io.github.carlos_emr.carlos.tickler.gate.ViewIndex2Action",
            "io.github.carlos_emr.carlos.tickler.gate.ViewTicklerDemoMain2Action",
            "io.github.carlos_emr.carlos.tickler.gate.ViewTicklerEdit2Action",
            "io.github.carlos_emr.carlos.tickler.gate.ViewTicklerMain2Action",
            "io.github.carlos_emr.carlos.tickler.gate.ViewTicklerSuggestedText2Action",
            "io.github.carlos_emr.carlos.tickler.pageUtil.AddTickler2Action",
            "io.github.carlos_emr.carlos.tickler.pageUtil.DbTicklerAdd2Action",
            "io.github.carlos_emr.carlos.tickler.pageUtil.DbTicklerDemoMain2Action",
            "io.github.carlos_emr.carlos.tickler.pageUtil.DbTicklerMain2Action",
            "io.github.carlos_emr.carlos.tickler.pageUtil.EditTickler2Action",
            "io.github.carlos_emr.carlos.tickler.pageUtil.TicklerList2Action"
    );

    @Test
    void shouldHaveNoStaticCollaboratorFields_acrossMigratedClasses() throws Exception {
        assertThat(MIGRATED_CLASS_NAMES).hasSize(146);
        List<String> violations = new ArrayList<>();
        for (String className : MIGRATED_CLASS_NAMES) {
            Class<?> clazz = Class.forName(className);
            for (Field field : clazz.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) && isCollaboratorType(field.getType())) {
                    violations.add(className + "#" + field.getName() + ":" + field.getType().getSimpleName());
                }
            }
        }
        assertThat(violations).isEmpty();
    }

    @Test
    void shouldDeclareTransientCollaboratorFields_acrossMigratedClasses() throws Exception {
        List<String> violations = new ArrayList<>();
        for (String className : MIGRATED_CLASS_NAMES) {
            Class<?> clazz = Class.forName(className);
            if (!Serializable.class.isAssignableFrom(clazz)) {
                continue;
            }
            Constructor<?> parameterized = findParameterizedConstructor(clazz);
            for (Class<?> paramType : parameterized.getParameterTypes()) {
                Field field = findDeclaredCollaboratorField(clazz, paramType);
                if (field == null) {
                    violations.add(className + " missing collaborator field for " + paramType.getName());
                } else if (!Modifier.isTransient(field.getModifiers())) {
                    violations.add(className + "#" + field.getName() + " is missing transient modifier");
                }
            }
        }
        assertThat(violations).isEmpty();
    }

    @Test
    void shouldDeclareExpectedConstructors_acrossMigratedClasses() throws Exception {
        List<String> violations = new ArrayList<>();
        for (String className : MIGRATED_CLASS_NAMES) {
            Class<?> clazz = Class.forName(className);
            boolean expectProtected = Modifier.isAbstract(clazz.getModifiers());
            Constructor<?>[] ctors = clazz.getDeclaredConstructors();
            long noArgCount = Arrays.stream(ctors)
                    .filter(c -> c.getParameterCount() == 0)
                    .filter(c -> expectProtected ? Modifier.isProtected(c.getModifiers()) : Modifier.isPublic(c.getModifiers()))
                    .count();
            long parameterizedCount = Arrays.stream(ctors)
                    .filter(Consolidated3043FieldShimRegressionUnitTest::isInjectionConstructor)
                    .count();
            if (noArgCount != 1) {
                violations.add(className + " expected 1 no-arg constructor, found " + noArgCount);
            }
            if (parameterizedCount != 1) {
                violations.add(className + " expected 1 parameterized constructor, found " + parameterizedCount);
            }
        }
        assertThat(violations).isEmpty();
    }

    @Test
    void shouldAnnotateAppointmentStatusMgrImpl_withSpringService() {
        assertThat(AppointmentStatusMgr.class.isAssignableFrom(AppointmentStatusMgrImpl.class)).isTrue();
        assertThat(AppointmentStatusMgrImpl.class.isAnnotationPresent(Service.class)).isTrue();
    }

    @Test
    void shouldNotAnnotateClassMappedStrutsActions_withSpringComponent() throws Exception {
        List<String> annotated = new ArrayList<>();
        for (String className : MIGRATED_CLASS_NAMES) {
            if (!className.endsWith("2Action")) {
                continue;
            }
            Class<?> clazz = Class.forName(className);
            if (clazz.isAnnotationPresent(Component.class)
                    || clazz.isAnnotationPresent(Service.class)
                    || clazz.isAnnotationPresent(Controller.class)) {
                annotated.add(className);
            }
        }
        assertThat(annotated).isEmpty();
    }

    private static boolean isInjectionConstructor(Constructor<?> constructor) {
        // Compatibility constructors can still be called by previously compiled clients.
        // Only the current explicit injection constructor must bind every supplied collaborator.
        boolean visible = Modifier.isAbstract(constructor.getDeclaringClass().getModifiers())
                ? Modifier.isProtected(constructor.getModifiers()) : Modifier.isPublic(constructor.getModifiers());
        return visible && constructor.getParameterCount() > 0 && !constructor.isAnnotationPresent(Deprecated.class);
    }

    static Constructor<?> findParameterizedConstructor(Class<?> clazz) {
        return Arrays.stream(clazz.getDeclaredConstructors())
                .filter(Consolidated3043FieldShimRegressionUnitTest::isInjectionConstructor)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing parameterized constructor on " + clazz.getName()));
    }

    static Field findDeclaredCollaboratorField(Class<?> clazz, Class<?> paramType) {
        Class<?> current = clazz;
        while (current != null && current != Object.class) {
            for (Field field : current.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers()) && field.getType().equals(paramType)) {
                    return field;
                }
            }
            current = current.getSuperclass();
        }
        return null;
    }

    private static boolean isCollaboratorType(Class<?> type) {
        String pkg = type.getPackageName();
        String name = type.getSimpleName();
        if (!pkg.startsWith("io.github.carlos_emr.carlos.")) {
            return false;
        }
        return name.endsWith("Dao")
                || name.endsWith("DAO")
                || name.endsWith("Manager")
                || name.endsWith("Mgr")
                || name.endsWith("Service")
                || type.equals(AppointmentStatusMgr.class);
    }
}
