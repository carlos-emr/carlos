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
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Print Drug Profile</title>
    <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/"/>
    <carlos:stylesheet href="/rx/styles.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:stylesheet href="/css/rx/printDrugProfile.css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
</head>
<body topmargin="0" leftmargin="0" vlink="#0000FF">
<table border="0" cellpadding="0" cellspacing="0"
       style="border-collapse: collapse" bordercolor="#111111" width="100%"
       id="AutoNumber1" height="100%">
    <tr>
        <td width="100%" height="100%" valign="top">
            <table cellpadding="0" cellspacing="2"
                   style="border-collapse: collapse" bordercolor="#111111" width="100%"
                   height="100%">
                <tr>
                    <td align="right"></td>
                </tr>
                <tr>
                    <td>
                        <div class="DivContentSectionHead"><fmt:message key="SearchDrug.section1Title"/></div>
                    </td>
                </tr>
                <tr>
                    <td>
                        <carlos:encode value="${page.surname}"/>, <carlos:encode value="${page.firstName}"/><br/>
                        <carlos:encode value="${page.address}"/><br/>
                        <carlos:encode value="${page.city}"/>, <carlos:encode value="${page.province}"/> <carlos:encode value="${page.postal}"/><br/><br/>
                    </td>
                </tr>
                <tr>
                    <td>
                        <b><fmt:message key="SearchDrug.ageText"/></b>
                        <c:if test="${page.dobPresent}">
                            <carlos:encode value="${page.age}"/>
                        </c:if>
                        <b>Gender:</b> <carlos:encode value="${page.sex}"/>
                        <b>HC:</b> <carlos:encode value="${page.hin}"/><br/>
                        <b>User:</b> <carlos:encode value="${page.userLastName}"/>, <carlos:encode value="${page.userFirstName}"/><br/>
                    </td>
                </tr>
                <tr>
                    <td>
                        <table cellspacing="0" width="100%" cellpadding="0">
                            <tr>
                                <td>
                                    <div class="DivContentSectionHead"><fmt:message key="SearchDrug.section2Title"/></div>
                                </td>
                                <td align="right" class="noPrint">
                                    <div class="DivContentSectionHead">
                                        <c:choose>
                                            <c:when test="${page.showAll}">
                                                <a href="${pageContext.request.contextPath}/rx/ViewPrintDrugProfile2?demographicNo=${carlos:forUriComponent(page.demographicNo)}">Show Current</a>
                                            </c:when>
                                            <c:otherwise>
                                                <a href="${pageContext.request.contextPath}/rx/ViewPrintDrugProfile2?show=all&amp;demographicNo=${carlos:forUriComponent(page.demographicNo)}">Show All</a>
                                            </c:otherwise>
                                        </c:choose>
                                        | <button type="button" class="rx-print-link-button" data-on-click="print-page">Print</button>
                                    </div>
                                </td>
                            </tr>
                        </table>
                    </td>
                </tr>
                <tr>
                    <td>
                        <table>
                            <tr>
                                <td width="100%">
                                    <table width="100%" cellpadding="3">
                                        <tr>
                                            <th align="left" width="20%"><b><fmt:message key="SearchDrug.msgRxDate"/></b></th>
                                            <th align="left" width="100%"><b><fmt:message key="SearchDrug.msgPrescription"/></b></th>
                                        </tr>
                                        <c:if test="${page.omittedSelection}">
                                            <tr><td colspan="2" role="alert"><fmt:message key="carlosrx.print.omittedSelection"/></td></tr>
                                        </c:if>
                                        <c:forEach var="drug" items="${page.rows}">
                                            <tr>
                                                <td width="20%" valign="top">
                                                    <a href="${pageContext.request.contextPath}/rx/ViewStaticScript2?demographicNo=${carlos:forUriComponent(drug.ownerDemographicNo)}&amp;regionalIdentifier=${carlos:forUriComponent(drug.regionalIdentifier)}&amp;cn=${carlos:forUriComponent(drug.customName)}&amp;bn=${carlos:forUriComponent(drug.brandName)}"><carlos:encode value="${drug.rxDateText}"/></a>
                                                </td>
                                                <td width="100%">
                                                    <a href="${pageContext.request.contextPath}/rx/ViewStaticScript2?demographicNo=${carlos:forUriComponent(drug.ownerDemographicNo)}&amp;regionalIdentifier=${carlos:forUriComponent(drug.regionalIdentifier)}&amp;cn=${carlos:forUriComponent(drug.customName)}&amp;bn=${carlos:forUriComponent(drug.brandName)}"><carlos:encode value="${drug.outline}"/></a>
                                                </td>
                                            </tr>
                                        </c:forEach>
                                    </table>
                                </td>
                            </tr>
                        </table>
                    </td>
                </tr>
                <tr>
                    <td align="right" class="noPrint">
                        <div class="DivContentSectionHead">
                            <c:choose>
                                <c:when test="${page.showAll}">
                                    <a href="${pageContext.request.contextPath}/rx/ViewPrintDrugProfile2?demographicNo=${carlos:forUriComponent(page.demographicNo)}">Show Current</a>
                                </c:when>
                                <c:otherwise>
                                    <a href="${pageContext.request.contextPath}/rx/ViewPrintDrugProfile2?show=all&amp;demographicNo=${carlos:forUriComponent(page.demographicNo)}">Show All</a>
                                </c:otherwise>
                            </c:choose>
                            | <button type="button" class="rx-print-link-button" data-on-click="print-page">Print</button>
                        </div>
                    </td>
                </tr>
                <tr height="100%">
                    <td></td>
                </tr>
            </table>
        </td>
    </tr>
</table>
</body>
</html>
