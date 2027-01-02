<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  The batch billing list: the entries of a provider and a service code, to be billed for one service date or taken out of
  the list. When nothing was billed or removed, the page comes back with the reason, the rows still ticked, and the
  rows that were refused marked and not ticked.
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="ctx" value="${pageContext.request.contextPath}" scope="request"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/library/flatpickr/flatpickr.min.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/library/flatpickr/flatpickr.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/ON/batchBilling.js" defer="defer"/>

    <title><fmt:message key="admin.admin.btnBatchBilling"/></title>

</head>

<body>
<h3><fmt:message key="admin.admin.btnBatchBilling"/></h3>
<c:if test="${not empty actionErrors}">
<div class="alert alert-warning" role="alert" id="batchBillingRefusal">
    <carlos:messages value="${actionErrors}" cssClass="list-unstyled mb-0"/>
</div>
</c:if>

<div class="container-fluid"
     data-start="billing.batch"
     data-list-url="${ctx}/billing/CA/ON/BatchBill"
     data-flatpickr="${batchModel.selectableRowsAvailable ? 'true' : 'false'}">

    <div class="row card card-body bg-body-tertiary d-print-none">

        <form name="serviceform" method="post" action="${ctx}/billing/CA/ON/BatchBillGenerate"
              class="d-flex flex-wrap align-items-center gap-2">
            <div class="col-md-2">
                <label for="providers"><fmt:message key="billing.batchbilling.msgProvider"/></label><br>
                <select id="providers" name="providers" class="form-select" data-on-change="billing.batch.showProvider">
                    <option value="#"><b><fmt:message key="billing.batchbilling.msgProvider"/></b></option>
                    <option value="all" ${batchModel.providerView eq 'all' ? 'selected' : ''}><fmt:message key="billing.batchbilling.msgAllProvider"/></option>
                    <c:forEach var="__p" items="${batchModel.providers}">
                    <option value="${carlos:forHtmlAttribute(__p.providerNo)}"
                            ${batchModel.providerView eq __p.providerNo ? 'selected' : ''}><carlos:encode value="${__p.lastName}" context="html"/>,
                        <carlos:encode value="${__p.firstName}" context="html"/>
                    </option>
                    </c:forEach>
                </select>
            </div>

            <div class="col-md-3">
                <label for="service_code"><fmt:message key="billing.batchbilling.serviceCode"/></label>:
                <select id="service_code" class="form-select" name="service_code">
                    <option value="all" ${batchModel.serviceCode eq 'all' ? 'selected' : ''}><fmt:message key="billing.batchbilling.msgAllServiceCode"/></option>
                    <c:forEach var="__sc" items="${batchModel.serviceCodes}">
                    <option value="${carlos:forHtmlAttribute(__sc)}" ${batchModel.serviceCode eq __sc ? 'selected' : ''}><carlos:encode value="${__sc}" context="html"/>
                    </option>
                    </c:forEach>
                </select>
            </div>

            <div class="col-md-4">
                <label for="clinic_view"><fmt:message key="billing.batchbilling.msgClinicLocation"/></label>:
                <select id="clinic_view" name="clinic_view" class="form-select">
                    <c:forEach var="__cl" items="${batchModel.clinicLocations}">
                    <option value="${carlos:forHtmlAttribute(__cl.code)}"
                            ${batchModel.clinicView eq __cl.code ? 'selected' : ''}><carlos:encode value="${__cl.name}" context="html"/>
                    </option>
                    </c:forEach>
                </select>
            </div>
    </div><!--row well-->

    <%-- Enter in the date or on a box would press Generate, which bills the ticked rows. The form element ends with the
         part above, so this part listens. --%>
    <div class="row" data-on-keydown="billing.batch.blockEnter">

        <c:choose>
        <c:when test="${batchModel.rowsAvailable}">

        <button class="btn float-end" type='button' name='print' value='Print' data-on-click='print-page'><i
                class="fa-solid fa-print"></i> Print
        </button>
        <c:if test="${batchModel.selectableRowsAvailable}">
        <fmt:message key="encounter.oscarConsultationRequest.AttachDocPopup.selectAll" var="selectAllText"/>
        <br/><input type="checkbox" aria-label="${carlos:forHtmlAttribute(selectAllText)}" data-on-click="billing.batch.selectAll"><br/><br/>
        </c:if>

        <table class="table table-striped table-hover table-sm">
            <thead>
            <tr>
                <th><fmt:message key="billing.batchbilling.msgSelection"/></th>
                <th><fmt:message key="billing.batchbilling.msgDemographic"/></th>
                <th><fmt:message key="billing.batchbilling.msgProviderTitle"/></th>
                <th><fmt:message key="billing.batchbilling.msgService"/></th>
                <th><fmt:message key="billing.batchbilling.msgAmount"/></th>
                <th><fmt:message key="billing.batchbilling.msgDiagnostic"/></th>
                <th><fmt:message key="billing.batchbilling.msgLastBillDate"/></th>

            </tr>
            </thead>
            <tbody>

            <c:forEach var="__row" items="${batchModel.rows}">
            <tr class="${__row.refused ? 'table-warning' : ''}">
                <td><input type="checkbox"
                           name="bill" aria-label="${carlos:forHtmlAttribute(__row.demoName)}, ${carlos:forHtmlAttribute(__row.serviceCode)}"
                           value="${carlos:forHtmlAttribute(__row.checkboxValue)}"${__row.checked ? ' checked' : ''}${__row.refused ? ' data-refused="true"' : ''}${__row.removedSelectionNumber gt 0 ? ' disabled' : ''}>
                    <c:if test="${__row.removedSelectionNumber gt 0}">
                    <fmt:message key="billing.batchbilling.submittedRow" var="submittedRowMsg"><fmt:param value="${__row.removedSelectionNumber}"/></fmt:message>
                    <carlos:encode value="${submittedRowMsg}"/>
                    </c:if>
                    <c:if test="${__row.refused and not empty batchModel.refusedRowLabelKey}">
                    <span class="badge text-bg-warning batch-billing-refused"><fmt:message key="${batchModel.refusedRowLabelKey}"/></span>
                    </c:if>
                </td>
                <td><carlos:encode value="${__row.demoName}" context="html"/></td>
                <td><carlos:encode value="${__row.providerName}" context="html"/>
                </td>
                <td><carlos:encode value="${__row.serviceCode}" context="html"/>
                </td>
                <td><carlos:encode value="${__row.billingAmount}" context="html"/>
                </td>
                <td><carlos:encode value="${__row.diagnosticCode}" context="html"/>
                </td>
                <td><carlos:encode value="${__row.lastBilledDate}" context="html"/>
                </td>
            </tr>
            </c:forEach>

            <c:if test="${batchModel.selectableRowsAvailable}">
            <tr>
                <td colspan="7">
                    <div class="col-md-3">
                        <label for="BillDate"><fmt:message key="billing.batchbilling.serviceDate"/></label>
                        <div class="input-group">
                            <input type="text" class="form-control" name="BillDate" id="BillDate"
                                   value="${carlos:forHtmlAttribute(batchModel.defaultBillDate)}"
                                   style="width:90px" autocomplete="off" readonly/>
                            <span class="input-group-text"><i class="fa-solid fa-calendar"></i></span>
                        </div>
                    </div>

                    <fmt:message key="billing.batchbilling.btnSubmit" var="generateText"/>
                    <fmt:message key="billing.batchbilling.btnRemove" var="removeText"/>
                    <fmt:message key="billing.batchbilling.msgConfirmDelete" var="removeQuestion"/>
                    <div class="col-md-4">
                        <input type="submit" class="btn btn-primary" value="${carlos:forHtmlAttribute(generateText)}">
                        <input type="submit" class="btn btn-secondary" value="${carlos:forHtmlAttribute(removeText)}"
                               formaction="${ctx}/billing/CA/ON/BatchBillRemove"
                               data-on-click="billing.batch.confirmRemove"
                               data-confirm-message="${carlos:forHtmlAttribute(removeQuestion)}">
                    </div>
                </td>
            </tr>
            </c:if>

            </tbody>
        </table>
        </c:when>
        <c:when test="${batchModel.filterApplied}">
        <table class="table table-striped table-hover table-sm">
            <tbody>
            <tr>
                <td>* Make selection above to generate batch billing</td>
            </tr>
            </tbody>
        </table>
        </c:when>
        <c:otherwise>
        <table class="table table-striped table-hover table-sm">
            <tbody>
            <tr>
                <td>Nothing to report</td>
            </tr>
            </tbody>
        </table>
        </c:otherwise>
        </c:choose>

        </form>
    </div>

</div>

</body>
</html>
