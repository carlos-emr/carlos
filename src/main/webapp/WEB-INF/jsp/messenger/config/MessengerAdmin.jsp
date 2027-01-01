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
  MessengerAdmin.jsp - Administrative interface for managing Messenger contacts and groups.

  View model: MessengerGroupAdminViewModel (request attribute "page") prepared by
  MessengerGroupController#show (@RequiresPrivilege("_admin")).
  Behavior lives in /js/messenger/messengerAdmin.js.

  @since 2003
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
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="messenger.config.MessengerAdmin.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/share/css/global.css"/>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/css/messenger/messengerAdmin.css"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/messenger/messengerAdmin.js" defer="defer"/>
</head>
<body>
<div class="container-fluid"
     data-start="messenger.admin"
     data-settings="${carlos:forJsonAttribute(page.settings)}">
    <div id="membership-error" class="alert alert-danger d-none" role="alert">
        <fmt:message key="messenger.config.MessengerAdmin.updateFailed"/>
    </div>

    <div class="navbar">
        <div class="container-fluid">
            <a class="navbar-brand" href="#">
                Messenger Group Admin
            </a>
            <ul class="nav nav-tabs">
                <li class="nav-item">
                    <a class="nav-link active" href="#addContacts" data-bs-toggle="tab"><fmt:message key="messenger.config.MessengerAdmin.manageContacts"/></a>
                </li>
                <li class="nav-item">
                    <a class="nav-link" href="#manageGroups" data-bs-toggle="tab"><fmt:message key="messenger.config.MessengerAdmin.manageContactGroups"/></a>
                </li>
            </ul>
        </div>
    </div>

    <div class="row tab-content">
        <div class="tab-pane active" id="addContacts">
            <p><fmt:message key="messenger.config.MessengerAdmin.msgEnableDisableProviders"/></p>
            <ul class="nav nav-tabs">
                <li class="nav-item">
                    <a class="nav-link active" data-bs-toggle="tab" href="#local-contacts">
                        <fmt:message key="messenger.config.MessengerAdmin.localProviders"/>
                    </a>
                </li>
            </ul>

            <div class="tab-content">
                <div class="tab-pane active" id="local-contacts">
                    <c:forEach items="${page.localContacts}" var="contact" varStatus="count">
                        <div class="row contact-entry">
                            <div class="form-check">
                                <input type="checkbox"
                                       id="contact-enabled-${count.index}"
                                       class="form-check-input"
                                       value="${carlos:forHtmlAttribute(contact.compositeId)}"
                                       data-on-change="messenger.toggleContact"
                                       <c:if test="${contact.member}">checked="checked"</c:if>/>
                                <label class="form-check-label" for="contact-enabled-${count.index}">
                                    <span id="${carlos:forHtmlAttribute(contact.compositeId)}"
                                          class="provider-name"
                                          data-member-key="${carlos:forHtmlAttribute(contact.memberKey)}">
                                        ${carlos:forHtml(contact.lastName)}, ${carlos:forHtml(contact.firstName)}
                                    </span>
                                    <span class="text-muted">
                                        ${carlos:forHtml(contact.providerType)}
                                    </span>
                                </label>
                            </div>
                        </div>
                    </c:forEach>
                </div>
            </div>
        </div>

        <div class="tab-pane" id="manageGroups">
            <p><fmt:message key="messenger.config.MessengerAdmin.msgManageOscarMessengerGroups"/></p>
            <ul class="nav nav-tabs">
                <c:forEach items="${page.groups}" var="group" varStatus="count">
                    <li class="nav-item">
                        <a class="nav-link${count.index eq 0 ? ' active' : ''}" data-bs-toggle="tab" href="#group-${carlos:forHtmlAttribute(group.id)}">
                            ${carlos:forHtml(group.description)}
                        </a>
                    </li>
                </c:forEach>
                <li class="nav-item">
                    <a data-bs-toggle="tab" href="#new-group" class="nav-link text-muted">
                        <i class="fa-solid fa-plus add-group-tab" title="<fmt:message key='messenger.config.MessengerAdmin.newGroup'/>"></i>
                    </a>
                </li>
            </ul>

            <div class="tab-content">
                <c:forEach items="${page.groups}" var="group" varStatus="count">
                    <div class="tab-pane${count.index eq 0 ? ' active' : ''}" id="group-${carlos:forHtmlAttribute(group.id)}">
                        <div id="group-member-list-${carlos:forHtmlAttribute(group.id)}">
                            <c:forEach items="${group.members}" var="member">
                                <div class="row contact-entry">
                                    <div class="form-check">
                                        <button type="button"
                                                class="plain-button"
                                                data-member-id="${carlos:forHtmlAttribute(member.compositeId)}"
                                                data-group-id="${carlos:forHtmlAttribute(group.id)}"
                                                data-on-click="messenger.removeGroupMember"
                                                title="<fmt:message key='messenger.config.MessengerAdmin.removeContact'/>">
                                            <i class="fa-solid fa-trash group-member"
                                               data-member-id="${carlos:forHtmlAttribute(member.compositeId)}"
                                               data-group-id="${carlos:forHtmlAttribute(group.id)}"
                                               id="${carlos:forHtmlAttribute(member.compositeId)}-${carlos:forHtmlAttribute(group.id)}"></i>
                                        </button>
                                        <span class="provider-name"
                                              data-member-key="${carlos:forHtmlAttribute(member.memberKey)}">
                                            ${carlos:forHtml(member.lastName)}, ${carlos:forHtml(member.firstName)}
                                        </span>
                                        <span class="text-muted">
                                            ${carlos:forHtml(member.providerType)}
                                        </span>
                                    </div>
                                </div>
                            </c:forEach>
                        </div>
                        <div class="mb-3 contact-group-buttons">
                            <div class="input-group">
                                <div class="autocomplete">
                                    <input type="text"
                                           placeholder="<fmt:message key='messenger.config.MessengerAdmin.lastFirst'/>"
                                           id="${carlos:forHtmlAttribute(group.id)}"
                                           class="search-provider"
                                           data-on-input="messenger.resetMemberPick"/>
                                    <input type="hidden" id="add-member-id-${carlos:forHtmlAttribute(group.id)}" value=""/>
                                    <button type="button"
                                            id="add-${carlos:forHtmlAttribute(group.id)}"
                                            class="btn add-member-btn"
                                            data-on-click="messenger.addMember"
                                            disabled="disabled">
                                        <fmt:message key="messenger.config.MessengerAdmin.btnAddContact"/>
                                    </button>
                                </div>
                            </div>
                            <output id="duplicate-member-${carlos:forHtmlAttribute(group.id)}" class="alert alert-info d-none mt-2 msg-admin-duplicate-alert">
                                <fmt:message key="messenger.config.MessengerAdmin.msgAlreadyInGroup"/>
                            </output>
                        </div>
                        <div class="row msg-admin-delete-row">
                            <button type="button"
                                    id="delete-${carlos:forHtmlAttribute(group.id)}"
                                    class="btn delete-group-btn float-end"
                                    data-on-click="messenger.deleteGroup">
                                <fmt:message key="messenger.config.MessengerAdmin.btnDeleteGroup"/>
                            </button>
                        </div>
                    </div>
                </c:forEach>

                <div class="tab-pane" id="new-group">
                    <div class="mb-3">
                        <div class="input-group">
                            <input type="text"
                                   placeholder="<fmt:message key='messenger.config.MessengerAdmin.groupName'/>"
                                   class="group-name-input"
                                   id="new-group-name"/>
                            <button type="button"
                                    id="add-group-btn"
                                    class="btn btn-secondary"
                                    data-on-click="messenger.createGroup">
                                <fmt:message key="messenger.config.MessengerAdmin.btnAddGroup"/>
                            </button>
                        </div>
                    </div>
                </div>
            </div>
        </div>
    </div>
</div>
</body>
</html>
