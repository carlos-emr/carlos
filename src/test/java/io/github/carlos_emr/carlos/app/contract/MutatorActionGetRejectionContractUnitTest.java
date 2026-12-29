/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.app.contract;

import io.github.carlos_emr.carlos.admin.web.SaveProviderLinkingRulesController;
import io.github.carlos_emr.carlos.admin.web.SecurityAddSecurityController;
import io.github.carlos_emr.carlos.admin.web.SecurityDeleteController;
import io.github.carlos_emr.carlos.admin.web.SecurityUpdateController;
import io.github.carlos_emr.carlos.admin.service.SecurityRecordUpdateService;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.app.HttpMethodGuardFilter;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageControllers;
import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingCorrectionSubmitService;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.ViewBillingCorrectionValidController;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.service.MyGroupMembershipService;
import io.github.carlos_emr.carlos.demographic.pageUtil.DemographicMergeRecordController;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.eform.actions.DelEFormController;
import io.github.carlos_emr.carlos.eform.actions.RestoreEFormController;
import io.github.carlos_emr.carlos.encounter.oceanEReferal.pageUtil.OceanEReferralAttachmentController;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctAddMeasurementGroupController;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctDefineNewMeasurementGroupController;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementGroupCreationService;
import io.github.carlos_emr.carlos.lab.service.ProviderLinkingRulesService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.providers.pageUtil.DeleteMyGroupMembersController;
import io.github.carlos_emr.carlos.security.CarlosMethodSecurity;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Aggregated contract test: every page controller registered as a
 * mutator MUST reject GET/HEAD before any mutation side-effect fires.
 *
 * <p><b>Why this test exists.</b> CARLOS keeps
 * state-changing JSPs behind controllers. Each gate
 * enforces its own HTTP-method restrictions. Before the migration,
 * {@code HttpMethodGuardFilter} caught GET-on-mutator attempts by filename
 * and the filter's unit tests pinned that behavior. Post-migration the real
 * enforcement lives in {@code execute()} — this test is the aggregated
 * contract that proves, across <em>every</em> migrated mutator:
 *
 * <ol>
 *   <li>GET returns {@link HttpServletResponse#SC_METHOD_NOT_ALLOWED} (or
 *       throws {@link SecurityException}), and</li>
 *   <li>no mutation dependency (DAO, manager, event publisher, file writer)
 *       is invoked on the reject path — verified via Mockito
 *       {@link Mockito#verifyNoInteractions(Object...)} on every bean
 *       obtained during construction/{@code execute()}.</li>
 * </ol>
 *
 * <p><b>Adding a new mutator 2Action.</b> The {@link #discoveryCandidatesMustBeRegistered()}
 * test scans {@code src/main/java} for any {@code *2Action.java} in an audited
 * slice, or explicitly registered legacy class, containing both
 * {@code SC_METHOD_NOT_ALLOWED} and a POST method check
 * and fails the build if the class is not listed here. New mutators must be
 * registered in one of:
 *
 * <ul>
 *   <li>{@link #unconditionalMutators()} — actions that reject GET on every
 *       request path, regardless of parameters. The parameterized test drives
 *       these directly.</li>
 *   <li>{@link #CONDITIONAL_MUTATORS} — actions whose GET-rejection depends on
 *       request parameters (mutation-intent checks like
 *       {@code submit=Save}, presence of {@code statement}, etc.). These must
 *       have their own focused {@code @Tag("unit")} test covering the
 *       mutation-intent GET-rejection path — see e.g.
 *       {@code WLMutationControllersTest}, {@code ViewAppointmentSelfPostControllerTest},
 *       {@code ViewDecisionControllerTest}.</li>
 *   <li>{@link #NON_MUTATOR_GATES} — read-scope gates (e.g.
 *       {@code ViewAppointmentController}) that happen to include a
 *       {@code SC_METHOD_NOT_ALLOWED} branch for truly unsupported methods
 *       but permit GET as part of their normal operation.</li>
 * </ul>
 *
 * @since 2026-04-22
 */
@Tag("unit")
@Tag("security")
@Tag("contract")
@DisplayName("Mutator 2Action GET/HEAD rejection contract")
class MutatorActionGetRejectionContractUnitTest {
    private static final String CHARTSPACE_LAYOUT = "io.github.carlos_emr.carlos.chartspace.ChartSpaceLayoutController";
    private static final String CHARTSPACE_PHOTO = "io.github.carlos_emr.carlos.chartspace.ChartSpacePhotoController";
    private static final String SCHEDULE_WORKSPACE_STATUS =
            "io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceStatusController";
    private static final String SCHEDULE_WORKSPACE_MOVE =
            "io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceMoveController";
    private static final String SCHEDULE_WORKSPACE_CONTEXT =
            "io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceContextController";

    /**
     * Unconditional POST-only mutator 2Actions. Each entry is
     * {@code {fully-qualified-class-name, securityObject, privilegeLevel}}.
     * The parameterized test drives GET against every entry.
     */
    static Stream<Arguments> unconditionalMutators() {
        return Stream.of(
                // Ontario DHDR (issue #3983): a search logs a transaction and keeps a printable
                // result, a printout reads that result, and saving a default writes a preference.
                // Search and print check _rx read for the named patient before the method, so a
                // GET without one is refused with SecurityException; the default checks _rx read
                // and then _pref write, so its declared tuple is the second.
                Arguments.of("io.github.carlos_emr.carlos.integration.dhdr.web.SearchDhdrController", "_rx", "r"),
                Arguments.of("io.github.carlos_emr.carlos.integration.dhdr.web.PrintDhdrHistoryController", "_rx", "r"),
                Arguments.of("io.github.carlos_emr.carlos.integration.dhdr.web.SaveDhdrSearchDefaultController", "_pref", "w"),
                // DHDR consent override: each checks _rx read for the named patient and then
                // refuses any method but POST. The session check writes nothing, but it is POST
                // only like the other four, so it is listed with them.
                Arguments.of("io.github.carlos_emr.carlos.integration.dhdr.web.RecordDhdrConsentDecisionController", "_rx", "r"),
                Arguments.of("io.github.carlos_emr.carlos.integration.dhdr.web.SubmitDhdrConsentContextController", "_rx", "r"),
                Arguments.of("io.github.carlos_emr.carlos.integration.dhdr.web.RecordDhdrViewletAttemptController", "_rx", "r"),
                Arguments.of("io.github.carlos_emr.carlos.integration.dhdr.web.RecordDhdrViewletOutcomeController", "_rx", "r"),
                Arguments.of("io.github.carlos_emr.carlos.integration.dhdr.web.CheckDhdrConsentSessionController", "_rx", "r"),
                // DHDR administration: saving the settings checks _admin.dhdr.config write first.
                Arguments.of("io.github.carlos_emr.carlos.integration.dhdr.web.SaveDhdrSettingsController", "_admin.dhdr.config", "w"),
                // OntarioMD OLIS v4.4 clinician & admin POST-only mutators.
                Arguments.of("io.github.carlos_emr.carlos.integration.olis.web.ExecuteOlisQueryController", "_lab", "r"),
                Arguments.of("io.github.carlos_emr.carlos.integration.olis.web.ImportOlisResultController", "_lab", "w"),
                Arguments.of("io.github.carlos_emr.carlos.integration.olis.web.RecordOlisConsentDecisionController", "_lab", "r"),
                Arguments.of("io.github.carlos_emr.carlos.integration.olis.web.SubmitOlisConsentContextController", "_lab", "r"),
                Arguments.of("io.github.carlos_emr.carlos.integration.olis.web.RecordOlisViewletAttemptController", "_lab", "r"),
                Arguments.of("io.github.carlos_emr.carlos.integration.olis.web.RecordOlisViewletOutcomeController", "_lab", "r"),
                Arguments.of("io.github.carlos_emr.carlos.integration.olis.web.SaveOlisSettingsController", "_admin.olis", "w"),
                Arguments.of("io.github.carlos_emr.carlos.integration.olis.web.TriggerOlisPollController", "_admin.olis", "w"),
                Arguments.of("io.github.carlos_emr.carlos.integration.olis.web.AcknowledgeOlisAlertController", "_admin.olis", "w"),
                Arguments.of("io.github.carlos_emr.carlos.integration.olis.web.UploadOlisNomenclatureController", "_admin.olis", "w"),
                // Ontario eReferral-eConsult & SMART-on-FHIR v2.0 clinician & admin POST-only mutators (Track 2 Batch 11c).
                Arguments.of("io.github.carlos_emr.carlos.integration.ereferral.web.SendEReferralMessageController", "_con", "w"),
                Arguments.of("io.github.carlos_emr.carlos.integration.ereferral.web.RevokeEReferralRequestController", "_con", "w"),
                Arguments.of("io.github.carlos_emr.carlos.integration.ereferral.web.ReconcileEReferralCorrectionController", "_con", "w"),
                Arguments.of("io.github.carlos_emr.carlos.integration.ereferral.web.ConvertEConsultToReferralController", "_con", "w"),
                Arguments.of("io.github.carlos_emr.carlos.integration.ereferral.web.SaveEReferralSettingsController", "_admin.ereferral", "w"),
                Arguments.of("io.github.carlos_emr.carlos.integration.ereferral.web.RequeueEReferralMessageController", "_admin.ereferral", "w"),
                Arguments.of("io.github.carlos_emr.carlos.integration.smart.web.CreateSmartLaunchController", "_demographic", "r"),
                Arguments.of("io.github.carlos_emr.carlos.integration.smart.web.SaveSmartConfigController", "_admin.smart", "w"),
                Arguments.of("io.github.carlos_emr.carlos.integration.smart.web.SaveSmartClientController", "_admin.smart", "w"),
                Arguments.of("io.github.carlos_emr.carlos.integration.smart.web.RotateSmartSigningKeyController", "_admin.smart", "w"),
                Arguments.of("io.github.carlos_emr.carlos.integration.smart.web.RevokeSmartGrantsController", "_admin.smart", "w"),
                Arguments.of("io.github.carlos_emr.carlos.integration.smart.web.WithdrawSmartSigningKeyController", "_admin.smart", "w"),
                Arguments.of("io.github.carlos_emr.carlos.integration.smart.web.SetSmartClientEnabledController", "_admin.smart", "w"),
                Arguments.of("io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationHrmDetachController", "_con", "w"),
                // Fetching hospital reports asks the HRM server and stores what is new. The hrm package
                // is not in IN_SCOPE_PACKAGE_PREFIXES, so it registers explicitly.
                Arguments.of("io.github.carlos_emr.carlos.integration.hrm.web.FetchHrmReportsController", "_hrm", "r"),
                // Invoice prints stamp a "Printed" comment on each bill, so all three routes are
                // POST-only (#7154 F8); the two dedicated routes inherit BillingInvoiceController's gate.
                Arguments.of("io.github.carlos_emr.carlos.commn.web.BillingInvoiceController", "_billing", "r"),
                Arguments.of("io.github.carlos_emr.carlos.commn.web.BillingInvoicePrintController", "_billing", "r"),
                Arguments.of("io.github.carlos_emr.carlos.commn.web.BillingInvoiceListPrintController", "_billing", "r"),
                // Native form engine: JSON routes of an open form. FormRouteController refuses the method.
                Arguments.of("io.github.carlos_emr.carlos.form.engine.web.NativeFormSaveController", "_form", "w"),
                Arguments.of("io.github.carlos_emr.carlos.form.engine.web.NativeFormDraftController", "_form", "w"),
                Arguments.of("io.github.carlos_emr.carlos.form.engine.web.NativeFormInvokeController", "_form", "r"),
                Arguments.of("io.github.carlos_emr.carlos.form.engine.web.NativeFormWindowController", "_form", "r"),
                Arguments.of("io.github.carlos_emr.carlos.form.engine.web.NativeFormReportController", "_form", "r"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.demographic.cdsimport.web.CdsUploadController",
                        "_demographic",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.demographic.cdsimport.web.SubmitCdsImportController",
                        "_demographic",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.demographic.cdsimport.web.CdsImportControlController",
                        "_demographic",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.demographic.cdsexport.web.SubmitCdsExportController",
                        "_demographic",
                        "r"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.demographic.cdsexport.web.CdsExportControlController",
                        "_demographic",
                        "r"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.demographic.cdsexport.web.CdsExportDownloadController",
                        "_demographic",
                        "r"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil.EctImmCreateImmunizationSetConfigController",
                        "_prevention",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil.EctImmInitConfigDeleteImmuSetController",
                        "_demographic",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.messenger.config.pageUtil.MsgMessengerCreateGroupController",
                        "_admin",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.provider.web.ProviderRxInteractionWarningLevelController",
                        "_pref", "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.provider.web.ProviderViewController",
                        "_pref", "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.commn.web.DemographicExtServiceController",
                        "_demographic", "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctAddShortMeasurementController",
                        "_measurement", "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.documentManager.actions.DocumentIntakeUploadController",
                        "_edoc", "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.integration.dhir.SubmitImmunizationController",
                        "_prevention", "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.messenger.pageUtil.MsgReDisplayMessagesController",
                        "_msg", "w"),
                // --- login ---
                // LogoutController is in io.github.carlos_emr.carlos.login, which is not yet in
                // IN_SCOPE_PACKAGE_PREFIXES, so the discovery scan won't auto-find it.
                // Registered explicitly here because it is an unconditional mutator:
                // session.invalidate() and cookie deletion fire on every POST regardless of params.
                // No hasPrivilege() is called (see LogoutController.execute() for why), so the
                // privilege-tuple fields below are left as empty strings — the contract assertion
                // skips the privilege check when hasPrivilege is never invoked.
                Arguments.of("io.github.carlos_emr.carlos.login.LogoutController", "", ""),
                // (ProEditPhoneNumController moved to CONDITIONAL_MUTATORS: EditPhoneNum is a dual
                // view/mutate
                // route — GET renders providerPhone.jsp, only a POST or GET-with-faxNumber mutation
                // intent
                // is gated. Its dedicated GET-rejection coverage lives in
                // ProEditPhoneNumControllerUnitTest.)
                Arguments.of(
                        "io.github.carlos_emr.carlos.lab.pageUtil.FileLabsOnBehalfController",
                        "_lab",
                        "w"),
                // --- appointment ---
                Arguments.of(
                        "io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentAddRecordController",
                        "_appointment",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentCutRecordController",
                        "_appointment",
                        "d"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentDeleteRecordController",
                        "_appointment",
                        "d"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentUpdateRecordController",
                        "_appointment",
                        "w"),
                // --- billing ---
                Arguments.of(
                        "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingSaveBillingController",
                        "_billing",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingUpdateBillingController",
                        "_billing",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.ReceivePaymentController",
                        "_billing",
                        "w"),
                // The WCB form's save writes a wcb row (issue #4864 item 8).
                Arguments.of(
                        "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.WcbFormController",
                        "_billing",
                        "w"),
                // BC billing code edit: saves a code's fee and dates; every form and request on its
                // page posts.
                Arguments.of(
                        "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingEditCodeController",
                        "_billing",
                        "w"),
                // BC billing deletes: marks a bill deleted (and, without a number, resets its
                // appointment);
                // the day sheet and the reports post them, as their Ontario twins require.
                Arguments.of(
                        "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingDeleteNoApptController",
                        "_billing",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingDeleteWithoutNoController",
                        "_billing",
                        "w"),
                // BC billing saves that only their own POST forms reach (#4439 D12): quick
                // billing's Save, the
                // billing preferences, the service/diagnostic association save and Remove, the
                // referral doctor
                // add/edit and the billing code add. Each refuses GET and HEAD itself, not only by
                // route name.
                Arguments.of(
                        "io.github.carlos_emr.carlos.billings.ca.bc.quickbilling.QuickBillingBCSaveController",
                        "_billing",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.SaveBillingPreferencesController",
                        "_billing",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.SaveAssocController",
                        "_billing",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.DeleteServiceCodeAssocController",
                        "_billing",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.AddReferralDocController",
                        "_billing",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingAddCodeController",
                        "_billing",
                        "w"),
                // BC billing correction (#7114): the submit applies a staged correction to its
                // invoice, and the validation step stages one; both refuse anything but POST first.
                Arguments.of(
                        "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingCorrectionSubmitController",
                        "_billing",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.ViewBillingCorrectionValidController",
                        "_billing",
                        "w"),
                // BC private code delete: refuses anything but POST before its privilege check.
                Arguments.of(
                        "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.DeletePrivateCodeController",
                        "_admin.billing",
                        "w"),
                // Ontario INR Batch Billing (#7154 A8): both generate actions bill the selected rows,
                // and refuse anything but POST before their submission token is claimed.
                Arguments.of(
                        "io.github.carlos_emr.carlos.billings.ca.on.web.ViewInrBillingGenerationController",
                        "_billing",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.billings.ca.on.web.ViewOnInrBillingGenerationController",
                        "_billing",
                        "w"),
                // Ontario INR record update/delete (#7154 A11): refuses anything but POST after its
                // privilege check.
                Arguments.of(
                        "io.github.carlos_emr.carlos.billings.ca.on.web.InrBillingRecordUpdateController",
                        "_admin.billing",
                        "w"),
                // Ontario fee schedule apply (#7154 D3): merges or inserts billingservice rows,
                // and refuses anything but POST after its privilege check.
                Arguments.of(
                        "io.github.carlos_emr.carlos.billings.ca.on.web.ScheduleOfBenefitsUpdateController",
                        "_admin.billing",
                        "w"),
                // Ontario Manage Billing Form add (#7154 D4): creates a billing form and refuses
                // anything but POST before its privilege check.
                Arguments.of(
                        "io.github.carlos_emr.carlos.billings.ca.on.web.ManageBillingFormAddController",
                        "_admin.billing",
                        "w"),
                // eForm restore: marks a deleted eForm current again; both deleted-list pages post
                // it.
                Arguments.of(
                        "io.github.carlos_emr.carlos.eform.actions.UnRemEFormController",
                        "_eform",
                        "w"),
                // --- admin ---
                Arguments.of(
                        "io.github.carlos_emr.carlos.admin.web.ClinicNbrManageController",
                        "_admin",
                        "w"),
                // Saves or resets a ChartSpace layout (#4349); _pref w for a provider's own, _admin w for
                // the clinic's.
                Arguments.of(
                        CHARTSPACE_LAYOUT,
                        "_pref",
                        "w"),
                // Files a photo from the ChartSpace photo widget as a document (#4349).
                Arguments.of(
                        CHARTSPACE_PHOTO,
                        "_edoc",
                        "w"),
                // Schedule Workspace (#7452): an appointment's status, an appointment's time or provider,
                // and the schedule's group or site (session state, or the caller's saved preference).
                Arguments.of(
                        SCHEDULE_WORKSPACE_STATUS,
                        "_appointment",
                        "w"),
                Arguments.of(
                        SCHEDULE_WORKSPACE_MOVE,
                        "_appointment",
                        "w"),
                Arguments.of(
                        SCHEDULE_WORKSPACE_CONTEXT,
                        "_appointment",
                        "r"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.admin.web.SecurityAddSecurityController",
                        "_admin",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.admin.web.SecurityDeleteController",
                        "_admin",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.admin.web.SecurityUpdateController",
                        "_admin",
                        "w"),
                // Provider Linking Rules (issue #3971): the save flips a clinic-wide switch that
                // widens
                // who receives lab and HRM results, so it is POST-only; the view gate never writes.
                Arguments.of(
                        "io.github.carlos_emr.carlos.admin.web.SaveProviderLinkingRulesController",
                        "_admin",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.form.pageUtil.FrmXmlUploadController",
                        "_admin.eform",
                        "w"),
                // Every forward value (add/delete/up/down) reorders encounter forms; the
                // Select Forms panel itself is rendered by the separate form/setupSelect route.
                Arguments.of(
                        "io.github.carlos_emr.carlos.form.pageUtil.FrmSelectController", "_form", "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.eform.actions.AddEFormController", "_eform", "w"),
                // --- encounter / consultation ---
                Arguments.of(
                        "io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EctConsultationFormRequestController",
                        "_con",
                        "w"),
                // execute() renders the consultation PDF and queues per-recipient FaxJobs; it
                // rejects
                // GET/HEAD unconditionally after the _con/_fax auth checks (CoverPage.jsp POSTs,
                // cancel is
                // a method=cancel body param). Registered explicitly — the encounter package is not
                // scanned.
                Arguments.of(
                        "io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationFaxSubmitController",
                        "_con",
                        "r"),
                // Ocean eReferral attach/edit queues patient records for an external service;
                // rejects
                // GET/HEAD before auth. Registered explicitly (the encounter package is not
                // scanned).
                Arguments.of(
                        "io.github.carlos_emr.carlos.encounter.oceanEReferal.pageUtil.OceanEReferralAttachmentController",
                        "_con",
                        "w"),
                // Legacy encounter editor save (#4673): appends an eChart revision and signs or
                // verifies
                // the visit; rejects GET/HEAD after the global _demographic write check and before
                // the
                // patient, revision or appointment is read. Registered explicitly
                // (encounter.pageUtil is
                // not scanned).
                Arguments.of(
                        "io.github.carlos_emr.carlos.encounter.pageUtil.EctSaveEncounterController",
                        "_demographic",
                        "w"),
                // --- clinical measurements / flowsheets ---
                Arguments.of(
                        "io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctMeasurementsController",
                        "_measurement",
                        "w"),
                // Health Tracker save endpoint. Unconditional: it rejects non-POST before
                // it looks at any parameter, so the restored tracker page cannot be made
                // to write measurements from a link or an image tag.
                Arguments.of(
                        "io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.HealthTrackerUpdateController",
                        "_measurement",
                        "w"),
                // Measurement delete endpoint (DisplayHistory, newHistoryIndex, AddMeasurementData
                // and the Health Tracker's fetch all POST to it). Unconditional: it 405s any
                // non-POST before the privilege check and before any DAO lookup.
                Arguments.of(
                        "io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctDeleteDataController",
                        "_measurement",
                        "d"),
                // Customize Measurements writes (issue #3335). Every one is the target of a POST
                // form
                // and 405s any other method before its privilege check and before any DAO use; the
                // pages that show those forms are separate GET routes (Setup*, View*). The two
                // LOINC
                // mapping actions render their own page on GET, so they are CONDITIONAL_MUTATORS.
                Arguments.of(
                        "io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctDefineNewMeasurementGroupController",
                        "_admin.measurements",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctAddMeasurementGroupController",
                        "_admin.measurements",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctEditMeasurementGroupController",
                        "_admin.measurements",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctEditMeasurementStyleController",
                        "_admin.measurements",
                        "w"),
                // A group's decision support add/remove (the Add and Remove pages' POST forms).
                Arguments.of(
                        "io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctMeasurementGroupDecisionSupportController",
                        "_admin.measurements",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctAddMeasurementTypeController",
                        "_admin.measurements",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctAddMeasuringInstructionController",
                        "_admin.measurements",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctDeleteMeasurementTypesController",
                        "_admin.measurements",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctAddMeasurementStyleSheetController",
                        "_admin.measurements",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctDeleteMeasurementStyleSheetController",
                        "_admin.measurements",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.commn.web.FlowSheetCustomController",
                        "_flowsheet",
                        "w"),
                // Links a diagnosis or a drug to a patient's flowsheet (issue #4974).
                Arguments.of(
                        "io.github.carlos_emr.carlos.commn.web.FlowSheetDrugController",
                        "_demographic",
                        "w"),
                // --- report ---
                Arguments.of(
                        "io.github.carlos_emr.carlos.report.pageUtil.DbManageProviderController",
                        "_admin.reporting",
                        "w"),
                // Letter generation files a document per patient and marks follow-ups (_report r, POST-only).
                // Managing and deleting clinic-wide templates require reporting administration write.
                Arguments.of(
                        "io.github.carlos_emr.carlos.report.pageUtil.GeneratePatientLettersController",
                        "_report",
                        "r"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.report.pageUtil.ManagePatientLettersController",
                        "_admin.reporting",
                        "w"),
                // Manage Letters' Delete archives a template for every user: _admin.reporting/_admin w, POST-only.
                Arguments.of(
                        "io.github.carlos_emr.carlos.report.pageUtil.DeletePatientLettersController",
                        "_admin.reporting",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.report.pageUtil.DbReportAgeSexController",
                        "_report",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.report.pageUtil.DemographicSetEligibilityController",
                        "_report",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.report.pageUtil.RptCreateDemographicSetController",
                        "_report",
                        "w"),
                // Clinical Reports "Del" and "Clear" change the session's list of run reports: _report r,
                // POST-only.
                Arguments.of(
                        "io.github.carlos_emr.carlos.report.ClinicalReports.PageUtil.RemoveClinicalReportFromHistoryController",
                        "_report",
                        "r"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.report.pageUtil.RptByExamplesFavoriteController",
                        "_admin",
                        "r"),
                // Report by Template upload stores template SQL; POST-only after the read gate
                // (#4133).
                Arguments.of(
                        "io.github.carlos_emr.carlos.report.reportByTemplate.actions.UploadTemplatesController",
                        "_admin",
                        "r"),
                // --- signature ---
                Arguments.of(
                        "io.github.carlos_emr.carlos.signature.action.SaveSignatureUploadController",
                        "_con",
                        "w"),
                // --- email ---
                // EmailSendController delivers mail and persists an EmailLog on its send dispatches
                // (sendDirectEmail and the default sendEFormEmail); cancel only arrives by form
                // POST.
                Arguments.of(
                        "io.github.carlos_emr.carlos.email.action.EmailSendController", "_email", "w"),
                // --- messenger ---
                Arguments.of(
                        "io.github.carlos_emr.carlos.messenger.pageUtil.MsgTransferPostItemsController",
                        "_msg",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.messenger.pageUtil.MsgAttachPDFController",
                        "_msg",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.messenger.pageUtil.MsgAdjustAttachmentsController",
                        "_msg",
                        "w"),
                // --- tickler ---
                Arguments.of(
                        "io.github.carlos_emr.carlos.tickler.pageUtil.EditTicklerTextSuggestController",
                        "_tickler",
                        "u"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.tickler.pageUtil.DbTicklerAddController",
                        "_tickler",
                        "w"),
                // Both dispatches (editTickler, suggested-text maintenance) mutate; the verb is
                // checked before authorization, so a GET rejects with no hasPrivilege call and the
                // tuple below is the POST-path bar (#3984).
                Arguments.of(
                        "io.github.carlos_emr.carlos.tickler.pageUtil.EditTicklerController",
                        "_tickler",
                        "u"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.tickler.pageUtil.DbTicklerMainController",
                        "_tickler",
                        "u"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.tickler.pageUtil.DbTicklerDemoMainController",
                        "_tickler",
                        "u"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.form.pageUtil.FrmFormRHPreventionController",
                        "_form",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.form.pageUtil.FrmFormAddRHWorkFlowController",
                        "_form",
                        "w"),
                // --- schedule ---
                Arguments.of(
                        "io.github.carlos_emr.carlos.schedule.web.ScheduleDateSaveController",
                        "_appointment",
                        "w"),
                // --- document manager ---
                Arguments.of(
                        "io.github.carlos_emr.carlos.documentManager.actions.SaveAnnotatedDocumentController",
                        "_edoc",
                        "w"),
                Arguments.of("io.github.carlos_emr.carlos.documentManager.actions.RemoveUnavailableHrmController",
                    "_con", "w"),
            Arguments.of("io.github.carlos_emr.carlos.documentManager.actions.AddEditHtmlController",
                    "_edoc", "w"),
            Arguments.of("io.github.carlos_emr.carlos.documentManager.actions.AddEditDocumentController",
                    "_edoc", "w"),
            // --- HRM ---
                // Every dispatch on this route mutates (comments, description, sign-off, patient
                // and
                // provider matching, category, sub-class) and none of its `method` values match
                // HttpMethodGuardFilter's mutation vocabulary, so a GET reached the DAOs with no
                // CSRF
                // token at all until the gate was added. The gate runs before authorization.
                Arguments.of(
                        "io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportModifyController",
                        "_hrm",
                        "w"),
                // --- lab ---
                // Rewrites a lab's patient routing and, with Provider Linking Rules on, routes it
                // to the
                // patient's MRP. Its only caller posts; the mds package is not in
                // IN_SCOPE_PACKAGE_PREFIXES, so it registers explicitly.
                Arguments.of(
                        "io.github.carlos_emr.carlos.mds.pageUtil.PatientMatchController",
                        "_lab",
                        "w"),
                // Clears a lab's patient routing and archives the readings it filed to the chart
                // (#6214). Its only caller posts; the lab.ca.all.pageUtil package is not in
                // IN_SCOPE_PACKAGE_PREFIXES, so it registers explicitly.
                Arguments.of(
                        "io.github.carlos_emr.carlos.lab.ca.all.pageUtil.UnlinkDemographicController",
                        "_lab",
                        "u"),
                // Send to MRP: routes a document or lab into the patient's MRP's inbox. Every
                // caller posts.
                Arguments.of(
                        "io.github.carlos_emr.carlos.mds.pageUtil.SendMostResponProvController",
                        "_lab",
                        "w"),
                // --- integration / shared outcomes dashboard ---
                // Publishes provider indicator metrics to the shared outcomes dashboard: one
                // outbound HTTP POST per metric set (#5335). The integration.dashboard package is
                // not in IN_SCOPE_PACKAGE_PREFIXES, so it registers explicitly. Its only caller
                // posts (sharedOutcomesDashboard.jsp).
                Arguments.of(
                        "io.github.carlos_emr.carlos.integration.dashboard.OutcomesDashboardController",
                        "_dashboardDisplay",
                        "r"),
                // --- providers ---
                // Preferences > View groups > Delete (#4515): removes the ticked group memberships.
                // The providers package is not in IN_SCOPE_PACKAGE_PREFIXES, so it registers
                // explicitly.
                Arguments.of(
                        "io.github.carlos_emr.carlos.providers.pageUtil.DeleteMyGroupMembersController",
                        "_admin",
                        "w"),
                // --- waitinglist ---
                Arguments.of(
                        "io.github.carlos_emr.carlos.waitinglist.pageUtil.WLAdd2WaitingListController",
                        "_demographic",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.waitinglist.pageUtil.WLRemoveFromWaitingListController",
                        "_demographic",
                        "w"),
                // --- eform ---
                Arguments.of(
                        "io.github.carlos_emr.carlos.eform.actions.HtmlEditController", "_admin.eform", "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.eform.EFormAttachDocsController", "_eform", "u"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.eform.actions.DelEFormController",
                        "_admin.eform",
                        "w"),
                // Creates a document from an approved-but-incomplete render, so a GET must not
                // reach
                // saveDocument. Registered explicitly for the same reason DelEFormController is: the
                // eform
                // package is not in IN_SCOPE_PACKAGE_PREFIXES, so the discovery scan does not find
                // it.
                Arguments.of(
                        "io.github.carlos_emr.carlos.eform.actions.SaveEFormAsEDocController",
                        "_eform",
                        "u"),
                // Puts a deleted eForm back in the live library. Same shape and same reason as
                // DelEFormController above; it was missed when delete was fixed, so a GET restored
                // an eForm with no CSRF token until the guard was added.
                Arguments.of(
                        "io.github.carlos_emr.carlos.eform.actions.RestoreEFormController",
                        "_admin.eform",
                        "w"),
                // Deletes an image from the eForm Image Library. Same shape and same reason as
                // DelEFormController above: it had no method guard at all, so a GET (which
                // CSRFGuard does not protect) could delete a file with no token check.
                Arguments.of(
                        "io.github.carlos_emr.carlos.eform.actions.DelImageController", "_admin.eform", "w"),
                // Replaces the shared antenatal risk-list configuration file. The HTTP
                // method is checked before authorization, so a GET rejects without any
                // hasPrivilege call — the declared tuple below is the POST-path bar.
                Arguments.of(
                        "io.github.carlos_emr.carlos.decision.gate.SaveAntenatalRiskConfigController",
                        "_form",
                        "w"),
                Arguments.of("io.github.carlos_emr.carlos.decision.gate.SaveAnnualReviewRiskController", "_form", "w"),
                Arguments.of("io.github.carlos_emr.carlos.decision.gate.SaveAnnualReviewChecklistController", "_form", "w"),
                // --- prescription ---
                // Clears the named patient's staged prescriptions. Unconditional: it rejects
                // non-POST
                // before resolving any bean; ViewScript2's form POSTs (#3908).
                Arguments.of(
                        "io.github.carlos_emr.carlos.prescript.pageUtil.RxClearPendingController",
                        "_rx",
                        "w"),
                // Every dispatch (Delete, Delete2, Discontinue, clearStash, clearReRxDrugList)
                // archives
                // drugs or clears staged state; all reject non-POST before anything else (#3908).
                Arguments.of(
                        "io.github.carlos_emr.carlos.prescript.pageUtil.RxDeleteRxController",
                        "_rx",
                        "u"),
                // Deleting / re-activating an allergy, staging a favourite, adding a favourite and
                // editing or deleting one are writes; each rejects non-POST before anything else
                // (#3908).
                Arguments.of(
                        "io.github.carlos_emr.carlos.prescript.pageUtil.RxDeleteAllergyController",
                        "_allergy",
                        "u"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.prescript.pageUtil.RxUseFavoriteController",
                        "_rx",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.prescript.pageUtil.RxAddFavoriteController",
                        "_rx",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.prescript.pageUtil.RxUpdateFavoriteController",
                        "_rx",
                        "u"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.prescript.pageUtil.RxDeleteFavoriteController",
                        "_rx",
                        "u"),
                // Hiding a drug from the CPP list and swapping two drugs' display positions change
                // the
                // chart; both reject non-POST before anything else (#3908).
                Arguments.of(
                        "io.github.carlos_emr.carlos.prescript.web.RxHideCppController", "_rx", "u"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.prescript.web.RxReorderController", "_rx", "u"),
                // Choosing a drug stages a card in the patient's stash (#3908).
                Arguments.of(
                        "io.github.carlos_emr.carlos.prescript.pageUtil.RxChooseDrugController",
                        "_rx",
                        "w"),
                // Adding an allergy and writing the script to the encounter note are chart writes.
                Arguments.of(
                        "io.github.carlos_emr.carlos.prescript.pageUtil.RxAddAllergyController",
                        "_allergy",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.prescript.pageUtil.RxWriteToEncounterController",
                        "_rx",
                        "w"),
                // --- documentManager / demographic / casemgmt (#2415, #2654, #3059) ---
                Arguments.of(
                        "io.github.carlos_emr.carlos.documentManager.actions.StoredDocumentPageMutationController",
                        "_edoc",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.demographic.pageUtil.DemographicMergeRecordController",
                        "_demographic",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.demographic.pageUtil.DeleteDemographicRelationshipController",
                        "_demographic",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.casemgmt.web.ClientImageController",
                        "_demographic",
                        "w"),
                // --- eform (#3059, #4531) ---
                Arguments.of(
                        "io.github.carlos_emr.carlos.eform.EformLogErrorController",
                        "_eform",
                        "r"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.eform.actions.RemEFormController",
                        "_eform",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.eform.actions.AddGroupController",
                        "_admin.eform",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.eform.actions.AddToGroupController",
                        "_admin.eform",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.eform.actions.DeleteGroupController",
                        "_admin.eform",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.eform.actions.RemoveFromGroupController",
                        "_admin.eform",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.eform.upload.HtmlUploadController",
                        "_admin.eform",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.eform.upload.ImageUploadController",
                        "_admin.eform",
                        "w"),
                // --- report by template groups (#3059) ---
                Arguments.of(
                        "io.github.carlos_emr.carlos.report.reportByTemplate.actions.RBTAddGroupController",
                        "_report",
                        "r"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.report.reportByTemplate.actions.RBTAddToGroupController",
                        "_report",
                        "r"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.report.reportByTemplate.actions.RBTRemoveFromGroupController",
                        "_report",
                        "r"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.report.reportByTemplate.actions.RBTDeleteGroupController",
                        "_report",
                        "r"),
                // --- encounter consultation configuration (#4620) ---
                Arguments.of(
                        "io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConEnableReqRespController",
                        "_admin,_admin.consult",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConDisplayServiceController",
                        "_admin,_admin.consult",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConDisplayInstitutionController",
                        "_admin,_admin.consult",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConAddServiceController",
                        "_admin,_admin.consult",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConDeleteServicesController",
                        "_admin,_admin.consult",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConAddSpecialistController",
                        "_admin,_admin.consult",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConAddInstitutionController",
                        "_admin,_admin.consult",
                        "w"),
                Arguments.of(
                        "io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConAddDepartmentController",
                        "_admin,_admin.consult",
                        "w"));
    }

    /**
     * Conditional mutators — reject GET only when specific mutation-intent
     * parameters are present. Each of these MUST have a dedicated focused
     * test covering its GET-rejection path; this list only exists so the
     * {@link #discoveryCandidatesMustBeRegistered()} scan does not flag them.
     *
     * <p>If you add to this list, also add the corresponding focused test.
     */
    private static final Set<String> CONDITIONAL_MUTATORS =
            Set.of(
                    "io.github.carlos_emr.carlos.flowsheet.FlowsheetController",
                    "io.github.carlos_emr.carlos.report.ClinicalReports.PageUtil.RunClinicalReportController",
                    "io.github.carlos_emr.carlos.lab.pageUtil.ForwardingRulesController",
                    "io.github.carlos_emr.carlos.providers.pageUtil.ProEditAddressController",
                    // Provider fax number and colour editors (#7110): a bare GET renders the editor;
                    // faxNumber / colour saves and requires POST. Covered by ProEditFaxNumControllerUnitTest
                    // and ProEditColourControllerUnitTest.
                    "io.github.carlos_emr.carlos.providers.pageUtil.ProEditFaxNumController",
                    "io.github.carlos_emr.carlos.providers.pageUtil.ProEditColourController",
                    "io.github.carlos_emr.carlos.phone.review.PhoneReviewController",
                    // DashboardManagerControllerUnitTest covers its read-only route and guarded writes.
                    "io.github.carlos_emr.carlos.dashboard.admin.DashboardManagerController",
                    "io.github.carlos_emr.carlos.admin.lookUpLists.LookupListManagerController",
                    "io.github.carlos_emr.carlos.prescript.pageUtil.RxFavoriteGroupsController",
                    // Demographic report favourites and patient sets (#4225) are POST-only;
                    // report display/run/load remain GET-compatible. Focused
                    // RptDemographicReportControllerUnitTest.
                    "io.github.carlos_emr.carlos.report.pageUtil.RptDemographicReportController",
                    // UploadLoginTextControllerUnitTest covers read-only GET and mutation-intent
                    // rejection.
                    "io.github.carlos_emr.carlos.login.UploadLoginTextController",
                    // Legacy encounter forms: every save must be POST; only
                    // submit=graph/printAll/printAllJasperReport read
                    // and permit GET. Focused GET/HEAD cases in FrmControllerMethodGuardUnitTest.
                    "io.github.carlos_emr.carlos.form.FrmController",
                    // Administration > Manage Facilities: method=save/delete must be POST; the list
                    // and the forms permit GET. Focused FacilityManager2ActionUnitTest.
                    // Administration > Clinic / Group Preference (#6612, #6649): write dispatches require POST + _admin w.
                    "io.github.carlos_emr.carlos.commn.web.ClinicManageController",
                    "io.github.carlos_emr.carlos.commn.web.GroupPreferenceController",
                    // Measurement data: action=saveMeasurement/saveValues must be POST; its reads
                    // permit GET.
                    // Focused GET/HEAD cases in MeasurementDataControllerMethodGuardUnitTest.
                    "io.github.carlos_emr.carlos.measurements.web.MeasurementDataController",
                    // PHCP provider settings: role mutations require POST; focused
                    // Alpha20RequestAuthorizationUnitTest.
                    "io.github.carlos_emr.carlos.report.gate.ReportProviderRolesController",
                    // Provider preferences (setProviderStaleDate / setTicklerPreferences): the view
                    // dispatches permit
                    // GET; every other methodMap dispatch writes or removes a preference and must
                    // be a POST. Covered
                    // for every such dispatch by
                    // shouldRejectGetAndHead_forEveryMethodMapWriteDispatch and by
                    // ProviderPropertyControllerMethodGuardUnitTest.
                    "io.github.carlos_emr.carlos.provider.web.ProviderPropertyController",
                    // Pregnancy lifecycle (#4557): list/new/edit are read-only; create/complete
                    // require POST.
                    // Covered by PregnancyControllerUnitTest for both GET and HEAD.
                    "io.github.carlos_emr.carlos.commn.web.PregnancyController",
                    // Inbox queue admin (#4428): the view methods permit GET; method=addNewQueue
                    // inserts a queue
                    // and its security object and must be a POST with _edoc write. Covered by
                    // DmsInboxManageControllerUnitTest (shouldReturn405_whenAddNewQueueIsNotPost).
                    "io.github.carlos_emr.carlos.documentManager.actions.DmsInboxManageController",
                    // Incoming PDF navigation permits GET; pdfAction mutations require POST and
                    // write access.
                    // Focused method/privilege tests: ViewIncomingDocumentsControllerUnitTest.
                    "io.github.carlos_emr.carlos.documentManager.gate.ViewIncomingDocumentsController",
                    // Report by Template editor (#4133): the bare page permits GET;
                    // action=add|edit|delete
                    // must be a POST. Covered by ManageTemplatesControllerUnitTest.
                    "io.github.carlos_emr.carlos.report.reportByTemplate.actions.ManageTemplatesController",
                    // OBEC report: the bare page permits GET; Create Report (a Begin Date) writes
                    // the OBEC file and must be
                    // a POST. Covered by ObecControllerMethodGuardUnitTest.
                    "io.github.carlos_emr.carlos.report.pageUtil.ObecController",
                    // Configured report form builders (#6628): GET renders read-only view;
                    // submit parameter triggers configuration writes and requires POST + write privilege.
                    "io.github.carlos_emr.carlos.report.gate.ReportFormConfigController",
                    "io.github.carlos_emr.carlos.report.gate.ReportFormDemoConfigController",
                    "io.github.carlos_emr.carlos.report.gate.ReportFormCaptionController",
                    "io.github.carlos_emr.carlos.report.gate.ReportFormOrderController",
                    "io.github.carlos_emr.carlos.report.gate.ReportFormRecordController",
                    // Message view (#4133): viewing permits GET; linkMsgDemo=true writes a
                    // msgDemoMap row and
                    // must be a POST. Covered by MsgViewMessageControllerUnitTest.
                    "io.github.carlos_emr.carlos.messenger.pageUtil.MsgViewMessageController",
                    // A patient's message list permits GET; a selected messageNo array unlinks
                    // messages
                    // and requires POST. Covered by MsgDisplayDemographicMessagesControllerUnitTest.
                    "io.github.carlos_emr.carlos.messenger.pageUtil.MsgDisplayDemographicMessagesController",
                    "io.github.carlos_emr.carlos.admin.web.EchartDisplaySettingsController",
                    // Lab display settings (#3977): the view permits GET; dboperation=Save must be
                    // a POST.
                    // Covered by LabDisplaySettingsControllerUnitTest.
                    "io.github.carlos_emr.carlos.admin.web.LabDisplaySettingsController",
                    // Schedule groups (#4515): GET opens Add a Group; the group list's Delete
                    // (submit present)
                    // removes memberships and must be a POST. Covered by AdminGroupActionsTest.
                    "io.github.carlos_emr.carlos.admin.web.AdminNewGroupController",
                    // BC supplementary billing: view permits GET; edit/delete require POST.
                    // Covered by SupServiceCodeAssocControllerUnitTest.
                    "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.SupServiceCodeAssocController",
                    // BC invoice list / adjust bill (#4343): GET opens Bill Status or a bill's
                    // adjust page;
                    // billCheck or billingmasterNo is save intent and needs POST.
                    // Covered by BillingReProcessBillControllerUnitTest.
                    "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingReProcessBillController",
                    // BC WCB claim correction: GET with billing_no opens the correction page; id,
                    // billingNo
                    // or submit is save intent and needs POST. Covered by
                    // TeleplanCorrectionWcbControllerUnitTest.
                    "io.github.carlos_emr.carlos.billings.ca.bc.administration.TeleplanCorrectionWcbController",
                    // Rx: only method=updateDB mutates (it rebuilds the DrugRef database) and
                    // rejects
                    // GET; the read-only status methods stay reachable by GET. Covered in detail by
                    // RxUpdateDrugrefControllerUnitTest.
                    "io.github.carlos_emr.carlos.prescript.pageUtil.RxUpdateDrugrefController",
                    // Appointment: rejects GET when targeting specific mutation URIs
                    // (appointmentaddrecordprint, groupappt param).
                    "io.github.carlos_emr.carlos.appointment.gate.ViewAppointmentSelfPostController",
                    // Decision: rejects GET when submit param starts with "save".
                    "io.github.carlos_emr.carlos.decision.gate.ViewDecisionController",
                    // Chart entry (#4673): opening a chart permits GET; PEAttach=yes copies a note
                    // into the
                    // chart (the PMM attach popup) and must be a POST. Covered by
                    // IncomingEncounterRequestIsolationUnitTest
                    // (shouldRefuseToCopyANote_whenTheAttachIsNotPosted).
                    "io.github.carlos_emr.carlos.encounter.pageUtil.EctIncomingEncounterController",
                    // Login gate: GET renders the selector, but selectedFacilityId is mutation
                    // intent.
                    // Ontario billing: dual-purpose pages reject GET only when mutation-intent
                    // params exist.
                    "io.github.carlos_emr.carlos.billings.ca.on.web.BatchBillController",
                    "io.github.carlos_emr.carlos.billings.ca.on.web.BillingDocumentErrorReportUploadController",
                    "io.github.carlos_emr.carlos.billings.ca.on.web.OnMohFilesController",
                    // Ontario third-party payments window (#7154 C1): listing and viewing payments
                    // permit GET; method=savePayment and method=deletePayment write and need POST,
                    // refused before any DAO call. Covered by conditionalMethodMutators() and
                    // BillingOnPaymentsControllerUnitTest.
                    "io.github.carlos_emr.carlos.billings.ca.on.web.BillingOnPaymentsController",
                    // BC Teleplan: default page view permits GET; method dispatches are POST-only.
                    "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.ManageTeleplanController",
                    // Generate Teleplan File (#4439 D3): opening the page (menu, year archive)
                    // permits GET; providers is the
                    // Create Report form's write and needs POST. Also in
                    // HttpMethodGuardFilter.MUTATION_INTENT_PARAMS_BY_ROUTE.
                    // Covered by GenerateTeleplanFileControllerUnitTest.
                    "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.GenerateTeleplanFileController",
                    // BC MSP Quick Billing (#4772): opening the page permits GET; add (data) and
                    // remove accept
                    // only POST, as the page sends them. Covered by
                    // QuickBillingBCSessionFormUnitTest.
                    "io.github.carlos_emr.carlos.billings.ca.bc.quickbilling.QuickBillingBCController",
                    // Messenger admin: rejects GET on form-save method invocations.
                    "io.github.carlos_emr.carlos.messenger.config.pageUtil.MsgMessengerAdminController",
                    // Provider phone editor: EditPhoneNum -> providerPhone.jsp is dual-purpose. A
                    // GET/HEAD renders
                    // the editor (view); only a POST — or a GET/HEAD carrying the faxNumber
                    // mutation param — is
                    // gated (see ProEditPhoneNumControllerUnitTest for the focused GET-rejection
                    // coverage).
                    "io.github.carlos_emr.carlos.providers.pageUtil.ProEditPhoneNumController",
                    // Provider document descriptions: read methods permit GET; write methods are
                    // POST-only.
                    "io.github.carlos_emr.carlos.provider.web.DocumentDescriptionTemplateController",
                    // Document manager: read methods permit GET; addIncomingDocument is POST-only.
                    "io.github.carlos_emr.carlos.documentManager.actions.ManageDocumentController",
                    // Admin API clients: list methods permit GET; add/delete are POST-only.
                    "io.github.carlos_emr.carlos.admin.web.ClientManageController",
                    // Schedule: all below reject GET on Save/Delete/mutation-intent params.
                    "io.github.carlos_emr.carlos.schedule.web.ScheduleCreateDateController",
                    "io.github.carlos_emr.carlos.schedule.web.ScheduleEditTemplateController",
                    "io.github.carlos_emr.carlos.schedule.web.ScheduleHolidaySettingController",
                    "io.github.carlos_emr.carlos.schedule.web.ScheduleTemplateApplyingController",
                    "io.github.carlos_emr.carlos.schedule.web.ScheduleTemplateCodeSettingController",
                    // Waitinglist: reject GET on Save/Delete submit values.
                    "io.github.carlos_emr.carlos.waitinglist.pageUtil.WLEditWaitingListNameController",
                    "io.github.carlos_emr.carlos.waitinglist.pageUtil.WLSetupDisplayWaitingListController",
                    // Prescription: reprint/reprint2 (audit writes), staging (represcribe,
                    // represcribe2, saveReRxDrugIdToStash,
                    // repcbAllLongTerm, represcribeMultiple) and saveDigitalSignature are
                    // POST-only;
                    // viewPrescribing only renders the workspace and permits GET (#3908). Covered
                    // by
                    // RxPatientWriteAuthorizationUnitTest.shouldRejectStagingOrPharmacyWrite_whenMethodIsNotPost
                    // and shouldRejectUnsafeMethod_forPrescriptionReprintDispatch below.
                    "io.github.carlos_emr.carlos.prescript.pageUtil.RxRePrescribeController",
                    // Pharmacies: search/getPharmacyInfo/... permit GET; delete, unlink,
                    // setPreferred, add,
                    // save and the legacy pharmacyAction form are POST-only (#3908). Covered by
                    // RxPatientWriteAuthorizationUnitTest.shouldRejectStagingOrPharmacyWrite_whenMethodIsNotPost.
                    "io.github.carlos_emr.carlos.prescript.pageUtil.RxManagePharmacyController",
                    // Drug-form editor gate: GET renders it for a readable patient; action=update
                    // changes the
                    // drug and rejects GET/HEAD (#3908). Covered by ViewUpdateFormControllerUnitTest.
                    "io.github.carlos_emr.carlos.prescript.gate.ViewUpdateFormController",
                    // Allergy display: the page and allergyData stay GET-compatible; method=reorder
                    // rewrites
                    // allergy positions and rejects non-POST with 405 (#3908). Covered by
                    // RxShowAllergyControllerTest.
                    "io.github.carlos_emr.carlos.prescript.pageUtil.RxShowAllergyController",
                    // Prescription stash: deletePrescribe and the legacy action=delete remove a
                    // staged card and
                    // are POST-only; setStashIndex / action=edit cursor moves stay verb-open. Issue
                    // #3871.
                    // Covered by RxStashControllerUnitTest.
                    "io.github.carlos_emr.carlos.prescript.pageUtil.RxStashController",
                    // Prescription write: updateSaveAllDrugs, the action=update* stash rewrite/save,
                    // updateReRxDrug and listPreviousInstructions are POST-only; read-only dispatches
                    // (getInstructionsAutocomplete, searchSpecialInstructions, ...) stay verb-open.
                    // Covered by RxWriteScriptControllerWriteIsolationUnitTest.
                    "io.github.carlos_emr.carlos.prescript.pageUtil.RxWriteScriptController",
                    // Drug reasons: the popup view (GET, no method) stays verb-open;
                    // method=addDrugReason /
                    // archiveReason write the chart and reject GET/HEAD. Covered by
                    // RxPatientWriteAuthorizationUnitTest.shouldRejectReasonWrite_whenMethodIsNotPost.
                    "io.github.carlos_emr.carlos.prescript.pageUtil.RxReasonController",
                    // Favourite sharing/copying writes require POST; the selection page permits
                    // GET.
                    // Targeted guard from PR #2478, covered by CopyFavoritesControllerUnitTest.
                    "io.github.carlos_emr.carlos.prescript.web.CopyFavoritesController",
                    // Satellite-sites Admin (#4700): the list, Add New Site and method=edit permit
                    // GET; method=save stores
                    // a site and must be a POST. Covered by SitesManageControllerUnitTest
                    // (shouldRefuseSave_whenNotPost).
                    "io.github.carlos_emr.carlos.commn.web.SitesManageController",
                    // Fax: queue/cancel (including the no-method fall-through to cancel) mutate and
                    // reject
                    // GET/HEAD; getPreview/getPageCount/prepareFax stay verb-open (see
                    // FaxControllerMethodGateUnitTest).
                    "io.github.carlos_emr.carlos.fax.action.FaxController",
                    // Fax admin queue: CancelFax/ResendFax/SetCompleted mutate and reject GET/HEAD
                    // before
                    // dispatch; viewFax/fetchFaxStatus stay verb-open (see
                    // ManageFaxesControllerUnitTest).
                    "io.github.carlos_emr.carlos.fax.admin.ManageFaxesController",
                    // Fax admin config: configure/restartFaxScheduler mutate and testConnection
                    // forwards
                    // submitted credentials to the provider; all three are POST-only (405 + Allow:
                    // POST for
                    // GET/HEAD and PUT/PATCH/DELETE alike);
                    // getFaxSchedularStatus/getPendingIncomingFaxes
                    // stay verb-open (see ConfigureFaxControllerUnitTest).
                    "io.github.carlos_emr.carlos.fax.admin.ConfigureFaxController",
                    // Email: only method=setResolved mutates; covered by
                    // ManageEmailsControllerUnitTest.
                    "io.github.carlos_emr.carlos.email.admin.ManageEmailsController",
                    // Security/MFA: execute() renders a view on a bare GET; only the
                    // method=resetMfa dispatch
                    // (a privileged reset of another account's MFA) is POST-only (see
                    // MfaControllerUnitTest).
                    "io.github.carlos_emr.carlos.security.MfaController",
                    // Demographic: AddRelation popup renders on a bare GET; only
                    // linkingDemo+relation mutation
                    // intent is POST-only (see AddDemographicRelationshipControllerUnitTest). Issue
                    // #3352.
                    "io.github.carlos_emr.carlos.demographic.pageUtil.AddDemographicRelationshipController",
                    // Appointment types: a bare GET (and oper=edit) renders the list/edit form;
                    // only
                    // oper=save and oper=del are POST-only (see AppointmentTypeControllerUnitTest).
                    "io.github.carlos_emr.carlos.appt.web.AppointmentTypeController",
                    // Customize Measurements ▸ Edit Measurement Group: forward=type|style|dsHTML
                    // only open an
                    // editor; forward=delete removes the group and is POST-only (issue #3335).
                    // Covered by
                    // EctSelectMeasurementGroupControllerUnitTest.
                    "io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctSelectMeasurementGroupController",
                    // Customize Measurements ▸ Add / Remove-Remap Measurement Mapping: a GET
                    // without write
                    // parameters renders the page (and its Search); identifier+loinc_code (a
                    // mapping) or id
                    // (a removal/remap) is POST-only (issue #3335). Covered by
                    // EctMeasurementMapWriteControllersUnitTest.
                    "io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctAddMeasurementMapController",
                    "io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctRemoveMeasurementMapController",
                    // BPMH form: method=save and method=print store the form and must be POST;
                    // opening it permits GET.
                    // Focused GET/HEAD cases in BpmhFormRetrieveControllerUnitTest.
                    "io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.web.BpmhFormRetrieveController",
                    // Write parameters other than `method` (#3394). Each also appears in
                    // HttpMethodGuardFilter.MUTATION_INTENT_PARAMS_BY_ROUTE, which
                    // shouldRejectGetAndHead_forEveryFilterListedWriteParameter drives against the
                    // action.
                    // Provider Privilege: opening the page permits GET; submit (Add/Delete) or
                    // buttonUpdate rewrites
                    // privilege rows and must be a POST. Covered by
                    // ProviderPrivilegeRoleWriteGuardUnitTest.
                    "io.github.carlos_emr.carlos.admin.web.ProviderPrivilegeController",
                    // Provider Role: opening and filtering permit GET; submit (a localized
                    // Add/Delete), buttonUpdate
                    // or buttonSetPrimaryRole changes a role, must be a POST and needs write.
                    // Covered by
                    // ProviderPrivilegeRoleWriteGuardUnitTest.
                    "io.github.carlos_emr.carlos.admin.web.ProviderRoleController",
                    // Dx registry report: the reports permit GET; method=editDesc rewrites a shared
                    // code description
                    // and must be a POST. Covered by DxresearchReportControllerTest
                    // (EditDescMethodGuard).
                    "io.github.carlos_emr.carlos.commn.web.DxresearchReportController",
                    // Message actions: reply, replyAll and forward open the compose page by GET;
                    // delete deletes the
                    // message and must be a POST. Covered by
                    // MsgDisplayMessagesControllerTest covers the three bulk buttons.
                    "io.github.carlos_emr.carlos.messenger.pageUtil.MsgDisplayMessagesController",
                    // MsgHandleMessagesControllerDeleteGuardUnitTest.
                    "io.github.carlos_emr.carlos.messenger.pageUtil.MsgHandleMessagesController",
                    // Key Manager Create Key: a GET without `name` opens the form; a request that
                    // names a service creates a key pair and must be a POST (#6321). Covered by
                    // KeygenCreateKeyMethodUnitTest.
                    "io.github.carlos_emr.carlos.admin.gate.ViewKeygenCreateKeyController",
                    // Update Demographic Provider: GET opens the form; ?update=... mutates and needs POST (#2863).
                    "io.github.carlos_emr.carlos.admin.web.UpdateDemographicProviderController",
                    // Manage eForm: GET serves exportEForm(); method=importEForm must be POST (#4531).
                    "io.github.carlos_emr.carlos.eform.actions.ManageEFormController",
                    // Issue/Message/DefaultEncounterIssue admin editors (#4531): save/delete/remove require POST.
                    "io.github.carlos_emr.carlos.www.IssueAdminController",
                    "io.github.carlos_emr.carlos.www.ClinicMessageController",
                    "io.github.carlos_emr.carlos.programs.web.ProgramAdminController",
                    "io.github.carlos_emr.carlos.programs.web.ProgramReferralController",
                    "io.github.carlos_emr.carlos.programs.web.ProgramWaitlistController",
                    // Consultation editors (#4620): bare GET opens edit form; delete param requires POST.
                    "io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConEditSpecialistsController",
                    "io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConEditInstitutionsController",
                    "io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConEditDepartmentsController");

    /**
     * Actions whose source contains both {@code SC_METHOD_NOT_ALLOWED} and a
     * {@code "POST".equalsIgnoreCase(...)} check but which are NOT mutators —
     * they are read-scope gates that permit GET (and HEAD, usually POST) and
     * only return 405 for truly unsupported methods like DELETE/PUT. Also
     * includes any {@code *2Action} whose only 405 branch guards an idempotent
     * probe (e.g. session heartbeat) rather than a mutation.
     *
     * <p>Keep this list minimal; any new entry means the class has both a
     * read and a mutation path and should normally be classified as a
     * {@link #CONDITIONAL_MUTATORS} entry instead.
     */
    private static final Set<String> NON_MUTATOR_GATES =
            Set.of(
                    "io.github.carlos_emr.carlos.decision.gate.AnnualReviewEditorController",
                    // CDS reads retain GET/HEAD; only the three upload/control/submission actions
                    // mutate.
                    "io.github.carlos_emr.carlos.demographic.cdsimport.web.CdsImportReportController",
                    "io.github.carlos_emr.carlos.demographic.cdsimport.web.CdsImportDiagnosticController",
                    "io.github.carlos_emr.carlos.demographic.cdsimport.web.ViewCdsImportController",
                    "io.github.carlos_emr.carlos.demographic.cdsimport.web.CdsImportStatusController",
                    "io.github.carlos_emr.carlos.demographic.cdsimport.web.LegacyCdsImportLogController",
                    "io.github.carlos_emr.carlos.demographic.cdsimport.web.CdsSourceFieldContentController",
                    "io.github.carlos_emr.carlos.demographic.cdsimport.web.ViewCdsSourceFieldsController",
                    "io.github.carlos_emr.carlos.demographic.cdsexport.web.ViewCdsExportController",
                    "io.github.carlos_emr.carlos.demographic.cdsexport.web.CdsExportStatusController",
                    "io.github.carlos_emr.carlos.demographic.cdsexport.web.CdsExportReportController",
                    "io.github.carlos_emr.carlos.encounter.pageUtil.FormExistsController",
                    // Read-scope gates — permit GET, only 405 truly unsupported methods.
                    "io.github.carlos_emr.carlos.appointment.gate.ViewAppointmentController",
                    "io.github.carlos_emr.carlos.appointment.gate.ViewAppointmentWriteController",
                    // Opens the annotation viewer. Requires _edoc write because reaching it is the
                    // first step of authoring a new document, but it only renders a page; the
                    // mutation lives in SaveAnnotatedDocumentController.
                    "io.github.carlos_emr.carlos.documentManager.actions.AnnotateDocumentController",
                    // Returns word bounding boxes for snap-to-text highlighting. Read-only.
                    "io.github.carlos_emr.carlos.documentManager.actions.DocumentTextBoxesController",
                    "io.github.carlos_emr.carlos.report.gate.ViewReportController",
                    // Report by Template CSV/XLSX download: reads the result kept for the session by
                    // its token and changes nothing, so GET and POST are served (the page posts);
                    // other methods get 405.
                    "io.github.carlos_emr.carlos.report.reportByTemplate.actions.GenerateOutFilesController",
                    // CDS 4 report results: the shared report gate plus a functional centre in use.
                    // Read-only.
                    // ECHART HISTORY: the shared report gate plus the patient's record
                    // restrictions. Read-only.
                    "io.github.carlos_emr.carlos.report.gate.ViewReportEChartHistoryController",
                    // Inline PDF preview of a stored HTML letter template; reads no patient and writes nothing.
                    "io.github.carlos_emr.carlos.report.pageUtil.PreviewPatientLetterController",
                    // DHDR consent unblock report: reads only. It accepts POST so that a patient's
                    // last name is posted, never put in an address; other methods get 405.
                    "io.github.carlos_emr.carlos.integration.dhdr.web.ViewDhdrConsentReportController",
                    // OLIS consent override report: reads only; accepts POST so last name never enters URLs.
                    "io.github.carlos_emr.carlos.integration.olis.web.ViewOlisConsentReportController",
                    // OLIS report PDF stream: reads only; accepts GET (by labNo) or POST (payload).
                    "io.github.carlos_emr.carlos.integration.olis.web.PrintOlisReportController",
                    // Ontario eReferral/eConsult consolidated PDF packet streams: read-only GET downloads.
                    "io.github.carlos_emr.carlos.integration.ereferral.web.PrintEReferralPacketController",
                    "io.github.carlos_emr.carlos.integration.ereferral.web.EReferralPdfDownloadController");

    /**
     * Package prefixes for fully audited slices currently in scope for this
     * aggregated contract test, per the acceptance criteria of the originating
     * issue.
     *
     * <p>Classes outside these prefixes are filtered out by the discovery scan
     * unless they are listed in {@link #IN_SCOPE_EXPLICIT_CLASSES}. When a new
     * slice migration lands, add its package prefix here only after the slice's
     * existing guarded actions have been audited and classified. For legacy-heavy
     * slices with a single migrated mutator, add the specific class to
     * {@link #IN_SCOPE_EXPLICIT_CLASSES} instead.
     *
     * <p>Candidate classes elsewhere in the codebase (admin, billings,
     * dxresearch, prescript, prevention, providers, lab, etc.)
     * typically have their own per-class unit tests for the POST-only
     * contract; they are expected to be folded into this aggregated test in
     * follow-up waves.
     */
    private static final List<String> IN_SCOPE_PACKAGE_PREFIXES =
            List.of(
                    // DHDR (issue #3983): new slice; its nine POST actions (the search and its
                    // printout among them) are registered above, the consent report is a read-only
                    // gate, and its GET pages (history, resume, settings, transaction log, Rx links)
                    // change nothing.
                    "io.github.carlos_emr.carlos.integration.dhdr.web.",
                    // OntarioMD OLIS v4.4: 10 POST-only mutators registered above, 2 GET/POST read
                    // gates in NON_MUTATOR_GATES, 4 GET-only views and the GET-only code lookup.
                    "io.github.carlos_emr.carlos.integration.olis.web.",
                    // Ontario eReferral-eConsult & SMART-on-FHIR v2.0 (Track 2 Batch 11c): 9 POST-only
                    // mutators registered above, 2 read-only PDF downloads, and GET View*/Resume* pages.
                    "io.github.carlos_emr.carlos.integration.ereferral.web.",
                    "io.github.carlos_emr.carlos.integration.smart.web.",
                    "io.github.carlos_emr.carlos.demographic.cdsimport.web.",
                    // Native form engine: four POST-only routes registered above; the page, asset and
                    // export are GET/HEAD reads.
                    "io.github.carlos_emr.carlos.form.engine.web.",
                    "io.github.carlos_emr.carlos.demographic.cdsexport.web.",
                    "io.github.carlos_emr.carlos.appointment.",
                    "io.github.carlos_emr.carlos.decision.",
                    // Measurements (issue #3335): every *2Action in the slice was audited; the
                    // writes are
                    // registered above and the Setup*/display actions are read-only.
                    "io.github.carlos_emr.carlos.encounter.oscarMeasurements.",
                    "io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.",
                    "io.github.carlos_emr.carlos.documentManager.",
                    "io.github.carlos_emr.carlos.hospitalReportManager.",
                    "io.github.carlos_emr.carlos.messenger.",
                    "io.github.carlos_emr.carlos.report.",
                    "io.github.carlos_emr.carlos.schedule.",
                    "io.github.carlos_emr.carlos.signature.",
                    "io.github.carlos_emr.carlos.tickler.",
                    "io.github.carlos_emr.carlos.programs.",
                    "io.github.carlos_emr.carlos.waitinglist.");

    /**
     * Individual migrated actions from legacy-heavy slices that are covered by
     * this contract before the entire slice is ready to move under
     * {@link #IN_SCOPE_PACKAGE_PREFIXES}. Keep this list short and deliberate:
     * adding a class here means it is registered in one of the contract
     * manifests above and participates in discovery drift checks.
     */
    private static final Set<String> IN_SCOPE_EXPLICIT_CLASSES =
            Set.of(
                    "io.github.carlos_emr.carlos.integration.hrm.web.FetchHrmReportsController",
                    // Ontario invoice print routes (#7154 F8), registered in unconditionalMutators().
                    "io.github.carlos_emr.carlos.commn.web.BillingInvoiceController",
                    "io.github.carlos_emr.carlos.commn.web.BillingInvoicePrintController",
                    "io.github.carlos_emr.carlos.commn.web.BillingInvoiceListPrintController",
                    "io.github.carlos_emr.carlos.flowsheet.FlowsheetController",
                    "io.github.carlos_emr.carlos.report.ClinicalReports.PageUtil.RunClinicalReportController",
                    "io.github.carlos_emr.carlos.lab.pageUtil.ForwardingRulesController",
                    "io.github.carlos_emr.carlos.providers.pageUtil.ProEditAddressController",
                    "io.github.carlos_emr.carlos.providers.pageUtil.ProEditFaxNumController",
                    "io.github.carlos_emr.carlos.providers.pageUtil.ProEditColourController",
                    "io.github.carlos_emr.carlos.provider.web.ProviderRxInteractionWarningLevelController",
                    "io.github.carlos_emr.carlos.commn.web.DemographicExtServiceController",
                    "io.github.carlos_emr.carlos.phone.review.PhoneReviewController",
                    "io.github.carlos_emr.carlos.dashboard.admin.DashboardManagerController",
                    "io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationHrmDetachController",
                    "io.github.carlos_emr.carlos.admin.lookUpLists.LookupListManagerController",
                    "io.github.carlos_emr.carlos.prescript.pageUtil.RxFavoriteGroupsController",
                    "io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil.EctImmCreateImmunizationSetConfigController",
                    "io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil.EctImmInitConfigDeleteImmuSetController",
                    // The form package is not in IN_SCOPE_PACKAGE_PREFIXES; its legacy form
                    // dispatcher registers here.
                    "io.github.carlos_emr.carlos.form.FrmController",
                    // The facility / PMmodule / commn admin dispatchers register explicitly (conditional mutators).
                    "io.github.carlos_emr.carlos.commn.web.ClinicManageController",
                    "io.github.carlos_emr.carlos.commn.web.GroupPreferenceController",
                    // measurements.web is not in IN_SCOPE_PACKAGE_PREFIXES; its data dispatcher
                    // registers here.
                    "io.github.carlos_emr.carlos.measurements.web.MeasurementDataController",
                    "io.github.carlos_emr.carlos.lab.pageUtil.FileLabsOnBehalfController",
                    // The provider.web package is not in IN_SCOPE_PACKAGE_PREFIXES; its methodMap
                    // dispatcher is
                    // registered explicitly (conditional mutator, see METHOD_MAP_DISPATCHERS).
                    "io.github.carlos_emr.carlos.provider.web.ProviderPropertyController",
                    "io.github.carlos_emr.carlos.admin.web.EchartDisplaySettingsController",
                    "io.github.carlos_emr.carlos.admin.web.LabDisplaySettingsController",
                    CHARTSPACE_LAYOUT,
                    CHARTSPACE_PHOTO,
                    "io.github.carlos_emr.carlos.admin.web.AdminNewGroupController",
                    // appt slice: AppointmentTypeController is the only migrated mutator; the appt
                    // package is
                    // not in IN_SCOPE_PACKAGE_PREFIXES, so it registers explicitly (conditional
                    // mutator).
                    "io.github.carlos_emr.carlos.appt.web.AppointmentTypeController",
                    "io.github.carlos_emr.carlos.admin.web.ClientManageController",
                    "io.github.carlos_emr.carlos.admin.web.ClinicNbrManageController",
                    "io.github.carlos_emr.carlos.admin.web.SecurityAddSecurityController",
                    "io.github.carlos_emr.carlos.admin.web.SecurityDeleteController",
                    "io.github.carlos_emr.carlos.admin.web.SecurityUpdateController",
                    "io.github.carlos_emr.carlos.admin.web.SaveProviderLinkingRulesController",
                    "io.github.carlos_emr.carlos.mds.pageUtil.PatientMatchController",
                    "io.github.carlos_emr.carlos.lab.ca.all.pageUtil.UnlinkDemographicController",
                    // BC billing administration is not in IN_SCOPE_PACKAGE_PREFIXES; the WCB
                    // correction registers explicitly.
                    "io.github.carlos_emr.carlos.billings.ca.bc.administration.TeleplanCorrectionWcbController",
                    "io.github.carlos_emr.carlos.mds.pageUtil.SendMostResponProvController",
                    "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingReProcessBillController",
                    "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingSaveBillingController",
                    "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingUpdateBillingController",
                    "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingEditCodeController",
                    "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingDeleteNoApptController",
                    "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingDeleteWithoutNoController",
                    "io.github.carlos_emr.carlos.eform.actions.UnRemEFormController",
                    "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.ManageTeleplanController",
                    "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.ReceivePaymentController",
                    "io.github.carlos_emr.carlos.billings.ca.on.web.InrBillingRecordUpdateController",
                    // BC billing (#4439 D3, D12): the Teleplan file generation and the POST-only
                    // saves registered above.
                    "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.GenerateTeleplanFileController",
                    "io.github.carlos_emr.carlos.billings.ca.bc.quickbilling.QuickBillingBCSaveController",
                    "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.SaveBillingPreferencesController",
                    "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.SaveAssocController",
                    "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.DeleteServiceCodeAssocController",
                    "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.AddReferralDocController",
                    "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingAddCodeController",
                    "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.DeletePrivateCodeController",
                    // Ontario INR Batch Billing generate actions (#7154 A8), unconditional mutators above.
                    "io.github.carlos_emr.carlos.billings.ca.on.web.ViewInrBillingGenerationController",
                    "io.github.carlos_emr.carlos.billings.ca.on.web.ViewOnInrBillingGenerationController",
                    "io.github.carlos_emr.carlos.billings.ca.bc.quickbilling.QuickBillingBCController",
                    "io.github.carlos_emr.carlos.billings.ca.on.web.BatchBillController",
                    "io.github.carlos_emr.carlos.billings.ca.on.web.BillingDocumentErrorReportUploadController",
                    "io.github.carlos_emr.carlos.billings.ca.on.web.OnMohFilesController",
                    // Ontario payments window (#7154 C1), conditional mutator above.
                    "io.github.carlos_emr.carlos.billings.ca.on.web.BillingOnPaymentsController",
                    "io.github.carlos_emr.carlos.billings.ca.on.web.ScheduleOfBenefitsUploadController",
                    "io.github.carlos_emr.carlos.billings.ca.on.web.ScheduleOfBenefitsUpdateController",
                    // Ontario Manage Billing Form add (#7154 D4), unconditional mutator above.
                    "io.github.carlos_emr.carlos.billings.ca.on.web.ManageBillingFormAddController",
                    "io.github.carlos_emr.carlos.commn.web.FlowSheetCustomController",
                    "io.github.carlos_emr.carlos.commn.web.FlowSheetDrugController",
                    "io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EctConsultationFormRequestController",
                    // (EctMeasurementsController, HealthTrackerUpdateController and EctDeleteDataController
                    // are covered by
                    // the encounter.oscarMeasurements. entry in IN_SCOPE_PACKAGE_PREFIXES.)
                    "io.github.carlos_emr.carlos.form.pageUtil.FrmSelectController",
                    "io.github.carlos_emr.carlos.form.pageUtil.FrmXmlUploadController",
                    "io.github.carlos_emr.carlos.provider.web.DocumentDescriptionTemplateController",
                    // eform slice: only these are registered; broader slice audit tracked in issue
                    // #2828.
                    "io.github.carlos_emr.carlos.eform.actions.HtmlEditController",
                    "io.github.carlos_emr.carlos.eform.actions.DelEFormController",
                    "io.github.carlos_emr.carlos.eform.actions.SaveEFormAsEDocController",
                    // Fax slice: the fax package is not in IN_SCOPE_PACKAGE_PREFIXES, so its gated
                    // mutators register explicitly (clinician queue/cancel plus the two admin
                    // actions).
                    "io.github.carlos_emr.carlos.fax.action.FaxController",
                    "io.github.carlos_emr.carlos.fax.admin.ManageFaxesController",
                    "io.github.carlos_emr.carlos.fax.admin.ConfigureFaxController",
                    "io.github.carlos_emr.carlos.email.admin.ManageEmailsController",
                    // providers slice: ProEditPhoneNumController persists the provider's rxPhone; the
                    // providers
                    // package is not in IN_SCOPE_PACKAGE_PREFIXES, so it registers explicitly here.
                    "io.github.carlos_emr.carlos.providers.pageUtil.ProEditPhoneNumController",
                    // providers slice: DeleteMyGroupMembersController deletes group memberships and is
                    // POST-only
                    // (unconditional mutator, #4515).
                    "io.github.carlos_emr.carlos.providers.pageUtil.DeleteMyGroupMembersController",
                    // encounter slice: ConsultationFaxSubmitController queues PHI faxes; the
                    // encounter package is
                    // not in IN_SCOPE_PACKAGE_PREFIXES, so this single migrated mutator registers
                    // explicitly.
                    "io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationFaxSubmitController",
                    // encounter slice: OceanEReferralAttachmentController queues attachments for Ocean eReferral (issue
                    // #3867).
                    "io.github.carlos_emr.carlos.encounter.oceanEReferal.pageUtil.OceanEReferralAttachmentController",
                    // encounter slice: EctSaveEncounterController writes the legacy editor's eChart
                    // revision (#4673).
                    "io.github.carlos_emr.carlos.encounter.pageUtil.EctSaveEncounterController",
                    // encounter slice: EctIncomingEncounterController copies a note on PEAttach=yes
                    // (#4673;
                    // conditional mutator).
                    "io.github.carlos_emr.carlos.encounter.pageUtil.EctIncomingEncounterController",
                    // security slice: MfaController's resetMfa is a POST-only privileged
                    // mutation; the security
                    // package is not in IN_SCOPE_PACKAGE_PREFIXES, so it registers explicitly
                    // (conditional mutator).
                    "io.github.carlos_emr.carlos.security.MfaController",
                    // demographic slice: AddDemographicRelationshipController is the only migrated
                    // mutator gated so
                    // far; the demographic package is not in IN_SCOPE_PACKAGE_PREFIXES, so it
                    // registers explicitly.
                    "io.github.carlos_emr.carlos.demographic.pageUtil.AddDemographicRelationshipController",
                    // email slice: EmailSendController is the only gated mutator so far; the email
                    // package is
                    // not in IN_SCOPE_PACKAGE_PREFIXES, so it registers explicitly.
                    "io.github.carlos_emr.carlos.email.action.EmailSendController",
                    // prescript slice: RxStashController's stash removal is POST-only; the prescript
                    // package is not
                    // in IN_SCOPE_PACKAGE_PREFIXES, so it registers explicitly (conditional
                    // mutator). Issue #3871.
                    "io.github.carlos_emr.carlos.prescript.pageUtil.RxStashController",
                    // prescript slice: RxWriteScriptController's save and update dispatches are
                    // POST-only
                    // (conditional mutator, #3908).
                    "io.github.carlos_emr.carlos.prescript.pageUtil.RxWriteScriptController",
                    // prescript slice: RxClearPendingController clears the named patient's stash and
                    // is POST-only
                    // (unconditional mutator, #3908).
                    "io.github.carlos_emr.carlos.prescript.pageUtil.RxClearPendingController",
                    // prescript slice: RxReasonController's add/archive drug-reason writes are
                    // POST-only; the popup
                    // view stays GET (conditional mutator, #3908).
                    "io.github.carlos_emr.carlos.prescript.pageUtil.RxReasonController",
                    // commn.web slice: the package is not in IN_SCOPE_PACKAGE_PREFIXES, so
                    // SitesManageController registers
                    // explicitly (conditional mutator, #4700).
                    "io.github.carlos_emr.carlos.commn.web.SitesManageController",
                    // prescript slice (#3908): re-prescribe staging, drug
                    // deletion/discontinue/clears and
                    // pharmacy links are POST-only.
                    "io.github.carlos_emr.carlos.prescript.pageUtil.RxRePrescribeController",
                    "io.github.carlos_emr.carlos.prescript.pageUtil.RxDeleteRxController",
                    "io.github.carlos_emr.carlos.prescript.pageUtil.RxManagePharmacyController",
                    "io.github.carlos_emr.carlos.prescript.pageUtil.RxDeleteAllergyController",
                    "io.github.carlos_emr.carlos.prescript.pageUtil.RxUseFavoriteController",
                    "io.github.carlos_emr.carlos.prescript.pageUtil.RxAddFavoriteController",
                    "io.github.carlos_emr.carlos.prescript.pageUtil.RxUpdateFavoriteController",
                    "io.github.carlos_emr.carlos.prescript.pageUtil.RxDeleteFavoriteController",
                    "io.github.carlos_emr.carlos.prescript.gate.ViewUpdateFormController",
                    "io.github.carlos_emr.carlos.prescript.pageUtil.RxShowAllergyController",
                    "io.github.carlos_emr.carlos.prescript.web.RxHideCppController",
                    "io.github.carlos_emr.carlos.prescript.web.RxReorderController",
                    "io.github.carlos_emr.carlos.prescript.pageUtil.RxChooseDrugController",
                    "io.github.carlos_emr.carlos.prescript.pageUtil.RxAddAllergyController",
                    "io.github.carlos_emr.carlos.prescript.pageUtil.RxWriteToEncounterController",
                    "io.github.carlos_emr.carlos.prescript.web.CopyFavoritesController",
                    // The form package is not in IN_SCOPE_PACKAGE_PREFIXES; the BPMH form's
                    // dispatcher registers here.
                    "io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.web.BpmhFormRetrieveController",
                    // admin.web and commn.web are not in IN_SCOPE_PACKAGE_PREFIXES; these gate
                    // writes named by
                    // parameters other than `method` (#3394; conditional mutators).
                    "io.github.carlos_emr.carlos.admin.web.ProviderPrivilegeController",
                    "io.github.carlos_emr.carlos.admin.web.ProviderRoleController",
                    "io.github.carlos_emr.carlos.commn.web.DxresearchReportController",
                    // admin.gate is not in IN_SCOPE_PACKAGE_PREFIXES; Key Manager Create Key
                    // registers explicitly (conditional on `name`, #6321).
                    "io.github.carlos_emr.carlos.admin.gate.ViewKeygenCreateKeyController",
                    "io.github.carlos_emr.carlos.prescript.pageUtil.RxUpdateDrugrefController",
                    "io.github.carlos_emr.carlos.admin.web.UpdateDemographicProviderController",
                    "io.github.carlos_emr.carlos.demographic.pageUtil.DemographicMergeRecordController",
                    "io.github.carlos_emr.carlos.demographic.pageUtil.DeleteDemographicRelationshipController",
                    "io.github.carlos_emr.carlos.casemgmt.web.ClientImageController",
                    "io.github.carlos_emr.carlos.eform.actions.AddEFormController",
                    "io.github.carlos_emr.carlos.eform.EFormAttachDocsController",
                    "io.github.carlos_emr.carlos.eform.actions.RestoreEFormController",
                    "io.github.carlos_emr.carlos.eform.actions.DelImageController",
                    "io.github.carlos_emr.carlos.eform.EformLogErrorController",
                    "io.github.carlos_emr.carlos.eform.actions.RemEFormController",
                    "io.github.carlos_emr.carlos.eform.actions.AddGroupController",
                    "io.github.carlos_emr.carlos.eform.actions.AddToGroupController",
                    "io.github.carlos_emr.carlos.eform.actions.DeleteGroupController",
                    "io.github.carlos_emr.carlos.eform.actions.RemoveFromGroupController",
                    "io.github.carlos_emr.carlos.eform.actions.ManageEFormController",
                    "io.github.carlos_emr.carlos.eform.upload.HtmlUploadController",
                    "io.github.carlos_emr.carlos.eform.upload.ImageUploadController",
                    "io.github.carlos_emr.carlos.www.IssueAdminController",
                    "io.github.carlos_emr.carlos.www.ClinicMessageController");

    @ParameterizedTest(name = "{0} rejects GET and HEAD without side-effects")
    @MethodSource("unconditionalMutators")
    @DisplayName(
            "should reject GET/HEAD with 405 (or SecurityException) and fire no mutation"
                    + " dependency")
    void shouldRejectGetAndHead_withoutAnyMutationSideEffect(
            String className, String privilegeObject, String privilegeLevel) throws Exception {
        // Drive both GET and HEAD against every registered unconditional
        // mutator. All known gates guard with "POST".equalsIgnoreCase(method),
        // so both non-POST verbs take the same reject path — but the issue's
        // acceptance criteria calls out both verbs explicitly.
        assertRejectsUnsafeMethod(className, privilegeObject, privilegeLevel, "GET");
        assertRejectsUnsafeMethod(className, privilegeObject, privilegeLevel, "HEAD");
    }

    @ParameterizedTest
    @ValueSource(strings = {"add", "delete", "revokeToken"})
    @DisplayName("ClientManageController should reject GET for mutation dispatches")
    void shouldRejectGet_forClientManageMutationDispatch(String method) throws Exception {
        assertRejectsUnsafeMethod(
                "io.github.carlos_emr.carlos.admin.web.ClientManageController",
                "_admin",
                "w",
                "GET",
                Map.of("method", method));
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("ClinicManageController and GroupPreferenceController should reject unsafe methods for write dispatches")
    void shouldRejectUnsafeMethod_forClinicManageAndGroupPreferenceWriteDispatch(String httpMethod) throws Exception {
        assertRejectsUnsafeMethod(
                "io.github.carlos_emr.carlos.commn.web.ClinicManageController",
                "_admin",
                "w",
                httpMethod,
                Map.of("method", "update"));
        assertRejectsUnsafeMethod(
                "io.github.carlos_emr.carlos.commn.web.GroupPreferenceController",
                "_admin",
                "w",
                httpMethod,
                Map.of("method", "save"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("ManageDocumentController should reject unsafe methods for addIncomingDocument")
    void shouldRejectUnsafeMethod_forManageDocumentAddIncomingDocumentDispatch(String httpMethod)
            throws Exception {
        assertRejectsUnsafeMethod(
                "io.github.carlos_emr.carlos.documentManager.actions.ManageDocumentController",
                "_edoc",
                "w",
                httpMethod,
                Map.of("method", "addIncomingDocument"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("EditTicklerController should reject unsafe methods for the edit dispatch")
    void shouldRejectUnsafeMethod_forTicklerEditDispatch(String httpMethod) throws Exception {
        assertRejectsUnsafeMethod(
                "io.github.carlos_emr.carlos.tickler.pageUtil.EditTicklerController",
                "_tickler",
                "u",
                httpMethod,
                Map.of("method", "editTickler"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"update", "copy"})
    @DisplayName("CopyFavoritesController should reject GET and HEAD for either write dispatch")
    void shouldRejectUnsafeMethod_forCopyFavoritesMutationDispatch(String dispatch)
            throws Exception {
        for (String httpMethod : List.of("GET", "HEAD")) {
            assertRejectsUnsafeMethod(
                    "io.github.carlos_emr.carlos.prescript.web.CopyFavoritesController",
                    "_rx",
                    "w",
                    httpMethod,
                    Map.of("dispatch", dispatch));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"reprint", "reprint2"})
    @DisplayName("Prescription reprint audit writes should reject GET and HEAD")
    void shouldRejectUnsafeMethod_forPrescriptionReprintDispatch(String method) throws Exception {
        for (String httpMethod : List.of("GET", "HEAD")) {
            assertRejectsUnsafeMethod(
                    "io.github.carlos_emr.carlos.prescript.pageUtil.RxRePrescribeController",
                    "_rx",
                    "w",
                    httpMethod,
                    Map.of(
                            "method",
                            method,
                            "scriptNo",
                            "12",
                            "drugList",
                            "12",
                            "demographicNo",
                            "1"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("DxresearchReportController should reject unsafe methods for the editDesc write")
    void shouldRejectUnsafeMethod_forDxresearchReportEditDesc(String httpMethod) throws Exception {
        assertRejectsUnsafeMethod(
                "io.github.carlos_emr.carlos.commn.web.DxresearchReportController",
                "_report",
                "r",
                httpMethod,
                Map.of(
                        "method",
                        "editDesc",
                        "editingCodeType",
                        "icd9",
                        "editingCodeCode",
                        "250",
                        "editingCodeDesc",
                        "FAKE description"));
    }

    static Stream<Arguments> conditionalMethodMutators() {
        return Stream.of(
                // Ontario payments window (#7154 C1): the two write dispatches.
                Arguments.of("io.github.carlos_emr.carlos.billings.ca.on.web.BillingOnPaymentsController",
                        "_billing", "w", "savePayment"),
                Arguments.of("io.github.carlos_emr.carlos.billings.ca.on.web.BillingOnPaymentsController",
                        "_billing", "w", "deletePayment"),
                Arguments.of("io.github.carlos_emr.carlos.prescript.pageUtil.RxUpdateDrugrefController",
                        "_admin", "w", "updateDB"),
                Arguments.of("io.github.carlos_emr.carlos.www.IssueAdminController", "_admin", "w", "save"),
                Arguments.of("io.github.carlos_emr.carlos.www.IssueAdminController", "_admin", "w", "delete"),
                Arguments.of("io.github.carlos_emr.carlos.www.ClinicMessageController", "_admin", "w", "save"),
                Arguments.of("io.github.carlos_emr.carlos.www.ClinicMessageController", "_admin", "w", "expire"),
                Arguments.of("io.github.carlos_emr.carlos.www.ClinicMessageController", "_admin", "w", "delete"),
                Arguments.of("io.github.carlos_emr.carlos.programs.web.ProgramAdminController", "_admin", "w", "save"),
                Arguments.of("io.github.carlos_emr.carlos.programs.web.ProgramAdminController", "_admin", "w", "activate"),
                Arguments.of("io.github.carlos_emr.carlos.programs.web.ProgramAdminController", "_admin", "w", "deactivate"),
                Arguments.of("io.github.carlos_emr.carlos.programs.web.ProgramAdminController", "_admin", "w", "addStaff"),
                Arguments.of("io.github.carlos_emr.carlos.programs.web.ProgramAdminController", "_admin", "w", "removeStaff"),
                Arguments.of("io.github.carlos_emr.carlos.programs.web.ProgramReferralController", "_program", "w", "refer"),
                Arguments.of("io.github.carlos_emr.carlos.programs.web.ProgramWaitlistController", "_program", "w", "enroll"),
                Arguments.of("io.github.carlos_emr.carlos.programs.web.ProgramWaitlistController", "_program", "w", "hold"),
                Arguments.of("io.github.carlos_emr.carlos.programs.web.ProgramWaitlistController", "_program", "w", "resume"),
                Arguments.of("io.github.carlos_emr.carlos.programs.web.ProgramWaitlistController", "_program", "w", "complete"),
                Arguments.of("io.github.carlos_emr.carlos.programs.web.ProgramWaitlistController", "_program", "w", "decline"),
                Arguments.of("io.github.carlos_emr.carlos.programs.web.ProgramWaitlistController", "_program", "w", "withdraw"));
    }

    @ParameterizedTest(name = "{0} method={3} rejects GET and HEAD")
    @MethodSource("conditionalMethodMutators")
    void shouldRejectGetAndHead_forConditionalMethodMutators(
            String className, String privilegeObject, String privilegeLevel, String method) throws Exception {
        for (String verb : List.of("GET", "HEAD")) {
            assertRejectsUnsafeMethod(
                    className, privilegeObject, privilegeLevel, verb, Map.of("method", method));
        }
    }

    @ParameterizedTest(name = "DemographicMergeRecordController {0} returns 405 with Allow: POST")
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldReturnMethodNotAllowedWithAllowPost_forDemographicMergeRecordController(String httpMethod) {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        DemographicDao demographicDao = mock(DemographicDao.class);
        PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
        MockHttpServletRequest request = new MockHttpServletRequest(httpMethod, "/carlos/demographic/MergeRecords");
        request.setContextPath("/carlos");
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (MockedStatic<CurrentRequest> servletCtx = mockStatic(CurrentRequest.class)) {
            servletCtx.when(CurrentRequest::getRequest).thenReturn(request);
            servletCtx.when(CurrentRequest::getResponse).thenReturn(response);

            DemographicMergeRecordController action = new DemographicMergeRecordController(
                    securityInfoManager, demographicDao, transactionManager);
            String result = action.execute();

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            verifyNoInteractions(demographicDao, transactionManager);
        }
    }

    /**
     * The privilege each action behind {@link HttpMethodGuardFilter#MUTATION_INTENT_PARAMS_BY_ROUTE}
     * checks before its method guard, as {@code {securityObject, level}}. A route added to that table
     * needs an entry here, or {@link #filterListedWriteParameters()} fails.
     */
    private static final Map<String, String[]> FILTER_LISTED_ROUTE_PRIVILEGES =
            Map.ofEntries(
                    Map.entry("io.github.carlos_emr.carlos.integration.oneid.web.OneIdDirectChallengeController",
                            new String[] {"", ""}),
                    Map.entry("io.github.carlos_emr.carlos.integration.oneid.web.OneIdLinkConfirmController",
                            new String[] {"", ""}),
                    Map.entry("io.github.carlos_emr.carlos.integration.oneid.web.OneIdUaoSelectController",
                            new String[] {"", ""}),
                    Map.entry("io.github.carlos_emr.carlos.dashboard.admin.DashboardManagerController",
                            new String[] {"_dashboardManager", "r"}),
                    Map.entry("io.github.carlos_emr.carlos.prescript.pageUtil.RxFavoriteGroupsController",
                            new String[] {"_rx", "u"}),
                    Map.entry("io.github.carlos_emr.carlos.admin.web.ProviderPrivilegeController",
                            new String[] {"_admin", "w"}),
                    Map.entry("io.github.carlos_emr.carlos.admin.web.ProviderRoleController",
                            new String[] {"_admin", "r"}),
                    Map.entry("io.github.carlos_emr.carlos.messenger.pageUtil.MsgDisplayMessagesController",
                            new String[] {"_msg", "r"}),
                    Map.entry("io.github.carlos_emr.carlos.messenger.pageUtil.MsgHandleMessagesController",
                            new String[] {"_msg", "r"}),
                    Map.entry("io.github.carlos_emr.carlos.form.pageUtil.FrmSelectController",
                            new String[] {"_form", "w"}),
                    Map.entry("io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.GenerateTeleplanFileController",
                            new String[] {"_billing", "w"}),
                    Map.entry("io.github.carlos_emr.carlos.admin.gate.ViewKeygenCreateKeyController",
                            new String[] {"_admin", "w"}),
                    Map.entry("io.github.carlos_emr.carlos.report.ClinicalReports.PageUtil.RunClinicalReportController",
                            new String[] {"_report", "r"}),
                    Map.entry("io.github.carlos_emr.carlos.lab.pageUtil.ForwardingRulesController",
                            new String[] {"_lab", "w"}),
                    Map.entry("io.github.carlos_emr.carlos.providers.pageUtil.ProEditAddressController",
                            new String[] {"_pref", "w"}),
                    Map.entry("io.github.carlos_emr.carlos.providers.pageUtil.ProEditFaxNumController",
                            new String[] {"_pref", "w"}),
                    Map.entry("io.github.carlos_emr.carlos.providers.pageUtil.ProEditColourController",
                            new String[] {"_pref", "w"}),
                    Map.entry("io.github.carlos_emr.carlos.admin.web.UpdateDemographicProviderController",
                            new String[] {"_admin.misc", "r"}),
                    Map.entry("io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConEditSpecialistsController",
                            new String[] {"_admin,_admin.consult", "w"}),
                    Map.entry("io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConEditInstitutionsController",
                            new String[] {"_admin,_admin.consult", "w"}),
                    Map.entry("io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConEditDepartmentsController",
                            new String[] {"_admin,_admin.consult", "w"}),
                    Map.entry("io.github.carlos_emr.carlos.report.gate.ReportFormConfigController",
                            new String[] {"_report", "w"}),
                    Map.entry("io.github.carlos_emr.carlos.report.gate.ReportFormDemoConfigController",
                            new String[] {"_report", "w"}),
                    Map.entry("io.github.carlos_emr.carlos.report.gate.ReportFormCaptionController",
                            new String[] {"_report", "w"}),
                    Map.entry("io.github.carlos_emr.carlos.report.gate.ReportFormOrderController",
                            new String[] {"_report", "w"}),
                    Map.entry("io.github.carlos_emr.carlos.report.gate.ReportFormRecordController",
                            new String[] {"_report", "w"}));

    /**
     * One case per route and write parameter in {@link HttpMethodGuardFilter#MUTATION_INTENT_PARAMS_BY_ROUTE},
     * with the action class behind that address. The filter is only the
     * backstop: the action must refuse the GET itself, so a route listed there without its own guard
     * fails here (issue #3394).
     */
    static Stream<Arguments> filterListedWriteParameters() throws Exception {
        Map<String, String> classByRoute = pageControllersByRoute();
        List<Arguments> out = new ArrayList<>();
        for (Map.Entry<String, Set<String>> route :
                new java.util.TreeMap<>(HttpMethodGuardFilter.MUTATION_INTENT_PARAMS_BY_ROUTE)
                        .entrySet()) {
            String className = classByRoute.get(route.getKey());
            assertThat(className)
                    .as(
                            "HttpMethodGuardFilter lists route %s, but no page is mapped"
                                    + " there",
                            route.getKey())
                    .isNotNull();
            assertThat(FILTER_LISTED_ROUTE_PRIVILEGES)
                    .as(
                            "add %s (route %s) to FILTER_LISTED_ROUTE_PRIVILEGES",
                            className, route.getKey())
                    .containsKey(className);
            for (String param : new TreeSet<>(route.getValue())) {
                out.add(Arguments.of(route.getKey(), className, param));
            }
        }
        return out.stream();
    }

    @ParameterizedTest(name = "{0} with {2} rejects GET and HEAD in {1}")
    @MethodSource("filterListedWriteParameters")
    @DisplayName(
            "every filter-listed write parameter should be refused by the action itself for GET and"
                    + " HEAD")
    void shouldRejectGetAndHead_forEveryFilterListedWriteParameter(
            String route, String className, String param) throws Exception {
        String[] privilege = FILTER_LISTED_ROUTE_PRIVILEGES.get(className);
        for (String httpMethod : List.of("GET", "HEAD")) {
            // A non-English label proves the guard keys on the parameter's presence, not its value.
            assertRejectsUnsafeMethod(
                    className,
                    privilege[0],
                    privilege[1],
                    httpMethod,
                    Map.of(param, "Ajouter", "messageNo", "1"));
        }
    }

    static Stream<Arguments> filterListedWriteMethods() throws Exception {
        Map<String, String> classByRoute = pageControllersByRoute();
        List<Arguments> out = new ArrayList<>();
        for (var route : HttpMethodGuardFilter.MUTATOR_METHOD_VALUES_BY_ROUTE.entrySet()) {
            String className = classByRoute.get(route.getKey());
            assertThat(className).as("page for %s", route.getKey()).isNotNull();
            for (String method : new TreeSet<>(route.getValue())) {
                out.add(Arguments.of(className, method));
            }
        }
        return out.stream();
    }

    private static final Map<String, String[]> FILTER_LISTED_METHOD_PRIVILEGES = Map.of(
            "io.github.carlos_emr.carlos.eform.actions.ManageEFormController",
            new String[] {"_admin.eform", "w"});

    @ParameterizedTest
    @MethodSource("filterListedWriteMethods")
    void shouldRejectGetAndHead_forEveryFilterListedMethodValue(String className, String method) throws Exception {
        String[] privilege = FILTER_LISTED_METHOD_PRIVILEGES.getOrDefault(className, new String[] {"_admin", "w"});
        for (String httpMethod : List.of("GET", "HEAD")) {
            assertRejectsUnsafeMethod(className, privilege[0], privilege[1], httpMethod, Map.of("method", method));
        }
    }

    /** The class behind every address of a page. */
    private static Map<String, String> pageControllersByRoute() {
        return PageRoutes.all().stream()
                .collect(Collectors.toMap(PageRoutes.Route::address, PageRoutes.Route::controller));
    }

    /**
     * Actions that dispatch through a {@code methodMap} of named handlers, filled by a {@code @PostConstruct}
     * {@code init()}. Every entry whose name does not start with {@code view} writes or removes something, so
     * each must refuse GET and HEAD. {@link #methodMapWriteDispatches()} reads the entries from the action
     * itself, so a new unguarded write fails here with no manifest edit, and
     * {@link #methodMapDispatchersMustBeRegistered()} keeps this list complete.
     */
    private static final Set<String> METHOD_MAP_DISPATCHERS =
            Set.of("io.github.carlos_emr.carlos.provider.web.ProviderPropertyController");

    @SuppressWarnings("unchecked")
    static Stream<Arguments> methodMapWriteDispatches() throws Exception {
        List<Arguments> out = new ArrayList<>();
        for (String className : new TreeSet<>(METHOD_MAP_DISPATCHERS)) {
            Class<?> actionClass = Class.forName(className);
            Map<String, ?> methodMap;
            try (MockedStatic<SpringUtils> springUtils = mockStatic(SpringUtils.class);
                    MockedStatic<CurrentRequest> servletCtx =
                            mockStatic(CurrentRequest.class)) {
                springUtils
                        .when(() -> SpringUtils.getBean(any(Class.class)))
                        .thenAnswer(inv -> Mockito.mock((Class<?>) inv.getArgument(0)));
                servletCtx
                        .when(CurrentRequest::getRequest)
                        .thenReturn(new MockHttpServletRequest());
                servletCtx
                        .when(CurrentRequest::getResponse)
                        .thenReturn(new MockHttpServletResponse());
                Object action = actionClass.getDeclaredConstructor().newInstance();
                actionClass.getMethod("init").invoke(action);
                java.lang.reflect.Field field = actionClass.getDeclaredField("methodMap");
                field.setAccessible(true);
                methodMap = (Map<String, ?>) field.get(action);
            }
            new TreeSet<>(methodMap.keySet())
                    .stream()
                            .filter(name -> !name.startsWith("view"))
                            .forEach(name -> out.add(Arguments.of(className, name)));
        }
        return out.stream();
    }

    @ParameterizedTest(name = "{0} method={1} rejects GET and HEAD")
    @MethodSource("methodMapWriteDispatches")
    @DisplayName("every methodMap write dispatch should reject GET and HEAD without side-effects")
    void shouldRejectGetAndHead_forEveryMethodMapWriteDispatch(String className, String dispatch)
            throws Exception {
        for (String httpMethod : List.of("GET", "HEAD")) {
            // The privilege tuple is only consulted if authorization runs before the method guard.
            assertRejectsUnsafeMethod(
                    className, "_lab", "w", httpMethod, Map.of("method", dispatch));
        }
    }

    @Test
    @DisplayName(
            "discovery: every page class dispatching through a methodMap must be in"
                    + " METHOD_MAP_DISPATCHERS")
    void methodMapDispatchersMustBeRegistered() throws IOException {
        Path sourceRoot = Paths.get("src", "main", "java");
        assertThat(sourceRoot)
                .as("Expected src/main/java relative to the test working directory")
                .exists();
        Set<String> found = new TreeSet<>();
        for (String className : pageClasses()) {
            if (Files.readString(source(sourceRoot, className)).contains("methodMap.put(")) {
                found.add(className);
            }
        }
        assertThat(found)
                .as(
                        "page classes that dispatch through a methodMap; register each in"
                            + " METHOD_MAP_DISPATCHERS so its write dispatches are driven with GET"
                            + " and HEAD")
                .isEqualTo(new TreeSet<>(METHOD_MAP_DISPATCHERS));
    }

    private static void assertRejectsUnsafeMethod(
            String className, String privilegeObject, String privilegeLevel, String httpMethod)
            throws Exception {
        assertRejectsUnsafeMethod(
                className, privilegeObject, privilegeLevel, httpMethod, Collections.emptyMap());
    }

    private static void assertRejectsUnsafeMethod(
            String className,
            String privilegeObject,
            String privilegeLevel,
            String httpMethod,
            Map<String, String> requestParams)
            throws Exception {

        Class<?> actionClass = Class.forName(className);

        // Mock SecurityInfoManager granting the declared privilege — we want the
        // GET rejection to land regardless of whether the class checks privilege
        // before or after the method check.
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        // Grant every privilege so auth never stands in the way of the
        // method-check path. Some actions check multiple privileges (e.g.
        // DbReportAgeSexController accepts either _report r or _admin.reporting r).
        // Use nullable(String.class), not isNull(), so this broad grant covers
        // both null and non-null demographic/context targets.
        when(securityInfoManager.hasPrivilege(
                        any(LoggedInInfo.class),
                        any(String.class),
                        any(String.class),
                        nullable(String.class)))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(
                        any(LoggedInInfo.class), any(String.class), any(String.class), anyInt()))
                .thenReturn(true);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod(httpMethod);
        request.setContextPath("/carlos");
        requestParams.forEach(request::addParameter);
        MockHttpServletResponse response = new MockHttpServletResponse();

        Map<Class<?>, Object> autoMocks = new HashMap<>();
        CarlosMethodSecurity methodSecurity = mock(CarlosMethodSecurity.class);
        when(methodSecurity.hasAdminWrite()).thenReturn(true);
        when(methodSecurity.hasPrivilege(any(String.class), any(String.class))).thenReturn(true);

        try (MockedStatic<CurrentRequest> servletCtx =
                        mockStatic(CurrentRequest.class);
                MockedStatic<LoggedInInfo> loggedInInfo = mockStatic(LoggedInInfo.class);
                MockedStatic<SpringUtils> springUtils = mockStatic(SpringUtils.class);
                MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {

            servletCtx.when(CurrentRequest::getRequest).thenReturn(request);
            servletCtx.when(CurrentRequest::getResponse).thenReturn(response);

            LoggedInInfo sessionInfo = mock(LoggedInInfo.class);
            when(sessionInfo.getLoggedInProviderNo()).thenReturn("999998");
            loggedInInfo
                    .when(
                            () ->
                                    LoggedInInfo.getLoggedInInfoFromSession(
                                            any(HttpServletRequest.class)))
                    .thenReturn(sessionInfo);

            // Auto-mock every bean SpringUtils.getBean is asked for. Cache so
            // the same Class always returns the same mock (actions typically
            // resolve their beans once at construction time, but some call
            // getBean inline inside execute()).
            springUtils
                    .when(() -> SpringUtils.getBean(any(Class.class)))
                    .thenAnswer(
                            inv -> {
                                Class<?> beanType = inv.getArgument(0);
                                if (beanType.equals(SecurityInfoManager.class)) {
                                    return securityInfoManager;
                                }
                                if (beanType.equals(CarlosMethodSecurity.class)) {
                                    return methodSecurity;
                                }
                                return autoMocks.computeIfAbsent(beanType, Mockito::mock);
                            });

            Object action = instantiateAction(actionClass, securityInfoManager, autoMocks);

            Throwable caught = null;
            Object result = null;
            try {
                result = actionClass.getMethod("execute").invoke(action);
            } catch (InvocationTargetException ite) {
                caught = ite.getTargetException();
            }

            if (caught != null) {
                // SecurityException is an acceptable reject mode for actions
                // that check privilege before HTTP method. The test session
                // granted every privilege, so a SecurityException here only
                // happens if the action explicitly throws on the reject path.
                assertThat(caught)
                        .as(
                                "%s to mutator %s must be rejected; if thrown, must be"
                                        + " SecurityException",
                                httpMethod, className)
                        .isInstanceOf(SecurityException.class);
            } else {
                assertThat(result)
                        .as(
                                "%s to mutator %s must return NONE after sending 405",
                                httpMethod, className)
                        .isEqualTo(PageSupport.NONE);
                assertThat(response.getStatus())
                        .as("%s to mutator %s must send 405", httpMethod, className)
                        .isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            }

            // No mutation dependency — DAOs, managers, event publishers —
            // should have been invoked on the reject path. SecurityInfoManager
            // is excluded above (it is an auth gate, not a mutation dep) and is
            // not put in the autoMocks map to begin with.
            for (Map.Entry<Class<?>, Object> entry : autoMocks.entrySet()) {
                verifyNoInteractions(entry.getValue());
            }
            assertDeclaredPrivilegeWasCheckedIfAuthWasReached(
                    securityInfoManager, className, privilegeObject, privilegeLevel, httpMethod);
        }
    }

    private static Object instantiateAction(
            Class<?> actionClass,
            SecurityInfoManager securityInfoManager,
            Map<Class<?>, Object> autoMocks)
            throws Exception {
        if (Set.of(
                        "io.github.carlos_emr.carlos.demographic.cdsimport.web",
                        "io.github.carlos_emr.carlos.demographic.cdsexport.web",
                        "io.github.carlos_emr.carlos.form.engine.web")
                .contains(actionClass.getPackageName())) {
            // CDS and native form actions use one explicit constructor; method rejection must run before any
            // injected service.
            var constructors = actionClass.getConstructors();
            assertThat(constructors).as("one constructor for the CDS action boundary").hasSize(1);
            Class<?>[] types = constructors[0].getParameterTypes();
            Object[] arguments = new Object[types.length];
            for (int index = 0; index < types.length; index++) {
                arguments[index] = autoMocks.computeIfAbsent(types[index], Mockito::mock);
            }
            return constructors[0].newInstance(arguments);
        }
        if (actionClass.equals(ViewBillingCorrectionValidController.class)) {
            return new ViewBillingCorrectionValidController(
                    securityInfoManager,
                    (BillingCorrectionSubmitService) autoMocks.computeIfAbsent(
                            BillingCorrectionSubmitService.class, Mockito::mock));
        }
        if ("io.github.carlos_emr.carlos.integration.dhdr.web".equals(actionClass.getPackageName())
                || "io.github.carlos_emr.carlos.integration.olis.web".equals(actionClass.getPackageName())) {
            // DHDR and OLIS actions take one constructor. The shared granting SecurityInfoManager
            // stands in for theirs, so the declared tuple is checked on it; every other dependency
            // is an auto-mock that the reject path must not touch.
            var constructors = actionClass.getConstructors();
            assertThat(constructors).as("one constructor for the DHDR/OLIS action").hasSize(1);
            Class<?>[] types = constructors[0].getParameterTypes();
            Object[] arguments = new Object[types.length];
            for (int index = 0; index < types.length; index++) {
                arguments[index] = types[index].equals(SecurityInfoManager.class)
                        ? securityInfoManager
                        : autoMocks.computeIfAbsent(types[index], Mockito::mock);
            }
            return constructors[0].newInstance(arguments);
        }
        if (actionClass.equals(DelEFormController.class)) {
            return new DelEFormController(securityInfoManager);
        }
        if (actionClass.equals(RestoreEFormController.class)) {
            return new RestoreEFormController(securityInfoManager);
        }
        if (actionClass.equals(EctDefineNewMeasurementGroupController.class)) {
            return new EctDefineNewMeasurementGroupController(
                    securityInfoManager,
                    (MeasurementGroupCreationService)
                            autoMocks.computeIfAbsent(
                                    MeasurementGroupCreationService.class, Mockito::mock));
        }
        if (actionClass.equals(EctAddMeasurementGroupController.class)) {
            return new EctAddMeasurementGroupController(
                    securityInfoManager,
                    (MeasurementGroupCreationService)
                            autoMocks.computeIfAbsent(
                                    MeasurementGroupCreationService.class, Mockito::mock));
        }
        if (actionClass.equals(OceanEReferralAttachmentController.class)) {
            return new OceanEReferralAttachmentController(
                    securityInfoManager,
                    (DocumentAttachmentManager)
                            autoMocks.computeIfAbsent(
                                    DocumentAttachmentManager.class, Mockito::mock),
                    (EReferAttachmentDao)
                            autoMocks.computeIfAbsent(EReferAttachmentDao.class, Mockito::mock),
                    (AttachmentOwnershipService)
                            autoMocks.computeIfAbsent(
                                    AttachmentOwnershipService.class, Mockito::mock),
                    (PlatformTransactionManager)
                            autoMocks.computeIfAbsent(
                                    PlatformTransactionManager.class, Mockito::mock));
        }
        if (actionClass.equals(SecurityDeleteController.class)) {
            CarlosMethodSecurity methodSecurity = mock(CarlosMethodSecurity.class);
            when(methodSecurity.hasAdminWrite()).thenReturn(true);
            SecurityDao securityDao =
                    (SecurityDao) autoMocks.computeIfAbsent(SecurityDao.class, Mockito::mock);
            UserAdminTargetValidator targetValidator =
                    (UserAdminTargetValidator) autoMocks.computeIfAbsent(UserAdminTargetValidator.class, Mockito::mock);
            io.github.carlos_emr.carlos.security.AccountAccessRevocationService revocations =
                    (io.github.carlos_emr.carlos.security.AccountAccessRevocationService)
                            autoMocks.computeIfAbsent(
                                    io.github.carlos_emr.carlos.security.AccountAccessRevocationService.class,
                                    Mockito::mock);
            return new SecurityDeleteController(securityDao, methodSecurity, targetValidator, revocations);
        }
        if (actionClass.equals(SecurityAddSecurityController.class)) {
            CarlosMethodSecurity methodSecurity = mock(CarlosMethodSecurity.class);
            when(methodSecurity.hasAdminWrite()).thenReturn(true);
            return new SecurityAddSecurityController(methodSecurity);
        }
        if (actionClass.equals(SaveProviderLinkingRulesController.class)) {
            ProviderLinkingRulesService rules =
                    (ProviderLinkingRulesService)
                            autoMocks.computeIfAbsent(
                                    ProviderLinkingRulesService.class, Mockito::mock);
            return new SaveProviderLinkingRulesController(securityInfoManager, rules);
        }
        if (actionClass.equals(DeleteMyGroupMembersController.class)) {
            MyGroupMembershipService memberships =
                    (MyGroupMembershipService)
                            autoMocks.computeIfAbsent(
                                    MyGroupMembershipService.class, Mockito::mock);
            return new DeleteMyGroupMembersController(securityInfoManager, memberships);
        }
        if (actionClass.equals(SecurityUpdateController.class)) {
            CarlosMethodSecurity methodSecurity = mock(CarlosMethodSecurity.class);
            when(methodSecurity.hasAdminWrite()).thenReturn(true);
            SecurityRecordUpdateService securityRecords = (SecurityRecordUpdateService)
                    autoMocks.computeIfAbsent(SecurityRecordUpdateService.class, Mockito::mock);
            UserAdminTargetValidator targetValidator =
                    (UserAdminTargetValidator) autoMocks.computeIfAbsent(UserAdminTargetValidator.class, Mockito::mock);
            return new SecurityUpdateController(methodSecurity, securityRecords, targetValidator);
        }
        if (Set.of(
                        "io.github.carlos_emr.carlos.decision.gate.SaveAnnualReviewRiskController",
                        "io.github.carlos_emr.carlos.decision.gate.SaveAnnualReviewChecklistController",
                        CHARTSPACE_LAYOUT,
                        CHARTSPACE_PHOTO,
                        SCHEDULE_WORKSPACE_STATUS,
                        SCHEDULE_WORKSPACE_MOVE,
                        SCHEDULE_WORKSPACE_CONTEXT,
                        "io.github.carlos_emr.carlos.billings.ca.on.web.ViewInrBillingGenerationController",
                        "io.github.carlos_emr.carlos.billings.ca.on.web.ViewOnInrBillingGenerationController",
                        "io.github.carlos_emr.carlos.billings.ca.on.web.ScheduleOfBenefitsUpdateController",
                        "io.github.carlos_emr.carlos.integration.ereferral.web.SendEReferralMessageController",
                        "io.github.carlos_emr.carlos.integration.ereferral.web.RevokeEReferralRequestController",
                        "io.github.carlos_emr.carlos.integration.ereferral.web.ReconcileEReferralCorrectionController",
                        "io.github.carlos_emr.carlos.integration.ereferral.web.ConvertEConsultToReferralController",
                        "io.github.carlos_emr.carlos.integration.ereferral.web.SaveEReferralSettingsController",
                        "io.github.carlos_emr.carlos.integration.ereferral.web.RequeueEReferralMessageController",
                        "io.github.carlos_emr.carlos.integration.smart.web.CreateSmartLaunchController",
                        "io.github.carlos_emr.carlos.integration.smart.web.SaveSmartConfigController",
                        "io.github.carlos_emr.carlos.integration.smart.web.SaveSmartClientController",
                        "io.github.carlos_emr.carlos.integration.smart.web.RotateSmartSigningKeyController",
                        "io.github.carlos_emr.carlos.integration.smart.web.RevokeSmartGrantsController",
                        "io.github.carlos_emr.carlos.integration.smart.web.WithdrawSmartSigningKeyController",
                        "io.github.carlos_emr.carlos.integration.smart.web.SetSmartClientEnabledController",
                        "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingDeleteNoApptController",
                        "io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingDeleteWithoutNoController")
                .contains(actionClass.getName())) {
            // Constructor-injected ChartSpace, Ontario billing and BC unbill actions:
            // every collaborator but the privilege gate is a tracked mock, so the transaction
            // manager, the import and unbill services and every DAO must stay untouched.
            var constructors = actionClass.getConstructors();
            assertThat(constructors).as("one public constructor for %s", actionClass.getName()).hasSize(1);
            Class<?>[] types = constructors[0].getParameterTypes();
            Object[] arguments = new Object[types.length];
            for (int index = 0; index < types.length; index++) {
                arguments[index] = types[index].equals(SecurityInfoManager.class)
                        ? securityInfoManager
                        : autoMocks.computeIfAbsent(types[index], Mockito::mock);
            }
            return constructors[0].newInstance(arguments);
        }
        if (actionClass.equals(DemographicMergeRecordController.class)) {
            return new DemographicMergeRecordController(
                    securityInfoManager,
                    (DemographicDao) autoMocks.computeIfAbsent(DemographicDao.class, Mockito::mock),
                    (PlatformTransactionManager) autoMocks.computeIfAbsent(PlatformTransactionManager.class, Mockito::mock));
        }
        if (actionClass.equals(io.github.carlos_emr.carlos.demographic.pageUtil.DeleteDemographicRelationshipController.class)) {
            var type = io.github.carlos_emr.carlos.demographic.service.DemographicRelationshipService.class;
            return new io.github.carlos_emr.carlos.demographic.pageUtil.DeleteDemographicRelationshipController(
                    securityInfoManager, type.cast(autoMocks.computeIfAbsent(type, Mockito::mock)));
        }
        if (METHOD_MAP_DISPATCHERS.contains(actionClass.getName())) {
            // Spring runs the @PostConstruct init() that fills methodMap; without it every dispatch
            // falls back to view.
            Object action = actionClass.getDeclaredConstructor().newInstance();
            actionClass.getMethod("init").invoke(action);
            return action;
        }
        return actionClass.getDeclaredConstructor().newInstance();
    }

    private static void assertDeclaredPrivilegeWasCheckedIfAuthWasReached(
            SecurityInfoManager securityInfoManager,
            String className,
            String privilegeObject,
            String privilegeLevel,
            String httpMethod) {
        boolean anyPrivilegeCheck =
                Mockito.mockingDetails(securityInfoManager).getInvocations().stream()
                        .anyMatch(inv -> "hasPrivilege".equals(inv.getMethod().getName()));
        if (!anyPrivilegeCheck) {
            return;
        }

        boolean declaredPrivilegeWasChecked =
                Mockito.mockingDetails(securityInfoManager).getInvocations().stream()
                        .filter(inv -> "hasPrivilege".equals(inv.getMethod().getName()))
                        .anyMatch(
                                inv -> {
                                    Object[] args = inv.getArguments();
                                    return args.length >= 3
                                            && privilegeObject.equals(args[1])
                                            && privilegeLevel.equals(args[2]);
                                });

        assertThat(declaredPrivilegeWasChecked)
                .as(
                        "%s to mutator %s reached authorization, but no hasPrivilege call used "
                                + "the manifest privilege tuple %s/%s",
                        httpMethod, className, privilegeObject, privilegeLevel)
                .isTrue();
    }

    /**
     * Walks {@code src/main/java} and fails if any {@code *2Action.java}
     * containing both a {@code SC_METHOD_NOT_ALLOWED} reference and a
     * literal POST method comparison is not registered in one of
     * {@link #unconditionalMutators()}, {@link #CONDITIONAL_MUTATORS}, or
     * {@link #NON_MUTATOR_GATES}.
     *
     * <p>When this test fails, add the new class to the appropriate list and
     * (for conditional mutators) add a focused test that drives a GET with
     * mutation intent and asserts 405 / SecurityException + no side-effects.
     */
    @Test
    @DisplayName(
            "discovery: every page class with a SC_METHOD_NOT_ALLOWED + POST check must be"
                    + " registered")
    void discoveryCandidatesMustBeRegistered() throws IOException {
        Path sourceRoot = Paths.get("src", "main", "java");
        // The test must run from the repo root (default for surefire). If the
        // source root is missing, the scan cannot run — fail loudly rather
        // than silently passing.
        assertThat(sourceRoot)
                .as(
                        "Expected src/main/java relative to the test working directory; "
                                + "this test must run from the project root (default surefire CWD)")
                .exists();

        Set<String> registered = new HashSet<>();
        unconditionalMutators().forEach(a -> registered.add((String) a.get()[0]));
        registered.addAll(CONDITIONAL_MUTATORS);
        registered.addAll(NON_MUTATOR_GATES);

        List<String> candidates = scanCandidates(sourceRoot);
        Set<String> unregistered = new TreeSet<>();
        for (String candidate : candidates) {
            if (!registered.contains(candidate)) {
                unregistered.add(candidate);
            }
        }

        assertThat(unregistered)
                .as(
                        "New *2Action classes in the in-scope slices (%s) contain"
                            + " SC_METHOD_NOT_ALLOWED + POST checks but are not registered in"
                            + " MutatorActionGetRejectionContractUnitTest. Register each class in"
                            + " ONE of:\n"
                            + "  - unconditionalMutators() — always rejects GET regardless of"
                            + " params\n"
                            + "  - CONDITIONAL_MUTATORS     — rejects GET only for specific"
                            + " mutation-intent params (must have dedicated focused test)\n"
                            + "  - NON_MUTATOR_GATES        — read-scope gate that permits GET and"
                            + " only 405s on truly unsupported methods\n"
                            + "See the class-level JavaDoc for guidance.",
                        IN_SCOPE_PACKAGE_PREFIXES)
                .isEmpty();
    }

    /** The controllers of all pages, with the CARLOS classes they extend. */
    private static Set<String> pageClasses() {
        Set<String> names = new TreeSet<>();
        for (Class<?> controller : PageControllers.all()) {
            for (Class<?> type = controller;
                    type.getName().startsWith("io.github.carlos_emr.") && type != PageSupport.class;
                    type = type.getSuperclass()) {
                names.add(type.getName());
            }
        }
        return names;
    }

    private static List<String> scanCandidates(Path sourceRoot) throws IOException {
        List<String> out = new ArrayList<>();
        for (String className : pageClasses()) {
            if (!isInScope(className)) {
                continue;
            }
            String source;
            try {
                source = Files.readString(source(sourceRoot, className));
            } catch (IOException e) {
                throw new IOException(
                        "Unable to read the source of an in-scope page class during mutator discovery: "
                                + className,
                        e);
            }
            if (source.contains("SC_METHOD_NOT_ALLOWED")
                    && (source.contains("\"POST\".equals(")
                            || source.contains("\"POST\".equalsIgnoreCase(")
                            || source.contains(".equalsIgnoreCase(\"POST\")"))) {
                out.add(className);
            }
        }
        return out;
    }

    private static boolean isInScope(String fullyQualifiedClassName) {
        if (IN_SCOPE_EXPLICIT_CLASSES.contains(fullyQualifiedClassName)) {
            return true;
        }
        for (String prefix : IN_SCOPE_PACKAGE_PREFIXES) {
            if (fullyQualifiedClassName.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private static Path source(Path sourceRoot, String className) {
        return sourceRoot.resolve(className.replace('.', '/') + ".java");
    }
}
