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

import org.springframework.context.ApplicationContext;
import org.springframework.web.context.support.WebApplicationContextUtils;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import jakarta.servlet.jsp.JspException;
import jakarta.servlet.jsp.JspWriter;
import jakarta.servlet.jsp.PageContext;
import jakarta.servlet.jsp.tagext.Tag;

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

    private record RequestRoles(String provider, Set<String> names) {}

    /** A new HTTP request observes role revocation even while the same session remains open. */
    // FindSecBugs IMPROPER_UNICODE: role names are case-folded with Locale.ROOT; locale-safe hardening tracked in #2496. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "role names are case-folded with Locale.ROOT; locale-safe hardening tracked in #2496")
    private static String currentRoles(HttpServletRequest request, String requested, LoggedInInfo actor) {
        String provider = java.util.Objects.requireNonNull(actor.getLoggedInProviderNo(), "provider");
        String key = SecurityTag.class.getName() + ".roles";
        RequestRoles roles = (RequestRoles) request.getAttribute(key);
        if (roles == null || !roles.provider().equals(provider)) {
            Set<String> held = new HashSet<>();
            held.add(provider.trim().toLowerCase(Locale.ROOT));
            var manager = SpringUtils.getBean(SecurityInfoManager.class);
            for (var role : manager.getRoles(actor)) {
                if (role.getRoleName() != null) held.add(role.getRoleName().trim().toLowerCase(Locale.ROOT));
            }
            roles = new RequestRoles(provider, held);
            request.setAttribute(key, roles);
        }
        Set<String> held = roles.names();
        return Arrays.stream(requested.split(",")).map(String::trim)
                .filter(name -> !name.isEmpty() && held.contains(name.toLowerCase(Locale.ROOT)))
                .collect(Collectors.joining(","));
    }

    public int doStartTag() throws JspException {
        int ret = 0;
        HttpServletRequest request = (HttpServletRequest) pageContext.getRequest();
        LoggedInInfo actor = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (actor == null || actor.getLoggedInProviderNo() == null) return SKIP_BODY;
        /*TODO: temporily allow current sec work, the if statement should be removed */
        if (roleName == null)
        {
            ret = SKIP_BODY;
        }
        else
        {
            if (CarlosProperties.getInstance().isPropertyActive("ENABLE_SECURITY_OBJECT_DEBUG")) {
                try {
                    JspWriter out = pageContext.getOut();
                    out.println(
                            "<div class='role-object' style='font-size:12px;color:red;z-index:100000; background-color:white; padding:5px;'>"
                                    + objectName
                                    + "</div>"
                    );
                } catch (Exception e) {
                    // do nothing.
                }
            }
            String roles = currentRoles(request, roleName, actor);
            if (OscarRoleObjectPrivilege.hasPrivilegeForAnyObject(roles, objectName, rights)) {
                ret = EVAL_BODY_INCLUDE;
            } else {
                ret = SKIP_BODY;
            }
        }

        if (reverse) {
            if (ret == EVAL_BODY_INCLUDE)
                ret = SKIP_BODY;
            else
                ret = EVAL_BODY_INCLUDE;
        }
        return ret;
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
