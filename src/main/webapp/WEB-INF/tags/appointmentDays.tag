<%-- Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later --%>
<%@ tag body-content="empty" pageEncoding="UTF-8" %>
<%@ attribute name="days" type="java.util.Map" required="true" %>
<%@ attribute name="providerRole" type="java.lang.String" required="true" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources" var="labels"/>
<c:forEach var="day" items="${days}">
    <c:if test="${day.key ne 'prov_no' and not empty day.value}">
        <c:set var="menuId" value="menu_${providerRole}_${fn:substringBefore(day.key, ',')}"/>
        <c:set var="dateLabel" value="${fn:substringAfter(day.key, ',')}"/>
        <button type="button" class="record-appointment-day" aria-haspopup="dialog"
                aria-controls="${carlos:forHtmlAttribute(menuId)}" hidden>
            ${carlos:forHtml(dateLabel)}
        </button>
        <dialog class="record-appointment-times" id="${carlos:forHtmlAttribute(menuId)}"
                aria-labelledby="${carlos:forHtmlAttribute(menuId)}-title" closedby="any">
            <h3 id="${carlos:forHtmlAttribute(menuId)}-title">
                <fmt:message bundle="${labels}" key="demographic.record.availableAppointments"/>
                (${carlos:forHtml(dateLabel)})
            </h3>
            <ul>
                <c:forEach var="slot" items="${day.value}">
                    <li>[${carlos:forHtml(fn:substringAfter(slot.key, ','))}]
                        <a href="#" data-popup="page" data-popup-url="${carlos:forHtmlAttribute(slot.value)}"
                           data-height="400" data-width="780">${carlos:forHtml(fn:substringBefore(slot.key, ','))}</a>
                    </li>
                </c:forEach>
            </ul>
            <button type="button" class="btn btn-primary btn-sm">
                <fmt:message bundle="${labels}" key="global.close"/>
            </button>
        </dialog>
    </c:if>
</c:forEach>
