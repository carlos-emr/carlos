/**
 * Modifications by CARLOS Contributors, 2026.
 * Copyright (c) 2026 CARLOS EMR Contributors. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was developed for the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.daos.security.SecobjprivilegeDao;
import io.github.carlos_emr.carlos.daos.security.SecuserroleDao;
import io.github.carlos_emr.carlos.model.security.Secobjprivilege;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import jakarta.servlet.http.HttpSession;
import java.util.*;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link SecurityInfoManagerImpl}, the security gatekeeper for CARLOS EMR.
 *
 * <p>This test class comprehensively verifies the role-based access control (RBAC) logic
 * that protects patient health information throughout the application. It covers:</p>
 * <ul>
 *   <li>Role retrieval for logged-in providers</li>
 *   <li>Security object privilege lookups</li>
 *   <li>Hierarchical privilege checking (read, update, write, delete, full access)</li>
 *   <li>Patient-specific privilege overrides and account locking</li>
 *   <li>Null safety and error handling</li>
 *   <li>Interface constant validation</li>
 * </ul>
 *
 * <p>The privilege hierarchy tested here is central to CARLOS EMR security:
 * {@code x} (full) &gt; {@code w} (write) &gt; {@code u} (update) &gt; {@code r} (read),
 * with {@code d} (delete) as an independent privilege and {@code o} (no-rights) as a blocker.</p>
 *
 * @since 2026-02-09
 * @see SecurityInfoManager
 * @see SecurityInfoManagerImpl
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("SecurityInfoManager Unit Tests")
@Tag("unit")
@Tag("fast")
@Tag("manager")
@Tag("security")
public class SecurityInfoManagerUnitTest extends CarlosUnitTestBase {

    @Mock
    private SecuserroleDao mockSecuserroleDao;

    @Mock
    private SecRoleDao roleCatalogue;

    @Mock
    private SecobjprivilegeDao mockSecobjprivilegeDao;

    @Mock
    private SecObjPrivilegeDao mockSecObjPrivilegeDao;

    @Mock
    private LoggedInInfo mockLoggedInInfo;

    @Mock
    private HttpSession mockSession;

    private SecurityInfoManagerImpl securityInfoManager;

    private static final String TEST_PROVIDER_NO = "999998";
    private static final String TEST_OBJECT_NAME = "_tickler";
    private static final Integer TEST_DEMOGRAPHIC_NO = 1001;
    private static final String ROLE_DOCTOR = "doctor";
    private static final String ROLE_ADMIN = "admin";

    /**
     * Initializes the test environment before each test method.
     *
     * <p>Registers SecObjPrivilegeDao with SpringUtils (required by
     * OscarRoleObjectPrivilege static access), creates a fresh
     * {@link SecurityInfoManagerImpl} instance with injected dependencies,
     * and configures default stubs: LoggedInInfo returns a known provider number,
     * the provider has a "doctor" role, and no privilege data is loaded (to
     * prevent NPE in OscarRoleObjectPrivilege.getPrivilegeProp).</p>
     */
    @BeforeEach
    void setUp() {
        // Register SecObjPrivilegeDao for OscarRoleObjectPrivilege static access via SpringUtils
        registerMock(SecObjPrivilegeDao.class, mockSecObjPrivilegeDao);

        // Create manager and inject @Autowired dependencies
        securityInfoManager = new SecurityInfoManagerImpl();
        injectDependency(securityInfoManager, "secUserRoleDao", mockSecuserroleDao);
        injectDependency(securityInfoManager, "secobjprivilegeDao", mockSecobjprivilegeDao);

        injectDependency(securityInfoManager, "secRoleDao", roleCatalogue);

        // Default LoggedInInfo stubs
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn(TEST_PROVIDER_NO);
        when(mockLoggedInInfo.getSession()).thenReturn(mockSession);

        // Default: provider has "doctor" role
        when(mockSecuserroleDao.findActiveByProviderNo(TEST_PROVIDER_NO))
            .thenReturn(Collections.singletonList(createRole(TEST_PROVIDER_NO, ROLE_DOCTOR)));

        // Default: no privilege data (prevents NPE in OscarRoleObjectPrivilege.getPrivilegeProp)
        when(mockSecObjPrivilegeDao.findByObjectNames(any()))
            .thenReturn(Collections.emptyList());
    }

    // =========================================================================
    // Helper methods
    // =========================================================================

    /**
     * Creates a {@link Secuserrole} with the given provider number and role name.
     *
     * @param providerNo String the provider number
     * @param roleName String the role name (e.g., "doctor", "admin")
     * @return Secuserrole a configured role instance
     */
    private Secuserrole createRole(String providerNo, String roleName) {
        Secuserrole role = new Secuserrole();
        role.setProviderNo(providerNo);
        role.setRoleName(roleName);
        return role;
    }

    /**
     * Creates a {@link SecObjPrivilege} used by OscarRoleObjectPrivilege internally.
     *
     * @param roleUserGroup String the role or user group name
     * @param objectName String the security object name
     * @param privilege String the privilege code (e.g., "r", "w", "x")
     * @param priority int the priority level
     * @return SecObjPrivilege a configured privilege instance
     */
    private SecObjPrivilege createPrivilege(String roleUserGroup, String objectName,
                                            String privilege, int priority) {
        SecObjPrivilegePrimaryKey key = new SecObjPrivilegePrimaryKey(roleUserGroup, objectName);
        SecObjPrivilege priv = new SecObjPrivilege();
        priv.setId(key);
        priv.setPrivilege(privilege);
        priv.setPriority(priority);
        return priv;
    }

    private void stubRows(SecObjPrivilege... rows) {
        doAnswer(invocation -> {
            java.util.Collection<String> names = invocation.getArgument(0);
            return java.util.Arrays.stream(rows).filter(row -> names.contains(row.getId().getObjectName())).toList();
        }).when(mockSecObjPrivilegeDao).findByObjectNames(any());
    }

    /**
     * Configures the mock SecObjPrivilegeDao to return a privilege entry when
     * OscarRoleObjectPrivilege.getPrivilegeProp() is called for the given object name.
     *
     * @param objectName String the security object name to match
     * @param roleUserGroup String the role that holds the privilege
     * @param privilege String the privilege code
     */
    private void setUpPrivilegeForObject(String objectName, String roleUserGroup, String privilege) {
        when(mockSecObjPrivilegeDao.findByObjectNames(any())).thenAnswer(invocation -> {
            Collection<String> names = invocation.getArgument(0);
            if (names.contains(objectName)) {
                return Collections.singletonList(
                    createPrivilege(roleUserGroup, objectName, privilege, 0));
            }
            return Collections.emptyList();
        });
    }

    // =========================================================================
    // Interface Constants
    // =========================================================================

    /** Tests that the interface constants defining privilege levels are correct. */
    @Nested
    @DisplayName("Interface Constants")
    @Tag("read")
    class InterfaceConstants {

        @Test
        @DisplayName("should define READ constant as 'r'")
        void shouldDefineReadConstant_whenInterfaceLoaded() {
            assertThat(SecurityInfoManager.READ).isEqualTo("r");
        }

        @Test
        @DisplayName("should define WRITE constant as 'w'")
        void shouldDefineWriteConstant_whenInterfaceLoaded() {
            assertThat(SecurityInfoManager.WRITE).isEqualTo("w");
        }

        @Test
        @DisplayName("should define UPDATE constant as 'u'")
        void shouldDefineUpdateConstant_whenInterfaceLoaded() {
            assertThat(SecurityInfoManager.UPDATE).isEqualTo("u");
        }

        @Test
        @DisplayName("should define DELETE constant as 'd'")
        void shouldDefineDeleteConstant_whenInterfaceLoaded() {
            assertThat(SecurityInfoManager.DELETE).isEqualTo("d");
        }

        @Test
        @DisplayName("should define NORIGHTS constant as 'o'")
        void shouldDefineNoRightsConstant_whenInterfaceLoaded() {
            assertThat(SecurityInfoManager.NORIGHTS).isEqualTo("o");
        }
    }

    // =========================================================================
    // getRoles
    // =========================================================================

    /** Tests for {@link SecurityInfoManagerImpl#getRoles(LoggedInInfo)}. */
    @Nested
    @DisplayName("getRoles")
    @Tag("read")
    class GetRolesTests {

        @Test
        @DisplayName("should return empty list when loggedInInfo is null")
        void shouldReturnEmptyList_whenLoggedInInfoIsNull() {
            List<Secuserrole> roles = securityInfoManager.getRoles(null);

            assertThat(roles).isEmpty();
            verify(mockSecuserroleDao, never()).findActiveByProviderNo(any());
        }

        @Test
        @DisplayName("should return empty list when provider number is null")
        void shouldReturnEmptyList_whenProviderNumberIsNull() {
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn(null);

            List<Secuserrole> roles = securityInfoManager.getRoles(mockLoggedInInfo);

            assertThat(roles).isEmpty();
            verify(mockSecuserroleDao, never()).findActiveByProviderNo(any());
        }

        @Test
        @DisplayName("should return roles from DAO when provider is valid")
        void shouldReturnRolesFromDao_whenProviderIsValid() {
            Secuserrole doctorRole = createRole(TEST_PROVIDER_NO, ROLE_DOCTOR);
            Secuserrole adminRole = createRole(TEST_PROVIDER_NO, ROLE_ADMIN);
            when(mockSecuserroleDao.findActiveByProviderNo(TEST_PROVIDER_NO))
                .thenReturn(Arrays.asList(doctorRole, adminRole));

            List<Secuserrole> roles = securityInfoManager.getRoles(mockLoggedInInfo);

            assertThat(roles).hasSize(2);
            assertThat(roles).containsExactly(doctorRole, adminRole);
            verify(mockSecuserroleDao).findActiveByProviderNo(TEST_PROVIDER_NO);
        }

        @Test
        @DisplayName("should return empty list when provider has no roles")
        void shouldReturnEmptyList_whenProviderHasNoRoles() {
            when(mockSecuserroleDao.findActiveByProviderNo(TEST_PROVIDER_NO))
                .thenReturn(Collections.emptyList());

            List<Secuserrole> roles = securityInfoManager.getRoles(mockLoggedInInfo);

            assertThat(roles).isEmpty();
        }

        @Test
        @DisplayName("should resolve roles through the active-only lookup so inactive roles never grant access")
        void shouldResolveRolesThroughActiveOnlyLookup_soInactiveRolesNeverGrantAccess() {
            securityInfoManager.getRoles(mockLoggedInInfo);

            // Authorization must read only active assignments; the all-rows lookup must never be used here.
            verify(mockSecuserroleDao).findActiveByProviderNo(TEST_PROVIDER_NO);
            verify(mockSecuserroleDao, never()).findByProviderNo(any());
        }
    }

    @Test
    void shouldExcludePseudoRolesAndMalformedGroups_fromProviderMatching() {
        for (String id : List.of("_principal", "_ALL", "12,34", " ")) {
            assertThat(OscarRoleObjectPrivilege.providerGroup(securityInfoManager, id)).isEmpty();
        }
        verifyNoInteractions(roleCatalogue);
    }

    @Test
    void shouldIgnoreBlankPatientGroup_whenProviderGroupIsReserved() {
        when(roleCatalogue.findAllNames()).thenReturn(List.of(TEST_PROVIDER_NO));
        stubRows(createPrivilege(" ", "_lab$42", "w", 0), createPrivilege(ROLE_DOCTOR, "_lab", "r", 0));
        assertThat(securityInfoManager.hasPrivilege(mockLoggedInInfo, "_lab", "r", "42")).isTrue();
        assertThat(securityInfoManager.hasPrivilege(mockLoggedInInfo, "_lab", "w", "42")).isFalse();
    }

    @Test
    void shouldRequireAssignment_whenProviderNumberNamesAConfiguredRole() {
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("Doctor");
        when(roleCatalogue.findAllNames()).thenReturn(List.of(" DOCTOR "));
        stubRows(createPrivilege("doctor", "_lab", "w", 0),
                createPrivilege("doctor", "_demographic$42", "r", 0));

        assertThat(securityInfoManager.hasPrivilege(mockLoggedInInfo, "_lab", "r", null)).isFalse();
        assertThat(securityInfoManager.hasDemographicReadPrivileges(mockLoggedInInfo, List.of(42))).isFalse();
        assertThat(securityInfoManager.getReadableDemographicIds(mockLoggedInInfo, List.of(42))).isEmpty();
        assertThat(OscarRoleObjectPrivilege.resolveCallerTokens(securityInfoManager, mockLoggedInInfo)).isEmpty();
        securityInfoManager.getSecurityObjects(mockLoggedInInfo);
        verify(mockSecobjprivilegeDao).getByRoles(List.of("_all"));

        when(mockSecuserroleDao.findActiveByProviderNo("Doctor")).thenReturn(List.of(createRole("Doctor", "doctor")));
        assertThat(securityInfoManager.hasPrivilege(mockLoggedInInfo, "_lab", "w", null)).isTrue();
        assertThat(securityInfoManager.hasDemographicReadPrivileges(mockLoggedInInfo, List.of(42))).isTrue();
    }

    @Test
    void shouldApplyRolePriority_whenAssignedRoleAlsoMatchesProviderNumber() {
        when(roleCatalogue.findAllNames()).thenReturn(List.of(TEST_PROVIDER_NO, ROLE_DOCTOR));
        when(mockSecuserroleDao.findActiveByProviderNo(TEST_PROVIDER_NO)).thenReturn(List.of(
                createRole(TEST_PROVIDER_NO, ROLE_DOCTOR), createRole(TEST_PROVIDER_NO, TEST_PROVIDER_NO)));
        stubRows(createPrivilege(TEST_PROVIDER_NO, "_lab", "w", 0),
                createPrivilege(ROLE_DOCTOR, "_lab", "o", 0));
        assertThat(securityInfoManager.hasPrivilege(mockLoggedInInfo, "_lab", "w", null)).isFalse();
    }

    @Test
    void shouldPreserveProviderRules_forUnambiguousLegacyIdentifiers() {
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("Dr001");
        when(roleCatalogue.findAllNames()).thenReturn(List.of("doctor"));
        stubRows(createPrivilege("DR001", "_lab", "w", 0), createPrivilege("dr001", "_lab$42", "o", 0));
        assertThat(securityInfoManager.hasPrivilege(mockLoggedInInfo, "_lab", "w", null)).isTrue();
        assertThat(securityInfoManager.hasPrivilege(mockLoggedInInfo, "_lab", "r", "42")).isFalse();
        verify(mockSession).setAttribute("accountLocked", true);
    }

    @Test
    void shouldFailClosed_whenRoleCatalogueIsUnavailable() {
        when(roleCatalogue.findAllNames()).thenThrow(new IllegalStateException("lookup failed"));
        stubRows(createPrivilege(TEST_PROVIDER_NO, "_lab", "w", 0));
        assertThat(securityInfoManager.hasPrivilege(mockLoggedInInfo, "_lab", "r", null)).isFalse();
        assertThatThrownBy(() -> securityInfoManager.hasPrivilegeOrThrow(mockLoggedInInfo, "_lab", "r", null))
                .isInstanceOf(IllegalStateException.class);
    }

    // =========================================================================
    // getSecurityObjects
    // =========================================================================

    /** Tests for {@link SecurityInfoManagerImpl#getSecurityObjects(LoggedInInfo)}. */
    @Nested
    @DisplayName("getSecurityObjects")
    @Tag("read")
    class GetSecurityObjectsTests {

        @Test
        @DisplayName("should return security objects for provider roles")
        void shouldReturnSecurityObjects_forProviderRoles() {
            Secobjprivilege privilege = new Secobjprivilege();
            when(mockSecobjprivilegeDao.getByRoles(anyList()))
                .thenReturn(Collections.singletonList(privilege));

            List<Secobjprivilege> result = securityInfoManager.getSecurityObjects(mockLoggedInInfo);

            assertThat(result).hasSize(1);
            assertThat(result).contains(privilege);
        }

        @Test
        @DisplayName("should include both role names and provider number in role list")
        void shouldIncludeRoleNamesAndProviderNo_inRoleList() {
            when(mockSecobjprivilegeDao.getByRoles(anyList()))
                .thenReturn(Collections.emptyList());

            securityInfoManager.getSecurityObjects(mockLoggedInInfo);

            @SuppressWarnings("unchecked")
            org.mockito.ArgumentCaptor<List<String>> captor =
                org.mockito.ArgumentCaptor.forClass(List.class);
            verify(mockSecobjprivilegeDao).getByRoles(captor.capture());

            List<String> roleNames = captor.getValue();
            assertThat(roleNames).contains(ROLE_DOCTOR, TEST_PROVIDER_NO, "_all");
        }

        @Test
        @DisplayName("should throw NullPointerException when loggedInInfo is null")
        void shouldThrowNpe_whenLoggedInInfoIsNull() {
            assertThatThrownBy(() -> securityInfoManager.getSecurityObjects(null))
                .isInstanceOf(NullPointerException.class);
        }
    }

    // =========================================================================
    // hasPrivilege (String demographicNo)
    // =========================================================================

    @Test
    void shouldPreserveAnIndependentAdminGrant_whenAnotherSectionIsDenied() {
        when(mockSecuserroleDao.findActiveByProviderNo(TEST_PROVIDER_NO)).thenReturn(List.of(
                createRole(TEST_PROVIDER_NO, ROLE_DOCTOR), createRole(TEST_PROVIDER_NO, ROLE_ADMIN)));
        stubRows(createPrivilege(ROLE_ADMIN, "_admin", "x", 0),
                createPrivilege(ROLE_ADMIN, "_admin.reporting", "x", 0),
                createPrivilege(ROLE_DOCTOR, "_admin.reporting", "o", 0));

        assertThat(securityInfoManager.hasPrivilege(mockLoggedInInfo, "_admin.reporting", "w", null)).isFalse();
        assertThat(securityInfoManager.hasPrivilege(mockLoggedInInfo, "_admin.reporting, _admin", "w", null)).isTrue();
    }

    /** Tests for {@link SecurityInfoManagerImpl#hasPrivilege(LoggedInInfo, String, String, String)}. */
    @Nested
    @DisplayName("hasPrivilege with String demographicNo")
    @Tag("security")
    class HasPrivilegeStringOverloadTests {

        /** Verifies that write privilege grants read, update, and write but not delete. */
        @Nested
        @DisplayName("Write Access Privilege Hierarchy")
        class WriteAccessTests {

            @BeforeEach
            void setUpWriteAccess() {
                setUpPrivilegeForObject(TEST_OBJECT_NAME, ROLE_DOCTOR, "w");
            }

            @Test
            @DisplayName("should grant read when role has write privilege")
            void shouldGrantRead_whenRoleHasWritePrivilege() {
                boolean result = securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.READ, (String) null);

                assertThat(result).isTrue();
            }

            @Test
            @DisplayName("should grant update when role has write privilege")
            void shouldGrantUpdate_whenRoleHasWritePrivilege() {
                boolean result = securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.UPDATE, (String) null);

                assertThat(result).isTrue();
            }

            @Test
            @DisplayName("should grant write when role has write privilege")
            void shouldGrantWrite_whenRoleHasWritePrivilege() {
                boolean result = securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.WRITE, (String) null);

                assertThat(result).isTrue();
            }

            @Test
            @DisplayName("should deny delete when role has write privilege")
            void shouldDenyDelete_whenRoleHasWritePrivilege() {
                boolean result = securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.DELETE, (String) null);

                assertThat(result).isFalse();
            }
        }

        /** Verifies that update privilege grants read and update but not write or delete. */
        @Nested
        @DisplayName("Update Access Privilege Hierarchy")
        class UpdateAccessTests {

            @BeforeEach
            void setUpUpdateAccess() {
                setUpPrivilegeForObject(TEST_OBJECT_NAME, ROLE_DOCTOR, "u");
            }

            @Test
            @DisplayName("should grant read when role has update privilege")
            void shouldGrantRead_whenRoleHasUpdatePrivilege() {
                boolean result = securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.READ, (String) null);

                assertThat(result).isTrue();
            }

            @Test
            @DisplayName("should grant update when role has update privilege")
            void shouldGrantUpdate_whenRoleHasUpdatePrivilege() {
                boolean result = securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.UPDATE, (String) null);

                assertThat(result).isTrue();
            }

            @Test
            @DisplayName("should deny write when role has update privilege")
            void shouldDenyWrite_whenRoleHasUpdatePrivilege() {
                boolean result = securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.WRITE, (String) null);

                assertThat(result).isFalse();
            }
        }

        /** Verifies that read privilege grants only read access. */
        @Nested
        @DisplayName("Read Access Privilege Hierarchy")
        class ReadAccessTests {

            @BeforeEach
            void setUpReadAccess() {
                setUpPrivilegeForObject(TEST_OBJECT_NAME, ROLE_DOCTOR, "r");
            }

            @Test
            @DisplayName("should grant read when role has read privilege")
            void shouldGrantRead_whenRoleHasReadPrivilege() {
                boolean result = securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.READ, (String) null);

                assertThat(result).isTrue();
            }

            @Test
            @DisplayName("should deny update when role has read privilege")
            void shouldDenyUpdate_whenRoleHasReadPrivilege() {
                boolean result = securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.UPDATE, (String) null);

                assertThat(result).isFalse();
            }

            @Test
            @DisplayName("should deny write when role has read privilege")
            void shouldDenyWrite_whenRoleHasReadPrivilege() {
                boolean result = securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.WRITE, (String) null);

                assertThat(result).isFalse();
            }
        }

        /** Verifies that full access (x) grants all privileges. */
        @Nested
        @DisplayName("Full Access Privilege (x)")
        class FullAccessTests {

            @BeforeEach
            void setUpFullAccess() {
                setUpPrivilegeForObject(TEST_OBJECT_NAME, ROLE_DOCTOR, "x");
            }

            @Test
            @DisplayName("should grant read when role has full access")
            void shouldGrantRead_whenRoleHasFullAccess() {
                boolean result = securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.READ, (String) null);

                assertThat(result).isTrue();
            }

            @Test
            @DisplayName("should grant write when role has full access")
            void shouldGrantWrite_whenRoleHasFullAccess() {
                boolean result = securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.WRITE, (String) null);

                assertThat(result).isTrue();
            }

            @Test
            @DisplayName("should grant delete when role has full access")
            void shouldGrantDelete_whenRoleHasFullAccess() {
                boolean result = securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.DELETE, (String) null);

                assertThat(result).isTrue();
            }
        }

        /** Verifies that delete privilege grants only delete access. */
        @Nested
        @DisplayName("Delete Access Privilege Hierarchy")
        class DeleteAccessTests {

            @BeforeEach
            void setUpDeleteAccess() {
                setUpPrivilegeForObject(TEST_OBJECT_NAME, ROLE_DOCTOR, "d");
            }

            @Test
            @DisplayName("should grant delete when role has delete privilege")
            void shouldGrantDelete_whenRoleHasDeletePrivilege() {
                boolean result = securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.DELETE, (String) null);

                assertThat(result).isTrue();
            }

            @Test
            @DisplayName("should deny read when role has only delete privilege")
            void shouldDenyRead_whenRoleHasOnlyDeletePrivilege() {
                boolean result = securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.READ, (String) null);

                assertThat(result).isFalse();
            }
        }

        /** Verifies that access is denied when no privilege entries exist. */
        @Nested
        @DisplayName("No Privilege Data")
        class NoPrivilegeTests {

            @Test
            @DisplayName("should deny access when no privileges exist for object")
            void shouldDenyAccess_whenNoPrivilegesExistForObject() {
                // Default mock returns empty list - no privilege data
                boolean result = securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.READ, (String) null);

                assertThat(result).isFalse();
            }
        }

        /** Verifies patient-specific privilege override behavior. */
        @Nested
        @DisplayName("Patient-Specific Privileges")
        class PatientSpecificTests {

            @Test
            @DisplayName("should fall back to general privileges when no patient-specific role match")
            void shouldFallBackToGeneralPrivileges_whenNoPatientSpecificRoleMatch() {
                // Patient-specific has privilege for a different role; general has write for doctor
                String patientObjName = TEST_OBJECT_NAME + "$" + TEST_DEMOGRAPHIC_NO;
                when(mockSecObjPrivilegeDao.findByObjectNames(any())).thenAnswer(inv -> {
                    Collection<String> names = inv.getArgument(0);
                    if (names.contains(patientObjName)) {
                        return Collections.singletonList(
                            createPrivilege("nurse", patientObjName, "r", 0));
                    }
                    if (names.contains(TEST_OBJECT_NAME)) {
                        return Collections.singletonList(
                            createPrivilege(ROLE_DOCTOR, TEST_OBJECT_NAME, "w", 0));
                    }
                    return Collections.emptyList();
                });

                boolean result = securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.WRITE,
                    String.valueOf(TEST_DEMOGRAPHIC_NO));

                assertThat(result).isTrue();
            }

            @Test
            @DisplayName("should require exact patient-specific role match before skipping general fallback")
            void shouldRequireExactPatientSpecificRoleMatch_beforeSkippingGeneralFallback() {
                // Patient-specific role "doc" must not match provider role "doctor" by substring.
                String patientObjName = TEST_OBJECT_NAME + "$" + TEST_DEMOGRAPHIC_NO;
                when(mockSecObjPrivilegeDao.findByObjectNames(any())).thenAnswer(inv -> {
                    Collection<String> names = inv.getArgument(0);
                    if (names.contains(patientObjName)) {
                        return Collections.singletonList(
                            createPrivilege("doc", patientObjName, "r", 0));
                    }
                    if (names.contains(TEST_OBJECT_NAME)) {
                        return Collections.singletonList(
                            createPrivilege(ROLE_DOCTOR, TEST_OBJECT_NAME, "w", 0));
                    }
                    return Collections.emptyList();
                });

                boolean result = securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.WRITE,
                    String.valueOf(TEST_DEMOGRAPHIC_NO));

                assertThat(result).isTrue();
                verify(mockSession, never()).setAttribute("accountLocked", true);
            }

            @Test
            @DisplayName("should grant read access for patient-specific READ privilege (not lock account)")
            void shouldGrantReadAccess_forPatientSpecificReadPrivilege() {
                // Patient-specific has READ privilege for doctor; must NOT lock account
                String patientObjName = TEST_OBJECT_NAME + "$" + TEST_DEMOGRAPHIC_NO;
                when(mockSecObjPrivilegeDao.findByObjectNames(any())).thenAnswer(inv -> {
                    Collection<String> names = inv.getArgument(0);
                    if (names.contains(patientObjName)) {
                        return Collections.singletonList(
                            createPrivilege(ROLE_DOCTOR, patientObjName, "r", 0));
                    }
                    return Collections.emptyList();
                });

                boolean result = securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.READ,
                    String.valueOf(TEST_DEMOGRAPHIC_NO));

                assertThat(result).isTrue();
                verify(mockSession, never()).setAttribute("accountLocked", true);
            }

            @Test
            @DisplayName("should grant read access for patient-specific UPDATE privilege (not lock account)")
            void shouldGrantReadAccess_forPatientSpecificUpdatePrivilege() {
                // Patient-specific UPDATE privilege must grant READ and never lock account
                String patientObjName = TEST_OBJECT_NAME + "$" + TEST_DEMOGRAPHIC_NO;
                when(mockSecObjPrivilegeDao.findByObjectNames(any())).thenAnswer(inv -> {
                    Collection<String> names = inv.getArgument(0);
                    if (names.contains(patientObjName)) {
                        return Collections.singletonList(
                            createPrivilege(ROLE_DOCTOR, patientObjName, "u", 0));
                    }
                    return Collections.emptyList();
                });

                boolean result = securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.READ,
                    String.valueOf(TEST_DEMOGRAPHIC_NO));

                assertThat(result).isTrue();
                verify(mockSession, never()).setAttribute("accountLocked", true);
            }

            @Test
            @DisplayName("should grant read access for patient-specific WRITE privilege (not lock account)")
            void shouldGrantReadAccess_forPatientSpecificWritePrivilege() {
                // Patient-specific WRITE privilege must grant READ and never lock account
                String patientObjName = TEST_OBJECT_NAME + "$" + TEST_DEMOGRAPHIC_NO;
                when(mockSecObjPrivilegeDao.findByObjectNames(any())).thenAnswer(inv -> {
                    Collection<String> names = inv.getArgument(0);
                    if (names.contains(patientObjName)) {
                        return Collections.singletonList(
                            createPrivilege(ROLE_DOCTOR, patientObjName, "w", 0));
                    }
                    return Collections.emptyList();
                });

                boolean result = securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.READ,
                    String.valueOf(TEST_DEMOGRAPHIC_NO));

                assertThat(result).isTrue();
                verify(mockSession, never()).setAttribute("accountLocked", true);
            }

            @Test
            @DisplayName("should grant update access for patient-specific WRITE privilege (not lock account)")
            void shouldGrantUpdateAccess_forPatientSpecificWritePrivilege() {
                // Patient-specific WRITE privilege must grant UPDATE and never lock account
                String patientObjName = TEST_OBJECT_NAME + "$" + TEST_DEMOGRAPHIC_NO;
                when(mockSecObjPrivilegeDao.findByObjectNames(any())).thenAnswer(inv -> {
                    Collection<String> names = inv.getArgument(0);
                    if (names.contains(patientObjName)) {
                        return Collections.singletonList(
                            createPrivilege(ROLE_DOCTOR, patientObjName, "w", 0));
                    }
                    return Collections.emptyList();
                });

                boolean result = securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.UPDATE,
                    String.valueOf(TEST_DEMOGRAPHIC_NO));

                assertThat(result).isTrue();
                verify(mockSession, never()).setAttribute("accountLocked", true);
            }

            @Test
            @DisplayName("should grant read access for legacy only-read token '|or|' (not lock account)")
            void shouldGrantReadAccess_forLegacyOnlyReadToken() {
                // DemographicMerged.java stores "|or|" for read-only patient eChart access.
                // The "or" (only-read) token must grant READ and never lock the account.
                String patientObjName = TEST_OBJECT_NAME + "$" + TEST_DEMOGRAPHIC_NO;
                when(mockSecObjPrivilegeDao.findByObjectNames(any())).thenAnswer(inv -> {
                    Collection<String> names = inv.getArgument(0);
                    if (names.contains(patientObjName)) {
                        return Collections.singletonList(
                            createPrivilege(ROLE_DOCTOR, patientObjName, "|or|", 0));
                    }
                    return Collections.emptyList();
                });

                boolean result = securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.READ,
                    String.valueOf(TEST_DEMOGRAPHIC_NO));

                assertThat(result).isTrue();
                verify(mockSession, never()).setAttribute("accountLocked", true);
            }

            @Test
            @DisplayName("should not grant write access for legacy only-read token '|or|'")
            void shouldNotGrantWriteAccess_forLegacyOnlyReadToken() {
                // "or" (only-read) must not escalate to WRITE.
                String patientObjName = TEST_OBJECT_NAME + "$" + TEST_DEMOGRAPHIC_NO;
                when(mockSecObjPrivilegeDao.findByObjectNames(any())).thenAnswer(inv -> {
                    Collection<String> names = inv.getArgument(0);
                    if (names.contains(patientObjName)) {
                        return Collections.singletonList(
                            createPrivilege(ROLE_DOCTOR, patientObjName, "|or|", 0));
                    }
                    return Collections.emptyList();
                });

                boolean result = securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.WRITE,
                    String.valueOf(TEST_DEMOGRAPHIC_NO));

                assertThat(result).isFalse();
                verify(mockSession, never()).setAttribute("accountLocked", true);
            }

            @Test
            @DisplayName("should not lock account for legacy only-read token when NORIGHTS is checked")
            void shouldNotLockAccount_forLegacyOnlyReadTokenWhenCheckingNorights() {
                // "or" (only-read) must NOT be treated as NORIGHTS ("o").
                // This is the core regression: "or".startsWith("o") must NOT trigger account lock.
                String patientObjName = TEST_OBJECT_NAME + "$" + TEST_DEMOGRAPHIC_NO;
                when(mockSecObjPrivilegeDao.findByObjectNames(any())).thenAnswer(inv -> {
                    Collection<String> names = inv.getArgument(0);
                    if (names.contains(patientObjName)) {
                        return Collections.singletonList(
                            createPrivilege(ROLE_DOCTOR, patientObjName, "|or|", 0));
                    }
                    return Collections.emptyList();
                });

                // NORIGHTS check is performed internally by hasPrivilege when demographicNo is set.
                // Re-verify via READ: if account were locked, it would return false AND set the flag.
                boolean result = securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.READ,
                    String.valueOf(TEST_DEMOGRAPHIC_NO));

                assertThat(result).isTrue();
                verify(mockSession, never()).setAttribute("accountLocked", true);
            }

            @Test
            @DisplayName("should lock account and deny access for patient-specific NORIGHTS")
            void shouldLockAccountAndDenyAccess_forPatientSpecificNoRights() {
                // Patient-specific has NORIGHTS for doctor
                String patientObjName = TEST_OBJECT_NAME + "$" + TEST_DEMOGRAPHIC_NO;
                when(mockSecObjPrivilegeDao.findByObjectNames(any())).thenAnswer(inv -> {
                    Collection<String> names = inv.getArgument(0);
                    if (names.contains(patientObjName)) {
                        return Collections.singletonList(
                            createPrivilege(ROLE_DOCTOR, patientObjName, "o", 0));
                    }
                    return Collections.emptyList();
                });

                boolean result = securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.READ,
                    String.valueOf(TEST_DEMOGRAPHIC_NO));

                assertThat(result).isFalse();
                verify(mockSession).setAttribute("accountLocked", true);
            }
        }

        /** Verifies privilege resolution when a provider has multiple roles. */
        @Nested
        @DisplayName("Multiple Roles")
        class MultipleRolesTests {

            @Test
            @DisplayName("should grant access through secondary role when primary has no privilege")
            void shouldGrantAccess_throughSecondaryRole() {
                // Provider has both doctor and admin roles
                when(mockSecuserroleDao.findActiveByProviderNo(TEST_PROVIDER_NO))
                    .thenReturn(Arrays.asList(
                        createRole(TEST_PROVIDER_NO, ROLE_DOCTOR),
                        createRole(TEST_PROVIDER_NO, ROLE_ADMIN)));

                // Only admin role has write privilege on _admin_panel
                setUpPrivilegeForObject("_admin_panel", ROLE_ADMIN, "w");

                boolean result = securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, "_admin_panel", SecurityInfoManager.WRITE, (String) null);

                assertThat(result).isTrue();
            }
        }

        @Test
        void shouldRefuseANoRightsRequestWithoutRequiringASession() {
            String patient = TEST_DEMOGRAPHIC_NO.toString();
            setUpPrivilegeForObject(TEST_OBJECT_NAME + "$" + patient, ROLE_DOCTOR, SecurityInfoManager.NORIGHTS);
            when(mockLoggedInInfo.getSession()).thenReturn(null);

            assertThat(securityInfoManager.hasPrivilegeOrThrow(mockLoggedInInfo, TEST_OBJECT_NAME,
                    SecurityInfoManager.READ, patient)).isFalse();

            verify(mockSecObjPrivilegeDao, times(1)).findByObjectNames(any());
            verify(mockLoggedInInfo, never()).setSession(any());
        }

        @Test
        void shouldRecordTheLockForASessionBackedNoRightsRequest() {
            String patient = TEST_DEMOGRAPHIC_NO.toString();
            setUpPrivilegeForObject(TEST_OBJECT_NAME + "$" + patient, ROLE_DOCTOR, SecurityInfoManager.NORIGHTS);

            assertThat(securityInfoManager.hasPrivilegeOrThrow(mockLoggedInInfo, TEST_OBJECT_NAME,
                    SecurityInfoManager.READ, patient)).isFalse();

            verify(mockLoggedInInfo, times(1)).getSession();
            verify(mockSession).setAttribute("accountLocked", true);
        }

        @Test
        void shouldDelegateStrictPrivilegeForAnAlternateManagerImplementation() {
            SecurityInfoManager alternate = mock(SecurityInfoManager.class, CALLS_REAL_METHODS);
            String patient = TEST_DEMOGRAPHIC_NO.toString();
            when(alternate.hasPrivilege(mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.READ, patient))
                    .thenReturn(true);

            assertThat(alternate.hasPrivilegeOrThrow(mockLoggedInInfo, TEST_OBJECT_NAME,
                    SecurityInfoManager.READ, patient)).isTrue();
        }

        @Test
        void shouldGrantStrictReadOnlyAccess_forAnActiveRoleWithTheScopedRight() {
            String patient = TEST_DEMOGRAPHIC_NO.toString();
            setUpPrivilegeForObject(TEST_OBJECT_NAME + "$" + patient, ROLE_DOCTOR, SecurityInfoManager.READ);

            assertThat(securityInfoManager.hasPrivilegeReadOnlyOrThrow(mockLoggedInInfo, TEST_OBJECT_NAME,
                    SecurityInfoManager.READ, patient)).isTrue();

            verify(mockLoggedInInfo, never()).getSession();
        }

        @Test
        void shouldPropagateFailedPrivilegeStorageInStrictMode() {
            var unavailable = new IllegalStateException("policy unavailable");
            when(mockSecObjPrivilegeDao.findByObjectNames(any())).thenThrow(unavailable);

            assertThatThrownBy(() -> securityInfoManager.hasPrivilegeOrThrow(mockLoggedInInfo, TEST_OBJECT_NAME,
                    SecurityInfoManager.READ, TEST_DEMOGRAPHIC_NO.toString())).isSameAs(unavailable);
        }

        /** Verifies error handling behavior in privilege checking. */
        @Nested
        @DisplayName("Error Handling")
        class ErrorHandlingTests {

            @Test
            @DisplayName("should return false when null loggedInInfo causes exception")
            void shouldReturnFalse_whenNullLoggedInInfoCausesException() {
                boolean result = securityInfoManager.hasPrivilege(
                    (LoggedInInfo) null, TEST_OBJECT_NAME, SecurityInfoManager.READ, (String) null);

                assertThat(result).isFalse();
            }

            @Test
            @DisplayName("should propagate PatientDirectiveException without catching")
            void shouldPropagatePatientDirectiveException_whenDirectiveViolated() {
                when(mockSecObjPrivilegeDao.findByObjectNames(any()))
                    .thenThrow(new PatientDirectiveException("Patient directive block"));

                assertThatThrownBy(() -> securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.READ, (String) null))
                    .isInstanceOf(PatientDirectiveException.class)
                    .hasMessage("Patient directive block");
            }

            @Test
            @DisplayName("should return false when general exception occurs")
            void shouldReturnFalse_whenGeneralExceptionOccurs() {
                when(mockSecObjPrivilegeDao.findByObjectNames(any()))
                    .thenThrow(new RuntimeException("Database error"));

                boolean result = securityInfoManager.hasPrivilege(
                    mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.READ, (String) null);

                assertThat(result).isFalse();
            }
        }
    }

    // =========================================================================
    // hasPrivilege (int demographicNo)
    // =========================================================================

    /** Tests for {@link SecurityInfoManagerImpl#hasPrivilege(LoggedInInfo, String, String, int)}. */
    @Nested
    @DisplayName("hasPrivilege with int demographicNo")
    @Tag("security")
    class HasPrivilegeIntOverloadTests {

        @Test
        @DisplayName("should delegate to String overload converting int to String")
        void shouldDelegateToStringOverload_convertingIntToString() {
            setUpPrivilegeForObject(TEST_OBJECT_NAME, ROLE_DOCTOR, "w");

            boolean result = securityInfoManager.hasPrivilege(
                mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.READ,
                TEST_DEMOGRAPHIC_NO.intValue());

            assertThat(result).isTrue();
        }

        @Test
        @DisplayName("should return false when no privilege exists via int overload")
        void shouldReturnFalse_whenNoPrivilegeExistsViaIntOverload() {
            // Default mock returns empty privilege data
            boolean result = securityInfoManager.hasPrivilege(
                mockLoggedInInfo, TEST_OBJECT_NAME, SecurityInfoManager.WRITE, 5555);

            assertThat(result).isFalse();
        }
    }

    // =========================================================================
    // isAllowedAccessToPatientRecord
    // =========================================================================

    /** Tests for {@link SecurityInfoManagerImpl#isAllowedAccessToPatientRecord(LoggedInInfo, Integer)}. */
    @Nested
    @DisplayName("isAllowedAccessToPatientRecord")
    @Tag("security")
    class IsAllowedAccessToPatientRecordTests {

        @Test
        @DisplayName("should allow access when no blocking directives exist")
        void shouldAllowAccess_whenNoBlockingDirectivesExist() {
            // Default mock returns empty list - no NORIGHTS entries
            boolean result = securityInfoManager.isAllowedAccessToPatientRecord(
                mockLoggedInInfo, TEST_DEMOGRAPHIC_NO);

            assertThat(result).isTrue();
        }

        @Test
        @DisplayName("should deny access when demographic record has NORIGHTS block")
        void shouldDenyAccess_whenDemographicRecordHasNoRightsBlock() {
            String demoObjName = "_demographic$" + TEST_DEMOGRAPHIC_NO;
            when(mockSecObjPrivilegeDao.findByObjectNames(any())).thenAnswer(inv -> {
                Collection<String> names = inv.getArgument(0);
                if (names.contains(demoObjName)) {
                    return Collections.singletonList(
                        createPrivilege(ROLE_DOCTOR, demoObjName, "o", 0));
                }
                return Collections.emptyList();
            });

            boolean result = securityInfoManager.isAllowedAccessToPatientRecord(
                mockLoggedInInfo, TEST_DEMOGRAPHIC_NO);

            assertThat(result).isFalse();
        }

        @Test
        @DisplayName("should deny access when eChart record has NORIGHTS block")
        void shouldDenyAccess_whenEChartRecordHasNoRightsBlock() {
            String eChartObjName = "_eChart$" + TEST_DEMOGRAPHIC_NO;
            when(mockSecObjPrivilegeDao.findByObjectNames(any())).thenAnswer(inv -> {
                Collection<String> names = inv.getArgument(0);
                if (names.contains(eChartObjName)) {
                    return Collections.singletonList(
                        createPrivilege(ROLE_DOCTOR, eChartObjName, "o", 0));
                }
                return Collections.emptyList();
            });

            boolean result = securityInfoManager.isAllowedAccessToPatientRecord(
                mockLoggedInInfo, TEST_DEMOGRAPHIC_NO);

            assertThat(result).isFalse();
        }

        @Test
        @DisplayName("should throw NullPointerException when loggedInInfo is null")
        void shouldThrowNpe_whenLoggedInInfoIsNull() {
            assertThatThrownBy(() ->
                securityInfoManager.isAllowedAccessToPatientRecord(null, TEST_DEMOGRAPHIC_NO))
                .isInstanceOf(NullPointerException.class);
        }
    }

    // =========================================================================
    // Null LoggedInInfo Handling
    // =========================================================================

    /** Cross-cutting tests verifying null safety across all methods. */
    @Nested
    @DisplayName("Null LoggedInInfo Handling")
    @Tag("security")
    class NullLoggedInInfoHandling {

        @Test
        @DisplayName("getRoles should return empty list for null LoggedInInfo")
        void shouldReturnEmptyList_whenLoggedInInfoIsNull() {
            List<Secuserrole> roles = securityInfoManager.getRoles(null);

            assertThat(roles).isEmpty();
        }

        @Test
        @DisplayName("getRoles should return empty list when provider number is null")
        void shouldReturnEmptyList_whenProviderNoIsNull() {
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn(null);

            List<Secuserrole> roles = securityInfoManager.getRoles(mockLoggedInInfo);

            assertThat(roles).isEmpty();
        }

        @Test
        @DisplayName("hasPrivilege with String should return false for null LoggedInInfo")
        void hasPrivilegeStringShouldReturnFalse_forNullLoggedInInfo() {
            boolean result = securityInfoManager.hasPrivilege(
                (LoggedInInfo) null, TEST_OBJECT_NAME, SecurityInfoManager.READ, (String) null);

            assertThat(result).isFalse();
        }

        @Test
        @DisplayName("hasPrivilege with int should return false for null LoggedInInfo")
        void hasPrivilegeIntShouldReturnFalse_forNullLoggedInInfo() {
            boolean result = securityInfoManager.hasPrivilege(
                (LoggedInInfo) null, TEST_OBJECT_NAME, SecurityInfoManager.READ, 123);

            assertThat(result).isFalse();
        }
    }

    @Nested
    @DisplayName("Bulk demographic read privileges")
    class BulkDemographicReadPrivileges {
        private void privileges(List<SecObjPrivilege> rows) {
            when(mockSecObjPrivilegeDao.findByObjectNames(any())).thenAnswer(invocation -> {
                Collection<String> names = invocation.getArgument(0);
                return rows.stream().filter(row -> names.stream().anyMatch(name -> name.equalsIgnoreCase(row.getId().getObjectName().stripTrailing())))
                        .sorted(Comparator.comparingInt(SecObjPrivilege::getPriority).reversed()).toList();
            });
        }

        @Test
        void shouldPreserveReadonlyPolicy_withLegacySecurityImplementations() {
            var extension = mock(SecurityInfoManager.class, org.mockito.Mockito.CALLS_REAL_METHODS);
            when(extension.hasPrivilegeReadOnly(mockLoggedInInfo, "_demographic", SecurityInfoManager.READ, "1"))
                    .thenReturn(true);
            assertThat(extension.getReadableDemographicIds(mockLoggedInInfo, List.of(1, 2)))
                    .containsExactly(1);
        }

        @Test
        void shouldFilterLockedPatients_withoutChangingSessionLockState() {
            privileges(List.of(createPrivilege(ROLE_DOCTOR, "_demographic", "r", 0),
                    createPrivilege(ROLE_DOCTOR, "_demographic$2", "o", 5)));
            assertThat(securityInfoManager.getReadableDemographicIds(mockLoggedInInfo, List.of(1, 2, 3)))
                    .containsExactly(1, 3);
            verify(mockSession, never()).setAttribute(eq("accountLocked"), any());
            verify(mockSecuserroleDao).findActiveByProviderNo(TEST_PROVIDER_NO);
            verify(mockSecObjPrivilegeDao).findByObjectNames(any());
        }

        @Test
        void shouldReadRolesAndPrivilegesOnce_forManyPatients() {
            privileges(List.of(createPrivilege(ROLE_DOCTOR, "_demographic", "r", 0)));
            List<Integer> patients = java.util.stream.IntStream.rangeClosed(1, 100).boxed().toList();
            assertThat(securityInfoManager.hasDemographicReadPrivileges(mockLoggedInInfo, patients)).isTrue();
            verify(mockSecuserroleDao).findActiveByProviderNo(TEST_PROVIDER_NO);
            verify(mockSecObjPrivilegeDao).findByObjectNames(any());
            verifyNoMoreInteractions(mockSecuserroleDao, mockSecObjPrivilegeDao);
        }

        @Test
        void shouldMatchSinglePatientPolicy_forOverridesAndPriority() {
            privileges(List.of(
                    createPrivilege(ROLE_DOCTOR, "_demographic", "x", 0),
                    createPrivilege(ROLE_DOCTOR, "_demographic$1", "or", 5),
                    createPrivilege(ROLE_DOCTOR, "_demographic$2", "d", 5),
                    createPrivilege(ROLE_ADMIN, "_demographic$3", "o", 5),
                    createPrivilege(TEST_PROVIDER_NO, "_demographic$4", "w", 5),
                    createPrivilege(ROLE_DOCTOR, "_demographic$5", "0", 5)));
            for (int patient : List.of(1, 2, 3, 4, 5, 6)) {
                boolean expected = securityInfoManager.hasPrivilege(mockLoggedInInfo, "_demographic", SecurityInfoManager.READ, patient);
                assertThat(securityInfoManager.hasDemographicReadPrivileges(mockLoggedInInfo, List.of(patient)))
                        .as("patient %s", patient).isEqualTo(expected);
            }
        }

        @Test
        void shouldHonorStoredObjectCase_forCaseInsensitiveDatabaseNames() {
            privileges(List.of(createPrivilege(ROLE_DOCTOR, "_DEMOGRAPHIC", "r", 0)));
            assertThat(securityInfoManager.hasPrivilege(mockLoggedInInfo, "_demographic", SecurityInfoManager.READ, 1)).isTrue();
            assertThat(securityInfoManager.hasDemographicReadPrivileges(mockLoggedInInfo, List.of(1, 2))).isTrue();
        }

        @Test
        void shouldLockAndDeny_whenPatientHasNoRights() {
            privileges(List.of(createPrivilege(ROLE_DOCTOR, "_demographic", "x", 0),
                    createPrivilege(ROLE_DOCTOR, "_demographic$2", "o", 5)));
            assertThat(securityInfoManager.hasDemographicReadPrivileges(mockLoggedInInfo, List.of(1, 2, 3))).isFalse();
            verify(mockSession).setAttribute("accountLocked", true);
            verify(mockLoggedInInfo).setSession(mockSession);
        }

        @Test
        void shouldBoundQueriesAndDiscardSnapshots_betweenOperations() {
            privileges(List.of(createPrivilege(ROLE_DOCTOR, "_demographic", "r", 0)));
            List<Integer> patients = java.util.stream.IntStream.rangeClosed(1, 501).boxed().toList();
            assertThat(securityInfoManager.hasDemographicReadPrivileges(mockLoggedInInfo, patients)).isTrue();
            var names = org.mockito.ArgumentCaptor.forClass(Collection.class);
            verify(mockSecObjPrivilegeDao, times(2)).findByObjectNames(names.capture());
            assertThat(names.getAllValues()).allSatisfy(batch -> assertThat(batch).hasSizeLessThanOrEqualTo(500));
            when(mockSecuserroleDao.findActiveByProviderNo(TEST_PROVIDER_NO)).thenReturn(List.of());
            assertThat(securityInfoManager.hasDemographicReadPrivileges(mockLoggedInInfo, patients)).isFalse();
            verify(mockSecuserroleDao, times(2)).findActiveByProviderNo(TEST_PROVIDER_NO);
        }

        @Test
        void shouldDenyBulkRead_whenUserContextIsMissing() {
            assertThat(securityInfoManager.hasDemographicReadPrivileges(null, List.of(1))).isFalse();
            verifyNoInteractions(mockSecuserroleDao, mockSecObjPrivilegeDao);
        }

        @Test
        void shouldSkipAllReads_forEmptyPatientList() {
            assertThat(securityInfoManager.hasDemographicReadPrivileges(mockLoggedInInfo, List.of())).isTrue();
            assertThat(securityInfoManager.getReadableDemographicIds(mockLoggedInInfo, List.of())).isEmpty();
            verifyNoInteractions(mockSecuserroleDao, mockSecObjPrivilegeDao);
        }

        @Test
        void shouldFailClosed_whenBulkPrivilegeReadFails() {
            when(mockSecObjPrivilegeDao.findByObjectNames(any())).thenThrow(new IllegalStateException("unavailable"));
            assertThat(securityInfoManager.hasDemographicReadPrivileges(mockLoggedInInfo, List.of(1))).isFalse();
        }

        @Test
        void shouldPropagatePolicyStoreFailure_forSyncPrivilegeChecks() {
            var unavailable = new IllegalStateException("Policy store unavailable");
            when(mockSecObjPrivilegeDao.findByObjectNames(any())).thenThrow(unavailable);

            assertThatThrownBy(() -> securityInfoManager.hasPrivilegeReadOnlyOrThrow(
                    mockLoggedInInfo, "_demographic", SecurityInfoManager.READ, "1")).isSameAs(unavailable);
        }

        @Test
        void shouldPropagatePatientDirective_whenBulkPrivilegeReadThrowsDirective() {
            var directive = new PatientDirectiveException("restricted");
            when(mockSecObjPrivilegeDao.findByObjectNames(any())).thenThrow(directive);
            assertThatThrownBy(() -> securityInfoManager.hasDemographicReadPrivileges(mockLoggedInInfo, List.of(1)))
                    .isSameAs(directive);
        }
    }

    @Test
    void shouldEnforcePatientDenialAcrossReferralAndConsultationGrants() {
        for (String denied : List.of("_con", "_ereferral")) {
            String granted = "_con".equals(denied) ? "_ereferral" : "_con";
            stubRows(createPrivilege(ROLE_DOCTOR, granted, "x", 0),
                    createPrivilege(ROLE_DOCTOR, denied + "$42", "o", 0));
            assertThat(SmartPrivileges.hasEReferralReadAccessReadOnly(securityInfoManager, mockLoggedInInfo, 42)).isFalse();
            assertThat(SmartPrivileges.hasEReferralReadAccess(securityInfoManager, mockLoggedInInfo, 42)).isFalse();
            assertThat(SmartPrivileges.hasEReferralWriteAccess(securityInfoManager, mockLoggedInInfo, 42)).isFalse();
            assertThat(SmartPrivileges.hasEReferralWriteAccess(securityInfoManager, mockLoggedInInfo, 43)).isTrue();
        }
    }

    /**
     * Issue #5890: Merge Records leaves a merged-away chart readable but not writable through an
     * {@code _all / _eChart$<chart> / |or|} row, which the modern chart's {@code _eChart} checks now honour.
     */
    @Nested
    @DisplayName("Merged-away chart read-only row")
    class MergedChartReadOnly {



        @Test
        void shouldRefuseChartWrite_whenEveryoneIsReadOnlyOnThatChart() {
            stubRows(createPrivilege(ROLE_DOCTOR, "_eChart", "x", 0), createPrivilege("_all", "_eChart$42", "|or|", 0));

            assertThat(securityInfoManager.hasPrivilege(mockLoggedInInfo, "_eChart", "w", "42")).isFalse();
            assertThat(securityInfoManager.hasPrivilege(mockLoggedInInfo, "_eChart", "u", "42")).isFalse();
            assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_eChart", "w", "42")).isFalse();
        }

        @Test
        void shouldKeepChartReadable_whenEveryoneIsReadOnlyOnThatChart() {
            stubRows(createPrivilege(ROLE_DOCTOR, "_eChart", "x", 0), createPrivilege("_all", "_eChart$42", "|or|", 0));

            assertThat(securityInfoManager.hasPrivilege(mockLoggedInInfo, "_eChart", "r", "42")).isTrue();
        }

        @Test
        void shouldLeaveOtherChartsWritable_whenOneChartIsReadOnly() {
            stubRows(createPrivilege(ROLE_DOCTOR, "_eChart", "x", 0), createPrivilege("_all", "_eChart$42", "|or|", 0));

            assertThat(securityInfoManager.hasPrivilege(mockLoggedInInfo, "_eChart", "w", "43")).isTrue();
            assertThat(securityInfoManager.hasPrivilege(mockLoggedInInfo, "_eChart", "w", null)).isTrue();
        }

        @Test
        void shouldNotGrantAnything_whenEveryoneRowAllowsWrite() {
            stubRows(createPrivilege(ROLE_DOCTOR, "_eChart", "r", 0), createPrivilege("_all", "_eChart$42", "|w|", 0));

            assertThat(securityInfoManager.hasPrivilege(mockLoggedInInfo, "_eChart", "w", "42")).isFalse();
        }

        @Test
        void shouldPreserveRolePermission_whenEveryoneHasReadAndDelete() {
            var everyone = createPrivilege("_all", "_eChart$42", "|r|d|", 0);
            stubRows(createPrivilege(ROLE_DOCTOR, "_eChart", "x", 0), everyone);
            assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_eChart", "w", "42")).isTrue();
            assertThat(securityInfoManager.hasPrivilege(mockLoggedInInfo, "_eChart", "d", "42")).isTrue();

            stubRows(createPrivilege(ROLE_DOCTOR, "_eChart", "r", 0), everyone);
            assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_eChart", "d", "42")).isFalse();
        }

        @Test
        void shouldKeepExistingAccess_whenEveryoneHasAdditionalRights() {
            stubRows(createPrivilege(ROLE_DOCTOR, "_eChart", "x", 0), createPrivilege("_all", "_eChart$42", "|ow|", 0));
            assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_eChart", "w", "42")).isTrue();

            stubRows(createPrivilege(ROLE_DOCTOR, "_eChart", "x", 0), createPrivilege("_all", "_eChart$42", "|ou|", 0));
            assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_eChart", "u", "42")).isTrue();

            stubRows(createPrivilege(ROLE_DOCTOR, "_eChart", "x", 0), createPrivilege("_all", "_eChart$42", "|d|", 0));
            assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_eChart", "w", "42")).isTrue();
        }

        @Test
        void shouldDenyChartMutation_whenThePatientPrivilegeReaderReturnsIncompleteRows() {
            try (var policy = mockStatic(OscarRoleObjectPrivilege.class)) {
                policy.when(() -> OscarRoleObjectPrivilege.getPrivilegeProp("_eChart$42"))
                        .thenReturn(null)
                        .thenReturn(new Vector<>());

                assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_eChart", "w", "42")).isFalse();
                assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_eChart", "u", "42")).isFalse();
                policy.verify(() -> OscarRoleObjectPrivilege.getPrivilegeProp("_eChart"), never());
            }
        }
    }

    @Nested
    @DisplayName("NORIGHTS precedence, canonical patient IDs, and role normalization")
    class HardenedPrecedenceAndNormalizationTests {

        private void stubRows(SecObjPrivilege... rows) {
            doAnswer(invocation -> {
                Collection<String> names = invocation.getArgument(0);
                return Arrays.stream(rows)
                        .filter(row -> names.stream().anyMatch(n -> n.equalsIgnoreCase(row.getId().getObjectName().stripTrailing())))
                        .toList();
            }).when(mockSecObjPrivilegeDao).findByObjectNames(any());
        }

        @Test
        @DisplayName("should enforce general per-provider NORIGHTS at default priority 0 without locking session")
        void shouldDenyGeneralAccess_whenProviderHasDefaultPriorityZeroNoRights() {
            stubRows(
                    createPrivilege(ROLE_DOCTOR, TEST_OBJECT_NAME, "x", 0),
                    createPrivilege(TEST_PROVIDER_NO, TEST_OBJECT_NAME, "o", 0));

            assertThat(securityInfoManager.hasPrivilege(mockLoggedInInfo, TEST_OBJECT_NAME, "r", (String) null)).isFalse();
            assertThat(securityInfoManager.hasPrivilege(mockLoggedInInfo, TEST_OBJECT_NAME, "w", (String) null)).isFalse();
            verify(mockSession, never()).setAttribute("accountLocked", true);
        }

        @Test
        @DisplayName("should enforce priority-0 per-provider patient lockout over priority-1 role grant")
        void shouldDenyPatientAccess_whenProviderPriorityZeroLockoutConflictsWithPriorityOneRole() {
            String demoObj = "_demographic$42";
            stubRows(
                    createPrivilege(ROLE_DOCTOR, "_demographic", "x", 0),
                    createPrivilege(ROLE_DOCTOR, demoObj, "x", 1),
                    createPrivilege(TEST_PROVIDER_NO, demoObj, "o", 0));

            assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_demographic", "r", "42")).isFalse();
            assertThat(securityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 42)).isFalse();
            assertThat(securityInfoManager.hasPrivilege(mockLoggedInInfo, "_demographic", "r", "42")).isFalse();
            verify(mockSession).setAttribute("accountLocked", true);
        }

        @Test
        @DisplayName("should deterministically deny equal positive-priority role tie regardless of DB row order")
        void shouldDenyDeterministically_whenEqualPositivePriorityRolesConflict() {
            when(mockSecuserroleDao.findActiveByProviderNo(TEST_PROVIDER_NO))
                    .thenReturn(List.of(createRole(TEST_PROVIDER_NO, ROLE_DOCTOR), createRole(TEST_PROVIDER_NO, "restricted")));

            stubRows(
                    createPrivilege(ROLE_DOCTOR, TEST_OBJECT_NAME, "x", 1),
                    createPrivilege("restricted", TEST_OBJECT_NAME, "o", 1));
            assertThat(securityInfoManager.hasPrivilege(mockLoggedInInfo, TEST_OBJECT_NAME, "r", (String) null)).isFalse();

            stubRows(
                    createPrivilege("restricted", TEST_OBJECT_NAME, "o", 1),
                    createPrivilege(ROLE_DOCTOR, TEST_OBJECT_NAME, "x", 1));
            assertThat(securityInfoManager.hasPrivilege(mockLoggedInInfo, TEST_OBJECT_NAME, "r", (String) null)).isFalse();
        }

        @Test
        @DisplayName("should enforce _all NORIGHTS in both evaluatePrivilege and isAllowedAccessToPatientRecord")
        void shouldEnforceAllNoRights_inEvaluatePrivilegeAndPatientRecordAccess() {
            stubRows(
                    createPrivilege(ROLE_DOCTOR, TEST_OBJECT_NAME, "x", 0),
                    createPrivilege("_all", TEST_OBJECT_NAME, "o", 0),
                    createPrivilege(ROLE_DOCTOR, "_demographic", "x", 0),
                    createPrivilege(ROLE_DOCTOR, "_eChart$42", "x", 0),
                    createPrivilege("_all", "_demographic$42", "o", 0));

            assertThat(securityInfoManager.hasPrivilege(mockLoggedInInfo, TEST_OBJECT_NAME, "r", (String) null)).isFalse();
            assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_demographic", "r", "42")).isFalse();
            assertThat(securityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 42)).isFalse();
            // Ordinary chart with zero _demographic$N and zero _eChart$N rows must remain ALLOWED when general grant exists.
            assertThat(securityInfoManager.hasPrivilege(mockLoggedInInfo, "_demographic", "r", "999")).isTrue();
            assertThat(securityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 999)).isTrue();
        }

        @Test
        @DisplayName("should refuse the section but keep _admin for a clinician-admin when doctor holds o and admin holds x at priority 0")
        void shouldRefuseSectionButKeepAdmin_whenDoctorOAndAdminXAtZero() {
            when(mockSecuserroleDao.findActiveByProviderNo(TEST_PROVIDER_NO))
                    .thenReturn(List.of(createRole(TEST_PROVIDER_NO, ROLE_DOCTOR), createRole(TEST_PROVIDER_NO, ROLE_ADMIN)));
            stubRows(
                    createPrivilege(ROLE_ADMIN, "_admin", "x", 0),
                    createPrivilege(ROLE_ADMIN, "_admin.reporting", "x", 0),
                    createPrivilege(ROLE_DOCTOR, "_admin.reporting", "o", 0));

            // The seeded ON/BC rows: at equal priority the doctor's "o" wins on the section object
            // (#6955); the gate's _admin alternative still admits this login, and a refusal on a
            // general object never marks the session locked.
            assertThat(securityInfoManager.hasPrivilege(mockLoggedInInfo, "_admin.reporting", "w", (String) null)).isFalse();
            assertThat(securityInfoManager.hasPrivilege(mockLoggedInInfo, "_admin,_admin.reporting", "w", (String) null)).isTrue();
            verify(mockSession, never()).setAttribute("accountLocked", true);
        }

        @Test
        @DisplayName("should fail closed on non-canonical demographicNo aliases and comma-injected values")
        void shouldFailClosed_forNonCanonicalDemographicNoAliasesAndCommas() {
            stubRows(
                    createPrivilege(ROLE_DOCTOR, "_demographic", "x", 0),
                    createPrivilege(ROLE_DOCTOR, "_demographic$123", "o", 0));

            assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_demographic", "r", "00123")).isFalse();
            assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_demographic", "r", "+123")).isFalse();
            assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_demographic", "r", " 123")).isFalse();
            assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_demographic", "r", "123 ")).isFalse();
            assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_demographic", "r", "0")).isFalse();
            assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_demographic", "r", "-1")).isFalse();
            assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_demographic", "r", "123,_demographic")).isFalse();
            assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_demographic", "r", "123")).isFalse();
        }

        @Test
        @DisplayName("should enforce patient lockouts when stored roleUserGroup has mixed case or padding")
        void shouldEnforcePatientLockouts_whenStoredRoleUserGroupIsMixedCaseOrPadded() {
            stubRows(
                    createPrivilege(ROLE_DOCTOR, "_demographic", "x", 0),
                    createPrivilege("  Doctor  ", "_demographic$42", "o", 0),
                    createPrivilege("DOCTOR", "_eChart$43", "o", 0));

            assertThat(securityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 42)).isFalse();
            assertThat(securityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 43)).isFalse();
            assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_demographic", "r", "42")).isFalse();
        }

        @Test
        @DisplayName("should fail closed on blank object or privilege, NORIGHTS queries, and invalid patient IDs")
        void shouldFailClosed_forBlankInputsNoRightsQueriesAndInvalidPatientIds() {
            stubRows(
                    createPrivilege(ROLE_DOCTOR, "_objA", "o", 0),
                    createPrivilege(ROLE_DOCTOR, "_objB", "x", 0),
                    createPrivilege(ROLE_DOCTOR, "_objB$42", "x", 0),
                    createPrivilege(ROLE_DOCTOR, "_objC", "x", 0));

            assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "", "r", null)).isFalse();
            assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_objB", "", null)).isFalse();
            assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_objB", "o", "42")).isFalse();
            assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_objB", "o", null)).isFalse();
            assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_objB", "r", "")).isTrue();
            assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_objA, ,_objB", "r", "42")).isTrue();
            assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_objA,_missing", "r", "42")).isFalse();
            assertThat(securityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, null)).isFalse();
            assertThat(securityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 0)).isFalse();
            assertThat(securityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, -5)).isFalse();
        }

        @Test
        @DisplayName("should fail closed when general or patient privilege vectors are null or incomplete")
        void shouldFailClosed_whenPrivilegeVectorsAreNullOrIncomplete() {
            when(mockSecuserroleDao.findActiveByProviderNo(TEST_PROVIDER_NO))
                    .thenReturn(List.of(createRole(TEST_PROVIDER_NO, "   "), createRole(TEST_PROVIDER_NO, ROLE_DOCTOR)));
            try (var policy = mockStatic(OscarRoleObjectPrivilege.class)) {
                policy.when(() -> OscarRoleObjectPrivilege.asciiLowerCase(any())).thenCallRealMethod();
                policy.when(() -> OscarRoleObjectPrivilege.normalizeRole(any())).thenCallRealMethod();
                policy.when(() -> OscarRoleObjectPrivilege.canonicalizePositiveDemographicNo(any())).thenCallRealMethod();
                policy.when(() -> OscarRoleObjectPrivilege.getPrivilegeProp("_demographic")).thenReturn(null).thenReturn(new Vector<>());
                policy.when(() -> OscarRoleObjectPrivilege.getPrivilegeProp("_demographic$99"))
                        .thenReturn(null).thenReturn(new Vector<>())
                        .thenReturn(null).thenReturn(new Vector<>());

                assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_demographic", "r", null)).isFalse();
                assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_demographic", "r", null)).isFalse();
                assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_demographic", "r", "99")).isFalse();
                assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_demographic", "r", "99")).isFalse();
                assertThat(securityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 99)).isFalse();
                assertThat(securityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 99)).isFalse();
            }
        }

        @Test
        @DisplayName("should lock session when locked-out provider attempts write on merged read-only chart")
        void shouldLockSession_whenLockedOutProviderWritesToMergedReadOnlyChart() {
            stubRows(
                    createPrivilege(ROLE_DOCTOR, "_eChart", "x", 0),
                    createPrivilege("_all", "_eChart$44", "|or|", 0),
                    createPrivilege(TEST_PROVIDER_NO, "_eChart$44", "o", 0));

            assertThat(securityInfoManager.hasPrivilege(mockLoggedInInfo, "_eChart", "w", "44")).isFalse();
            verify(mockSession).setAttribute("accountLocked", true);
        }

        @Test
        @DisplayName("should trim objectName before patient suffix lookup so whitespace-padded object names enforce lockouts")
        void shouldEnforcePatientLockout_whenObjectNameHasSurroundingWhitespace() {
            stubRows(
                    createPrivilege(ROLE_DOCTOR, "_demographic", "x", 0),
                    createPrivilege(ROLE_DOCTOR, "_demographic$42", "o", 0));

            assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, " _demographic ", "r", "42")).isFalse();
            assertThat(securityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, " _demographic ", "r", "999")).isTrue();
        }
    }
}
