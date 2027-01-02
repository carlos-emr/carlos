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
    The table of the faxes that "Manage Faxes" found, a part of that page and not a page of its own.
    It draws a FaxQueueViewModel. js/manageFaxes.js reads the data attributes.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<table class="table table-striped table-hover table-sm" id="content">
    <thead>
    <tr>
        <th class="small">Type</th>
        <th class="small">User</th>
        <th class="small">Patient</th>
        <th class="small">Recipient</th>
        <th class="small">Status</th>
        <th class="small">Status Message</th>
        <th class="small">Date</th>
        <th class="small">Action</th>
    </tr>
    </thead>
    <tbody>
    <c:forEach items="${page.faxes}" var="fax">
        <c:set var="id" value="${carlos:forHtmlAttribute(fax.id)}"/>
        <tr>
            <td id="faxType_${id}" class="small"><carlos:encode value="${fax.type}"/></td>
            <td class="small"><carlos:encode value="${fax.provider}"/>(<carlos:encode value="${fax.account}"/>)</td>
            <td id="patientName_${id}" class="small"><carlos:encode value="${fax.patient}"/></td>
            <td class="small"><carlos:encode value="${fax.recipient}"/></td>
            <td id="status_${id}" class="small"><carlos:encode value="${fax.status}"/></td>
            <td class="small" title="${carlos:forHtmlAttribute(fax.statusText)}" style="max-width: 150px; width: 100px; text-overflow: ellipsis; overflow: hidden;"><carlos:encode value="${fax.statusText}"/></td>
            <td class="small"><carlos:encode value="${fax.date}"/></td>
            <td class="small">
                <div class="btn-group" data-job-id="${id}" data-status="status_${id}">
                    <button class="btn btn-link btn-view" title="Open a preview image of this fax" type="button" data-fax-action="view">view</button>
                    <c:if test="${fax.buttons.resend}">
                        <button class="btn btn-link btn-resend" title="Re-send this fax to the fax gateway service for delivery" id="resend_${id}" type="button" data-fax-action="resend" data-destination="${carlos:forHtmlAttribute(fax.destination)}">resend</button>
                    </c:if>
                    <c:if test="${fax.buttons.resolve}">
                        <button class="btn btn-link btn-complete" title="Clear the error status of this fax" id="complete_${id}" type="button" data-fax-action="complete">resolve</button>
                    </c:if>
                    <c:if test="${fax.buttons.verify}">
                        <button type="button" class="btn btn-link" data-fax-action="delivered">verify delivered</button>
                        <button type="button" class="btn btn-link" data-fax-action="notDelivered">verify not delivered</button>
                    </c:if>
                    <c:if test="${fax.buttons.cancel}">
                        <button class="btn btn-link btn-cancel" data-local-only="${carlos:forHtmlAttribute(fax.buttons.cancelLocally)}" id="cancel_${id}" type="button" data-fax-action="cancel"><c:choose><c:when test="${fax.buttons.cancelLocally}"><fmt:message key="admin.manageFaxes.localCancel"/></c:when><c:otherwise>cancel</c:otherwise></c:choose></button>
                    </c:if>
                </div>
            </td>
        </tr>
    </c:forEach>
    </tbody>
</table>
