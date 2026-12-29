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

import io.github.carlos_emr.carlos.app.mvc.PageControllers;
import io.github.carlos_emr.carlos.appt.status.service.AppointmentStatusMgr;
import io.github.carlos_emr.carlos.appt.status.service.impl.AppointmentStatusMgrImpl;
import io.github.carlos_emr.carlos.messenger.tld.MsgNewMessageTag;
import io.github.carlos_emr.carlos.tickler.TicklerData;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Service;

import java.io.Serializable;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Structural regression verification for issue #3043 (migrating legacy {@code *2Action},
 * {@link MsgNewMessageTag},
 * {@link TicklerData}, and encounter display helper
 * {@code SpringUtils.getBean} field shims to constructor injection).
 *
 * @since 2026-12-04
 */
@DisplayName("Issue #3043 consolidated field-shim structural regression tests")
@Tag("unit")
@Tag("fast")
class Consolidated3043FieldShimRegressionUnitTest {

    static final List<String> MIGRATED_CLASS_NAMES = List.of(
            "io.github.carlos_emr.carlos.admin.web.AdminSaveMyGroupController",
            "io.github.carlos_emr.carlos.admin.web.BillingSettingsController",
            "io.github.carlos_emr.carlos.admin.web.DemographicMergeRecordController",
            "io.github.carlos_emr.carlos.admin.web.FixRolesOnNotesController",
            "io.github.carlos_emr.carlos.admin.web.GroupNoAclController",
            "io.github.carlos_emr.carlos.admin.web.LogReportController",
            "io.github.carlos_emr.carlos.admin.web.LotNrAddRecordController",
            "io.github.carlos_emr.carlos.admin.web.LotNrDeleteRecordController",
            "io.github.carlos_emr.carlos.admin.web.LotNrSearchResultsController",
            "io.github.carlos_emr.carlos.admin.web.ManageFlowsheetsController",
            "io.github.carlos_emr.carlos.admin.web.ManageFlowsheetsUploadController",
            "io.github.carlos_emr.carlos.admin.web.ProviderAddARecordController",
            "io.github.carlos_emr.carlos.admin.web.ProviderAddRoleController",
            "io.github.carlos_emr.carlos.admin.web.ProviderPrivilegeController",
            "io.github.carlos_emr.carlos.admin.web.ProviderRoleController",
            "io.github.carlos_emr.carlos.admin.web.ProviderTemplateController",
            "io.github.carlos_emr.carlos.admin.web.ProviderUpdateController",
            "io.github.carlos_emr.carlos.admin.web.ResourceBaseUrlController",
            "io.github.carlos_emr.carlos.admin.web.SecuritySearchResultsController",
            "io.github.carlos_emr.carlos.admin.web.UnLockController",
            "io.github.carlos_emr.carlos.admin.web.UpdateDemographicProviderController",
            "io.github.carlos_emr.carlos.appointment.gate.ViewAppointmentController",
            "io.github.carlos_emr.carlos.appointment.gate.ViewAppointmentSelfPostController",
            "io.github.carlos_emr.carlos.appointment.gate.ViewAppointmentWriteController",
            "io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentAddRecordController",
            "io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentCutRecordController",
            "io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentDeleteRecordController",
            "io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentUpdateRecordController",
            "io.github.carlos_emr.carlos.appt.status.web.AppointmentStatusController",
            "io.github.carlos_emr.carlos.appt.web.AppointmentTypeController",
            "io.github.carlos_emr.carlos.billing.CA.ON.util.DisplayInvoiceLogoController",
            "io.github.carlos_emr.carlos.billings.ca.on.web.InrBillingRecordUpdateController",
            "io.github.carlos_emr.carlos.billings.ca.on.web.ManageBillingFormAddController",
            "io.github.carlos_emr.carlos.billings.ca.on.web.ManageBillingFormBillTypeSaveController",
            "io.github.carlos_emr.carlos.billings.ca.on.web.ManageBillingFormDeleteController",
            "io.github.carlos_emr.carlos.billings.ca.on.web.ManageBillingFormDiagController",
            "io.github.carlos_emr.carlos.billings.ca.on.web.ManageBillingFormPremiumController",
            "io.github.carlos_emr.carlos.billings.ca.on.web.ManageBillingFormPremiumDeleteController",
            "io.github.carlos_emr.carlos.billings.ca.on.web.ManageBillingFormServiceController",
            "io.github.carlos_emr.carlos.billings.ca.on.web.ManageBillingLocationSaveController",
            "io.github.carlos_emr.carlos.billings.ca.on.web.ManageCssController",
            "io.github.carlos_emr.carlos.casemgmt.web.CaseManagementEntryController",
            "io.github.carlos_emr.carlos.casemgmt.web.CaseManagementViewController",
            "io.github.carlos_emr.carlos.documentManager.actions.AddEditDocumentController",
            "io.github.carlos_emr.carlos.documentManager.actions.AddEditHtmlController",
            "io.github.carlos_emr.carlos.documentManager.actions.CombinePDFController",
            "io.github.carlos_emr.carlos.documentManager.actions.DmsInboxManageController",
            "io.github.carlos_emr.carlos.documentManager.actions.DocumentPreviewController",
            "io.github.carlos_emr.carlos.documentManager.actions.FaxDocumentController",
            "io.github.carlos_emr.carlos.documentManager.actions.ManageDocumentController",
            "io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayController",
            "io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayContactsController",
            "io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayDxController",
            "io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayEconsultController",
            "io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayMeasurementsController",
            "io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayMsgController",
            "io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayPregnancyController",
            "io.github.carlos_emr.carlos.form.FrmBCAR2020Controller",
            "io.github.carlos_emr.carlos.form.pageUtil.FrmFormRHPreventionController",
            "io.github.carlos_emr.carlos.integration.dhir.SubmitImmunizationController",
            "io.github.carlos_emr.carlos.login.Login2Action",
            "io.github.carlos_emr.carlos.messenger.config.pageUtil.MsgMessengerAdminController",
            "io.github.carlos_emr.carlos.messenger.config.pageUtil.MsgMessengerCreateGroupController",
            "io.github.carlos_emr.carlos.messenger.gate.ViewAttachmentFramesetController",
            "io.github.carlos_emr.carlos.messenger.pageUtil.ImportDemographicController",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgAdjustAttachmentsController",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgClearMessageController",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgCreateMessageController",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgDisplayDemographicMessagesController",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgDisplayMessagesController",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgHandleMessagesController",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgPreviewPDFController",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgReDisplayMessagesController",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgSendDemographicMessageController",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgTransferPostItemsController",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgTransferSelectItemsController",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgViewAttachmentController",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgViewCreateMessageController",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgViewMessageController",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgViewMessageByPositionController",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgViewPDFController",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgViewPDFAttachmentController",
            "io.github.carlos_emr.carlos.messenger.pageUtil.MsgWriteToEncounterController",
            "io.github.carlos_emr.carlos.messenger.tld.MsgNewMessageTag",
            "io.github.carlos_emr.carlos.prescript.gate.ViewAddRxCommentController",
            "io.github.carlos_emr.carlos.prescript.gate.ViewChartDrugProfileController",
            "io.github.carlos_emr.carlos.prescript.gate.ViewCompleteMedRecController",
            "io.github.carlos_emr.carlos.prescript.gate.ViewDisplayMedHistoryController",
            "io.github.carlos_emr.carlos.prescript.gate.ViewDisplayRxRecordController",
            "io.github.carlos_emr.carlos.prescript.gate.ViewDrugPriceController",
            "io.github.carlos_emr.carlos.prescript.gate.ViewEditFavoritesController",
            "io.github.carlos_emr.carlos.prescript.gate.ViewInteractionDisplayController",
            "io.github.carlos_emr.carlos.prescript.gate.ViewLimitedUseCodeController",
            "io.github.carlos_emr.carlos.prescript.gate.ViewListDrugsController",
            "io.github.carlos_emr.carlos.prescript.gate.ViewManagePharmacy2Controller",
            "io.github.carlos_emr.carlos.prescript.gate.ViewPreview2Controller",
            "io.github.carlos_emr.carlos.prescript.gate.ViewPrintController",
            "io.github.carlos_emr.carlos.prescript.gate.ViewPrintDrugProfile2Controller",
            "io.github.carlos_emr.carlos.prescript.gate.ViewRenalDosingController",
            "io.github.carlos_emr.carlos.prescript.gate.ViewSetDefaultAddrController",
            "io.github.carlos_emr.carlos.prescript.gate.ViewShowPreviousPrintsController",
            "io.github.carlos_emr.carlos.prescript.gate.ViewSideLinksEditFavorites2Controller",
            "io.github.carlos_emr.carlos.prescript.gate.ViewSideLinksNoEditFavorites2Controller",
            "io.github.carlos_emr.carlos.prescript.gate.ViewSideLinksNoEditFavoritesController",
            "io.github.carlos_emr.carlos.prescript.gate.ViewStaticScriptController",
            "io.github.carlos_emr.carlos.prescript.gate.ViewTopLinksController",
            "io.github.carlos_emr.carlos.prescript.gate.ViewUpdateFormController",
            "io.github.carlos_emr.carlos.prescript.gate.ViewUpdateHiddenResourcesController",
            "io.github.carlos_emr.carlos.prescript.gate.ViewViewPharmacyController",
            "io.github.carlos_emr.carlos.prevention.gate.AbstractPreventionGateController",
            "io.github.carlos_emr.carlos.prevention.pageUtil.AddPreventionController",
            "io.github.carlos_emr.carlos.prevention.pageUtil.PreventionReportController",
            "io.github.carlos_emr.carlos.prevention.web.VaccineCatalogueController",
            "io.github.carlos_emr.carlos.provider.web.DisplayPersonalInfoAppointmentController",
            "io.github.carlos_emr.carlos.report.pageUtil.PrintAppointmentReceiptController",
            "io.github.carlos_emr.carlos.schedule.web.ScheduleCreateDateController",
            "io.github.carlos_emr.carlos.schedule.web.ScheduleDateFinalController",
            "io.github.carlos_emr.carlos.schedule.web.ScheduleDatePopupController",
            "io.github.carlos_emr.carlos.schedule.web.ScheduleDateSaveController",
            "io.github.carlos_emr.carlos.schedule.web.ScheduleDisplayTemplateController",
            "io.github.carlos_emr.carlos.schedule.web.ScheduleEditTemplateController",
            "io.github.carlos_emr.carlos.schedule.web.ScheduleFlipViewController",
            "io.github.carlos_emr.carlos.schedule.web.ScheduleHolidaySettingController",
            "io.github.carlos_emr.carlos.schedule.web.ScheduleTemplateApplyingController",
            "io.github.carlos_emr.carlos.schedule.web.ScheduleTemplateCodeSettingController",
            "io.github.carlos_emr.carlos.schedule.web.ScheduleTemplateSettingController",
            "io.github.carlos_emr.carlos.security.MfaController",
            "io.github.carlos_emr.carlos.tickler.TicklerData",
            "io.github.carlos_emr.carlos.tickler.gate.ViewAddTicklerController",
            "io.github.carlos_emr.carlos.tickler.gate.ViewIndexController",
            "io.github.carlos_emr.carlos.tickler.gate.ViewTicklerDemoMainController",
            "io.github.carlos_emr.carlos.tickler.gate.ViewTicklerEditController",
            "io.github.carlos_emr.carlos.tickler.gate.ViewTicklerMainController",
            "io.github.carlos_emr.carlos.tickler.gate.ViewTicklerSuggestedTextController",
            "io.github.carlos_emr.carlos.tickler.pageUtil.AddTicklerController",
            "io.github.carlos_emr.carlos.tickler.pageUtil.DbTicklerAddController",
            "io.github.carlos_emr.carlos.tickler.pageUtil.DbTicklerDemoMainController",
            "io.github.carlos_emr.carlos.tickler.pageUtil.DbTicklerMainController",
            "io.github.carlos_emr.carlos.tickler.pageUtil.EditTicklerController",
            "io.github.carlos_emr.carlos.tickler.pageUtil.TicklerListController"
    );

    /** Spring does not build these: the JSP container creates the tag, older code creates the other with {@code new}. */
    static final Set<Class<?>> CREATED_WITHOUT_ARGUMENTS = Set.of(MsgNewMessageTag.class, TicklerData.class);

    @Test
    void shouldHaveNoStaticCollaboratorFields_acrossMigratedClasses() throws Exception {
        assertThat(MIGRATED_CLASS_NAMES).hasSize(140);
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
            Constructor<?>[] ctors = clazz.getDeclaredConstructors();
            long noArgCount = Arrays.stream(ctors).filter(c -> c.getParameterCount() == 0).count();
            long parameterizedCount = Arrays.stream(ctors)
                    .filter(Consolidated3043FieldShimRegressionUnitTest::isInjectionConstructor)
                    .count();
            long expectedNoArg = CREATED_WITHOUT_ARGUMENTS.contains(clazz) ? 1 : 0;
            if (noArgCount != expectedNoArg) {
                violations.add(className + " expected " + expectedNoArg + " no-arg constructor, found " + noArgCount);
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

    /**
     * These classes hold values of one request in fields. A controller that Spring built once for everybody would
     * show one user the data of another.
     */
    @Test
    void shouldBuildNewController_forEveryRequest() {
        for (Class<?> controller : PageControllers.all()) {
            assertThat(AnnotatedElementUtils.findMergedAnnotation(controller, Scope.class).scopeName())
                    .as(controller.getName()).isEqualTo(ConfigurableBeanFactory.SCOPE_PROTOTYPE);
        }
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
