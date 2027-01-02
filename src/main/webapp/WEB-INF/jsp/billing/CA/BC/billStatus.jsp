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

    Modifications by CARLOS Contributors, 2027: migrated to script-free JSTL/EL rendering with external JS/CSS.
    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.
    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%--
  Page role: Displays BC Bill Status invoice search, filter controls, totals, and batch resubmit/settle form.
  Expected request model data: billStatus (BillStatusViewModel), optional billsNotSaved map.
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.admin.editInvoices" var="editInvoicesTitle"/>
<fmt:message key="billing.billingCorrection.alert.batchNotSaved" var="batchNotSavedLabel"/>
<fmt:message key="billing.billingCorrection.alert.icbcUnsent" var="icbcUnsentLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/"/>
    <title><carlos:encode value="${editInvoicesTitle}"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/library/flatpickr/flatpickr.min.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/css/billing/CA/BC/billStatus.css"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/library/flatpickr/flatpickr.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/BC/billStatus.js" defer="defer"/>
    <%@ include file="/WEB-INF/jsp/common/carlosTableAssets.jspf" %>
</head>
<body>
<div class="container">
    <h3><carlos:encode value="${editInvoicesTitle}"/></h3>

    <%-- One refused line rolls back the entire selection. --%>
    <c:if test="${not empty billsNotSaved}">
        <div class="alert alert-warning" role="alert">
            <carlos:encode value="${batchNotSavedLabel}"/>
            <c:forEach items="${billsNotSaved}" var="bill">
                <fmt:message key="billing.billingCorrection.alert.notSaved" var="notSaved"><fmt:param value="${bill.key}"/></fmt:message>
                <fmt:message key="${bill.value}" var="reason"/>
                <div><carlos:encode value="${notSaved}"/> <carlos:encode value="${reason}"/></div>
            </c:forEach>
        </div>
    </c:if>

    <div class="row card card-body bg-body-tertiary d-print-none">
        <div class="bc-bill-status-align-right">
            <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/oscarReport/ViewManageProvider?action=billingreport"
               data-on-click="open-window" data-window="attachment" data-window-size="720x700">Manage Provider List</a>
        </div>
        <div class="bc-bill-status-align-right"><carlos:encode value="${billStatus.todayDisplay()}" context="html"/></div>

        <c:if test="${billStatus.filterPatient()}">
            <div class="row">
                <div class="col-lg-12">
                    <i>Results for Demographic</i>
                    :
                    <carlos:encode value="${billStatus.patientLastName()}" context="html"/> ,
                    <carlos:encode value="${billStatus.patientFirstName()}" context="html"/> (
                    <carlos:encode value="${billStatus.demographicNo()}" context="html"/> )
                </div>
            </div>
        </c:if>

        <form name="serviceform" method="get" action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/reprocessBill"
              class="d-flex flex-wrap align-items-center gap-2">
            <input type="hidden" name="filterPatient" value="${carlos:forHtmlAttribute(billStatus.filterPatientRaw())}"/>
            <div class="row">
                <div class="col-lg-12">
                    <div class="mb-3">
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="checkbox" id="showMSP" name="showMSP"
                                   value="show"<c:if test="${billStatus.showMsp()}"> checked="checked"</c:if>/>
                            <label class="form-check-label"><a href="#" data-on-click="billing.bc.billStatus.billTypeOnly" data-field="showMSP">MSP</a></label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="checkbox" id="showWCB" name="showWCB"
                                   value="show"<c:if test="${billStatus.showWcb()}"> checked="checked"</c:if>/>
                            <label class="form-check-label"><a href="#" data-on-click="billing.bc.billStatus.billTypeOnly" data-field="showWCB">WCB</a></label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="checkbox" id="showPRIV" name="showPRIV"
                                   value="show"<c:if test="${billStatus.showPriv()}"> checked="checked"</c:if>/>
                            <label class="form-check-label"><a href="#" data-on-click="billing.bc.billStatus.billTypeOnly" data-field="showPRIV">Private</a></label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="checkbox" id="showICBC" name="showICBC"
                                   value="show"<c:if test="${billStatus.showIcbc()}"> checked="checked"</c:if>/>
                            <label class="form-check-label"><a href="#" data-on-click="billing.bc.billStatus.billTypeOnly" data-field="showICBC">ICBC</a></label>
                        </div>
                    </div>
                </div>
            </div>
            <div class="row">
                <div class="col-sm-3">
                    <div class="mb-3">
                        <label for="providerview">Select provider</label>
                        <select name="providerview" id="providerview" class="form-select">
                            <option value="ALL">All Providers</option>
                            <c:forEach var="provider" items="${billStatus.providers()}">
                                <option value="${carlos:forHtmlAttribute(provider.providerNo())}"<c:if test="${provider.picked()}"> selected="selected"</c:if>><carlos:encode value="${provider.lastName()}" context="html"/>, <carlos:encode value="${provider.firstName()}" context="html"/></option>
                            </c:forEach>
                        </select>
                    </div>
                </div>
                <input type="hidden" name="verCode" value="V03"/>
                <div class="col-sm-3">
                    <div class="mb-3">
                        <label for="xml_vdate">Service Start Date:</label>
                        <div class="input-group">
                            <input type="text" name="xml_vdate" class="form-control" id="xml_vdate"
                                   value="${carlos:forHtmlAttribute(billStatus.serviceStartDate())}" placeholder="yyyy-mm-dd"
                                   pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$" autocomplete="off"/>
                            <span class="input-group-text"><i class="fa-solid fa-calendar"></i></span>
                        </div>
                    </div>
                </div>
                <div class="col-sm-3">
                    <div class="mb-3">
                        <label class="bc-bill-status-nowrap" for="xml_appointment_date">Service End Date:
                            <a href="#" data-on-click="billing.bc.billStatus.fillEndDate" data-date="${carlos:forHtmlAttribute(billStatus.endDateMinus30())}">30</a>
                            <a href="#" data-on-click="billing.bc.billStatus.fillEndDate" data-date="${carlos:forHtmlAttribute(billStatus.endDateMinus60())}">60</a>
                            <a href="#" data-on-click="billing.bc.billStatus.fillEndDate" data-date="${carlos:forHtmlAttribute(billStatus.endDateMinus90())}">90</a>
                        </label>
                        <div class="input-group">
                            <input type="text" class="form-control" name="xml_appointment_date" placeholder="yyyy-mm-dd"
                                   id="xml_appointment_date" value="${carlos:forHtmlAttribute(billStatus.serviceEndDate())}"
                                   pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$" autocomplete="off"/>
                            <span class="input-group-text"><i class="fa-solid fa-calendar"></i></span>
                        </div>
                    </div>
                </div>
                <div class="col-sm-3">
                    <div class="mb-3">
                        <label for="demographicNo">Demographic:</label>
                        <input type="text" class="form-control" id="demographicNo" name="demographicNo" size="6"
                               value="${carlos:forHtmlAttribute(billStatus.demographicNo())}"<c:if test="${billStatus.filterPatient()}"> readonly="readonly"</c:if>/>
                    </div>
                </div>
            </div>
            <div class="row">
                <div class="col-lg-12">
                    <div class="mb-3">
                        <c:forEach var="opt" items="${billStatus.billTypeOptions()}">
                            <div class="form-check form-check-inline">
                                <input class="form-check-input" type="radio" name="billTypes"
                                       value="${carlos:forHtmlAttribute(opt.code())}"<c:if test="${not empty opt.title()}"> title="${carlos:forHtmlAttribute(opt.title())}"</c:if><c:if test="${opt.picked()}"> checked="checked"</c:if>/>
                                <label class="form-check-label"><carlos:encode value="${opt.label()}" context="html"/></label>
                            </div>
                        </c:forEach>
                    </div>
                </div>
            </div>
            <div class="mb-3 float-end">
                <input type="hidden" name="submitted" value="yes"/>
                <input class="btn btn-primary" type="submit" name="Submit" value="Create Report"/>
            </div>
        </form>
    </div>

    <%-- Absolute: this page sets <base href> to the context root, so a relative one would miss the module. --%>
    <form name="ReProcessBillingForm" method="post" action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/reprocessBillResubmitSelected">
        <input type="hidden" id="hiddenFilterType" name="hiddenFilterType"
               value="${carlos:forHtmlAttribute(billStatus.hiddenFilterType())}"/>

        <c:if test="${billStatus.listsUnsentClaims()}">
            <div class="alert alert-warning" role="alert"><carlos:encode value="${icbcUnsentLabel}"/></div>
        </c:if>

        <table class="table table-striped table-sm carlos-sort-arrows" data-carlos-table id="resultsTable">
            <thead>
            <tr>
                <th scope="col"><div class="form-check form-check-inline">
                    <input class="form-check-input" type="checkbox" id="checkAll" name="checkAll"/><label for="checkAll" class="form-check-label">Select All</label></div></th>
                <th scope="col" title="INVOICE #"><span data-table-sort>INVOICE #</span></th>
                <th scope="col" title="LINE #"><span data-table-sort>SEQ #</span></th>
                <th scope="col" title="APP. DATE"><span data-table-sort>APP. DATE</span></th>
                <th scope="col" title="TYPE"><span data-table-sort>TYPE</span></th>
                <c:if test="${not billStatus.filterPatient()}">
                    <th scope="col" title="PATIENT"><span data-table-sort>PATIENT</span></th>
                </c:if>
                <th scope="col" title="PRACT"><span data-table-sort>PRACT.</span></th>
                <th scope="col" title="Status"><span data-table-sort>STAT</span></th>
                <th scope="col" title="Fee Code"><span data-table-sort>FEE CODE</span></th>
                <th scope="col" title="QTY"><span data-table-sort>QTY</span></th>
                <th scope="col" title="Amount Billed"><span data-table-sort>AMT</span></th>
                <th scope="col" title="Amount Paid"><span data-table-sort>PAID</span></th>
                <th scope="col"><span data-table-sort>OWED</span></th>
                <th scope="col"><span data-table-sort>DX CODE</span></th>
                <th scope="col">MSGS</th>
            </tr>
            </thead>
            <tbody>
            <c:forEach var="row" items="${billStatus.rows()}">
                <tr>
                    <td>
                        <div class="form-check">
                            <input class="form-check-input" type="checkbox" id="billCheck_${carlos:forHtmlAttribute(row.checkboxValue())}" name="billCheck"
                                   value="${carlos:forHtmlAttribute(row.checkboxValue())}"<c:if test="${row.unknownBalance()}"> disabled="disabled" title="Correct unknown amounts before selecting this bill"</c:if>/>
                        </div>
                    </td>
                    <td data-sort-type="number" data-sort-value="${carlos:forHtmlAttribute(row.billingNo())}">
                        <c:choose>
                            <c:when test="${row.privateBill()}">
                                <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/billingViewReceipt?billing_no=${carlos:forUriComponent(row.billingNo())}"
                                   data-on-click="open-window" data-window="attachment" data-window-size="800x800"><carlos:encode value="${row.billingNo()}" context="html"/></a>
                            </c:when>
                            <c:otherwise><carlos:encode value="${row.billingNo()}" context="html"/></c:otherwise>
                        </c:choose>
                    </td>
                    <td>
                        <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/ViewGenTAS00ByOfficeNo?officeNo=${carlos:forUriComponent(row.billMasterNo())}"
                           data-on-click="open-window" data-window="RecValues" data-window-size="1020x500"><carlos:encode value="${row.seqNum()}" context="html"/></a>
                    </td>
                    <td data-sort-type="date" data-sort-value="${carlos:forHtmlAttribute(row.apptDateSortValue())}"><carlos:encode value="${row.apptDate()}" context="html"/></td>
                    <td><carlos:encode value="${row.billingType()}" context="html"/></td>
                    <c:if test="${not billStatus.filterPatient()}">
                        <td><a href="#" data-on-click="billing.bc.billStatus.setDemographic" data-demo-no="${carlos:forHtmlAttribute(row.demoNo())}"><carlos:encode value="${row.demoName()}" context="html"/></a></td>
                    </c:if>
                    <td><carlos:encode value="${row.providerLastName()}" context="html"/>,<carlos:encode value="${row.providerFirstName()}" context="html"/></td>
                    <td title="${carlos:forHtmlAttribute(row.statusDesc())}"><c:choose><c:when test="${row.statusDesc() == null}">&nbsp;</c:when><c:otherwise><carlos:encode value="${row.statusDesc()}" context="html"/></c:otherwise></c:choose></td>
                    <td><carlos:encode value="${row.code()}" context="html"/></td>
                    <td data-sort-type="number" data-sort-value="${carlos:forHtmlAttribute(row.quantity())}"<c:if test="${row.badAmount()}"> class="bc-bill-status-bad-val" title="Unprocessable Value: value will not be included in total"</c:if>><carlos:encode value="${row.quantity()}" context="html"/></td>
                    <td data-sort-type="number" data-sort-value="${carlos:forHtmlAttribute(row.amountSortValue())}"<c:if test="${row.badAmount()}"> class="bc-bill-status-bad-val" title="Unprocessable Value: value will not be included in total"</c:if>><carlos:encode value="${row.amountDisplay()}" context="html"/></td>
                    <td data-sort-type="number" data-sort-value="${carlos:forHtmlAttribute(row.paidSortValue())}"<c:if test="${row.badPaid()}"> class="bc-bill-status-bad-val" title="Unprocessable Value: value will not be included in total"</c:if>><carlos:encode value="${row.paidDisplay()}" context="html"/></td>
                    <td data-sort-type="number" data-sort-value="${carlos:forHtmlAttribute(row.owedSortValue())}"<c:if test="${row.badOwed()}"> class="bc-bill-status-bad-val" title="Unprocessable Value: value will not be included in total"</c:if>><carlos:encode value="${row.owedDisplay()}" context="html"/></td>
                    <td><carlos:encode value="${row.dx1()}" context="html"/></td>
                    <td>
                        <c:if test="${billStatus.adminAccess()}">
                            <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/reprocessBill?billingmaster_no=${carlos:forUriComponent(row.billMasterNo())}&amp;invoiceNo=${carlos:forUriComponent(row.billingNo())}"
                               data-on-click="open-window" data-window="attachment" data-window-size="1000x700">Edit </a>
                        </c:if>
                        <c:forEach var="rej" items="${row.rejectionLinks()}">
                            <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/reprocessBill?billingmaster_no=${carlos:forUriComponent(rej.billingMasterNo())}"
                               data-on-click="open-window" data-window="attachment" data-window-size="1000x700"> <carlos:encode value="${rej.label()}" context="html"/></a>
                        </c:forEach>
                    </td>
                </tr>
            </c:forEach>
            <c:if test="${billStatus.rowCount() == 0}">
                <tr>
                    <td colspan="${billStatus.filterPatient() ? 14 : 15}" class="bc-bill-status-empty"> No bills</td>
                </tr>
            </c:if>
            </tbody>
            <tfoot>
            <tr>
                <td></td>
                <td></td>
                <td></td>
                <td></td>
                <td></td>
                <c:if test="${not billStatus.filterPatient()}">
                    <td></td>
                </c:if>
                <td>Count:</td>
                <td><carlos:encode value="${billStatus.rowCount()}" context="html"/></td>
                <td></td>
                <td>${billStatus.incompleteTotals() ? 'Total (known amounts only):' : 'Total:'}</td>
                <td><carlos:encode value="${billStatus.totalDisplay()}" context="html"/></td>
                <td><carlos:encode value="${billStatus.paidTotalDisplay()}" context="html"/></td>
                <td><carlos:encode value="${billStatus.owedTotalDisplay()}" context="html"/></td>
                <td></td>
                <td></td>
            </tr>
            </tfoot>
        </table>

        <div class="row">
            <button id="resubmitButton" type="submit" class="btn btn-primary">Reprocess And Resubmit</button>
            <button id="settleButton" type="submit" class="btn btn-primary"
                    formaction="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/reprocessBillSettleSelected">
                Settle
            </button>
            <input class="btn d-print-none" type="button" name="print" value="Print" data-on-click="print-page"/>
        </div>
    </form>
</div>
</body>
</html>
