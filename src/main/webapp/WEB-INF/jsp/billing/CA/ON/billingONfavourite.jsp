<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.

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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  The billing favourites: the service codes and diagnoses that the billing form fills in under one name.
  Model: favouriteModel (BillingOnFavouriteViewModel).
  @since 2026-04-13
--%>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>

<fmt:setBundle basename="oscarResources"/>
<fmt:message key="billing.billingOnFavourite.msgConfirmDelete" var="msgConfirmDelete"/>
<fmt:message key="billing.billingOnFavourite.msgConfirmSave" var="msgConfirmSave"/>
<fmt:message key="billing.billingOnFavourite.alertInvalidServiceCode" var="alertInvalidCode"/>
<fmt:message key="billing.billingOnFavourite.alertInvalidNumber" var="alertInvalidNum"/>
<fmt:message key="billing.billingOnFavourite.alertInvalidDx" var="alertInvalidDx"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8">
    <title><fmt:message key="billing.billingOnFavourite.title"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <%-- jQuery UI JS required for .autocomplete() — CSS is already in global-head.jspf --%>
    <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/ON/billingONfavourite.js" defer="defer"/>
    <style>
        .billing-ac-item { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; padding: 3px 6px; cursor: pointer; }
        .billing-ac-item strong { font-weight: 600; }
        .ui-autocomplete { max-height: 280px; overflow-y: auto; overflow-x: hidden; z-index: 9999 !important; }
        .ui-menu-item > div:hover, .ui-menu-item:hover { background-color: #e8f0fe; }
        /* Fixed-width inputs sized to their expected content */
        .fav-code { width: calc(6ch + 1rem); }
        .fav-unit { width: calc(3ch + 1rem); }
        .fav-at   { width: calc(4ch + 1rem); }
        .fav-dx   { width: calc(4ch + 1rem); }
    </style>
</head>
<body class="p-2">

<h5 class="mb-3"><fmt:message key="billing.billingOnFavourite.title"/></h5>

<c:set var="alertClass" value="${favouriteModel.messageLevel eq 'success' ? 'alert-success' : (favouriteModel.messageLevel eq 'danger' ? 'alert-danger' : (favouriteModel.messageLevel eq 'warning' ? 'alert-warning' : 'alert-info'))}"/>
<div class="alert ${alertClass} py-1 mb-2 small">
    <fmt:message key="${favouriteModel.messageKey}">
        <c:if test="${not empty favouriteModel.messageName}">
            <fmt:param value="${carlos:forHtml(favouriteModel.messageName)}"/>
        </c:if>
    </fmt:message>
</div>

<%-- ===== Form 1: select an existing favourite to edit or delete ===== --%>
<div class="card mb-3">
    <div class="card-body py-2">
        <form method="post" name="baseur0" id="baseur0"
              action="${ctx}/billing/CA/ON/BillingONFavouriteSearch">
            <div class="d-flex align-items-center gap-2 flex-wrap">
                <label for="favSelect" class="fw-semibold mb-0">
                    <fmt:message key="billing.billingOnFavourite.labelChooseFavourite"/>
                </label>
                <select name="name" id="favSelect" class="form-select form-select-sm" style="width: auto;">
                    <option value=""><fmt:message key="billing.billingOnFavourite.optChooseOne"/></option>
                    <c:forEach var="favName" items="${favouriteModel.names}">
                        <option value="<carlos:encode value='${favName}' context='htmlAttribute'/>">
                            <carlos:encode value="${favName}" context="html"/>
                        </option>
                    </c:forEach>
                </select>
                <button type="submit" class="btn btn-secondary btn-sm">
                    <fmt:message key="billing.billingOnFavourite.btnEdit"/>
                </button>
                <button type="submit" formaction="${ctx}/billing/CA/ON/BillingONFavouriteDelete" id="btnDelete"
                        class="btn btn-danger btn-sm">
                    <fmt:message key="billing.billingOnFavourite.btnDelete"/>
                </button>
            </div>
        </form>
    </div>
</div>

<%-- ===== Form 2: add / edit service code macro ===== --%>
<div class="card">
    <div class="card-body py-2">
        <%-- Search stays the first button of the form, because the Enter key presses it. --%>
        <form method="post" name="baseurl" id="baseurl"
              action="${ctx}/billing/CA/ON/BillingONFavouriteSearch">
            <input type="hidden" name="searchedName"
                   value="<carlos:encode value='${favouriteModel.searchedName}' context='htmlAttribute'/>"/>

            <%-- Name row --%>
            <div class="row align-items-center mb-2">
                <label for="favName" class="col-auto col-form-label col-form-label-sm fw-semibold">
                    <fmt:message key="billing.billingOnFavourite.labelName"/>
                </label>
                <div class="col">
                    <div class="d-flex align-items-center gap-2 flex-wrap">
                        <input class="form-control form-control-sm" type="text" name="name" id="favName"
                               value="<carlos:encode value='${favouriteModel.name}' context='htmlAttribute'/>"
                               maxlength="50"
                               placeholder="<fmt:message key='billing.billingOnFavourite.nameHint'/>"/>
                        <button type="submit" class="btn btn-secondary btn-sm">
                            <fmt:message key="billing.billingOnFavourite.btnSearch"/>
                        </button>
                    </div>
                </div>
            </div>

            <%-- Service code rows --%>
            <c:forEach items="${favouriteModel.services}" var="service" varStatus="row">
                <div class="row align-items-center mb-1">
                    <label class="col-auto col-form-label col-form-label-sm fw-semibold" style="min-width: 9rem;">
                        <fmt:message key="billing.billingOnFavourite.labelServiceCode">
                            <fmt:param value="${row.count}"/>
                        </fmt:message>
                    </label>
                    <div class="col">
                        <div class="d-flex align-items-center gap-1 flex-wrap">
                            <input class="form-control form-control-sm fav-code" type="text"
                                   name="serviceCode"
                                   value="<carlos:encode value='${service.code}' context='htmlAttribute'/>"
                                   maxlength="5" data-on-blur="billing.favourite.upperCase"/>
                            <span class="text-muted small"><fmt:message key="billing.billingOnFavourite.codeHint"/></span>
                            <label class="fw-semibold mb-0 ms-2">
                                <fmt:message key="billing.billingOnFavourite.labelUnit"/>
                            </label>
                            <input class="form-control form-control-sm fav-unit" type="text"
                                   name="serviceUnit"
                                   value="<carlos:encode value='${service.units}' context='htmlAttribute'/>"
                                   maxlength="2"/>
                            <span class="text-muted small"><fmt:message key="billing.billingOnFavourite.unitHint"/></span>
                            <label class="fw-semibold mb-0 ms-2">
                                <fmt:message key="billing.billingOnFavourite.labelAt"/>
                            </label>
                            <input class="form-control form-control-sm fav-at" type="text"
                                   name="serviceAt"
                                   value="<carlos:encode value='${service.at}' context='htmlAttribute'/>"
                                   maxlength="4"/>
                            <span class="text-muted small"><fmt:message key="billing.billingOnFavourite.atHint"/></span>
                        </div>
                    </div>
                </div>
            </c:forEach>

            <%-- Dx row --%>
            <div class="row align-items-center mb-2">
                <label class="col-auto col-form-label col-form-label-sm fw-semibold" style="min-width: 9rem;">
                    <fmt:message key="billing.billingOnFavourite.labelDx"/>
                </label>
                <div class="col">
                    <div class="d-flex align-items-center gap-1 flex-wrap">
                        <input class="form-control form-control-sm fav-dx" type="text" name="dx"
                               value="<carlos:encode value='${favouriteModel.diagnoses[0]}' context='htmlAttribute'/>"
                               maxlength="40"/>
                        <span class="text-muted small"><fmt:message key="billing.billingOnFavourite.dxHint"/></span>
                        <label class="fw-semibold mb-0 ms-2">
                            <fmt:message key="billing.billingOnFavourite.labelDx1"/>
                        </label>
                        <input class="form-control form-control-sm fav-dx" type="text" name="dx1"
                               value="<carlos:encode value='${favouriteModel.diagnoses[1]}' context='htmlAttribute'/>"
                               maxlength="40"/>
                        <label class="fw-semibold mb-0 ms-2">
                            <fmt:message key="billing.billingOnFavourite.labelDx2"/>
                        </label>
                        <input class="form-control form-control-sm fav-dx" type="text" name="dx2"
                               value="<carlos:encode value='${favouriteModel.diagnoses[2]}' context='htmlAttribute'/>"
                               maxlength="40"/>
                    </div>
                </div>
            </div>

            <%-- Save / Close row --%>
            <div class="d-flex gap-2 justify-content-center pt-2 border-top">
                <c:set var="saveAddress" value="${favouriteModel.newName ? '/billing/CA/ON/BillingONFavouriteAdd' : '/billing/CA/ON/BillingONFavouriteSave'}"/>
                <button type="submit" formaction="${ctx}${saveAddress}" class="btn btn-primary btn-sm" id="btnSave">
                    <fmt:message key="admin.resourcebaseurl.btnSave"/>
                </button>
                <button type="button" class="btn btn-secondary btn-sm" data-on-click="close-window">
                    <fmt:message key="admin.resourcebaseurl.btnExit"/>
                </button>
            </div>

        </form>
    </div>
</div>

<div id="billingFavouriteConfig" hidden
     data-start="billing.favourite"
     data-context-path="${carlos:forHtmlAttribute(ctx)}"
     data-confirm-delete="${carlos:forHtmlAttribute(msgConfirmDelete)}"
     data-confirm-save="${carlos:forHtmlAttribute(msgConfirmSave)}"
     data-alert-code="${carlos:forHtmlAttribute(alertInvalidCode)}"
     data-alert-num="${carlos:forHtmlAttribute(alertInvalidNum)}"
     data-alert-dx="${carlos:forHtmlAttribute(alertInvalidDx)}"></div>
</body>
</html>
