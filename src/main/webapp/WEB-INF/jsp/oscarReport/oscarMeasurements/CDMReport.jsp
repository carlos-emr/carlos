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
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.btnPrint" var="printLabel"/>
<fmt:message key="global.btnClose" var="closeLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">

    <head>
        <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
        <title><c:if test="${not empty title}">${carlos:forHtml(title)}</c:if></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/share/css/extractedFromPages.css" media="all"/>
        <carlos:stylesheet href="/encounter/encounterStyles.css"/>
        <carlos:stylesheet href="/css/report/cdmReport.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/report/cdmReport.js" defer="defer"/>
    </head>
    <body topmargin="0" leftmargin="0" vlink="#0000FF" data-start="cdm.focus-window">
    <c:if test="${not empty actionErrors}">
        <div class="action-errors">
            <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
        </div>
    </c:if>
    <table class="MainTable" id="scrollNumber1" name="encounterTable">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn"><fmt:message key="oscarReport.CDMReport.msgReport"/></td>
            <td class="MainTableTopRowRightColumn">
                <table class="TopStatusBar">
                    <tr>
                        <td><fmt:message key="oscarReport.CDMReport.msgTitle"/>: ${carlos:forHtml(CDMGroup)}</td>
                        <td></td>
                        <td class="cdm-text-right"><%@ include file="/WEB-INF/jsp/includes/about-license-links.jspf" %></td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td class="MainTableLeftColumn">&nbsp;</td>
            <td class="MainTableRightColumn">
                <table border="0" cellspacing="4" width="900">
                    <tr>
                        <td>
                            <table>
                                <tr>
                                    <th align="left" class="subTitles" width="600"><c:if test="${not empty title}">
                                        ${carlos:forHtml(title)}
                                    </c:if></th>
                                </tr>
                                <c:if test="${not empty headings}">
                                    <tr>
                                        <c:forEach var="hd" items="${headings}">
                                            <td>${carlos:forHtml(hd)}</td>
                                        </c:forEach>
                                    </tr>
                                </c:if>
                                <c:if test="${not empty messages}">
                                    <c:forEach var="msg" items="${messages}">
                                        <tr>
                                            <td>${carlos:forHtml(msg)}</td>
                                        </tr>
                                    </c:forEach>
                                </c:if>
                            </table>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td class="MainTableBottomRowLeftColumn"></td>
            <td class="MainTableBottomRowRightColumn">
                <table>
                    <tr>
                        <td><input type="button" name="Button"
                                   value="${carlos:forHtmlAttribute(printLabel)}"
                                   data-on-click="print-page"/></td>
                        <td><input type="button" name="Button"
                                   value="${carlos:forHtmlAttribute(closeLabel)}"
                                   data-on-click="close-window"/></td>
                    </tr>
                </table>
            </td>
        </tr>
    </table>
    </body>
</html>
