<%-- Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. --%>
<%-- Read-only pregnancy history, forwarded only after patient and module authorization.
     Required model attribute: page (PregnancyListViewModel). saved=true marks the
     POST/redirect/GET confirmation and triggers only a same-patient opener navbar refresh. --%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <title>Pregnancy history</title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:script src="/js/pregnancy.js" defer="defer"/>
</head>
<body class="container p-3" data-patient="${carlos:forHtmlAttribute(page.demographicNo)}" data-saved="${page.saved ? 'true' : 'false'}">
<h1>Pregnancy history</h1>
<c:if test="${page.saved}"><p role="status">Pregnancy saved.</p></c:if>
<c:if test="${page.canWrite}">
<nav aria-label="Add pregnancy">
    <c:forEach items="${page.addChoices}" var="choice">
        <a href="${carlos:forHtmlAttribute(choice.url)}">Add <carlos:encode value="${choice.label}"/></a>
    </c:forEach>
</nav>
</c:if>
<c:choose>
    <c:when test="${empty page.episodes}"><p>No pregnancy episodes recorded.</p></c:when>
    <c:otherwise>
        <table class="table"><caption>Current and completed pregnancies</caption>
            <thead><tr><th scope="col">Type</th><th scope="col">Status</th><th scope="col">Start date</th><th scope="col">Completion date</th></tr></thead>
            <tbody>
            <c:forEach items="${page.episodes}" var="episode">
                <tr data-episode-id="${carlos:forHtmlAttribute(episode.id)}">
                    <td><a href="${carlos:forHtmlAttribute(episode.url)}"><carlos:encode value="${episode.description}"/></a></td>
                    <td><carlos:encode value="${episode.status}"/></td>
                    <td><carlos:encode value="${episode.startDate}"/></td>
                    <td><carlos:encode value="${episode.endDate}"/></td>
                </tr>
            </c:forEach>
            </tbody>
        </table>
    </c:otherwise>
</c:choose>
</body>
</html>
