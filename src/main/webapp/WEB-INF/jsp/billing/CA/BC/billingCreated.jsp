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
    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="billing.bc.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css" media="all"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css" media="all"/>
    <carlos:stylesheet href="/css/billing/CA/BC/billingCreated.css" media="all"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/BC/billingCreated.js" defer="defer"/>
</head>
<body>
<div class="wrapper">
    <form class="d-flex flex-wrap align-items-center gap-2" action="${pageContext.request.contextPath}/billing/CA/BC/SaveBilling" method="post">
        <%-- The bill under review (BcBillStaging): the save bills exactly this one (issue #4673). --%>
        <input type="hidden" name="billKey" value="${carlos:forHtmlAttribute(billKey)}">
        <%-- One save per rendering of this review (issue #7115): a double click, a reload of the saved
             page or Back and Save again answers from the first save instead of billing again.
             FormSubmissionGuard.PARAMETER, bound to this bill's key. --%>
        <input type="hidden" name="carlosFormSubmission" value="${carlos:forHtmlAttribute(formSubmissionToken)}">
        <%-- The revision of the bill this page shows (BcBillStaging.REVISION_PARAMETER): another review
             of the same bill, or one that saw it before an "Another Bill" save, cannot bill it again. --%>
        <input type="hidden" name="billRevision" value="${carlos:forHtmlAttribute(billRevision)}">

        <div id="page-header">
            <table id="carlosBillingHeader">
                <tr>
                    <td id="carlosBillingHeaderLeftColumn"><h1><fmt:message key="billing.bc.title"/></h1></td>
                    <td id="carlosBillingHeaderCenterColumn">Billing Summary</td>
                </tr>
            </table>
        </div>
        <div class="container-fluid">
            <table>
                <tr>
                    <td>
                        <table class="table table-sm table-striped">
                            <tr class="table-heading">
                                <td colspan="6">Patient Information</td>
                            </tr>
                            <tr>
                                <th>Patient Name:</th>
                                <td><carlos:encode value="${billingSessionBean.patientName}"/></td>
                                <th>Patient PHN:</th>
                                <td><carlos:encode value="${billingSessionBean.patientPHN}"/></td>
                                <th>Health Card Type:</th>
                                <td><carlos:encode value="${billingSessionBean.patientHCType}"/></td>
                            </tr>
                            <tr>
                                <th>Patient DoB:</th>
                                <td><carlos:encode value="${billingSessionBean.patientDoB}"/></td>
                                <th>Patient Age:</th>
                                <td><carlos:encode value="${billingSessionBean.patientAge}"/></td>
                                <th>Patient Sex:</th>
                                <td><carlos:encode value="${billingSessionBean.patientSex}"/></td>
                            </tr>
                            <tr>
                                <th>Patient Address:</th>
                                <td><carlos:encode value="${billingSessionBean.patientAddress1}"/></td>
                                <th>City:</th>
                                <td><carlos:encode value="${billingSessionBean.patientAddress2}"/></td>
                                <th>Postal:</th>
                                <td><carlos:encode value="${billingSessionBean.patientPostal}"/></td>
                            </tr>
                        </table>

                        <table class="table table-sm table-striped">
                            <tr class="table-heading">
                                <td colspan="8">Billing Information</td>
                            </tr>
                            <tr>
                                <th>Billing Type:</th>
                                <td><carlos:encode value="${billingSessionBean.billingType}"/></td>
                                <th>Service Location:</th>
                                <td><carlos:encode value="${billingSessionBean.visitType}"/></td>
                                <th>Clarification Code:</th>
                                <td><carlos:encode value="${billingSessionBean.visitLocation}"/></td>
                                <th>Payment Method:</th>
                                <td><carlos:encode value="${billingSessionBean.paymentTypeName}"/></td>
                            </tr>
                            <tr>
                                <th>Service Date:</th>
                                <td><carlos:encode value="${billingSessionBean.serviceDate}"/></td>
                                <th>Service To Date:</th>
                                <td><carlos:encode value="${billingSessionBean.service_to_date}"/></td>
                                <th>After Hours:</th>
                                <td><carlos:encode value="${createdPage.afterHoursLabel}"/></td>
                                <th>Time Call:</th>
                                <td><carlos:encode value="${billingSessionBean.timeCall}"/></td>
                            </tr>
                            <tr>
                                <th>Start:</th>
                                <td><carlos:encode value="${billingSessionBean.startTime}"/></td>
                                <th>End:</th>
                                <td><carlos:encode value="${billingSessionBean.endTime}"/></td>
                                <th>Billing Provider:</th>
                                <td><carlos:encode value="${createdPage.billingProviderName}"/></td>
                                <th>Appointment Provider:</th>
                                <td><carlos:encode value="${createdPage.appointmentProviderName}"/></td>
                            </tr>
                            <tr>
                                <th>Creator:</th>
                                <td><carlos:encode value="${createdPage.creatorName}"/></td>
                                <th>Dependent:</th>
                                <td><carlos:encode value="${billingSessionBean.dependent}"/></td>
                                <th>Sub Code:</th>
                                <td><carlos:encode value="${billingSessionBean.submissionCode}"/></td>
                                <th>&nbsp;</th>
                                <td>&nbsp;</td>
                            </tr>
                            <tr>
                                <th>Short Note:</th>
                                <td colspan="3"><carlos:encode value="${billingSessionBean.shortClaimNote}"/></td>
                                <th>ICBC Claim #:</th>
                                <td colspan="3"><carlos:encode value="${billingSessionBean.icbc_claim_no}"/></td>
                            </tr>
                            <tr>
                                <th><carlos:encode value="${createdPage.referral1Label}"/></th>
                                <td colspan="3"><carlos:encode value="${createdPage.referral1Name}"/> <carlos:encode value="${createdPage.referral1Bracketed}"/></td>
                                <th><carlos:encode value="${createdPage.referral2Label}"/></th>
                                <td colspan="3"><carlos:encode value="${createdPage.referral2Name}"/> <carlos:encode value="${createdPage.referral2Bracketed}"/></td>
                            </tr>
                        </table>

                        <table>
                            <tr>
                                <td>
                                    <table class="table table-sm table-striped">
                                        <tr class="table-heading">
                                            <td><fmt:message key="billing.service.code"/></td>
                                            <td><fmt:message key="billing.service.desc"/></td>
                                            <td><fmt:message key="billing.service.unit"/></td>
                                            <td><fmt:message key="billing.service.fee"/></td>
                                            <td><fmt:message key="billing.service.total"/></td>
                                        </tr>
                                        <c:forEach var="bi" items="${createdPage.items}">
                                            <tr>
                                                <td><carlos:encode value="${bi.serviceCode}"/></td>
                                                <td><carlos:encode value="${bi.description}"/></td>
                                                <td><carlos:encode value="${bi.unit}"/></td>
                                                <td><input type="text" class="form-control"
                                                           name="dispPrice+${carlos:forHtmlAttribute(bi.serviceCode)}"
                                                           value="${carlos:forHtmlAttribute(bi.dispPrice)}"/></td>
                                                <td><carlos:encode value="${bi.dispLineTotal}"/></td>
                                            </tr>
                                        </c:forEach>
                                        <tr>
                                            <th colspan="4">Total:</th>
                                            <td><carlos:encode value="${billingSessionBean.grandtotal}"/></td>
                                        </tr>
                                        <c:if test="${createdPage.privateBill}">
                                            <%-- The fee of a taxable service is shown without its GST, the line total with it. --%>
                                            <tr>
                                                <td colspan="5"><fmt:message key="billing.bc.invoice.totalsIncludeGst"/></td>
                                            </tr>
                                        </c:if>
                                    </table>
                                </td>
                                <td>
                                    <table class="table table-sm table-striped">
                                        <tr class="table-heading">
                                            <td><fmt:message key="billing.diagnostic.code"/></td>
                                            <td><fmt:message key="billing.diagnostic.desc"/></td>
                                        </tr>
                                        <c:forEach var="dx" items="${createdPage.dxRows}">
                                            <tr>
                                                <td><carlos:encode value="${dx.code}"/></td>
                                                <td><carlos:encode value="${dx.description}"/></td>
                                            </tr>
                                        </c:forEach>
                                    </table>
                                </td>
                            </tr>
                            <tr>
                                <td>
                                    <table class="table table-sm table-striped">
                                        <tr class="table-heading">
                                            <td>notes</td>
                                        </tr>
                                        <tr>
                                            <td colspan="4"><carlos:encode value="${billingSessionBean.notes}"/></td>
                                        </tr>
                                    </table>
                                </td>
                                <td>
                                    <table class="table table-sm table-striped">
                                        <tr class="table-heading">
                                            <td>Internal Notes</td>
                                        </tr>
                                        <tr>
                                            <td colspan="4"><carlos:encode value="${billingSessionBean.messageNotes}"/></td>
                                        </tr>
                                    </table>
                                </td>
                            </tr>
                        </table>
                    </td>
                </tr>
            </table>

            <div class="container-fluid">
                <div class="float-end button-bar">
                    <c:if test="${createdPage.privateBill}">
                        <button class="btn btn-primary" type="submit" value="saveAndPrintReceipt"
                                formaction="${pageContext.request.contextPath}/billing/CA/BC/SaveBillingPrintReceipt">
                            Save and Print Receipt
                        </button>
                    </c:if>
                    <input class="btn btn-warning" type="button" name="Submit3" value="Go Back"
                           data-on-click="billing.bc.created.goBack"
                           data-back-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing?loadFromSession=yes&amp;billKey=${carlos:forUriComponent(billKey)}"/>
                    <input class="btn btn-success" type="submit" value="Another Bill"
                           formaction="${pageContext.request.contextPath}/billing/CA/BC/SaveBillingAddAnother"/>
                    <input class="btn btn-primary" type="submit" value="Save Bill"/>
                    <input class="btn btn-danger" type="button" name="Submit2" value="Cancel"
                           data-on-click="close-window"/>
                </div>
            </div>
        </div>
    </form>
</div>
</body>
</html>
