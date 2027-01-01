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
<%-- The letters that stand for a kind of appointment in the day templates: opened, changed, added and deleted here. --%>
<%@ page contentType="text/html; charset=UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="schedule.scheduletemplatecodesetting.msgCheckInput" var="checkInputMessage"/>
<!DOCTYPE html>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="schedule.scheduletemplatecodesetting.title"/></title>

        <script type="text/javascript" src="${pageContext.request.contextPath}/js/global.js"></script>
        <script type="text/javascript" src="${pageContext.request.contextPath}/share/javascript/carlos-colour-picker.js"></script>
        <link href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet" type="text/css">
        <!-- Bootstrap -->

        <script language="JavaScript">
            function validateNum() {
                var node = document.getElementById("bookinglimit");

                if (isNaN(node.value)) {
                    alert("${carlos:forJavaScript(checkInputMessage)}");
                    node.focus();
                    return false;
                }

                return true;
            }

            function setfocus() {
                this.focus();
                document.addtemplatecode.code.focus();
                document.addtemplatecode.code.select();
            }
        </script>

    </head>
    <body onLoad="setfocus()">

    <h4><fmt:message key="schedule.scheduletemplatecodesetting.msgApptTemplateCode"/></h4>
    <div class="alert">
        <fmt:message key="schedule.scheduletemplatecodesetting.msgCode"/><br>
        <fmt:message key="schedule.scheduletemplatecodesetting.msgDescription"/><br>
        <fmt:message key="schedule.scheduletemplatecodesetting.msgDuration"/><br>
        <fmt:message key="schedule.scheduletemplatecodesetting.msgColor"/><br>
        <fmt:message key="schedule.scheduletemplatecodesetting.msgBookingLimit"/><br>
    </div>
    <c:choose>
    <c:when test="${colourRefused}">
    <div class="alert alert-danger" role="alert">
        <fmt:message key="schedule.scheduletemplatecodesetting.msgColor"/>
        <fmt:message key="schedule.scheduletemplatecodesetting.msgColorExample"/>
    </div>
    </c:when>
    <c:when test="${not empty actionErrors or not empty fieldErrors}">
    <div class="alert alert-danger" role="alert">
        <carlos:messages value="${actionErrors}" fields="${fieldErrors}" cssClass="mb-0"/>
    </div>
    </c:when>
    </c:choose>
    <div style="text-align: center; background-color: #CCFFCC;">
        <form name="deletetemplatecode" method="post" action="${pageContext.request.contextPath}/schedule/TemplateCodeSettingEdit">
            <fmt:message key="schedule.scheduletemplatecodesetting.formTemplateCode"/>:
            <select name="code">
                <c:forEach var="code" items="${codes}">
                    <option value="${carlos:forHtmlAttribute(code.code)}"><carlos:encode value="${code.code} |${code.description}"/></option>
                </c:forEach>
            </select>
            <input type="submit" class="btn btn-secondary" value='<fmt:message key="schedule.scheduletemplatecodesetting.btnEdit"/>'>
        </form>
    </div>

    <div class="card card-body bg-body-tertiary">
        <%-- The Enter key in a field would press Save, and an existing code would be replaced by the empty form. --%>
        <form name="addtemplatecode" method="post" action="${pageContext.request.contextPath}/schedule/TemplateCodeSettingSave"
              onkeydown="return event.key !== 'Enter' || event.target.tagName !== 'INPUT' || /^(submit|button|image|reset|file|color)$/.test(event.target.type);">
            <div class="mb-3">
                <label class="form-label" for="code"><fmt:message key="schedule.scheduletemplatecodesetting.formCode"/>:</label>
                <div>
                    <input type="text" name="code" id="code" maxlength="1"
                            value="${carlos:forHtmlAttribute(saveRefused ? scheduleTemplateCodeForm.code : opened.code)}">
                </div>
            </div>
            <div class="mb-3">
                <label class="form-label" for="description"><fmt:message key="schedule.scheduletemplatecodesetting.formDescription"/>:</label>
                <div>
                    <input type="text" name="description" id="description" maxlength="40"
                            value="${carlos:forHtmlAttribute(saveRefused ? scheduleTemplateCodeForm.description : opened.description)}">
                </div>
            </div>
            <div class="mb-3">
                <label class="form-label" for="duration"><fmt:message key="schedule.scheduletemplatecodesetting.formDuration"/>:</label>
                <div>
                    <input type="text" name="duration" id="duration" maxlength="3"
                           placeholder="<fmt:message key="schedule.scheduletemplatecodesetting.msgDuration"/>"
                            value="${carlos:forHtmlAttribute(saveRefused ? scheduleTemplateCodeForm.duration : opened.duration)}">
                </div>
            </div>
            <div class="mb-3">
                <label class="form-label" for="color"><fmt:message key="schedule.scheduletemplatecodesetting.formColor"/>:</label>
                <div>
                    <div class="input-group" style="width: 240px;">
                        <input type="text" name="color" id="color" maxlength="10"
                               class="form-control"
                               style="background-color:${carlos:forHtmlAttribute(empty opened ? 'white' : colour)};"
                               placeholder="<fmt:message key="schedule.scheduletemplatecodesetting.msgColorExample"/>"
                               value="${carlos:forHtmlAttribute(saveRefused ? scheduleTemplateCodeForm.color : colour)}">
                        <input type="color" id="colorSwatch" class="form-control form-control-color"
                               aria-label="<fmt:message key="schedule.scheduletemplatecodesetting.formColor"/>"
                               title="<fmt:message key="schedule.scheduletemplatecodesetting.formColor"/>">
                    </div>
                </div>
            </div>
            <div class="mb-3">
                <label class="form-label" for="bookingLimit"><fmt:message key="schedule.scheduletemplatecodesetting.formBookingLimit"/>:</label>
                <div>
                    <input type="text" id="bookinglimit" name="bookinglimit"
                            value="${carlos:forHtmlAttribute(saveRefused ? (empty scheduleTemplateCodeForm.bookinglimit ? '' : scheduleTemplateCodeForm.bookinglimit) : (empty opened ? '1' : opened.bookinglimit))}">
                </div>
            </div>
            <div class="mb-3">
                <label class="form-label" for="limitType"><fmt:message key="schedule.scheduletemplatecodesetting.formLimitType"/>:</label>
                <div>
                    <c:set var="selectedConfirm" value="${saveRefused ? scheduleTemplateCodeForm.confirm : opened.confirm}"/>
                    <c:set var="limit" value="${empty selectedConfirm ? 'No' : selectedConfirm}"/>
                    <input type="radio" name="confirm" value="No" <c:if test="${limit.startsWith('N')}">checked</c:if>><fmt:message key="schedule.scheduletemplatecodesetting.formLimitOff"/>
                    <input type="radio" name="confirm" value="Yes" <c:if test="${limit eq 'Yes'}">checked</c:if>><fmt:message key="schedule.scheduletemplatecodesetting.formLimitWarning"/>
                    <br>
                    <input type="radio" name="confirm" value="Day" <c:if test="${limit eq 'Day'}">checked</c:if>><fmt:message key="schedule.scheduletemplatecodesetting.formLimitSameDay"/>
                    <input type="radio" name="confirm" value="Wk" <c:if test="${limit eq 'Wk'}">checked</c:if>><fmt:message key="schedule.scheduletemplatecodesetting.formLimitSameWeek"/>
                    <input type="radio" name="confirm" value="Onc" <c:if test="${limit eq 'Onc'}">checked</c:if>><fmt:message key="schedule.scheduletemplatecodesetting.formLimitOnCallUrgent"/>
                </div>
                <div style="text-align:right">
                    <br>
                    <%-- Enter presses the first button of the form, and that has to be Save. --%>
                    <span class="d-inline-flex flex-row-reverse gap-1">
                        <input type="submit" class="btn btn-primary" onclick="return validateNum();"
                               value='<fmt:message key="schedule.scheduletemplatecodesetting.btnSave"/>'>
                        <input type="submit" class="btn btn-secondary"
                               formaction="${pageContext.request.contextPath}/schedule/TemplateCodeSettingDelete"
                               value='<fmt:message key="schedule.scheduletemplatecodesetting.btnDelete"/>'>
                    </span>
                    <input type="button" name="Button" class="btn btn-link"
                           value='<fmt:message key="global.btnExit"/>'
                           onClick="window.close()">
                </div>
            </div>
        </form>
    </div>
    <script type="text/javascript">
        document.addEventListener('DOMContentLoaded', function () {
            CarlosColourPicker.bind({
                swatch: document.getElementById('colorSwatch'),
                field: document.getElementById('color'),
                preview: document.getElementById('color'),
                fallbackSwatch: '#ffffff',
                fallbackPreview: 'white'
            });
        });
    </script>
    </body>
</html>
