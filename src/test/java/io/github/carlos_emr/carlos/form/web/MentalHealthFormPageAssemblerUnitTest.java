/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.commn.dao.FrmLabReqPreSetDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Unit tests for {@link MentalHealthFormPageAssembler}.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("form")
@DisplayName("MentalHealthFormPageAssembler")
class MentalHealthFormPageAssemblerUnitTest {

    private static final String PROVIDER_NO = "00123";

    private static LoggedInInfo user(String providerNo) {
        LoggedInInfo info = mock(LoggedInInfo.class);
        when(info.getLoggedInProviderNo()).thenReturn(providerNo);
        return info;
    }

    private static SecObjPrivilege privilegeRow(String roleOrProvider, String privilege) {
        SecObjPrivilege row = new SecObjPrivilege();
        row.setId(new SecObjPrivilegePrimaryKey(roleOrProvider, "_formMentalHealth"));
        row.setPrivilege(privilege);
        row.setPriority(0);
        return row;
    }

    private static Secuserrole activeRole(String roleName) {
        Secuserrole role = new Secuserrole();
        role.setRoleName(roleName);
        return role;
    }

    private static FormPageRequest request(
            LoggedInInfo info, String view, int demoNo, int formId, Map<String, String> params) {
        return new FormPageRequest(info, view, demoNo, formId, false, "/carlos", Locale.ENGLISH, params, null, "doctor");
    }

    private static TestAssembler assembler(
            FrmLabReqPreSetDao presetDao,
            SecObjPrivilegeDao privilegeDao,
            SecurityInfoManager security,
            Properties recordProps) {
        return new TestAssembler(presetDao, privilegeDao, security, recordProps);
    }

    @Test
    void shouldReturnEmpty_forUnrelatedViewOrNullRequest() {
        TestAssembler sut = assembler(
                mock(FrmLabReqPreSetDao.class),
                mock(SecObjPrivilegeDao.class),
                mock(SecurityInfoManager.class),
                new Properties());

        assertThat(sut.resolve(null)).isEmpty();
        assertThat(sut.resolve(request(user(PROVIDER_NO), "formalpha", 10, 0, Map.of()))).isEmpty();
    }

    @Test
    void shouldDenyDispatcher_whenUserContextIsMissing() {
        TestAssembler sut = assembler(
                mock(FrmLabReqPreSetDao.class),
                mock(SecObjPrivilegeDao.class),
                mock(SecurityInfoManager.class),
                new Properties());

        FormPageResolution resolved = sut.resolve(request(null, "formmentalhealth", 10, 0, Map.of())).orElseThrow();

        assertThat(resolved.resolvedView()).isEqualTo("form/formmentalhealth");
        assertThat(resolved.pageModel()).isInstanceOf(MentalHealthPageViewModel.class);
    }

    @Test
    void shouldDenyDispatcher_whenLiveRoleHasNoRightsOnFormMentalHealth() {
        SecObjPrivilegeDao privilegeDao = mock(SecObjPrivilegeDao.class);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo info = user(PROVIDER_NO);
        when(privilegeDao.findByObjectNames(List.of("_formMentalHealth")))
                .thenReturn(List.of(privilegeRow("doctor", "o")));
        when(security.getRoles(info)).thenReturn(List.of(activeRole("doctor")));
        TestAssembler sut = assembler(mock(FrmLabReqPreSetDao.class), privilegeDao, security, new Properties());

        FormPageResolution resolved = sut.resolve(request(info, "formmentalhealth", 10, 0, Map.of())).orElseThrow();

        assertThat(resolved.resolvedView()).isEqualTo("form/formmentalhealth");
    }

    @Test
    void shouldDenyDispatcher_whenAlphanumericProviderHasNoRightsLockout() {
        SecObjPrivilegeDao privilegeDao = mock(SecObjPrivilegeDao.class);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo info = user("dr001");
        when(privilegeDao.findByObjectNames(List.of("_formMentalHealth")))
                .thenReturn(List.of(privilegeRow("dr001", "o")));
        when(security.getRoles(info)).thenReturn(List.of(activeRole("doctor")));
        when(security.isRoleGroup("dr001")).thenReturn(false);
        TestAssembler sut = assembler(mock(FrmLabReqPreSetDao.class), privilegeDao, security, new Properties());

        FormPageResolution resolved = sut.resolve(request(info, "formmentalhealth", 10, 0, Map.of())).orElseThrow();

        assertThat(resolved.resolvedView()).isEqualTo("form/formmentalhealth");
    }

    @Test
    void shouldAllowDispatcher_whenNoPrivilegeRowsExistAndOpenReferralForNewForm() {
        SecObjPrivilegeDao privilegeDao = mock(SecObjPrivilegeDao.class);
        when(privilegeDao.findByObjectNames(List.of("_formMentalHealth"))).thenReturn(List.of());
        Properties props = new Properties();
        props.setProperty("demo_roster_status", "NR");
        TestAssembler sut = assembler(
                mock(FrmLabReqPreSetDao.class), privilegeDao, mock(SecurityInfoManager.class), props);

        FormPageResolution resolved = sut.resolve(
                request(user(PROVIDER_NO), "formmentalhealth", 10, 0, Map.of("provNo", "00123"))).orElseThrow();

        assertThat(resolved.resolvedView()).isEqualTo("form/formmhreferral");
        MentalHealthPageViewModel model = (MentalHealthPageViewModel) resolved.pageModel();
        assertThat(model.provNo()).isEqualTo(PROVIDER_NO);
        assertThat(model.lastVisited()).isEqualTo("referral");
        assertThat(model.settings().rosterWarning()).contains("\"NR\"");
        assertThat(sut.customerPopulated).isTrue();
    }

    @Test
    void shouldAllowDispatcher_andSanitizeLegacyLastVisitedSlash() {
        SecObjPrivilegeDao privilegeDao = mock(SecObjPrivilegeDao.class);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo info = user(PROVIDER_NO);
        when(privilegeDao.findByObjectNames(List.of("_formMentalHealth")))
                .thenReturn(List.of(privilegeRow("doctor", "r")));
        when(security.getRoles(info)).thenReturn(List.of(activeRole("doctor")));
        Properties props = new Properties();
        props.setProperty("c_lastVisited", "assessment/");
        TestAssembler sut = assembler(mock(FrmLabReqPreSetDao.class), privilegeDao, security, props);

        FormPageResolution resolved = sut.resolve(request(info, "formmentalhealth", 10, 42, Map.of())).orElseThrow();

        assertThat(resolved.resolvedView()).isEqualTo("form/formmhassessment");
        MentalHealthPageViewModel model = (MentalHealthPageViewModel) resolved.pageModel();
        assertThat(model.lastVisited()).isEqualTo("assessment");
        assertThat(model.values().get("a_formDate")).matches("\\d{4}/\\d{2}/\\d{2}");
        assertThat(sut.customerPopulated).isFalse();
    }

    @Test
    void shouldFallbackToReferral_whenStoredLastVisitedIsUnexpected() {
        SecObjPrivilegeDao privilegeDao = mock(SecObjPrivilegeDao.class);
        when(privilegeDao.findByObjectNames(List.of("_formMentalHealth"))).thenReturn(List.of());
        Properties props = new Properties();
        props.setProperty("c_lastVisited", "../other");
        TestAssembler sut = assembler(
                mock(FrmLabReqPreSetDao.class), privilegeDao, mock(SecurityInfoManager.class), props);

        FormPageResolution resolved = sut.resolve(
                request(user(PROVIDER_NO), "formmentalhealth", 10, 9, Map.of())).orElseThrow();

        assertThat(resolved.resolvedView()).isEqualTo("form/formmhreferral");
    }

    @Test
    void shouldAllowDispatcher_whenLockedOutRoleIsRevokedInLiveRoles() {
        SecObjPrivilegeDao privilegeDao = mock(SecObjPrivilegeDao.class);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo info = user(PROVIDER_NO);
        when(privilegeDao.findByObjectNames(List.of("_formMentalHealth")))
                .thenReturn(List.of(privilegeRow("doctor", "o")));
        when(security.getRoles(info)).thenReturn(List.of(activeRole("nurse")));
        TestAssembler sut = assembler(mock(FrmLabReqPreSetDao.class), privilegeDao, security, new Properties());

        FormPageResolution resolved = sut.resolve(request(info, "formmentalhealth", 10, 0, Map.of())).orElseThrow();

        assertThat(resolved.resolvedView()).isEqualTo("form/formmhreferral");
    }

    @Test
    void shouldPopulateReferralCatalogueOptions_andSkipWarningForRosteredPatient() {
        Properties props = new Properties();
        props.setProperty("demo_roster_status", "RO");
        TestAssembler sut = assembler(
                mock(FrmLabReqPreSetDao.class),
                mock(SecObjPrivilegeDao.class),
                mock(SecurityInfoManager.class),
                props);

        MentalHealthPageViewModel model = (MentalHealthPageViewModel) sut.resolve(
                request(user(PROVIDER_NO), "formmhreferral", 10, 0, Map.of())).orElseThrow().pageModel();

        assertThat(model.options().keySet()).containsExactly("r_rps", "r_rpi", "r_rmpi", "r_ir", "r_arm");
        assertThat(model.options().get("r_rps")).isNotEmpty();
        assertThat(model.options().get("r_rps").get(0).number()).isEqualTo(1);
        assertThat(model.settings().rosterWarning()).isNull();
    }

    @Test
    void shouldConfigureOutcomeSettings_andLoadFourCatalogueLists() {
        TestAssembler sut = assembler(
                mock(FrmLabReqPreSetDao.class),
                mock(SecObjPrivilegeDao.class),
                mock(SecurityInfoManager.class),
                new Properties());

        MentalHealthPageViewModel model = (MentalHealthPageViewModel) sut.resolve(
                request(user(PROVIDER_NO), "formmhoutcome", 10, 5, Map.of())).orElseThrow().pageModel();

        assertThat(model.lastVisited()).isEqualTo("outcome");
        assertThat(model.options().keySet()).containsExactly("o_sp", "o_pe", "o_d", "o_pns");
        assertThat(model.settings().unsupportedCaseAlert()).isEqualTo("case not covered");
        assertThat(model.settings().saveExitConfirm())
                .isEqualTo("Are you sure you wish to save this form and return to the encounter page?");
    }

    @Test
    void shouldResolvePrintLabelsSafely_forValidBlankInvalidAndOutOfRangeIndices() {
        TestAssembler sut = assembler(
                mock(FrmLabReqPreSetDao.class),
                mock(SecObjPrivilegeDao.class),
                mock(SecurityInfoManager.class),
                new Properties());

        Map<String, String> params = Map.of(
                "r_rps1", "1",
                "r_rps2", "not-a-number",
                "r_rps3", "999",
                "r_refComments", "FAKE comment line 1\nline 2");
        MentalHealthPageViewModel model = (MentalHealthPageViewModel) sut.resolve(
                request(user(PROVIDER_NO), "formmhreferralprint", 10, 5, params)).orElseThrow().pageModel();

        assertThat(model.selectedLabels().get("r_rps1")).isNotBlank();
        assertThat(model.selectedLabels().get("r_rps2")).isEmpty();
        assertThat(model.selectedLabels().get("r_rps3")).isEmpty();
        assertThat(model.selectedLabels().get("r_rpi1")).isEmpty();
        assertThat(model.values().get("r_refComments")).isEqualTo("FAKE comment line 1\nline 2");
    }

    @Test
    void shouldApplyLabTypePreset_onlyForNewMentalHealthActForms() {
        FrmLabReqPreSetDao presetDao = mock(FrmLabReqPreSetDao.class);
        Properties initial = new Properties();
        initial.setProperty("clientName", "FAKE Last, FAKE First");
        initial.setProperty("clientDOB", "1990/04/12");
        initial.setProperty("threatened", "checked='checked'");
        Properties filled = new Properties();
        filled.putAll(initial);
        filled.setProperty("physicianName", "FAKE Physician");
        when(presetDao.fillPropertiesByLabType(eq("MH"), any(Properties.class))).thenReturn(filled);
        TestAssembler sut = assembler(
                presetDao, mock(SecObjPrivilegeDao.class), mock(SecurityInfoManager.class), initial);

        MentalHealthActPageViewModel newModel = (MentalHealthActPageViewModel) sut.resolve(
                request(user(PROVIDER_NO), "formMentalHealthForm1", 10, 0,
                        Map.of("labType", "MH", "readOnly", "true", "provNo", "00123")))
                .orElseThrow().pageModel();
        MentalHealthActPageViewModel existingModel = (MentalHealthActPageViewModel) sut.resolve(
                request(user(PROVIDER_NO), "formMentalHealthForm1", 10, 12, Map.of("labType", "MH")))
                .orElseThrow().pageModel();

        assertThat(newModel.patientLastName()).isEqualTo("FAKE Last");
        assertThat(newModel.patientFirstName()).isEqualTo("FAKE First");
        assertThat(newModel.patientBirthYear()).isEqualTo("1990");
        assertThat(newModel.patientBirthMonth()).isEqualTo("04");
        assertThat(newModel.patientBirthDay()).isEqualTo("12");
        assertThat(newModel.readOnly()).isTrue();
        assertThat(newModel.checked("threatened")).isEqualTo("checked");
        assertThat(newModel.checked("attempted")).isEmpty();
        assertThat(newModel.values().get("physicianName")).isEqualTo("FAKE Physician");
        assertThat(newModel.settings().dateOrder()).isEqualTo("ymd");
        assertThat(newModel.settings().dateFields()).containsExactly("onDate", "todayDate");
        assertThat(newModel.settings().invalidDateMessage())
                .isEqualTo(LocaleUtils.getMessage(Locale.ENGLISH, "form.mentalHealthForm1.invalidDate"));
        assertThat(existingModel.readOnly()).isFalse();
        verify(presetDao).fillPropertiesByLabType(eq("MH"), any(Properties.class));
    }

    @Test
    void shouldHandleMalformedPatientNameAndDob_andSetActDateSettingsForForms14And42() {
        FrmLabReqPreSetDao presetDao = mock(FrmLabReqPreSetDao.class);
        Properties props = new Properties();
        props.setProperty("clientName", "FAKE SingleName");
        props.setProperty("clientDOB", "1985");
        TestAssembler sut = assembler(
                presetDao, mock(SecObjPrivilegeDao.class), mock(SecurityInfoManager.class), props);

        MentalHealthActPageViewModel form14 = (MentalHealthActPageViewModel) sut.resolve(
                request(user(PROVIDER_NO), "formMentalHealthForm14", 10, 0, Map.of())).orElseThrow().pageModel();
        MentalHealthActPageViewModel form42 = (MentalHealthActPageViewModel) sut.resolve(
                request(user(PROVIDER_NO), "formMentalHealthForm42", 10, 0, Map.of())).orElseThrow().pageModel();

        assertThat(form14.patientLastName()).isEqualTo("FAKE SingleName");
        assertThat(form14.patientFirstName()).isEmpty();
        assertThat(form14.patientBirthYear()).isEqualTo("1985");
        assertThat(form14.patientBirthMonth()).isEmpty();
        assertThat(form14.patientBirthDay()).isEmpty();
        assertThat(form14.settings().dateOrder()).isEqualTo("dmyOrYmd");
        assertThat(form14.settings().dateFields()).containsExactly("signatureDate");
        assertThat(form14.settings().invalidDateMessage())
                .isEqualTo(LocaleUtils.getMessage(Locale.ENGLISH, "form.mentalHealthAct.invalidDate"));
        assertThat(form42.settings().dateOrder()).isEqualTo("dmyOrYmd");
        assertThat(form42.settings().dateFields())
                .containsExactly("dateOfExamination", "dateOfSign", "dateOfOrder", "dateOfSign2");
        assertThat(form42.settings().invalidDateMessage())
                .isEqualTo(LocaleUtils.getMessage(Locale.ENGLISH, "form.mentalHealthAct.invalidDate"));
        verify(presetDao, never()).fillPropertiesByLabType(any(), any());
    }

    @Test
    void shouldExposeSingleConstructor() {
        assertThat(MentalHealthFormPageAssembler.class.getDeclaredConstructors()).hasSize(1);
    }

    private static final class TestAssembler extends MentalHealthFormPageAssembler {

        private final Properties props;
        private boolean customerPopulated;

        private TestAssembler(
                FrmLabReqPreSetDao labReqPreSetDao,
                SecObjPrivilegeDao secObjPrivilegeDao,
                SecurityInfoManager securityInfoManager,
                Properties props) {
            super(labReqPreSetDao, secObjPrivilegeDao, securityInfoManager);
            this.props = props;
        }

        @Override
        Properties loadMentalHealthRecord(LoggedInInfo user, int demographicNo, int formId) {
            Properties copy = new Properties();
            copy.putAll(props);
            return copy;
        }

        @Override
        Properties populateMentalHealthCustomer(Properties props, String provNo) {
            customerPopulated = true;
            return props;
        }

        @Override
        Properties loadMentalHealthActRecord(
                String formClass, LoggedInInfo user, int demographicNo, int formId, String provNo) {
            Properties copy = new Properties();
            copy.putAll(props);
            return copy;
        }
    }
}
