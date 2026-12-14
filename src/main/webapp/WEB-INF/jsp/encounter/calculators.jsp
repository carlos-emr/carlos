<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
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
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_eChart" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_eChart");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@page import="io.github.carlos_emr.carlos.util.StringUtils" %>

<%@ page
        import="io.github.carlos_emr.carlos.demographic.data.*, io.github.carlos_emr.carlos.commn.model.Demographic" %>
<%@ page import="io.github.carlos_emr.carlos.demographic.data.DemographicData" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.display.EchartCalculatorResolver" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>


<%
    String sex = request.getParameter("sex");
    String age = request.getParameter("age");
    String demo = request.getParameter("demo");

    if (!StringUtils.isNullOrEmpty(demo)) {
        DemographicData dd = new DemographicData();
        Demographic d = dd.getDemographic(LoggedInInfo.getLoggedInInfoFromSession(request), demo);
        sex = d.getSex();
        age = d.getAge();
    }

    // Raw values: EchartCalculator.url URI-component encodes them into CARLOS calculator addresses,
    // and the menu then JavaScript-attribute encodes the whole address for the onclick handler.
    pageContext.setAttribute("patientSex", sex);
    pageContext.setAttribute("patientAge", age);
    pageContext.setAttribute("enabledCalculators",
            SpringUtils.getBean(EchartCalculatorResolver.class).enabledCalculators());
%>

<c:set var="ctx" value="${pageContext.request.contextPath}"/>

<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="${ctx}/js/global.js"></script>
        <link rel="stylesheet" type="text/css" href="${ctx}/encounter/encounterStyles.css">
        <script type="text/javascript" language=javascript>
            function popperup(vheight, vwidth, varpage, pageName) { //open a new popup window
                var page = varpage;
                windowprops = "height=" + vheight + ",width=" + vwidth + ",status=yes,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=100,left=100";
                var popup = window.open(varpage, pageName, windowprops);
                popup.pastewin = opener;
                popup.focus();
                close();
            }
        </script>
    </head>

    <body>
    <%-- Only the calculators the clinic has switched on (Administration > eChart > eChart Display
         Settings); EchartCalculator holds each entry's label, address and popup size. CARLOS's own
         calculators receive the record's sex and age; outside sites never receive patient data. --%>
    <c:choose>
        <c:when test="${empty enabledCalculators}">
            <p class="menuLayer" style="padding: 8px;"><fmt:message key="encounter.calculators.noneEnabled"/></p>
        </c:when>
        <c:otherwise>
            <table border=0 cellpadding="0" cellspacing="1" width="100%"
                   class="layerTable" bgcolor="#FFFFFF">
                <c:forEach var="calculator" items="${enabledCalculators}">
                    <tr>
                        <td align="center" class="menuLayer"><a
                                href="javascript: function myFunction() {return false; }"
                                onclick="popperup(${calculator.popupHeight},${calculator.popupWidth},'${carlos:forJavaScriptAttribute(calculator.url(ctx, patientSex, patientAge))}','${carlos:forJavaScriptAttribute(calculator.windowName)}');">
                            <fmt:message key="${calculator.labelKey}"/> </a></td>
                    </tr>
                </c:forEach>
            </table>
        </c:otherwise>
    </c:choose>
    </body>
</html>
