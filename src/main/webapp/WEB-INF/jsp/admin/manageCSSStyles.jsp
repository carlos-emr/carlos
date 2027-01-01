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
    Purpose: Manage billing-code presentation styles.
    Features: Picker and manual declaration editing with lossless saves and visible validation.
    Parameters: selectedStyle identifies the database row; styleText contains the edited declarations.
    Script: /js/admin/manageCSSStyles.js.
    @since 2026-10-05
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ include file="/WEB-INF/jsp/casemgmt/taglibs.jsp" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.manageCodeStyles.noStyleError" var="noStyleError"/>
<fmt:message key="admin.manageCodeStyles.noStyleNameError" var="noStyleNameError"/>
<fmt:message key="admin.manageCodeStyles.confirmDelete" var="confirmDelete"/>
<fmt:message key="admin.manageCodeStyles.Edit" var="editLabel"/>
<fmt:message key="admin.manageCodeStyles.Delete" var="deleteLabel"/>
<fmt:message key="admin.manageCodeStyles.TextColour" var="textColourLabel"/>
<fmt:message key="admin.manageCodeStyles.BackgroundColour" var="bgColourLabel"/>
<fmt:message key="admin.manageCodeStyles.Apply" var="applyLabel"/>
<fmt:message key="admin.manageCodeStyles.Clear" var="clearLabel"/>
<fmt:message key="admin.manageCodeStyles.Save" var="saveLabel"/>
<c:set var="ctx" value="${pageContext.request.contextPath}" scope="request"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.response.locale.language)}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.admin.manageCodeStyles"/></title>
    <meta charset="UTF-8">
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:script src="/share/javascript/carlos-colour-picker.js" defer="defer"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/admin/manageCSSStyles.js" defer="defer"/>
</head>
<body>

<h3><fmt:message key="admin.admin.manageCodeStyles"/></h3>

<c:if test="${not empty actionErrors or not empty fieldErrors}">
    <div class="alert alert-danger" role="alert"><carlos:messages value="${actionErrors}" fields="${fieldErrors}" cssClass="errorMessage"/></div>
</c:if>

<div class="container-fluid d-flex flex-wrap align-items-center gap-2">

    <c:if test="${not empty requestScope.success and fn:toLowerCase(requestScope.success) eq 'true'}">
        <div class="alert alert-success">
            <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
            <strong><fmt:message key="admin.manageCodeStyles.success"/></strong> <fmt:message key="admin.manageCodeStyles.sucess"/>
        </div>
    </c:if>

    <form id="manageCssStylesForm" action="${pageContext.request.contextPath}/admin/manageCSSStylesSave"
          method="post" accept-charset="UTF-8"
          data-start="admin.manageCodeStyles"
          data-no-style-error="${carlos:forHtmlAttribute(noStyleError)}"
          data-no-style-name-error="${carlos:forHtmlAttribute(noStyleNameError)}"
          data-confirm-delete="${carlos:forHtmlAttribute(confirmDelete)}">
        <div class="row card card-body bg-body-tertiary"><!--select existing styles-->

            <fmt:message key="admin.manageCodeStyles.CurrentStyles"/><br/>

            <select name="selectedStyle" id="style">
                <option value="-1"><fmt:message key="admin.manageCodeStyles.NoneSelected"/></option>
                <c:forEach items="${styles}" var="style">
                    <c:set var="styleId" value="${style.id.toString()}"/>
                    <option value="${carlos:forHtmlAttribute(styleId)}" data-style="${carlos:forHtmlAttribute(style.style)}" <c:if test="${selectedStyle eq styleId}">selected</c:if>>${carlos:forHtml(style.name)}</option>
                </c:forEach>
            </select>

            <input class="btn btn-secondary" type="button" data-on-click="admin.manageCodeStyles.edit"
                   value="${carlos:forHtmlAttribute(editLabel)}"/>
            <input type="submit" name="submit" value="${carlos:forHtmlAttribute(deleteLabel)}" class="btn btn-secondary"
                   data-on-click="admin.manageCodeStyles.delete"
                   formaction="${pageContext.request.contextPath}/admin/manageCSSStylesDelete"/>

        </div>
        <!--select existing styles-->

        <div class="row">

            <label for="styleName"><fmt:message key="admin.manageCodeStyles.StyleName"/></label><br>
            <input type="text" id="styleName" name="styleName" maxlength="255" value="${carlos:forHtmlAttribute(styleName)}"/>

        </div>

        <div class="row">
            <div class="col-md-4">
                <fmt:message key="admin.manageCodeStyles.FontSize"/><br>
                <select id="font-size" data-on-change="admin.manageCodeStyles.addStyle">
                    <option value=""><fmt:message key="admin.manageCodeStyles.NoneSelected"/></option>
                    <option value="xx-small"><fmt:message key="admin.manageCodeStyles.xxSmall"/></option>
                    <option value="x-small"><fmt:message key="admin.manageCodeStyles.xSmall"/></option>
                    <option value="medium"><fmt:message key="admin.manageCodeStyles.medium"/></option>
                    <option value="large"><fmt:message key="admin.manageCodeStyles.large"/></option>
                    <option value="x-large"><fmt:message key="admin.manageCodeStyles.xLarge"/></option>
                    <option value="xx-large"><fmt:message key="admin.manageCodeStyles.xxLarge"/></option>
                </select>
                <br>

                <fmt:message key="admin.manageCodeStyles.FontStyle"/><br>
                <select id="font-style" data-on-change="admin.manageCodeStyles.addStyle">
                    <option value=""><fmt:message key="admin.manageCodeStyles.NoneSelected"/></option>
                    <option value="italic"><fmt:message key="admin.manageCodeStyles.italic"/></option>
                    <option value="oblique"><fmt:message key="admin.manageCodeStyles.oblique"/></option>
                </select>
                <br>

                <fmt:message key="admin.manageCodeStyles.FontVariant"/><br>
                <select id="font-variant" data-on-change="admin.manageCodeStyles.addStyle">
                    <option value=""><fmt:message key="admin.manageCodeStyles.NoneSelected"/></option>
                    <option value="small-caps"><fmt:message key="admin.manageCodeStyles.smallCaps"/></option>
                </select>
                <br>

                <fmt:message key="admin.manageCodeStyles.FontWeight"/><br>
                <select id="font-weight" data-on-change="admin.manageCodeStyles.addStyle">
                    <option value=""><fmt:message key="admin.manageCodeStyles.NoneSelected"/></option>
                    <option value="bold"><fmt:message key="admin.manageCodeStyles.bold"/></option>
                    <option value="bolder"><fmt:message key="admin.manageCodeStyles.bolder"/></option>
                    <option value="lighter"><fmt:message key="admin.manageCodeStyles.lighter"/></option>
                </select>
                <br/>

                <fmt:message key="admin.manageCodeStyles.TextDecoration"/><br>
                <select id="text-decoration" data-on-change="admin.manageCodeStyles.addStyle">
                    <option value=""><fmt:message key="admin.manageCodeStyles.NoneSelected"/></option>
                    <option value="underline"><fmt:message key="admin.manageCodeStyles.underline"/></option>
                    <option value="overline"><fmt:message key="admin.manageCodeStyles.overline"/></option>
                    <option value="line-through"><fmt:message key="admin.manageCodeStyles.lineThrough"/></option>
                </select>
                <br/>

                <label for="color"><fmt:message key="admin.manageCodeStyles.TextColour"/></label><br>
                <input id="colorSwatch" type="color" value="#000000"
                       aria-label="${carlos:forHtmlAttribute(textColourLabel)}"/>
                <input id="color" type="text" size="7"
                       data-on-input="admin.manageCodeStyles.checkColours"
                       data-on-change="admin.manageCodeStyles.checkColours"/>
                <br>

                <label for="background-color"><fmt:message key="admin.manageCodeStyles.BackgroundColour"/></label><br>
                <input id="backgroundColorSwatch" type="color" value="#ffffff"
                       aria-label="${carlos:forHtmlAttribute(bgColourLabel)}"/>
                <input id="background-color" type="text" size="7"
                       data-on-input="admin.manageCodeStyles.checkColours"
                       data-on-change="admin.manageCodeStyles.checkColours"/>
                <br>

            </div><!--span4-->

            <div class="col-md-4">

                <label for="styleText"><fmt:message key="admin.manageCodeStyles.StyleText"/></label>
                <small><label for="manualEnter"><fmt:message key="admin.manageCodeStyles.ManualEnter"/></label>
                    <input type="checkbox" id="manualEnter" data-on-change="admin.manageCodeStyles.enableEdit"></small><br/>
                <textarea rows="8" class="form-control" readonly="readonly" id="styleText" name="styleText">${carlos:forHtml(styleText)}</textarea>
                <input class="btn btn-secondary d-none" id="apply-btn" type="button"
                       value="${carlos:forHtmlAttribute(applyLabel)}"
                       data-on-click="admin.manageCodeStyles.applyStyle"/>

                <br><br>

                <fmt:message key="admin.manageCodeStyles.SampleText"/><br>
                <span id="example"><fmt:message key="admin.manageCodeStyles.Example"/></span>

            </div><!--span6-->
        </div>
        <!-- row -->

        <div class="col-md-10 text-end">
            <hr>
            <input class="btn btn-lg" type="button" value="${carlos:forHtmlAttribute(clearLabel)}"
                   data-on-click="admin.manageCodeStyles.clear"/>
            <input type="submit" name="submit" value="${carlos:forHtmlAttribute(saveLabel)}"
                   class="btn btn-lg btn-primary" data-on-click="admin.manageCodeStyles.save"/>
        </div>

    </form>
</div>

</body>

</html>
