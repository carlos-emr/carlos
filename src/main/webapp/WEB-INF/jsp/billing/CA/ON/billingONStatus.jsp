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
  Purpose: Supports billingONStatus in the Ontario billing workflow.
  Expected request model data includes: statusModel.
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.i18n.datatablescode" var="dtLanguageCode"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
    <meta charset="UTF-8">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <title>
            <fmt:message key="admin.admin.invoiceRpts"/>
        </title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
        <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
        <carlos:stylesheet href="/library/flatpickr/flatpickr.min.css"/>
        <carlos:stylesheet href="/css/carlosPage.css"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
        <carlos:script src="/js/table-export.js" defer="defer"/>
        <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js" defer="defer"/>
        <carlos:script src="/library/flatpickr/flatpickr.min.js" defer="defer"/>
        <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/billing/CA/ON/billingONStatus.js" defer="defer"/>
        <style>
            table td, th {
                font-size: 12px;
            }

            @media print {
                .d-print-none {
                    display: none !important;
                }
            }
        </style>
    </head>
    <body>
    <jsp:include page="/WEB-INF/jsp/includes/spinner.jspf" flush="true"/>
    <c:if test="${statusModel.partialTotal}">
        <div style="background:#fff3cd;color:#7a5b00;border:1px solid #d4a700;padding:8px;margin:4px 0;">
            <strong>Total may be incomplete.</strong>
            <carlos:encode value="${statusModel.unreadableTotalRowCount}" context="html"/> row(s) had unreadable amounts and were skipped &#8212; refresh, or contact admin if persistent.
        </div>
    </c:if>
    <h3>
        <fmt:message key="admin.admin.invoiceRpts"/>
    </h3>
    <div class="container-fluid"
         data-start="billing.status"
         data-provider-ohip-map="${carlos:forJsonAttribute(statusModel.providerOhipMap)}"
         data-site-providers-map="${carlos:forJsonAttribute(statusModel.siteProvidersMap)}"
         data-selected-site="${carlos:forHtmlAttribute(empty statusModel.requestParamEchoes['site'] ? '' : statusModel.requestParamEchoes['site'])}"
         data-selected-provider="${carlos:forHtmlAttribute(empty statusModel.requestParamEchoes['providerview'] ? '' : statusModel.requestParamEchoes['providerview'])}"
         data-update-status-url="${pageContext.request.contextPath}/billing/CA/ON/BillingONStatusERUpdateStatus"
         data-dt-language-url="${pageContext.request.contextPath}/library/DataTables/i18n/${carlos:forUriComponent(dtLanguageCode)}.json">
        <form name="serviceform" class="d-flex flex-wrap align-items-center gap-2" method="get"
              action="${pageContext.request.contextPath}/billing/CA/ON/ViewBillingONStatus"
              data-on-submit="billing.status.showSpinner">
            <input type="hidden" id="sortName" name="sortName" value="${carlos:forHtmlAttribute(statusModel.sortName)}">
            <input type="hidden" id="sortOrder" name="sortOrder" value="${carlos:forHtmlAttribute(statusModel.sortOrder)}">
            <div class="row card card-body bg-body-tertiary d-print-none">
                <div class="row">
                    <div class="col-md-12">
                        <div class="form-check form-check-inline"><input type="checkbox" class="form-check-input" name="billTypeAll" id="ALL" value="ALL"
                                                              ${statusModel.allBillTypesSelected ? 'checked' : ''} data-on-click="billing.status.changeStatus"><label class="form-check-label" for="ALL">ALL</label></div>
                        <div class="form-check form-check-inline"><input type="checkbox" class="form-check-input" name="billType" id="billType_HCP"
                                                              value="HCP" ${fn:contains(statusModel.billTypes, 'HCP') ? 'checked' : ''}><label class="form-check-label" for="billType_HCP">Bill
                            OHIP</label></div>
                        <div class="form-check form-check-inline"><input type="checkbox" class="form-check-input" name="billType" id="billType_RMB"
                                                              value="RMB" ${fn:contains(statusModel.billTypes, 'RMB') ? 'checked' : ''}><label class="form-check-label" for="billType_RMB">RMB</label></div>
                        <div class="form-check form-check-inline"><input type="checkbox" class="form-check-input" name="billType" id="billType_WCB"
                                                              value="WCB" ${fn:contains(statusModel.billTypes, 'WCB') ? 'checked' : ''}><label class="form-check-label" for="billType_WCB">WCB</label></div>
                        <div class="form-check form-check-inline"><input type="checkbox" class="form-check-input" name="billType" id="billType_NOT"
                                                              value="NOT" ${fn:contains(statusModel.billTypes, 'NOT') ? 'checked' : ''}><label class="form-check-label" for="billType_NOT">Not
                            Bill</label></div>
                        <div class="form-check form-check-inline"><input type="checkbox" class="form-check-input" name="billType" id="billType_PAT"
                                                              value="PAT" ${fn:contains(statusModel.billTypes, 'PAT') ? 'checked' : ''}><label class="form-check-label" for="billType_PAT">Bill
                            Patient</label></div>
                        <div class="form-check form-check-inline"><input type="checkbox" class="form-check-input" name="billType" id="billType_OCF"
                                                              value="OCF" ${fn:contains(statusModel.billTypes, 'OCF') ? 'checked' : ''}><label class="form-check-label" for="billType_OCF">OCF</label></div>
                        <div class="form-check form-check-inline"><input type="checkbox" class="form-check-input" name="billType" id="billType_ODS"
                                                              value="ODS" ${fn:contains(statusModel.billTypes, 'ODS') ? 'checked' : ''}><label class="form-check-label" for="billType_ODS">ODSP</label></div>
                        <div class="form-check form-check-inline"><input type="checkbox" class="form-check-input" name="billType" id="billType_CPP"
                                                              value="CPP" ${fn:contains(statusModel.billTypes, 'CPP') ? 'checked' : ''}><label class="form-check-label" for="billType_CPP">CPP</label></div>
                        <div class="form-check form-check-inline"><input type="checkbox" class="form-check-input" name="billType" id="billType_STD"
                                                              value="STD" ${fn:contains(statusModel.billTypes, 'STD') ? 'checked' : ''}><label class="form-check-label" for="billType_STD">STD/LTD</label></div>
                        <div class="form-check form-check-inline"><input type="checkbox" class="form-check-input" name="billType" id="billType_IFH"
                                                              value="IFH" ${fn:contains(statusModel.billTypes, 'IFH') ? 'checked' : ''}><label class="form-check-label" for="billType_IFH">IFH</label></div>
                    </div>
                    <div class="col-md-10">
                        <c:choose>
                            <c:when test="${statusModel.multisites}">
                                <label>
                                    Site:
                                    <select id="site" name="site" class="form-select" data-on-change="billing.status.changeSite">
                                        <option value="none" style="background-color:white">---select clinic---</option>
                                        <c:forEach var="msite" items="${statusModel.multisiteSites}">
                                            <option value="<carlos:encode value='${msite.name}' context='htmlAttribute'/>"
                                                    style="background-color:<carlos:encode value='${msite.bgColor}' context='cssString'/>"
                                                    ${msite.name eq statusModel.requestParamEchoes['site'] ? 'selected' : ''}>
                                                <carlos:encode value='${msite.name}' context='html'/>
                                            </option>
                                        </c:forEach>
                                    </select>
                                </label>
                                <label>Provider:
                                    <select id="providerview" class="form-select" name="providerview"
                                            data-on-change="billing.status.changeProvider" data-auto-submit="true"></select></label>
                            </c:when>
                            <c:otherwise>
                                <label>
                                    Provider:
                                    <select name="providerview" class="form-select" data-on-change="billing.status.changeProvider" data-auto-submit="false">
                                        <c:choose>
                                            <c:when test="${fn:length(statusModel.providers) eq 1}">
                                                <c:forEach var="po" items="${statusModel.providers}">
                                                    <option value="<carlos:encode value='${po.providerNo}' context='htmlAttribute'/>">
                                                        <carlos:encode value='${po.lastName}' context='html'/>, <carlos:encode value='${po.firstName}' context='html'/>
                                                    </option>
                                                </c:forEach>
                                            </c:when>
                                            <c:otherwise>
                                                <option value="all">All Providers</option>
                                                <c:forEach var="po" items="${statusModel.providers}">
                                                    <option value="<carlos:encode value='${po.providerNo}' context='htmlAttribute'/>"
                                                            ${statusModel.providerNo eq po.providerNo ? 'selected' : ''}>
                                                        <carlos:encode value='${po.lastName}' context='html'/>, <carlos:encode value='${po.firstName}' context='html'/>
                                                    </option>
                                                </c:forEach>
                                            </c:otherwise>
                                        </c:choose>
                                    </select>
                                </label>
                            </c:otherwise>
                        </c:choose>
                        <label>
                            OHIP No.:
                            <input type="text" class="form-control form-control-sm d-inline-block w-auto" name="provider_ohipNo" readonly value="${carlos:forHtmlAttribute(statusModel.providerOhipNo)}"></label>
                    </div>
                    <div class="col-md-6">
                        <label for="xml_vdate">Start:</label>
                        <div class="input-group">
                            <input type="text" class="form-control" name="xml_vdate" id="xml_vdate" style="width:90px" value="${carlos:forHtmlAttribute(statusModel.startDate)}"
                                   pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$" autocomplete="off" required>
                            <span class="input-group-text"><i class="fa-solid fa-calendar"></i></span>
                        </div>
                        <label for="xml_appointment_date">End:
                            <small>
                                <button type="button" class="link-button"
                                        data-on-click="billing.status.fillEndDate"
                                        data-date="${carlos:forHtmlAttribute(statusModel.endDateMinus30)}">30</button>
                                <button type="button" class="link-button"
                                        data-on-click="billing.status.fillEndDate"
                                        data-date="${carlos:forHtmlAttribute(statusModel.endDateMinus60)}">60</button>
                                <button type="button" class="link-button"
                                        data-on-click="billing.status.fillEndDate"
                                        data-date="${carlos:forHtmlAttribute(statusModel.endDateMinus90)}">90</button>
                                days back
                            </small></label>
                        <div class="input-group">
                            <input type="text" class="form-control" name="xml_appointment_date" style="width:90px" id="xml_appointment_date"
                                   value="${carlos:forHtmlAttribute(statusModel.endDate)}" pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$"
                                   autocomplete="off" required>
                            <span class="input-group-text"><i class="fa-solid fa-calendar"></i></span>
                        </div>
                    </div>
                </div>
                <!-- row -->
                <div class="row">
                    <div class="col-md-12">
                        <label>Dx:
                            <input type="text" name="dx" class="form-control form-control-sm d-inline-block w-auto" placeholder="123" value="${carlos:forHtmlAttribute(statusModel.dx)}"></label>
                        <label>Serv. Code:
                            <input type="text" name="serviceCode" class="form-control form-control-sm d-inline-block w-auto" placeholder="A123A"
                                   value="${carlos:forHtmlAttribute(statusModel.serviceCode)}"></label>
                        <label>Demographic:
                            <input type="text" name="demographicNo" class="form-control form-control-sm d-inline-block w-auto" placeholder="1234"
                                   value="${carlos:forHtmlAttribute(statusModel.demoNo)}"></label>
                        <label>RA Code:
                            <input type="text" name="raCode" class="form-control form-control-sm d-inline-block w-auto" placeholder=""
                                   value="${carlos:forHtmlAttribute(statusModel.raCode)}"></label>
                        <label>Claim No (% for any):
                            <input type="text" name="claimNo" class="form-control form-control-sm d-inline-block w-auto" value="${carlos:forHtmlAttribute(statusModel.claimNo)}"></label>
                        <label>
                            Visit Type:
                            <select name="visitType" style="background-color:white;">
                                <option value="-" label="-%" ${fn:startsWith(statusModel.visitType, '-') ? 'selected' : ''}></option>
                                <option value="00" ${fn:startsWith(statusModel.visitType, '00') ? 'selected' : ''}>Clinic Visit</option>
                                <option value="01" ${fn:startsWith(statusModel.visitType, '01') ? 'selected' : ''}>Outpatient Visit</option>
                                <option value="02" ${fn:startsWith(statusModel.visitType, '02') ? 'selected' : ''}>Hospital Visit</option>
                                <option value="03" ${fn:startsWith(statusModel.visitType, '03') ? 'selected' : ''}>ER</option>
                                <option value="04" ${fn:startsWith(statusModel.visitType, '04') ? 'selected' : ''}>Nursing Home</option>
                                <option value="05" ${fn:startsWith(statusModel.visitType, '05') ? 'selected' : ''}>Home Visit</option>
                            </select>
                        </label>
                        <label>
                            Billing Form:
                            <select name="billing_form">
                                <option value="---" selected="selected"> ---</option>
                                <c:forEach var="bf" items="${statusModel.billingForms}">
                                    <option value="<carlos:encode value='${bf.value}' context='htmlAttribute'/>"
                                            ${statusModel.billingForm eq bf.value ? 'selected' : ''}>
                                        <carlos:encode value='${bf.label}' context='html'/>
                                    </option>
                                </c:forEach>
                            </select>
                        </label>
                        <label for="xml_location">Visit Location:</label>
                        <select name="xml_location" id="xml_location" class="form-select">
                            <c:forEach var="loc" items="${statusModel.visitLocations}">
                                <option value="<carlos:encode value='${loc.code}' context='htmlAttribute'/>"
                                        ${statusModel.visitLocation eq loc.code ? 'selected="selected"' : ''}>
                                    <carlos:encode value='${loc.label}' context='html'/>
                                </option>
                            </c:forEach>
                        </select>
                        <label for="paymentStartDate">Payment Start:</label>
                        <div class="input-group">
                            <input type="text" class="form-control" name="paymentStartDate" id="paymentStartDate" style="width:90px"
                                   value="${carlos:forHtmlAttribute(statusModel.paymentStartDate)}" pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$"
                                   autocomplete="off">
                            <span class="input-group-text"><i class="fa-solid fa-calendar"></i></span>
                        </div>
                        <label for="paymentEndDate">Payment End:</label>
                        <div class="input-group">
                            <input type="text" class="form-control" name="paymentEndDate" id="paymentEndDate" style="width:90px"
                                   value="${carlos:forHtmlAttribute(statusModel.paymentEndDate)}" pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$"
                                   autocomplete="off">
                            <span class="input-group-text"><i class="fa-solid fa-calendar"></i></span>
                        </div>
                        <div class="col-md-12">
                            <div class="form-check form-check-inline">
                                <input class="form-check-input" type="radio" name="statusType" id="statusTypeAll"
                                       value="%" ${statusModel.statusType eq '%' ? 'checked' : ''}>
                                <label class="form-check-label" for="statusTypeAll">All</label>
                            </div>
                            <div class="form-check form-check-inline">
                                <input class="form-check-input" type="radio" name="statusType" id="statusTypeRejected"
                                       value="_" ${statusModel.statusType eq '_' ? 'checked' : ''}>
                                <label class="form-check-label" for="statusTypeRejected">Rejected</label>
                            </div>
                            <div class="form-check form-check-inline">
                                <input class="form-check-input" type="radio" name="statusType" id="statusTypeCapitated"
                                       value="H" ${statusModel.statusType eq 'H' ? 'checked' : ''}>
                                <label class="form-check-label" for="statusTypeCapitated">Capitated</label>
                            </div>
                            <div class="form-check form-check-inline">
                                <input class="form-check-input" type="radio" name="statusType" id="statusTypeInvoiced"
                                       value="O" ${statusModel.statusType eq 'O' ? 'checked' : ''}>
                                <label class="form-check-label" for="statusTypeInvoiced">Invoiced</label>
                            </div>
                            <div class="form-check form-check-inline">
                                <input class="form-check-input" type="radio" name="statusType" id="statusTypeBillPatient"
                                       value="P" ${statusModel.statusType eq 'P' ? 'checked' : ''}>
                                <label class="form-check-label" for="statusTypeBillPatient">Bill Patient</label>
                            </div>
                            <div class="form-check form-check-inline">
                                <input class="form-check-input" type="radio" name="statusType" id="statusTypeSubmittedOHIP"
                                       value="B" ${statusModel.statusType eq 'B' ? 'checked' : ''}>
                                <label class="form-check-label" for="statusTypeSubmittedOHIP">Submitted OHIP</label>
                            </div>
                            <div class="form-check form-check-inline">
                                <input class="form-check-input" type="radio" name="statusType" id="statusTypeSettled"
                                       value="S" ${statusModel.statusType eq 'S' ? 'checked' : ''}>
                                <label class="form-check-label" for="statusTypeSettled">Settled/Paid</label>
                            </div>
                            <div class="form-check form-check-inline">
                                <input class="form-check-input" type="radio" name="statusType" id="statusTypeBadDebt"
                                       value="X" ${statusModel.statusType eq 'X' ? 'checked' : ''}>
                                <label class="form-check-label" for="statusTypeBadDebt">Bad Debt</label>
                            </div>
                            <div class="form-check form-check-inline">
                                <input class="form-check-input" type="radio" name="statusType" id="statusTypeDeleted"
                                       value="D" ${statusModel.statusType eq 'D' ? 'checked' : ''}>
                                <label class="form-check-label" for="statusTypeDeleted">Deleted Bill</label>
                            </div>
                        </div>
                        <!--</div>-->
                        <!-- row -->
                        <!--<div class="row">-->
                        <div class="col-md-4" style="padding-top:10px;">
                            <input class="btn btn-primary" type="submit" name="Submit" value="Create Report">
                            <button class="btn btn-secondary" type='button' name='print' value='Print' data-on-click="print-page"><i
                                    class="fa-solid fa-print"></i> Print
                            </button>
                        </div>
                    </div>
                    <!-- row -->
                </div>
            </div>
            <!-- end card card-body bg-body-tertiary -->
        </form>
        <fmt:message key="error.refusal.billingInvoiceListTooLarge" var="tooManyInvoicesMessage"/>
        <form name="invoiceForm" action="${pageContext.request.contextPath}/BillingInvoiceListPrint" method="post"
              data-max-invoices="${carlos:forHtmlAttribute(statusModel.maxInvoicesPerListPrint)}"
              data-too-many-message="<carlos:encode value='${tooManyInvoicesMessage}' context='htmlAttribute'/>">
            <c:choose>
                <c:when test="${statusModel.statusType eq '_'}">
                    <table class="table" id="rejectTbl">
                        <thead>
                        <tr class="table-warning">
                            <th>Insurance#</th>
                            <th>D.O.B</th>
                            <th>Invoice#</th>
                            <th>Ref#</th>
                            <th>Hosp#</th>
                            <th title="admission date">Admitted</th>
                            <th>Claim Error</th>
                            <th>Code</th>
                            <th>Fee</th>
                            <th>Unit</th>
                            <th>Date</th>
                            <th>Dx</th>
                            <th>Exp.</th>
                            <th>Code Error</th>
                            <th>
                                <button class="btn-link d-print-none" type="button" title="Show/Hide Checked"
                                        data-on-click="billing.status.filterChecked">Status
                                </button>
                            </th>
                            <th>Filename</th>
                        </tr>
                        </thead>
                        <c:forEach var="row" items="${statusModel.rejectedBillRows}">
                            <tr class="${carlos:forHtmlAttribute(row.rowClass)}" name="BillingErrorRow"
                                id="BillingErrorRow_<carlos:encode value='${row.id}' context='htmlAttribute'/>">
                                <td><small><carlos:encode value='${row.hin}' context='html'/> <carlos:encode value='${row.ver}' context='html'/></small></td>
                                <td><font size="-1"><carlos:encode value='${row.dob}' context='html'/></font></td>
                                <td style="text-align:right">
                                    <a href="${pageContext.request.contextPath}/billing/CA/ON/BillingONCorrection?billing_no=${carlos:forUriComponent(row.billingNo)}"
                                       data-on-click="open-window"
                                       data-window="billcorrection"
                                       data-window-size="700x800">
                                        <carlos:encode value='${row.billingNo}' context='html'/>
                                    </a>
                                </td>
                                <td><carlos:encode value='${row.refNo}' context='html'/></td>
                                <td><carlos:encode value='${row.facility}' context='html'/></td>
                                <td><carlos:encode value='${row.admittedDate}' context='html'/></td>
                                <td><carlos:encode value='${row.claimError}' context='html'/></td>
                                <td><carlos:encode value='${row.code}' context='html'/></td>
                                <td style="text-align:right">
                                    <carlos:encode value='${row.formattedFee}' context='html'/>
                                    <c:if test="${row.feeUnreadable}">
                                        <span class="alert">Fee unreadable</span>
                                    </c:if>
                                </td>
                                <td style="text-align:right"><carlos:encode value='${row.unit}' context='html'/></td>
                                <td><font size="-1"><carlos:encode value='${row.codeDate}' context='html'/></font></td>
                                <td><carlos:encode value='${row.dx}' context='html'/></td>
                                <td><carlos:encode value='${row.exp}' context='html'/></td>
                                <td><carlos:encode value='${row.codeError}' context='html'/></td>
                                <td style="text-align:center">
                                    <input type="checkbox"
                                           id="status<carlos:encode value='${row.id}' context='htmlAttribute'/>"
                                           name="status<carlos:encode value='${row.id}' context='htmlAttribute'/>"
                                           value="Y" ${row.checked ? 'checked' : ''}
                                           data-on-click="billing.status.updateErStatus"
                                           data-row-id="${carlos:forHtmlAttribute(row.id)}"/>
                                </td>
                                <td id="<carlos:encode value='${row.id}' context='htmlAttribute'/>">
                                    <carlos:encode value='${row.reportName}' context='html'/>
                                </td>
                            </tr>
                        </c:forEach>
                    </table>
                </c:when>
                <c:otherwise>
                    <table class="table display nowrap" id="bListTable" data-export-types="explicit">
                        <thead>
                        <tr>
                            <th><button type="button" class="link-button" data-on-click="billing.status.updateSort" data-sort="ServiceDate">SERVICE
                                DATE</button></th>
                            <th><button type="button" class="link-button"
                                   data-on-click="billing.status.updateSort" data-sort="DemographicNo">PATIENT</button></th>
                            <th class="${statusModel.hideName ? 'd-print-none' : ''}">PATIENT NAME</th>
                            <th><button type="button" class="link-button"
                                   data-on-click="billing.status.updateSort" data-sort="VisitLocation">LOCATION</button></th>
                            <th title="Status">STAT</th>
                            <th>SETTLED</th>
                            <th title="Code Billed">CODE</th>
                            <th title="Amount Billed">BILLED</th>
                            <th title="Amount Paid">PAID</th>
                            <th title="Adjustments">ADJ</th>
                            <th>DX</th>
                            <th>TYPE</th>
                            <th>INVOICE #</th>
                            <th>MESSAGES</th>
                            <th>CASH</th>
                            <th>DEBIT</th>
                            <th>Quantity</th>
                            <th>Provider</th>
                            <c:if test="${statusModel.multisites}">
                                <th>SITE</th>
                            </c:if>
                            <%-- CSV export reads textContent. Keep JSP indentation out of cell text, including when a value is empty. --%>
                            <th class="d-print-none"><button type="button" class="link-button"
                                data-on-click="billing.status.checkAll"><fmt:message key="billing.billingStatus.action"/></button></th>
                        </tr>
                        </thead>
                        <tbody>
                        <c:forEach var="bill" items="${statusModel.billRows}" varStatus="rowStat">
                            <c:set var="demographicUrl" value="${pageContext.request.contextPath}/demographic/DemographicEdit?demographic_no=${carlos:forUriComponent(bill.demographicNo)}"/>
                            <c:set var="invoiceUrl" value="${pageContext.request.contextPath}/billing/CA/ON/BillingONCorrection?billing_no=${carlos:forUriComponent(bill.invoiceNo)}"/>
                            <tr class="${carlos:forHtmlAttribute(bill.rowClass)}">
                                <td style="text-align:center"><carlos:encode value='${bill.billingDate}' context='html'/></td>
                                <td style="text-align:center"><carlos:encode value='${bill.demographicNo}' context='html'/></td>
                                <td style="text-align:center" class="${statusModel.hideName ? 'd-print-none' : ''}"><a href="${carlos:forHtmlAttribute(demographicUrl)}"
                                    data-on-click="billing.status.openReportLink" data-width="740"><carlos:encode value='${bill.demographicName}' context='html'/></a></td>
                                <td style="text-align:center"><carlos:encode value='${bill.facilityNum}' context='html'/></td>
                                <td style="text-align:center"><carlos:encode value='${bill.status}' context='html'/></td>
                                <td style="text-align:center"><carlos:encode value='${bill.settleDate}' context='html'/></td>
                                <td style="text-align:center"><carlos:encode value='${bill.code}' context='html'/></td>
                                <td style="text-align:right" data-export-number="${carlos:forHtmlAttribute(bill.billed)}"><carlos:encode value='${bill.billed}' context='html'/></td>
                                <td style="text-align:right" data-export-number="${carlos:forHtmlAttribute(bill.amountPaid)}"><carlos:encode value='${bill.amountPaid}' context='html'/></td>
                                <td style="text-align:center" data-export-number="${carlos:forHtmlAttribute(bill.adjustment)}"><carlos:encode value='${bill.adjustment}' context='html'/></td>
                                <td style="text-align:center"><carlos:encode value='${bill.recId}' context='html'/></td>
                                <td style="text-align:center"><carlos:encode value='${bill.payProgram}' context='html'/></td>
                                <td style="text-align:center"><a href="${carlos:forHtmlAttribute(invoiceUrl)}"
                                    data-on-click="billing.status.openReportLink" data-width="700" data-row-count="${fn:length(statusModel.billRows)}"><carlos:encode value='${bill.invoiceNo}' context='html'/></a></td>
                                <td class="highlightBox"><a id="A${rowStat.index}" href="${carlos:forHtmlAttribute(invoiceUrl)}"
                                    data-on-click="billing.status.openReportLink" data-width="700" data-row-count="${fn:length(statusModel.billRows)}">Edit</a> <carlos:encode value='${bill.errorCode}' context='html'/></td>
                                <td style="text-align:center" data-export-number="${carlos:forHtmlAttribute(bill.cash)}">$<carlos:encode value='${bill.cash}' context='html'/></td>
                                <td style="text-align:center" data-export-number="${carlos:forHtmlAttribute(bill.debit)}">$<carlos:encode value='${bill.debit}' context='html'/></td>
                                <td style="text-align:center" data-export-number="${carlos:forHtmlAttribute(bill.qty)}"><carlos:encode value='${bill.qty}' context='html'/></td>
                                <td style="text-align:center"><carlos:encode value='${bill.providerName}' context='html'/></td>
                                <c:if test="${statusModel.multisites}">
                                    <c:choose>
                                        <c:when test="${not empty bill.clinicBgColor}">
                                            <td style="background-color:<carlos:encode value='${bill.clinicBgColor}' context='cssString'/>;"><carlos:encode value='${bill.clinicShortName}' context='html'/></td>
                                        </c:when>
                                        <c:otherwise>
                                            <td><carlos:encode value='${bill.clinicShortName}' context='html'/></td>
                                        </c:otherwise>
                                    </c:choose>
                                </c:if>
                                <td style="text-align:center" class="d-print-none"><c:if test="${bill.newInvoice and bill.thirdParty}"><input
                                    type="checkbox" name="invoiceAction"
                                    id="invoiceAction<carlos:encode value='${bill.invoiceNo}' context='htmlAttribute'/>"
                                    value="<carlos:encode value='${bill.invoiceNo}' context='htmlAttribute'/>"/></c:if></td>
                            </tr>
                        </c:forEach>
                        </tbody>
                    </table>
                    <table>
                        <tr class="table-warning">
                            <td>Count:</td>
                            <td style="text-align:center"><carlos:encode value="${statusModel.patientCount}" context="html"/></td>
                            <td style="text-align:center" class="${statusModel.hideName ? 'd-print-none' : ''}">&nbsp;</td>
                            <td>&nbsp;</td>
                            <td>&nbsp;</td>
                            <td>&nbsp;</td>
                            <td>Total:</td>
                            <td style="text-align:right">$<carlos:encode value='${statusModel.totalBilled}' context='html'/></td>
                            <td style="text-align:right"> Paid: $<carlos:encode value='${statusModel.totalPaid}' context='html'/></td>
                            <td style="text-align:right"> Adj: $<carlos:encode value='${statusModel.totalAdjustments}' context='html'/></td>
                            <td>&nbsp;</td>
                            <td>&nbsp;</td>
                            <td>&nbsp;</td>
                            <td>&nbsp;</td>
                            <td style="text-align:center">Cash: $<carlos:encode value='${statusModel.totalCash}' context='html'/></td>
                            <td style="text-align:center">Debit: $<carlos:encode value='${statusModel.totalDebit}' context='html'/></td>
                            <td style="text-align:center">&nbsp;</td>
                            <td>&nbsp;</td>
                            <c:if test="${statusModel.multisites}">
                                <td>&nbsp;</td>
                            </c:if>
                            <td style="text-align:center" class="d-print-none">
                                <button type="button" class="link-button" data-on-click="billing.status.submitPrint">
                                    <fmt:message key="billing.billingStatus.print"/>
                                </button>
                                    <%-- <button type="button" class="link-button" data-on-click="billing.status.submitEmail">
                                        <fmt:message key="billing.billingStatus.email"/>
                                    </button> --%>
                            </td>
                        </tr>
                    </table>
                    <c:if test="${not empty statusModel.billRows}">
                        <a download="carlos_invoices.xls" href="#"
                           data-on-click="billing.status.exportExcel">Export to Excel</a>
                        <a download="carlos_invoices.csv" href="#" data-on-click="billing.status.exportCsv">Export
                            to CSV</a>
                    </c:if>
                </c:otherwise>
            </c:choose>
        </form>
    </div>
    <!-- end container -->
    </body>
</html>
