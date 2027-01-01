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
<%--
    AddPreventionDataDisambiguate.jsp - Prevention Vaccine Picker Popup

    Shown when a prevention type maps to more than one Canadian Vaccine Catalogue (CVC)
    immunization. Lists each matching CVC immunization by picklist name so the user can
    choose which one to record, then links on to the AddPreventionData popup with the
    chosen SNOMED concept ID.

    Features:
      - Lists each usable SNOMED concept once and flags unavailable mappings
      - Offers the configured prevention without a code if no vaccine is available
      - Header shows the patient's name, sex and age (age calculated at today's date)
      - Each choice links to /prevention/ViewAddPreventionData with snomedId, prevention,
        demographic_no and prevResultDesc carried forward
      - About/License footer links open in a small window of their own, so the target
        pages' window.close() works

    Request Parameters:
      - demographic_no  (String) patient demographic identifier
      - prevention      (String) prevention type name used to look up CVC mappings
      - prevResultDesc  (String, optional) result description passed through to the entry form

    Security:
      - Served through PreventionPageController
      - Requires '_prevention' read privilege

    @since 2018-06-01 (BIS transfer work)
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="oscarprevention.index.oscarpreventiontitre"/></title>
    <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/css/prevention/addPreventionDataDisambiguate.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
</head>
<body class="BodyStyle prevention-disambiguate-body">
<table class="MainTable" id="scrollNumber1" role="presentation">
    <tr class="MainTableTopRow">
        <td class="MainTableTopRowLeftColumn prevention-disambiguate-left-col">
            <fmt:message key="oscarprevention.index.oscarpreventiontitre"/>
        </td>
        <td class="MainTableTopRowRightColumn">
            <table class="TopStatusBar" role="presentation">
                <tr>
                    <td><carlos:encode value="${page.nameAge}"/></td>
                    <td>&nbsp;</td>
                    <td class="prevention-disambiguate-links">
                        <%@ include file="/WEB-INF/jsp/includes/about-license-links.jspf" %>
                    </td>
                </tr>
            </table>
        </td>
    </tr>
    <tr>
        <td class="MainTableLeftColumn valign-top">&nbsp;</td>
        <td class="MainTableRightColumn valign-top">
            <c:if test="${page.unavailable}">
                <p role="alert"><fmt:message key="prevention.cvc.unavailable"/></p>
            </c:if>
            <c:if test="${not empty page.choices}">
                <h4><fmt:message key="prevention.cvc.choose"/></h4>
            </c:if>
            <ul>
                <c:forEach items="${page.choices}" var="choice">
                    <li>
                        <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(choice.url)}"><carlos:encode value="${choice.label}"/><c:if test="${not empty choice.snomedCode}"> (SNOMED CT <carlos:encode value="${choice.snomedCode}"/>)</c:if></a>
                    </li>
                </c:forEach>
                <c:if test="${empty page.choices}">
                    <li>
                        <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.fallbackUrl)}"><fmt:message key="prevention.cvc.configured"/></a>
                    </li>
                </c:if>
            </ul>
        </td>
    </tr>
    <tr>
        <td class="MainTableBottomRowLeftColumn">&nbsp;</td>
        <td class="MainTableBottomRowRightColumn valign-top">&nbsp;</td>
    </tr>
</table>
</body>
</html>
