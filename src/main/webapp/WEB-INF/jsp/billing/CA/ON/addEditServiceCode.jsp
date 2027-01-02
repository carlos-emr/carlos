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
  The OHIP service codes and their fees: a code is searched, then one of its entries is changed or another one is added.
  Model: addEditModel (AddEditServiceCodeViewModel).
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="admin.admin.manageBillingServiceCode"/></title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/library/flatpickr/flatpickr.min.css"/>
        <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
        <carlos:script src="/library/flatpickr/flatpickr.min.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/billing/CA/ON/addEditServiceCode.js" defer="defer"/>

        <style type="text/css">
            input[name=value], input[name=percentage], input[name=min], input[name=max] {
                width: 70px;
            }

            input[name=termination_date], input[name=billingservice_date] {
                width: 90px;
            }

            input[name=description] {
                width: 350px;
            }
        </style>

    </head>
    <body>
    <h3><fmt:message key="admin.admin.manageBillingServiceCode"/></h3>

    <div class="container-fluid card card-body bg-body-tertiary">

        <div class="alert alert-<carlos:encode value="${addEditModel.alert}" context="htmlAttribute"/>">
            <c:forEach var="__line" items="${addEditModel.messageLines()}" varStatus="__lineStatus"><c:if test="${not __lineStatus.first}"><br/></c:if><carlos:encode value="${__line}"/></c:forEach>
        </div>

        <%-- Search stays the first button of the form, because the Enter key presses it. --%>
        <form method="post" id="baseurl" name="baseurl" data-start="billing.serviceCode"
              action="${pageContext.request.contextPath}/billing/CA/ON/AddEditServiceCodeSearch">
            <input type="hidden" name="searchedCode" value="<carlos:encode value="${addEditModel.searchedCode}" context="htmlAttribute"/>">

            <div class="col-md-10">
                Service Code <small>5 Characters, e.g. A001A</small><br>
                <div class="input-group">
                    <input type="text" name="service_code" value="<carlos:encode value="${addEditModel.prop['service_code']}" context="htmlAttribute"/>"
                           class="col-md-2" maxlength='5' data-on-blur="billing.serviceCode.upperCase"/>
                    <button class="btn btn-primary" type="submit" data-on-click="billing.serviceCode.search">Search
                    </button>
                </div>
                <br/>
                <%-- Shown for a single row too, so the edit always posts the chosen row's id. --%>
                <c:if test="${fn:length(addEditModel.codes) > 0}">
                <label for="billingservice_no">Edit Entry</label><br>
                <select name="billingservice_no" id="billingservice_no" data-on-change="billing.serviceCode.showEntry">
                    <c:forEach var="__c" items="${addEditModel.codes}">
                    <option value="<carlos:encode value='${__c.key}' context='htmlAttribute'/>" <c:if test="${addEditModel.prop['billingservice_no'] == __c.key}">selected</c:if>><carlos:encode value="${__c.value}" context="html"/> (#<carlos:encode value="${__c.key}" context="html"/>)</option>
                    </c:forEach>
                </select>
                <button type="submit" id="showEntry" hidden formnovalidate
                        formaction="${pageContext.request.contextPath}/billing/CA/ON/AddEditServiceCodeEntry"></button>
                </c:if>
            </div>

            <div class="col-md-10">
                Description <small>50 Characters</small><br>
                <textarea name="description" class="form-control"><carlos:encode value="${addEditModel.prop['description']}" context="html"/></textarea>
            </div>

            <div class="col-md-10">
                Style<br>
                <select id="servicecode_style" name="servicecode_style" class="form-select"
                        data-on-change="billing.serviceCode.styleChange" title="CSS Style Viewer">
                    <option value="-1,None">None</option>
                    <c:forEach var="__cs" items="${addEditModel.cssStyles}">
                    <option value="<carlos:encode value='${__cs.id}' context='htmlAttribute'/>,<carlos:encode value='${__cs.style}' context='htmlAttribute'/>" <c:if test="${addEditModel.prop['displaystyle'] == __cs.id}">selected</c:if>><carlos:encode value="${__cs.name}" context="html"/></option>
                    </c:forEach>
                </select>
                <br>
                <textarea id="displayStyle" readonly="readonly" class="form-control"></textarea>
            </div>

            <div class="col-md-2">
                Fee <small> e.g. 18.20</small><br>
                <input type="text" name="value" value="<carlos:encode value="${addEditModel.prop['value']}" context="htmlAttribute"/>" size='8' maxlength='8'
                       pattern="\d+(\.\d{2})?"><br/>
            </div>

            <div class="col-md-6">
                Percentage <small> e.g. 0.20</small><br>
                <input type="text" name="percentage" value="<carlos:encode value="${addEditModel.prop['percentage']}" context="htmlAttribute"/>" size='8'
                       maxlength='8'>
                min.<input type="text" name="min" value="<carlos:encode value="${addEditModel.prop['min']}" context="htmlAttribute"/>" size='7' maxlength='8'>
                max.<input type="text" name="max" value="<carlos:encode value="${addEditModel.prop['max']}" context="htmlAttribute"/>" size='7' maxlength='8'>
            </div>

            <div class="col-md-2">
                <label for="billingservice_date">Issued Date</label>
                <div class="input-group">
                    <input type="text" name="billingservice_date" id="billingservice_date"
                           class="form-control" value="<carlos:encode value="${addEditModel.prop['billingservice_date']}" context="htmlAttribute"/>"
                           pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$" autocomplete="off"/>
                    <input type="hidden" hidden id="issued-date-picker"/>
                    <button type="button" id="open-issued-date-picker" class="input-group-text"
                            aria-label="Choose issued date"><i class="fa-solid fa-calendar"></i></button>
                </div>
            </div>

            <div class="col-md-2">
                <label for="termination_date">Termination Date</label>
                <div class="input-group">
                    <input type="text" name="termination_date" id="termination_date"
                           class="form-control" value="<carlos:encode value="${addEditModel.prop['termination_date']}" context="htmlAttribute"/>"
                           pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$" autocomplete="off"/>
                    <input type="hidden" hidden id="termination-date-picker"/>
                    <button type="button" id="open-termination-date-picker" class="input-group-text"
                            aria-label="Choose termination date"><i class="fa-solid fa-calendar"></i></button>
                </div>
            </div>

            <div class="col-md-10">
                <input type="checkbox" name="sliFlag" id="sliFlag" value="true" <c:if test="${addEditModel.prop['sliFlag'] == 'true'}">checked</c:if>> <label for="sliFlag">Requires SLI Code</label>
            </div>

            <div class="col-md-10">
                <br>
                <%-- Save adds the first entry of a code that has none. --%>
                <c:set var="saveAddress" value="${empty addEditModel.codes ? '/billing/CA/ON/AddEditServiceCodeAdd' : '/billing/CA/ON/AddEditServiceCodeSave'}"/>
                <button class="btn btn-secondary mb-2" type="submit" data-on-click="billing.serviceCode.save"
                        formaction="${pageContext.request.contextPath}${saveAddress}"><fmt:message key="admin.resourcebaseurl.btnSave"/></button>
                <c:if test="${not empty addEditModel.codes}">
                <button class="btn btn-secondary mb-2" type="submit" data-on-click="billing.serviceCode.save"
                        formaction="${pageContext.request.contextPath}/billing/CA/ON/AddEditServiceCodeAdd"><fmt:message key="admin.resourcebaseurl.btnAdd"/></button>
                </c:if>
            </div>

        </form>
    </div>

    </body>
</html>
