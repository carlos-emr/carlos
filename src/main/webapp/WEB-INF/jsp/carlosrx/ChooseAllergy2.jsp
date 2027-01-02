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
    Displays catalogue and custom allergen choices for the authorised patient. The search action
    supplies the search results. Choosing a match sends its ID, name and type to the reaction form.

    @since 2026-12-26
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="ChooseAllergy.title"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/css/rx/showAllergies.css"/>
        <carlos:stylesheet href="/carlosrx/styles.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/carlosrx/js/rx.js" defer="defer"/>
        <%-- Tags every Rx request from this page with its patient (per-patient Rx state, #3875). --%>
        <carlos:script src="/carlosrx/js/rx-patient-context.js" defer="defer"
                       data-demographic-no="${page.demoNo}"
                       data-chart-context="${page.chartContext}"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/rx/chooseAllergy.js" defer="defer"/>
    </head>
    <body>
    <form id="addReactionForm" method="post" action="${carlos:forHtmlAttribute(page.addReactionUrl)}" class="rx-hidden">
        <input type="hidden" name="ID" value=""/>
        <input type="hidden" name="type" value=""/>
        <input type="hidden" name="name" value=""/>
        <input type="hidden" name="atc" value=""/>
        <%-- form.submit() skips the submit listener, so the patient is carried explicitly (#3875). --%>
        <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(page.demoNo)}"/>
    </form>

    <table role="presentation" id="AutoNumber1" class="rx-layout rx-allergy-layout"
           data-start="rx.chooseAllergy" data-settings="${carlos:forJsonAttribute(page.settings)}">
        <jsp:include page="/carlosrx/TopLinksFragment"/>
        <tr>
            <jsp:include page="/carlosrx/ViewSideLinksNoEditFavorites2"/>
            <td class="rx-allergy-col-main">
                <table role="presentation" class="rx-layout rx-allergy-layout">
                    <tr>
                        <td class="rx-allergy-col-zero">
                            <div class="DivCCBreadCrumbs">
                                <a href="${pageContext.request.contextPath}/carlosrx/searchDrug?demographicNo=${carlos:forUriComponent(page.demoNo)}"><fmt:message key="SearchDrug.title"/></a>&nbsp;&gt;&nbsp;
                                <a href="${carlos:forHtmlAttribute(page.backUrl)}"><fmt:message key="EditAllergies.title"/></a>&nbsp;&gt;&nbsp;
                                <b><fmt:message key="ChooseAllergy.title"/></b>
                            </div>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <div class="DivContentTitle"><fmt:message key="ChooseAllergy.title"/></div>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <div class="DivContentSectionHead"><fmt:message key="ChooseAllergy.section1Title"/></div>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <form id="RxSearchAllergyForm" name="RxSearchAllergyForm"
                                  action="${carlos:forHtmlAttribute(page.searchUrl)}" method="post"
                                  data-on-submit="rx.submitAllergySearch">
                                <table role="presentation">
                                    <tr>
                                        <td><label for="searchString">Search:</label></td>
                                        <td><input type="text" name="searchString" size="16" id="searchString" maxlength="16"/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="submit" name="submit" value="Search" class="ControlPushButton"/></td>
                                        <td>
                                            <input type="button" class="ControlPushButton" data-on-click="rx.resetSearch" value="Reset"/>
                                            <input type="button" class="ControlPushButton" data-on-click="rx.addCustomAllergy" value="Custom Allergy"/>
                                            <c:choose>
                                                <c:when test="${page.nkdaDisabled}">
                                                    <input type="button" class="ControlPushButton" data-on-click="rx.addCustomNkda" value="NKDA" disabled="disabled"/>
                                                </c:when>
                                                <c:otherwise>
                                                    <input type="button" class="ControlPushButton" data-on-click="rx.addCustomNkda" value="NKDA"/>
                                                </c:otherwise>
                                            </c:choose>
                                            <input type="button" class="ControlPushButton" data-on-click="rx.addPenicillinAllergy" value="Penicillin"/>
                                            <input type="button" class="ControlPushButton" data-on-click="rx.addSulfaAllergy" value="Sulfa"/>
                                        </td>
                                    </tr>
                                </table>
                                &nbsp;
                                <table role="presentation" class="rx-padded rx-allergy-categories">
                                    <tr>
                                        <td colspan="4">Search the following categories: <i>(Listed general to specific)</i></td>
                                    </tr>
                                    <tr>
                                        <td><label><input type="checkbox" name="type4" value="true"/> Drug Classes</label></td>
                                        <td><label><input type="checkbox" name="type3" value="true"/> Ingredients</label></td>
                                        <td><label><input type="checkbox" name="type2" value="true"/> Generic Names</label></td>
                                        <td><label><input type="checkbox" name="type1" value="true"/> Brand Names</label></td>
                                    </tr>
                                    <tr>
                                        <td colspan="4">
                                            <input type="button" class="ControlPushButton" data-on-click="rx.selectAllTypes" value="Select All"/>
                                            <input type="button" class="ControlPushButton" data-on-click="rx.clearAllTypes" value="Clear All"/>
                                        </td>
                                    </tr>
                                </table>
                            </form>
                        </td>
                    </tr>
                    <tr>
                        <td id="searchResultsContainer">
                            <table role="presentation">
                                <tr>
                                    <td>
                                        <div class="DivContentSectionHead"><fmt:message key="ChooseAllergy.section2Title"/></div>
                                    </td>
                                </tr>
                                <tr>
                                    <td>
                                        <div class="LeftMargin">
                                            <c:choose>
                                                <c:when test="${page.searchUnavailable}">
                                                    <div role="alert"><fmt:message key="rx.allergyDialog.msgSearchUnavailable"/></div>
                                                </c:when>
                                                <c:when test="${page.emptyResults}">
                                                    Search returned no results. Revise your search and try again.
                                                </c:when>
                                                <c:otherwise>
                                                    <c:if test="${page.classesIncomplete}">
                                                        <div role="alert"><fmt:message key="ChooseAllergy.classesUnavailable"/></div>
                                                    </c:if>
                                                    <c:if test="${page.flatResults}">
                                                        <c:forEach var="allergy" items="${page.flatChoices}">
                                                            <button type="button" class="rx-link"
                                                                    data-on-click="rx.chooseAllergen"
                                                                    data-id="${carlos:forHtmlAttribute(allergy.drugrefId)}"
                                                                    data-type="${carlos:forHtmlAttribute(allergy.typeCode)}"
                                                                    data-desc="${carlos:forHtmlAttribute(allergy.description)}">
                                                                <carlos:encode value="${allergy.description}" context="html"/>
                                                            </button>
                                                            <c:forEach var="drugClass" items="${allergy.drugClasses}">
                                                                &nbsp;&nbsp;&nbsp;
                                                                <button type="button" class="rx-link rx-allergy-class-link"
                                                                        data-on-click="rx.chooseAllergen"
                                                                        data-id="${carlos:forHtmlAttribute(drugClass.id)}"
                                                                        data-type="10"
                                                                        data-desc="${carlos:forHtmlAttribute(drugClass.name)}">
                                                                    <carlos:encode value="${drugClass.name}" context="html"/>
                                                                </button>
                                                            </c:forEach>
                                                            <br/>
                                                        </c:forEach>
                                                    </c:if>

                                                    <c:if test="${not page.flatResults}">
                                                        <c:forEach var="group" items="${page.categoryGroups}">
                                                            <div class="DivContentSectionHead">
                                                                <button type="button" class="rx-link"
                                                                        data-on-click="rx.toggleAllergySection"
                                                                        data-type="${carlos:forHtmlAttribute(group.typeCode)}">
                                                                    <img border="0" alt="Toggle section"
                                                                         id="${carlos:forHtmlAttribute(group.typeCode)}_img"
                                                                         src="${pageContext.request.contextPath}/images/${group.expanded ? 'collapser' : 'expander'}.png"/>
                                                                </button>
                                                                <carlos:encode value="${group.label}" context="html"/>
                                                            </div>
                                                            <div id="${carlos:forHtmlAttribute(group.typeCode)}_content"
                                                                 class="${group.contentVisible ? 'rx-allergy-section-expanded' : 'rx-allergy-section-collapsed'}">
                                                                <c:forEach var="allergy" items="${group.entries}">
                                                                    <button type="button" class="rx-link"
                                                                            data-on-click="rx.chooseAllergen"
                                                                            data-id="${carlos:forHtmlAttribute(allergy.drugrefId)}"
                                                                            data-type="${carlos:forHtmlAttribute(allergy.typeCode)}"
                                                                            data-desc="${carlos:forHtmlAttribute(allergy.description)}">
                                                                        <carlos:encode value="${allergy.description}" context="html"/>
                                                                    </button>
                                                                    <c:forEach var="drugClass" items="${allergy.drugClasses}">
                                                                        &nbsp;&nbsp;&nbsp;
                                                                        <button type="button" class="rx-link rx-allergy-class-link"
                                                                                data-on-click="rx.chooseAllergen"
                                                                                data-id="${carlos:forHtmlAttribute(drugClass.id)}"
                                                                                data-type="10"
                                                                                data-desc="${carlos:forHtmlAttribute(drugClass.name)}">
                                                                            <carlos:encode value="${drugClass.name}" context="html"/>
                                                                        </button>
                                                                    </c:forEach>
                                                                    <br/>
                                                                </c:forEach>
                                                            </div>
                                                        </c:forEach>
                                                    </c:if>
                                                </c:otherwise>
                                            </c:choose>
                                        </div>

                                        <a class="ControlPushButton" href="${carlos:forHtmlAttribute(page.backUrl)}">Back to View Allergies</a>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                    <tr class="rx-allergy-full-height">
                        <td></td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td class="rx-allergy-divider"></td>
            <td class="rx-allergy-divider"></td>
        </tr>
        <tr>
            <td colspan="2" class="rx-allergy-spacer">&nbsp;</td>
        </tr>
        <tr>
            <td class="rx-allergy-footer" colspan="2"></td>
        </tr>
    </table>
    </body>
</html>
