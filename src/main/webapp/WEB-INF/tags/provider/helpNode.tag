<%--
    SPDX-License-Identifier: GPL-3.0-or-later

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/mainMenu.jsp.
--%>
<%@ tag body-content="empty" pageEncoding="UTF-8" %>
<%@ attribute name="node" required="true" type="io.github.carlos_emr.carlos.provider.web.MainMenuViewModel.HelpNode" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib tagdir="/WEB-INF/tags/provider" prefix="ptag" %>
<c:choose>
    <c:when test="${node.kind eq 'text'}"><carlos:encode value="${node.text}"/></c:when>
    <c:when test="${node.kind eq 'br'}"><br></c:when>
    <c:when test="${node.kind eq 'hr'}"><hr></c:when>
    <c:when test="${node.kind eq 'a'}"><c:choose><c:when test="${not empty node.href}"><a href="${carlos:forHtmlAttribute(node.href)}" rel="noopener noreferrer"><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></a></c:when><c:otherwise><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></c:otherwise></c:choose></c:when>
    <c:when test="${node.kind eq 'b'}"><b><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></b></c:when>
    <c:when test="${node.kind eq 'blockquote'}"><blockquote><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></blockquote></c:when>
    <c:when test="${node.kind eq 'cite'}"><cite><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></cite></c:when>
    <c:when test="${node.kind eq 'code'}"><code><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></code></c:when>
    <c:when test="${node.kind eq 'dd'}"><dd><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></dd></c:when>
    <c:when test="${node.kind eq 'del'}"><del><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></del></c:when>
    <c:when test="${node.kind eq 'div'}"><div><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></div></c:when>
    <c:when test="${node.kind eq 'dl'}"><dl><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></dl></c:when>
    <c:when test="${node.kind eq 'dt'}"><dt><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></dt></c:when>
    <c:when test="${node.kind eq 'em'}"><em><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></em></c:when>
    <c:when test="${node.kind eq 'h1'}"><h1><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></h1></c:when>
    <c:when test="${node.kind eq 'h2'}"><h2><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></h2></c:when>
    <c:when test="${node.kind eq 'h3'}"><h3><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></h3></c:when>
    <c:when test="${node.kind eq 'h4'}"><h4><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></h4></c:when>
    <c:when test="${node.kind eq 'h5'}"><h5><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></h5></c:when>
    <c:when test="${node.kind eq 'h6'}"><h6><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></h6></c:when>
    <c:when test="${node.kind eq 'i'}"><i><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></i></c:when>
    <c:when test="${node.kind eq 'li'}"><li><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></li></c:when>
    <c:when test="${node.kind eq 'ol'}"><ol><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></ol></c:when>
    <c:when test="${node.kind eq 'p'}"><p><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></p></c:when>
    <c:when test="${node.kind eq 'pre'}"><pre><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></pre></c:when>
    <c:when test="${node.kind eq 'q'}"><q><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></q></c:when>
    <c:when test="${node.kind eq 's'}"><s><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></s></c:when>
    <c:when test="${node.kind eq 'small'}"><small><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></small></c:when>
    <c:when test="${node.kind eq 'span'}"><span><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></span></c:when>
    <c:when test="${node.kind eq 'strike'}"><strike><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></strike></c:when>
    <c:when test="${node.kind eq 'strong'}"><strong><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></strong></c:when>
    <c:when test="${node.kind eq 'sub'}"><sub><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></sub></c:when>
    <c:when test="${node.kind eq 'sup'}"><sup><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></sup></c:when>
    <c:when test="${node.kind eq 'u'}"><u><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></u></c:when>
    <c:when test="${node.kind eq 'ul'}"><ul><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></ul></c:when>
    <c:otherwise><c:forEach var="child" items="${node.children}"><ptag:helpNode node="${child}"/></c:forEach></c:otherwise>
</c:choose>
