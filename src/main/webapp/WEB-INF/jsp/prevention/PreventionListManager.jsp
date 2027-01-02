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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="oscarprevention.preventionlistmanager.title"/></title>
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css" media="screen"/>
    <carlos:stylesheet href="/css/prevention/preventionListManager.css"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/prevention/preventionListManager.js" defer="defer"/>
</head>
<body>
<div class="container-fluid" data-start="prevention.listManager"
     data-settings="${carlos:forJsonAttribute(page.settings)}">
    <h1><fmt:message key="oscarprevention.preventionlistmanager.title"/></h1>
    <p class="lead"><fmt:message key="oscarprevention.preventionlistmanager.lead"/></p>
    <p class="prevention-list-notice"><span class="badge bg-info"><fmt:message key="oscarprevention.preventionlistmanager.info"/></span> <fmt:message key="oscarprevention.preventionlistmanager.notice"/></p>

    <fmt:message key="oscarprevention.preventionlistmanager.available" var="availableLabel"/>
    <table class="table table-striped table-hover table-bordered">
        <thead>
        <tr>
            <th scope="col"><span class="visually-hidden"><fmt:message key="oscarprevention.preventionlistmanager.available"/></span></th>
            <th scope="col" class="prevention-list-col-name"><fmt:message key="oscarprevention.preventionlistmanager.colName"/></th>
            <th scope="col"><fmt:message key="oscarprevention.preventionlistmanager.colDescription"/></th>
        </tr>
        </thead>
        <tbody>
        <c:forEach items="${page.preventions}" var="item">
            <tr class="prevention-item"
                id="${carlos:forHtmlAttribute(item.id)}"
                tabindex="0"
                data-prevention-name="${carlos:forHtmlAttribute(item.name)}"
                data-on-click="prevention.toggleItem"
                data-on-keydown="prevention.toggleItemKey">
                <td class="item-active" title="${carlos:forHtmlAttribute(availableLabel)}"></td>
                <td><carlos:encode value="${item.name}"/></td>
                <td><carlos:encode value="${item.desc}"/></td>
            </tr>
        </c:forEach>
        </tbody>
    </table>

    <button type="button" id="btnVoid" class="btn btn-lg float-end" disabled="disabled"><fmt:message key="oscarprevention.preventionlistmanager.btnSave"/></button>
    <a href="#modalConfirm" id="btnConfirm" class="btn btn-lg btn-success float-end prevention-list-hidden"
       data-bs-toggle="modal" data-bs-backdrop="false" data-on-click="prevention.prepareModal"><fmt:message key="oscarprevention.preventionlistmanager.btnSave"/></a>
</div>

<form action="${pageContext.request.contextPath}/prevention/SavePreventionList" method="post">
    <div id="modalConfirm" class="modal fade" tabindex="-1" aria-labelledby="modalConfirmLabel" aria-hidden="true">
        <div class="modal-dialog">
            <div class="modal-content">
                <div class="modal-header prevention-list-confirm-header">
                    <h3 id="modalConfirmLabel"><fmt:message key="oscarprevention.preventionlistmanager.modalTitle"/></h3>
                    <button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button>
                </div>
                <div class="modal-body">
                    <p><fmt:message key="oscarprevention.preventionlistmanager.modalPrompt"/></p>
                    <div class="card card-body bg-body-tertiary" id="modalItems"></div>
                </div>
                <div class="modal-footer">
                    <button type="button" class="btn btn-secondary" data-bs-dismiss="modal"><fmt:message key="oscarprevention.preventionlistmanager.modalCancel"/></button>
                    <button type="submit" class="btn btn-danger"><fmt:message key="oscarprevention.preventionlistmanager.modalConfirm"/></button>
                </div>
            </div>
        </div>
    </div>
    <input type="hidden" name="prevention-bin" id="prevention-bin"/>
</form>

<input type="hidden" name="property-bin" id="property-bin" class="prevention-list-property-bin"
       value="${carlos:forHtmlAttribute(page.hiddenPreventions)}"/>
</body>
</html>
