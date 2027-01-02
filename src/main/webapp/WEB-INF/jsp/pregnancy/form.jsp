<%-- Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. --%>
<%-- Read-only Add/episode view for an authorized patient. The controller supplies page
     (PregnancyFormViewModel). Only the explicit POST form writes; current episodes offer
     completion and completed episodes are read-only. --%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <title>Pregnancy</title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
</head>
<body class="container p-3">
<h1><c:choose><c:when test="${page.creating}">Add pregnancy</c:when><c:otherwise>Pregnancy episode</c:otherwise></c:choose></h1>
<p><carlos:encode value="${page.description}"/></p>
<c:if test="${not page.creating}"><p>Status: <carlos:encode value="${page.status}"/></p></c:if>
<form method="post" action="${carlos:forHtmlAttribute(page.actionUrl)}">
    <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>">
    <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(page.demographicNo)}">
    <c:choose>
        <c:when test="${page.creating}">
            <input type="hidden" name="${carlos:forHtmlAttribute(page.formSubmissionParameter)}" value="${carlos:forHtmlAttribute(page.formSubmissionToken)}">
            <input type="hidden" name="code" value="${carlos:forHtmlAttribute(page.code)}">
        </c:when>
        <c:otherwise>
            <input type="hidden" name="episodeId" value="${carlos:forHtmlAttribute(page.episodeId)}">
        </c:otherwise>
    </c:choose>
    <div class="mb-3"><label for="startDate">Start date</label>
        <c:choose>
            <c:when test="${page.creating and page.editable}">
                <input id="startDate" name="startDate" type="date" required value="${carlos:forHtmlAttribute(page.startDate)}">
            </c:when>
            <c:otherwise>
                <input id="startDate" name="startDate" type="date" required value="${carlos:forHtmlAttribute(page.startDate)}" readonly>
            </c:otherwise>
        </c:choose>
    </div>
    <c:if test="${not page.creating}">
        <div class="mb-3"><label for="endDate">Completion date</label>
            <c:choose>
                <c:when test="${page.editable}">
                    <input id="endDate" name="endDate" type="date" required value="${carlos:forHtmlAttribute(page.endDate)}">
                </c:when>
                <c:otherwise>
                    <input id="endDate" name="endDate" type="date" required value="${carlos:forHtmlAttribute(page.endDate)}" readonly>
                </c:otherwise>
            </c:choose>
        </div>
    </c:if>
    <div class="mb-3"><label for="notes">Notes</label>
        <c:choose>
            <c:when test="${page.editable}">
                <textarea id="notes" name="notes" rows="6" cols="60" maxlength="65535"><carlos:encode value="${page.notes}"/></textarea>
            </c:when>
            <c:otherwise>
                <textarea id="notes" name="notes" rows="6" cols="60" maxlength="65535" readonly><carlos:encode value="${page.notes}"/></textarea>
            </c:otherwise>
        </c:choose>
    </div>
    <c:if test="${page.editable}"><button type="submit" class="btn btn-primary"><c:choose><c:when test="${page.creating}">Create pregnancy</c:when><c:otherwise>Complete pregnancy</c:otherwise></c:choose></button></c:if>
    <a href="${carlos:forHtmlAttribute(page.historyUrl)}">Pregnancy history</a>
</form>
</body>
</html>
