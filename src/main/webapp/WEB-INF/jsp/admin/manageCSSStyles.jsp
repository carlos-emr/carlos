<!DOCTYPE html>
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
    @since 2026-10-05
--%>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>


<%@include file="/WEB-INF/jsp/casemgmt/taglibs.jsp" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="ctx" value="${pageContext.request.contextPath}" scope="request"/>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.admin.manageCodeStyles"/></title>
    <meta charset="UTF-8">
    <link href="<%=request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
    <script type="text/javascript" src="<%= request.getContextPath() %>/share/javascript/carlos-colour-picker.js"></script>
    <script type="text/javascript">

        function getEl(id) {
            return document.getElementById(id);
        }

        function enableEdit(elem) {
            if (elem.checked == true) {
                getEl("styleText").readOnly = false;
                getEl("apply-btn").style.display = 'block';
            } else {
                getEl("styleText").readOnly = true;
                getEl("apply-btn").style.display = 'none';
            }

        }

        function addStyle(id, option) {
            var declarations = getEl("styleText").value.split(";").map(function (part) {
                return part.trim();
            }).filter(function (part) {
                return part && part.split(":", 1)[0].trim().toLowerCase() !== id;
            });
            if (option.value !== "") declarations.push(id + ":" + option.value);
            getEl("styleText").value = declarations.length ? declarations.join(";") + ";" : "";
            getEl("example").style.cssText = getEl("styleText").value;
        }

        var color = "";
        var bgcolor = "";
        var colorPickerBinding = null;
        var bgColorPickerBinding = null;

        function normalizeSwatchHex(value, fallback) {
            if (typeof CarlosColourPicker !== "undefined" && CarlosColourPicker.normalizeHex) {
                return CarlosColourPicker.normalizeHex(value) || fallback;
            }
            var match = String(value || "").trim().match(/^#?([0-9a-f]{3}|[0-9a-f]{6})$/i);
            if (!match) return fallback;
            var hex = match[1].toLowerCase();
            if (hex.length === 3) {
                hex = hex.charAt(0) + hex.charAt(0) + hex.charAt(1) + hex.charAt(1) + hex.charAt(2) + hex.charAt(2);
            }
            return "#" + hex;
        }

        function syncColourSwatches() {
            if (colorPickerBinding) {
                colorPickerBinding.syncFromField();
            } else {
                var colorSwatch = getEl("colorSwatch");
                if (colorSwatch) {
                    colorSwatch.value = normalizeSwatchHex(getEl("color").value, "#000000");
                }
            }
            if (bgColorPickerBinding) {
                bgColorPickerBinding.syncFromField();
            } else {
                var bgSwatch = getEl("backgroundColorSwatch");
                if (bgSwatch) {
                    bgSwatch.value = normalizeSwatchHex(getEl("background-color").value, "#ffffff");
                }
            }
        }

        function bindColourSwatches() {
            if (typeof CarlosColourPicker === "undefined" || typeof CarlosColourPicker.bind !== "function") {
                syncColourSwatches();
                return;
            }
            if (!colorPickerBinding && getEl("colorSwatch") && getEl("color")) {
                colorPickerBinding = CarlosColourPicker.bind({
                    swatch: getEl("colorSwatch"),
                    field: getEl("color"),
                    fallbackSwatch: "#000000",
                    onChange: function () { checkColours(); }
                });
            }
            if (!bgColorPickerBinding && getEl("backgroundColorSwatch") && getEl("background-color")) {
                bgColorPickerBinding = CarlosColourPicker.bind({
                    swatch: getEl("backgroundColorSwatch"),
                    field: getEl("background-color"),
                    fallbackSwatch: "#ffffff",
                    onChange: function () { checkColours(); }
                });
            }
        }

        function pickColour(fieldId, hex) {
            var field = getEl(fieldId);
            if (!field) return;
            field.value = String(hex || "").toUpperCase();
            checkColours();
        }

        function checkColours() {
            if (color != getEl("color").value) {
                addStyle("color", getEl("color"));
                color = getEl("color").value;
            }

            if (bgcolor != getEl("background-color").value) {
                addStyle("background-color", getEl("background-color"));
                bgcolor = getEl("background-color").value;
            }

            syncColourSwatches();
        }

        function edit() {
            var index = getEl("style").selectedIndex;
            var option = getEl("style").options[index];
            reinit();
            getEl("style").selectedIndex = index;
            if (option.value === "-1") return;
            var declarations = option.dataset.style;
            declarations.split(";").forEach(function (declaration) {
                var separator = declaration.indexOf(":");
                if (separator < 0) return;
                var name = declaration.substring(0, separator).trim().toLowerCase();
                var value = declaration.substring(separator + 1).trim();
                var picker = getEl(name);
                if (!picker) return; // Unsupported legacy declarations remain visible for correction.
                if (name === "color" || name === "background-color") picker.value = value;
                else if (picker.options) {
                    for (var i = 0; i < picker.options.length; i++) {
                        if (picker.options[i].value === value) picker.selectedIndex = i;
                    }
                }
            });
            color = getEl("color").value;
            bgcolor = getEl("background-color").value;
            syncColourSwatches();
            getEl("styleText").value = declarations;
            getEl("example").style.cssText = declarations;
            getEl("styleName").value = option.text;
        }

        function checkfields() {
            checkColours();
            var msg = "";

            if (getEl("styleText").value.length == 0) {
                msg = "<fmt:message key="admin.manageCodeStyles.noStyleError"/>";
            }

            if (getEl("styleName").value.trim().length == 0) {
                msg += "\r\n<fmt:message key="admin.manageCodeStyles.noStyleNameError"/>";
            }

            if (msg.length > 0) {
                alert(msg);
                return false;
            }

            getEl("method").value = "save";

            return true;

        }

        function deleteStyle() {

            if (getEl("style").selectedIndex == 0) {
                return false;
            }

            if (confirm("<fmt:message key="admin.manageCodeStyles.confirmDelete"/>")) {
                getEl("method").value = "delete";
                return true;
            }
            return false;
        }

        function applyStyle() {
            getEl("example").style.cssText = getEl("styleText").value;
        }

        function reinit() {
            getEl("style").selectedIndex = 0;
            getEl("font-size").selectedIndex = 0;
            getEl("font-style").selectedIndex = 0;
            getEl("font-variant").selectedIndex = 0;
            getEl("font-weight").selectedIndex = 0;
            getEl("text-decoration").selectedIndex = 0;
            getEl("styleName").value = "";
            getEl("color").value = "";
            getEl("background-color").value = "";
            getEl("styleText").value = "";
            getEl("example").style.cssText = "";
            color = "";
            bgcolor = "";
            syncColourSwatches();
        }

        function init() {
            bindColourSwatches();
            reinit();
            color = getEl("color").value;
            bgcolor = getEl("background-color").value;
        }

        if (typeof document !== "undefined" && typeof document.addEventListener === "function") {
            document.addEventListener("DOMContentLoaded", bindColourSwatches);
        }

    </script>
    <script src="<%=request.getContextPath() %>/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"></script>

</head>
<body>

<h3><fmt:message key="admin.admin.manageCodeStyles"/></h3>

<c:if test="${not empty actionErrors}">
    <div class="alert alert-danger" role="alert"><carlos:messages value="${actionErrors}" cssClass="errorMessage"/></div>
</c:if>

<div class="container-fluid d-flex flex-wrap align-items-center gap-2">

    <%
        String success = (String) request.getAttribute("success");
        if ("true".equalsIgnoreCase(success)) {
    %>
    <div class="alert alert-success">
        <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
        <strong><fmt:message key="admin.manageCodeStyles.success"/></strong> <fmt:message key="admin.manageCodeStyles.sucess"/>
    </div>
    <%
        }
    %>

    <form action="${pageContext.request.contextPath}/admin/manageCSSStyles" method="post" accept-charset="UTF-8">
        <input type="hidden" id="method" name="method" value="save"/>

        <div class="row card card-body bg-body-tertiary"><!--select existing styles-->

            <fmt:message key="admin.manageCodeStyles.CurrentStyles"/><br/>

            <select name="selectedStyle" id="style">
                <option value="-1"><fmt:message key="admin.manageCodeStyles.NoneSelected"/></option>
                <c:forEach items="${styles}" var="style">
                    <c:set var="styleId" value="${style.id.toString()}"/>
                    <option value="${carlos:forHtmlAttribute(styleId)}" data-style="${carlos:forHtmlAttribute(style.style)}" <c:if test="${selectedStyle eq styleId}">selected</c:if>>${carlos:forHtml(style.name)}</option>
                </c:forEach>
            </select>

            <input class="btn btn-secondary" type="button" onclick="edit();return false;"
                   value="<fmt:message key="admin.manageCodeStyles.Edit"/>"/>
            <input type="submit" name="submit" value="<fmt:message key="admin.manageCodeStyles.Delete"/>" class="btn btn-secondary" onclick="return deleteStyle();"/>


        </div>
        <!--select existing styles-->


        <div class="row">

            <label for="styleName"><fmt:message key="admin.manageCodeStyles.StyleName"/></label><br>
            <input type="text" id="styleName" name="styleName" maxlength="255" value="${carlos:forHtmlAttribute(styleName)}"/>
            <!--<br><br>
<small><fmt:message key="admin.manageCodeStyles.Instructions"/></small>-->

        </div>

        <div class="row">
            <div class="col-md-4">
                <fmt:message key="admin.manageCodeStyles.FontSize"/><br>
                <select id="font-size" onchange="addStyle(this.id, this.options[this.selectedIndex]);">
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
                <select id="font-style" onchange="addStyle(this.id, this.options[this.selectedIndex]);">
                    <option value=""><fmt:message key="admin.manageCodeStyles.NoneSelected"/></option>
                    <option value="italic"><fmt:message key="admin.manageCodeStyles.italic"/></option>
                    <option value="oblique"><fmt:message key="admin.manageCodeStyles.oblique"/></option>
                </select>
                <br>

                <fmt:message key="admin.manageCodeStyles.FontVariant"/><br>
                <select id="font-variant" onchange="addStyle(this.id, this.options[this.selectedIndex]);">
                    <option value=""><fmt:message key="admin.manageCodeStyles.NoneSelected"/></option>
                    <option value="small-caps"><fmt:message key="admin.manageCodeStyles.smallCaps"/></option>
                </select>
                <br>

                <fmt:message key="admin.manageCodeStyles.FontWeight"/><br>
                <select id="font-weight" onchange="addStyle(this.id, this.options[this.selectedIndex]);">
                    <option value=""><fmt:message key="admin.manageCodeStyles.NoneSelected"/></option>
                    <option value="bold"><fmt:message key="admin.manageCodeStyles.bold"/></option>
                    <option value="bolder"><fmt:message key="admin.manageCodeStyles.bolder"/></option>
                    <option value="lighter"><fmt:message key="admin.manageCodeStyles.lighter"/></option>
                </select>
                <br/>

                <fmt:message key="admin.manageCodeStyles.TextDecoration"/><br>
                <select id="text-decoration" onchange="addStyle(this.id, this.options[this.selectedIndex]);">
                    <option value=""><fmt:message key="admin.manageCodeStyles.NoneSelected"/></option>
                    <option value="underline"><fmt:message key="admin.manageCodeStyles.underline"/></option>
                    <option value="overline"><fmt:message key="admin.manageCodeStyles.overline"/></option>
                    <option value="line-through"><fmt:message key="admin.manageCodeStyles.lineThrough"/></option>
                </select>
                <br/>

                <label for="color"><fmt:message key="admin.manageCodeStyles.TextColour"/></label><br>
                <input id="colorSwatch" type="color" value="#000000"
                       aria-label="<fmt:message key="admin.manageCodeStyles.TextColour"/>"/>
                <input id="color" type="text" size="7" oninput="checkColours();" onchange="checkColours();"/>
                <br>

                <label for="background-color"><fmt:message key="admin.manageCodeStyles.BackgroundColour"/></label><br>
                <input id="backgroundColorSwatch" type="color" value="#ffffff"
                       aria-label="<fmt:message key="admin.manageCodeStyles.BackgroundColour"/>"/>
                <input id="background-color" type="text" size="7" oninput="checkColours();" onchange="checkColours();"/>
                <br>


            </div><!--span4-->


            <div class="col-md-4">

                <label for="styleText"><fmt:message key="admin.manageCodeStyles.StyleText"/></label>
                <small><label for="manualEnter"><fmt:message key="admin.manageCodeStyles.ManualEnter"/></label>
                    <input type="checkbox" id="manualEnter" onclick="enableEdit(this);"></small><br/>
                <textarea rows="8" class="form-control" readonly="true" id="styleText" name="styleText">${carlos:forHtml(styleText)}</textarea>
                <input class="btn btn-secondary" id="apply-btn" type="button"
                       value="<fmt:message key="admin.manageCodeStyles.Apply"/>" onclick="applyStyle();return false;"
                       style="display:none"/>

                <br><br>

                <fmt:message key="admin.manageCodeStyles.SampleText"/><br>
                <span id="example"><fmt:message key="admin.manageCodeStyles.Example"/></span>

            </div><!--span6-->
        </div>
        <!-- row -->


        <div class="col-md-10" style="text-align:right;">
            <hr>
            <input class="btn btn-lg" type="button" value="<fmt:message key="admin.manageCodeStyles.Clear"/>"
                   onclick="reinit();return false;"/>
            <input type="submit" name="submit" value="<fmt:message key="admin.manageCodeStyles.Save"/>" class="btn btn-lg btn-primary" onclick="return checkfields();" />
        </div>

    </form>
</div>


</body>

</html>
