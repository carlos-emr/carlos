<%--
    SPDX-License-Identifier: GPL-3.0-or-later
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
<%--
    Displays the medication, dates, prescriber and indications for id. The controller provides
    reviewedDrug after checking read access to its owner. The form editor uses the same record id.

    @since 2026-12-26
--%>
<%@page import="io.github.carlos_emr.carlos.commn.model.DrugReason" %>
<%@page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.DrugReasonDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.PartialDate" %>
<%@page import="io.github.carlos_emr.carlos.prescript.data.UniqueMedicationList" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.PartialDateDao" %>
<%@page import="io.github.carlos_emr.carlos.managers.CodingSystemManager" %>
<%@page import="io.github.carlos_emr.carlos.managers.PharmacyManager" %>


<%@page import="io.github.carlos_emr.carlos.commn.model.PharmacyInfo" %>
<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@page import="java.text.SimpleDateFormat" %>
<%@page import="io.github.carlos_emr.carlos.rx.StaticScriptBean" %>
<%@page import="java.util.List" %>
<%@page import="org.apache.commons.lang3.StringUtils" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Drug, io.github.carlos_emr.carlos.utility.SpringUtils, io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao, io.github.carlos_emr.carlos.commn.dao.DemographicDao" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>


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

<%
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    ProviderDao providerDao = (ProviderDao) SpringUtils.getBean(ProviderDao.class);
    DemographicDao demographicDao = (DemographicDao) SpringUtils.getBean(DemographicDao.class);

    Drug drug = (Drug) request.getAttribute("reviewedDrug");
    Integer drugId = drug.getId();

%>
<!DOCTYPE HTML PUBLIC "-//W3C//DTD HTML 4.01 Transitional//EN">

<%@ page import="io.github.carlos_emr.carlos.util.UtilDateUtilities" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath()%>/js/global.js"></script>
    <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">
    <title><fmt:message key="oscarRx.DisplayRxRecord.title"/></title>
    <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/share/css/OscarStandardLayout.css">
    <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>
    <style>
        .label {
            font-weight: bold;
        }
    </style>
    <script>

        function updateForm() {
            popup(250, 500, '<%=request.getContextPath()%>/carlosrx/ViewUpdateForm?id=<%=drugId%>', '<%=drugId%>');
        }

        function popup(height, width, url, windowName) {
            return popup2(height, width, 0, 0, url, windowName);
        }


        function popup2(height, width, top, left, url, windowName) {
            var page = url;
            windowprops = "height=" + height + ",width=" + width + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=" + top + ",left=" + left;
            var popup = window.open(url, windowName, windowprops);
            if (popup != null) {
                if (popup.opener == null) {
                    popup.opener = self;
                }
            }
            popup.focus();
            return false;
        }


    </script>
    <style>
        :where(.rx-report, .rx-report-header) > tbody > tr > td { padding: 0; }
        .rx-report-header > tbody > tr > td { padding: 3px; }
    </style>
</head>


<body>
<table role="presentation" class="rx-report" style="width: 100%; height: 100%; border-spacing: 0">
    <tr>
        <td style="vertical-align: top">

            <table role="presentation" class="rx-report-header" style="width: 100%; border-spacing: 0; background-color: black">
                <tr>
                    <td class="Cell" style="width: 66%; text-align: left">
                        <div style="color:white;margin-left:5px;" class="Field2"><fmt:message key="oscarMDS.segmentDisplay.formDetailResults"/></div>
                    </td>
                    <td style="text-align: right">
                        <input type="button" value="<fmt:message key="global.btnClose"/>" onClick="window.close()"/>
                        <input type="button" value="<fmt:message key="global.btnPrint"/>" onClick="window.print()"/>
                    </td>
                </tr>
            </table>

            <br/>

                <%@ include file="/WEB-INF/jsp/common/rxRecordDetails.jspf" %>
        </td>
    </tr>
</table>
</body>
</html>
