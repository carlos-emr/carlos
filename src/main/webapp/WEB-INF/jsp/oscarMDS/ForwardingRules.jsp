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
    ForwardingRules.jsp — "Forwarding Rules" inbox sub-page popup.

    Renders the incoming-lab forwarding rules editor for the provider supplied
    by ForwardingRulesController (`page` model attribute, AdminForwardingRulesViewModel).
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.labFwdRules.confirmRemovePrefix" var="confirmRemovePrefixLabel"/>
<fmt:message key="admin.labFwdRules.confirmClear" var="confirmClearLabel"/>
<fmt:message key="admin.labFwdRules.confirmUpdate" var="confirmUpdateLabel"/>
<fmt:message key="admin.labFwdRules.mustSelectForwardingProvider" var="mustSelectForwardingProviderLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Lab Report Forwarding Rules</title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/share/css/global.css"/>
    <carlos:stylesheet href="/oscarMDS/encounterStyles.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/mds/forwardingRules.js" defer="defer"/>
</head>
<body>
<div class="container">
    <form method="post" name="RULES" action="${pageContext.request.contextPath}/oscarMDS/ForwardingRulesUpdate"
          data-update-url="${pageContext.request.contextPath}/oscarMDS/ForwardingRulesUpdate"
          data-remove-url="${pageContext.request.contextPath}/oscarMDS/ForwardingRulesRemoveProvider"
          data-clear-url="${pageContext.request.contextPath}/oscarMDS/ForwardingRulesClear"
          data-auto-file-labs="${carlos:forHtmlAttribute(page.autoFileLabs)}"
          data-has-forwarded-providers="${carlos:forHtmlAttribute(not empty page.forwardedProviders)}"
          data-confirm-remove-prefix="${carlos:forHtmlAttribute(confirmRemovePrefixLabel)}"
          data-confirm-clear="${carlos:forHtmlAttribute(confirmClearLabel)}"
          data-confirm-update="${carlos:forHtmlAttribute(confirmUpdateLabel)}"
          data-must-select-forwarding-provider="${carlos:forHtmlAttribute(mustSelectForwardingProviderLabel)}">
        <input type="hidden" name="providerNo" value="${carlos:forHtmlAttribute(page.providerNo)}">
        <input type="hidden" name="remProviderNum" value="">

        <div class="page-header-bar">
            <h4 class="page-header-title">Lab Report Forwarding Rules</h4>
            <button type="button" class="btn btn-secondary btn-sm" data-on-click="close-window">
                <fmt:message key="global.btnBack"/>
            </button>
        </div>

        <div class="card mb-3">
            <div class="card-header fw-bold">Current Forwarding Rules</div>
            <div class="card-body">
                <c:choose>
                    <c:when test="${not page.rulesSet}">
                        <p class="text-muted mb-0">There are no forwarding rules set</p>
                    </c:when>
                    <c:otherwise>
                        <p class="mb-2">
                            <strong>Incoming Status:</strong>
                            <c:choose>
                                <c:when test="${page.status eq 'N'}">New</c:when>
                                <c:otherwise>Filed</c:otherwise>
                            </c:choose>
                        </p>
                        <c:choose>
                            <c:when test="${not empty page.forwardedProviders}">
                                <p class="mb-1"><strong>Forwarding labs to:</strong></p>
                                <ul class="mb-3">
                                    <c:forEach var="prov" items="${page.forwardedProviders}">
                                        <li>
                                            <carlos:encode value="${prov.firstName}"/> <carlos:encode value="${prov.lastName}"/>
                                            <button type="submit" class="link-button text-danger ms-2"
                                                    style="font-size:12px;"
                                                    data-on-click="mds.forwardingRules.remove"
                                                    data-provider-no="${carlos:forHtmlAttribute(prov.providerNo)}"
                                                    data-provider-name="${carlos:forHtmlAttribute(prov.firstName)} ${carlos:forHtmlAttribute(prov.lastName)}">Remove</button>
                                        </li>
                                    </c:forEach>
                                </ul>
                            </c:when>
                            <c:otherwise>
                                <p class="text-muted mb-3">Not forwarding labs</p>
                            </c:otherwise>
                        </c:choose>
                        <button type="submit" class="btn btn-danger btn-sm"
                                data-on-click="mds.forwardingRules.clear">Clear all forwarding rules</button>
                    </c:otherwise>
                </c:choose>
            </div>
        </div>

        <div class="card mb-3">
            <div class="card-header fw-bold">Update Forwarding Rules</div>
            <div class="card-body">
                <div class="mb-3">
                    <span class="form-label fw-bold me-3">Set incoming status:</span>
                    <div class="form-check form-check-inline">
                        <input class="form-check-input" type="radio" name="status" id="statusNew" value="N"
                               ${page.status eq 'F' ? '' : 'checked'}>
                        <label class="form-check-label" for="statusNew">New</label>
                    </div>
                    <div class="form-check form-check-inline">
                        <input class="form-check-input" type="radio" name="status" id="statusFiled" value="F"
                               ${page.status eq 'F' ? 'checked' : ''}>
                        <label class="form-check-label" for="statusFiled">Filed</label>
                    </div>
                </div>
                <div class="mb-3">
                    <label class="form-label fw-bold" for="providerNums">Forward incoming reports to the following providers:</label>
                    <p class="text-muted small mb-1">(Hold 'Ctrl' to select multiple providers)</p>
                    <select id="providerNums" multiple name="providerNums" class="form-select" style="height:200px;max-width:400px;">
                        <optgroup label="&#160;&#160;Doctors&#160;&#160;&#160;&#160;&#160;&#160;&#160;&#160;">
                            <c:forEach var="prov" items="${page.availableProviders}">
                                <option value="${carlos:forHtmlAttribute(prov.providerNo)}"><carlos:encode value="${prov.firstName}"/> <carlos:encode value="${prov.lastName}"/></option>
                            </c:forEach>
                        </optgroup>
                    </select>
                </div>
                <button type="submit" class="btn btn-primary btn-sm"
                        data-on-click="mds.forwardingRules.update">Update Forwarding Rules</button>
            </div>
        </div>
    </form>
</div>
</body>
</html>
