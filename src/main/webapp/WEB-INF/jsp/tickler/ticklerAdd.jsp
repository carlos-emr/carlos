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
    ticklerAdd.jsp - Add a new tickler reminder

    Purpose:
    Renders ${page} (TicklerAddViewModel) prepared by TicklerWindowController and
    TicklerAddViewModelAssembler, delegating all client behaviour to
    js/tickler/ticklerAdd.js and js/tickler/ticklerAttachmentsDialog.js.

    @since CARLOS EMR 2026
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="tickler.ticklerAdd.phSearchDemographic" var="searchPlaceholder"/>
<fmt:message key="tickler.ticklerAdd.btnSearch" var="searchButtonLabel"/>
<fmt:message key="tickler.ticklerAdd.btnSubmit" var="submitLabel"/>
<fmt:message key="tickler.ticklerAdd.btnWriteSubmit" var="writeSubmitLabel"/>
<fmt:message key="tickler.ticklerEdit.suggestedText" var="suggestedTextLabel"/>
<fmt:message key="global.btnBack" var="backLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="tickler.ticklerAdd.title"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/css/tickler/ticklerAdd.css"/>
    <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
    <carlos:script src="/share/javascript/tickler-validation.js" defer="defer"/>
    <carlos:script src="/share/javascript/tickler-calendar.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/tickler/ticklerAdd.js" defer="defer"/>
</head>
<body>
<div class="container tickler-add-container" data-start="tickler.add"
     data-settings="${carlos:forJsonAttribute(page.settings)}">
    <div class="page-header-bar">
        <h2 class="page-header-title"><fmt:message key="tickler.ticklerAdd.titleHeading"/></h2>
    </div>
    <form name="ADDAPPT" method="post" action="${pageContext.request.contextPath}/demographic/DemographicSearchChoosePatient"
          data-on-submit="tickler.preparePatientSearch">
        <input type="hidden" name="ticklerMessage" value="${carlos:forHtmlAttribute(page.suggestedMessage)}">
        <input type="hidden" name="ticklerOriginalPatient" value="${carlos:forHtmlAttribute(page.requestDemographicNo)}">
        <input type="hidden" name="ticklerDraftDate" value="">
        <input type="hidden" name="ticklerDraftPriority" value="">
        <input type="hidden" name="taskTo" ${page.taskToDisabled ? 'disabled' : ''} value="${carlos:forHtmlAttribute(page.taskToParam)}">
        <input type="hidden" name="orderby" value="last_name">
        <input type="hidden" name="search_mode" value="${carlos:forHtmlAttribute(page.searchMode)}">
        <input type="hidden" name="originalpage" value="${carlos:forHtmlAttribute(page.originalPage)}">
        <input type="hidden" name="limit1" value="0">
        <input type="hidden" name="limit2" value="5">
        <input type="hidden" name="appointment_date" value="2002-10-01">
        <input type="hidden" name="status" value="t">
        <input type="hidden" name="start_time" value="10:45">
        <input type="hidden" name="type" value="">
        <input type="hidden" name="duration" value="15">
        <input type="hidden" name="end_time" value="10:59">
        <input type="hidden" name="demographic_no" readonly value="">
        <input type="hidden" name="location" tabindex="4" value="">
        <input type="hidden" name="resources" tabindex="5" value="">
        <input type="hidden" name="user_id" readonly value="oscardoc, doctor">
        <input type="hidden" name="createdatetime" readonly value="2002-10-1 17:53:50">
        <input type="hidden" name="provider_no" value="115">
        <input type="hidden" name="creator" value="oscardoc, doctor">
        <input type="hidden" name="remarks" value="">
        <input type="hidden" name="parentAjaxId" value="${carlos:forHtmlAttribute(page.parentAjaxId)}">
        <input type="hidden" name="updateParent" value="${carlos:forHtmlAttribute(page.updateParent)}">
        <table class="table table-sm" role="presentation">
            <tr>
                <td colspan="2">
                    <div id="error" class="alert alert-danger tickler-hidden" role="alert"></div>
                </td>
            </tr>
            <c:if test="${page.patientDroppedForDocument}">
                <tr>
                    <td colspan="2">
                        <div id="choosePatientForDocument" class="alert alert-warning" role="alert"><fmt:message key="tickler.ticklerAdd.msgChoosePatientForDocument"/></div>
                    </td>
                </tr>
            </c:if>
            <tr>
                <td class="tickler-label tickler-label-col"><label for="ticklerKeyword"><fmt:message key="tickler.ticklerAdd.formDemoName"/>:</label></td>
                <td class="tickler-value-col">
                    <div class="input-group">
                        <input type="text" id="ticklerKeyword" class="form-control" name="keyword"
                               placeholder="${carlos:forHtmlAttribute(searchPlaceholder)}"
                               size="25" value="${carlos:forHtmlAttribute(page.demoName)}">
                        <input type="submit" name="Submit" class="btn btn-primary"
                               value="${carlos:forHtmlAttribute(searchButtonLabel)}">
                    </div>
                </td>
            </tr>
        </table>
    </form>

    <form name="serviceform" method="post" action="${pageContext.request.contextPath}/tickler/DbTicklerAdd">
        <input type="hidden" name="parentAjaxId" value="${carlos:forHtmlAttribute(page.parentAjaxId)}">
        <input type="hidden" name="updateParent" value="${carlos:forHtmlAttribute(page.updateParent)}">
        <input type="hidden" name="writeToEncounter" value="false">
        <input type="hidden" name="user_no" value="${carlos:forHtmlAttribute(page.userNo)}">

        <table class="table table-sm" role="presentation">
            <tr>
                <td class="tickler-label tickler-label-col"><fmt:message key="tickler.ticklerAdd.formChartNo"/>:</td>
                <td class="tickler-value-col"><span><input type="hidden" name="demographic_no"
                    value="${carlos:forHtmlAttribute(page.demoNoValue)}"><carlos:encode value="${page.chartNo}"/></span>
                </td>
            </tr>

            <tr>
                <td class="tickler-label"><label for="ticklerServiceDate"><fmt:message key="tickler.ticklerAdd.formServiceDate"/></label></td>
                <td><input type="date" id="ticklerServiceDate" class="form-control" name="xml_appointment_date"
                           value="${carlos:forHtmlAttribute(page.xmlAppointmentDate)}">
                    <div id="quickPickDateOptions" class="grid"></div>
                </td>
            </tr>
            <tr>
                <td class="tickler-label"><label for="ticklerPriority"><fmt:message key="tickler.ticklerMain.Priority"/>:</label></td>
                <td>
                    <select id="ticklerPriority" name="priority" class="form-select">
                        <option value="High" ${page.priority eq 'High' ? 'selected' : ''}><fmt:message key="tickler.ticklerMain.priority.high"/></option>
                        <option value="Normal" ${page.priority eq 'Normal' ? 'selected' : ''}><fmt:message key="tickler.ticklerMain.priority.normal"/></option>
                        <option value="Low" ${page.priority eq 'Low' ? 'selected' : ''}><fmt:message key="tickler.ticklerMain.priority.low"/></option>
                    </select>
                </td>
            </tr>

            <tr>
                <td class="tickler-label"><span id="ticklerAssignedToLabel"><fmt:message key="tickler.ticklerAdd.assignTaskTo"/></span>:</td>
                <td>
                    <c:if test="${page.unavailableTaskAssignee}">
                        <div class="alert alert-warning" role="alert"><fmt:message key="tickler.ticklerAdd.msgMustAssignProvider"/></div>
                    </c:if>
                    <c:choose>
                        <c:when test="${page.multisitesEnabled}">
                            <div id="selectWrapper">
                                <label for="site" class="visually-hidden"><fmt:message key="tickler.ticklerAdd.selectClinic"/></label>
                                <select id="site" class="form-select" name="site" data-on-change="tickler.changeSite">
                                    <option value="none" class="tickler-site-option-default"><fmt:message key="tickler.ticklerAdd.selectClinic"/></option>
                                    <c:forEach items="${page.sites}" var="site">
                                        <option value="${carlos:forHtmlAttribute(site.name)}"
                                                style="background-color: ${carlos:forHtmlAttribute(site.bgColor)}"><carlos:encode value="${site.name}"/></option>
                                    </c:forEach>
                                </select>

                                <select name="task_assigned_to" id="task_assigned_to" aria-labelledby="ticklerAssignedToLabel" class="form-select"></select>

                                <h4 id="preferenceLink" class="tickler-hidden"><small><button type="button" class="link-button" data-on-click="tickler.toggleWrappers"><fmt:message key="tickler.ticklerAdd.linkPreference"/></button></small></h4>
                            </div>

                            <div id="nameWrapper" class="tickler-hidden">
                                <h4><c:choose><c:when test="${page.taskToIsMrp}"><fmt:message key="tickler.ticklerAdd.msgPreferenceMRP"/></c:when><c:otherwise><carlos:encode value="${page.taskToName}"/></c:otherwise></c:choose> <small><button type="button" class="link-button" data-on-click="tickler.toggleWrappers"><fmt:message key="tickler.ticklerAdd.linkChange"/></button></small></h4>
                                <input type="hidden" id="taskToBin" value="${carlos:forHtmlAttribute(page.taskTo)}">
                                <input type="hidden" id="taskToNameBin" value="${carlos:forHtmlAttribute(page.taskToNameBinValue)}">
                            </div>
                        </c:when>
                        <c:otherwise>
                            <select name="task_assigned_to" id="singleSiteTaskAssignedTo" aria-labelledby="ticklerAssignedToLabel" class="form-select" required="required">
                                <option value="" ${empty page.taskTo ? 'selected' : ''}><fmt:message key="tickler.recipient.required"/></option>
                                <c:forEach items="${page.activeProviders}" var="provider">
                                    <option value="${carlos:forHtmlAttribute(provider.providerNo)}" ${provider.selected ? 'selected' : ''}><carlos:encode value="${provider.lastName}"/>, <carlos:encode value="${provider.firstName}"/></option>
                                </c:forEach>
                            </select>
                        </c:otherwise>
                    </c:choose>

                    <c:if test="${empty page.taskTo}">
                        <div role="alert"><fmt:message key="tickler.recipient.required"/></div>
                    </c:if>
                    <input type="hidden" name="docType" value="${carlos:forHtmlAttribute(page.docType)}">
                    <input type="hidden" name="docId" value="${carlos:forHtmlAttribute(page.docId)}">
                </td>
            </tr>
            <tr>
                <td class="tickler-label"><a href="${carlos:forHtmlAttribute(page.suggestedTextUrl)}"
                    data-on-click="open-window" data-window="tickler_suggested_text" data-window-size="680x400"
                    class="tickler-bold-link"><fmt:message key="tickler.ticklerEdit.suggestedText"/></a>:</td>
                <td>
                    <select name="suggestedText" class="form-select" data-on-change="tickler.pasteMessageText"
                            aria-label="${carlos:forHtmlAttribute(suggestedTextLabel)}">
                        <option value="">---</option>
                        <c:forEach items="${page.suggestedTexts}" var="text">
                            <option><carlos:encode value="${text}"/></option>
                        </c:forEach>
                    </select>
                </td>
            </tr>

            <tr>
                <td class="tickler-label"><fmt:message key="tickler.attachments.label"/>:</td>
                <td>
                    <%@ include file="/WEB-INF/jsp/tickler/ticklerAttachmentsPanel.jspf" %>
                </td>
            </tr>
            <tr>
                <td class="tickler-label"><label for="ticklerMessage"><fmt:message key="tickler.ticklerAdd.formReminder"/>:</label></td>
                <td><textarea name="ticklerMessage" id="ticklerMessage" class="form-control"><carlos:encode value="${page.suggestedMessage}"/></textarea>
                </td>
            </tr>
        </table>
        <div class="action-bar-bottom">
            <input type="button" name="Button" class="btn btn-primary"
                   value="${carlos:forHtmlAttribute(submitLabel)}"
                   data-on-click="tickler.save">
            <input type="button" name="Button" class="btn btn-secondary"
                   value="${carlos:forHtmlAttribute(writeSubmitLabel)}"
                   data-on-click="tickler.saveAndWrite">
            <input type="button" name="Button" class="btn btn-secondary"
                   value="${carlos:forHtmlAttribute(backLabel)}"
                   data-on-click="close-window">
        </div>
    </form>
    <%@ include file="/WEB-INF/jsp/tickler/ticklerAttachmentsDialog.jspf" %>
</div>
</body>
</html>
