<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 3
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    This software was written for the
    Department of Family Medicine
    McMaster University
    Hamilton
    Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%--
  attachmentFrameset.jsp - Hosts the Messenger PDF attachment chooser in a full-page iframe.

  View model: AttachmentFramesetViewModel (request attribute "page") prepared by
  MessageAttachmentController#showChooser.

  @since 2003
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>CARLOS <fmt:message key="messenger.ViewMessage.msgAttachments"/></title>
    <carlos:stylesheet href="/css/messenger/attachmentFrameset.css"/>
</head>
<body>
<c:choose>
    <c:when test="${page.demographicNo != null}">
        <fmt:message key="messenger.ViewMessage.msgAttachments" var="attachmentsTitle"/>
        <c:choose>
            <c:when test="${not empty page.attachmentKey}">
                <iframe name="main" title="${carlos:forHtmlAttribute(attachmentsTitle)}"
                        src="${pageContext.request.contextPath}/messenger/PreviewPDF?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;attachmentKey=${carlos:forUriComponent(page.attachmentKey)}"></iframe>
            </c:when>
            <c:otherwise>
                <iframe name="main" title="${carlos:forHtmlAttribute(attachmentsTitle)}"
                        src="${pageContext.request.contextPath}/messenger/PreviewPDF?demographic_no=${carlos:forUriComponent(page.demographicNo)}"></iframe>
            </c:otherwise>
        </c:choose>
    </c:when>
    <c:otherwise>
        Please select a demographic.
    </c:otherwise>
</c:choose>
</body>
</html>
