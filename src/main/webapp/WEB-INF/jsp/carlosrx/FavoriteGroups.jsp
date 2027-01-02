<%--
    Copyright (c) 2026 CARLOS Contributors.
    SPDX-License-Identifier: GPL-3.0-or-later
--%>
<%--
    Displays the current provider's favourite groups using the page view model prepared by
    RxFavoriteGroupsController.

    @since 2026-12-26
--%>
<%@ page pageEncoding="UTF-8" contentType="text/html; charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="oscarRx.groups.confirmDelete" var="msg_confirmGroupDelete"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8">
    <title><fmt:message key="oscarRx.groups.title"/></title>
    <carlos:stylesheet href="/carlosrx/forms.css"/>
    <carlos:stylesheet href="/css/rx/favoriteGroups.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/rx/favoriteGroups.js" defer="defer"/>
</head>
<body>
<main>
    <h1><fmt:message key="oscarRx.groups.title"/></h1>
    <a href="${carlos:forHtmlAttribute(page.backUrl)}"><fmt:message key="oscarRx.groups.back"/></a>
    <c:if test="${not empty page.errorKey}">
        <p role="alert"><fmt:message key="${page.errorKey}"/></p>
    </c:if>
    <p><fmt:message key="oscarRx.groups.description"/></p>
    <form action="${carlos:forHtmlAttribute(page.createAction)}" method="post">
        <input type="hidden" name="carlosFormSubmission" value="${carlos:forHtmlAttribute(page.submission)}">
        <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(page.patient)}">
        <label><fmt:message key="oscarRx.groups.name"/> <input name="name" required maxlength="80"></label>
        <button type="submit"><fmt:message key="oscarRx.groups.create"/></button>
    </form>
    <c:forEach var="group" items="${page.groups}">
        <details open>
            <summary><carlos:encode value="${group.name}" context="html"/></summary>
            <form action="${carlos:forHtmlAttribute(page.renameAction)}" method="post">
                <input type="hidden" name="carlosFormSubmission" value="${carlos:forHtmlAttribute(page.submission)}">
                <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(page.patient)}">
                <input type="hidden" name="groupId" value="${carlos:forHtmlAttribute(group.id)}">
                <label><fmt:message key="oscarRx.groups.name"/> <input name="name" required maxlength="80" value="${carlos:forHtmlAttribute(group.name)}"></label>
                <button type="submit"><fmt:message key="oscarRx.groups.rename"/></button>
                <button type="submit" formaction="${carlos:forHtmlAttribute(page.moveUpAction)}" formnovalidate><fmt:message key="oscarRx.groups.up"/></button>
                <button type="submit" formaction="${carlos:forHtmlAttribute(page.moveDownAction)}" formnovalidate><fmt:message key="oscarRx.groups.down"/></button>
                <button type="submit" formaction="${carlos:forHtmlAttribute(page.deleteAction)}" formnovalidate
                        data-on-click="rx.favoriteGroups.confirmDelete"
                        data-confirm="${carlos:forHtmlAttribute(msg_confirmGroupDelete)}"><fmt:message key="oscarRx.groups.delete"/></button>
            </form>
            <ul>
                <c:forEach var="favorite" items="${group.favorites}">
                    <li><a href="${carlos:forHtmlAttribute(favorite.useUrl)}"><carlos:encode value="${favorite.name}" context="html"/></a></li>
                </c:forEach>
            </ul>
        </details>
    </c:forEach>
    <details open>
        <summary><fmt:message key="oscarRx.groups.ungrouped"/></summary>
        <ul>
            <c:forEach var="favorite" items="${page.ungrouped}">
                <li><a href="${carlos:forHtmlAttribute(favorite.useUrl)}"><carlos:encode value="${favorite.name}" context="html"/></a></li>
            </c:forEach>
        </ul>
    </details>
    <h2><fmt:message key="oscarRx.groups.assign"/></h2>
    <c:forEach var="favorite" items="${page.assignments}">
        <form action="${carlos:forHtmlAttribute(page.assignAction)}" method="post">
            <fieldset>
                <legend><carlos:encode value="${favorite.name}" context="html"/></legend>
                <input type="hidden" name="carlosFormSubmission" value="${carlos:forHtmlAttribute(page.submission)}">
                <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(page.patient)}">
                <input type="hidden" name="favoriteId" value="${carlos:forHtmlAttribute(favorite.id)}">
                <c:forEach var="choice" items="${favorite.choices}">
                    <input type="checkbox"
                           id="favorite-${carlos:forHtmlAttribute(favorite.id)}-group-${carlos:forHtmlAttribute(choice.id)}"
                           name="groupIds"
                           value="${carlos:forHtmlAttribute(choice.id)}"
                           ${choice.checked ? 'checked' : ''}><label for="favorite-${carlos:forHtmlAttribute(favorite.id)}-group-${carlos:forHtmlAttribute(choice.id)}"><carlos:encode value="${choice.name}" context="html"/></label>
                </c:forEach>
                <button type="submit"><fmt:message key="oscarRx.groups.save"/></button>
            </fieldset>
        </form>
    </c:forEach>
</main>
</body>
</html>
