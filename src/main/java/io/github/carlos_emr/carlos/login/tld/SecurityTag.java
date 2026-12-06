/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.login.tld;

import java.util.ArrayList;
import java.util.List;
import java.util.Vector;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.jsp.JspException;
import jakarta.servlet.jsp.JspWriter;
import jakarta.servlet.jsp.PageContext;
import jakarta.servlet.jsp.tagext.Tag;

import org.apache.commons.lang3.StringUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.web.context.support.WebApplicationContextUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege.PrivilegeRow;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * Custom JSP tag {@code <security:oscarSec>} guarding UI fragments and legacy JSP gates.
 *
 * <p>Resolves the authenticated provider's live active database roles via {@link SecurityInfoManager}
 * rather than trusting login-frozen {@code session["userrole"]}, and evaluates privileges through
 * {@link OscarRoleObjectPrivilege}'s unified per-object, priority- and {@code o}-aware contract.
 * Synthetic policy queries ({@code roleName="_all"} / {@code roleName="_principal"}) continue to
 * query those policy markers directly (e.g. legacy merged-chart read-only checks).</p>
 */
public class SecurityTag implements Tag {
    private PageContext pageContext;
    private Tag parentTag;
    private String roleName;
    private String objectName;
    private String rights = "r";
    private boolean reverse = false;

    public void setPageContext(PageContext arg0) {
        this.pageContext = arg0;
    }

    public void setParent(Tag arg0) {
        this.parentTag = arg0;
    }

    public Tag getParent() {
        return this.parentTag;
    }

    public int doStartTag() throws JspException {
        int ret;
        if (roleName == null || StringUtils.isBlank(objectName) || StringUtils.isBlank(rights)) {
            ret = SKIP_BODY;
        } else {
            if (CarlosProperties.getInstance().isPropertyActive("ENABLE_SECURITY_OBJECT_DEBUG")) {
                try {
                    JspWriter out = pageContext.getOut();
                    out.println(
                            "<div class='role-object' style='font-size:12px;color:red;z-index:100000; background-color:white; padding:5px;'>"
                                    + SafeEncode.forHtmlContent(objectName)
                                    + "</div>"
                    );
                } catch (Exception e) {
                    // do nothing.
                }
            }
            boolean matched = evaluateTag();
            ret = matched ? EVAL_BODY_INCLUDE : SKIP_BODY;
        }

        if (reverse) {
            ret = (ret == EVAL_BODY_INCLUDE) ? SKIP_BODY : EVAL_BODY_INCLUDE;
        }
        return ret;
    }

    private boolean evaluateTag() {
        boolean checkingNoRights = "o".equalsIgnoreCase(rights.trim());
        String normalizedObjectExpression = validateAndNormalizeObjectExpression(objectName);
        if (normalizedObjectExpression == null) {
            return checkingNoRights;
        }

        // Legacy synthetic policy markers (e.g. Index2.jsp roleName="_all" rights="or" or
        // roleName="_principal" rights="ow") inspect global policy rows rather than user roles.
        if (OscarRoleObjectPrivilege.isSyntheticPseudoRole(roleName)) {
            Vector<Object> vec = OscarRoleObjectPrivilege.getPrivilegeProp(normalizedObjectExpression);
            List<PrivilegeRow> rows = OscarRoleObjectPrivilege.extractRows(vec, normalizedObjectExpression);
            return OscarRoleObjectPrivilege.evaluatePseudoRole(rows, normalizedObjectExpression, roleName, rights);
        }

        boolean isPatientSpecific = normalizedObjectExpression.indexOf(',') < 0
                && normalizedObjectExpression.indexOf('$') >= 0;

        SecurityInfoManager securityInfoManager = OscarRoleObjectPrivilege.findSecurityInfoManager();
        if (securityInfoManager != null) {
            LoggedInInfo loggedInInfo = resolveLoggedInInfo();
            if (loggedInInfo == null || StringUtils.isBlank(loggedInInfo.getLoggedInProviderNo())) {
                return checkingNoRights;
            }
            String providerNo = loggedInInfo.getLoggedInProviderNo();
            List<String> activeRoles = new ArrayList<>();
            List<Secuserrole> roleRows = securityInfoManager.getRoles(loggedInInfo);
            if (roleRows != null) {
                for (Secuserrole role : roleRows) {
                    if (role != null && role.getRoleName() != null) {
                        activeRoles.add(role.getRoleName());
                    }
                }
            }
            Vector<Object> vec = OscarRoleObjectPrivilege.getPrivilegeProp(normalizedObjectExpression);
            List<PrivilegeRow> rows = OscarRoleObjectPrivilege.extractRows(vec, normalizedObjectExpression);
            return OscarRoleObjectPrivilege.evaluateRows(rows, normalizedObjectExpression,
                    providerNo, activeRoles, isPatientSpecific, rights);
        }

        // Fallback for minimal standalone JSP test fixtures that only register SecObjPrivilegeDao.
        Vector<Object> vec = OscarRoleObjectPrivilege.getPrivilegeProp(normalizedObjectExpression);
        return OscarRoleObjectPrivilege.checkPrivilege(roleName, vec, rights);
    }

    /**
     * Validates any patient-scoped {@code object$N} suffix so non-canonical IDs (e.g. {@code 00123},
     * {@code +123}) or malformed expressions cannot miss patient lockouts.
     *
     * @param rawObjectExpression String raw {@code objectName} tag attribute
     * @return String validated expression, or {@code null} if malformed
     */
    private static String validateAndNormalizeObjectExpression(String rawObjectExpression) {
        if (StringUtils.isBlank(rawObjectExpression)) {
            return null;
        }
        String[] parts = rawObjectExpression.split(",", -1);
        List<String> validated = new ArrayList<>(parts.length);
        for (String part : parts) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            int dollarIdx = trimmed.indexOf('$');
            if (dollarIdx >= 0) {
                String prefix = trimmed.substring(0, dollarIdx);
                String patientSuffix = trimmed.substring(dollarIdx + 1);
                String canonical = OscarRoleObjectPrivilege.canonicalizePositiveDemographicNo(patientSuffix);
                if (prefix.isEmpty() || canonical == null) {
                    return null;
                }
                validated.add(prefix + "$" + canonical);
            } else {
                validated.add(trimmed);
            }
        }
        return validated.isEmpty() ? null : String.join(",", validated);
    }

    private LoggedInInfo resolveLoggedInInfo() {
        if (pageContext != null && pageContext.getRequest() instanceof HttpServletRequest httpRequest) {
            return LoggedInInfo.getLoggedInInfoFromSession(httpRequest);
        }
        return null;
    }

    public int doEndTag() throws JspException {
        return EVAL_PAGE;
    }

    public void release() {
    }

    public String getObjectName() {
        return objectName;
    }

    public void setObjectName(String objectName) {
        this.objectName = objectName;
    }

    public String getRoleName() {
        return roleName;
    }

    public void setRoleName(String roleName) {
        this.roleName = roleName;
    }

    public String getRights() {
        return rights;
    }

    public void setRights(String rights) {
        this.rights = rights;
    }

    public boolean isReverse() {
        return reverse;
    }

    public void setReverse(boolean reverse) {
        this.reverse = reverse;
    }

    public ApplicationContext getAppContext() {
        return WebApplicationContextUtils.getWebApplicationContext(pageContext.getServletContext());
    }
}
