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
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The one place a portal identity is built from real CARLOS privileges.
 *
 * <p>{@link PatientPortalStaffContext} documents that its permissions must reflect what the provider
 * actually holds, and cannot enforce it — any caller can pass any set. These tests pin the class
 * that can, because a resolver that quietly granted everything would leave the portal's per-action
 * authorization decorative while every other test in the package still passed.
 */
@Tag("unit")
@Tag("patient-portal")
@DisplayName("PortalStaffContextResolver")
class PortalStaffContextResolverUnitTest {

    private static final String PROVIDER_NO = "999998";

    private SecurityInfoManager securityInfoManager;
    private LoggedInInfo loggedInInfo;
    private PortalStaffContextResolver resolver;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        loggedInInfo = mock(LoggedInInfo.class);
        // A real Provider, so the name comes from getFormattedName() as it does in production.
        Provider provider = new Provider(PROVIDER_NO);
        provider.setLastName("Example");
        provider.setFirstName("Dana");
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);
        when(loggedInInfo.getLoggedInProvider()).thenReturn(provider);
        resolver = new PortalStaffContextResolver(securityInfoManager);
    }

    private void grant(String... objects) {
        when(securityInfoManager.hasPrivilege(any(), any(), any(), isNull())).thenReturn(false);
        for (String object : objects) {
            when(securityInfoManager.hasPrivilege(
                            any(), eq(object), eq(SecurityInfoManager.READ), isNull()))
                    .thenReturn(true);
        }
    }

    /** Every portal object, so these tests exercise the privilege reads rather than the scope. */
    private static final Set<String> ALL_OBJECTS =
            Set.of(
                    PortalStaffContextResolver.OBJECT_INVITE,
                    PortalStaffContextResolver.OBJECT_ACCOUNT,
                    PortalStaffContextResolver.OBJECT_ACCOUNT_UNLOCK,
                    PortalStaffContextResolver.OBJECT_SECRET,
                    PortalStaffContextResolver.OBJECT_CONTACT_REVIEW,
                    PortalStaffContextResolver.OBJECT_BOOKING_PROMPT);

    @Test
    @DisplayName("should reject a missing security manager at construction")
    void shouldThrow_whenSecurityManagerIsMissing() {
        assertThatThrownBy(() -> new PortalStaffContextResolver(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("security manager");
    }

    @Test
    @DisplayName("should grant only the permission behind the object the provider holds")
    void shouldGrantOnePermission_whenProviderHoldsOneObject() {
        grant(PortalStaffContextResolver.OBJECT_INVITE);

        PatientPortalStaffContext staff = resolver.resolve(loggedInInfo, ALL_OBJECTS);

        assertThat(staff.permissions())
                .containsExactly(PatientPortalStaffContext.PERMISSION_INVITE_MANAGE);
        assertThat(staff.sortedPermissions()).containsExactly("portal.invite.manage");
    }

    /**
     * The failure this class exists to prevent: a caller hardcoding the full permission set. If the
     * resolver ever grants a permission whose object the provider lacks, the portal's authorization
     * is being told something untrue and this assertion is the only thing that notices.
     */
    @Test
    @DisplayName("should never grant a permission whose object the provider lacks")
    void shouldWithholdPermissions_whenProviderLacksTheirObjects() {
        grant(PortalStaffContextResolver.OBJECT_INVITE, PortalStaffContextResolver.OBJECT_ACCOUNT);

        PatientPortalStaffContext staff = resolver.resolve(loggedInInfo, ALL_OBJECTS);

        assertThat(staff.permissions())
                .containsExactlyInAnyOrder(
                        PatientPortalStaffContext.PERMISSION_INVITE_MANAGE,
                        PatientPortalStaffContext.PERMISSION_ACCOUNT_MANAGE);
        assertThat(staff.permissions())
                .doesNotContain(
                        PatientPortalStaffContext.PERMISSION_SECRET_MANAGE,
                        PatientPortalStaffContext.PERMISSION_ACCOUNT_UNLOCK,
                        PatientPortalStaffContext.PERMISSION_CONTACT_REVIEW);
    }

    @Test
    @DisplayName("should grant myCarlos device management only behind its own object")
    void shouldGrantDeviceManagement_whenProviderHoldsTheDeviceApprovalObject() {
        grant(PortalStaffContextResolver.OBJECT_MYCARLOS_DEVICE, PortalStaffContextResolver.OBJECT_ACCOUNT);

        PatientPortalStaffContext staff = resolver.resolve(loggedInInfo,
                Set.of(PortalStaffContextResolver.OBJECT_MYCARLOS_DEVICE));

        assertThat(staff.sortedPermissions()).containsExactly("portal.mycarlos.device.manage");
    }

    @Test
    @DisplayName("should treat unlock as separate from general account management")
    void shouldWithholdUnlock_whenProviderHoldsOnlyAccountManagement() {
        grant(PortalStaffContextResolver.OBJECT_ACCOUNT);

        PatientPortalStaffContext staff = resolver.resolve(loggedInInfo, ALL_OBJECTS);

        assertThat(staff.permissions())
                .containsExactly(PatientPortalStaffContext.PERMISSION_ACCOUNT_MANAGE);
        assertThat(staff.permissions())
                .doesNotContain(PatientPortalStaffContext.PERMISSION_ACCOUNT_UNLOCK);
    }

    @Test
    @DisplayName("should grant every permission to a provider holding every object")
    void shouldGrantAllPermissions_whenProviderHoldsEveryObject() {
        grant(
                PortalStaffContextResolver.OBJECT_INVITE,
                PortalStaffContextResolver.OBJECT_ACCOUNT,
                PortalStaffContextResolver.OBJECT_ACCOUNT_UNLOCK,
                PortalStaffContextResolver.OBJECT_SECRET,
                PortalStaffContextResolver.OBJECT_CONTACT_REVIEW,
                PortalStaffContextResolver.OBJECT_BOOKING_PROMPT);

        PatientPortalStaffContext staff = resolver.resolve(loggedInInfo, ALL_OBJECTS);

        assertThat(staff.permissions()).hasSize(6);
    }

    /**
     * An empty permission set would be rejected by the portal as a malformed identity and recorded
     * there as an authentication failure, which reads as CARLOS being misconfigured rather than as
     * the authorization refusal it actually is.
     */
    @Test
    @DisplayName("should refuse to build an identity for a provider holding no portal object")
    void shouldThrow_whenProviderHoldsNoPortalPrivilege() {
        grant();

        assertThatThrownBy(() -> resolver.resolve(loggedInInfo, ALL_OBJECTS))
                .isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> resolver.resolve(loggedInInfo, Set.of(
                        PortalStaffContextResolver.OBJECT_INVITE, PortalStaffContextResolver.OBJECT_ACCOUNT)))
                .hasMessage("missing required sec object (_portal.account r or _portal.invite r)");
    }

    @Test
    @DisplayName("should identify the provider by their durable provider number")
    void shouldUseProviderNumber_asThePortalIdentity() {
        grant(PortalStaffContextResolver.OBJECT_INVITE);

        PatientPortalStaffContext staff = resolver.resolve(loggedInInfo, ALL_OBJECTS);

        assertThat(staff.providerId()).isEqualTo(PROVIDER_NO);
        assertThat(staff.providerName()).isEqualTo("Example, Dana");
    }

    @Test
    @DisplayName("should fall back to the provider number when no name is on the session")
    void shouldFallBackToProviderNumber_whenNoDisplayNameIsAvailable() {
        when(loggedInInfo.getLoggedInProvider()).thenReturn(null);
        grant(PortalStaffContextResolver.OBJECT_INVITE);

        PatientPortalStaffContext staff = resolver.resolve(loggedInInfo, ALL_OBJECTS);

        assertThat(staff.providerName()).isEqualTo(PROVIDER_NO);
    }

    @Test
    @DisplayName("should fall back to the provider number when the provider record lacks a name")
    void shouldFallBackToProviderNumber_whenTheNameIsIncomplete() {
        // getFormattedName() would render this as "null, Dana" in the portal's audit record.
        loggedInInfo.getLoggedInProvider().setLastName(null);
        grant(PortalStaffContextResolver.OBJECT_INVITE);

        PatientPortalStaffContext staff = resolver.resolve(loggedInInfo, ALL_OBJECTS);

        assertThat(staff.providerName()).isEqualTo(PROVIDER_NO);
    }

    /**
     * Scope, not just privilege. The portal authorises on this header alone, so a panel read must
     * not arrive carrying authority to reveal message passphrases merely because the provider holds
     * that object elsewhere in CARLOS.
     */
    @Test
    @DisplayName("should send only the permissions the call asked for")
    void shouldOmitPermissions_whenTheirObjectIsOutOfScope() {
        grant(
                PortalStaffContextResolver.OBJECT_INVITE,
                PortalStaffContextResolver.OBJECT_SECRET);

        PatientPortalStaffContext staff =
                resolver.resolve(
                        loggedInInfo, Set.of(PortalStaffContextResolver.OBJECT_INVITE));

        assertThat(staff.permissions())
                .containsExactly(PatientPortalStaffContext.PERMISSION_INVITE_MANAGE);
    }

    @Test
    @DisplayName("should reject an empty permission scope")
    void shouldThrow_whenPermissionScopeIsEmpty() {
        assertThatThrownBy(() -> resolver.resolve(loggedInInfo, Set.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("scope");
    }

    @Test
    @DisplayName("should reject unknown objects instead of silently omitting them")
    void shouldThrow_whenPermissionScopeContainsAnUnknownObject() {
        grant(PortalStaffContextResolver.OBJECT_INVITE);

        assertThatThrownBy(
                        () ->
                                resolver.resolve(
                                        loggedInInfo,
                                        Set.of(
                                                PortalStaffContextResolver.OBJECT_INVITE,
                                                "_portal.invite_typo")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("unsupported security object");
    }

    /**
     * The patient-scoped answer is authoritative. {@code SecurityInfoManager} already falls back to the
     * general grant when no rule names this patient, so the resolver must never OR the general answer
     * back in: that would override a rule that denies this patient specifically.
     */
    @Test
    @DisplayName("should honour a rule denying this patient even when the object is granted in general")
    void shouldNotInheritGlobalGrant_overScopedDenial() {
        grant(PortalStaffContextResolver.OBJECT_INVITE);
        // A patient-specific rule denies it: the manager's scoped answer is false.
        when(securityInfoManager.hasPrivilege(any(), eq(PortalStaffContextResolver.OBJECT_INVITE),
                eq(SecurityInfoManager.READ), eq("123"))).thenReturn(false);

        assertThatThrownBy(() -> resolver.resolveForPatient(loggedInInfo,
                Set.of(PortalStaffContextResolver.OBJECT_INVITE), 123))
                .isInstanceOf(SecurityException.class);
    }

    @Test
    @DisplayName("should grant what the manager allows for this patient, including a general grant it falls back to")
    void shouldUseOnlyPermissions_grantedForThatPatient() {
        // The manager falls back to the general grant for invite (no rule names this patient), while a
        // patient-specific rule denies secret: only invite reaches the portal.
        grant(PortalStaffContextResolver.OBJECT_INVITE, PortalStaffContextResolver.OBJECT_SECRET);
        when(securityInfoManager.hasPrivilege(any(), any(), any(), eq("123"))).thenReturn(false);
        when(securityInfoManager.hasPrivilege(any(), eq(PortalStaffContextResolver.OBJECT_INVITE),
                eq(SecurityInfoManager.READ), eq("123"))).thenReturn(true);

        assertThat(resolver.resolveForPatient(loggedInInfo, ALL_OBJECTS, 123).permissions())
                .containsExactly(PatientPortalStaffContext.PERMISSION_INVITE_MANAGE);
    }

    @Test
    @DisplayName("should grant only the booking permission when only booking is allowed for this patient")
    void shouldGrantBookingOnly_whenPatientScopedBookingReadIsAllowed() {
        when(securityInfoManager.hasPrivilege(any(), any(), any(), eq("123"))).thenReturn(false);
        when(securityInfoManager.hasPrivilege(any(), eq(PortalStaffContextResolver.OBJECT_BOOKING_PROMPT),
                eq(SecurityInfoManager.READ), eq("123"))).thenReturn(true);
        PatientPortalStaffContext staff = resolver.resolveForPatient(loggedInInfo,
                Set.of(PortalStaffContextResolver.OBJECT_BOOKING_PROMPT, PortalStaffContextResolver.OBJECT_ACCOUNT), 123);
        assertThat(staff.permissions()).containsExactly(PatientPortalStaffContext.PERMISSION_BOOKING_PROMPT_MANAGE);
    }

    @Test
    @DisplayName("should grant only the payment permission when only the payment object is allowed for this patient")
    void shouldGrantPaymentOnly_whenPatientScopedPaymentReadIsAllowed() {
        when(securityInfoManager.hasPrivilege(any(), any(), any(), eq("123"))).thenReturn(false);
        when(securityInfoManager.hasPrivilege(any(), eq(PortalStaffContextResolver.OBJECT_PAYMENT_REQUEST),
                eq(SecurityInfoManager.READ), eq("123"))).thenReturn(true);

        PatientPortalStaffContext staff = resolver.resolveForPatient(loggedInInfo,
                Set.of(PortalStaffContextResolver.OBJECT_PAYMENT_REQUEST,
                        PortalStaffContextResolver.OBJECT_BOOKING_PROMPT), 123);

        assertThat(staff.permissions()).containsExactly(PatientPortalStaffContext.PERMISSION_PAYMENT_MANAGE);
        assertThat(PortalStaffContextResolver.OBJECT_PAYMENT_REQUEST).isEqualTo("_portal.payment_request");
    }

    @Test
    @DisplayName("should refuse the payment scope for a provider who holds only the booking object")
    void shouldRefusePaymentScope_whenOnlyBookingIsHeld() {
        when(securityInfoManager.hasPrivilege(any(), any(), any(), eq("123"))).thenReturn(false);
        when(securityInfoManager.hasPrivilege(any(), eq(PortalStaffContextResolver.OBJECT_BOOKING_PROMPT),
                eq(SecurityInfoManager.READ), eq("123"))).thenReturn(true);

        assertThatThrownBy(() -> resolver.resolveForPatient(loggedInInfo,
                Set.of(PortalStaffContextResolver.OBJECT_PAYMENT_REQUEST), 123))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_portal.payment_request r)");
    }
}
