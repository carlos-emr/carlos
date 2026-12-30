/**
 * Modifications by CARLOS Contributors, 2026.
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.util;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.Vector;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import jakarta.servlet.ServletContext;
import jakarta.servlet.jsp.PageContext;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.web.context.support.WebApplicationContextUtils;

import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Shared role-and-object privilege loader and evaluator for CARLOS EMR.
 *
 * <p>Provides one deterministic RBAC evaluation contract across {@link SecurityInfoManager},
 * {@code <security:oscarSec>} ({@link io.github.carlos_emr.carlos.login.tld.SecurityTag}),
 * patient-record access checks, and legacy callers:</p>
 * <ul>
 *   <li>Immutable {@link PrivilegeRow} records evaluated per security object so comma-separated
 *       object expressions never suffer {@link Properties} key overwrites or priority inversion.</li>
 *   <li>Consistent role/group normalization ({@code trim().toLowerCase(Locale.ROOT)}) across
 *       stored rows and caller identities.</li>
 *   <li>Deterministic precedence per object:
 *     <ol>
 *       <li>{@code _all} explicit {@code o} ({@code NORIGHTS}) denies every user; {@code _all}
 *           read-only ({@code |or|}) caps rights at {@code r} and never grants rights.</li>
 *       <li>Per-provider explicit {@code o} ({@code roleUserGroup == providerNo}) always denies,
 *           regardless of priority, and cannot be overridden by a lower-specificity role row even
 *           at higher priority.</li>
 *       <li>When any matching row has elevated {@code priority > 0}, only rows at the maximum
 *           priority participate; at equal {@code priority > 0}, bare {@code o} deterministically
 *           overrides grants regardless of database row order.</li>
 *       <li>At default {@code priority == 0}, per-provider grants/caps take precedence over role
 *           rows; on patient-specific objects ({@code object$N}), any matching role {@code o}
 *           denies unless an explicit per-provider row overrides it; on general objects, additive
 *           role membership preserves default clinician+admin grants (e.g. {@code doctor:o}
 *           alongside {@code admin:x} on {@code _admin.*}) while denying single-role {@code o}.</li>
 *     </ol>
 *   </li>
 *   <li>Strict canonical positive integer validation for {@code demographicNo}.</li>
 *   <li>Accurate {@code o<right>} ({@code or}/{@code ow}) and single-character hierarchy
 *       ({@code r < u < w}) matching in {@link #checkRights(String, String)}.</li>
 * </ul>
 */
public class OscarRoleObjectPrivilege {

    /** Global pseudo-role representing every user for restriction rows such as merged-chart locks. */
    public static final String EVERYONE = "_all";

    /** Legacy pseudo-role representing principal-provider save control on legacy encounter views. */
    public static final String PRINCIPAL = "_principal";

    private static PageContext pageContext;
    private static String rights = "r";

    /**
     * Ordered privilege hierarchy: read &lt; update &lt; write.
     * Delete ("d") is intentionally absent — it is an independent privilege that
     * does not imply any of r/u/w and is matched by exact equality instead.
     */
    private static final String PRIVILEGE_HIERARCHY = "ruw";
    /** A stored token of two or more concatenated right letters, as providerPrivilege.jsp saves ticked boxes. */
    private static final Pattern COMPOSITE_RIGHTS = Pattern.compile("[rwud]{2,4}");

    /**
     * Immutable representation of a single {@code secObjPrivilege} database row.
     *
     * @param objectName    String the security object name (e.g. {@code _demographic} or {@code _eChart$42})
     * @param roleUserGroup String the role name, provider number, or {@code _all}
     * @param privilege     String the raw pipe-delimited privilege code (e.g. {@code x}, {@code o}, {@code |or|})
     * @param priority      int the rule priority ({@code 0} default, positive values take precedence)
     * @since 2026-12-05
     */
    public record PrivilegeRow(String objectName, String roleUserGroup, String privilege, int priority) {

        /**
         * Returns the normalized role/user group name ({@code trim().toLowerCase(Locale.ROOT)}).
         *
         * @return String normalized role or provider identifier, never {@code null}
         */
        public String normalizedRole() {
            return normalizeRole(roleUserGroup);
        }

        /**
         * Returns the normalized object name ({@code stripTrailing().toLowerCase(Locale.ROOT)}).
         *
         * @return String normalized security object name, never {@code null}
         */
        public String normalizedObjectName() {
            return normalizeObjectName(objectName);
        }
    }

    private enum RowOutcome {
        ALLOW,
        STOP_DENY,
        NO_MATCH
    }

    /**
     * Converts ASCII uppercase letters ({@code 'A'..'Z'}) to lowercase without performing
     * Unicode case-folding, avoiding non-ASCII confusables (e.g. Kelvin {@code U+212A} or
     * Turkish {@code U+0130}) folding onto ASCII authorization tokens or role names.
     *
     * @param value String raw input, may be {@code null}
     * @return String ASCII-lowercased value, or empty string when {@code null}
     */
    public static String asciiLowerCase(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        StringBuilder sb = null;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c >= 'A' && c <= 'Z') {
                if (sb == null) {
                    sb = new StringBuilder(value.length());
                    sb.append(value, 0, i);
                }
                sb.append((char) (c + ('a' - 'A')));
            } else if (sb != null) {
                sb.append(c);
            }
        }
        return sb == null ? value : sb.toString();
    }

    /**
     * Normalizes a role name, provider number, or group identifier consistently across reads and writes.
     *
     * @param role String the raw role or provider identifier
     * @return String trimmed ASCII-lowercased value, or empty string when {@code null}
     */
    public static String normalizeRole(String role) {
        return role == null ? "" : asciiLowerCase(role.trim());
    }

    /**
     * Normalizes a security object name for case-insensitive and trailing-whitespace-tolerant grouping.
     *
     * @param objectName String the raw security object name
     * @return String trailing-trimmed ASCII-lowercased object name, or empty string when {@code null}
     */
    private static String normalizeObjectName(String objectName) {
        return objectName == null ? "" : asciiLowerCase(objectName.stripTrailing());
    }

    /**
     * Returns whether the given role string denotes one of the legacy synthetic policy pseudo-roles
     * ({@code _all} or {@code _principal}) queried directly by {@code <security:oscarSec>}.
     *
     * @param roleName String the role attribute value
     * @return boolean {@code true} if {@code roleName} is {@code _all} or {@code _principal}
     */
    public static boolean isSyntheticPseudoRole(String roleName) {
        String normalized = normalizeRole(roleName);
        return EVERYONE.equals(normalized) || PRINCIPAL.equals(normalized);
    }

    /**
     * Validates that {@code demographicNo} is already a canonical positive base-10 ASCII integer
     * (no leading zeros, no {@code +}/{@code -} sign, no whitespace, no commas, and within positive
     * 32-bit {@code int} range).
     *
     * @param demographicNo String candidate patient identifier
     * @return String the validated canonical identifier, or {@code null} if non-canonical or invalid
     */
    public static String canonicalizePositiveDemographicNo(String demographicNo) {
        return io.github.carlos_emr.carlos.utility.PatientRecordAccess.canonicalizePositiveDemographicNo(demographicNo);
    }

    /**
     * Checks whether the authenticated provider currently holds any of the exact target roles
     * in the database (active assignments only, trimmed, case-insensitive via {@link Locale#ROOT}).
     *
     * <p>Replaces substring checks such as {@code userrole.indexOf("admin") != -1} and frozen
     * login-time {@code session["userrole"]} lookups.</p>
     *
     * @param securityInfoManager SecurityInfoManager service resolving live active roles
     * @param loggedInInfo        LoggedInInfo authenticated session context
     * @param targetRoles         String... exact role names to match
     * @return boolean {@code true} only if an active DB role matches one of {@code targetRoles} exactly
     */
    public static boolean hasExactActiveRole(SecurityInfoManager securityInfoManager,
                                             LoggedInInfo loggedInInfo,
                                             String... targetRoles) {
        if (securityInfoManager == null || loggedInInfo == null || targetRoles == null || targetRoles.length == 0) {
            return false;
        }
        List<Secuserrole> roles = securityInfoManager.getRoles(loggedInInfo);
        if (roles == null || roles.isEmpty()) {
            return false;
        }
        Set<String> activeNormalized = new LinkedHashSet<>();
        for (Secuserrole role : roles) {
            if (role != null) {
                String normalized = normalizeRole(role.getRoleName());
                if (!normalized.isEmpty()) {
                    activeNormalized.add(normalized);
                }
            }
        }
        for (String target : targetRoles) {
            String normalizedTarget = normalizeRole(target);
            if (!normalizedTarget.isEmpty() && activeNormalized.contains(normalizedTarget)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Resolves non-null active role names for {@code loggedInInfo} via {@link SecurityInfoManager}.
     *
     * @param securityInfoManager SecurityInfoManager service resolving live active roles
     * @param loggedInInfo        LoggedInInfo authenticated session context
     * @return List of active role names (empty when none or unavailable)
     */
    public static List<String> resolveActiveRoleNames(SecurityInfoManager securityInfoManager,
                                                      LoggedInInfo loggedInInfo) {
        if (securityInfoManager == null || loggedInInfo == null) {
            return Collections.emptyList();
        }
        List<Secuserrole> roleRows = securityInfoManager.getRoles(loggedInInfo);
        if (roleRows == null || roleRows.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> names = new ArrayList<>(roleRows.size());
        for (Secuserrole role : roleRows) {
            if (role != null && role.getRoleName() != null) {
                names.add(role.getRoleName());
            }
        }
        return names;
    }

    /**
     * A configured role owns its group even if a legacy provider has the same identifier.
     * Only an active assignment can then match the row, at role priority. Keep unambiguous
     * legacy provider identifiers (including letters and leading zeros) for individual rules.
     *
     * @param security live role catalogue lookup
     * @param providerNo authenticated provider number
     * @return provider group, or the empty string when there is no separate provider group
     */
    public static String providerGroup(SecurityInfoManager security, String providerNo) {
        if (StringUtils.isBlank(providerNo) || providerNo.indexOf(',') >= 0
                || security == null || security.isRoleGroup(providerNo)) {
            return "";
        }
        return providerNo;
    }

    /**
     * Returns the normalized identities a privilege row can name for this login: its provider
     * number and each live active role name, as {@link #normalizeRole(String)} produces them.
     *
     * @param securityInfoManager SecurityInfoManager service resolving live active roles
     * @param loggedInInfo        LoggedInInfo authenticated session context
     * @return Set of normalized caller tokens (empty when none or unavailable)
     */
    public static Set<String> resolveCallerTokens(SecurityInfoManager securityInfoManager,
                                                  LoggedInInfo loggedInInfo) {
        Set<String> tokens = new LinkedHashSet<>();
        if (loggedInInfo == null) {
            return tokens;
        }
        String providerNo = normalizeRole(providerGroup(securityInfoManager, loggedInInfo.getLoggedInProviderNo()));
        if (!providerNo.isEmpty()) {
            tokens.add(providerNo);
        }
        for (String role : resolveActiveRoleNames(securityInfoManager, loggedInInfo)) {
            String normalized = normalizeRole(role);
            if (!normalized.isEmpty()) {
                tokens.add(normalized);
            }
        }
        return tokens;
    }

    /**
     * Returns whether any row applies to the caller: it names {@code _all}, or one of the
     * caller's normalized tokens (provider number or active role).
     *
     * <p>Used where an object has only patient-scoped rows. Rows that name other roles or
     * providers configure the object for them, not for this caller, so they must not turn an
     * otherwise unconfigured object into a denial for everyone else.</p>
     *
     * @param rows         List of privilege rows for one object
     * @param callerTokens Collection of normalized caller tokens
     * @return boolean {@code true} if at least one row applies to the caller
     */
    public static boolean anyRowAppliesToCaller(List<PrivilegeRow> rows, Collection<String> callerTokens) {
        return !rowsAppliedToCaller(rows, callerTokens).isEmpty();
    }

    /**
     * Returns the rows that apply to the caller: those naming {@code _all} or one of the
     * caller's normalized tokens (provider number or active role), in their original order.
     *
     * @param rows         List of privilege rows for one object
     * @param callerTokens Collection of normalized caller tokens
     * @return List of applicable rows (empty when none apply)
     */
    public static List<PrivilegeRow> rowsAppliedToCaller(List<PrivilegeRow> rows, Collection<String> callerTokens) {
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyList();
        }
        List<PrivilegeRow> applicable = new ArrayList<>();
        for (PrivilegeRow row : rows) {
            String role = row.normalizedRole();
            if (EVERYONE.equals(role) || (callerTokens != null && callerTokens.contains(role))) {
                applicable.add(row);
            }
        }
        return applicable;
    }

    /**
     * Returns whether the rows that apply to the caller are only an {@code _all} read-only cap
     * (such as the {@code |or|} written when patient records are merged). Such a cap limits
     * whatever the caller inherits to reading; it does not itself grant or deny read.
     *
     * @param applicableRows rows already filtered by {@link #rowsAppliedToCaller}
     * @return boolean {@code true} if every row is {@code _all} and together they cap at read
     */
    public static boolean isOnlyEveryoneReadOnlyCap(List<PrivilegeRow> applicableRows) {
        return applicableRows != null && !applicableRows.isEmpty()
                && applicableRows.stream().allMatch(row -> EVERYONE.equals(row.normalizedRole()))
                && isReadOnlyForEveryone(applicableRows);
    }

    /**
     * Evaluates a required base security object (fail-closed) plus an optional sub-object override.
     *
     * <p>The caller must always hold {@code privilege} on {@code baseObjectName}. If
     * {@code overrideObjectName} has any configured rows in {@code secObjPrivilege}, the caller
     * must also hold {@code privilege} on {@code overrideObjectName} (fail-closed, honoring
     * {@code o} denies and priority). If no rows exist for the override, the base object decision
     * stands. An otherwise unconfigured override with only a patient-specific {@code _all}
     * read-only cap inherits the base read grant.</p>
     *
     * @param securityInfoManager SecurityInfoManager the authorization manager
     * @param loggedInInfo        LoggedInInfo the authenticated user
     * @param baseObjectName      String mandatory base security object (e.g. {@code _flowsheet})
     * @param overrideObjectName  String optional fine-grained object (e.g. {@code _flowsheet.diab2})
     * @param privilege           String required privilege level ({@code r}, {@code w}, {@code d}, etc.)
     * @param demographicNo       String optional canonical patient ID, or {@code null}
     * @return boolean {@code true} if authorized on the base object and any configured override
     */
    public static boolean hasPrivilegeWithOptionalOverride(SecurityInfoManager securityInfoManager,
                                                           LoggedInInfo loggedInInfo,
                                                           String baseObjectName,
                                                           String overrideObjectName,
                                                           String privilege,
                                                           String demographicNo) {
        return checkWithOptionalOverride(securityInfoManager, loggedInInfo, baseObjectName, overrideObjectName,
                privilege, demographicNo, false);
    }

    /** Discover a chart action without changing the session's account-lock state. */
    public static boolean mayOfferWrite(SecurityInfoManager security, LoggedInInfo login, String baseObject,
                                        String overrideObject, String patient) {
        return checkWithOptionalOverride(security, login, baseObject, overrideObject, SecurityInfoManager.WRITE, patient, true);
    }

    private static boolean checkWithOptionalOverride(SecurityInfoManager securityInfoManager, LoggedInInfo loggedInInfo,
                                                      String baseObjectName, String overrideObjectName, String privilege,
                                                      String demographicNo, boolean readOnly) {
        if (securityInfoManager == null || loggedInInfo == null
                || StringUtils.isBlank(baseObjectName) || StringUtils.isBlank(privilege)) {
            return false;
        }
        boolean hasPatient = demographicNo != null && !demographicNo.isEmpty();
        String patient = hasPatient ? canonicalizePositiveDemographicNo(demographicNo) : null;
        if (hasPatient && patient == null) {
            return false;
        }
        Predicate<String> granted = object -> readOnly
                ? securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, object, privilege, patient)
                : securityInfoManager.hasPrivilege(loggedInInfo, object, privilege, patient);
        if (!granted.test(baseObjectName)) {
            return false;
        }
        return checkOptionalOverride(overrideObjectName, privilege, patient,
                () -> resolveCallerTokens(securityInfoManager, loggedInInfo), granted);
    }

    /**
     * Convenience overload for JSPs that resolves {@link SecurityInfoManager} from {@link SpringUtils}
     * when available. Fails closed whenever a deployed Spring {@link ApplicationContext} is active (or
     * {@code securityInfoManager} is registered) and fails to resolve, restricting legacy
     * {@code fallbackRoleCsv} evaluation strictly to minimal standalone test harnesses without Spring security.
     *
     * @param loggedInInfo       LoggedInInfo authenticated session context
     * @param fallbackRoleCsv    String legacy role CSV used only in standalone non-ApplicationContext test fixtures
     * @param baseObjectName     String mandatory base security object
     * @param overrideObjectName String optional fine-grained override object
     * @param privilege          String required privilege level
     * @param demographicNo      String optional canonical patient ID, or {@code null}
     * @return boolean {@code true} if authorized
     */
    public static boolean hasPrivilegeWithOptionalOverride(LoggedInInfo loggedInInfo,
                                                           String fallbackRoleCsv,
                                                           String baseObjectName,
                                                           String overrideObjectName,
                                                           String privilege,
                                                           String demographicNo) {
        SecurityInfoManager sim = findSecurityInfoManager();
        if (sim != null) {
            return hasPrivilegeWithOptionalOverride(sim, loggedInInfo, baseObjectName,
                    overrideObjectName, privilege, demographicNo);
        }
        if (isLiveRoleResolutionRequired(null)) {
            return false;
        }
        if (StringUtils.isBlank(fallbackRoleCsv) || StringUtils.isBlank(baseObjectName) || StringUtils.isBlank(privilege)) {
            return false;
        }
        boolean hasPatient = demographicNo != null && !demographicNo.isEmpty();
        String patient = hasPatient ? canonicalizePositiveDemographicNo(demographicNo) : null;
        if (hasPatient && patient == null) {
            return false;
        }
        if (!checkStandaloneWithOptionalPatient(baseObjectName.trim(), fallbackRoleCsv, privilege, patient)) {
            return false;
        }
        return checkOptionalOverride(overrideObjectName, privilege, patient,
                () -> parseRoleSet(fallbackRoleCsv),
                object -> checkStandaloneWithOptionalPatient(object, fallbackRoleCsv, privilege, patient));
    }

    private static boolean checkOptionalOverride(String overrideObjectName, String privilege, String patient,
                                                 Supplier<Set<String>> callerTokens,
                                                 Predicate<String> checkPrivilege) {
        if (StringUtils.isBlank(overrideObjectName)) {
            return true;
        }
        String trimmedOverride = overrideObjectName.trim();
        if (!getPrivilegeRows(trimmedOverride).isEmpty()) {
            return checkPrivilege.test(trimmedOverride);
        }
        List<PrivilegeRow> patientRows = patient == null
                ? Collections.emptyList() : getPrivilegeRows(trimmedOverride + "$" + patient);
        // Only rows naming this caller or _all configure the override for this caller. Rows that
        // name only other roles or providers (e.g. nurse:o on _flowsheet.diab2$42) leave it
        // unconfigured, so the base decision stands, as it does when no override rows exist.
        List<PrivilegeRow> applicable = rowsAppliedToCaller(patientRows, callerTokens.get());
        if (applicable.isEmpty()) {
            return true;
        }
        // An _all read-only cap alone (even beside rows for other roles) keeps the inherited read.
        if (isOnlyEveryoneReadOnlyCap(applicable)) {
            return SecurityInfoManager.READ.equals(asciiLowerCase(privilege.trim()));
        }
        return checkPrivilege.test(trimmedOverride);
    }

    private static boolean checkStandaloneWithOptionalPatient(String objectName, String roleCsv,
                                                              String privilege, String canonicalDemoNo) {
        if (canonicalDemoNo != null) {
            String patientObj = objectName + "$" + canonicalDemoNo;
            List<PrivilegeRow> patientRows = getPrivilegeRows(patientObj);
            if (hasEveryoneNoRights(patientRows)) {
                return false;
            }
            if (!"r".equals(asciiLowerCase(privilege.trim())) && isReadOnlyForEveryone(patientRows)) {
                return false;
            }
            Set<String> callerTokens = parseRoleSet(roleCsv);
            boolean matchedCaller = false;
            for (PrivilegeRow row : patientRows) {
                if (!EVERYONE.equals(row.normalizedRole()) && callerTokens.contains(row.normalizedRole())) {
                    matchedCaller = true;
                    break;
                }
            }
            if (matchedCaller) {
                return evaluateRoleCsv(patientRows, patientObj, roleCsv, true, privilege);
            }
        }
        return checkPrivilegeForRoleString(objectName, roleCsv, privilege);
    }

    /**
     * Returns whether the current runtime represents a deployed Spring web/application context
     * (or explicitly defines {@code securityInfoManager}), where failing to resolve
     * {@link SecurityInfoManager} must fail closed rather than falling back to session-derived CSV roles.
     *
     * @param servletContext ServletContext optional servlet context from a JSP {@link PageContext}
     * @return boolean {@code true} when live DB role resolution is mandatory
     */
    public static boolean isLiveRoleResolutionRequired(ServletContext servletContext) {
        org.springframework.beans.factory.BeanFactory factory = SpringUtils.getBeanFactory();
        if (factory instanceof ApplicationContext) {
            return true;
        }
        if (factory != null && factory.containsBean("securityInfoManager")) {
            return true;
        }
        return servletContext != null && WebApplicationContextUtils.getWebApplicationContext(servletContext) != null;
    }

    /**
     * Resolves {@link SecurityInfoManager} from {@link SpringUtils} if a bean factory is active and
     * registers it; returns {@code null} only when absent or resolution throws.
     *
     * @return SecurityInfoManager the Spring bean, or {@code null} when absent
     */
    public static SecurityInfoManager findSecurityInfoManager() {
        try {
            return SpringUtils.getBean(SecurityInfoManager.class);
        } catch (BeansException | NullPointerException | IllegalStateException ex) {
            return null;
        }
    }

    /**
     * Reads independent security objects in bounded batches, retaining priority order and immutable
     * per-row records per object. No result is cached: callers own this snapshot for one bulk
     * authorization operation.
     *
     * @param objectNames Collection of individual object names, without comma-separated expressions
     * @return Map of object name to privilege vector (including immutable {@link PrivilegeRow} list at index 3)
     */
    @SuppressWarnings("unchecked")
    public static Map<String, Vector<Object>> getPrivilegeProps(Collection<String> objectNames) {
        List<String> names = new ArrayList<>(new LinkedHashSet<>(objectNames));
        Map<String, Vector<Object>> results = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        Map<String, Map<String, Integer>> propPriorities = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (String name : names) {
            Vector<Object> vector = new Vector<>();
            vector.add(new Properties());
            vector.add(new Vector<String>());
            vector.add(new ArrayList<String>());
            vector.add(new ArrayList<PrivilegeRow>());
            results.put(name, vector);
            propPriorities.put(name, new HashMap<>());
        }
        if (names.isEmpty()) {
            return results;
        }
        SecObjPrivilegeDao dao = SpringUtils.getBean(SecObjPrivilegeDao.class);
        for (int start = 0; start < names.size(); start += 500) {
            for (SecObjPrivilege row : dao.findByObjectNames(names.subList(start, Math.min(start + 500, names.size())))) {
                String strippedObj = row.getId().getObjectName().stripTrailing();
                Vector<Object> vector = results.get(strippedObj);
                PrivilegeRow privilegeRow = toPrivilegeRow(row);
                recordLegacyProperty((Properties) vector.get(0), propPriorities.get(strippedObj), privilegeRow);
                ((List<String>) vector.get(1)).add(privilegeRow.roleUserGroup());
                ((List<String>) vector.get(2)).add(String.valueOf(privilegeRow.priority()));
                ((List<PrivilegeRow>) vector.get(3)).add(privilegeRow);
            }
        }
        return results;
    }

    /**
     * Loads privilege rows for one or more comma-separated security object names.
     *
     * <p>The returned vector retains indices {@code 0..2} for legacy caller compatibility and stores
     * the authoritative immutable {@code List<PrivilegeRow>} at index {@code 3} so multi-object
     * expressions never collide on {@code roleUserGroup} or invert priority.</p>
     *
     * @param objName String single security object name or comma-separated object list
     * @return Vector containing legacy properties, roles, priorities, and immutable {@link PrivilegeRow} list
     */
    public static Vector<Object> getPrivilegeProp(String objName) {
        Properties prop = new Properties();
        Vector<String> roleInObj = new Vector<>();
        ArrayList<String> priority = new ArrayList<>();
        List<PrivilegeRow> rows = new ArrayList<>();
        Map<String, Integer> bestPriorityByRole = new HashMap<>();

        List<String> objectNames = splitObjectNames(objName);
        if (!objectNames.isEmpty()) {
            SecObjPrivilegeDao dao = SpringUtils.getBean(SecObjPrivilegeDao.class);
            for (SecObjPrivilege s : dao.findByObjectNames(objectNames)) {
                PrivilegeRow row = toPrivilegeRow(s);
                recordLegacyProperty(prop, bestPriorityByRole, row);
                roleInObj.add(row.roleUserGroup());
                priority.add(String.valueOf(row.priority()));
                rows.add(row);
            }
        }

        Vector<Object> ret = new Vector<>();
        ret.add(prop);
        ret.add(roleInObj);
        ret.add(priority);
        ret.add(Collections.unmodifiableList(rows));
        return ret;
    }

    /**
     * Loads immutable {@link PrivilegeRow} records directly for one or more comma-separated object names.
     *
     * @param objName String single object name or comma-separated list of object names
     * @return List of immutable {@link PrivilegeRow} records
     */
    public static List<PrivilegeRow> getPrivilegeRows(String objName) {
        List<String> objectNames = splitObjectNames(objName);
        if (objectNames.isEmpty()) {
            return Collections.emptyList();
        }
        SecObjPrivilegeDao dao = SpringUtils.getBean(SecObjPrivilegeDao.class);
        List<SecObjPrivilege> found = dao.findByObjectNames(objectNames);
        if (found == null || found.isEmpty()) {
            return Collections.emptyList();
        }
        List<PrivilegeRow> rows = new ArrayList<>(found.size());
        for (SecObjPrivilege s : found) {
            rows.add(toPrivilegeRow(s));
        }
        return Collections.unmodifiableList(rows);
    }

    /**
     * Legacy list loader preserved for compatibility; stores normalized legacy properties, role names,
     * priorities, and immutable {@link PrivilegeRow} records.
     *
     * @param objName String single object name or comma-separated list of object names
     * @return ArrayList containing legacy properties, role list, priority list, and {@link PrivilegeRow} list
     */
    public static ArrayList<Object> getPrivilegePropAsArrayList(String objName) {
        Vector<Object> vec = getPrivilegeProp(objName);
        ArrayList<Object> ret = new ArrayList<>(4);
        ret.add(vec.get(0));
        ret.add(new ArrayList<>((Collection<?>) vec.get(1)));
        ret.add(vec.get(2));
        ret.add(vec.get(3));
        return ret;
    }

    /**
     * Extracts immutable {@link PrivilegeRow} records from a privilege vector produced by
     * {@link #getPrivilegeProp(String)}, {@link #getPrivilegeProps(Collection)}, or a legacy
     * 2-/3-element test stub.
     *
     * @param privilegeVec       List privilege vector
     * @param fallbackObjectName String object name used only when reconstructing from legacy 2-/3-element vectors
     * @return List of immutable {@link PrivilegeRow} records, never {@code null}
     */
    @SuppressWarnings("unchecked")
    public static List<PrivilegeRow> extractRows(List<Object> privilegeVec, String fallbackObjectName) {
        if (privilegeVec == null || privilegeVec.size() < 2) {
            return Collections.emptyList();
        }
        if (privilegeVec.size() >= 4 && privilegeVec.get(3) instanceof List<?> rawRows) {
            List<PrivilegeRow> result = new ArrayList<>(rawRows.size());
            for (Object entry : rawRows) {
                if (entry instanceof PrivilegeRow row) {
                    result.add(row);
                }
            }
            return Collections.unmodifiableList(result);
        }
        Properties props = (Properties) privilegeVec.get(0);
        List<String> roles = (List<String>) privilegeVec.get(1);
        List<String> priorities = privilegeVec.size() >= 3 ? (List<String>) privilegeVec.get(2) : null;
        return buildRowsFromLegacy(props, roles, priorities, fallbackObjectName);
    }

    /** Converts one stored grant to the value accepted by {@link #evaluateRows}. */
    public static PrivilegeRow toPrivilegeRow(SecObjPrivilege entity) {
        String obj = entity.getId() != null && entity.getId().getObjectName() != null
                ? entity.getId().getObjectName() : "";
        String role = entity.getId() != null && entity.getId().getRoleUserGroup() != null
                ? entity.getId().getRoleUserGroup() : "";
        String priv = entity.getPrivilege() != null ? entity.getPrivilege() : "";
        int prio = entity.getPriority();
        return new PrivilegeRow(obj, role, priv, prio);
    }

    private static void recordLegacyProperty(Properties prop, Map<String, Integer> bestPriorityByRole, PrivilegeRow row) {
        String normalizedKey = row.normalizedRole();
        if (normalizedKey.isEmpty()) {
            return;
        }
        Integer existingPriority = bestPriorityByRole.get(normalizedKey);
        if (existingPriority == null || row.priority() > existingPriority
                || (row.priority() == existingPriority && hasBareNoRights(row.privilege()))) {
            prop.setProperty(normalizedKey, row.privilege());
            bestPriorityByRole.put(normalizedKey, row.priority());
        }
    }

    private static List<PrivilegeRow> buildRowsFromLegacy(Properties propPrivilege, List<String> roleInObj,
                                                          List<String> priority, String fallbackObjectName) {
        if (propPrivilege == null || roleInObj == null || roleInObj.isEmpty()) {
            return Collections.emptyList();
        }
        Map<String, String> normalizedProps = new HashMap<>();
        for (String key : propPrivilege.stringPropertyNames()) {
            String normalizedKey = normalizeRole(key);
            if (!normalizedKey.isEmpty()) {
                String value = propPrivilege.getProperty(key);
                if (!normalizedProps.containsKey(normalizedKey) || hasBareNoRights(value)) {
                    normalizedProps.put(normalizedKey, value);
                }
            }
        }
        String objName = fallbackObjectName != null ? fallbackObjectName : "";
        List<PrivilegeRow> rows = new ArrayList<>(roleInObj.size());
        for (int i = 0; i < roleInObj.size(); i++) {
            String rawRole = roleInObj.get(i);
            String normRole = normalizeRole(rawRole);
            if (normRole.isEmpty()) {
                continue;
            }
            String priv = propPrivilege.getProperty(rawRole);
            if (priv == null) {
                priv = normalizedProps.get(normRole);
            }
            if (priv == null) {
                continue;
            }
            int prio = 0;
            if (priority != null && i < priority.size() && priority.get(i) != null) {
                String prioStr = priority.get(i).trim();
                if (!prioStr.isEmpty()) {
                    try {
                        prio = Integer.parseInt(prioStr);
                    } catch (NumberFormatException ignored) {
                        prio = 0;
                    }
                }
            }
            rows.add(new PrivilegeRow(objName, rawRole, priv, prio));
        }
        return rows;
    }

    /** The normalized, nonempty names in the role list supplied by a page. */
    public static Set<String> parseRoleSet(String roleName) {
        Set<String> roles = new LinkedHashSet<>();
        for (String token : roleName.split(",")) {
            String normalized = normalizeRole(token);
            if (!normalized.isEmpty()) {
                roles.add(normalized);
            }
        }
        return roles;
    }

    private static List<String> splitObjectNames(String objectName) {
        if (objectName == null || objectName.isBlank()) {
            return Collections.emptyList();
        }
        List<String> names = new ArrayList<>();
        for (String part : objectName.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                names.add(trimmed);
            }
        }
        return names;
    }

    private static ArrayList<String> getPrivilege(String privilege) {
        ArrayList<String> vec = new ArrayList<>();
        if (privilege != null) {
            String[] temp = privilege.split("\\|");
            for (String token : temp) {
                String trimmed = StringUtils.trimToNull(token);
                if (trimmed != null) {
                    vec.add(trimmed);
                }
            }
        }
        return vec;
    }

    /**
     * Returns whether a raw privilege string contains a bare {@code o} ({@code NORIGHTS}) token.
     * Legacy {@code o<right>} tokens such as {@code |or|} and {@code |ow|} return {@code false}.
     *
     * @param privilege String raw privilege string
     * @return boolean {@code true} if a bare {@code o} token is present
     */
    static boolean hasBareNoRights(String privilege) {
        for (String token : getPrivilege(privilege)) {
            if ("o".equals(asciiLowerCase(token))) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasOnlyToken(String privilege) {
        for (String token : getPrivilege(privilege)) {
            String lower = asciiLowerCase(token);
            if (lower.length() > 1 && lower.charAt(0) == 'o') {
                return true;
            }
        }
        return false;
    }

    private static boolean hasGrantToken(String privilege) {
        if (hasBareNoRights(privilege)) {
            return false;
        }
        return getPrivilege(privilege).stream()
                .map(OscarRoleObjectPrivilege::asciiLowerCase)
                .anyMatch(token -> switch (token) {
                    case "r", "u", "w", "d", "x", "*", "or", "ou", "ow", "od", "ox", "o*" -> true;
                    // Concatenated ticked boxes ("ru", "rd", optionally "o"-prefixed) grant in
                    // checkRights, so they must select the same tier here: a provider row of
                    // "rd" caps that provider at read and delete instead of yielding to a role.
                    default -> COMPOSITE_RIGHTS.matcher(token.startsWith("o") ? token.substring(1) : token)
                            .matches();
                });
    }

    /**
     * Returns whether the given rows contain a bare {@code o} ({@code NORIGHTS}) entry for {@code _all}.
     *
     * @param rows List of {@link PrivilegeRow} entries for one security object
     * @return boolean {@code true} if {@code _all} has a bare {@code o} lockout row
     */
    public static boolean hasEveryoneNoRights(List<PrivilegeRow> rows) {
        if (rows == null || rows.isEmpty()) {
            return false;
        }
        for (PrivilegeRow row : rows) {
            if (EVERYONE.equals(row.normalizedRole()) && hasBareNoRights(row.privilege())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns whether the given rows carry a read-only restriction for {@code _all}
     * (e.g. {@code _all / _eChart$N / |or|} written when merging patient records).
     *
     * @param rows List of {@link PrivilegeRow} entries for one security object
     * @return boolean {@code true} if the {@code _all} policy caps existing access at read
     */
    public static boolean isReadOnlyForEveryone(List<PrivilegeRow> rows) {
        if (rows == null || rows.isEmpty()) {
            return false;
        }
        List<PrivilegeRow> everyoneRows = new ArrayList<>();
        for (PrivilegeRow row : rows) {
            if (EVERYONE.equals(row.normalizedRole())) {
                everyoneRows.add(row);
            }
        }
        if (everyoneRows.isEmpty() || hasEveryoneNoRights(everyoneRows)) {
            return false;
        }
        return evaluatePseudoRoleSingleObject(everyoneRows, EVERYONE, SecurityInfoManager.READ)
                && !evaluatePseudoRoleSingleObject(everyoneRows, EVERYONE, SecurityInfoManager.WRITE)
                && !evaluatePseudoRoleSingleObject(everyoneRows, EVERYONE, SecurityInfoManager.UPDATE)
                && !evaluatePseudoRoleSingleObject(everyoneRows, EVERYONE, SecurityInfoManager.DELETE);
    }

    /**
     * Evaluates pre-loaded {@link PrivilegeRow} records for a single or comma-separated object
     * expression against an explicit provider number and set of active roles.
     *
     * @param rows              List of immutable {@link PrivilegeRow} records
     * @param objectExpression  String object name or comma-separated object expression
     * @param providerNo        String the provider number (per-provider specificity tier)
     * @param activeRoles       Collection of active role names
     * @param isPatientSpecific boolean {@code true} if evaluating patient-scoped {@code object$N} rows; kept for
     *                          caller compatibility, since general and patient-specific objects now share one
     *                          same-priority rule (a held role's bare {@code o} wins)
     * @param rightCustom       String requested right
     * @return boolean evaluation result
     */
    public static boolean evaluateRows(List<PrivilegeRow> rows, String objectExpression,
                                       String providerNo, Collection<String> activeRoles,
                                       boolean isPatientSpecific, String rightCustom) {
        if (rows == null || rows.isEmpty() || StringUtils.isBlank(rightCustom)) {
            return false;
        }
        String normProvider = normalizeRole(providerNo);
        Set<String> normRoles = new LinkedHashSet<>();
        if (activeRoles != null) {
            for (String role : activeRoles) {
                String normalized = normalizeRole(role);
                if (!normalized.isEmpty()) {
                    normRoles.add(normalized);
                }
            }
        }
        String normRight = asciiLowerCase(rightCustom.trim());
        if (objectExpression == null || objectExpression.indexOf(',') < 0) {
            return evaluateSingleObject(rows, normProvider, normRoles, normRight);
        }

        // Evaluate each distinct object independently so a row for one object never overwrites
        // or inverts the priority of a row for another object in the comma-separated expression.
        Map<String, List<PrivilegeRow>> byObject = groupByNormalizedObject(rows);
        for (List<PrivilegeRow> objectRows : byObject.values()) {
            if (evaluateSingleObject(objectRows, normProvider, normRoles, normRight)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Evaluates a synthetic policy pseudo-role query ({@code _all} or {@code _principal}) such as
     * legacy {@code Index2.jsp} {@code rights="or"} and {@code rights="ow"} tags.
     *
     * @param rows             List of immutable {@link PrivilegeRow} records
     * @param objectExpression String object name or comma-separated object list
     * @param pseudoRole       String {@code _all} or {@code _principal}
     * @param rightCustom      String requested right (e.g. {@code or}, {@code ow}, {@code o}, {@code r})
     * @return boolean {@code true} if any object in the expression matches the pseudo-role check
     */
    public static boolean evaluatePseudoRole(List<PrivilegeRow> rows, String objectExpression,
                                             String pseudoRole, String rightCustom) {
        if (rows == null || rows.isEmpty() || StringUtils.isBlank(rightCustom)) {
            return false;
        }
        String normPseudo = normalizeRole(pseudoRole);
        String normRight = asciiLowerCase(rightCustom.trim());
        if (objectExpression == null || objectExpression.indexOf(',') < 0) {
            return evaluatePseudoRoleSingleObject(rows, normPseudo, normRight);
        }
        Map<String, List<PrivilegeRow>> byObject = groupByNormalizedObject(rows);
        for (List<PrivilegeRow> objectRows : byObject.values()) {
            if (evaluatePseudoRoleSingleObject(objectRows, normPseudo, normRight)) {
                return true;
            }
        }
        return false;
    }

    private static boolean evaluatePseudoRoleSingleObject(List<PrivilegeRow> rows, String normPseudo, String normRight) {
        List<PrivilegeRow> matching = new ArrayList<>();
        for (PrivilegeRow row : rows) {
            if (normPseudo.equals(row.normalizedRole())) {
                matching.add(row);
            }
        }
        if (matching.isEmpty()) {
            return false;
        }
        int maxPriority = maxPriority(matching);
        List<PrivilegeRow> tier = maxPriority > 0 ? filterByPriority(matching, maxPriority) : matching;
        if ("o".equals(normRight)) {
            return anyBareNoRights(tier);
        }
        if (anyBareNoRights(tier)) {
            return false;
        }
        return evaluateRowsForRight(tier, normRight) == RowOutcome.ALLOW;
    }

    /**
     * Core deterministic single-object evaluation algorithm.
     */
    private static boolean evaluateSingleObject(List<PrivilegeRow> rows, String normProvider,
                                                Set<String> normRoles, String normRight) {
        boolean checkingNoRights = "o".equals(normRight);

        // 1. Global _all restrictions apply universally: _all "o" denies everyone; _all |or| caps at READ.
        if (hasEveryoneNoRights(rows)) {
            return checkingNoRights;
        }
        if (!checkingNoRights && !"r".equals(normRight) && isReadOnlyForEveryone(rows)) {
            return false;
        }

        // 2. Partition user-matching rows into per-provider rows and active-role rows.
        List<PrivilegeRow> providerRows = new ArrayList<>();
        List<PrivilegeRow> roleRows = new ArrayList<>();
        for (PrivilegeRow row : rows) {
            String rowRole = row.normalizedRole();
            if (rowRole.isEmpty() || EVERYONE.equals(rowRole)) {
                continue;
            }
            if (!normProvider.isEmpty() && normProvider.equals(rowRole)) {
                providerRows.add(row);
            } else if (normRoles.contains(rowRole)) {
                roleRows.add(row);
            }
        }
        if (providerRows.isEmpty() && roleRows.isEmpty()) {
            return false;
        }

        // 3. Explicit per-provider NORIGHTS ("o") lockout always wins, regardless of priority,
        //    and cannot be bypassed by a lower-specificity role row even at higher priority.
        if (anyBareNoRights(providerRows)) {
            return checkingNoRights;
        }

        int maxPriority = Math.max(maxPriority(providerRows), maxPriority(roleRows));

        // 4. Only rows at the highest priority the caller holds participate (priority 0 is the
        //    default tier and keeps every matching row, including any negative-priority ones).
        List<PrivilegeRow> topProvider = maxPriority > 0 ? filterByPriority(providerRows, maxPriority) : providerRows;
        List<PrivilegeRow> topRoles = maxPriority > 0 ? filterByPriority(roleRows, maxPriority) : roleRows;

        // 5. Within that tier a non-blank per-provider row is more specific than any role row: it
        //    authoritatively sets this provider's rights (a provider-level "r" caps write/delete,
        //    and an explicit provider grant overrides a role-level "o").
        if (anyGrantToken(topProvider)) {
            if (checkingNoRights) {
                return false;
            }
            return evaluateRowsForRight(topProvider, normRight) == RowOutcome.ALLOW;
        }
        //    A blank provider row ("" or the column default "|0|", which is what the privilege
        //    screen stores when every box on a provider's row is cleared) grants nothing, and it
        //    denies, as it always has: an administrator who revoked a provider that way must not
        //    see the role grants come back. It cannot lift a role-level denial either, so a
        //    role-level "o" beside it is still reported to an "o" check below.
        if (!topProvider.isEmpty() && !checkingNoRights) {
            return false;
        }

        // 6. Among role rows of the same priority a bare "o" on any held role wins, whatever the
        //    row order, for general and patient-specific (object$N) objects alike. This is the
        //    release-line rule (#6955): the seeded doctor "o" beside admin "x" on _admin.security,
        //    _admin.reporting and the like refuses a doctor+admin login that object, which still
        //    reaches those pages where the gate also accepts _admin.
        if (anyBareNoRights(topRoles)) {
            return checkingNoRights;
        }
        if (checkingNoRights) {
            return false;
        }
        return evaluateRowsForRight(topRoles, normRight) == RowOutcome.ALLOW;
    }

    private static RowOutcome evaluateRowsForRight(List<PrivilegeRow> rows, String normRight) {
        if (rows.isEmpty()) {
            return RowOutcome.NO_MATCH;
        }
        // Evaluate restrictive "only" tokens across the entire tier first so any STOP_DENY
        // deterministically beats an ALLOW regardless of role-name ordering, and never let a
        // single row mixing bare "o" with grant tokens grant access.
        boolean anyOnlyAllow = false;
        for (PrivilegeRow row : rows) {
            if (hasBareNoRights(row.privilege()) || !hasOnlyToken(row.privilege())) {
                continue;
            }
            boolean rowAllow = false;
            boolean rowStop = false;
            for (String token : getPrivilege(row.privilege())) {
                boolean[] check = checkRights(token, normRight);
                if (check[0]) {
                    rowAllow = true;
                } else if (check[1]) {
                    rowStop = true;
                }
            }
            if (rowStop && !rowAllow) {
                return RowOutcome.STOP_DENY;
            }
            if (rowAllow) {
                anyOnlyAllow = true;
            }
        }
        if (anyOnlyAllow) {
            return RowOutcome.ALLOW;
        }

        for (PrivilegeRow row : rows) {
            if (!hasBareNoRights(row.privilege())) {
                for (String token : getPrivilege(row.privilege())) {
                    boolean[] check = checkRights(token, normRight);
                    if (check[0]) {
                        return RowOutcome.ALLOW;
                    }
                }
            }
        }
        return RowOutcome.NO_MATCH;
    }

    private static Map<String, List<PrivilegeRow>> groupByNormalizedObject(List<PrivilegeRow> rows) {
        Map<String, List<PrivilegeRow>> grouped = new LinkedHashMap<>();
        for (PrivilegeRow row : rows) {
            grouped.computeIfAbsent(row.normalizedObjectName(), k -> new ArrayList<>()).add(row);
        }
        return grouped;
    }

    private static int maxPriority(List<PrivilegeRow> rows) {
        int max = 0;
        for (PrivilegeRow row : rows) {
            if (row.priority() > max) {
                max = row.priority();
            }
        }
        return max;
    }

    private static List<PrivilegeRow> filterByPriority(List<PrivilegeRow> rows, int priority) {
        List<PrivilegeRow> filtered = new ArrayList<>();
        for (PrivilegeRow row : rows) {
            if (row.priority() == priority) {
                filtered.add(row);
            }
        }
        return filtered;
    }

    private static boolean anyBareNoRights(List<PrivilegeRow> rows) {
        for (PrivilegeRow row : rows) {
            if (hasBareNoRights(row.privilege())) {
                return true;
            }
        }
        return false;
    }

    private static boolean anyGrantToken(List<PrivilegeRow> rows) {
        for (PrivilegeRow row : rows) {
            if (hasGrantToken(row.privilege())) {
                return true;
            }
        }
        return false;
    }

    private static boolean evaluateRoleCsv(List<PrivilegeRow> rows, String objectExpression,
                                           String roleNameCsv, boolean isPatientSpecific,
                                           String rightCustom) {
        if (isSyntheticPseudoRole(roleNameCsv)) {
            return evaluatePseudoRole(rows, objectExpression, roleNameCsv, rightCustom);
        }
        Set<String> roleSet = parseRoleSet(roleNameCsv);
        if (roleSet.isEmpty()) {
            return false;
        }
        String providerNo = extractProviderNoFromRoleSet(roleSet);
        if (providerNo != null) {
            roleSet.remove(providerNo);
        }
        return evaluateRows(rows, objectExpression, providerNo, roleSet, isPatientSpecific, rightCustom);
    }

    private static String extractProviderNoFromRoleSet(Set<String> roleSet) {
        String candidate = null;
        for (String token : roleSet) {
            if (isNumericProviderToken(token)) {
                candidate = token;
            }
        }
        return candidate;
    }

    private static boolean isNumericProviderToken(String token) {
        int start = token.charAt(0) == '-' ? 1 : 0;
        if (start == token.length()) {
            return false;
        }
        for (int i = start; i < token.length(); i++) {
            char c = token.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    /**
     * Explicit-identity priority-aware privilege check for callers that hold a provider number
     * (including alphanumeric {@code provider_no} values such as {@code dr001} or {@code HAR100})
     * and active role list separately, avoiding CSV heuristics.
     *
     * @param providerNo   String authenticated provider number
     * @param activeRoles  Collection of active role names
     * @param privilegeVec List returned by {@link #getPrivilegeProp(String)}
     * @param rightCustom  String required privilege ({@code r}, {@code u}, {@code w}, {@code d}, {@code x}, {@code o})
     * @return boolean {@code true} if the right is satisfied
     */
    public static boolean checkPrivilege(String providerNo, Collection<String> activeRoles,
                                         List<Object> privilegeVec, String rightCustom) {
        if (privilegeVec == null || privilegeVec.size() < 2 || StringUtils.isBlank(rightCustom)) {
            return false;
        }
        List<PrivilegeRow> rows = extractRows(privilegeVec, "");
        if (rows.isEmpty()) {
            return false;
        }
        String expression = buildObjectExpressionFromRows(rows);
        boolean isPatientSpecific = expression.indexOf(',') < 0 && expression.indexOf('$') >= 0;
        return evaluateRows(rows, expression, providerNo, activeRoles, isPatientSpecific, rightCustom);
    }

    /**
     * Priority-aware privilege evaluation using the vector returned by {@link #getPrivilegeProp(String)}.
     *
     * <p>Replaces the legacy 3-argument {@link #checkPrivilege(String, Properties, List)} overload
     * that discarded priorities and collapsed multi-object privileges into a single {@link Properties}.</p>
     *
     * <p><strong>Limit of the CSV form:</strong> only an all-digit token is recognised as the provider
     * number. An alphanumeric provider number such as {@code dr001} cannot be told apart from a role
     * name, so a provider-specific row for it is evaluated in the role tier and can lose to a
     * default-priority role grant. A caller that knows the provider number must use
     * {@link #checkPrivilege(String, Collection, List, String)} instead. Whether a role name that
     * looks like a provider number should be treated differently is a separate decision.</p>
     *
     * @param roleName     String comma-separated role list (and optional numeric provider number)
     * @param privilegeVec List privilege vector returned by {@link #getPrivilegeProp(String)}
     * @param rightCustom  String required privilege ({@code r}, {@code u}, {@code w}, {@code d}, {@code x}, {@code o})
     * @return boolean {@code true} if the right is satisfied
     */
    public static boolean checkPrivilege(String roleName, List<Object> privilegeVec, String rightCustom) {
        if (privilegeVec == null || privilegeVec.size() < 2 || StringUtils.isBlank(roleName)
                || StringUtils.isBlank(rightCustom)) {
            return false;
        }
        List<PrivilegeRow> rows = extractRows(privilegeVec, "");
        if (rows.isEmpty()) {
            return false;
        }
        String expression = buildObjectExpressionFromRows(rows);
        boolean isPatientSpecific = expression.indexOf(',') < 0 && expression.indexOf('$') >= 0;
        return evaluateRoleCsv(rows, expression, roleName, isPatientSpecific, rightCustom);
    }

    /**
     * Priority-aware, fail-closed privilege check for a security object expression and role CSV string.
     *
     * @param objectExpression String single or comma-separated security object name(s)
     * @param roleNameCsv      String comma-separated roles (and optional provider number)
     * @param rightCustom      String required right ({@code r}, {@code u}, {@code w}, {@code d}, {@code x}, {@code o})
     * @return boolean {@code true} if granted; {@code false} when no rows exist or access is denied
     */
    public static boolean checkPrivilegeForRoleString(String objectExpression, String roleNameCsv, String rightCustom) {
        if (StringUtils.isBlank(objectExpression) || StringUtils.isBlank(roleNameCsv)
                || StringUtils.isBlank(rightCustom)) {
            return false;
        }
        List<PrivilegeRow> rows = getPrivilegeRows(objectExpression);
        boolean isPatientSpecific = objectExpression.indexOf(',') < 0 && objectExpression.indexOf('$') >= 0;
        return evaluateRoleCsv(rows, objectExpression, roleNameCsv, isPatientSpecific, rightCustom);
    }

    /**
     * Whether a role CSV holds {@code requestedRights} on any object of a comma-separated list.
     *
     * <p>Each listed object is an alternative and is evaluated on its own rows, so a denial applies
     * only to the object it was assigned on: a doctor {@code o} on {@code _admin.reporting} refuses
     * {@code "_admin.reporting"} but not {@code "_admin, _admin.reporting"} when another held role
     * grants {@code _admin}. This is the {@code security:oscarSec} tag's entry point (#6955).</p>
     *
     * @param roleNames       String comma-separated roles, optionally with the numeric provider number
     * @param objectNames     String one or more comma-separated security object names
     * @param requestedRights String required right ({@code r}, {@code u}, {@code w}, {@code d}, {@code x}, {@code o})
     * @return boolean {@code true} if any listed object grants the right; {@code false} for blank input
     */
    public static boolean hasPrivilegeForAnyObject(String roleNames, String objectNames, String requestedRights) {
        return checkPrivilegeForRoleString(objectNames, roleNames, requestedRights);
    }

    private static String buildObjectExpressionFromRows(List<PrivilegeRow> rows) {
        Set<String> distinctObjects = new LinkedHashSet<>();
        for (PrivilegeRow row : rows) {
            if (row.objectName() != null && !row.objectName().isBlank()) {
                distinctObjects.add(row.objectName().stripTrailing());
            }
        }
        return String.join(",", distinctObjects);
    }

    /**
     * Legacy 3-argument check preserved for source/test compatibility. Prefer
     * {@link SecurityInfoManager#hasPrivilege} or {@link #checkPrivilege(String, List, String)}
     * so row priorities and per-object boundaries are enforced.
     *
     * @param roleName      String comma-separated role list
     * @param propPrivilege Properties legacy privilege map
     * @param roleInObj     List of role names in the object
     * @return boolean {@code true} if read privilege is granted
     * @deprecated Use {@link SecurityInfoManager#hasPrivilege} or {@link #checkPrivilege(String, List, String)}.
     */
    @Deprecated
    public static boolean checkPrivilege(String roleName, Properties propPrivilege, List<String> roleInObj) {
        return checkPrivilege(roleName, propPrivilege, roleInObj, rights);
    }

    /**
     * Legacy 4-argument check preserved for source/test compatibility.
     *
     * @param roleName      String comma-separated role list
     * @param propPrivilege Properties legacy privilege map
     * @param roleInObj     List of role names in the object
     * @param rightCustom   String required right
     * @return boolean {@code true} if the right is granted
     * @deprecated Use {@link SecurityInfoManager#hasPrivilege} or {@link #checkPrivilege(String, List, String)}.
     */
    @Deprecated
    public static boolean checkPrivilege(String roleName, Properties propPrivilege, List<String> roleInObj, String rightCustom) {
        return checkPrivilege(roleName, propPrivilege, roleInObj, null, rightCustom);
    }

    /**
     * Evaluates privileges using legacy parallel {@link Properties}, role list, and priority list
     * arguments with consistent role normalization, deterministic equal-priority deny-overrides,
     * and fixed {@link #checkRights(String, String)} semantics.
     *
     * @param roleName      String comma-separated role list (or synthetic {@code _all}/{@code _principal})
     * @param propPrivilege Properties map of roleUserGroup to privilege code
     * @param roleInObj     List of roleUserGroup values
     * @param priority      List of priority values aligned with {@code roleInObj} (may be {@code null})
     * @param rightCustom   String required right
     * @return boolean {@code true} if the privilege check succeeds
     */
    public static boolean checkPrivilege(String roleName, Properties propPrivilege, List<String> roleInObj,
                                         List<String> priority, String rightCustom) {
        if (StringUtils.isBlank(roleName) || propPrivilege == null || roleInObj == null
                || roleInObj.isEmpty() || StringUtils.isBlank(rightCustom)) {
            return false;
        }
        List<PrivilegeRow> rows = buildRowsFromLegacy(propPrivilege, roleInObj, priority, "");
        if (rows.isEmpty()) {
            return false;
        }
        if (isSyntheticPseudoRole(roleName)) {
            return evaluatePseudoRole(rows, "", roleName, rightCustom);
        }
        // Preserve legacy patient-lockout contract when callers directly invoke 5-arg checkPrivilege(..., "o").
        boolean treatAsPatientSpecific = "o".equals(asciiLowerCase(rightCustom.trim()));
        return evaluateRoleCsv(rows, "", roleName, treatAsPatientSpecific, rightCustom);
    }

    /**
     * Compares a single stored privilege token against a single requested right.
     *
     * @param privilege String stored token (e.g. {@code r}, {@code w}, {@code x}, {@code d}, {@code o}, {@code or}, {@code ow})
     * @param rights1   String requested right (e.g. {@code r}, {@code w}, {@code d}, {@code o}, {@code or}, {@code ow}, {@code *})
     * @return boolean[] 2-element array {@code [gotRights, onlyPrivilegeBreak]}
     */
    static boolean[] checkRights(String privilege, String rights1) {
        boolean[] ret = {false, false}; // (gotRights, onlyPrivilege-break)

        // Null/blank safety: no rights granted if either side is missing or blank.
        if (StringUtils.isBlank(privilege) || StringUtils.isBlank(rights1)) {
            return ret;
        }

        String rightsLower = asciiLowerCase(rights1.trim());
        String privilegeLower = asciiLowerCase(privilege.trim());

        // Handle legacy "o<right>" tokens (e.g., "or", "ou", "ow") — the "only" prefix.
        // DemographicMerged stores "|or|" for patient-specific read-only eChart access;
        // after getPrivilege() parses it, "or" reaches here. The leading "o" means:
        // "match at this privilege level, then stop checking other roles" (ret[1]=true).
        boolean onlyFlag = privilegeLower.length() > 1 && privilegeLower.charAt(0) == 'o';
        if (onlyFlag) {
            privilegeLower = privilegeLower.substring(1); // strip the "only" prefix
        }

        if ("o".equals(rightsLower)) {
            // NORIGHTS check: only a bare "o" privilege locks the account.
            // "o<right>" tokens do NOT satisfy this — they grant level-limited access.
            ret[0] = !onlyFlag && "o".equals(privilegeLower);
        } else if (rightsLower.length() > 1 && rightsLower.charAt(0) == 'o') {
            // Explicit "o<right>" query (e.g., Index2.jsp rights="or" / rights="ow"):
            // match ONLY when the stored privilege is itself an "only" token for that exact right,
            // never matching plain "r", "w", or "x".
            ret[0] = onlyFlag && privilegeLower.equals(rightsLower.substring(1));
        } else if ("x".equals(privilegeLower)) {
            // Full access matches any non-NORIGHTS, non-o<right> check (including legacy "*").
            ret[0] = true;
        } else if (privilegeLower.length() == 1 && rightsLower.length() == 1) {
            // Single-character hierarchy r < u < w (see PRIVILEGE_HIERARCHY).
            // Delete ("d") and other single chars fall through to exact match.
            int privLevel = PRIVILEGE_HIERARCHY.indexOf(privilegeLower.charAt(0));
            int requiredLevel = PRIVILEGE_HIERARCHY.indexOf(rightsLower.charAt(0));
            if (privLevel >= 0 && requiredLevel >= 0) {
                ret[0] = privLevel >= requiredLevel;
            } else {
                ret[0] = privilegeLower.equals(rightsLower);
            }
        } else if (rightsLower.length() == 1 && COMPOSITE_RIGHTS.matcher(privilegeLower).matches()) {
            // providerPrivilege.jsp stores the boxes an administrator ticks concatenated, without
            // separators: Read + Update is saved as "ru". Such a token holds each of its letters,
            // so it grants a single requested right when any one letter does. The request side
            // stays single-character; a multi-character request never matches here.
            for (int i = 0; i < privilegeLower.length() && !ret[0]; i++) {
                ret[0] = checkRights(String.valueOf(privilegeLower.charAt(i)), rightsLower)[0];
            }
        } else {
            // Any other multi-character token: exact equality only (never substring of "ruw").
            ret[0] = privilegeLower.equals(rightsLower);
        }

        // For "only" tokens (o-prefix), signal the caller to break after this privilege
        // so that lower-precedence roles are not consulted.
        if (onlyFlag) {
            ret[1] = true;
        }

        return ret;
    }

    public ApplicationContext getAppContext() {
        return WebApplicationContextUtils.getWebApplicationContext(pageContext.getServletContext());
    }
}
