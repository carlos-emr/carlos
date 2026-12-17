<!DOCTYPE html>
<%-- SPDX-License-Identifier: GPL-2.0-or-later
     Copyright (c) 2026 CARLOS Contributors. All Rights Reserved. --%>
<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<%-- The version query changes with the assets' bytes (MyCarlosSendAssets). --%>
<% pageContext.setAttribute("mycarlosSendVersion", io.github.carlos_emr.carlos.integration.patientportal.web.MyCarlosSendAssets.version(application)); %>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8">
    <title><fmt:message key="mycarlos.delivery.title"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctx)}/share/css/mycarlos-send.css?v=${carlos:forUriComponent(mycarlosSendVersion)}">
</head>
<body>
<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>
<main class="mycarlos-send" id="mycarlos-send" data-context="${carlos:forHtmlAttribute(ctx)}"
      data-patient="${carlos:forHtmlAttribute(demographicNo)}" data-document="${carlos:forHtmlAttribute(documentId)}"
      data-delivery="${carlos:forHtmlAttribute(deliveryId)}" data-next="${carlos:forHtmlAttribute(nextCursor)}"
      data-stopped="${not empty sending and sending.stopped}">
    <header><h1><fmt:message key="mycarlos.delivery.title"/></h1>
        <p class="document-title" data-mycarlos-part="document-title"><carlos:encode value="${documentTitle}"/></p>
        <c:if test="${available}"><p><fmt:message key="mycarlos.delivery.serviceDate"/>: <span id="delivery-service-date" data-mycarlos-part="service-date"><c:choose>
            <c:when test="${empty serviceDate}"><fmt:message key="mycarlos.delivery.dateNotRecorded"/></c:when>
            <c:otherwise><carlos:encode value="${serviceDate}"/></c:otherwise>
        </c:choose></span></p></c:if></header>
    <p><fmt:message key="mycarlos.delivery.description"/></p>
    <c:if test="${available and not empty staffState and staffState.kind == 'DEMO'}"><p id="delivery-state" class="delivery-warning"><fmt:message key="${staffState.stateKey}"/></p></c:if>
    <div id="delivery-message" class="delivery-message" data-mycarlos-part="message" role="status" aria-live="polite"></div>
    <%-- The patient's own "stop sending" (or its undo), from the portal's delivery feed. Only the patient lifts it. --%>
    <p id="delivery-sending" data-mycarlos-part="sending-line" role="status" class="${not empty sending and sending.stopped ? 'delivery-warning' : ''}" ${empty sending ? 'hidden' : ''}><c:if test="${not empty sending}"><%-- fmt:message writes its parameters as HTML content unescaped: the date is HTML-encoded once here. --%><c:set var="sendingAt"><carlos:encode value="${sending.atDate}"/></c:set><c:choose>
        <c:when test="${sending.stopped and sending.fromApp}"><fmt:message key="mycarlos.delivery.sendingStopped.app"><fmt:param value="${sendingAt}"/></fmt:message></c:when>
        <c:when test="${sending.stopped}"><fmt:message key="mycarlos.delivery.sendingStopped.portal"><fmt:param value="${sendingAt}"/></fmt:message></c:when>
        <c:otherwise><fmt:message key="mycarlos.delivery.sendingResumed"><fmt:param value="${sendingAt}"/></fmt:message></c:otherwise>
    </c:choose></c:if></p>
    <c:choose>
        <c:when test="${not available}"><p class="delivery-warning"><fmt:message key="mycarlos.delivery.unavailable"/></p>
            <c:if test="${not empty staffState and (staffState.kind == 'PAUSED' or staffState.kind == 'NOT_ENABLED')}"><p id="delivery-state" class="delivery-warning"><fmt:message key="${staffState.stateKey}"/><c:if test="${not empty staffState.reasonKey}">: <fmt:message key="${staffState.reasonKey}"/></c:if></p></c:if></c:when>
        <c:otherwise>
            <form id="delivery-form" data-mycarlos-part="form" method="post" action="${carlos:forHtmlAttribute(ctx)}/demographic/PortalDelivery">
                <label for="delivery-device"><fmt:message key="mycarlos.delivery.device"/></label>
                <select id="delivery-device" data-mycarlos-part="device" name="deviceKeyId" required ${empty devices ? 'disabled' : ''}>
                    <c:forEach items="${devices}" var="device">
                        <option value="${carlos:forHtmlAttribute(device.deviceKeyId)}"><carlos:encode value="${device.acceptedAt}"/> · <carlos:encode value="${device.fingerprint}"/></option>
                    </c:forEach>
                </select>
                <p id="delivery-no-device" data-mycarlos-part="no-device" ${empty devices ? '' : 'hidden'}><fmt:message key="mycarlos.delivery.noDevice"/></p>
                <div class="delivery-actions">
                    <button type="submit" id="delivery-send" data-mycarlos-part="send" ${empty devices or (not empty sending and sending.stopped) ? 'disabled' : ''}><fmt:message key="mycarlos.delivery.send"/></button>
                    <button type="button" id="delivery-check" data-mycarlos-part="check"><fmt:message key="mycarlos.delivery.check"/></button>
                    <a id="delivery-new" data-mycarlos-part="new" href="${carlos:forHtmlAttribute(ctx)}/demographic/PortalDelivery?demographicNo=${carlos:forUriComponent(demographicNo)}&amp;documentId=${carlos:forUriComponent(documentId)}"><fmt:message key="mycarlos.delivery.new"/></a>
                </div>
            </form>
            <section aria-labelledby="delivery-history-title">
                <h2 id="delivery-history-title"><fmt:message key="mycarlos.delivery.recent"/></h2>
                <table><thead><tr><th scope="col"><fmt:message key="mycarlos.delivery.queued"/></th>
                    <th scope="col"><fmt:message key="mycarlos.delivery.status"/></th></tr></thead>
                    <tbody id="delivery-history" data-mycarlos-part="history">
                    <c:forEach items="${deliveries}" var="row">
                        <tr data-delivery="${carlos:forHtmlAttribute(row.deliveryId)}" data-device="${carlos:forHtmlAttribute(row.deviceKeyId)}" data-status="${carlos:forHtmlAttribute(row.status)}"><td><carlos:encode value="${row.queuedAt}"/></td>
                            <td><fmt:message key="mycarlos.delivery.status.${row.status}"/></td></tr>
                    </c:forEach>
                    </tbody>
                </table>
                <p id="delivery-empty" data-mycarlos-part="empty" ${empty deliveries ? '' : 'hidden'}><fmt:message key="mycarlos.delivery.empty"/></p>
                <button type="button" id="delivery-more" data-mycarlos-part="more" ${empty nextCursor ? 'hidden' : ''}><fmt:message key="mycarlos.delivery.more"/></button>
            </section>
        </c:otherwise>
    </c:choose>
    <div id="delivery-copy" data-mycarlos-part="copy" hidden>
        <c:forEach items="${['staged','waiting','picked_up','expired','removed','fenced','error']}" var="status">
            <span data-status="${carlos:forHtmlAttribute(status)}"><fmt:message key="mycarlos.delivery.status.${status}"/></span>
        </c:forEach>
        <span data-copy="dateNotRecorded"><fmt:message key="mycarlos.delivery.dateNotRecorded"/></span>
        <span data-copy="retry"><fmt:message key="mycarlos.delivery.retry"/></span>
        <span data-copy="retried"><fmt:message key="mycarlos.delivery.retried"/></span>
        <span data-copy="error"><fmt:message key="mycarlos.delivery.error"/></span>
        <span data-copy="sync"><fmt:message key="mycarlos.delivery.syncWarning"/></span>
        <span data-copy="busy"><fmt:message key="mycarlos.delivery.busy"/></span>
        <span data-copy="sending"><fmt:message key="mycarlos.delivery.sending"/></span>
        <span data-copy="sent"><fmt:message key="mycarlos.delivery.sent"/></span>
        <%-- Templates: the script puts the date where {0} is. --%>
        <span data-copy="stoppedPortal"><fmt:message key="mycarlos.delivery.sendingStopped.portal"><fmt:param value="{0}"/></fmt:message></span>
        <span data-copy="stoppedApp"><fmt:message key="mycarlos.delivery.sendingStopped.app"><fmt:param value="{0}"/></fmt:message></span>
        <span data-copy="resumed"><fmt:message key="mycarlos.delivery.sendingResumed"><fmt:param value="{0}"/></fmt:message></span>
    </div>
</main>
<script src="${carlos:forHtmlAttribute(ctx)}/share/javascript/demographic/mycarlos-send.js?v=${carlos:forUriComponent(mycarlosSendVersion)}"></script>
</body>
</html>
