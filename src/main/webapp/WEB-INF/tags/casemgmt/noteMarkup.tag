<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    SPDX-License-Identifier: GPL-3.0-or-later
--%>
<%--
    Recursively renders immutable NoteMarkupNode trees using CARLOS null-safe encoding.
    Attributes: nodes (List<NoteMarkupNode>).
    @since 2027-01-01
--%>
<%@ tag pageEncoding="UTF-8" body-content="empty" %>
<%@ attribute name="nodes" required="true" type="java.util.List" rtexprvalue="true" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib prefix="casemgmt" tagdir="/WEB-INF/tags/casemgmt" %>
<c:forEach var="node" items="${nodes}">
    <c:choose>
        <c:when test="${node.kind == 'text'}"><carlos:encode value="${node.text}"/></c:when>
        <c:when test="${node.kind == 'br'}"><br></c:when>
        <c:when test="${node.kind == 'p'}"><p><casemgmt:noteMarkup nodes="${node.children}"/></p></c:when>
        <c:when test="${node.kind == 'h1'}"><h1><casemgmt:noteMarkup nodes="${node.children}"/></h1></c:when>
        <c:when test="${node.kind == 'h2'}"><h2><casemgmt:noteMarkup nodes="${node.children}"/></h2></c:when>
        <c:when test="${node.kind == 'h3'}"><h3><casemgmt:noteMarkup nodes="${node.children}"/></h3></c:when>
        <c:when test="${node.kind == 'h4'}"><h4><casemgmt:noteMarkup nodes="${node.children}"/></h4></c:when>
        <c:when test="${node.kind == 'h5'}"><h5><casemgmt:noteMarkup nodes="${node.children}"/></h5></c:when>
        <c:when test="${node.kind == 'h6'}"><h6><casemgmt:noteMarkup nodes="${node.children}"/></h6></c:when>
        <c:when test="${node.kind == 'ul'}">
            <c:choose>
                <c:when test="${not empty node.cssClass}"><ul class="${carlos:forHtmlAttribute(node.cssClass)}"><casemgmt:noteMarkup nodes="${node.children}"/></ul></c:when>
                <c:otherwise><ul><casemgmt:noteMarkup nodes="${node.children}"/></ul></c:otherwise>
            </c:choose>
        </c:when>
        <c:when test="${node.kind == 'ol'}">
            <c:choose>
                <c:when test="${not empty node.start}"><ol start="${carlos:forHtmlAttribute(node.start)}"><casemgmt:noteMarkup nodes="${node.children}"/></ol></c:when>
                <c:otherwise><ol><casemgmt:noteMarkup nodes="${node.children}"/></ol></c:otherwise>
            </c:choose>
        </c:when>
        <c:when test="${node.kind == 'li'}"><li><casemgmt:noteMarkup nodes="${node.children}"/></li></c:when>
        <c:when test="${node.kind == 'strong'}"><strong><casemgmt:noteMarkup nodes="${node.children}"/></strong></c:when>
        <c:when test="${node.kind == 'em'}"><em><casemgmt:noteMarkup nodes="${node.children}"/></em></c:when>
        <c:when test="${node.kind == 'code'}"><code><casemgmt:noteMarkup nodes="${node.children}"/></code></c:when>
        <c:when test="${node.kind == 'a'}"><a href="${carlos:forHtmlAttribute(node.href)}" target="_blank" rel="noopener noreferrer nofollow"><casemgmt:noteMarkup nodes="${node.children}"/></a></c:when>
    </c:choose>
</c:forEach>
