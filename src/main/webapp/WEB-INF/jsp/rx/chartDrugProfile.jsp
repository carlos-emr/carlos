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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.btnClose" var="btnClose"/>
<fmt:message key="global.btnPrint" var="btnPrint"/>
<fmt:message key="oscarrx.chartdrugprofile.btnaddmedtograph" var="btnAddMedToGraph"/>
<carlos:scriptPolicy/>
<!DOCTYPE HTML PUBLIC "-//W3C//DTD HTML 4.01 Transitional//EN">
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/"/>
    <title><fmt:message key="oscarRx.chartDrugProfile.title"/></title>
    <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/chartDrugProfile.js" defer="defer"/>
</head>
<body>
<table width="100%" height="100%" border="0" cellspacing="0" cellpadding="0">
    <tr>
        <td valign="top">
            <table width="100%" border="0" cellspacing="0" cellpadding="3" bgcolor="black">
                <tr>
                    <td width="66%" align="left" class="Cell">
                        <div style="color:white;margin-left:5px;" class="Field2"><fmt:message key="oscarMDS.segmentDisplay.formDetailResults"/></div>
                    </td>
                    <td align="right">
                        <input type="button" value="${carlos:forHtmlAttribute(btnClose)}" data-on-click="close-window"/>
                        <input type="button" value="${carlos:forHtmlAttribute(btnPrint)}" data-on-click="print-page"/>
                    </td>
                </tr>
            </table>
            <div data-start="chart.graphRecovery">
                <%@ include file="/WEB-INF/jspf/rx-timeline-omissions.jspf" %>
                <%@ include file="/WEB-INF/jspf/rx-timeline-graphs.jspf" %>
            </div>
            <fieldset>
                <legend><fmt:message key="oscarrx.chartdrugprofile.medlist"/></legend>
                <form method="post" action="${pageContext.request.contextPath}/rx/ViewChartDrugProfile">
                    <input type="hidden" name="labType" value="${carlos:forHtmlAttribute(page.labType)}"/>
                    <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
                    <input type="hidden" name="testName" value="${carlos:forHtmlAttribute(page.testName)}"/>
                    <input type="hidden" name="identifier" value="${carlos:forHtmlAttribute(page.identifier)}"/>
                    <input type="hidden" name="selectionSubmitted" value="true"/>
                    <input type="submit" value="${carlos:forHtmlAttribute(btnAddMedToGraph)}"/>
                    <%@ include file="/WEB-INF/jspf/rx-timeline-products.jspf" %>
                    <input type="submit" value="${carlos:forHtmlAttribute(btnAddMedToGraph)}"/>
                </form>
            </fieldset>
        </td>
    </tr>
</table>
</body>
</html>
