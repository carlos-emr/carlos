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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="source" tagdir="/WEB-INF/tags" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.javascript.calendar" var="calendarLang"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="EditAllergies.title"/></title>
        <carlos:stylesheet href="/css/allergies.css"/>
        <carlos:stylesheet href="/css/rx/showAllergies.css"/>
        <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
        <%-- Tags every Rx request from this page with its patient (per-patient Rx state, #3875). --%>
        <carlos:script src="/share/javascript/rx-patient-context.js" defer="defer"
                       data-demographic-no="${page.demoNo}"
                       data-chart-context="${page.chartContext}"/>
        <%-- Shows failed dialogue requests and saves in the page, keeping the entered values (#3355, #3488). --%>
        <carlos:script src="/share/javascript/rx-allergy-dialog.js" defer="defer"/>
        <%@ include file="allergyDialog.jspf" %>
        <carlos:script src="/share/javascript/rx-allergy-submit.js" defer="defer"/>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <c:choose>
            <c:when test="${calendarLang eq 'calendar-fr.js'}">
                <carlos:script src="/share/calendar/lang/calendar-fr.js" defer="defer"/>
            </c:when>
            <c:when test="${calendarLang eq 'calendar-es.js'}">
                <carlos:script src="/share/calendar/lang/calendar-es.js" defer="defer"/>
            </c:when>
            <c:when test="${calendarLang eq 'calendar-pl.js'}">
                <carlos:script src="/share/calendar/lang/calendar-pl.js" defer="defer"/>
            </c:when>
            <c:when test="${calendarLang eq 'calendar-pt.js'}">
                <carlos:script src="/share/calendar/lang/calendar-pt.js" defer="defer"/>
            </c:when>
            <c:otherwise>
                <carlos:script src="/share/calendar/lang/calendar-en.js" defer="defer"/>
            </c:otherwise>
        </c:choose>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/rx/showAllergies.js" defer="defer"/>
        <carlos:script src="/js/rx/addReaction.js" defer="defer"/>
    </head>
    <body>
        <div><source:cdsSourceFields demographicNo="${carlos:forHtmlAttribute(page.demoNo)}" category="AllergiesAndAdverseReactions"/></div>
        <carlos:messages value="${page.errorMessages}" cssClass="rx-error-messages"/>
        <carlos:messages value="${page.infoMessages}" cssClass="rx-info-messages"/>

        <table id="AutoNumber1" data-start="rx.showAllergies" data-settings="${carlos:forJsonAttribute(page.settings)}">
            <tr id="allergiesRowOne">
                <td colspan="2">
                    <jsp:include page="/rx/TopLinksFragment">
                        <jsp:param value="Allergies" name="title"/>
                        <jsp:param value="${page.surname}, ${page.firstName}" name="patientName"/>
                        <jsp:param value="${page.sex}" name="sex"/>
                        <jsp:param value="${page.age}" name="age"/>
                        <jsp:param value="${page.demoNo}" name="demographicNo"/>
                    </jsp:include>
                </td>
            </tr>
            <tr>
                <td id="allergiesColumnOneRowTwo">
                    <jsp:include page="/rx/ViewSideLinksEditFavorites2"/>
                </td>
                <td id="allergiesColumnTwoRowTwo">
                    <table>
                        <tr class="DivCCBreadCrumbs">
                            <td>
                                <a href="${pageContext.request.contextPath}/rx/searchDrug?demographicNo=${carlos:forUriComponent(page.demoNo)}"><fmt:message key="SearchDrug.title"/></a>
                                &nbsp;&gt;&nbsp;
                                <b><fmt:message key="EditAllergies.title"/></b>
                            </td>
                        </tr>
                        <tr class="DivContentSectionHead">
                            <td><fmt:message key="EditAllergies.section1Title"/></td>
                        </tr>
                        <tr id="patientDataRow">
                            <td>
                                <table>
                                    <tr>
                                        <td>
                                            <b><fmt:message key="SearchDrug.nameText"/></b>
                                            <carlos:encode value="${page.surname}" context="html"/>, <carlos:encode value="${page.firstName}" context="html"/><br/>
                                        </td>
                                        <td>&nbsp;</td>
                                        <td><b>Age:</b> <carlos:encode value="${page.age}" context="html"/><br/></td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr>
                            <td class="DivContentSectionHead">
                                <fmt:message key="EditAllergies.section2Title"/>
                                <span class="view_menu">View:
                                    <c:forEach items="${page.tabs}" var="tab">
                                        <c:choose>
                                            <c:when test="${tab.current}">
                                                <span class="view_selected"><carlos:encode value="${tab.name}" context="html"/></span>
                                            </c:when>
                                            <c:otherwise>
                                                <span class="view_menu"><a href="${pageContext.request.contextPath}/rx/showAllergy?demographicNo=${carlos:forUriComponent(page.demoNo)}&amp;view=${carlos:forUriComponent(tab.name)}"><carlos:encode value="${tab.name}" context="html"/></a></span>
                                            </c:otherwise>
                                        </c:choose>
                                    </c:forEach>
                                </span>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <table border="0">
                                    <tr>
                                        <td class="Step1Text">
                                            <table class="allergy_legend" cellspacing="0">
                                                <tr>
                                                    <td><b>Legend:</b></td>
                                                    <td><table class="colour_codes rx-sev-1"><tr><td></td></tr></table></td>
                                                    <td>Mild</td>
                                                    <td><table class="colour_codes rx-sev-2"><tr><td></td></tr></table></td>
                                                    <td>Moderate</td>
                                                    <td><table class="colour_codes rx-sev-3"><tr><td></td></tr></table></td>
                                                    <td>Severe</td>
                                                </tr>
                                            </table>

                                            <table class="allergy_table">
                                                <tr>
                                                    <td><b>Status</b></td>
                                                    <td><b>Entry Date</b></td>
                                                    <td><b>Last Updated Date</b></td>
                                                    <td><b>Description</b></td>
                                                    <td><b>Allergy Type</b></td>
                                                    <td><b>Non-Drug</b></td>
                                                    <td><b>Severity</b></td>
                                                    <td><b>Onset of Reaction</b></td>
                                                    <td><b>Reaction</b></td>
                                                    <td><b>Start Date</b></td>
                                                    <td><b>Life Stage</b></td>
                                                    <td><b>Age Of Onset</b></td>
                                                    <td><b>Action</b></td>
                                                </tr>
                                                <c:forEach items="${page.entries}" var="allergy">
                                                    <tr class="${carlos:forHtmlAttribute(allergy.rowClass)}" id="allergy_${carlos:forHtmlAttribute(allergy.allergyId)}">
                                                        <td><carlos:encode value="${allergy.statusLabel}" context="html"/></td>
                                                        <td><carlos:encode value="${allergy.entryDate}" context="html"/></td>
                                                        <td><carlos:encode value="${allergy.lastUpdateDate}" context="html"/></td>
                                                        <c:choose>
                                                            <c:when test="${allergy.showDinTitle}">
                                                                <td title="Din: ${carlos:forHtmlAttribute(allergy.din)}"><carlos:encode value="${allergy.description}" context="html"/></td>
                                                            </c:when>
                                                            <c:otherwise>
                                                                <td><carlos:encode value="${allergy.description}" context="html"/></td>
                                                            </c:otherwise>
                                                        </c:choose>
                                                        <td><carlos:encode value="${allergy.typeDescription}" context="html"/></td>
                                                        <td>
                                                            <c:choose>
                                                                <c:when test="${allergy.nonDrugNotSet}"><i>&lt;Not Set&gt;</i></c:when>
                                                                <c:when test="${allergy.nonDrugTrue}">*</c:when>
                                                            </c:choose>
                                                        </td>
                                                        <td class="${carlos:forHtmlAttribute(allergy.severityClass)}${allergy.severeActive ? ' rx-sev-severe-active' : ''}"><carlos:encode value="${allergy.severityDescription}" context="html"/></td>
                                                        <td><carlos:encode value="${allergy.onsetDescription}" context="html"/></td>
                                                        <td><carlos:encode value="${allergy.reaction}" context="html"/></td>
                                                        <td><carlos:encode value="${allergy.startDate}" context="html"/></td>
                                                        <td><carlos:encode value="${allergy.lifeStageDescription}" context="html"/></td>
                                                        <td><carlos:encode value="${allergy.ageOfOnset}" context="html"/></td>
                                                        <td>
                                                            <c:choose>
                                                                <c:when test="${not allergy.ownRecord}">
                                                                    <a target="_blank" rel="noopener"
                                                                       href="${pageContext.request.contextPath}/rx/showAllergy?demographicNo=${carlos:forUriComponent(allergy.ownerDemographicNo)}&amp;view=All"><fmt:message key="carlosrx.reviewOwner"/></a>
                                                                </c:when>
                                                                <c:when test="${page.canChangeAllergyStatus}">
                                                                    <a href="#" class="deleteAllergyLink"
                                                                       data-on-click="rx.changeAllergyStatus"
                                                                       data-url="${carlos:forHtmlAttribute(allergy.statusUrl)}"
                                                                       data-params="${carlos:forHtmlAttribute(allergy.statusParams)}"><carlos:encode value="${allergy.actionLabel}" context="html"/></a>
                                                                    <c:if test="${not allergy.archived}">
                                                                        |
                                                                        <c:choose>
                                                                            <c:when test="${allergy.typeMissing}">
                                                                                <fmt:message key="carlosrx.allergyTypeMissing"/>
                                                                            </c:when>
                                                                            <c:otherwise>
                                                                                <a href="#" class="modifyAllergyLink"
                                                                                   data-on-click="rx.modifyAllergy"
                                                                                   data-params="${carlos:forHtmlAttribute(allergy.modifyParams)}">Modify</a>
                                                                            </c:otherwise>
                                                                        </c:choose>
                                                                    </c:if>
                                                                </c:when>
                                                            </c:choose>
                                                        </td>
                                                    </tr>
                                                </c:forEach>
                                            </table>

                                            <table class="allergy_legend" cellspacing="0">
                                                <tr>
                                                    <td><b>Legend:</b></td>
                                                    <td><table class="colour_codes rx-sev-1"><tr><td></td></tr></table></td>
                                                    <td>Mild</td>
                                                    <td><table class="colour_codes rx-sev-2"><tr><td></td></tr></table></td>
                                                    <td>Moderate</td>
                                                    <td><table class="colour_codes rx-sev-3"><tr><td></td></tr></table></td>
                                                    <td>Severe</td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>

                        <tr id="addAllergyInterface">
                            <td>
                                <form action="${pageContext.request.contextPath}/rx/searchAllergy" id="searchAllergy2"
                                      data-on-submit="rx.submitSearchForm">
                                    <input type="hidden" name="iNKDA" value="${carlos:forHtmlAttribute(page.nkdaId)}"/>
                                    <input type="hidden" name="hasDrugAllergy" value="${page.hasDrugAllergy ? 'true' : 'false'}"/>
                                    <table>
                                        <tr>
                                            <th>Add an Allergy</th>
                                        </tr>
                                        <tr id="allergyQuickButtonRow">
                                            <td>
                                                <input type="button" class="ControlPushButton" data-on-click="rx.addCustomNkda" value="NKDA"/>
                                                <input type="button" class="ControlPushButton" data-on-click="rx.addPenicillinAllergy" value="Penicillin"/>
                                                <input type="button" class="ControlPushButton" data-on-click="rx.addSulfaAllergy" value="Sulfa"/>
                                            </td>
                                        </tr>
                                        <c:if test="${page.identifiersUnresolved}">
                                            <tr>
                                                <td>
                                                    <div id="allergyIdentifiersNotice" class="allergyRequestStatus" role="alert">
                                                        <fmt:message key="rx.showAllergies.identifiersUnresolved"/>
                                                    </div>
                                                </td>
                                            </tr>
                                        </c:if>
                                        <tr>
                                            <td>
                                                <div id="allergyRequestStatus" class="allergyRequestStatus rx-hidden" role="alert"
                                                     aria-live="assertive"></div>
                                            </td>
                                        </tr>
                                        <tr>
                                            <td id="addAllergyDialogue"></td>
                                        </tr>
                                        <tr id="allergySearchCriteraRow">
                                            <td>
                                                <div id="allergySearchSelectors">
                                                    <input type="checkbox" name="type4" value="true" id="type4" checked="checked"/>
                                                    <label for="type4">Drug Classes</label>
                                                    <input type="checkbox" name="type3" value="true" id="type3"/>
                                                    <label for="type3">Ingredients</label>
                                                    <input type="checkbox" name="type2" value="true" id="type2"/>
                                                    <label for="type2">Generic Names</label>
                                                    <input type="checkbox" name="type1" value="true" id="type1"/>
                                                    <label for="type1">Brand Names</label>
                                                    <input type="checkbox" name="typeSelectAll" id="typeSelectAll" data-on-change="rx.toggleTypeSelectAll"/>
                                                    <label for="typeSelectAll">All</label>
                                                </div>
                                                <input type="text" name="searchString" size="16" id="searchString" maxlength="16"/>
                                                <input type="button" value="Search" id="searchStringButton" class="ControlPushButton" data-on-click="rx.searchAllergies"/>
                                                OR
                                                <input type="button" class="ControlPushButton" data-on-click="rx.addCustomAllergy" value="Custom Allergy"/>
                                            </td>
                                        </tr>
                                    </table>
                                </form>
                            </td>
                        </tr>
                        <tr>
                            <td id="searchResultsContainer"></td>
                        </tr>
                    </table>
                </td>
            </tr>
        </table>
    </body>
</html>
