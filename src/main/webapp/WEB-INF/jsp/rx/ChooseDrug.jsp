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
    Shows the drug catalogue search, result choices and custom medication option for the active patient.
    Uses RxChooseDrugViewModel populated by RxSearchDrugController after verifying patient-level _rx read access.

    @since 2026-12-26
--%>
<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="ChooseDrug.msgCustomWarning" var="customDrugWarning"/>
<fmt:message key="ChooseDrug.js.stalePicker" var="stalePickerWarning"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
    <head>
        <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
        <title><fmt:message key="ChooseDrug.title.DrugSearchResults"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/rx/chooseDrug.js" defer="defer"/>
        <carlos:stylesheet href="/rx/styles.css"/>
        <style>
            /* The drug name used to be a link; keep its look while it acts as a button. */
            button.ChooseDrugName { background: none; border: 0; padding: 0; margin: 0; font: inherit; color: inherit; text-decoration: underline; cursor: pointer; }
            .rx-choose-row { background-color: #FFFFFF; }
            .rx-choose-row-alt { background-color: #F5F5F5; }
        </style>
    </head>
    <body style="margin: 0;"
          data-start="rx.choose-drug"
          data-carlos-rx="false"
          data-drug-info-url="${carlos:forHtmlAttribute(chooseDrugView.drugInfoBaseUrl)}"
          data-search-action-url="${carlos:forHtmlAttribute(chooseDrugView.searchDrugUrl)}"
          data-stale-picker-warning="${carlos:forHtmlAttribute(stalePickerWarning)}"
          data-custom-drug-warning="${carlos:forHtmlAttribute(customDrugWarning)}">
    <c:if test="${chooseDrugView.searchFailed}">
        <p role="alert"><carlos:encode value="${chooseDrugView.errorMessage}" context="html"/></p>
    </c:if>

    <table role="presentation" style="width: 100%; height: 100%; border-collapse: collapse;" id="AutoNumber1">
        <jsp:include page="/rx/TopLinksFragment"/><!-- Row One included here-->
        <tr>
            <jsp:include page="/rx/ViewSideLinksNoEditFavorites"/><!-- <td></td>Side Bar File --->
            <td style="width: 100%; height: 100%; border-left: 2px solid #A9A9A9; vertical-align: top;">
                <table role="presentation" style="width: 100%; height: 100%; border-collapse: collapse;">
                    <tr>
                        <td style="width: 0%; vertical-align: top;">
                            <div class="DivCCBreadCrumbs">
                                <c:url var="backToSearchUrl" value="/rx/searchDrug">
                                    <c:param name="rx2" value="${chooseDrugView.rxPopup}"/>
                                    <c:param name="demographicNo" value="${chooseDrugView.demographicNo}"/>
                                </c:url>
                                <a href="${carlos:forHtmlAttribute(backToSearchUrl)}">
                                    <fmt:message key="SearchDrug.title"/></a>
                                <b><fmt:message key="ChooseDrug.title"/></b>
                            </div>
                        </td>
                    </tr>
                    <!----Start new rows here-->
                    <tr>
                        <td>
                            <div class="DivContentTitle"><fmt:message key="ChooseDrug.title"/></div>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <div class="DivContentSectionHead"><fmt:message key="ChooseDrug.section1Title"/></div>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <form name="RxSearchDrugForm" action="${carlos:forHtmlAttribute(chooseDrugView.searchDrugUrl)}"
                                  method="post" data-on-submit="rx-choose.search-form">
                                <c:if test="${chooseDrugView.rxPopup}">
                                    <input type="hidden" name="rx2" value="true"/>
                                </c:if>
                                <input type="hidden" name="demographicNo" id="demographicNo"
                                       value="${carlos:forHtmlAttribute(chooseDrugView.demoParam)}"/>
                                <table role="presentation">
                                    <tr>
                                        <td>
                                            <label for="searchString"><fmt:message key="ChooseDrug.searchAgain"/></label><br>
                                            <input type="text" id="searchString" name="searchString" size="16" maxlength="16"/>
                                        </td>
                                        <td style="width: 100px">
                                        </td>
                                        <td>
                                            <oscar:oscarPropertiesCheck property="drugref_route_search" value="on">
                                                <fmt:message key="SearchDrug.drugSearchRouteLabel"/><br>
                                                <c:forEach var="route" items="${chooseDrugView.routes}">
                                                    <label for="${carlos:forHtmlAttribute(route.inputId)}">
                                                        <input id="${carlos:forHtmlAttribute(route.inputId)}"
                                                               type="checkbox"
                                                               data-route-checkbox="true"
                                                               name="${carlos:forHtmlAttribute(route.fieldName)}"
                                                               value="${carlos:forHtmlAttribute(route.label)}"
                                                               <c:if test="${route.checked}">checked="checked"</c:if>/>
                                                        <carlos:encode value="${route.label}" context="html"/>
                                                    </label>&nbsp;
                                                </c:forEach>
                                                <input type="hidden" name="searchRoute" id="searchRoute"/>
                                            </oscar:oscarPropertiesCheck>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="3">
                                            <input type="submit" name="submit" class="ControlPushButton"
                                                   value="<fmt:message key='ChooseDrug.msgSearch'/>"/>
                                            &nbsp;&nbsp;&nbsp;
                                            <input type="button" class="ControlPushButton" data-on-click="rx-choose.reset"
                                                   value="<fmt:message key='ChooseDrug.msgReset'/>"/>
                                            <c:if test="${not chooseDrugView.rxPopup}">
                                                <input type="button" class="ControlPushButton" data-on-click="rx-choose.custom"
                                                       value="<fmt:message key='ChooseDrug.msgCustomDrug'/>"/>
                                            </c:if>
                                        </td>
                                    </tr>
                                </table>
                            </form>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <div class="DivContentSectionHead"><fmt:message key="ChooseDrug.section2Title"/></div>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <c:choose>
                                <c:when test="${chooseDrugView.hasResults}">
                                    <table style="width: 100%; border: 0;">
                                        <tr>
                                            <th scope="col" style="width: 50%">
                                                <div class="LeftMargin"><fmt:message key="ChooseDrug.genericDrugBox"/></div>
                                            </th>
                                            <th scope="col" style="width: 50%">
                                                <div class="LeftMargin"><fmt:message key="ChooseDrug.brandDrugBox"/></div>
                                            </th>
                                        </tr>
                                        <tr>
                                            <td>
                                                <div class="ChooseDrugBox">
                                                    <table role="presentation" style="width: 100%; border: 0;">
                                                        <c:forEach var="drug" items="${chooseDrugView.generics}">
                                                            <c:url var="genericUrl" value="/rx/searchDrug">
                                                                <c:param name="genericSearch" value="${drug.pKey}"/>
                                                                <c:param name="rx2" value="${chooseDrugView.rxPopup}"/>
                                                                <c:param name="demographicNo" value="${chooseDrugView.demoParam}"/>
                                                            </c:url>
                                                            <c:url var="genericInfoUrl" value="/rx/drugInfo">
                                                                <c:param name="GN" value="${drug.fullName}"/>
                                                            </c:url>
                                                            <tr>
                                                                <td class="${drug.altRow ? 'rx-choose-row-alt' : 'rx-choose-row'}">
                                                                    <a href="${carlos:forHtmlAttribute(genericUrl)}"
                                                                       title="${carlos:forHtmlAttribute(drug.fullName)}">
                                                                        <carlos:encode value="${drug.displayName}" context="html"/>
                                                                    </a>
                                                                    <span>&nbsp;&nbsp;(<a href="${carlos:forHtmlAttribute(genericInfoUrl)}"
                                                                                          data-on-click="rx-choose.info-gn"
                                                                                          data-drug="${carlos:forHtmlAttribute(drug.fullName)}"><fmt:message key="ChooseDrug.msgInfo"/></a>)</span>
                                                                </td>
                                                            </tr>
                                                        </c:forEach>
                                                    </table>
                                                </div>
                                            </td>
                                            <td>
                                                <div class="ChooseDrugBox">
                                                    <table role="presentation" style="width: 100%; border: 0;">
                                                        <c:forEach var="drug" items="${chooseDrugView.brands}">
                                                            <c:url var="brandInfoUrl" value="/rx/drugInfo">
                                                                <c:param name="BN" value="${drug.pKey}"/>
                                                            </c:url>
                                                            <tr>
                                                                <td class="${drug.altRow ? 'rx-choose-row-alt' : 'rx-choose-row'}">
                                                                    <c:choose>
                                                                        <c:when test="${chooseDrugView.rxPopup}">
                                                                            <button type="button" class="ChooseDrugName"
                                                                                    data-on-click="rx-choose.pick-popup"
                                                                                    data-drug-id="${carlos:forHtmlAttribute(drug.pKey)}"
                                                                                    data-drug-name="${carlos:forHtmlAttribute(drug.fullName)}"><carlos:encode value="${drug.fullName}" context="html"/></button>
                                                                        </c:when>
                                                                        <c:otherwise>
                                                                            <%-- Choosing stages the drug (a POST), so the name is a button styled as the link it was. --%>
                                                                            <button type="button" class="ChooseDrugName"
                                                                                    data-on-click="rx-choose.pick"
                                                                                    data-drug-id="${carlos:forHtmlAttribute(drug.pKey)}"
                                                                                    data-drug-name="${carlos:forHtmlAttribute(drug.fullName)}"
                                                                                    title="${carlos:forHtmlAttribute(drug.fullName)}"><carlos:encode value="${drug.fullName}" context="html"/></button>
                                                                        </c:otherwise>
                                                                    </c:choose>
                                                                    <span>&nbsp;&nbsp;(<a href="${carlos:forHtmlAttribute(brandInfoUrl)}"
                                                                                          data-on-click="rx-choose.info-bn"
                                                                                          data-drug="${carlos:forHtmlAttribute(drug.pKey)}"><fmt:message key="ChooseDrug.msgInfo"/></a>)</span>
                                                                </td>
                                                            </tr>
                                                        </c:forEach>
                                                    </table>
                                                </div>
                                            </td>
                                        </tr>
                                    </table>
                                </c:when>
                                <c:when test="${not chooseDrugView.searchNotSubmitted}">
                                    <div class="LeftMargin">
                                        <fmt:message key="ChooseDrug.msgSearchNoResults"/>
                                    </div>
                                </c:when>
                            </c:choose>
                            <br/>
                            <form id="chooseDrugForm" method="post" action="${carlos:forHtmlAttribute(chooseDrugView.chooseDrugUrl)}" style="display:none;">
                                <input type="hidden" name="BN" value=""/>
                                <input type="hidden" name="drugId" value=""/>
                                <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(chooseDrugView.demoParam)}"/>
                            </form>
                            <div class="LeftMargin">
                                <c:if test="${not chooseDrugView.rxPopup}">
                                    <button type="button" class="ChooseDrugName" data-on-click="rx-choose.custom">
                                        <fmt:message key="ChooseDrug.msgDrugNotFound"/>
                                    </button>
                                </c:if>
                            </div>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <div class="ChooseDrugBox">
                                <table role="presentation" style="width: 100%; border: 0;">
                                    <c:forEach var="drug" items="${chooseDrugView.classes}">
                                        <c:url var="classUrl" value="/rx/searchDrug">
                                            <c:param name="genericSearch" value="${drug.pKey}"/>
                                            <c:param name="rx2" value="${chooseDrugView.rxPopup}"/>
                                            <c:param name="demographicNo" value="${chooseDrugView.demoParam}"/>
                                        </c:url>
                                        <c:url var="classInfoUrl" value="/rx/drugInfo">
                                            <c:param name="BN" value="${drug.pKey}"/>
                                        </c:url>
                                        <tr>
                                            <td class="${drug.altRow ? 'rx-choose-row-alt' : 'rx-choose-row'}">
                                                <a href="${carlos:forHtmlAttribute(classUrl)}">
                                                    <carlos:encode value="${drug.displayName}" context="html"/>
                                                </a>
                                                <span>&nbsp;&nbsp;(<a href="${carlos:forHtmlAttribute(classInfoUrl)}"
                                                                      data-on-click="rx-choose.info-bn"
                                                                      data-drug="${carlos:forHtmlAttribute(drug.pKey)}"><fmt:message key="ChooseDrug.msgInfo"/></a>)</span>
                                            </td>
                                        </tr>
                                    </c:forEach>
                                </table>
                            </div>
                        </td>
                    </tr>
                    <!----End new rows here-->
                    <tr style="height: 100%">
                        <td></td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td style="height: 0%; border-bottom: 2px solid #A9A9A9; border-top: 2px solid #A9A9A9;"></td>
            <td style="height: 0%; border-bottom: 2px solid #A9A9A9; border-top: 2px solid #A9A9A9;"></td>
        </tr>
        <tr>
            <td style="width: 100%; height: 0%" colspan="2">&nbsp;</td>
        </tr>
        <tr>
            <td style="width: 100%; height: 0%; padding: 5px; background-color: #DCDCDC;" colspan="2"></td>
        </tr>
    </table>
    </body>
</html>
