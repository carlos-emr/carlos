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
  ViewPDFAttachment.jsp - Lists stored PDF attachments for a message and posts downloads.

  View model: MessagePdfAttachmentViewModel (request attribute "page") prepared by
  MessageAttachmentController#showPdfList. Does not require msgSessionBean (DEF-188).
  Client behavior lives in /js/messenger/viewPdfAttachment.js.

  @since 2003
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.btnClose" var="closeLabel"/>
<fmt:message key="messenger.ViewPDFAttachment.btnDownload" var="downloadLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta charset="UTF-8"/>
    <title><fmt:message key="messenger.ViewPDFAttachment.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/share/css/global.css"/>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/css/messenger/messengerCommon.css"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/messenger/messengerCommon.js" defer="defer"/>
    <carlos:script src="/js/messenger/viewPdfAttachment.js" defer="defer"/>
</head>
<body>
<div class="container-fluid px-2 py-2">

    <div id="jsAlertBanner"
         class="alert alert-danger alert-dismissible msg-alert-banner-hidden"
         role="alert">
        <span id="jsAlertText"></span>
        <button type="button"
                class="btn-close"
                data-on-click="messenger.dismissAlert"
                aria-label="${carlos:forHtmlAttribute(closeLabel)}"></button>
    </div>

    <div class="page-header-bar d-flex align-items-center justify-content-between py-2 mb-2 border-bottom"
         id="header">
        <div class="d-flex align-items-center gap-2">
            <i class="fa-regular fa-paperclip" aria-hidden="true"></i>
            <span class="fw-semibold"><fmt:message key="messenger.CreateMessage.msgMessenger"/></span>
        </div>
        <div class="d-flex align-items-center gap-3">
            <a href="${pageContext.request.contextPath}/encounter/ViewAbout" target="_blank" rel="noopener" class="small text-decoration-none">
                <fmt:message key="global.about"/>
            </a>
            <a href="${pageContext.request.contextPath}/encounter/ViewLicense" target="_blank" rel="noopener" class="small text-decoration-none">
                <fmt:message key="global.license"/>
            </a>
        </div>
    </div>

    <div class="bg-light border rounded p-2">
        <div class="mb-2">
            <button type="button"
                    class="btn btn-outline-secondary btn-sm"
                    data-on-click="messenger.closeTopWindow">
                <i class="fa-regular fa-circle-xmark" aria-hidden="true"></i>
                <fmt:message key="messenger.ViewPDFAttachment.btnCloseAttachment"/>
            </button>
        </div>

        <form action="${pageContext.request.contextPath}/messenger/ViewPDFFile" method="post">
            <table class="table table-sm table-bordered">
                <c:forEach items="${page.titles}" var="title" varStatus="status">
                    <tr>
                        <td>${carlos:forHtml(title)}</td>
                        <td>
                            <button type="submit"
                                    class="btn btn-success"
                                    data-file-id="${status.index}"
                                    data-on-click="messenger.downloadPdf"
                                    title="${carlos:forHtmlAttribute(downloadLabel)}"
                                    aria-label="${carlos:forHtmlAttribute(downloadLabel)}">
                                <i class="fa fa-download" aria-hidden="true"></i>
                                <span class="visually-hidden"><fmt:message key="messenger.ViewPDFAttachment.btnDownload"/></span>
                            </button>
                        </td>
                    </tr>
                </c:forEach>
            </table>
            <input type="hidden" name="file_id" id="file_id"/>
            <input type="hidden" name="chartPatientNo" value="${carlos:forHtmlAttribute(page.chartPatientNo)}"/>
            <input type="hidden" name="attId" value="${carlos:forHtmlAttribute(page.attId)}"/>
        </form>
    </div>
</div>
</body>
</html>
