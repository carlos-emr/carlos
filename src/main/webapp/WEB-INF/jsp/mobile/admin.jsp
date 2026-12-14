<%--
  SPDX-License-Identifier: GPL-2.0-or-later
  Copyright (C) 2026 CARLOS Contributors
--%>
<%--
  Manage access to CARLOS EMR for the registered mobile client.
  Display registration and issuance state. Support verified enrolment and withdrawal.
  MobileStaff supplies mobileRegistration, mobileIssuance, mobileEnrolment and mobileRows as request attributes.
  @since 2026.08
--%>
<%@ page contentType="text/html; charset=UTF-8" session="false" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LocaleUtils" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<% pageContext.setAttribute("pageLocale", LocaleUtils.resolveBundleLocale(request)); %>
<fmt:setLocale value="${pageLocale}"/>
<fmt:setBundle basename="oscarResources"/>
<!doctype html>
<html lang="${carlos:forHtmlAttribute(pageLocale.language)}">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title><fmt:message key="mobile.admin.title"/></title>
    <link rel="stylesheet" href="<c:url value='/library/bootstrap/5.3.8/css/bootstrap.min.css'/>">
</head>
<body>
<main class="container py-4">
    <h1><fmt:message key="mobile.admin.title"/></h1>
    <p id="mobile-registration"><fmt:message key="mobile.admin.state${mobileRegistration}"/></p>
    <p id="mobile-issuance">
        <c:choose>
            <c:when test="${mobileIssuance}"><fmt:message key="mobile.admin.msgIssuing"/></c:when>
            <c:otherwise><fmt:message key="mobile.admin.msgPaused"/></c:otherwise>
        </c:choose>
    </p>
    <c:if test="${mobileEnrolment}">
        <h2><fmt:message key="mobile.admin.sectionEnrol"/></h2>
        <p><fmt:message key="mobile.admin.msgVerify"/></p>
        <fmt:message key="mobile.admin.tooltipKey" var="keyHint"/>
        <form method="post" class="row g-3 mb-5">
            <input type="hidden" name="${carlos:forHtmlAttribute(mobileCsrfName)}" value="${carlos:forHtmlAttribute(mobileCsrfToken)}">
            <label class="col-md-4"><fmt:message key="mobile.admin.labelLogin"/> <input class="form-control" name="login" required></label>
            <label class="col-md-4"><fmt:message key="mobile.admin.labelProvider"/> <input class="form-control" name="provider" required></label>
            <label class="col-md-4"><fmt:message key="mobile.admin.labelFacility"/> <input class="form-control" name="facility" required></label>
            <label><fmt:message key="mobile.admin.labelKey"/>
                <input class="form-control" name="key" required pattern="[A-Za-z0-9_\-]{43}"
                       title="${carlos:forHtmlAttribute(keyHint)}">
            </label>
            <label><input type="checkbox" name="verified" value="verified" required> <fmt:message key="mobile.admin.labelVerified"/></label>
            <div><button class="btn btn-primary" name="operation" value="enrol"><fmt:message key="mobile.admin.btnEnrol"/></button></div>
        </form>
    </c:if>
    <h2><fmt:message key="mobile.admin.sectionAssignments"/></h2>
    <c:if test="${empty mobileRows}"><p><fmt:message key="mobile.admin.msgEmpty"/></p></c:if>
    <c:forEach items="${mobileRows}" var="row">
        <section class="border-bottom py-3">
            <fmt:message key="mobile.admin.status${row.status}" var="deviceStatus"/>
            <p><fmt:message key="mobile.admin.labelAssignment">
                <fmt:param value="${carlos:forHtml(row.login)}"/>
                <fmt:param value="${carlos:forHtml(row.provider)}"/>
                <fmt:param value="${carlos:forHtml(row.facility)}"/>
                <fmt:param value="${carlos:forHtml(deviceStatus)}"/>
                <fmt:param value="${carlos:forHtml(row.expires)}"/>
            </fmt:message></p>
            <code><carlos:encode value="${row.key}"/></code>
            <c:if test="${mobileCanWrite}">
                <form method="post">
                    <input type="hidden" name="${carlos:forHtmlAttribute(mobileCsrfName)}" value="${carlos:forHtmlAttribute(mobileCsrfToken)}">
                    <input type="hidden" name="ref" value="${carlos:forHtmlAttribute(row.assignment)}">
                    <button class="btn btn-outline-danger my-2" name="operation" value="device"><fmt:message key="mobile.admin.btnDevice"/>
                        <span class="visually-hidden">
                            <fmt:message key="mobile.admin.labelDevice">
                                <fmt:param value="${carlos:forHtml(row.deviceReference)}"/>
                                <fmt:param value="${carlos:forHtml(row.login)}"/>
                                <fmt:param value="${carlos:forHtml(row.facility)}"/>
                            </fmt:message>
                            <c:if test="${not empty row.grant}">
                                <fmt:message key="mobile.admin.labelIncluding">
                                    <fmt:param value="${carlos:forHtml(row.reference)}"/>
                                </fmt:message>
                            </c:if>
                        </span>
                    </button>
                </form>
            </c:if>
            <c:if test="${not empty row.grant}">
                <p><fmt:message key="mobile.admin.labelGrant">
                    <fmt:param value="${carlos:forHtml(row.reference)}"/>
                    <fmt:param value="${carlos:forHtml(row.issued)}"/>
                    <fmt:param value="${carlos:forHtml(row.grantExpiry)}"/>
                </fmt:message></p>
                <p><fmt:message key="mobile.admin.labelScopes"/> <carlos:encode value="${row.scopes}"/></p>
                <c:if test="${mobileCanWrite}">
                    <form method="post">
                        <input type="hidden" name="${carlos:forHtmlAttribute(mobileCsrfName)}" value="${carlos:forHtmlAttribute(mobileCsrfToken)}">
                        <input type="hidden" name="ref" value="${carlos:forHtmlAttribute(row.grant)}">
                        <button class="btn btn-outline-danger" name="operation" value="grant"><fmt:message key="mobile.admin.btnGrant"/>
                            <span class="visually-hidden"><carlos:encode value="${row.reference}"/></span>
                        </button>
                    </form>
                </c:if>
            </c:if>
        </section>
    </c:forEach>
    <c:if test="${mobileCanWrite and not empty mobileClient}">
        <h2 class="mt-5"><fmt:message key="mobile.admin.sectionDisable"><fmt:param><carlos:encode value="${mobileClient}"/></fmt:param></fmt:message></h2>
        <p><fmt:message key="mobile.admin.msgDisable"/></p>
        <form method="post">
            <input type="hidden" name="${carlos:forHtmlAttribute(mobileCsrfName)}" value="${carlos:forHtmlAttribute(mobileCsrfToken)}">
            <button class="btn btn-danger" name="operation" value="client"><fmt:message key="mobile.admin.btnClient"/></button>
        </form>
    </c:if>
</main>
</body>
</html>
