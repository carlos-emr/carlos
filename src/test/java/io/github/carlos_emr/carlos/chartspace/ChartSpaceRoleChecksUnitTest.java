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
package io.github.carlos_emr.carlos.chartspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroupStyle;
import io.github.carlos_emr.carlos.form.engine.history.ChartForms;
import io.github.carlos_emr.carlos.integration.launch.service.ContextualLaunchService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.util.List;
import java.util.Properties;
import java.util.Vector;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.ObjectProvider;

/**
 * Unit tests for {@link ChartSpaceRoleChecks#legacy} (#4349) on release/2026.08: the checks run the
 * legacy code's own rules, which read the login's live active roles and fail closed where a
 * security object has rules (#6958). Only the stored privilege rows are supplied; the rest of
 * {@link OscarRoleObjectPrivilege} runs for real.
 *
 * @since 2026-12-10
 */
@Tag("unit")
@Tag("chartspace")
@DisplayName("ChartSpace legacy role checks")
class ChartSpaceRoleChecksUnitTest {

    private LoggedInInfo login;
    private SecurityInfoManager security;
    private ChartSpaceRoleChecks checks;
    private MockedStatic<OscarRoleObjectPrivilege> rows;

    @BeforeEach
    void setUp() {
        login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("999998");
        security = mock(SecurityInfoManager.class);
        Secuserrole doctor = new Secuserrole();
        doctor.setRoleName("doctor");
        when(security.getRoles(login)).thenReturn(List.of(doctor));
        checks = ChartSpaceRoleChecks.legacy(security);
        rows = mockStatic(OscarRoleObjectPrivilege.class, CALLS_REAL_METHODS);
        // No stored rules unless a test adds them.
        rows.when(() -> OscarRoleObjectPrivilege.getPrivilegeRows(anyString())).thenReturn(List.of());
    }

    @AfterEach
    void tearDown() {
        rows.close();
    }

    @Test
    @DisplayName("should show a navbar box whose module has no rules, as the legacy page does")
    void shouldShowBox_whenModuleHasNoRules() {
        assertThat(checks.canReadNavbarModule(login, "_allergies", 2)).isTrue();
        verify(security, never()).hasPrivilege(login, "_allergies", "r", "2");
    }

    @Test
    @DisplayName("should enforce a module's rules through SecurityInfoManager once it has any")
    void shouldEnforceModuleRules_whenConfigured() {
        rows.when(() -> OscarRoleObjectPrivilege.getPrivilegeRows("_allergies"))
                .thenReturn(List.of(new OscarRoleObjectPrivilege.PrivilegeRow("_allergies", "doctor", "o", 0)));

        assertThat(checks.canReadNavbarModule(login, "_allergies", 2)).isFalse();

        when(security.hasPrivilege(login, "_allergies", "r", "2")).thenReturn(true);
        assertThat(checks.canReadNavbarModule(login, "_allergies", 2)).isTrue();
    }

    @Test
    @DisplayName("should hide a navbar box when a rule for this patient applies to the login")
    void shouldHideBox_whenPatientRuleAppliesToLogin() {
        rows.when(() -> OscarRoleObjectPrivilege.getPrivilegeRows("_allergies$2"))
                .thenReturn(List.of(new OscarRoleObjectPrivilege.PrivilegeRow("_allergies$2", "doctor", "o", 0)));

        assertThat(checks.canReadNavbarModule(login, "_allergies", 2)).isFalse();
    }

    @Test
    @DisplayName("should refuse a history box's notes without _casemgmt.notes read")
    void shouldRefuseIssueNotes_withoutNotesRead() {
        assertThat(checks.canReadIssueNotes(login, "SocHistory", 2)).isFalse();
    }

    @Test
    @DisplayName("should allow an issue without a section privilege on _casemgmt.notes read alone")
    void shouldAllowIssueNotes_withNotesReadAndNoSection() {
        when(security.hasPrivilege(login, "_casemgmt.notes", "r", "2")).thenReturn(true);

        assertThat(checks.canReadIssueNotes(login, "SocHistory", 2)).isTrue();
    }

    @Test
    @DisplayName("should also need the section's _newCasemgmt read for the four sections that have one")
    void shouldNeedSectionRead_forRiskFactors() {
        when(security.hasPrivilege(login, "_casemgmt.notes", "r", "2")).thenReturn(true);

        assertThat(checks.canReadIssueNotes(login, "RiskFactors", 2)).isFalse();

        when(security.hasPrivilege(login, "_newCasemgmt.riskFactors", "r", "2")).thenReturn(true);
        assertThat(checks.canReadIssueNotes(login, "RiskFactors", 2)).isTrue();
    }

    @Test
    @DisplayName("should enforce an issue's own rules once it has any")
    void shouldEnforceIssueOverride_whenConfigured() {
        when(security.hasPrivilege(login, "_casemgmt.notes", "r", "2")).thenReturn(true);
        rows.when(() -> OscarRoleObjectPrivilege.getPrivilegeRows("_SocHistory"))
                .thenReturn(List.of(new OscarRoleObjectPrivilege.PrivilegeRow("_SocHistory", "doctor", "o", 0)));

        assertThat(checks.canReadIssueNotes(login, "SocHistory", 2)).isFalse();
    }

    @Test
    @DisplayName("should check an eForm role type with the provider number and live active roles")
    void shouldCheckEFormRole_withLiveRoles() {
        Vector<Object> rights = new Vector<>(List.of(new Properties(), new Vector<String>()));
        rows.when(() -> OscarRoleObjectPrivilege.getPrivilegeProp("_eform.FAKE_ROLE")).thenReturn(rights);
        rows.when(() -> OscarRoleObjectPrivilege.checkPrivilege("999998", List.of("doctor"), rights,
                SecurityInfoManager.READ)).thenReturn(true);

        assertThat(checks.canSeeEFormRole(login, "FAKE_ROLE")).isTrue();
    }

    @Test
    @DisplayName("should hide an eForm role type that has no rules, as the legacy lists do")
    void shouldHideEFormRole_whenItHasNoRules() {
        rows.when(() -> OscarRoleObjectPrivilege.getPrivilegeProp("_eform.FAKE_ROLE"))
                .thenReturn(new Vector<>(List.of(new Properties(), new Vector<String>())));

        assertThat(checks.canSeeEFormRole(login, "FAKE_ROLE")).isFalse();
    }

    @Test
    @DisplayName("should hide every role-restricted eForm from a login without a provider number")
    void shouldHideEFormRole_withoutProviderNumber() {
        when(login.getLoggedInProviderNo()).thenReturn(" ");

        assertThat(checks.canSeeEFormRole(login, "FAKE_ROLE")).isFalse();
    }

    private final OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
    private final MeasurementGroupStyleDao groups = mock(MeasurementGroupStyleDao.class);
    private final ObjectProvider<ContextualLaunchService> launchService = mock();

    private List<ChartSpaceAddActions.Choice> additions(String id, ChartSpaceBlockData data) {
        ChartSpaceBlockLoader loader = mock(ChartSpaceBlockLoader.class);
        when(loader.blockId()).thenReturn(id);
        return additions(loader, data);
    }

    private List<ChartSpaceAddActions.Choice> additions(ChartSpaceBlockLoader loader, ChartSpaceBlockData data) {
        return new ChartSpaceAddActions(security, appointments, groups, launchService)
                .forBlock(loader, new ChartSpaceBlockContext(login, 2, null, 5), data);
    }

    @Test
    void shouldRequireChartDestinationAndModuleWrite_withoutUpdatingLockState() {
        var empty = RowBlockDto.of(List.of());
        when(security.hasPrivilegeReadOnly(login, "_eChart", "w", "2")).thenReturn(true);
        assertThat(additions("medications", empty)).isEmpty();
        assertThat(additions("allergies", empty)).isEmpty();
        when(security.hasPrivilegeReadOnly(login, "_allergy", "w", "2")).thenReturn(true);
        assertThat(additions("allergies", empty)).extracting(ChartSpaceAddActions.Choice::editor).containsExactly("rx");
        rows.when(() -> OscarRoleObjectPrivilege.getPrivilegeRows("_allergies$2"))
                .thenReturn(List.of(new OscarRoleObjectPrivilege.PrivilegeRow("_allergies$2", "doctor", "r", 0)));
        assertThat(additions("allergies", empty)).isEmpty();
        verify(security, never()).hasPrivilege(login, "_allergies", "w", "2");
        assertThat(additions("labs", empty)).isEmpty();
    }

    @Test
    void shouldCarryOnlyAnActiveAppointmentForThisPatient() {
        var empty = RowBlockDto.of(List.of());
        var visit = mock(Appointment.class);
        assertThat(new ChartSpaceBlockContext(login, 2, null, 0).visitParameter(appointments, "appointment")).isEmpty();
        assertThat(new ChartSpaceBlockContext(login, 2, null, 5).visitParameter(appointments, "appointment")).isEmpty();
        when(appointments.find(5)).thenReturn(visit);
        when(visit.getDemographicNo()).thenReturn(2);
        when(security.hasPrivilegeReadOnly(login, "_eChart", "w", "2")).thenReturn(true);
        when(security.hasPrivilegeReadOnly(login, "_con", "w", "2")).thenReturn(true);
        when(security.hasPrivilegeReadOnly(login, "_eform", "w", "2")).thenReturn(true);
        assertThat(additions("consultations", empty).getFirst().path()).endsWith("?de=2&teamVar=&appNo=5");
        var eforms = new EFormBlockLoader(security);
        assertThat(additions(eforms, empty).getFirst().path()).endsWith("?demographic_no=2&appointment=5&parentAjaxId=eforms");
        when(visit.getDemographicNo()).thenReturn(7);
        assertThat(additions("consultations", empty).getFirst().path()).doesNotContain("appNo=");
        when(visit.getDemographicNo()).thenReturn(2);
        when(visit.getStatus()).thenReturn("D");
        assertThat(additions(eforms, empty).getFirst().path()).doesNotContain("appointment=");
    }

    @Test
    void shouldOfferOnlyLocalWritableFormsAndConfiguredMeasurementGroups() {
        var empty = RowBlockDto.of(List.of());
        var forms = new FormBlockLoader.Loaded(empty, List.of(
                new ChartForms.Offer("one", "test", "FAKE", 1, "/form/native?demographic_no=2", true),
                new ChartForms.Offer("two", "test", "FAKE read only", 2, "/form/native?demographic_no=2", false),
                new ChartForms.Offer(null, null, "FAKE external", 3, "https://outside.invalid/", true),
                new ChartForms.Offer(null, null, "FAKE backslash", 3, "/\\outside.invalid/", true),
                new ChartForms.Offer(null, null, "FAKE remote", 3, "//outside.invalid/", true)));
        assertThat(additions("forms", forms)).isEmpty();
        when(security.hasPrivilegeReadOnly(login, "_eChart", "w", "2")).thenReturn(true);
        assertThat(additions("forms", forms)).extracting(ChartSpaceAddActions.Choice::path)
                .containsExactly("/form/native?demographic_no=2&provNo=999998&parentAjaxId=forms");
        when(security.hasPrivilegeReadOnly(login, "_measurement", "w", "2")).thenReturn(true);
        var measurements = new MeasurementBlockLoader(security);
        assertThat(additions(measurements, empty)).isEmpty();
        var group = mock(MeasurementGroupStyle.class);
        when(group.getGroupName()).thenReturn("FAKE A&B");
        var blank = mock(MeasurementGroupStyle.class);
        when(blank.getGroupName()).thenReturn(" ");
        when(groups.findAll()).thenReturn(List.of(blank, group, mock(MeasurementGroupStyle.class)));
        assertThat(additions(measurements, empty)).extracting(ChartSpaceAddActions.Choice::path)
                .containsExactly("/encounter/oscarMeasurements/SetupMeasurements?demographicNo=2&groupName=FAKE+A%26B");
    }

    @Test
    void shouldUseTheLegacyDestinations_forTheCurrentPatientAndProvider() {
        var empty = RowBlockDto.of(List.of());
        when(security.hasPrivilegeReadOnly(eq(login), anyString(), eq("w"), eq("2"))).thenReturn(true);
        assertThat(additions("ticklers", empty).getFirst().path()).endsWith("&demographic_no=2&parentAjaxId=tickler");
        assertThat(additions("preventions", empty).getFirst().path()).isEqualTo("/prevention/ViewPreventionIndex?demographic_no=2");
        assertThat(additions("messenger", empty).getFirst().path()).isEqualTo("/messenger/SendDemoMessage?demographic_no=2");
        assertThat(additions("familyDoctor", empty).getFirst().path()).isEqualTo("/demographic/DemographicEdit?demographic_no=2");
        assertThat(additions("diseaseRegistry", empty).getFirst().path()).endsWith("?demographicNo=2&providerNo=999998&quickList=");
        assertThat(additions("dsAlerts", empty).getFirst().path())
                .isEqualTo("/encounter/decisionSupport/guidelineList?provider_no=999998&demographic_no=2&parentAjaxId=Guidelines");
    }

    @Test
    void shouldUseTheConfiguredDocumentAndCareTeamEditors() {
        var empty = RowBlockDto.of(List.of());
        when(security.hasPrivilegeReadOnly(eq(login), anyString(), eq("w"), eq("2"))).thenReturn(true);
        try (var settings = mockStatic(CarlosProperties.class)) {
            var site = mock(CarlosProperties.class);
            settings.when(CarlosProperties::getInstance).thenReturn(site);
            when(site.getProperty("inboxmnger", "")).thenReturn("");
            when(site.getProperty("DEMOGRAPHIC_PATIENT_HEALTH_CARE_TEAM", "true")).thenReturn("true");
            assertThat(additions("documents", empty).getFirst().path()).contains("functionid=2&mode=add");
            assertThat(additions("careTeam", empty).getFirst().path()).contains("ViewManageHealthCareTeam?view=detached&demographicNo=2");

            when(site.getProperty("inboxmnger", "")).thenReturn("yes");
            when(site.getProperty("DEMOGRAPHIC_PATIENT_HEALTH_CARE_TEAM", "true")).thenReturn("false");
            assertThat(additions("documents", empty).getFirst().path()).endsWith("FileUpload?method=newupload&demographic_no=2");
            assertThat(additions("careTeam", empty).getFirst().path()).endsWith("Contact?method=manage&demographic_no=2");
        }
    }

    @Test
    void shouldOfferEconsultOnlyWhenConfiguredAndWritable() {
        var empty = RowBlockDto.of(List.of());
        when(security.hasPrivilegeReadOnly(login, "_eChart", "w", "2")).thenReturn(true);
        ContextualLaunchService launch = mock(ContextualLaunchService.class);
        when(launchService.getObject()).thenReturn(launch);
        when(launch.isEnabled()).thenReturn(true);
        assertThat(additions("econsults", empty)).isEmpty();
        when(security.hasPrivilegeReadOnly(login, "_con", "w", "2")).thenReturn(true);
        assertThat(additions("econsults", empty)).extracting(ChartSpaceAddActions.Choice::path)
                .containsExactly("/econsult?demographicNo=2");
        when(launch.isEnabled()).thenReturn(false);
        assertThat(additions("econsults", empty)).isEmpty();
    }

    @Test
    void shouldCheckTheIssueOverride_whenOfferingTheHistoryEditor() {
        var cpp = mock(CppNoteBlockLoader.class);
        when(cpp.issueCode()).thenReturn("SocHistory");
        var actions = new ChartSpaceAddActions(security, appointments, groups, launchService);
        var context = new ChartSpaceBlockContext(login, 2);
        var empty = RowBlockDto.of(List.of());
        when(security.hasPrivilegeReadOnly(login, "_eChart", "w", "2")).thenReturn(true);
        assertThat(actions.forBlock(cpp, context, empty)).isEmpty();
        when(security.hasPrivilegeReadOnly(login, "_casemgmt.notes", "w", "2")).thenReturn(true);
        assertThat(actions.forBlock(cpp, context, empty).getFirst().editor()).isEqualTo("cpp");
        rows.when(() -> OscarRoleObjectPrivilege.getPrivilegeRows("_SocHistory"))
                .thenReturn(List.of(new OscarRoleObjectPrivilege.PrivilegeRow("_SocHistory", "doctor", "r", 0)));
        assertThat(actions.forBlock(cpp, context, empty)).isEmpty();
    }
}
