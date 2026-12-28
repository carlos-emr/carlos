<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 3
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    This software was written for the
    Department of Family Medicine
    McMaster University
    Hamilton
    Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_rx" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_rx");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@ page
        import="java.util.*" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxDrugData" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%
    RxSessionBean bean = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "r");
    if (bean == null) {
        return;
    }

    RxSessionBean.InteractionCheck check = bean.checkInteractions();
    if (check.incomplete()) { %>
<div role="alert"><fmt:message key="oscarRx.interactions.unavailable"/></div>
<% }
    for (RxDrugData.Interaction interaction : check.warnings()) { %>
<div
        style="background-color:<%=sigColor(interaction.significance)%>;margin-right:100px;margin-left:20px;margin-top:10px;padding-left:10px;padding-top:10px;padding-bottom:5px;border-bottom: 2px solid gray;border-right: 2px solid #999;border-top: 1px solid #CCC;border-left: 1px solid #CCC;width:300px;">
    <%= SafeEncode.forHtmlContent(drugLabel(interaction.affectingdrug, interaction.affectingatc)) %>
    <%=effect(interaction.effect)%>
    <%= SafeEncode.forHtmlContent(drugLabel(interaction.affecteddrug, interaction.affectedatc)) %>
    &nbsp;&nbsp;&nbsp;&nbsp;SIGNIFICANCE = <%=significance(interaction.significance)%>
    &nbsp;&nbsp;&nbsp;EVIDENCE = <%=evidence(interaction.evidence)%><br/>
    <%= SafeEncode.forHtmlContent(interaction.comment) %>
</div>
<% } %>
<%!

    private static final Map<String, String> EFFECTS = Map.of(
            "a", "augments (no clinical effect)", "A", "augments",
            "i", "inhibits  (no clinical effect)", "I", "inhibits",
            "n", "has no effect on", "N", "has no effect on");
    private static final Map<String, String> SIGNIFICANCE = Map.of("1", "minor", "2", "moderate", "3", "major");
    private static final Map<String, String> EVIDENCE = Map.of("P", "poor", "F", "fair", "G", "good");
    private static final Map<String, String> COLORS = Map.of("1", "yellow", "2", "orange", "3", "red");

    String drugLabel(String name, String atc) {
        if (name != null && !name.isBlank()) return name;
        return atc != null && !atc.isBlank() ? atc : "another drug";
    }

    String effect(String code) {
        return EFFECTS.getOrDefault(Objects.toString(code, ""), "unknown effect on");
    }

    String significance(String code) {
        return SIGNIFICANCE.getOrDefault(Objects.toString(code, ""), "unknown");
    }

    String evidence(String code) {
        return EVIDENCE.getOrDefault(Objects.toString(code, ""), "unknown");
    }

    String sigColor(String code) {
        return COLORS.getOrDefault(Objects.toString(code, ""), "greenyellow");
    }
%>
