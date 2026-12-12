<%-- SPDX-License-Identifier: GPL-2.0-or-later
     Copyright (C) 2026 CARLOS Contributors --%>
<%@ page contentType="text/html; charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="model" value="${requestScope.phoneReview}"/>
<c:set var="q" value="${model.query()}"/>
<c:set var="list" value="${q.list().name()}"/>
<c:url var="review" value="/admin/phoneReview"/>
<!doctype html>
<html lang="${carlos:forHtmlAttribute(pageContext.response.locale.language)}">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta name="referrer" content="no-referrer">
    <title><fmt:message key="phone.review.title"/></title>
    <link href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
</head>
<body>
<main class="container-fluid py-3">
    <h1 class="h3"><fmt:message key="phone.review.title"/></h1>
    <c:choose>
        <c:when test="${model.noRun()}">
            <p class="alert alert-warning"><fmt:message key="phone.review.noRun"/></p>
        </c:when>
        <c:when test="${model.waiting() gt 0}">
            <p class="alert alert-warning"><fmt:message key="phone.review.waiting">
                <fmt:param value="${model.waiting()}"/>
            </fmt:message> <code>carlos-ctl phone-convert</code></p>
        </c:when>
    </c:choose>
    <div class="row gy-3">
        <nav class="col-lg-3">
            <div class="list-group list-group-flush">
                <c:forEach var="tab" items="${model.lists()}">
                    <c:if test="${tab.name() eq 'rangeUnrecognised'}">
                        <div class="fw-bold px-3 pt-3"><fmt:message key="phone.review.worthALook"/></div>
                    </c:if>
                    <c:url var="tabUrl" value="/admin/phoneReview">
                        <c:param name="method" value="view"/>
                        <c:param name="list" value="${tab.name()}"/>
                    </c:url>
                    <a class="list-group-item list-group-item-action ${tab eq q.list() ? 'active' : ''}"
                       href="<carlos:encode value='${tabUrl}' context='htmlAttribute'/>">
                        <fmt:message key="phone.review.${tab.name()}"/>
                    </a>
                </c:forEach>
            </div>
        </nav>
        <section class="col-lg-9">
            <h2 class="h4"><fmt:message key="phone.review.${list}"/></h2>
            <form action="<carlos:encode value='${review}' context='htmlAttribute'/>" method="get">
                <input type="hidden" name="method" value="view">
                <input type="hidden" name="list" value="<carlos:encode value='${list}' context='htmlAttribute'/>">
                <div class="d-flex align-items-center flex-wrap gap-3 mb-3">
                    <c:if test="${list eq 'toReview' and empty q.record()}">
                        <label for="phoneReviewTable" class="visually-hidden"><fmt:message key="admin.eformReportTool.tableName"/></label>
                        <select id="phoneReviewTable" name="table" class="form-select w-auto">
                            <option value=""><fmt:message key="phone.review.all"/></option>
                            <c:forEach var="table" items="${model.tables()}">
                                <option ${q.table() eq table ? 'selected' : ''}><c:out value="${table}"/></option>
                            </c:forEach>
                        </select>
                        <label><input type="checkbox" name="group" value="1" ${q.group() ? 'checked' : ''}>
                            <fmt:message key="phone.review.group"/></label>
                        <label><input type="checkbox" name="includeDeleted" value="1" ${q.includeDeleted() ? 'checked' : ''}>
                            <fmt:message key="phone.review.deleted"/></label>
                        <button type="submit" class="btn btn-primary"><fmt:message key="phone.review.apply"/></button>
                    </c:if>
                    <c:if test="${q.list().notes()}">
                        <label><input type="checkbox" name="history" value="1" ${q.history() ? 'checked' : ''}>
                            <fmt:message key="phone.review.history"/></label>
                        <button type="submit" class="btn btn-primary"><fmt:message key="phone.review.apply"/></button>
                    </c:if>
                    <c:if test="${not empty model.editor()}">
                        <a class="btn btn-primary" href="${pageContext.request.contextPath}<carlos:encode value='${model.editor()}' context='htmlAttribute'/>">
                            <fmt:message key="phone.review.edit"/>
                        </a>
                    </c:if>
                </div>
                <c:choose>
                    <c:when test="${empty model.rows()}"><p><fmt:message key="phone.review.empty"/></p></c:when>
                    <c:otherwise>
                        <div class="table-responsive">
                            <table class="table table-striped align-middle">
                                <thead><tr>
                                    <th><fmt:message key="phone.review.where"/></th>
                                    <th><fmt:message key="phone.review.before"/></th>
                                    <th><fmt:message key="phone.review.after"/></th>
                                    <th><fmt:message key="phone.review.detail"/></th>
                                    <th><fmt:message key="phone.review.count"/></th>
                                </tr></thead>
                                <tbody>
                                <c:forEach var="row" items="${model.rows()}">
                                    <tr>
                                        <td class="text-break">
                                            <c:out value="${row.table()}"/> <c:out value="${row.field()}"/>
                                            <c:if test="${not empty row.id()}">
                                                <c:url var="recordUrl" value="/admin/phoneReview">
                                                    <c:param name="method" value="view"/>
                                                    <c:param name="table" value="${row.table()}"/>
                                                    <c:param name="record" value="${row.id()}"/>
                                                </c:url>
                                                <a href="<carlos:encode value='${recordUrl}' context='htmlAttribute'/>">#<c:out value="${row.id()}"/></a>
                                            </c:if>
                                        </td>
                                        <td class="text-break">
                                            <c:choose>
                                                <c:when test="${row.hidden()}"><fmt:message key="phone.review.hidden"/></c:when>
                                                <c:otherwise><c:out value="${row.before()}"/></c:otherwise>
                                            </c:choose>
                                        </td>
                                        <td class="text-break">
                                            <c:choose>
                                                <c:when test="${q.list().notes() and not row.hidden() and empty row.after()}">
                                                    <fmt:message key="phone.review.emptied"/>
                                                </c:when>
                                                <c:otherwise><c:out value="${row.after()}"/></c:otherwise>
                                            </c:choose>
                                        </td>
                                        <td class="text-break">
                                            <c:if test="${not empty row.reason()}"><fmt:message key="${row.reason()}"/></c:if>
                                            <div><c:out value="${row.detail()}"/></div>
                                            <c:if test="${not empty row.source()}">
                                                <a href="<carlos:encode value='${row.source()}' context='htmlAttribute'/>"
                                                   target="_blank" rel="noopener noreferrer"><fmt:message key="phone.review.source"/></a>
                                            </c:if>
                                        </td>
                                        <td><c:out value="${row.count()}"/></td>
                                    </tr>
                                </c:forEach>
                                </tbody>
                            </table>
                        </div>
                    </c:otherwise>
                </c:choose>
                <div class="d-flex gap-2 mb-3">
                    <c:if test="${q.page() gt 1}">
                        <button class="btn btn-outline-secondary" name="page" value="<c:out value='${q.page() - 1}'/>">
                            <fmt:message key="phone.review.previous"/>
                        </button>
                    </c:if>
                    <c:if test="${model.more()}">
                        <button class="btn btn-outline-secondary" name="page" value="<c:out value='${q.page() + 1}'/>">
                            <fmt:message key="phone.review.next"/>
                        </button>
                    </c:if>
                </div>
            </form>
            <c:if test="${not empty requestScope.seenToken}">
                <form method="post" action="<carlos:encode value='${review}' context='htmlAttribute'/>">
                    <input type="hidden" name="method" value="markSeen">
                    <input type="hidden" name="list" value="<carlos:encode value='${list}' context='htmlAttribute'/>">
                    <input type="hidden" name="seenToken" value="<carlos:encode value='${requestScope.seenToken}' context='htmlAttribute'/>">
                    <button class="btn btn-primary" type="submit"><fmt:message key="phone.review.markSeen"/></button>
                </form>
            </c:if>
        </section>
    </div>
</main>
</body>
</html>
