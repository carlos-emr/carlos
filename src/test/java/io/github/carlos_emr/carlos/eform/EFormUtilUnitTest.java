/*
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.eform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormListingRow;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.eform.data.EFormBase;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import static org.mockito.Mockito.verifyNoInteractions;

@Tag("unit")
@DisplayName("eForm utilities")
class EFormUtilUnitTest extends CarlosUnitTestBase {

    @Test
    void shouldLogOnlyTheNumericId_whenAnUpdatedTemplateIsMissing() {
        createAndRegisterMock(EFormDao.class);
        EFormBase form = new EFormBase();
        form.setFid("007");
        form.setFormSubject("FAKE subject");
        try (LogCapture logs = LogCapture.forLogger(EFormUtil.class)) {
            EFormUtil.updateEForm(form);

            assertThat(logs.messages()).containsExactly("Unable to find eForm for update, ID = 7");
        }
    }

    @Test
    void shouldKeepSubmittedTextOutOfTheLog_whenTheTemplateIdIsInvalid() {
        createAndRegisterMock(EFormDao.class);
        try (LogCapture logs = LogCapture.forLogger(EFormUtil.class)) {
            assertThat(EFormUtil.getEFormParameter("FAKE\r\ntext", "formName")).isEmpty();

            assertThat(logs.messages()).containsExactly("Unable to find eForm for parameter lookup, ID = 0");
        }
    }

    @Test
    void shouldRequireActiveRoleForLibraryForms_whenProviderNumberIsARole() {
        var login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("intake");
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.isRoleGroup("intake")).thenReturn(true);
        assertThat(EFormUtil.listEFormsForLogin(null, EFormUtil.DATE, EFormUtil.CURRENT, null)).isEmpty();
        assertThat(EFormUtil.listEFormsForLogin(new LoggedInInfo(), EFormUtil.DATE, EFormUtil.CURRENT, null)).isEmpty();
        var library = createAndRegisterMock(EFormDao.class);
        var form = mock(io.github.carlos_emr.carlos.commn.model.EForm.class);
        when(form.getId()).thenReturn(23);
        when(form.getFormDate()).thenReturn(new Date(0));
        when(form.getFormTime()).thenReturn(new Date(0));
        when(form.getRoleType()).thenReturn("restricted");
        when(library.findByStatus(true, EFormDao.EFormSortOrder.DATE)).thenReturn(List.of(form));
        when(library.findLibraryInGroup(true, "group", EFormUtil.DATE)).thenReturn(List.of(
                new EFormListingRow("17", "23", "Form", "", "", "2026-01-01", "12:00", "restricted")));
        var privileges = createAndRegisterMock(SecObjPrivilegeDao.class);
        var grant = new SecObjPrivilege();
        grant.setId(new SecObjPrivilegePrimaryKey("intake", "_eform.restricted"));
        grant.setPrivilege("r");
        when(privileges.findByObjectNames(List.of("_eform.restricted"))).thenReturn(List.of(grant));

        assertThat(EFormUtil.listEFormsForLogin(login, EFormUtil.DATE, EFormUtil.CURRENT, null)).isEmpty();
        assertThat(EFormUtil.listEFormsForLogin(login, EFormUtil.DATE, EFormUtil.CURRENT, "group")).isEmpty();
        assertThat(EFormUtil.listEForms(EFormUtil.DATE, EFormUtil.CURRENT, "intake")).hasSize(1);
        assertThat(EFormUtil.listEForms(EFormUtil.DATE, EFormUtil.CURRENT, "group", "intake")).hasSize(1);
        var role = new Secuserrole();
        role.setRoleName("intake");
        when(security.getRoles(login)).thenReturn(List.of(role));
        assertThat(EFormUtil.listEFormsForLogin(login, EFormUtil.DATE, EFormUtil.CURRENT, null)).hasSize(1);
        assertThat(EFormUtil.listEFormsForLogin(login, EFormUtil.DATE, EFormUtil.CURRENT, "group")).hasSize(1);
        when(form.getRoleType()).thenReturn("", (String) null);
        assertThat(EFormUtil.listEForms(EFormUtil.DATE, EFormUtil.CURRENT, "")).hasSize(1);
        assertThat(EFormUtil.listEForms(EFormUtil.DATE, EFormUtil.CURRENT, "")).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Intake"})
    void shouldListRestrictedPatientFormsUsingLiveRolesAndProviderIdentity(String group) {
        var login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("HAR100");
        var activeRole = new Secuserrole();
        activeRole.setRoleName("intake");
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.getRoles(login)).thenReturn(List.of(activeRole)).thenReturn(List.of());

        var dataDao = createAndRegisterMock(EFormDataDao.class);
        if (group.isEmpty()) {
            var form = new EFormData();
            form.setId(17);
            form.setFormId(23);
            form.setFormDate(new Date(0));
            form.setFormTime(new Date(0));
            form.setRoleType("restricted");
            when(dataDao.findByDemographicIdCurrent(42, true)).thenReturn(new ArrayList<>(List.of(form)));
        } else {
            var form = new EFormListingRow("17", "23", "Form", "", "", "2026-01-01", "12:00", "restricted");
            when(dataDao.findLegacyPatientFormsInGroup(true, 42, group, EFormUtil.DATE)).thenReturn(List.of(form));
        }

        var privileges = createAndRegisterMock(SecObjPrivilegeDao.class);
        String object = "_eform.restricted";
        var roleGrant = new SecObjPrivilege();
        roleGrant.setId(new SecObjPrivilegePrimaryKey("intake", object));
        roleGrant.setPrivilege("r");
        var providerGrant = new SecObjPrivilege();
        providerGrant.setId(new SecObjPrivilegePrimaryKey("HAR100", object));
        providerGrant.setPrivilege("r");
        when(privileges.findByObjectNames(List.of(object)))
                .thenReturn(List.of(roleGrant)).thenReturn(List.of(roleGrant)).thenReturn(List.of(providerGrant));

        assertThat(EFormUtil.listPatientEForms(login, EFormUtil.DATE, EFormUtil.CURRENT, "42", group))
                .extracting(row -> String.class.cast(row.get("fdid"))).containsExactly("17");
        assertThat(EFormUtil.listPatientEForms(login, EFormUtil.DATE, EFormUtil.CURRENT, "42", group)).isEmpty();
        assertThat(EFormUtil.listPatientEForms(login, EFormUtil.DATE, EFormUtil.CURRENT, "42", group))
                .extracting(row -> String.class.cast(row.get("fdid"))).containsExactly("17");
    }

    @Test
    void shouldHideRestrictedDeletedAndHistoricalFormsWithoutTheCurrentFormRole() {
        var login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("HAR100");
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.getRoles(login)).thenReturn(List.of());
        var dataDao = createAndRegisterMock(EFormDataDao.class);
        var form = new EFormData();
        form.setId(17);
        form.setFormId(23);
        form.setFormDate(new Date(0));
        form.setFormTime(new Date(0));
        form.setRoleType("restricted");
        when(dataDao.findByDemographicIdCurrent(42, false)).thenReturn(new ArrayList<>(List.of(form)));
        when(dataDao.getFormsSameFidSamePatient(17)).thenReturn(new ArrayList<>(List.of(form)));
        var privileges = createAndRegisterMock(SecObjPrivilegeDao.class);
        String object = "_eform.restricted";
        var roleGrant = new SecObjPrivilege();
        roleGrant.setId(new SecObjPrivilegePrimaryKey("intake", object));
        roleGrant.setPrivilege("r");
        when(privileges.findByObjectNames(List.of(object))).thenReturn(List.of(roleGrant));

        assertThat(EFormUtil.listPatientEForms(login, EFormUtil.DATE, EFormUtil.DELETED, "42", null)).isEmpty();
        assertThat(EFormUtil.getFormsSameFidSamePatient(login, "17", EFormUtil.DATE)).isEmpty();

        var role = new Secuserrole();
        role.setRoleName("intake");
        when(security.getRoles(login)).thenReturn(List.of(role));
        assertThat(EFormUtil.listPatientEForms(login, EFormUtil.DATE, EFormUtil.DELETED, "42", null))
                .singleElement().satisfies(row -> assertThat(row).doesNotContainKey("replaced"));
        form.retireForRevision(18);
        assertThat(EFormUtil.listPatientEForms(login, EFormUtil.DATE, EFormUtil.DELETED, "42", null))
                .singleElement().satisfies(row -> assertThat(row.get("replaced")).isEqualTo(true));
        assertThat(EFormUtil.getFormsSameFidSamePatient(login, "17", EFormUtil.DATE)).hasSize(1);
    }

    @Test
    void shouldDeclineAuthenticatedListingsWithoutAProviderAndPreserveLegacyRoleFiltering() {
        var dataDao = createAndRegisterMock(EFormDataDao.class);
        var unknownProvider = mock(LoggedInInfo.class);
        when(unknownProvider.getLoggedInProviderNo()).thenReturn(" ");

        assertThat(EFormUtil.listPatientEFormsNoData((LoggedInInfo) null, "42")).isEmpty();
        assertThat(EFormUtil.listPatientEFormsNoData(unknownProvider, "42")).isEmpty();
        assertThat(EFormUtil.getFormsSameFidSamePatient((LoggedInInfo) null, "17", EFormUtil.SUBJECT)).isEmpty();
        assertThat(EFormUtil.getFormsSameFidSamePatient(unknownProvider, "17", EFormUtil.SUBJECT)).isEmpty();
        verifyNoInteractions(dataDao);

        var historical = new EFormData();
        historical.setId(17);
        historical.setFormId(23);
        historical.setFormDate(new Date(0));
        historical.setFormTime(new Date(0));
        historical.setRoleType("restricted");
        when(dataDao.getFormsSameFidSamePatient(17)).thenReturn(new ArrayList<>(List.of(historical)));
        when(dataDao.findByDemographicIdCurrentNoData(42, true)).thenReturn(List.of(
                Map.of("id", 17, "formId", 23, "roleType", "restricted"), Map.of("id", 18, "formId", 24)));
        var privileges = createAndRegisterMock(SecObjPrivilegeDao.class);
        var grant = new SecObjPrivilege();
        grant.setId(new SecObjPrivilegePrimaryKey("intake", "_eform.restricted"));
        grant.setPrivilege("r");
        when(privileges.findByObjectNames(List.of("_eform.restricted"))).thenReturn(List.of(grant));

        assertThat(EFormUtil.listPatientEFormsNoData("42", null)).hasSize(2);
        assertThat(EFormUtil.listPatientEFormsNoData("42", "doctor")).hasSize(1);
        assertThat(EFormUtil.getFormsSameFidSamePatient("17", EFormUtil.SUBJECT, null)).hasSize(1);
        assertThat(EFormUtil.getFormsSameFidSamePatient("17", EFormUtil.SUBJECT, "doctor")).isEmpty();

        var login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("HAR100");
        createAndRegisterMock(SecurityInfoManager.class);
        assertThat(EFormUtil.listPatientEFormsNoData(login, "42"))
                .extracting(row -> String.class.cast(row.get("fdid"))).containsExactly("18");
    }

    @Test
    void shouldReturnTrueOrFalse_basedOnActiveFormMaxId() {
        EFormDao eFormDao = createAndRegisterMock(EFormDao.class);
        when(eFormDao.findMaxIdForActiveForm("ActiveForm")).thenReturn(17);
        when(eFormDao.findMaxIdForActiveForm("RetiredForm")).thenReturn(null);

        assertThat(EFormUtil.formExistsInDB("ActiveForm")).isTrue();
        assertThat(EFormUtil.formExistsInDB("RetiredForm")).isFalse();
    }

    @Test
    void shouldPreserveTheExistingFileList_whenDirectoryListingFails() {
        File directory = mock(File.class);
        when(directory.isDirectory()).thenReturn(true);
        when(directory.list()).thenReturn(null);
        var existing = new ArrayList<>(List.of("previous.rtl"));

        assertThat(EFormUtil.getFiles(directory, ".*rtl$", existing)).isSameAs(existing)
                .containsExactly("previous.rtl");
        assertThat(EFormUtil.getRichTextLetterTemplates(directory)).isEmpty();
    }

    @Test
    void shouldListMatchingTemplates_whenTheDirectoryCanBeRead(@TempDir Path directory) throws IOException {
        Files.createFile(directory.resolve("Letter.RTL"));
        Path otherFile = Files.createFile(directory.resolve("other.pdf"));

        assertThat(EFormUtil.getRichTextLetterTemplates(directory.toFile())).containsExactly("Letter.RTL");
        assertThat(EFormUtil.getRichTextLetterTemplates(otherFile.toFile())).isEmpty();
    }

    @Test
    @DisplayName("should allow closing braces outside unresolved template markers")
    void shouldAllow_closingBracesOutsideUnresolvedTemplateMarkers() {
        assertThatCode(() -> EFormSqlSafety.validateLegacySqlSafety(
                "select JSON_OBJECT('status', '}') as payload from demographic"))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("should allow the newline literals a clinic's own AP field joins notes with")
    void shouldAllow_newlineLiteralsInHistorySql() {
        assertThatCode(() -> EFormSqlSafety.validateLegacySqlSafety(
                "SELECT GROUP_CONCAT(CONCAT(IFNULL(note, \"Please contact support\"), \"\\n\") SEPARATOR ' ')"
                        + " AS familyHistory FROM casemgmt_note WHERE demographic_no = ?"))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("should reject unresolved template markers")
    void shouldReject_unresolvedTemplateMarkers() {
        assertThatThrownBy(() -> EFormSqlSafety.validateLegacySqlSafety(
                "select * from demographic where provider_no = ${providerNo}"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Unsafe dynamic SQL template");
    }

    @Test
    @DisplayName("should reject stacked statements")
    void shouldReject_stackedStatements() {
        assertThatThrownBy(() -> EFormSqlSafety.validateLegacySqlSafety(
                "select * from demographic; drop table provider"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Unsafe SQL detected");
    }

    @Test
    @DisplayName("should reject SQL comments outside literals")
    void shouldReject_sqlCommentsOutsideLiterals() {
        assertThatThrownBy(() -> EFormSqlSafety.validateLegacySqlSafety(
                "select * from demographic -- comment"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Unsafe SQL detected");
    }

    @Test
    @DisplayName("should keep only the newest showLatestFormOnly copy per formId and delegate batch id lookup")
    void shouldSelectLatestShowLatestFormOnlyCopies_inMemoryWithoutExtraQueries() {
        EFormDataDao dataDao = createAndRegisterMock(EFormDataDao.class);

        EFormData older = new EFormData();
        older.setId(10);
        older.setFormId(77);
        older.setFormDate(new Date(1_000L));
        older.setFormTime(new Date(1_000L));
        older.setShowLatestFormOnly(true);

        EFormData newer = new EFormData();
        newer.setId(11);
        newer.setFormId(77);
        newer.setFormDate(new Date(2_000L));
        newer.setFormTime(new Date(2_000L));
        newer.setShowLatestFormOnly(true);

        EFormData trailingOlder = new EFormData();
        trailingOlder.setId(12);
        trailingOlder.setFormId(77);
        trailingOlder.setFormDate(new Date(500L));
        trailingOlder.setFormTime(new Date(500L));
        trailingOlder.setShowLatestFormOnly(true);

        EFormData normal = new EFormData();
        normal.setId(13);
        normal.setFormId(88);
        normal.setFormDate(new Date(1_000L));
        normal.setFormTime(new Date(1_000L));
        normal.setShowLatestFormOnly(false);

        EFormData nullFormId = new EFormData();
        nullFormId.setId(14);
        nullFormId.setFormId(null);
        nullFormId.setShowLatestFormOnly(true);

        when(dataDao.findByDemographicIdCurrent(42, true))
                .thenReturn(List.of(older, newer, trailingOlder, normal, nullFormId));
        when(dataDao.findLatestShowLatestFormOnlyIds(42)).thenReturn(java.util.Set.of(11));

        List<EFormData> selected = EFormUtil.listPatientEFormsShowLatestOnly("42");
        assertThat(selected).containsExactly(newer, normal);
        assertThat(EFormUtil.findLatestShowLatestFormOnlyIds(42)).containsExactly(11);
    }
}
