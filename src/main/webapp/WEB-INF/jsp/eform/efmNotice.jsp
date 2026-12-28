<%--
    SPDX-License-Identifier: GPL-3.0-or-later
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

    The page a clinician reads when an eForm asked CARLOS for something it
    could not give (EFormNotice).

    An eForm is clinic data written for OSCAR. Its script opens follow-up
    forms by name and asks for charts drawn on files in the eForm image
    library, usually in a window of its own:

      - eform/efmOpenEformByName: the OSCAR 19 "Rourke Baby Record" replaces
        its window with this route straight after Sign & Save, asking for the
        next well-baby form ("NDDS 4 Months", "Summary Report: Well Baby
        Visit", ...). A clinic without that form used to land on a bare 404,
        which reads as a failed save.
      - eform/efmPrintPDF?submit=graph and eform/createpdf: a growth chart
        whose PDF or layout file was never uploaded, or whose patient has no
        complete date of birth, used to end in a 500.

    This page says what was asked for, why it was not done and what to do.
    The caller has already set the HTTP status (a 4xx); nothing was written
    by the request that produced this page.

    Request attributes (set by EFormNotice.describe):
      eformNoticeTitleKey    bundle key of the heading
      eformNoticeMessageKey  bundle key of the sentence saying what could not
                             be done
      eformNoticeDetail      the form or file name that sentence is about, or
                             null; request data, shown as encoded text only,
                             and only when it reads as a name
                             (EFormNotice.shownDetail)
      eformNoticeAdviceKey   bundle key of the sentence saying what to do
                             next, or null

    @since 2026-12-09
--%><%@ page contentType="text/html;charset=UTF-8" %>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LocaleUtils" %>
<%-- One locale for the text and for lang: the bundle locale CARLOS negotiates from the browser's
     languages. Left to JSTL, a first choice with no bundle (de, then fr) printed French text under
     lang="de", so screen readers read it with the wrong language's rules. --%>
<% pageContext.setAttribute("noticeLocale", LocaleUtils.resolveBundleLocale(request)); %>
<fmt:setLocale value="${noticeLocale}"/>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(noticeLocale.toLanguageTag())}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css">
    <title><fmt:message key="${requestScope.eformNoticeTitleKey}"/></title>
</head>
<body class="p-4">
<div class="alert alert-warning" role="alert" id="eformNotice">
    <h5 class="alert-heading"><fmt:message key="${requestScope.eformNoticeTitleKey}"/></h5>
    <p id="eformNoticeMessage"><fmt:message key="${requestScope.eformNoticeMessageKey}"/></p>
    <c:if test="${not empty requestScope.eformNoticeDetail}">
        <p class="fw-bold" id="eformNoticeDetail"><carlos:encode value="${requestScope.eformNoticeDetail}"/></p>
    </c:if>
    <c:if test="${not empty requestScope.eformNoticeAdviceKey}">
        <p class="mb-0" id="eformNoticeAdvice"><fmt:message key="${requestScope.eformNoticeAdviceKey}"/></p>
    </c:if>
</div>
<%-- A window the form opened for this request (a popup, or the tab a chart button opens) holds
     nothing else, so it is closed; anywhere else the button goes back to the form. --%>
<button type="button" class="btn btn-secondary" id="eformNoticeClose"
        onclick="if (window.opener || history.length <= 1) { window.close(); } else { history.back(); }">
    <fmt:message key="global.btnClose"/>
</button>
</body>
</html>
