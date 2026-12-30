/**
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
package io.github.carlos_emr.carlos.util;

import java.util.Collection;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.Vector;
import java.util.function.Predicate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManagerImpl;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege.PrivilegeRow;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link OscarRoleObjectPrivilege} covering {@code checkRights} precision,
 * multi-object immutable {@link PrivilegeRow} evaluation, canonical demographic ID validation,
 * case/whitespace role normalization, exact active-role matching, and NORIGHTS precedence.
 *
 * @since 2026-12-05
 */
@DisplayName("OscarRoleObjectPrivilege Unit Tests")
@Tag("unit")
@Tag("fast")
@Tag("security")
class OscarRoleObjectPrivilegeUnitTest extends CarlosUnitTestBase {

    private SecObjPrivilegeDao mockPrivilegeDao;

    @BeforeEach
    void setUp() {
        mockPrivilegeDao = createAndRegisterMock(SecObjPrivilegeDao.class);
        when(mockPrivilegeDao.findByObjectNames(any())).thenReturn(List.of());
    }

    private static SecObjPrivilege row(String roleUserGroup, String objectName, String privilege, int priority) {
        SecObjPrivilege sop = new SecObjPrivilege();
        sop.setId(new SecObjPrivilegePrimaryKey(roleUserGroup, objectName));
        sop.setPrivilege(privilege);
        sop.setPriority(priority);
        return sop;
    }

    @Nested
    @DisplayName("checkRights token matching")
    class CheckRightsTests {

        @Test
        @DisplayName("should match explicit only-read query when stored token is or")
        void shouldMatchExplicitOnlyRead_whenStoredTokenIsOr() {
            boolean[] result = OscarRoleObjectPrivilege.checkRights("or", "or");
            assertThat(result).containsExactly(true, true);
        }

        @Test
        @DisplayName("should reject plain read when querying explicit only-read")
        void shouldRejectPlainRead_whenQueryingExplicitOnlyRead() {
            assertThat(OscarRoleObjectPrivilege.checkRights("r", "or")).containsExactly(false, false);
            assertThat(OscarRoleObjectPrivilege.checkRights("x", "or")).containsExactly(false, false);
        }

        @Test
        @DisplayName("should match explicit only-write query when stored token is ow")
        void shouldMatchExplicitOnlyWrite_whenStoredTokenIsOw() {
            boolean[] result = OscarRoleObjectPrivilege.checkRights("ow", "ow");
            assertThat(result).containsExactly(true, true);
        }

        @Test
        @DisplayName("should reject plain write when querying explicit only-write")
        void shouldRejectPlainWrite_whenQueryingExplicitOnlyWrite() {
            assertThat(OscarRoleObjectPrivilege.checkRights("w", "ow")).containsExactly(false, false);
            assertThat(OscarRoleObjectPrivilege.checkRights("x", "ow")).containsExactly(false, false);
        }

        @Test
        @DisplayName("should reject empty and blank inputs immediately")
        void shouldRejectBlankInputs_whenPrivilegeOrRightIsBlank() {
            assertThat(OscarRoleObjectPrivilege.checkRights("r", "")).containsExactly(false, false);
            assertThat(OscarRoleObjectPrivilege.checkRights("", "r")).containsExactly(false, false);
            assertThat(OscarRoleObjectPrivilege.checkRights("r", "   ")).containsExactly(false, false);
            assertThat(OscarRoleObjectPrivilege.checkRights("   ", "r")).containsExactly(false, false);
            assertThat(OscarRoleObjectPrivilege.checkRights(null, "r")).containsExactly(false, false);
            assertThat(OscarRoleObjectPrivilege.checkRights("r", null)).containsExactly(false, false);
        }

        @Test
        @DisplayName("should reject multi-character requested rights such as ruw")
        void shouldRejectMultiCharHierarchySubstring_whenQueryingRuw() {
            assertThat(OscarRoleObjectPrivilege.checkRights("r", "ruw")).containsExactly(false, false);
            assertThat(OscarRoleObjectPrivilege.checkRights("w", "ruw")).containsExactly(false, false);
            assertThat(OscarRoleObjectPrivilege.checkRights("ruw", "ru")).containsExactly(false, false);
            assertThat(OscarRoleObjectPrivilege.checkRights("x", "ruw")).containsExactly(true, false);
        }

        @Test
        @DisplayName("should grant each right a stored concatenated token holds, as the privilege editor saves ticked boxes")
        void shouldGrantEachHeldRight_forConcatenatedStoredToken() {
            // providerPrivilege.jsp saves Read + Update as "ru" (no separators). Before #6859 the
            // substring lookup granted read for "ru"; exact equality would grant nothing at all.
            assertThat(OscarRoleObjectPrivilege.checkRights("ru", "r")).containsExactly(true, false);
            assertThat(OscarRoleObjectPrivilege.checkRights("ru", "u")).containsExactly(true, false);
            assertThat(OscarRoleObjectPrivilege.checkRights("ru", "w")).containsExactly(false, false);
            assertThat(OscarRoleObjectPrivilege.checkRights("ruw", "r")).containsExactly(true, false);
            assertThat(OscarRoleObjectPrivilege.checkRights("ruw", "w")).containsExactly(true, false);
            assertThat(OscarRoleObjectPrivilege.checkRights("rd", "d")).containsExactly(true, false);
            assertThat(OscarRoleObjectPrivilege.checkRights("rd", "w")).containsExactly(false, false);
            assertThat(OscarRoleObjectPrivilege.checkRights("RU", "r")).containsExactly(true, false);
            // Only bare right letters compose; anything else still needs exact equality.
            assertThat(OscarRoleObjectPrivilege.checkRights("rx", "r")).containsExactly(false, false);
            assertThat(OscarRoleObjectPrivilege.checkRights("ro", "o")).containsExactly(false, false);
            assertThat(OscarRoleObjectPrivilege.checkRights("ru", "o")).containsExactly(false, false);
            assertThat(OscarRoleObjectPrivilege.checkRights("ru", "x")).containsExactly(false, false);
        }

        @Test
        @DisplayName("should honor single-character r/u/w hierarchy, delete equality, and full-access wildcard")
        void shouldHonorSingleCharHierarchy_forReadUpdateWriteDeleteAndWildcard() {
            assertThat(OscarRoleObjectPrivilege.checkRights("w", "r")).containsExactly(true, false);
            assertThat(OscarRoleObjectPrivilege.checkRights("u", "r")).containsExactly(true, false);
            assertThat(OscarRoleObjectPrivilege.checkRights("r", "w")).containsExactly(false, false);
            assertThat(OscarRoleObjectPrivilege.checkRights("d", "d")).containsExactly(true, false);
            assertThat(OscarRoleObjectPrivilege.checkRights("w", "d")).containsExactly(false, false);
            assertThat(OscarRoleObjectPrivilege.checkRights("x", "*")).containsExactly(true, false);
            assertThat(OscarRoleObjectPrivilege.checkRights("w", "*")).containsExactly(false, false);
            assertThat(OscarRoleObjectPrivilege.checkRights("o", "o")).containsExactly(true, false);
            assertThat(OscarRoleObjectPrivilege.checkRights("or", "o")).containsExactly(false, true);
        }
    }

    @Nested
    @DisplayName("Multi-object immutable row isolation")
    class MultiObjectIsolationTests {

        @Test
        @DisplayName("should evaluate comma-separated objects independently regardless of row order")
        void shouldEvaluateCommaSeparatedObjectsIndependently_regardlessOfRowOrder() {
            // Regression for doctor holding _report:x (prio 0) and _admin.reporting:o (prio 0)
            // across "_report,_admin.reporting": neither row order may clobber _report.
            List<PrivilegeRow> reportFirst = List.of(
                    new PrivilegeRow("_report", "doctor", "x", 0),
                    new PrivilegeRow("_admin.reporting", "doctor", "o", 0));
            List<PrivilegeRow> reportingFirst = List.of(
                    new PrivilegeRow("_admin.reporting", "doctor", "o", 0),
                    new PrivilegeRow("_report", "doctor", "x", 0));

            assertThat(OscarRoleObjectPrivilege.evaluateRows(
                    reportFirst, "_report,_admin.reporting", "999998", List.of("doctor"), false, "r")).isTrue();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(
                    reportingFirst, "_report,_admin.reporting", "999998", List.of("doctor"), false, "r")).isTrue();
        }

        @Test
        @DisplayName("should preserve higher-priority deny on one object without inverting another object")
        void shouldPreserveHigherPriorityDeny_withoutInvertingAnotherObject() {
            when(mockPrivilegeDao.findByObjectNames(any())).thenReturn(List.of(
                    row("doctor", "_objA", "o", 2),
                    row("doctor", "_objB", "w", 0)));

            Vector<Object> vec = OscarRoleObjectPrivilege.getPrivilegeProp("_objA,_objB");
            // _objA alone must still honor priority-2 deny; _objA,_objB grants via _objB.
            assertThat(OscarRoleObjectPrivilege.checkPrivilege("doctor", vec, "w")).isTrue();

            when(mockPrivilegeDao.findByObjectNames(any())).thenReturn(List.of(
                    row("doctor", "_objA", "o", 2),
                    row("admin", "_objA", "x", 0)));
            Vector<Object> singleVec = OscarRoleObjectPrivilege.getPrivilegeProp("_objA");
            assertThat(OscarRoleObjectPrivilege.checkPrivilege("doctor,admin", singleVec, "r")).isFalse();
        }
    }

    @Nested
    @DisplayName("Canonical demographicNo validation")
    class CanonicalDemographicNoTests {

        @ParameterizedTest
        @ValueSource(strings = {"1", "42", "999998", "2147483647"})
        @DisplayName("should accept canonical positive base-10 integer strings")
        void shouldAcceptCanonicalPositiveId_forValidIntegers(String value) {
            assertThat(OscarRoleObjectPrivilege.canonicalizePositiveDemographicNo(value)).isEqualTo(value);
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {
                " ", "0", "-1", "00123", "+123", " 123", "123 ", "\t123",
                "42,_demographic", "123,456", "2147483648", "abc", "\u0661\u0662\u0663"
        })
        @DisplayName("should reject non-canonical aliases, zero/negative values, whitespace, and commas")
        void shouldRejectNonCanonicalId_forInvalidInputs(String candidate) {
            assertThat(OscarRoleObjectPrivilege.canonicalizePositiveDemographicNo(candidate)).isNull();
        }
    }

    @Nested
    @DisplayName("Role normalization and exact active role matching")
    class RoleNormalizationTests {

        @Test
        @DisplayName("should normalize mixed-case and whitespace-padded roles across lookups")
        void shouldNormalizeMixedCaseAndPaddedRoles_whenEvaluatingPrivileges() {
            List<PrivilegeRow> rows = List.of(
                    new PrivilegeRow("_demographic$42", "  Doctor  ", "o", 0));

            assertThat(OscarRoleObjectPrivilege.evaluateRows(
                    rows, "_demographic$42", "999998", List.of("DOCTOR"), true, "o")).isTrue();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(
                    rows, "_demographic$42", "999998", List.of(" doctor "), true, "r")).isFalse();
        }

        @Test
        @DisplayName("should reject custom role names containing admin or er_clerk only as substrings")
        void shouldRejectSubstringRoleMatches_whenCheckingExactActiveRole() {
            SecurityInfoManager sim = mock(SecurityInfoManager.class);
            LoggedInInfo info = mock(LoggedInInfo.class);
            Secuserrole customAdmin = new Secuserrole();
            customAdmin.setRoleName("clinic_administrator");
            Secuserrole customClerk = new Secuserrole();
            customClerk.setRoleName("super_er_clerk");
            Secuserrole customVaccine = new Secuserrole();
            customVaccine.setRoleName("Assistant Vaccine Provider");
            Secuserrole customDoctor = new Secuserrole();
            customDoctor.setRoleName("pseudo_doctor");
            when(sim.getRoles(info)).thenReturn(List.of(customAdmin, customClerk, customVaccine, customDoctor));

            assertThat(OscarRoleObjectPrivilege.hasExactActiveRole(sim, info, "admin")).isFalse();
            assertThat(OscarRoleObjectPrivilege.hasExactActiveRole(sim, info, "doctor")).isFalse();
            assertThat(OscarRoleObjectPrivilege.hasExactActiveRole(sim, info, "er_clerk")).isFalse();
            assertThat(OscarRoleObjectPrivilege.hasExactActiveRole(sim, info, "Vaccine Provider")).isFalse();
        }

        @Test
        @DisplayName("should match exact active roles case-insensitively with whitespace trimming")
        void shouldMatchExactActiveRole_withTrimAndCaseInsensitivity() {
            SecurityInfoManager sim = mock(SecurityInfoManager.class);
            LoggedInInfo info = mock(LoggedInInfo.class);
            Secuserrole admin = new Secuserrole();
            admin.setRoleName("  Admin ");
            when(sim.getRoles(info)).thenReturn(List.of(admin));

            assertThat(OscarRoleObjectPrivilege.hasExactActiveRole(sim, info, "admin")).isTrue();
            assertThat(OscarRoleObjectPrivilege.hasExactActiveRole(sim, info, "doctor", "admin")).isTrue();
            assertThat(OscarRoleObjectPrivilege.hasExactActiveRole(sim, info, "doctor")).isFalse();
        }
    }

    @Nested
    @DisplayName("Deterministic NORIGHTS precedence")
    class NoRightsPrecedenceTests {

        @Test
        @DisplayName("should enforce general per-provider NORIGHTS at default priority 0 over role grant")
        void shouldDenyGeneralAccess_whenProviderHasDefaultPriorityZeroNoRights() {
            List<PrivilegeRow> rows = List.of(
                    new PrivilegeRow("_tickler", "doctor", "x", 0),
                    new PrivilegeRow("_tickler", "999998", "o", 0));

            assertThat(OscarRoleObjectPrivilege.evaluateRows(
                    rows, "_tickler", "999998", List.of("doctor"), false, "r")).isFalse();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(
                    rows, "_tickler", "999998", List.of("doctor"), false, "o")).isTrue();
        }

        @Test
        @DisplayName("should cap a provider at its concatenated ticked rights over a broader role grant")
        void shouldCapProviderAtCompositeRights_overDefaultPriorityRoleWrite() {
            List<PrivilegeRow> rows = List.of(
                    new PrivilegeRow("_tickler", "doctor", "w", 0),
                    new PrivilegeRow("_tickler", "999998", "rd", 0));

            assertThat(OscarRoleObjectPrivilege.evaluateRows(rows, "_tickler", "999998", List.of("doctor"), false, "r"))
                    .isTrue();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(rows, "_tickler", "999998", List.of("doctor"), false, "d"))
                    .isTrue();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(rows, "_tickler", "999998", List.of("doctor"), false, "w"))
                    .isFalse();
            // Another provider with the same role still gets the role's write.
            assertThat(OscarRoleObjectPrivilege.evaluateRows(rows, "_tickler", "123456", List.of("doctor"), false, "w"))
                    .isTrue();

            // The "only"-prefixed form ("ord") caps the provider the same way.
            List<PrivilegeRow> onlyRows = List.of(
                    new PrivilegeRow("_tickler", "doctor", "w", 0),
                    new PrivilegeRow("_tickler", "999998", "ord", 0));
            assertThat(OscarRoleObjectPrivilege.evaluateRows(onlyRows, "_tickler", "999998", List.of("doctor"), false, "r"))
                    .isTrue();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(onlyRows, "_tickler", "999998", List.of("doctor"), false, "d"))
                    .isTrue();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(onlyRows, "_tickler", "999998", List.of("doctor"), false, "w"))
                    .isFalse();
        }

        @Test
        @DisplayName("should classify the rows that apply to a caller and recognise an _all read-only cap")
        void shouldClassifyCallerRows_withEveryoneReadOnlyCap() {
            PrivilegeRow cap = new PrivilegeRow("_flowsheet$42", "_all", "|or|", 0);
            PrivilegeRow lockout = new PrivilegeRow("_flowsheet$42", "_all", "o", 0);
            PrivilegeRow nurse = new PrivilegeRow("_flowsheet$42", "nurse", "o", 0);
            PrivilegeRow doctorReadOnly = new PrivilegeRow("_flowsheet$42", "Doctor", "or", 0);

            assertThat(OscarRoleObjectPrivilege.rowsAppliedToCaller(null, List.of("doctor"))).isEmpty();
            assertThat(OscarRoleObjectPrivilege.rowsAppliedToCaller(List.of(), List.of("doctor"))).isEmpty();
            assertThat(OscarRoleObjectPrivilege.rowsAppliedToCaller(List.of(cap, nurse), null)).containsExactly(cap);
            assertThat(OscarRoleObjectPrivilege.rowsAppliedToCaller(List.of(nurse, doctorReadOnly, cap), List.of("doctor")))
                    .containsExactly(doctorReadOnly, cap);
            assertThat(OscarRoleObjectPrivilege.anyRowAppliesToCaller(List.of(nurse), List.of("doctor"))).isFalse();

            assertThat(OscarRoleObjectPrivilege.isOnlyEveryoneReadOnlyCap(null)).isFalse();
            assertThat(OscarRoleObjectPrivilege.isOnlyEveryoneReadOnlyCap(List.of())).isFalse();
            assertThat(OscarRoleObjectPrivilege.isOnlyEveryoneReadOnlyCap(List.of(cap))).isTrue();
            // A role's own read-only row is not an everyone cap, and an _all lockout caps nothing.
            assertThat(OscarRoleObjectPrivilege.isOnlyEveryoneReadOnlyCap(List.of(cap, doctorReadOnly))).isFalse();
            assertThat(OscarRoleObjectPrivilege.isOnlyEveryoneReadOnlyCap(List.of(lockout))).isFalse();
        }

        @Test
        @DisplayName("should enforce per-provider NORIGHTS at priority 0 over higher-priority role grant")
        void shouldDenyAccess_whenProviderNoRightsConflictsWithHigherPriorityRoleGrant() {
            List<PrivilegeRow> rows = List.of(
                    new PrivilegeRow("_demographic$42", "doctor", "x", 1),
                    new PrivilegeRow("_demographic$42", "999998", "o", 0));

            assertThat(OscarRoleObjectPrivilege.evaluateRows(
                    rows, "_demographic$42", "999998", List.of("doctor"), true, "r")).isFalse();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(
                    rows, "_demographic$42", "999998", List.of("doctor"), true, "o")).isTrue();
        }

        @Test
        @DisplayName("should deterministically deny at equal positive priority regardless of row order")
        void shouldDenyDeterministically_atEqualPositivePriorityTie() {
            List<PrivilegeRow> grantFirst = List.of(
                    new PrivilegeRow("_tickler", "doctor", "x", 1),
                    new PrivilegeRow("_tickler", "restricted", "o", 1));
            List<PrivilegeRow> denyFirst = List.of(
                    new PrivilegeRow("_tickler", "restricted", "o", 1),
                    new PrivilegeRow("_tickler", "doctor", "x", 1));

            assertThat(OscarRoleObjectPrivilege.evaluateRows(
                    grantFirst, "_tickler", "999998", List.of("doctor", "restricted"), false, "r")).isFalse();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(
                    denyFirst, "_tickler", "999998", List.of("doctor", "restricted"), false, "r")).isFalse();
        }

        @Test
        @DisplayName("should enforce _all NORIGHTS across general and patient objects")
        void shouldEnforceEveryoneNoRights_acrossGeneralAndPatientObjects() {
            List<PrivilegeRow> rows = List.of(
                    new PrivilegeRow("_tickler", "doctor", "x", 0),
                    new PrivilegeRow("_tickler", "_all", "o", 0));

            assertThat(OscarRoleObjectPrivilege.hasEveryoneNoRights(rows)).isTrue();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(
                    rows, "_tickler", "999998", List.of("doctor"), false, "r")).isFalse();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(
                    rows, "_tickler", "999998", List.of("doctor"), false, "o")).isTrue();
        }

        @Test
        @DisplayName("should refuse the section object but keep _admin when the seeded doctor o sits beside admin x at priority 0")
        void shouldRefuseSectionButKeepAdmin_whenDoctorHoldsOAndAdminHoldsXAtZero() {
            List<PrivilegeRow> rows = List.of(
                    new PrivilegeRow("_admin", "admin", "x", 0),
                    new PrivilegeRow("_admin.reporting", "admin", "x", 0),
                    new PrivilegeRow("_admin.reporting", "doctor", "o", 0));

            // The seeded ON/BC rows at equal priority: doctor's "o" wins on the section object for a
            // doctor+admin login (#6955), which still reaches the section through _admin.
            assertThat(OscarRoleObjectPrivilege.evaluateRows(
                    rows, "_admin.reporting", "999998", List.of("doctor", "admin"), false, "w")).isFalse();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(
                    rows, "_admin.reporting", "999998", List.of("doctor", "admin"), false, "o")).isTrue();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(
                    rows, "_admin,_admin.reporting", "999998", List.of("doctor", "admin"), false, "w")).isTrue();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(
                    rows, "_admin.reporting", "999998", List.of("admin"), false, "w")).isTrue();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(
                    rows, "_admin.reporting", "100001", List.of("doctor"), false, "r")).isFalse();
        }

        @Test
        @DisplayName("should preserve legacy Properties-based 5-arg checkPrivilege with priority awareness")
        void shouldHonorPriorityInLegacyFiveArgCheckPrivilege_whenHigherPriorityDenies() {
            Properties props = new Properties();
            props.setProperty("restricted", "o");
            props.setProperty("doctor", "x");
            List<String> roles = List.of("restricted", "doctor");
            List<String> priorities = List.of("1", "0");

            assertThat(OscarRoleObjectPrivilege.checkPrivilege(
                    "doctor,restricted", props, roles, priorities, "r")).isFalse();
            assertThat(OscarRoleObjectPrivilege.checkPrivilege(
                    "doctor,restricted", props, roles, priorities, "o")).isTrue();
        }

        @Test
        @DisplayName("should enforce per-provider priority-0 NORIGHTS in CSV checkPrivilegeForRoleString")
        void shouldDenyCsvCaller_whenNumericProviderHasPriorityZeroNoRights() {
            when(mockPrivilegeDao.findByObjectNames(List.of("_eform.secret"))).thenReturn(List.of(
                    row("doctor", "_eform.secret", "x", 0),
                    row("999998", "_eform.secret", "o", 0)));

            assertThat(OscarRoleObjectPrivilege.checkPrivilegeForRoleString("_eform.secret", "doctor,999998", "r"))
                    .isFalse();
            assertThat(OscarRoleObjectPrivilege.checkPrivilegeForRoleString("_eform.secret", "doctor,-1", "r"))
                    .isTrue();
            assertThat(OscarRoleObjectPrivilege.checkPrivilegeForRoleString("_eform.secret", "doctor,-", "r"))
                    .isTrue();
        }
    }

    @Nested
    @DisplayName("Optional overrides, legacy loaders, and edge-case branches")
    class OptionalOverridesAndEdgeCasesTests {

        @Test
        @DisplayName("should enforce optional overrides with SecurityInfoManager and in standalone fallback mode")
        void shouldEnforceOptionalOverrides_withAndWithoutSecurityInfoManager() {
            SecurityInfoManager sim = mock(SecurityInfoManager.class);
            LoggedInInfo login = mock(LoggedInInfo.class);
            assertThat(OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(null, login, "_flowsheet", "_flowsheet.a", "r", null)).isFalse();
            assertThat(OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(sim, null, "_flowsheet", "_flowsheet.a", "r", null)).isFalse();
            assertThat(OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(sim, login, "", "_flowsheet.a", "r", null)).isFalse();
            assertThat(OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(sim, login, "_flowsheet", "_flowsheet.a", "", null)).isFalse();

            when(sim.hasPrivilege(login, "_flowsheet", "r", null)).thenReturn(true);
            assertThat(OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(sim, login, "_flowsheet", "", "r", null)).isTrue();
            assertThat(OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(sim, login, "_flowsheet", "_flowsheet.none", "r", null)).isTrue();

            when(mockPrivilegeDao.findByObjectNames(List.of("_flowsheet.diab"))).thenReturn(List.of(row("doctor", "_flowsheet.diab", "r", 0)));
            when(sim.hasPrivilege(login, "_flowsheet.diab", "r", null)).thenReturn(true);
            assertThat(OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(sim, login, "_flowsheet", "_flowsheet.diab", "r", null)).isTrue();

            // Standalone fallback (no SecurityInfoManager bean registered)
            when(mockPrivilegeDao.findByObjectNames(List.of("_flowsheet"))).thenReturn(List.of(row("doctor", "_flowsheet", "x", 0)));
            assertThat(OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(login, "", "_flowsheet", "", "r", null)).isFalse();
            assertThat(OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(login, "nurse", "_flowsheet", "", "r", null)).isFalse();
            assertThat(OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(login, "doctor", "_flowsheet", "", "r", null)).isTrue();
            assertThat(OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(login, "doctor", "_flowsheet", "_flowsheet.none", "r", null)).isTrue();
            assertThat(OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(login, "doctor", "_flowsheet", "_flowsheet.diab", "r", null)).isTrue();

            // With SecurityInfoManager registered in SpringUtils
            registerMock(SecurityInfoManager.class, sim);
            assertThat(OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(login, "doctor", "_flowsheet", "_flowsheet.diab", "r", null)).isTrue();
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("should preserve base flowsheet read access under a patient read-only cap")
        void shouldPreserveBaseFlowsheetReadAccess_whenPatientHasReadOnlyCap(boolean useSecurityInfoManager) {
            String base = "_flowsheet";
            String flowsheet = "_flowsheet.diab2";
            String patient = "42";
            String provider = "999998";
            String patientFlowsheet = flowsheet + "$" + patient;
            LoggedInInfo login = mock(LoggedInInfo.class);
            Secuserrole doctor = new Secuserrole();
            doctor.setRoleName("doctor");
            SecurityInfoManager security = new SecurityInfoManagerImpl() {
                @Override
                public List<Secuserrole> getRoles(LoggedInInfo info) {
                    return List.of(doctor);
                }
            };
            injectDependency(security, "secRoleDao", mock(SecRoleDao.class));
            Predicate<String> canAccess = useSecurityInfoManager
                    ? right -> OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                            security, login, base, flowsheet, right, patient)
                    : right -> OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                            login, "doctor," + provider, base, flowsheet, right, patient);
            when(login.getLoggedInProviderNo()).thenReturn(provider);
            when(mockPrivilegeDao.findByObjectNames(List.of(base)))
                    .thenReturn(List.of(row("doctor", base, "x", 0)));
            assertThat(canAccess.test("r")).isTrue();
            assertThat(canAccess.test("w")).isTrue();

            SecObjPrivilege cap = row("_all", patientFlowsheet, "|or|", 0);
            when(mockPrivilegeDao.findByObjectNames(List.of(patientFlowsheet))).thenReturn(List.of(cap));
            assertThat(canAccess.test("r")).isTrue();
            assertThat(canAccess.test("w")).isFalse();
            assertThat(canAccess.test("u")).isFalse();
            assertThat(canAccess.test("d")).isFalse();

            when(mockPrivilegeDao.findByObjectNames(List.of(flowsheet)))
                    .thenReturn(List.of(row(provider, flowsheet, "o", 0)));
            assertThat(canAccess.test("r")).isFalse();

            when(mockPrivilegeDao.findByObjectNames(List.of(flowsheet))).thenReturn(List.of());
            when(mockPrivilegeDao.findByObjectNames(List.of(patientFlowsheet)))
                    .thenReturn(List.of(cap, row(provider, patientFlowsheet, "o", 0)));
            assertThat(canAccess.test("r")).isFalse();

            when(mockPrivilegeDao.findByObjectNames(List.of(patientFlowsheet))).thenReturn(List.of(cap));
            when(mockPrivilegeDao.findByObjectNames(List.of(base))).thenReturn(List.of());
            assertThat(canAccess.test("r")).isFalse();
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("should keep the base decision when patient override rows name only other roles")
        void shouldKeepBaseDecision_whenPatientOverrideRowsNameOnlyOtherRoles(boolean useSecurityInfoManager) {
            String base = "_flowsheet";
            String flowsheet = "_flowsheet.diab2";
            String patientFlowsheet = flowsheet + "$42";
            String provider = "999998";
            LoggedInInfo login = mock(LoggedInInfo.class);
            when(login.getLoggedInProviderNo()).thenReturn(provider);
            Secuserrole doctor = new Secuserrole();
            doctor.setRoleName("doctor");
            SecurityInfoManager security = new SecurityInfoManagerImpl() {
                @Override
                public List<Secuserrole> getRoles(LoggedInInfo info) {
                    return List.of(doctor);
                }
            };
            injectDependency(security, "secRoleDao", mock(SecRoleDao.class));
            Predicate<String> doctorCanRead = right -> useSecurityInfoManager
                    ? OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(security, login, base, flowsheet, right, "42")
                    : OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(login, "doctor," + provider, base, flowsheet, right, "42");
            when(mockPrivilegeDao.findByObjectNames(List.of(base))).thenReturn(List.of(row("doctor", base, "x", 0)));
            when(mockPrivilegeDao.findByObjectNames(List.of(flowsheet))).thenReturn(List.of());

            // A nurse-only lock on this patient's flowsheet leaves it unconfigured for the doctor.
            when(mockPrivilegeDao.findByObjectNames(List.of(patientFlowsheet)))
                    .thenReturn(List.of(row("nurse", patientFlowsheet, "o", 0)));
            assertThat(doctorCanRead.test("r")).isTrue();
            assertThat(doctorCanRead.test("w")).isTrue();

            // Beside a merged-chart _all read-only cap, the nurse row still does not decide for the
            // doctor: the cap alone applies, keeping the inherited read and refusing write.
            when(mockPrivilegeDao.findByObjectNames(List.of(patientFlowsheet)))
                    .thenReturn(List.of(row("nurse", patientFlowsheet, "o", 0), row("_all", patientFlowsheet, "|or|", 0)));
            assertThat(doctorCanRead.test("r")).isTrue();
            assertThat(doctorCanRead.test("w")).isFalse();

            // A padded, mixed-case row naming the doctor's own role applies to the doctor.
            when(mockPrivilegeDao.findByObjectNames(List.of(patientFlowsheet)))
                    .thenReturn(List.of(row("nurse", patientFlowsheet, "o", 0), row(" Doctor ", patientFlowsheet, "o", 0)));
            assertThat(doctorCanRead.test("r")).isFalse();

            // So does a row naming the doctor's provider number.
            when(mockPrivilegeDao.findByObjectNames(List.of(patientFlowsheet)))
                    .thenReturn(List.of(row(provider, patientFlowsheet, "o", 0)));
            assertThat(doctorCanRead.test("r")).isFalse();
        }

        @Test
        @DisplayName("should resolve caller tokens and match rows that apply to the caller")
        void shouldMatchRowsAppliedToCaller_forProviderRoleAndEveryone() {
            SecurityInfoManager sim = mock(SecurityInfoManager.class);
            LoggedInInfo info = mock(LoggedInInfo.class);
            when(info.getLoggedInProviderNo()).thenReturn(" 999998 ");
            Secuserrole doctor = new Secuserrole();
            doctor.setRoleName(" Doctor ");
            Secuserrole blank = new Secuserrole();
            blank.setRoleName("  ");
            when(sim.getRoles(info)).thenReturn(List.of(doctor, blank));

            assertThat(OscarRoleObjectPrivilege.resolveCallerTokens(sim, null)).isEmpty();
            assertThat(OscarRoleObjectPrivilege.resolveCallerTokens(sim, info)).containsExactly("999998", "doctor");
            when(info.getLoggedInProviderNo()).thenReturn(null);
            assertThat(OscarRoleObjectPrivilege.resolveCallerTokens(sim, info)).containsExactly("doctor");

            Set<String> caller = Set.of("999998", "doctor");
            assertThat(OscarRoleObjectPrivilege.anyRowAppliesToCaller(null, caller)).isFalse();
            assertThat(OscarRoleObjectPrivilege.anyRowAppliesToCaller(List.of(), caller)).isFalse();
            assertThat(OscarRoleObjectPrivilege.anyRowAppliesToCaller(
                    List.of(new PrivilegeRow("_x$1", "nurse", "o", 0)), caller)).isFalse();
            assertThat(OscarRoleObjectPrivilege.anyRowAppliesToCaller(
                    List.of(new PrivilegeRow("_x$1", "nurse", "o", 0)), null)).isFalse();
            assertThat(OscarRoleObjectPrivilege.anyRowAppliesToCaller(
                    List.of(new PrivilegeRow("_x$1", "nurse", "o", 0), new PrivilegeRow("_x$1", "DOCTOR", "o", 0)), caller)).isTrue();
            assertThat(OscarRoleObjectPrivilege.anyRowAppliesToCaller(
                    List.of(new PrivilegeRow("_x$1", "999998", "r", 0)), caller)).isTrue();
            assertThat(OscarRoleObjectPrivilege.anyRowAppliesToCaller(
                    List.of(new PrivilegeRow("_x$1", "_all", "|or|", 0)), Set.of())).isTrue();
        }

        @Test
        @DisplayName("should support getPrivilegePropAsArrayList, empty getPrivilegeProps, and legacy extractRows")
        void shouldSupportLegacyLoadersAndExtractRows_forEmptyAndLegacyVectors() {
            assertThat(OscarRoleObjectPrivilege.getPrivilegeProps(List.of())).isEmpty();
            assertThat(OscarRoleObjectPrivilege.getPrivilegeRows(" ")).isEmpty();
            assertThat(OscarRoleObjectPrivilege.extractRows(null, "_x")).isEmpty();
            assertThat(OscarRoleObjectPrivilege.extractRows(List.of(new Properties()), "_x")).isEmpty();

            when(mockPrivilegeDao.findByObjectNames(List.of("_lab")))
                    .thenReturn(List.of(row("doctor", "_lab", "r", 1), row("doctor", "_lab", "w", 0)));
            var list = OscarRoleObjectPrivilege.getPrivilegePropAsArrayList("_lab");
            assertThat(list).hasSize(4);

            // Legacy 3-element vector with invalid priority string, missing property key, and blank role
            Properties legacyProps = new Properties();
            legacyProps.setProperty(" Doctor ", "|or|");
            List<Object> legacyVec = List.of(legacyProps, List.of("doctor", "missing", " "), List.of("badInt", "0", ""));
            List<PrivilegeRow> extracted = OscarRoleObjectPrivilege.extractRows(legacyVec, "_eChart$9");
            assertThat(extracted).hasSize(1);
            assertThat(extracted.get(0).priority()).isZero();
        }

        @Test
        @DisplayName("should enforce elevated priority provider grants, only-token stops, and multi-object pseudo roles")
        @SuppressWarnings("deprecation")
        void shouldEnforceElevatedProviderGrantsOnlyTokenStopsAndPseudoRoles_whenEvaluatingRows() {
            // Elevated priority provider grant & STOP_DENY with |or|
            List<PrivilegeRow> providerOr = List.of(
                    new PrivilegeRow("_obj", "999998", "|or|", 2),
                    new PrivilegeRow("_obj", "doctor", "x", 2));
            assertThat(OscarRoleObjectPrivilege.evaluateRows(providerOr, "_obj", "999998", List.of("doctor"), false, "r")).isTrue();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(providerOr, "_obj", "999998", List.of("doctor"), false, "w")).isFalse();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(providerOr, "_obj", "999998", List.of("doctor"), false, "o")).isFalse();

            // Priority-0 provider |or| STOP_DENY overrides doctor:x for write
            List<PrivilegeRow> prio0ProviderOr = List.of(
                    new PrivilegeRow("_obj", "999998", "|or|", 0),
                    new PrivilegeRow("_obj", "doctor", "x", 0));
            assertThat(OscarRoleObjectPrivilege.evaluateRows(prio0ProviderOr, "_obj", "999998", List.of("doctor"), false, "r")).isTrue();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(prio0ProviderOr, "_obj", "999998", List.of("doctor"), false, "w")).isFalse();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(prio0ProviderOr, "_obj", "999998", List.of("doctor"), false, "o")).isFalse();

            // _all read-only caps write while allowing read
            List<PrivilegeRow> allOr = List.of(
                    new PrivilegeRow("_eChart$9", "_all", "|or|", 0),
                    new PrivilegeRow("_eChart$9", "doctor", "x", 0));
            assertThat(OscarRoleObjectPrivilege.isReadOnlyForEveryone(allOr)).isTrue();
            assertThat(OscarRoleObjectPrivilege.isReadOnlyForEveryone(List.of())).isFalse();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(allOr, "_eChart$9", "999998", List.of("doctor"), true, "w")).isFalse();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(allOr, "_eChart$9", "999998", List.of("doctor"), true, "r")).isTrue();

            // Multi-object pseudo-role evaluation and deprecated 3-arg/4-arg checkPrivilege
            List<PrivilegeRow> multiPseudo = List.of(
                    new PrivilegeRow("_a", "_all", "o", 1),
                    new PrivilegeRow("_b", "_all", "|or|", 0));
            assertThat(OscarRoleObjectPrivilege.evaluatePseudoRole(multiPseudo, "_a,_b", "_all", "or")).isTrue();
            assertThat(OscarRoleObjectPrivilege.evaluatePseudoRole(multiPseudo, "_a,_b", "_all", "o")).isTrue();
            assertThat(OscarRoleObjectPrivilege.evaluatePseudoRole(List.of(), "_a", "_all", "r")).isFalse();

            Properties p = new Properties();
            p.setProperty("doctor", "r");
            assertThat(OscarRoleObjectPrivilege.checkPrivilege("doctor", p, List.of("doctor"))).isTrue();
            assertThat(OscarRoleObjectPrivilege.checkPrivilege("doctor", p, List.of("doctor"), "w")).isFalse();
            assertThat(OscarRoleObjectPrivilege.checkPrivilege("", p, List.of("doctor"), null, "r")).isFalse();
            assertThat(OscarRoleObjectPrivilege.checkPrivilege("doctor", null, List.of("doctor"), null, "r")).isFalse();
            assertThat(OscarRoleObjectPrivilege.checkPrivilege("doctor", p, null, null, "r")).isFalse();
            assertThat(OscarRoleObjectPrivilege.checkPrivilege("doctor", p, List.of(), null, "r")).isFalse();
            assertThat(OscarRoleObjectPrivilege.checkPrivilege("doctor", p, List.of("doctor"), null, "")).isFalse();
            assertThat(OscarRoleObjectPrivilege.checkPrivilege("doctor", p, List.of("unmatched"), null, "r")).isFalse();
            Properties allP = new Properties();
            allP.setProperty("_all", "|or|");
            assertThat(OscarRoleObjectPrivilege.checkPrivilege("_all", allP, List.of("_all"), null, "or")).isTrue();
            assertThat(OscarRoleObjectPrivilege.checkPrivilege("doctor", (List<Object>) null, "r")).isFalse();
            assertThat(OscarRoleObjectPrivilege.checkPrivilege("doctor", List.of(new Properties()), "r")).isFalse();
            assertThat(OscarRoleObjectPrivilege.checkPrivilege("", List.of(p, List.of("doctor")), "r")).isFalse();
            assertThat(OscarRoleObjectPrivilege.checkPrivilege("doctor", List.of(p, List.of("doctor")), "")).isFalse();
            assertThat(OscarRoleObjectPrivilege.checkPrivilegeForRoleString("", "doctor", "r")).isFalse();
            assertThat(OscarRoleObjectPrivilege.checkPrivilegeForRoleString("_obj", "", "r")).isFalse();
            assertThat(OscarRoleObjectPrivilege.checkPrivilegeForRoleString("_obj", "doctor", "")).isFalse();
            assertThat(OscarRoleObjectPrivilege.checkPrivilegeForRoleString("_obj", " , ", "r")).isFalse();
            assertThat(OscarRoleObjectPrivilege.hasExactActiveRole(null, null, "admin")).isFalse();
            SecurityInfoManager emptySim = mock(SecurityInfoManager.class);
            LoggedInInfo info = mock(LoggedInInfo.class);
            assertThat(OscarRoleObjectPrivilege.hasExactActiveRole(emptySim, null, "admin")).isFalse();
            assertThat(OscarRoleObjectPrivilege.hasExactActiveRole(emptySim, info)).isFalse();
            assertThat(OscarRoleObjectPrivilege.hasExactActiveRole(emptySim, info, (String[]) null)).isFalse();
            when(emptySim.getRoles(info)).thenReturn(null);
            assertThat(OscarRoleObjectPrivilege.hasExactActiveRole(emptySim, info, "admin")).isFalse();
            when(emptySim.getRoles(info)).thenReturn(List.of());
            assertThat(OscarRoleObjectPrivilege.hasExactActiveRole(emptySim, info, "admin")).isFalse();
            Secuserrole blankRole = new Secuserrole();
            blankRole.setRoleName("   ");
            Secuserrole docRole = new Secuserrole();
            docRole.setRoleName("doctor");
            java.util.List<Secuserrole> mixedRoles = new java.util.ArrayList<>();
            mixedRoles.add(null);
            mixedRoles.add(blankRole);
            mixedRoles.add(docRole);
            when(emptySim.getRoles(info)).thenReturn(mixedRoles);
            assertThat(OscarRoleObjectPrivilege.hasExactActiveRole(emptySim, info, "", "doctor")).isTrue();
        }

        @Test
        @DisplayName("should cover multi-object misses, only-token tie-breaking, single-role general NORIGHTS, and blank DAO rows")
        void shouldCoverRemainingEdgeCases_forMultiObjectOnlyTokensAndBlankRows() {
            // Blank/null role in DAO row hits recordLegacyProperty empty-key guard and toPrivilegeRow null guards.
            SecObjPrivilege blankRoleRow = row("   ", "_edge", "r", 0);
            SecObjPrivilege nullIdRow = new SecObjPrivilege();
            SecObjPrivilege lowerGrant = row("doctor", "_edge", "r", 0);
            SecObjPrivilege tieDeny = row("doctor", "_edge", "o", 0);
            SecObjPrivilege higherGrant = row("doctor", "_edge", "w", 2);
            when(mockPrivilegeDao.findByObjectNames(List.of("_edge")))
                    .thenReturn(List.of(blankRoleRow, nullIdRow, lowerGrant, tieDeny, higherGrant));
            Vector<Object> edgeVec = OscarRoleObjectPrivilege.getPrivilegeProp("_edge");
            assertThat(edgeVec).hasSize(4);

            // Empty object expression in getPrivilegeProp and null DAO return in getPrivilegeRows.
            assertThat(OscarRoleObjectPrivilege.getPrivilegeProp(" , ").get(3)).asList().isEmpty();
            when(mockPrivilegeDao.findByObjectNames(List.of("_nullList"))).thenReturn(null);
            assertThat(OscarRoleObjectPrivilege.getPrivilegeRows("_nullList")).isEmpty();

            // Legacy extractRows with empty roleInObj and non-PrivilegeRow entries in index 3.
            assertThat(OscarRoleObjectPrivilege.extractRows(List.of(new Properties(), List.of()), "_x")).isEmpty();
            assertThat(OscarRoleObjectPrivilege.extractRows(List.of(new Properties(), List.of(), List.of(), List.of("notARow")), "_x")).isEmpty();
            Properties dupProps = new Properties();
            dupProps.setProperty("Doctor", "r");
            dupProps.setProperty(" doctor ", "o");
            dupProps.setProperty("   ", "x");
            assertThat(OscarRoleObjectPrivilege.extractRows(List.of(dupProps, List.of("Doctor"), List.of()), null)).hasSize(1);

            // Single-role general NORIGHTS ("o" only -> no grant tokens) hits anyGrantToken == false and hasGrantToken == false.
            List<PrivilegeRow> onlyNoRights = List.of(new PrivilegeRow("_admin.only", "doctor", "o", 0));
            assertThat(OscarRoleObjectPrivilege.evaluateRows(onlyNoRights, "_admin.only", "999998", List.of("doctor"), false, "o")).isTrue();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(onlyNoRights, "_admin.only", "999998", List.of("doctor"), false, "r")).isFalse();

            // Multi-object evaluateRows returning false when neither object matches, plus patient object$N inside multi-object.
            List<PrivilegeRow> multiDenied = List.of(
                    new PrivilegeRow("_a$5", "doctor", "o", 0),
                    new PrivilegeRow("_b", "nurse", "r", 0));
            assertThat(OscarRoleObjectPrivilege.evaluateRows(multiDenied, "_a$5,_b", "999998", List.of("doctor"), false, "r")).isFalse();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(List.of(), "_a", "999998", List.of("doctor"), false, "r")).isFalse();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(multiDenied, "_a$5", "999998", null, false, "")).isFalse();

            // Provider has "r" row, roleRows is empty, requesting "w" -> hits evaluateRowsForRight(empty) returning NO_MATCH.
            List<PrivilegeRow> providerReadOnly = List.of(new PrivilegeRow("_obj", "999998", "r", 0));
            assertThat(OscarRoleObjectPrivilege.evaluateRows(providerReadOnly, "_obj", "999998", List.of(), false, "w")).isFalse();
            List<PrivilegeRow> elevatedProviderRead = List.of(new PrivilegeRow("_obj", "999998", "r", 2));
            assertThat(OscarRoleObjectPrivilege.evaluateRows(elevatedProviderRead, "_obj", "999998", List.of(), false, "w")).isFalse();

            // Sorting two role rows where one carries an only-token (|or|) and the other carries plain w hits hasOnlyToken true+false.
            List<PrivilegeRow> onlyVsWrite = List.of(
                    new PrivilegeRow("_obj", "doctor", "w", 0),
                    new PrivilegeRow("_obj", "capped", "|or|", 0));
            assertThat(OscarRoleObjectPrivilege.evaluateRows(onlyVsWrite, "_obj", "999998", List.of("doctor", "capped"), false, "w")).isFalse();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(onlyVsWrite, "_obj", "999998", List.of("doctor", "capped"), false, "r")).isTrue();

            // Multi-object evaluatePseudoRole returning false when no object matches, and single-object when no row matches pseudo-role.
            List<PrivilegeRow> pseudoMiss = List.of(
                    new PrivilegeRow("_a", "doctor", "r", 0),
                    new PrivilegeRow("_b", "_all", "o", 0));
            assertThat(OscarRoleObjectPrivilege.evaluatePseudoRole(pseudoMiss, "_a,_b", "_principal", "ow")).isFalse();
            assertThat(OscarRoleObjectPrivilege.evaluatePseudoRole(pseudoMiss, "_a,_b", "_all", "w")).isFalse();
            assertThat(OscarRoleObjectPrivilege.evaluatePseudoRole(null, "_a", "_all", "r")).isFalse();
            assertThat(OscarRoleObjectPrivilege.evaluatePseudoRole(pseudoMiss, "_a", "_all", "")).isFalse();

            // checkPrivilegeForRoleString with synthetic pseudo-role "_all" hits evaluateRoleCsv -> isSyntheticPseudoRole.
            when(mockPrivilegeDao.findByObjectNames(List.of("_eChart$77")))
                    .thenReturn(List.of(row("_all", "_eChart$77", "|or|", 0)));
            assertThat(OscarRoleObjectPrivilege.checkPrivilegeForRoleString("_eChart$77", "_all", "or")).isTrue();

            // hasEveryoneNoRights / isReadOnlyForEveryone null & _all:o edge cases.
            assertThat(OscarRoleObjectPrivilege.hasEveryoneNoRights(null)).isFalse();
            assertThat(OscarRoleObjectPrivilege.hasEveryoneNoRights(List.of())).isFalse();
            assertThat(OscarRoleObjectPrivilege.isReadOnlyForEveryone(null)).isFalse();
            assertThat(OscarRoleObjectPrivilege.isReadOnlyForEveryone(List.of(new PrivilegeRow("_x", "_all", "o", 0)))).isFalse();
            assertThat(OscarRoleObjectPrivilege.isReadOnlyForEveryone(List.of(new PrivilegeRow("_x", "doctor", "|or|", 0)))).isFalse();

            // Explicit o<right> mismatch where stored privilege is "or" and requested right is "ow".
            assertThat(OscarRoleObjectPrivilege.checkRights("or", "ow")).containsExactly(false, true);
        }

        @Test
        @DisplayName("should enforce provider write limits, reject mixed bare-o rows, ignore blank provider rows, and evaluate competing only-tokens independently of role spelling")
        void shouldEnforceProviderLimitsMixedOBlankRowsAndOrderIndependentOnlyTokens_whenEvaluatingRows() {
            // Provider-specific "r" caps write/delete even when active role holds "x" (priority 0 & elevated priority 1).
            List<PrivilegeRow> prio0Limit = List.of(
                    new PrivilegeRow("_tickler", "doctor", "x", 0),
                    new PrivilegeRow("_tickler", "999998", "r", 0));
            assertThat(OscarRoleObjectPrivilege.evaluateRows(prio0Limit, "_tickler", "999998", List.of("doctor"), false, "r")).isTrue();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(prio0Limit, "_tickler", "999998", List.of("doctor"), false, "w")).isFalse();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(prio0Limit, "_tickler", "999998", List.of("doctor"), false, "d")).isFalse();

            List<PrivilegeRow> prio1Limit = List.of(
                    new PrivilegeRow("_tickler", "doctor", "x", 1),
                    new PrivilegeRow("_tickler", "999998", "r", 1));
            assertThat(OscarRoleObjectPrivilege.evaluateRows(prio1Limit, "_tickler", "999998", List.of("doctor"), false, "r")).isTrue();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(prio1Limit, "_tickler", "999998", List.of("doctor"), false, "w")).isFalse();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(prio1Limit, "_tickler", "999998", List.of("doctor"), false, "d")).isFalse();

            // Single row mixing bare "o" with a grant token ("|r||o|", "|x||o|") never grants access.
            List<PrivilegeRow> mixedSingleRow = List.of(new PrivilegeRow("_admin.reporting", "doctor", "|r||o|", 0));
            assertThat(OscarRoleObjectPrivilege.evaluateRows(mixedSingleRow, "_admin.reporting", "999998", List.of("doctor"), false, "r")).isFalse();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(mixedSingleRow, "_admin.reporting", "999998", List.of("doctor"), false, "o")).isTrue();
            // A bare "o" on one held role refuses the object at equal priority even when another
            // held role's row grants it (#6955), whichever row comes first.
            List<PrivilegeRow> distinctRows = List.of(
                    new PrivilegeRow("_admin.reporting", "doctor", "|r||o|", 0),
                    new PrivilegeRow("_admin.reporting", "admin", "x", 0));
            assertThat(OscarRoleObjectPrivilege.evaluateRows(distinctRows, "_admin.reporting", "999998", List.of("doctor", "admin"), false, "w")).isFalse();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(distinctRows.reversed(), "_admin.reporting", "999998", List.of("admin", "doctor"), false, "w")).isFalse();

            // Competing only-tokens across roles: STOP_DENY deterministically wins regardless of alphabetical role spelling.
            List<PrivilegeRow> alphaOwBetaOr = List.of(
                    new PrivilegeRow("_obj", "alpha", "|ow|", 0),
                    new PrivilegeRow("_obj", "beta", "|or|", 0));
            List<PrivilegeRow> alphaOrBetaOw = List.of(
                    new PrivilegeRow("_obj", "alpha", "|or|", 0),
                    new PrivilegeRow("_obj", "beta", "|ow|", 0));
            assertThat(OscarRoleObjectPrivilege.evaluateRows(alphaOwBetaOr, "_obj", "999998", List.of("alpha", "beta"), false, "w")).isFalse();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(alphaOrBetaOw, "_obj", "999998", List.of("alpha", "beta"), false, "w")).isFalse();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(alphaOwBetaOr, "_obj", "999998", List.of("alpha", "beta"), false, "r")).isTrue();
            assertThat(OscarRoleObjectPrivilege.evaluateRows(alphaOrBetaOw, "_obj", "999998", List.of("alpha", "beta"), false, "r")).isTrue();

            for (String emptyPrivilege : List.of("|", new SecObjPrivilege().getPrivilege())) {
                List<PrivilegeRow> blankProviderOnPatient = List.of(
                        new PrivilegeRow("_demographic$42", "doctor", "o", 0),
                        new PrivilegeRow("_demographic$42", "999998", emptyPrivilege, 0));
                assertThat(OscarRoleObjectPrivilege.evaluateRows(blankProviderOnPatient, "_demographic$42", "999998", List.of("doctor"), true, "o")).isTrue();
                assertThat(OscarRoleObjectPrivilege.evaluateRows(blankProviderOnPatient, "_demographic$42", "999998", List.of("doctor"), true, "r")).isFalse();
            }

            // A blank provider row also denies what a role grants beside it, as earlier releases did:
            // clearing every box on a provider's row is how the privilege screen revokes a provider.
            for (String emptyPrivilege : List.of("", "|", "|0|", new SecObjPrivilege().getPrivilege())) {
                List<PrivilegeRow> revoked = List.of(
                        new PrivilegeRow("_rx", "doctor", "x", 0),
                        new PrivilegeRow("_rx", "999998", emptyPrivilege, 0));
                for (String right : List.of("r", "u", "w", "d", "x")) {
                    assertThat(OscarRoleObjectPrivilege.evaluateRows(revoked, "_rx", "999998", List.of("doctor"), false, right))
                            .as("blank provider row %s beside doctor x, right %s", emptyPrivilege, right).isFalse();
                    assertThat(OscarRoleObjectPrivilege.evaluateRows(revoked.reversed(), "_rx", "999998", List.of("doctor"), false, right))
                            .as("row order, right %s", right).isFalse();
                }
                // Nothing is locked out either: an "o" check reports only an explicit "o".
                assertThat(OscarRoleObjectPrivilege.evaluateRows(revoked, "_rx", "999998", List.of("doctor"), false, "o")).isFalse();
                // Another provider is unaffected by this provider's row.
                assertThat(OscarRoleObjectPrivilege.evaluateRows(revoked, "_rx", "100001", List.of("doctor"), false, "w")).isTrue();
            }
            // Priority still picks the tier: a role row above the blank provider row decides, one
            // below it does not.
            List<PrivilegeRow> roleAbove = List.of(
                    new PrivilegeRow("_rx", "doctor", "x", 2),
                    new PrivilegeRow("_rx", "999998", "", 1));
            assertThat(OscarRoleObjectPrivilege.evaluateRows(roleAbove, "_rx", "999998", List.of("doctor"), false, "w")).isTrue();
            List<PrivilegeRow> providerAbove = List.of(
                    new PrivilegeRow("_rx", "doctor", "x", 1),
                    new PrivilegeRow("_rx", "999998", "", 2));
            assertThat(OscarRoleObjectPrivilege.evaluateRows(providerAbove, "_rx", "999998", List.of("doctor"), false, "r")).isFalse();

            // Alphanumeric provider_no ("HAR100", "dr001") enforces per-provider "o" override and explicit provider grant.
            when(mockPrivilegeDao.findByObjectNames(List.of("_eform.secret"))).thenReturn(List.of(
                    row("doctor", "_eform.secret", "x", 0),
                    row("HAR100", "_eform.secret", "o", 0)));
            Vector<Object> alphaVec = OscarRoleObjectPrivilege.getPrivilegeProp("_eform.secret");
            assertThat(OscarRoleObjectPrivilege.checkPrivilege("HAR100", List.of("doctor"), alphaVec, "r")).isFalse();
            assertThat(OscarRoleObjectPrivilege.checkPrivilege("dr001", List.of("doctor"), alphaVec, "r")).isTrue();
            assertThat(OscarRoleObjectPrivilege.checkPrivilege("HAR100", List.of("doctor"), null, "r")).isFalse();
            assertThat(OscarRoleObjectPrivilege.checkPrivilege("HAR100", List.of("doctor"), List.of(new Properties(), List.of()), "r")).isFalse();
        }

        @Test
        @DisplayName("should check patient-scoped overrides, fail closed in Spring contexts, and avoid non-ASCII Unicode folding")
        void shouldCheckPatientOverridesFailClosedInSpringAndAvoidUnicodeFolding_whenEvaluatingHelpers() {
            // Non-ASCII case-folding confusables (Kelvin U+212A, Turkish dotted I U+0130) must NOT fold to ASCII.
            assertThat(OscarRoleObjectPrivilege.asciiLowerCase(null)).isEmpty();
            assertThat(OscarRoleObjectPrivilege.asciiLowerCase("ABC_xyz")).isEqualTo("abc_xyz");
            assertThat(OscarRoleObjectPrivilege.asciiLowerCase("\u212A")).isEqualTo("\u212A");
            assertThat(OscarRoleObjectPrivilege.asciiLowerCase("\u0130")).isEqualTo("\u0130");

            // Patient-scoped override (_flowsheet.diab2$42) must be consulted even when general _flowsheet.diab2 has no rows.
            SecurityInfoManager sim = mock(SecurityInfoManager.class);
            LoggedInInfo info = mock(LoggedInInfo.class);
            when(sim.hasPrivilege(info, "_flowsheet", "w", "42")).thenReturn(true);
            when(sim.hasPrivilege(info, "_flowsheet.diab2", "w", "42")).thenReturn(false);
            when(mockPrivilegeDao.findByObjectNames(List.of("_flowsheet.diab2"))).thenReturn(List.of());
            when(mockPrivilegeDao.findByObjectNames(List.of("_flowsheet.diab2$42")))
                    .thenReturn(List.of(row("_all", "_flowsheet.diab2$42", "|or|", 0)));

            assertThat(OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                    sim, info, "_flowsheet", "_flowsheet.diab2", "w", "42")).isFalse();
            assertThat(OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                    sim, info, "_flowsheet", "_flowsheet.diab2", "w", "0042")).isFalse();

            // Standalone fallback (no ApplicationContext and no SecurityInfoManager bean) checks patient locks & rejects aliases.
            when(mockPrivilegeDao.findByObjectNames(List.of("_flowsheet"))).thenReturn(List.of(row("doctor", "_flowsheet", "x", 0)));
            when(mockPrivilegeDao.findByObjectNames(List.of("_flowsheet$42"))).thenReturn(List.of());
            when(mockPrivilegeDao.findByObjectNames(List.of("_flowsheet$43"))).thenReturn(List.of(row("_all", "_flowsheet$43", "o", 0)));
            when(mockPrivilegeDao.findByObjectNames(List.of("_flowsheet$44"))).thenReturn(List.of(row("_all", "_flowsheet$44", "|or|", 0)));
            when(mockPrivilegeDao.findByObjectNames(List.of("_flowsheet$45"))).thenReturn(List.of(row("doctor", "_flowsheet$45", "o", 0)));
            assertThat(OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                    null, "doctor,999998", "_flowsheet", "_flowsheet.diab2", "w", "42")).isFalse();
            assertThat(OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                    null, "doctor,999998", "_flowsheet", null, "r", "43")).isFalse();
            assertThat(OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                    null, "doctor,999998", "_flowsheet", null, "w", "44")).isFalse();
            assertThat(OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                    null, "doctor,999998", "_flowsheet", null, "r", "44")).isTrue();
            assertThat(OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                    null, "doctor,999998", "_flowsheet", null, "r", "45")).isFalse();
            assertThat(OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                    null, "doctor,999998", "_flowsheet", null, "r", "0042")).isFalse();

            // Blank provider row + empty active roles hits evaluateRowsForRight(empty).
            assertThat(OscarRoleObjectPrivilege.evaluateRows(
                    List.of(new PrivilegeRow("_obj", "999998", "|", 0)), "_obj", "999998", List.of(), false, "r")).isFalse();

            // resolveActiveRoleNames covers null/empty/valid roles.
            assertThat(OscarRoleObjectPrivilege.resolveActiveRoleNames(null, info)).isEmpty();
            assertThat(OscarRoleObjectPrivilege.resolveActiveRoleNames(sim, null)).isEmpty();
            when(sim.getRoles(info)).thenReturn(null).thenReturn(List.of());
            assertThat(OscarRoleObjectPrivilege.resolveActiveRoleNames(sim, info)).isEmpty();
            assertThat(OscarRoleObjectPrivilege.resolveActiveRoleNames(sim, info)).isEmpty();
            Secuserrole validRole = new Secuserrole();
            validRole.setRoleName("doctor");
            Secuserrole nullName = new Secuserrole();
            java.util.List<Secuserrole> roleList = new java.util.ArrayList<>();
            roleList.add(null);
            roleList.add(nullName);
            roleList.add(validRole);
            when(sim.getRoles(info)).thenReturn(roleList);
            assertThat(OscarRoleObjectPrivilege.resolveActiveRoleNames(sim, info)).containsExactly("doctor");

            // Plain BeanFactory declaring securityInfoManager also requires live role resolution.
            org.springframework.beans.factory.BeanFactory plainFactory = mock(org.springframework.beans.factory.BeanFactory.class);
            when(plainFactory.containsBean("securityInfoManager")).thenReturn(true);
            springUtilsMock.when(io.github.carlos_emr.carlos.utility.SpringUtils::getBeanFactory).thenReturn(plainFactory);
            assertThat(OscarRoleObjectPrivilege.isLiveRoleResolutionRequired(null)).isTrue();

            // When SpringUtils holds an ApplicationContext and SecurityInfoManager cannot be resolved, fail closed.
            org.springframework.context.ApplicationContext appCtx = mock(org.springframework.context.ApplicationContext.class);
            springUtilsMock.when(io.github.carlos_emr.carlos.utility.SpringUtils::getBeanFactory).thenReturn(appCtx);
            assertThat(OscarRoleObjectPrivilege.isLiveRoleResolutionRequired(null)).isTrue();
            assertThat(OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                    info, "doctor,999998", "_flowsheet", null, "r", null)).isFalse();
        }
    }
}
