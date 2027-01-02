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
    Alternate provider picker popup opened from within a lab report.
    Posts the selected recipients to /oscarMDS/ReportReassign using the opener's reassign form.
    Model attribute `page` (SelectProviderAltViewModel) is provided by InboxReportController#chooseProviderInReport.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="oscarMDS.selectProvider.msgSelectProvider" var="selectProviderPrompt"/>
<fmt:message key="oscarMDS.selectProvider.msgChooseProvider" var="msgChooseProvider"/>
<fmt:message key="oscarMDS.selectProvider.msgOpenerGone" var="msgOpenerGone"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="oscarMDS.selectProvider.title"/></title>
    <carlos:stylesheet href="/oscarMDS/encounterStyles.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/mds/selectProviderAltView.js" defer="defer"/>
    <style>
        .alt-forward-wrap {
            text-align: center;
        }
        .alt-forward-note {
            font-size: smaller;
        }
    </style>
</head>
<body>
<form name="providerSelectForm" method="post" action="${pageContext.request.contextPath}/oscarMDS/ReportReassign"
      data-on-submit="mds.selectProviderAlt.forward"
      data-doc-id="${carlos:forHtmlAttribute(page.docId)}"
      data-reassign-url="${pageContext.request.contextPath}/oscarMDS/ReportReassign"
      data-msg-choose-provider="${carlos:forHtmlAttribute(msgChooseProvider)}"
      data-msg-opener-gone="${carlos:forHtmlAttribute(msgOpenerGone)}"
      data-msg-failed="The report was not forwarded. Please try again.">
    <div class="alt-forward-wrap">
        <p>
            <span class="alt-forward-note">${carlos:forHtmlContentWithBreakMarkers(selectProviderPrompt)}:</span>
        </p>
        <label for="selectedProviders" class="visually-hidden"><fmt:message key="oscarMDS.selectProvider.title"/></label>
        <select id="selectedProviders" name="selectedProviders" size="10" multiple>
            <c:forEach var="prov" items="${page.providers}">
                <option value="${carlos:forHtmlAttribute(prov.providerNo)}"
                        <c:if test="${prov.providerNo eq page.selectedProviderNo}">selected</c:if>>
                    <carlos:encode value="${prov.lastName}"/>, <carlos:encode value="${prov.firstName}"/>
                </option>
            </c:forEach>
        </select>
        <p>
            <input type="submit" class="button" value="<fmt:message key='oscarMDS.selectProvider.btnOk'/>">
            <input type="button" class="button" value="<fmt:message key='oscarMDS.selectProvider.btnCancel'/>"
                   data-on-click="close-window">
        </p>
    </div>
</form>
</body>
</html>
