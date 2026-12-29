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
package io.github.carlos_emr.carlos.security;

import java.util.List;
import java.util.Vector;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayEFormController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Verifies that former 3-argument {@link OscarRoleObjectPrivilege#checkPrivilege} call sites
 * ({@code EFormUtil}, {@code EctDisplayEFormController}, restricted document queues) honor
 * priority-elevated {@code o} denials and per-provider {@code o} lockouts.
 *
 * @since 2026-12-05
 */
@DisplayName("Priority-Aware Queue and eForm Authorization Tests")
@Tag("unit")
@Tag("fast")
@Tag("security")
class PriorityAndInactiveRoleEnforcementUnitTest extends CarlosUnitTestBase {

    private SecObjPrivilegeDao mockPrivilegeDao;

    @BeforeEach
    void setUp() {
        mockPrivilegeDao = createAndRegisterMock(SecObjPrivilegeDao.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.GroupNoteDao.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.CaseManagementIssueNotesDao.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.casemgmt.service.NoteService.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.managers.TicklerManager.class);
        when(mockPrivilegeDao.findByObjectNames(any())).thenReturn(List.of());
    }

    private static SecObjPrivilege row(String roleUserGroup, String objectName, String privilege, int priority) {
        SecObjPrivilege sop = new SecObjPrivilege();
        sop.setId(new SecObjPrivilegePrimaryKey(roleUserGroup, objectName));
        sop.setPrivilege(privilege);
        sop.setPriority(priority);
        return sop;
    }

    @Test
    @DisplayName("should exclude restricted eForm when higher-priority NORIGHTS overrides doctor grant")
    void shouldExcludeRestrictedEForm_whenPriorityOneNoRightsOverridesDoctorGrant() {
        when(mockPrivilegeDao.findByObjectNames(List.of("_eform.restricted"))).thenReturn(List.of(
                row("restricted_group", "_eform.restricted", "o", 1),
                row("doctor", "_eform.restricted", "x", 0)));

        EFormData restrictedForm = new EFormData();
        restrictedForm.setId(10);
        restrictedForm.setRoleType("restricted");

        List<EFormData> filtered = EctDisplayEFormController.filterRoles(
                List.of(restrictedForm), "doctor,restricted_group,999998");

        assertThat(filtered).isEmpty();
    }

    @Test
    @DisplayName("should reject restricted document queue when per-provider priority-0 NORIGHTS overrides active role grant")
    void shouldRejectRestrictedQueue_whenProviderNoRightsOverridesRoleGrant() {
        when(mockPrivilegeDao.findByObjectNames(List.of("_queue.5"))).thenReturn(List.of(
                row("doctor", "_queue.5", "x", 0),
                row("999998", "_queue.5", "o", 0)));

        Vector<Object> vec = OscarRoleObjectPrivilege.getPrivilegeProp("_queue.5");
        boolean allowed = OscarRoleObjectPrivilege.evaluateRows(
                OscarRoleObjectPrivilege.extractRows(vec, "_queue.5"),
                "_queue.5", "999998", List.of("doctor"), false, SecurityInfoManager.READ);

        assertThat(allowed).isFalse();
    }

    @Test
    @DisplayName("should reject restricted document queue when inactive roles leave provider with no active roles")
    void shouldRejectRestrictedQueue_whenInactiveRoleExcludedLeavingNoActiveRoles() {
        when(mockPrivilegeDao.findByObjectNames(List.of("_queue.5"))).thenReturn(List.of(
                row("doctor", "_queue.5", "x", 0)));

        Vector<Object> vec = OscarRoleObjectPrivilege.getPrivilegeProp("_queue.5");
        boolean allowed = OscarRoleObjectPrivilege.evaluateRows(
                OscarRoleObjectPrivilege.extractRows(vec, "_queue.5"),
                "_queue.5", "999998", List.of(), false, SecurityInfoManager.READ);

        assertThat(allowed).isFalse();
    }

    @Test
    @DisplayName("should honor higher-priority NORIGHTS in legacy CaseManagementViewAction.hasPrivilege")
    void shouldHonorPriorityNoRights_inCaseManagementViewActionHasPrivilege() {
        when(mockPrivilegeDao.findByObjectNames(List.of("_newCasemgmt.medicalHistory"))).thenReturn(List.of(
                row("restricted", "_newCasemgmt.medicalHistory", "o", 1),
                row("doctor", "_newCasemgmt.medicalHistory", "x", 0)));

        var action = new io.github.carlos_emr.carlos.casemgmt.web.CaseManagementViewAction();

        assertThat(action.hasPrivilege("_newCasemgmt.medicalHistory", "doctor,restricted")).isFalse();
        assertThat(action.hasPrivilege("_newCasemgmt.medicalHistory", "doctor")).isTrue();
    }

    @Test
    @DisplayName("should enforce optional per-flowsheet overrides alongside mandatory base privilege")
    void shouldEnforceOptionalFlowsheetOverride_alongsideMandatoryBasePrivilege() {
        var security = org.mockito.Mockito.mock(SecurityInfoManager.class);
        var login = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.utility.LoggedInInfo.class);
        when(security.hasPrivilege(login, "_measurement", "r", null)).thenReturn(true);
        // No per-flowsheet rows for tracker -> allowed via base _measurement.
        when(mockPrivilegeDao.findByObjectNames(List.of("_flowsheet.tracker"))).thenReturn(List.of());
        assertThat(OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                security, login, "_measurement", "_flowsheet.tracker", "r", null)).isTrue();

        // Configured per-flowsheet row for diab2 -> delegates fail-closed to SecurityInfoManager.
        when(mockPrivilegeDao.findByObjectNames(List.of("_flowsheet.diab2")))
                .thenReturn(List.of(row("doctor", "_flowsheet.diab2", "o", 0)));
        when(security.hasPrivilege(login, "_flowsheet.diab2", "r", null)).thenReturn(false);
        assertThat(OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                security, login, "_measurement", "_flowsheet.diab2", "r", null)).isFalse();

        // Missing base privilege fails closed immediately.
        when(security.hasPrivilege(login, "_measurement", "r", null)).thenReturn(false);
        assertThat(OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                security, login, "_measurement", "_flowsheet.tracker", "r", null)).isFalse();
    }

    @Test
    @DisplayName("should honor priority-1 and per-provider NORIGHTS across all six migrated EFormUtil role-filter sites")
    @SuppressWarnings("deprecation")
    void shouldHonorPriorityAndProviderNoRights_acrossAllSixEFormUtilRoleFilters() {
        var eformDao = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.EFormDao.class);
        var eformDataDao = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.EFormDataDao.class);

        when(mockPrivilegeDao.findByObjectNames(List.of("_eform.allowed")))
                .thenReturn(List.of(row("doctor", "_eform.allowed", "r", 0)));
        when(mockPrivilegeDao.findByObjectNames(List.of("_eform.restricted")))
                .thenReturn(List.of(
                        row("restricted_group", "_eform.restricted", "o", 1),
                        row("doctor", "_eform.restricted", "x", 0)));
        when(mockPrivilegeDao.findByObjectNames(List.of("_eform.provider_locked")))
                .thenReturn(List.of(
                        row("doctor", "_eform.provider_locked", "x", 0),
                        row("999998", "_eform.provider_locked", "o", 0)));

        java.util.Date now = new java.util.Date();
        String userRoles = "doctor,restricted_group,999998";
        String otherProviderRoles = "doctor,restricted_group,123456";

        // 1. EFormUtil.listEForms(sortBy, deleted, userRoles)
        var allowedDef = new io.github.carlos_emr.carlos.commn.model.EForm();
        org.springframework.test.util.ReflectionTestUtils.setField(allowedDef, "id", 1);
        allowedDef.setFormName("Allowed");
        allowedDef.setRoleType("allowed");
        allowedDef.setFormDate(now);
        allowedDef.setFormTime(now);
        var restrictedDef = new io.github.carlos_emr.carlos.commn.model.EForm();
        org.springframework.test.util.ReflectionTestUtils.setField(restrictedDef, "id", 2);
        restrictedDef.setFormName("Restricted");
        restrictedDef.setRoleType("restricted");
        restrictedDef.setFormDate(now);
        restrictedDef.setFormTime(now);
        var lockedDef = new io.github.carlos_emr.carlos.commn.model.EForm();
        org.springframework.test.util.ReflectionTestUtils.setField(lockedDef, "id", 3);
        lockedDef.setFormName("Locked");
        lockedDef.setRoleType("provider_locked");
        lockedDef.setFormDate(now);
        lockedDef.setFormTime(now);
        when(eformDao.findByStatus(org.mockito.ArgumentMatchers.eq(true), any()))
                .thenReturn(List.of(allowedDef, restrictedDef, lockedDef));

        var list1 = io.github.carlos_emr.carlos.eform.EFormUtil.listEForms(
                io.github.carlos_emr.carlos.eform.EFormUtil.NAME,
                io.github.carlos_emr.carlos.eform.EFormUtil.CURRENT, userRoles);
        assertThat(list1).extracting(m -> String.valueOf(m.get("formName"))).containsExactly("Allowed");

        // Shared EFormData fixtures for sites 2, 3, and 6
        EFormData allowedData = new EFormData();
        allowedData.setId(101);
        allowedData.setFormId(1);
        allowedData.setFormName("Allowed");
        allowedData.setSubject("SubA");
        allowedData.setFormDate(now);
        allowedData.setFormTime(now);
        allowedData.setRoleType("allowed");
        allowedData.setProviderNo("999998");
        EFormData deniedData = new EFormData();
        deniedData.setId(102);
        deniedData.setFormId(2);
        deniedData.setFormName("Restricted");
        deniedData.setSubject("SubR");
        deniedData.setFormDate(now);
        deniedData.setFormTime(now);
        deniedData.setRoleType("restricted");
        deniedData.setProviderNo("999998");
        EFormData providerLockedData = new EFormData();
        providerLockedData.setId(103);
        providerLockedData.setFormId(3);
        providerLockedData.setFormName("Locked");
        providerLockedData.setSubject("SubL");
        providerLockedData.setFormDate(now);
        providerLockedData.setFormTime(now);
        providerLockedData.setRoleType("provider_locked");
        providerLockedData.setProviderNo("999998");

        // 2. listPatientEForms(sortBy, deleted, demoNo, userRoles, offset, itemsToReturn)
        when(eformDataDao.findByDemographicIdCurrent(42, true, 0, 10, io.github.carlos_emr.carlos.eform.EFormUtil.NAME))
                .thenReturn(new java.util.ArrayList<>(List.of(allowedData, deniedData, providerLockedData)));
        var list2 = io.github.carlos_emr.carlos.eform.EFormUtil.listPatientEForms(
                io.github.carlos_emr.carlos.eform.EFormUtil.NAME,
                io.github.carlos_emr.carlos.eform.EFormUtil.CURRENT, "42", userRoles, 0, 10);
        assertThat(list2).extracting(m -> String.valueOf(m.get("formName"))).containsExactly("Allowed");

        // 3. listPatientEForms(sortBy, deleted, demoNo, userRoles)
        when(eformDataDao.findByDemographicIdCurrent(42, true))
                .thenReturn(new java.util.ArrayList<>(List.of(allowedData, deniedData, providerLockedData)));
        var list3 = io.github.carlos_emr.carlos.eform.EFormUtil.listPatientEForms(
                io.github.carlos_emr.carlos.eform.EFormUtil.NAME,
                io.github.carlos_emr.carlos.eform.EFormUtil.CURRENT, "42", userRoles);
        assertThat(list3).extracting(m -> String.valueOf(m.get("formName"))).containsExactly("Allowed");

        // 4. listPatientEFormsNoData(demoNo, userRoles)
        java.util.Map<String, Object> allowedMap = new java.util.HashMap<>();
        allowedMap.put("id", 201);
        allowedMap.put("formId", 1);
        allowedMap.put("formName", "Allowed");
        allowedMap.put("subject", "SubA");
        allowedMap.put("formDate", now);
        allowedMap.put("formTime", now);
        allowedMap.put("roleType", "allowed");
        allowedMap.put("providerNo", "999998");
        java.util.Map<String, Object> deniedMap = new java.util.HashMap<>(allowedMap);
        deniedMap.put("id", 202);
        deniedMap.put("formName", "Restricted");
        deniedMap.put("roleType", "restricted");
        java.util.Map<String, Object> lockedMap = new java.util.HashMap<>(allowedMap);
        lockedMap.put("id", 203);
        lockedMap.put("formName", "Locked");
        lockedMap.put("roleType", "provider_locked");
        when(eformDataDao.findByDemographicIdCurrentNoData(42, true))
                .thenReturn(List.of(allowedMap, deniedMap, lockedMap));
        var list4 = io.github.carlos_emr.carlos.eform.EFormUtil.listPatientEFormsNoData("42", userRoles);
        assertThat(list4).extracting(m -> String.valueOf(m.get("formName"))).containsExactly("Allowed");
        // The provider deny alone hides Locked: another provider with the same roles sees it.
        var list4Other = io.github.carlos_emr.carlos.eform.EFormUtil.listPatientEFormsNoData("42", otherProviderRoles);
        assertThat(list4Other).extracting(m -> String.valueOf(m.get("formName"))).containsExactly("Allowed", "Locked");

        // 5. listEForms(sortBy, deleted, group, userRoles) -> canListRole
        var allowedRow = new io.github.carlos_emr.carlos.commn.dao.EFormListingRow(
                "", "1", "Allowed", "SubA", "a.html", "2026-12-06", "10:00", "allowed");
        var deniedRow = new io.github.carlos_emr.carlos.commn.dao.EFormListingRow(
                "", "2", "Restricted", "SubR", "r.html", "2026-12-06", "10:00", "restricted");
        var lockedRow = new io.github.carlos_emr.carlos.commn.dao.EFormListingRow(
                "", "3", "Locked", "SubL", "l.html", "2026-12-06", "10:00", "provider_locked");
        when(eformDao.findLibraryInGroup(true, "grp", io.github.carlos_emr.carlos.eform.EFormUtil.NAME))
                .thenReturn(List.of(allowedRow, deniedRow, lockedRow));
        var list5 = io.github.carlos_emr.carlos.eform.EFormUtil.listEForms(
                io.github.carlos_emr.carlos.eform.EFormUtil.NAME,
                io.github.carlos_emr.carlos.eform.EFormUtil.CURRENT, "grp", userRoles);
        assertThat(list5).extracting(m -> String.valueOf(m.get("formName"))).containsExactly("Allowed");
        var list5Other = io.github.carlos_emr.carlos.eform.EFormUtil.listEForms(
                io.github.carlos_emr.carlos.eform.EFormUtil.NAME,
                io.github.carlos_emr.carlos.eform.EFormUtil.CURRENT, "grp", otherProviderRoles);
        assertThat(list5Other).extracting(m -> String.valueOf(m.get("formName"))).containsExactly("Allowed", "Locked");

        // 6. getFormsSameFidSamePatient(fdid, sortBy, userRoles)
        when(eformDataDao.getFormsSameFidSamePatient(101))
                .thenReturn(new java.util.ArrayList<>(List.of(allowedData, deniedData, providerLockedData)));
        var list6 = io.github.carlos_emr.carlos.eform.EFormUtil.getFormsSameFidSamePatient(
                "101", io.github.carlos_emr.carlos.eform.EFormUtil.DATE, userRoles);
        assertThat(list6).extracting(m -> String.valueOf(m.get("formName"))).containsExactly("Allowed");
    }
}
