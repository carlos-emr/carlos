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
<fmt:message key="oscar.billing.CA.BC.billingBC.dxcode_svccode_assoc.title" var="assocTitle"/>
<fmt:message key="oscar.billing.CA.BC.billingBC.dxcode_svccode_assoc.step1" var="step1Label"/>
<fmt:message key="oscar.billing.CA.BC.billingBC.dxcode_svccode_assoc.step2" var="step2Label"/>
<fmt:message key="oscar.billing.CA.BC.billingBC.dxcode_svccode_assoc.dxcode" var="dxCodeLabel"/>
<fmt:message key="global.btnSearch" var="searchLabel"/>
<c:set var="assocMode" value="${empty mode ? '' : mode}"/>
<c:set var="assocServiceCode" value="${empty serviceCodeAssociation ? '' : serviceCodeAssociation.serviceCode()}"/>
<c:set var="dx0" value=""/>
<c:set var="dx1" value=""/>
<c:set var="dx2" value=""/>
<c:if test="${not empty serviceCodeAssociation}">
    <c:forEach items="${serviceCodeAssociation.dxCodes()}" var="dxItem" varStatus="st">
        <c:if test="${st.index == 0}"><c:set var="dx0" value="${dxItem}"/></c:if>
        <c:if test="${st.index == 1}"><c:set var="dx1" value="${dxItem}"/></c:if>
        <c:if test="${st.index == 2}"><c:set var="dx2" value="${dxItem}"/></c:if>
    </c:forEach>
</c:if>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <title><carlos:encode value="${assocTitle}"/></title>
        <carlos:stylesheet href="/share/css/extractedFromPages.css" media="all"/>
        <carlos:stylesheet href="/billing/billing.css"/>
        <carlos:stylesheet href="/css/billing/CA/BC/dxcodeSvcCodeAssoc.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/billing/CA/BC/dxcodeSvcCodeAssoc.js" defer="defer"/>
    </head>
    <body bgcolor="#FFFFFF" text="#000000" rightmargin="0" leftmargin="0"
          topmargin="10" marginwidth="0" marginheight="0">
    <h2><c:if test="${not empty actionErrors}">
        <div class="action-errors">
            <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
        </div>
    </c:if></h2>
    <form id="bcCodeAssociationForm" name="bcCodeAssociationForm" action="${pageContext.request.contextPath}/billing/CA/BC/associateCodesAction" method="post">
        <input type="hidden" name="mode" id="mode" value="${carlos:forHtmlAttribute(assocMode)}"/>
        <table width="75%" border="1" align="center" cellpadding="3"
               cellspacing="3" bgcolor="EEEEFF">
            <tr bgcolor="#000000">
                <td width="90%" height="40" align="left">
                    <p><font face="Verdana, Arial, Helvetica, sans-serif"
                             color="#FFFFFF"> <b> <font
                            face="Arial, Helvetica, sans-serif" size="2"><carlos:encode value="${assocTitle}"/></font> </b> </font>
                    </p>
                </td>
            </tr>
            <tr bgcolor="CCCCFF">
                <td><strong><label for="xml_other1"><carlos:encode value="${step1Label}"/></label></strong></td>
            </tr>
            <tr>
                <td width="78%"><span class="assocField">
                <%-- Read-only only while editing: the save replaces that service code's diagnoses. --%>
                <input type="text" name="xml_other1" id="xml_other1" size="40" value="${carlos:forHtmlAttribute(assocServiceCode)}" <c:if test="${assocMode eq 'edit'}">readonly="readonly"</c:if>/>
                <a href="#"
                   data-on-click="billing.bc.dxAssoc.searchService"
                   data-search-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/ViewBillingCodeNewSearch">
                    <img src="${pageContext.request.contextPath}/images/search_code.jpg" border="0" alt="${carlos:forHtmlAttribute(searchLabel)}"> </a>
                <a href="${pageContext.request.contextPath}/billing/CA/BC/support/BillingCodes?form=bcCodeAssociationForm&amp;field=xml_other1"
                   data-on-click="open-window"
                   data-window="bcAllCodes"
                   data-window-size="820x660">All service codes</a> </span></td>
            </tr>
            <tr bgcolor="CCCCFF">
                <td><strong><carlos:encode value="${step2Label}"/></strong></td>
            </tr>
            <tr>
                <td><span class="assocField">
                    <label for="xml_diagnostic_detail1"><carlos:encode value="${dxCodeLabel}"/></label>
                    <input type="text" name="xml_diagnostic_detail1" id="xml_diagnostic_detail1" size="25" value="${carlos:forHtmlAttribute(dx0)}"/> </span>
                    <span class="assocField">
                        <a href="#"
                           data-on-click="billing.bc.dxAssoc.searchDx"
                           data-search-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/ViewBillingDigNewSearch">
                            <img src="${pageContext.request.contextPath}/images/search_dx_code.jpg" border="0" alt="${carlos:forHtmlAttribute(searchLabel)}"> </a> </span>
                </td>
            </tr>
            <%-- Hidden fields match the shared BC search screens so the diagnosis popup script keeps working. --%>
            <input type="hidden" name="xml_diagnostic_detail2" id="xml_diagnostic_detail2" value="${carlos:forHtmlAttribute(dx1)}"/>
            <input type="hidden" name="xml_diagnostic_detail3" id="xml_diagnostic_detail3" value="${carlos:forHtmlAttribute(dx2)}"/>
            <tr>
                <td></td>
            </tr>
            <tr bgcolor="CCCCFF">
                <td align="center">
                    <input type="submit" name="submit" value="Save" />
                    <button type="button" data-on-click="close-window">Cancel</button>
                </td>
            </tr>
        </table>
    </form>
    </body>
</html>
