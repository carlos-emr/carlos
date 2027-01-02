<%--
    SPDX-License-Identifier: GPL-3.0-or-later

    Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%--
    Multi-site admin site detail page. Fields match SiteForm; filled from "site".
    Access is enforced by SitesManageController (_admin write).
    Model: site, formalizeProviderId, missingFields, savedMessage.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8"/>
        <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
        <title><fmt:message key="admin.admin.sitesAdmin"/></title>
        <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/admin/sitesAdminDetail.js" defer="defer"/>
        <style>.button {
            border: 1px solid #666666;
        }

        a.button {
            padding: 1px 6px;
            color: inherit;
            text-decoration: none;
        }</style>
    </head>

    <body class="BodyStyle">
        <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>
    <form action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/admin/ManageSitesSave" method="post">
        <table class="MainTable">
            <tr class="MainTableTopRow">
                <td class="MainTableTopRowLeftColumn"><fmt:message key="global.admin"/></td>
                <td class="MainTableTopRowRightColumn">
                    <table class="TopStatusBar" style="width: 100%;">
                        <tr>
                            <td><fmt:message key="admin.sitesAdminDetail.heading"/></td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td class="MainTableLeftColumn" style="vertical-align: top; width: 160px;">
                    &nbsp;
                </td>
                <td class="MainTableRightColumn" style="vertical-align: top;">
                    <c:if test="${not empty savedMessage}">
                        <div class="messages">
                                ${carlos:forHtml(savedMessage)}
                        </div>
                    </c:if>
                    <c:if test="${not empty missingFields}">
                        <%-- The sentence and the label in it both come from the language files, not from the request. --%>
                        <ul class="messages">
                            <c:forEach items="${missingFields}" var="labelKey">
                                <li><fmt:message key="errors.required"><fmt:param><fmt:message key="${labelKey}"/></fmt:param></fmt:message></li>
                            </c:forEach>
                        </ul>
                    </c:if>

                    <table>
                        <tr>
                            <td><label for="siteName"><fmt:message key="admin.sitesAdminDetail.label.siteName"/>:</label><sup style="color:red">*</sup></td>
                            <td><input type="text" id="siteName" name="name" maxlength="30" value="${carlos:forHtmlAttribute(site.name)}" /></td>
                        </tr>
                        <tr>
                            <td><label for="siteShortName"><fmt:message key="admin.sitesAdminDetail.label.shortName"/>:</label><sup style="color:red">*</sup></td>
                            <td><input type="text" id="siteShortName" name="shortName" maxlength="10" value="${carlos:forHtmlAttribute(site.shortName)}" /></td>
                        </tr>
                        <tr>
                            <td><label for="colorField"><fmt:message key="admin.sitesAdminDetail.label.themeColor"/>:</label><sup style="color:red">*</sup></td>
                            <td><input type="text" id="colorField" name="bgColor" value="${carlos:forHtmlAttribute(site.bgColor)}" data-start="admin.sitesAdminDetail.color" data-on-change="admin.sitesAdminDetail.color" />
                            </td>
                        </tr>
                        <tr>
                            <td><label for="siteStatus"><fmt:message key="admin.sitesAdminDetail.label.active"/>:</label></td>
                            <td><input type="checkbox" id="siteStatus" name="status" value="1" <c:if test="${site.status == 1}">checked</c:if> /></td>
                        </tr>
                        <tr>
                            <td><label for="sitePhone"><fmt:message key="admin.sitesAdminDetail.label.telephone"/>:</label></td>
                            <td><input data-carlos-phone="phone" type="text" id="sitePhone" name="phone" value="${carlos:forHtmlAttribute(site.phone)}" /></td>
                        </tr>
                        <tr>
                            <td><label for="siteFax"><fmt:message key="admin.sitesAdminDetail.label.fax"/>:</label></td>
                            <td><input data-carlos-phone="fax" type="text" id="siteFax" name="fax" value="${carlos:forHtmlAttribute(site.fax)}" /></td>
                        </tr>
                        <tr>
                            <td><label for="siteAddress"><fmt:message key="admin.sitesAdminDetail.label.address"/>:</label></td>
                            <td><input type="text" id="siteAddress" name="address" maxlength="255" value="${carlos:forHtmlAttribute(site.address)}" /></td>
                        </tr>
                        <tr>
                            <td><label for="siteCity"><fmt:message key="admin.sitesAdminDetail.label.city"/>:</label></td>
                            <td><input type="text" id="siteCity" name="city" maxlength="25" value="${carlos:forHtmlAttribute(site.city)}" /></td>
                        </tr>
                        <tr>
                            <td><label for="siteProvince"><fmt:message key="admin.sitesAdminDetail.label.province"/>:</label></td>
                            <td><select id="siteProvince" name="province">
                                <c:forTokens items="AB,BC,MB,NB,NL,NT,NS,NU,ON,PE,QC,SK,YT" delims="," var="code">
                                <option value="${carlos:forHtmlAttribute(code)}" <c:if test="${site.province == code}">selected</c:if>><fmt:message key="admin.sitesAdminDetail.province.${code}"/></option>
                                </c:forTokens>
                            </select></td>
                        </tr>
                        <tr>
                            <td><label for="sitePostal"><fmt:message key="admin.sitesAdminDetail.label.postalCode"/>:</label></td>
                            <td><input type="text" id="sitePostal" name="postal" maxlength="10" value="${carlos:forHtmlAttribute(site.postal)}" /></td>
                        </tr>
                        <c:if test="${formalizeProviderId}">
                        <tr>
                            <td><label for="siteProviderIdFrom"><fmt:message key="admin.sitesAdminDetail.label.providerIdFrom"/>:</label></td>
                            <td><input type="text" id="siteProviderIdFrom" name="providerIdFrom" value="${carlos:forHtmlAttribute(site.providerIdFrom)}" /></td>
                        </tr>
                        <tr>
                            <td><label for="siteProviderIdTo"><fmt:message key="admin.sitesAdminDetail.label.providerIdTo"/>:</label></td>
                            <td><input type="text" id="siteProviderIdTo" name="providerIdTo" value="${carlos:forHtmlAttribute(site.providerIdTo)}" /></td>
                        </tr>
                        </c:if>
                    </table>

                    <input type="hidden" name="siteId" value="${carlos:forHtmlAttribute(site.siteId)}" />
                    <input type="submit" class="button" value="<fmt:message key='global.btnSave'/>" />
                    <a class="button" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/admin/ManageSites"><fmt:message key="global.btnCancel"/></a>

                </td>
            </tr>
            <tr>
                <td class="MainTableBottomRowLeftColumn">&nbsp;</td>
                <td class="MainTableBottomRowRightColumn">&nbsp;</td>
            </tr>
        </table>
    </form>
    </body>
</html>
