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

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Derives the portal permissions a logged-in provider actually holds.
 *
 * <p>This is the intended sole builder of a request's portal identity: the permissions sent to the
 * portal come from {@link SecurityInfoManager} rather than from whatever the calling code chose to
 * claim. {@link PatientPortalStaffContext} rejects malformed and unknown permission names, but it
 * cannot prove that a provider actually holds a recognized permission; this resolver can.
 *
 * <p>The temptation this class exists to remove is a caller writing {@code Set.of(every
 * constant)} because it is convenient — which compiles, works, and silently makes the portal's
 * per-action authorization decorative. Actions still gate themselves with their own {@code
 * hasPrivilege} check; this decides what the portal is told, and the two must not drift.
 *
 * <p>Each CARLOS security object maps to exactly one portal permission:
 *
 * <ul>
 *   <li>{@code _portal.invite} → {@code portal.invite.manage}
 *   <li>{@code _portal.account} → {@code portal.account.manage}
 *   <li>{@code _portal.account.unlock} → {@code portal.account.unlock}
 *   <li>{@code _portal.secret} → {@code portal.secret.manage}
 *   <li>{@code _portal.contact.review} → {@code portal.contact.review}
 *   <li>{@code _admin} → {@code portal.email.audit.read}
 *   <li>{@code _portal.booking_prompt} → {@code portal.booking_prompt.manage}
 *   <li>{@code _portal.payment_request} → {@code portal.payment.manage}
 * </ul>
 *
 * <p><b>The portal's permissions are resource-scoped, not level-scoped.</b> One permission gates
 * both the read and the mutations on a resource there — {@code portal.invite.manage} authorises
 * listing invitations as well as creating and revoking them — so a provider who may only read still
 * has to be sent a permission whose name says "manage". CARLOS's own {@code hasPrivilege} check is
 * what keeps a read-only provider from reaching a mutating route; the header cannot express the
 * distinction because the portal has no vocabulary for it. The privilege level is therefore read at
 * {@code "r"} deliberately, and this is the reason.
 *
 * <p>What the caller <em>can</em> control is scope: {@link #resolve(LoggedInInfo, Set)} takes the
 * objects the current call actually needs, so a panel read no longer asserts
 * {@code portal.secret.manage} on the provider's behalf merely because they hold that object.
 *
 * @since 2026-08-19
 */
public class PortalStaffContextResolver {

    public static final String OBJECT_INVITE = "_portal.invite";
    public static final String OBJECT_ACCOUNT = "_portal.account";
    public static final String OBJECT_ACCOUNT_UNLOCK = "_portal.account.unlock";
    public static final String OBJECT_SECRET = "_portal.secret";
    public static final String OBJECT_CONTACT_REVIEW = "_portal.contact.review";

    /** Clinic-wide email history is an administrator READ operation. */
    public static final String OBJECT_EMAIL_AUDIT = "_admin";
    public static final String OBJECT_BOOKING_PROMPT = "_portal.booking_prompt";
    /** Asking a patient to pay through the portal; the action also needs {@code _billing} write. */
    public static final String OBJECT_PAYMENT_REQUEST = "_portal.payment_request";
    /** Asking a patient to send the clinic something (mycarlos-send/1). */
    public static final String OBJECT_UPLOAD_REQUEST = "_portal.upload_request";
    /**
     * The myCarlos device approval object. Resolved like the others (on READ); the only caller, a staff device removal,
     * has already required WRITE on it for the patient before asking for the portal permission.
     */
    public static final String OBJECT_MYCARLOS_DEVICE = "_portal.mycarlos.device_approval";

    private static final Map<String, String> PERMISSION_BY_OBJECT =
            Map.of(
                    OBJECT_INVITE,
                    PatientPortalStaffContext.PERMISSION_INVITE_MANAGE,
                    OBJECT_ACCOUNT,
                    PatientPortalStaffContext.PERMISSION_ACCOUNT_MANAGE,
                    OBJECT_ACCOUNT_UNLOCK,
                    PatientPortalStaffContext.PERMISSION_ACCOUNT_UNLOCK,
                    OBJECT_SECRET,
                    PatientPortalStaffContext.PERMISSION_SECRET_MANAGE,
                    OBJECT_CONTACT_REVIEW,
                    PatientPortalStaffContext.PERMISSION_CONTACT_REVIEW,
                    OBJECT_EMAIL_AUDIT,
                    PatientPortalStaffContext.PERMISSION_EMAIL_AUDIT_READ,
                    OBJECT_BOOKING_PROMPT,
                    PatientPortalStaffContext.PERMISSION_BOOKING_PROMPT_MANAGE,
                    OBJECT_PAYMENT_REQUEST,
                    PatientPortalStaffContext.PERMISSION_PAYMENT_MANAGE,
                    OBJECT_UPLOAD_REQUEST,
                    PatientPortalStaffContext.PERMISSION_UPLOAD_REQUEST_MANAGE,
                    OBJECT_MYCARLOS_DEVICE,
                    PatientPortalStaffContext.PERMISSION_MYCARLOS_DEVICE_MANAGE);

    private static final String NO_PRIVILEGE = "missing required sec object (%s r)";
    private static final String OR_READ = " r or ";
    private static final String NO_SCOPE = "a patient portal permission scope is required";
    private static final String UNSUPPORTED_OBJECT =
            "portal permission scope contains an unsupported security object";
    private static final String MISSING_SECURITY_MANAGER =
            "a security manager is required to resolve portal permissions";

    private final SecurityInfoManager securityInfoManager;

    public PortalStaffContextResolver(SecurityInfoManager securityInfoManager) {
        if (securityInfoManager == null) {
            throw new PortalRequestPreparationException(MISSING_SECURITY_MANAGER);
        }
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Builds the portal identity for the logged-in provider, limited to the objects a call needs.
     *
     * <p>The provider number is used as {@code providerId} because the portal retains it as the
     * permanent record of who acted, so it must be the durable CARLOS identifier rather than a
     * display name or a session key.
     *
     * <p>Scoping matters because the portal authorises on this assertion alone. Sending every
     * permission a provider happens to hold makes a read of the demographic panel arrive at the
     * portal carrying authority to reveal message passphrases, which no part of that request needs.
     *
     * @param loggedInInfo the authenticated CARLOS session
     * @param objects the portal security objects this call depends on
     * @return a context carrying only the permissions this provider holds among {@code objects}
     * @throws SecurityException if the provider holds none of them. Sending an empty permission set
     *     would be rejected by the portal as a malformed identity and logged there as an
     *     authentication failure, which reads as a CARLOS misconfiguration rather than as the
     *     authorization refusal it is.
     */
    public PatientPortalStaffContext resolve(LoggedInInfo loggedInInfo, Set<String> objects) {
        return resolve(loggedInInfo, objects, null);
    }

    /** Patient-specific overrides must be evaluated before claiming portal permissions. */
    public PatientPortalStaffContext resolveForPatient(
            LoggedInInfo loggedInInfo, Set<String> objects, int demographicNo) {
        if (demographicNo <= 0) {
            throw new PortalRequestPreparationException("a patient must be selected");
        }
        return resolve(loggedInInfo, objects, String.valueOf(demographicNo));
    }

    private PatientPortalStaffContext resolve(
            LoggedInInfo loggedInInfo, Set<String> objects, String demographicNo) {
        if (loggedInInfo == null) {
            throw new PortalRequestPreparationException("an authenticated session is required");
        }
        validateScope(objects);
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        Set<String> granted = new LinkedHashSet<>();
        for (String object : objects) {
            if (securityInfoManager.hasPrivilege(
                    loggedInInfo, object, SecurityInfoManager.READ, demographicNo)) {
                granted.add(PERMISSION_BY_OBJECT.get(object));
            }
        }
        if (granted.isEmpty()) {
            // Sorted so the message does not depend on the caller's set iteration order.
            throw new SecurityException(String.format(
                    Locale.ROOT, NO_PRIVILEGE, String.join(OR_READ, new TreeSet<>(objects))));
        }
        return new PatientPortalStaffContext(providerNo, displayName(loggedInInfo), granted);
    }

    /** A typo must fail locally rather than silently narrowing the signed assertion. */
    private static void validateScope(Set<String> objects) {
        if (objects == null || objects.isEmpty()) {
            throw new PortalRequestPreparationException(NO_SCOPE);
        }
        for (String object : objects) {
            if (object == null || !PERMISSION_BY_OBJECT.containsKey(object)) {
                throw new PortalRequestPreparationException(UNSUPPORTED_OBJECT);
            }
        }
    }

    /**
     * Falls back to the provider number when no name is on the session.
     *
     * <p>The portal requires a non-blank display name and records it against the action. A blank one
     * would be rejected as a malformed identity, so a provider with an incomplete record must still
     * be able to act — attributed by number rather than not at all.
     */
    private static String displayName(LoggedInInfo loggedInInfo) {
        if (loggedInInfo.getLoggedInProvider() == null) {
            return loggedInInfo.getLoggedInProviderNo();
        }
        // getFormattedName() prints missing names as "null", so check the parts, not its result.
        Provider provider = loggedInInfo.getLoggedInProvider();
        if (isBlank(provider.getLastName()) || isBlank(provider.getFirstName())) {
            return loggedInInfo.getLoggedInProviderNo();
        }
        return provider.getFormattedName();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
