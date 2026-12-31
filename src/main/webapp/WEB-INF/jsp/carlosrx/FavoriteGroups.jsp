<%--
    Copyright (c) 2026 CARLOS Contributors.
    SPDX-License-Identifier: GPL-3.0-or-later
--%>
<%--
    Displays the current provider’s favourite groups for favoriteGroupPatient. Uses favoriteGroupView
    and favoriteGroupChartContext from the controller to preserve the chart on group edits.

    @since 2026-12-26
--%>
<%@ page pageEncoding="UTF-8" contentType="text/html; charset=UTF-8" %>
<%@ page import="io.github.carlos_emr.carlos.managers.RxFavoriteGroupService" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="oscarRx.groups.confirmDelete" var="msg_confirmGroupDelete"/>
<%
    RxFavoriteGroupService.View view = (RxFavoriteGroupService.View) request.getAttribute("favoriteGroupView");
    int patient = (Integer) request.getAttribute("favoriteGroupPatient");
    String prescribe = request.getContextPath() + "/carlosrx/prescribe?demographicNo=" + patient;
    String chartContext = (String) request.getAttribute("favoriteGroupChartContext");
    if (chartContext != null) {
        String chartParam = "chartContext=" + SafeEncode.forUriComponent(chartContext);
        pageContext.setAttribute("favoriteGroupChart", "?" + chartParam);
        prescribe += "&" + chartParam;
    }
%>
<!DOCTYPE html>
<html lang="<%= SafeEncode.forHtmlAttribute(request.getLocale().getLanguage()) %>">
<head><meta charset="UTF-8"><title><fmt:message key="oscarRx.groups.title"/></title>
<link rel="stylesheet" href="<%= request.getContextPath() %>/carlosrx/forms.css">
</head><body><main>
<h1><fmt:message key="oscarRx.groups.title"/></h1>
<a href="<%= SafeEncode.forHtmlAttribute(prescribe) %>"><fmt:message key="oscarRx.groups.back"/></a>
<% if (request.getAttribute("favoriteGroupError") != null) { %>
<p role="alert"><fmt:message key="${requestScope.favoriteGroupError}"/></p>
<% } %>
<p><fmt:message key="oscarRx.groups.description"/></p>
<form action="${pageContext.request.contextPath}/carlosrx/createFavoriteGroup${carlos:forHtmlAttribute(favoriteGroupChart)}" method="post">
<input type="hidden" name="carlosFormSubmission" value="<carlos:encode value="${requestScope.favoriteGroupSubmission}" context="htmlAttribute"/>">
<input type="hidden" name="demographicNo" value="<%= patient %>">
<label><fmt:message key="oscarRx.groups.name"/> <input name="name" required maxlength="80"></label>
<button type="submit"><fmt:message key="oscarRx.groups.create"/></button>
</form>
<% for (RxFavoriteGroupService.Group group : view.groups()) { %>
<details open><summary><carlos:encode value='<%= group.name() %>' context="html"/></summary>
<form action="${pageContext.request.contextPath}/carlosrx/renameFavoriteGroup${carlos:forHtmlAttribute(favoriteGroupChart)}" method="post">
<input type="hidden" name="carlosFormSubmission" value="<carlos:encode value="${requestScope.favoriteGroupSubmission}" context="htmlAttribute"/>">
<input type="hidden" name="demographicNo" value="<%= patient %>"><input type="hidden" name="groupId" value="<%= group.id() %>">
<label><fmt:message key="oscarRx.groups.name"/> <input name="name" required maxlength="80" value="<carlos:encode value='<%= group.name() %>' context="htmlAttribute"/>"></label>
<button type="submit"><fmt:message key="oscarRx.groups.rename"/></button>
<button type="submit" formaction="${pageContext.request.contextPath}/carlosrx/moveFavoriteGroupUp${carlos:forHtmlAttribute(favoriteGroupChart)}" formnovalidate><fmt:message key="oscarRx.groups.up"/></button>
<button type="submit" formaction="${pageContext.request.contextPath}/carlosrx/moveFavoriteGroupDown${carlos:forHtmlAttribute(favoriteGroupChart)}" formnovalidate><fmt:message key="oscarRx.groups.down"/></button>
<button type="submit" formaction="${pageContext.request.contextPath}/carlosrx/deleteFavoriteGroup${carlos:forHtmlAttribute(favoriteGroupChart)}" formnovalidate onclick="return confirm('${carlos:forJavaScriptAttribute(msg_confirmGroupDelete)}')"><fmt:message key="oscarRx.groups.delete"/></button>
</form>
<ul>
<% for (RxFavoriteGroupService.Favorite favorite : view.favorites()) { if (favorite.groupIds().contains(group.id())) { %>
<li><a href="<%= SafeEncode.forHtmlAttribute(prescribe) %>&amp;usefav=true&amp;favid=<%= favorite.id() %>"><carlos:encode value='<%= favorite.name() %>' context="html"/></a></li>
<% } } %>
</ul></details>
<% } %>
<details open><summary><fmt:message key="oscarRx.groups.ungrouped"/></summary><ul>
<% for (RxFavoriteGroupService.Favorite favorite : view.favorites()) { if (favorite.groupIds().isEmpty()) { %>
<li><a href="<%= SafeEncode.forHtmlAttribute(prescribe) %>&amp;usefav=true&amp;favid=<%= favorite.id() %>"><carlos:encode value='<%= favorite.name() %>' context="html"/></a></li>
<% } } %>
</ul></details>
<h2><fmt:message key="oscarRx.groups.assign"/></h2>
<% for (RxFavoriteGroupService.Favorite favorite : view.favorites()) { %>
<form action="${pageContext.request.contextPath}/carlosrx/assignFavoriteGroups${carlos:forHtmlAttribute(favoriteGroupChart)}" method="post"><fieldset>
<legend><carlos:encode value='<%= favorite.name() %>' context="html"/></legend>
<input type="hidden" name="carlosFormSubmission" value="<carlos:encode value="${requestScope.favoriteGroupSubmission}" context="htmlAttribute"/>">
<input type="hidden" name="demographicNo" value="<%= patient %>">
<input type="hidden" name="favoriteId" value="<%= favorite.id() %>">
<% for (RxFavoriteGroupService.Group group : view.groups()) { %>
<input type="checkbox" id="favorite-<%= favorite.id() %>-group-<%= group.id() %>" name="groupIds" value="<%= group.id() %>" <%= favorite.groupIds().contains(group.id()) ? "checked" : "" %>><label for="favorite-<%= favorite.id() %>-group-<%= group.id() %>"><%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlContent(group.name()) %></label>
<% } %>
<button type="submit"><fmt:message key="oscarRx.groups.save"/></button>
</fieldset></form>
<% } %>
</main></body></html>
