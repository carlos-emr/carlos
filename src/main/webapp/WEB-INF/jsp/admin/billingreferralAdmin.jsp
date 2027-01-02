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
    Referral directory: search and edit specialists, select a session checklist,
    and print complete label batches (up to the configured batch limit).
    Parameters: nameQuery and referral search filters are read by the controller.
    The controller keeps the selected specialists in the session.
    @since 2026-09-19
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <title><fmt:message key="admin.admin.billingreferralAdmin"/></title>
        <carlos:stylesheet href="/share/css/OscarStandardLayout.css" type="text/css"/>
        <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/admin/billingreferralAdmin.js" defer="defer"/>
        <carlos:script src="/js/referral-label-checklist.js" defer="defer"/>
    <%@ include file="/WEB-INF/jsp/common/carlosTableAssets.jspf" %>
</head>

    <body vlink="#0000FF" class="BodyStyle">

    <table class="MainTable">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn"><fmt:message key="global.admin"/></td>
            <td class="MainTableTopRowRightColumn">
                <table class="TopStatusBar" style="width: 100%;">
                    <tr>
                        <td><fmt:message key="admin.admin.billingreferralAdmin"/></td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td class="MainTableLeftColumn" valign="top" width="160px;">&nbsp;
            </td>
            <td class="MainTableRightColumn" valign="top">


                <form id="referralSearch" action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/admin/ManageBillingReferralSearch">
                    <input type="text" name="nameQuery" id="nameQuery" placeholder="<fmt:message key='admin.billingreferralAdmin.placeholder.nameOrReferralId'/>"
                           value="${carlos:forHtmlAttribute(name)}">
                    &nbsp;
                    <input type="text" name="specialtyQuery" id="specialtyQuery" placeholder="<fmt:message key='admin.billingreferralAdmin.placeholder.specialty'/>"
                           value="${carlos:forHtmlAttribute(specialty)}">
                    &nbsp;
                    <input type="text" name="addressQuery" id="addressQuery" placeholder="<fmt:message key='admin.billingreferralAdmin.placeholder.address'/>"
                           value="${carlos:forHtmlAttribute(address)}">
                    &nbsp;
                    <fmt:message key="admin.billingreferralAdmin.label.includeHidden"/>:
                    <input type="checkbox" name="showHidden"
                           id="showHidden" ${showHidden ? 'checked="checked"' : ''} />

                    <input type="submit" style="border:1px solid #666666;" value="<fmt:message key='admin.billingreferralAdmin.btnSearch'/>" />
                    <input type="submit" style="border:1px solid #666666;" data-on-click="admin.billingreferral.clear" value="<fmt:message key='admin.billingreferralAdmin.btnClear'/>" />
                    <input type="submit" style="border:1px solid #666666;"
                                   data-on-click="admin.billingreferral.add"
                                   data-url="${pageContext.request.contextPath}/encounter/oscarConsultationRequest/config/ViewAddSpecialist"
                                   value="<fmt:message key='admin.billingreferralAdmin.btnAdd'/>" />
                </form>
                <br/>
                <div id="serverTableRegion" data-server-page-region>
                <c:if test="${not empty referrals}">
                <table class="its" style="border:1px solid #666666; width:99%;margin-top:2px;" id="referral" data-carlos-table data-page-size="0" data-default-sort="0" data-default-order="ascending">
<thead><tr>


                    <th scope="col"></th>
                    <th scope="col"></th>
                    <th scope="col"><fmt:message key='admin.billingreferralAdmin.col.firstName'/></th>
                    <th scope="col"><fmt:message key='admin.billingreferralAdmin.col.lastName'/></th>
                    <th scope="col"><fmt:message key='admin.billingreferralAdmin.col.specialty'/></th>
                    <th scope="col"><fmt:message key='admin.billingreferralAdmin.col.address'/></th>
                    <th scope="col"><fmt:message key='admin.billingreferralAdmin.col.phone'/></th>
                    <th scope="col"><fmt:message key='admin.billingreferralAdmin.col.fax'/></th>
                    <th scope="col"><fmt:message key='admin.billingreferralAdmin.col.label'/></th>
                </tr></thead>
<tbody><c:forEach var="referral" items="${referrals}" varStatus="tableRowStatus"><tr class="${tableRowStatus.count % 2 == 0 ? 'even' : 'odd'}">
                    <td><input type="checkbox" id="referral-select-${carlos:forHtmlAttribute(referral.id)}"
                               name="checked_${carlos:forHtmlAttribute(referral.id)}"
                               ${selectedReferralIds.contains(referral.id) ? 'checked' : ''}
                               data-referral-id="${carlos:forHtmlAttribute(referral.id)}"/>
                        <label class="table-selection-label" for="referral-select-${carlos:forHtmlAttribute(referral.id)}"><fmt:message key="dms.incomingDocs.select"/> ${carlos:forHtml(referral.firstName)} ${carlos:forHtml(referral.lastName)}</label></td>
                    <td><a href="${pageContext.request.contextPath}/encounter/EditSpecialists?specId=${carlos:forUriComponent(referral.id)}"
                           data-on-click="open-window" data-window="ps_add" data-window-size="1024x625"><carlos:encode value="${empty referral.referralNo ? 'N/A' : referral.referralNo}"/></a></td>
                    <td data-sort-value="${carlos:forHtmlAttribute(carlos:tableSortValue(referral.firstName))}" data-sort-type="${carlos:tableSortType(referral.firstName)}">${carlos:forHtml(referral.firstName)}</td>
                    <td data-sort-value="${carlos:forHtmlAttribute(carlos:tableSortValue(referral.lastName))}" data-sort-type="${carlos:tableSortType(referral.lastName)}">${carlos:forHtml(referral.lastName)}</td>
                    <td data-sort-value="${carlos:forHtmlAttribute(carlos:tableSortValue(referral.specialtyType))}" data-sort-type="${carlos:tableSortType(referral.specialtyType)}">${carlos:forHtml(referral.specialtyType)}</td>
                    <td data-sort-value="${carlos:forHtmlAttribute(carlos:tableSortValue(referral.streetAddress))}" data-sort-type="${carlos:tableSortType(referral.streetAddress)}">${carlos:forHtml(referral.streetAddress)}</td>
                    <td data-sort-value="${carlos:forHtmlAttribute(carlos:tableSortValue(referral.phoneNumber))}" data-sort-type="${carlos:tableSortType(referral.phoneNumber)}">${carlos:forHtml(referral.phoneNumber)}</td>
                    <td data-sort-value="${carlos:forHtmlAttribute(carlos:tableSortValue(referral.faxNumber))}" data-sort-type="${carlos:tableSortType(referral.faxNumber)}">${carlos:forHtml(referral.faxNumber)}</td>
                    <td><c:url var="tableColumnUrl" value="/printReferralLabelAction"><c:param name="billingreferralNo" value="${referral.id}"/></c:url><a href="${carlos:forHtmlAttribute(tableColumnUrl)}"><fmt:message key="admin.billingreferralAdmin.label.link"/></a></td>
                </tr></c:forEach></tbody>
</table>
                </c:if>
<c:if test="${empty referrals}"><fmt:message key="table.msg.emptyList"/></c:if>
<%@ include file="/WEB-INF/jspf/server-table-page.jspf" %>
</div>
            </td>
        </tr>
        <tr>
            <td class="MainTableBottomRowLeftColumn">&nbsp;</td>
            <td class="MainTableBottomRowRightColumn">
                <fmt:message key="admin.billingreferralAdmin.msgNone" var="emptyLabelList"/>
                <div id="checked_items" data-empty="${carlos:forHtmlAttribute(emptyLabelList)}" data-revision="${carlos:forHtmlAttribute(labelsRevision)}"
                     data-update-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/admin/ManageBillingReferralUpdateLabelList"
                     data-print-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/printReferralLabelChecklist">
                    <br/>
                    <h3><fmt:message key="admin.billingreferralAdmin.heading.selectedSpecialists"/></h3>
                    <br/>
                    <table id="checked_items_tbl">
                        <tbody>
                        <c:forEach var="label" items="${labels}">
                        <tr>
                            <td><carlos:encode value="${label.formattedName}"/></td>
                        </tr>
                        </c:forEach>
                        <c:if test="${empty labels}">
                        <tr>
                            <td><fmt:message key="admin.billingreferralAdmin.msgNone"/></td>
                        </tr>
                        </c:if>
                        </tbody>
                    </table>
                </div>
                <br/>
                <div id="labelUpdateError" role="alert" hidden>
                    <fmt:message key="admin.billingreferralAdmin.updateFailed"/>
                    <button type="button" id="retryLabelUpdate"><fmt:message key="admin.billingreferralAdmin.retryUpdate"/></button>
                </div>
                <div id="labelBatchFull" role="alert" hidden><fmt:message key="admin.billingreferralAdmin.batchFull"/></div>
                <fmt:message key="admin.billingreferralAdmin.batchLimit" var="batchLimitText"><fmt:param value="${carlos:forHtmlAttribute(labelsPerBatch)}"/></fmt:message>
                <p><carlos:encode value="${batchLimitText}"/></p>
                <input type="button" value="<fmt:message key='admin.billingreferralAdmin.btnGenerateLabels'/>" id="printReferralLabels"/>
                <input type="button" value="<fmt:message key='admin.billingreferralAdmin.btnClearList'/>" id="clearReferralLabels"/>

            </td>
        </tr>
        <tr>
            <td class="MainTableBottomRowLeftColumn">&nbsp;</td>

            <td class="MainTableBottomRowRightColumn">&nbsp;</td>
        </tr>
    </table>
    </body>
</html>
