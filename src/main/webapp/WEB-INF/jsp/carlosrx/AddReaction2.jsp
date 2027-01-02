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
    Renders the reaction form for the patient bound to the Rx request. ID, name and type describe
    the allergen. allergyToArchive identifies an amendment on this chart. A full linked-chart review
    is required before displaying the form or offering a no-known-drug-allergies declaration.

    @since 2026-12-26
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.javascript.calendar" var="calendarLang"/>
<carlos:scriptPolicy/>
<!DOCTYPE HTML>
<html lang="${pageContext.request.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="AddReaction.title"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/css/rx/showAllergies.css"/>
        <carlos:stylesheet href="/carlosrx/styles.css"/>
        <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <%-- Standalone page only: when this form is injected into the allergy page, that page loads
             the same script, since nothing from this head survives the injection (#3355, #3488). --%>
        <carlos:script src="/carlosrx/js/rx-allergy-dialog.js" defer="defer"/>
        <%@ include file="allergyDialog.jspf" %>
        <%@ include file="/WEB-INF/jsp/common/rxAllergySubmit.jspf" %>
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
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/rx/addReaction.js" defer="defer"/>
    </head>
    <body>
    <table role="presentation" id="AutoNumber1" class="rx-layout rx-allergy-layout">
        <jsp:include page="/carlosrx/TopLinksFragment"/>
        <tr>
            <jsp:include page="/carlosrx/ViewSideLinksNoEditFavorites2"/>
            <fmt:message key="carlosrx.nkdaConflict" var="nkdaConflict"/>
            <fmt:message key="carlosrx.replaceNkda" var="replaceNkda"/>
            <td class="rx-allergy-col-main">
                <table role="presentation" class="rx-layout rx-allergy-layout">
                    <tr>
                        <td class="rx-allergy-col-zero">
                            <div class="DivCCBreadCrumbs">
                                <a href="${carlos:forHtmlAttribute(page.searchDrugUrl)}"><fmt:message key="SearchDrug.title"/></a>&nbsp;&gt;&nbsp;
                                <a href="${carlos:forHtmlAttribute(page.breadcrumbListUrl)}"><fmt:message key="EditAllergies.title"/></a>&nbsp;&gt;&nbsp;
                                <b><fmt:message key="AddReaction.title"/></b>
                            </div>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <div class="DivContentSectionHead"><carlos:encode value="${page.name}" context="html"/></div>
                        </td>
                    </tr>
                    <tr>
                        <td id="addAllergyDialogue">
                            <c:choose>
                                <c:when test="${not page.sidebarComplete}">
                                    <p role="alert"><fmt:message key="WriteScript.allergyCheck.failed"/></p>
                                </c:when>
                                <c:otherwise>
                                    <form action="${carlos:forHtmlAttribute(page.formActionUrl)}" method="post"
                                          name="RxAddAllergyForm" id="RxAddAllergyForm"
                                          data-start="rx.addReaction"
                                          data-edit-id="${carlos:forHtmlAttribute(page.allergyToArchive)}"
                                          data-nkda-id="${carlos:forHtmlAttribute(page.localNkdaId)}"
                                          data-nkda-count="${carlos:forHtmlAttribute(page.localNkdaCount)}"
                                          data-nkda-conflict="${page.nkdaConflict ? 'true' : 'false'}"
                                          data-nkda-conflict-message="${carlos:forHtmlAttribute(nkdaConflict)}"
                                          data-replace-nkda-message="${carlos:forHtmlAttribute(replaceNkda)}">
                                        <c:forEach items="${page.linkedNkdaOwnerIds}" var="ownerId">
                                            <p class="caution"><fmt:message key="carlosrx.linkedNkda"/>
                                                <a target="_blank" rel="noopener"
                                                   href="${pageContext.request.contextPath}/carlosrx/allergies?demographicNo=${carlos:forUriComponent(ownerId)}&amp;view=All"><fmt:message key="carlosrx.reviewOwner"/></a>
                                            </p>
                                        </c:forEach>
                                        <%-- One token per rendered dialogue, resent unchanged on every retry by
                                             rx-allergy-dialog.js (it posts the whole form). --%>
                                        <input type="hidden" name="saveToken" id="saveToken" value="${carlos:forHtmlAttribute(page.saveToken)}"/>
                                        <input type="hidden" name="formDemographicNo" value="${carlos:forHtmlAttribute(page.demoNo)}"/>
                                        <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(page.demoNo)}"/>

                                        <table role="presentation">
                                            <tr id="addReactionSubheading">
                                                <td>
                                                    <c:choose>
                                                        <c:when test="${page.editing}">Modify Allergy:</c:when>
                                                        <c:otherwise>Adding Allergy:</c:otherwise>
                                                    </c:choose>
                                                    <carlos:encode value="${page.name}" context="html"/><c:if test="${not empty page.atc}"> (ATC class <carlos:encode value="${page.atc}" context="html"/>)</c:if>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td>
                                                    <label for="reactionDescription" class="label">Reaction: </label>
                                                    <textarea name="reactionDescription" id="reactionDescription" placeholder="Leave blank if the reaction is unknown" cols="40" rows="3"><carlos:encode value="${page.reaction}" context="html"/></textarea>
                                                    <input type="hidden" name="ID" value="${carlos:forHtmlAttribute(page.drugrefId)}"/>
                                                    <input type="hidden" name="name" id="name" value="${carlos:forHtmlAttribute(page.name)}"/>
                                                    <input type="hidden" name="allergyToArchive" id="allergyToArchive" value="${carlos:forHtmlAttribute(page.allergyToArchive)}"/>
                                                    <input type="hidden" name="atc" id="atc" value="${carlos:forHtmlAttribute(page.atc)}"/>
                                                </td>
                                            </tr>

                                            <input type="hidden" name="type" id="type" value="${carlos:forHtmlAttribute(page.typeCode)}"/>

                                            <tr>
                                                <td>
                                                    <label for="startDate" class="label">Start Date:</label>
                                                    <input type="text" name="startDate" id="startDate" size="10" maxlength="10"
                                                           value="${carlos:forHtmlAttribute(page.startDate)}" data-on-blur="rx.checkStartDate"/>
                                                    <img src="${pageContext.request.contextPath}/images/cal.gif" id="startDateCal" alt="Calendar">(yyyy-mm-dd OR yyyy-mm OR yyyy)
                                                </td>
                                            </tr>
                                            <tr>
                                                <td>
                                                    <label for="reaction-ageOfOnset" class="label">Age Of Onset:</label>
                                                    <input type="text" id="reaction-ageOfOnset" name="ageOfOnset" size="4" maxlength="4"
                                                           value="${carlos:forHtmlAttribute(page.ageOfOnset)}" data-on-blur="rx.checkAgeOfOnset"/>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td>
                                                    <label for="reaction-lifeStage" class="label"><fmt:message key="encounter.lifestage.title"/>:</label>
                                                    <select id="reaction-lifeStage" name="lifeStage">
                                                        <c:choose>
                                                            <c:when test="${empty page.lifeStage}"><option value="" selected="selected"><fmt:message key="encounter.lifestage.opt.notset"/></option></c:when>
                                                            <c:otherwise><option value=""><fmt:message key="encounter.lifestage.opt.notset"/></option></c:otherwise>
                                                        </c:choose>
                                                        <c:choose>
                                                            <c:when test="${page.lifeStage eq 'N'}"><option value="N" selected="selected"><fmt:message key="encounter.lifestage.opt.newborn"/></option></c:when>
                                                            <c:otherwise><option value="N"><fmt:message key="encounter.lifestage.opt.newborn"/></option></c:otherwise>
                                                        </c:choose>
                                                        <c:choose>
                                                            <c:when test="${page.lifeStage eq 'I'}"><option value="I" selected="selected"><fmt:message key="encounter.lifestage.opt.infant"/></option></c:when>
                                                            <c:otherwise><option value="I"><fmt:message key="encounter.lifestage.opt.infant"/></option></c:otherwise>
                                                        </c:choose>
                                                        <c:choose>
                                                            <c:when test="${page.lifeStage eq 'C'}"><option value="C" selected="selected"><fmt:message key="encounter.lifestage.opt.child"/></option></c:when>
                                                            <c:otherwise><option value="C"><fmt:message key="encounter.lifestage.opt.child"/></option></c:otherwise>
                                                        </c:choose>
                                                        <c:choose>
                                                            <c:when test="${page.lifeStage eq 'T'}"><option value="T" selected="selected"><fmt:message key="encounter.lifestage.opt.adolescent"/></option></c:when>
                                                            <c:otherwise><option value="T"><fmt:message key="encounter.lifestage.opt.adolescent"/></option></c:otherwise>
                                                        </c:choose>
                                                        <c:choose>
                                                            <c:when test="${page.lifeStage eq 'A'}"><option value="A" selected="selected"><fmt:message key="encounter.lifestage.opt.adult"/></option></c:when>
                                                            <c:otherwise><option value="A"><fmt:message key="encounter.lifestage.opt.adult"/></option></c:otherwise>
                                                        </c:choose>
                                                    </select>
                                                </td>
                                            </tr>

                                            <c:choose>
                                                <c:when test="${page.nkda}">
                                                    <input type="hidden" name="severityOfReaction" id="severityOfReaction" value="4"/>
                                                    <input type="hidden" name="onSetOfReaction" id="onSetOfReaction" value="4"/>
                                                </c:when>
                                                <c:otherwise>
                                                    <tr>
                                                        <td>
                                                            <label for="reaction-severityOfReaction" class="label">Severity Of Reaction:</label>
                                                            <select id="reaction-severityOfReaction" name="severityOfReaction">
                                                                <c:choose>
                                                                    <c:when test="${page.selectedSeverity eq '4'}"><option value="4" selected="selected">Unknown</option></c:when>
                                                                    <c:otherwise><option value="4">Unknown</option></c:otherwise>
                                                                </c:choose>
                                                                <c:choose>
                                                                    <c:when test="${page.selectedSeverity eq '1'}"><option value="1" selected="selected">Mild</option></c:when>
                                                                    <c:otherwise><option value="1">Mild</option></c:otherwise>
                                                                </c:choose>
                                                                <c:choose>
                                                                    <c:when test="${page.selectedSeverity eq '2'}"><option value="2" selected="selected">Moderate</option></c:when>
                                                                    <c:otherwise><option value="2">Moderate</option></c:otherwise>
                                                                </c:choose>
                                                                <c:choose>
                                                                    <c:when test="${page.selectedSeverity eq '3'}"><option value="3" selected="selected">Severe</option></c:when>
                                                                    <c:otherwise><option value="3">Severe</option></c:otherwise>
                                                                </c:choose>
                                                                <c:choose>
                                                                    <c:when test="${page.selectedSeverity eq '5'}"><option value="5" selected="selected">No Reaction</option></c:when>
                                                                    <c:otherwise><option value="5">No Reaction</option></c:otherwise>
                                                                </c:choose>
                                                            </select>
                                                        </td>
                                                    </tr>
                                                    <tr>
                                                        <td>
                                                            <label for="reaction-onSetOfReaction" class="label">Onset Of Reaction:</label>
                                                            <select id="reaction-onSetOfReaction" name="onSetOfReaction">
                                                                <c:choose>
                                                                    <c:when test="${page.selectedOnset eq '4'}"><option value="4" selected="selected">Unknown</option></c:when>
                                                                    <c:otherwise><option value="4">Unknown</option></c:otherwise>
                                                                </c:choose>
                                                                <c:choose>
                                                                    <c:when test="${page.selectedOnset eq '1'}"><option value="1" selected="selected">Immediate</option></c:when>
                                                                    <c:otherwise><option value="1">Immediate</option></c:otherwise>
                                                                </c:choose>
                                                                <c:choose>
                                                                    <c:when test="${page.selectedOnset eq '2'}"><option value="2" selected="selected">Gradual</option></c:when>
                                                                    <c:otherwise><option value="2">Gradual</option></c:otherwise>
                                                                </c:choose>
                                                                <c:choose>
                                                                    <c:when test="${page.selectedOnset eq '3'}"><option value="3" selected="selected">Slow</option></c:when>
                                                                    <c:otherwise><option value="3">Slow</option></c:otherwise>
                                                                </c:choose>
                                                            </select>
                                                        </td>
                                                    </tr>

                                                    <c:choose>
                                                        <c:when test="${page.showNonDrugSelect}">
                                                            <tr>
                                                                <td>
                                                                    <label for="nonDrug" class="label">Non Drug Indicator:</label>
                                                                    <select name="nonDrug" id="nonDrug">
                                                                        <c:choose>
                                                                            <c:when test="${page.keepUnknownNonDrugOption}">
                                                                                <option value="unchanged">Keep unknown</option>
                                                                            </c:when>
                                                                            <c:otherwise>
                                                                                <option value="">Select Below</option>
                                                                            </c:otherwise>
                                                                        </c:choose>
                                                                        <c:choose>
                                                                            <c:when test="${page.nonDrugSelection eq 'on'}">
                                                                                <option value="on" selected="selected">Allergy to non-drug substance</option>
                                                                            </c:when>
                                                                            <c:otherwise>
                                                                                <option value="on">Allergy to non-drug substance</option>
                                                                            </c:otherwise>
                                                                        </c:choose>
                                                                        <c:choose>
                                                                            <c:when test="${page.nonDrugSelection eq 'off'}">
                                                                                <option value="off" selected="selected">Adverse reaction to drug</option>
                                                                            </c:when>
                                                                            <c:otherwise>
                                                                                <option value="off">Adverse reaction to drug</option>
                                                                            </c:otherwise>
                                                                        </c:choose>
                                                                    </select>
                                                                </td>
                                                            </tr>
                                                        </c:when>
                                                        <c:when test="${page.hiddenNonDrugOn}">
                                                            <input type="hidden" name="nonDrug" value="on"/>
                                                        </c:when>
                                                    </c:choose>
                                                </c:otherwise>
                                            </c:choose>

                                            <tr>
                                                <td>
                                                    <div class="allergySaveStatus rx-hidden" role="alert" aria-live="assertive"></div>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td>
                                                    <input type="submit" name="submit" value="${carlos:forHtmlAttribute(page.submitLabel)}" class="ControlPushButton"/>
                                                    <a class="ControlPushButton" id="cancelAddReactionButton"
                                                       href="${carlos:forHtmlAttribute(page.breadcrumbListUrl)}"
                                                       data-on-click="rx.cancelAddReaction"
                                                       data-cancel-url="${carlos:forHtmlAttribute(page.breadcrumbListUrl)}">Cancel</a>
                                                </td>
                                            </tr>
                                        </table>
                                    </form>
                                </c:otherwise>
                            </c:choose>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <a class="ControlPushButton" href="${carlos:forHtmlAttribute(page.breadcrumbListUrl)}">Back to View Allergies</a>
                        </td>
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
