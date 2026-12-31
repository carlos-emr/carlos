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
  The private service codes of the clinic and their fees: a code is searched, then it is added, changed or deleted.
  Model: privateCodeModel (BillingOnEditPrivateCodeViewModel).
--%>
<!DOCTYPE html>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>

<!DOCTYPE html>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="admin.admin.managePrivBillingCode"/></title>

        <link href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
        <link href="${pageContext.request.contextPath}/library/flatpickr/flatpickr.min.css" rel="stylesheet">
        <link href="${pageContext.request.contextPath}/css/fontawesome-all.min.css" rel="stylesheet">

        <script language="JavaScript">

            <!--
            function setfocus() {
                this.focus();
                document.forms[1].service_code.focus();
                document.forms[1].service_code.select();
            }

            function onSearch() {
                var ret = checkServiceCode();
                return ret;
            }

            function onSave() {
                var ret = checkServiceCode();
                if (ret == true) {
                    ret = checkAllFields();
                }
                if (ret == true) {
                    ret = confirm("Are you sure you want to save?");
                }
                return ret;
            }

            function onDelete() {
                var ret = checkServiceCode();
                if (ret == true) {
                    ret = confirm("Are you sure you want to Delete?");
                }
                return ret;
            }

            function checkServiceCode() {
                var b = true;
                if (document.forms[1].service_code.value.length == 0) {
                    b = false;
                    alert("You must type in a service code with letters/digits.");
                }
                return b;
            }

            function checkAllFields() {
                var b = true;
                b = checkServiceCode();
                if (document.forms[1].value.value.length > 0) {
                    if (!isNumber(document.forms[1].value.value)) {
                        b = false;
                        alert("You must type in a number in the field fee");
                    }
                } else if (document.forms[1].value.value.length == 0) {
                    b = false;
                    alert("You must type in a number in the field fee");
                }

                if (document.forms[1].billingservice_date.value.length < 10) {
                    b = false;
                    alert("You need to select a date from the calendar.");
                }
                return b;
            }

            function isNumber(s) {
                var i;
                for (i = 0; i < s.length; i++) {
                    // Check that current character is number.
                    var c = s.charAt(i);
                    if (c == ".") continue;
                    if (((c < "0") || (c > "9"))) return false;
                }
                // All characters are numbers.
                return true;
            }

            function upCaseCtrl(ctrl) {
                ctrl.value = ctrl.value.toUpperCase();
            }

            function setFlag() {
                if (document.getElementById("gstCheck").checked == true) {
                    document.getElementById("gstFlag").value = "1";
                } else {
                    document.getElementById("gstFlag").value = "0";
                }
            }

            //-->

        </script>
    </head>
    <body>

    <h3><fmt:message key="admin.admin.managePrivBillingCode"/></h3>

    <div class="container-fluid">

        <div class="card card-body bg-body-tertiary">
            <form method="post" name="baseur0" action="${pageContext.request.contextPath}/billing/CA/ON/BillingONPrivateCodeSearch" class="d-flex flex-wrap align-items-center gap-2">

                Select Code to edit:<br>
                <select name="service_code" id="service_code" required>
                    <option selected="selected" value="">- choose one -</option>
                    <c:forEach var="opt" items="${privateCodeModel.options}">
                        <option value="<carlos:encode value='${opt.code}' context='htmlAttribute'/>"><carlos:encode value="${opt.label}" context="html"/>
                        </option>
                    </c:forEach>
                </select>
                <input class="btn btn-secondary" type="submit" value="Edit">
            </form>
        </div><!--select code to edit well-->

        <div class="card card-body bg-body-tertiary">
            <%-- Search stays the first button of the form, because the Enter key presses it. --%>
            <form method="post" name="baseurl" action="${pageContext.request.contextPath}/billing/CA/ON/BillingONPrivateCodeSearch">
                <input type="hidden" name="searchedCode" value="<carlos:encode value="${privateCodeModel.searchedCode}" context="htmlAttribute"/>">

                <div class="alert alert-<carlos:encode value='${privateCodeModel.alertLevel}' context='htmlAttribute'/>">
                    <%-- The message holds a <br>. ServiceCodePersister encodes the code in it. --%>
                    ${privateCodeModel.message}
                </div>

                Private Code_ <small>(e.g. O001A)</small><br>
                <div class="input-group">
                    <input type="text" name="service_code"
                           value="<carlos:encode value="${privateCodeModel.formFields['service_code']}" context="htmlAttribute"/>" class="col-md-2" maxlength='10'
                           onblur="upCaseCtrl(this)" required/>
                    <button type="submit" class="btn btn-primary" onclick="javascript:return onSearch();">Search
                    </button>
                </div>

                <br>

                Description<br>
                <input type="text" name="description" value="<carlos:encode value='${privateCodeModel.formFields[\"description\"]}' context='htmlAttribute'/>" size='50'><br>

                Fee <small>(format: xx.xx, e.g. 18.20)</small><br>
                <input type="text" name="value" value="<carlos:encode value='${privateCodeModel.formFields[\"value\"]}' context='htmlAttribute'/>" size='8' maxlength='8'> <br>

                <c:set var="gstChecked" value="${privateCodeModel.formFields['gstFlag'] == '1'}"/>
                <input type="checkbox" name="gstCheck" id="gstCheck" onclick="setFlag()"
                       <c:if test="${gstChecked}">checked</c:if>/> <label for="gstCheck">Add GST</label> <br>

                <input type="hidden" value='<carlos:encode value="${gstChecked ? '1' : '0'}" context="htmlAttribute"/>' id="gstFlag" name="gstFlag"/>

                <br>

                Issued Date <small>(effective date)</small><br>

                <div class="input-group date" data-date="">
                    <input style="width:90px" name="billingservice_date" id="billingservice_date" size="16" type="text"
                           value="<carlos:encode value='${privateCodeModel.formFields[\"billingservice_date\"]}' context='htmlAttribute'/>" pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$" readonly>
                    <span class="input-group-text"><i class="fa-solid fa-calendar"></i></span>
                </div>

                <br>
                <input class="btn btn-secondary" type="submit" value="Delete" onclick="javascript:return onDelete();"
                       formaction="${pageContext.request.contextPath}/billing/CA/ON/BillingONPrivateCodeDelete">
                <c:set var="saveAddress" value="${privateCodeModel.newCode ? '/billing/CA/ON/BillingONPrivateCodeAdd' : '/billing/CA/ON/BillingONPrivateCodeSave'}"/>
                <button class="btn btn-secondary" type="submit" onclick="javascript:return onSave();"
                        formaction="${pageContext.request.contextPath}${saveAddress}"><fmt:message key="admin.resourcebaseurl.btnSave"/></button>
            </form>
        </div><!--edit/add well-->

    </div>

    <script src="${pageContext.request.contextPath}/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"></script>
    <script src="${pageContext.request.contextPath}/library/flatpickr/flatpickr.min.js"></script>

    </body>
    <script type="text/javascript">
        document.addEventListener('DOMContentLoaded', function () {
            setfocus();
            flatpickr('#billingservice_date', {dateFormat: "Y-m-d", allowInput: true});
        });
    </script>
</html>
