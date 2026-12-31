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

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_report,_admin.reporting,_admin" rights="r"
                   reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_report&type=_admin.reporting&type=_admin");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@ page import="java.math.*, java.util.*, io.github.carlos_emr.carlos.util.*" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ page import="io.github.carlos_emr.carlos.utility.TableSortValues" %>
<%@ taglib uri="carlos" prefix="carlos" %>

<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingHistoryDao" %>
<%@page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.ReportProviderDao" %>

<%@page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.projection.ReporterRow" %>


<%
    ReportProviderDao reportProviderDao = SpringUtils.getBean(ReportProviderDao.class);
%>

<%
    java.text.NumberFormat nf = java.text.NumberFormat.getCurrencyInstance(java.util.Locale.CANADA);
    String user_no;
    user_no = (String) session.getAttribute("user");
    int nItems = 0;
    String strLimit1 = "0";
    String strLimit2 = "5";
    if (request.getParameter("limit1") != null) strLimit1 = request.getParameter("limit1");
    if (request.getParameter("limit2") != null) strLimit2 = request.getParameter("limit2");
    String providerview = request.getParameter("providerview") == null ? "ALL" : request.getParameter("providerview");
    BigDecimal total = new BigDecimal(0).setScale(2, BigDecimal.ROUND_HALF_UP);
    BigDecimal paidTotal = new BigDecimal(0).setScale(2, BigDecimal.ROUND_HALF_UP);
    BigDecimal owedTotal = new BigDecimal(0).setScale(2, BigDecimal.ROUND_HALF_UP);
    boolean incompleteTotals = false;
    MSPReconcile msp = new MSPReconcile();

    GregorianCalendar now = new GregorianCalendar();
    int curYear = now.get(Calendar.YEAR);
    int curMonth = (now.get(Calendar.MONTH) + 1);
    int curDay = now.get(Calendar.DAY_OF_MONTH);

    int flag = 0, rowCount = 0;
    //String reportAction=request.getParameter("reportAction")==null?"":request.getParameter("reportAction");
    String xml_vdate = request.getParameter("xml_vdate") == null ? "" : request.getParameter("xml_vdate");
    String xml_appointment_date = request.getParameter("xml_appointment_date") == null ? "" : request.getParameter("xml_appointment_date");
    String xml_demoNo = request.getParameter("demographicNo") == null ? "" : request.getParameter("demographicNo");

    boolean defaultShow = request.getParameter("submitted") == null ? true : false;

    boolean showMSP = request.getParameter("showMSP") == null ? defaultShow : !defaultShow;  //request.getParameter("showMSP");
    boolean showWCB = request.getParameter("showWCB") == null ? defaultShow : !defaultShow;  //request.getParameter("showWCB");
    boolean showPRIV = request.getParameter("showPRIV") == null ? defaultShow : !defaultShow;  //request.getParameter("showPRIV");
    boolean showICBC = request.getParameter("showICBC") == null ? defaultShow : !defaultShow;  //request.getParameter("showPRIV");

    String readonly = request.getParameter("filterPatient");
    String demographicNo = request.getParameter("demographicNo") != null ? request.getParameter("demographicNo") : "";
    io.github.carlos_emr.carlos.billing.CA.BillingPatientContext.Names patientNames = null;
    if ("true".equals(readonly) && !demographicNo.isBlank()) {
        try {
            patientNames = io.github.carlos_emr.carlos.billing.CA.BillingPatientContext.names(request, demographicNo);
        } catch (IllegalArgumentException unavailablePatient) {
            // Keep an empty filter label; never substitute a caller-supplied patient name.
        }
    }

    boolean adminAccess = false;
%>


<security:oscarSec roleName="<%=roleName$%>" objectName="_admin,_admin.billing" rights="r" reverse="<%=false%>">
    <% adminAccess = true; %>
</security:oscarSec>


<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcile" %>
<%@ page import="io.github.carlos_emr.carlos.util.DateUtils" %>
<!DOCTYPE HTML>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">
    <title><fmt:message key="admin.admin.editInvoices"/></title>
    <script src="${pageContext.request.contextPath}/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"
            type="text/javascript"></script>

    <script type="text/javascript" src="<%=request.getContextPath() %>/library/flatpickr/flatpickr.min.js"></script>
    <link href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet"
          type="text/css"/>
    <link href="<%=request.getContextPath() %>/library/flatpickr/flatpickr.min.css" rel="stylesheet" type="text/css">
    <link rel="stylesheet" href="<%=request.getContextPath() %>/css/fontawesome-all.min.css">

    <script>
        function checkChecked() {
            if (document.querySelectorAll('input[name^="billCheck"]:enabled:checked').length > 0) {
                document.getElementById('resubmitButton').disabled = false;
                document.getElementById('settleButton').disabled = false;
            } else {
                document.getElementById('resubmitButton').disabled = true;
                document.getElementById('settleButton').disabled = true;
            }
        }

        document.addEventListener('DOMContentLoaded', function () {
            document.addEventListener("click", function (e) {
                if (e.target && e.target.matches("input[name^='billCheck']")) {
                    checkChecked();
                }
            });
            document.addEventListener("change", function (e) {
                if (e.target && e.target.id === "checkAll") {
                    checkChecked();
                }
            });
            checkChecked();
        })

        function popupPage(vheight, vwidth, varpage) { //open a new popup window
            var page = "" + varpage;
            windowprops = "height=" + vheight + ",width=" + vwidth + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes";
            var popup = window.open(page, "attachment", windowprops);
            if (popup != null) {
                if (popup.opener == null) {
                    popup.opener = self;
                }
                popup.focus();
            }
        }

        function popupPage2(vheight, vwidth, varpage, pagename) { //open a new popup window
            var page = "" + varpage;
            windowprops = "height=" + vheight + ",width=" + vwidth + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes";
            var popup = window.open(page, pagename, windowprops);
            if (popup != null) {
                if (popup.opener == null) {
                    popup.opener = self;
                }
                popup.focus();
            }
        }

        function selectprovider(s) {
            if (self.location.href.lastIndexOf("&providerview=") > 0) a = self.location.href.substring(0, self.location.href.lastIndexOf("&providerview="));
            else a = self.location.href;
            self.location.href = a + "&providerview=" + s.options[s.selectedIndex].value;
        }

        function openBrWindow(theURL, winName, features) { //v2.0
            window.open(theURL, winName, features);
        }

        function setfocus() {
            this.focus();
        }

        function refresh() {
            history.go(0);

        }

        function fillEndDate(d) {
            document.serviceform.xml_appointment_date.value = d;

        }

        function setDemographic(demoNo) {
            document.serviceform.demographicNo.value = demoNo;
        }

        function billTypeOnly(showEle) {
            document.serviceform.showMSP.checked = false;
            document.serviceform.showWCB.checked = false;
            document.serviceform.showPRIV.checked = false;
            document.serviceform.showICBC.checked = false;
            document.serviceform.elements[showEle].checked = true;
        }

        document.addEventListener('click', function (e) {
            if (e.target && e.target.id === 'checkAll') {
                var isChecked = e.target.checked;
                document.querySelectorAll("input[name^='billCheck']:enabled").forEach(function (el) {
                    el.checked = isChecked;
                });
            }
        })

        function setOperation(value) {
            let submitOperation = document.getElementById("submitOperation");
            submitOperation.value = value;
        }
    </script>

    <style>

        @media print {

            .d-print-none {
                display: none !important;
            }


            /*this is so the link locatons don't display*/
            a:link:after, a:visited:after {
                content: "";
            }
        }
    </style>

    <%@ include file="/WEB-INF/jsp/common/carlosTableAssets.jspf" %>
</head>

<body>
<div class="container">
    <h3><fmt:message key="admin.admin.editInvoices"/></h3>

    <%-- One refused line rolls back the entire selection. --%>
    <c:if test="${not empty billsNotSaved}">
        <div class="alert alert-warning" role="alert">
            <fmt:message key="billing.billingCorrection.alert.batchNotSaved"/>
            <c:forEach items="${billsNotSaved}" var="bill">
                <fmt:message key="billing.billingCorrection.alert.notSaved" var="notSaved"><fmt:param value="${bill.key}"/></fmt:message>
                <fmt:message key="${bill.value}" var="reason"/>
                <div><carlos:encode value="${notSaved} ${reason}"/></div>
            </c:forEach>
        </div>
    </c:if>

    <div class="row card card-body bg-body-tertiary d-print-none">

        <div style="text-align: right;"><a href="javascript: function myFunction() {return false; }"
                                           onClick="popupPage(700,720,'<%= request.getContextPath() %>/oscarReport/ViewManageProvider?action=billingreport')">
            Manage Provider List</a></div>

        <div style="text-align: right;"><%=DateUtils.sumDate("yyyy-M-d", "0")%>
        </div>


        <%
            if ("true".equals(readonly)) {
        %>
        <div class="row">
            <div class="col-lg-12">
                <i>Results for Demographic</i>
                :
                <carlos:encode value='<%= patientNames == null ? "" : patientNames.last() %>' context="html"/>      ,
                <carlos:encode value='<%= patientNames == null ? "" : patientNames.first() %>' context="html"/>      (
                <carlos:encode value='<%= StringUtils.noNull(request.getParameter("demographicNo")) %>' context="html"/>      )
            </div>
        </div>
        <%}%>


        <form name="serviceform" method="get" action="<%= request.getContextPath() %>/billing/CA/BC/reprocessBill" class="d-flex flex-wrap align-items-center gap-2">
            <input type="hidden" name="filterPatient" value="<carlos:encode value='<%= readonly %>' context="htmlAttribute"/>"/>
            <div class="row">
                <div class="col-lg-12">
                    <div class="mb-3">
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="checkbox" id="showMSP" name="showMSP"
                                   value="show"  <%=showMSP ? "checked" : ""%>/>
                            <label class="form-check-label"><a onclick="billTypeOnly('showMSP')">MSP</a></label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="checkbox" name="showWCB" value="show"  <%=showWCB ? "checked" : ""%>/>
                            <label class="form-check-label"><a onclick="billTypeOnly('showWCB')">WCB</a></label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="checkbox" name="showPRIV" value="show" <%=showPRIV ? "checked" : ""%>/>
                            <label class="form-check-label"><a onClick="billTypeOnly('showPRIV')">Private</a></label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="checkbox" name="showICBC" value="show" <%=showICBC ? "checked" : ""%>/>
                            <label class="form-check-label"><a onClick="billTypeOnly('showICBC')">ICBC</a></label>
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
                            <% String proFirst = "";
                                String proLast = "";
                                String proOHIP = "";
                                String specialty_code;
                                String billinggroup_no;
                                int Count = 0;
                                for (ReporterRow result : reportProviderDao.search_reportprovider("billingreport")) {
                                    proFirst = result.firstName();
                                    proLast = result.lastName();
                                    proOHIP = result.providerNo();
                            %>
                            <option value="<carlos:encode value='<%= proOHIP %>' context='htmlAttribute'/>" <%=providerview.equals(proOHIP) ? "selected" : ""%>><carlos:encode value="<%= proLast %>" context="html"/>
                                , <carlos:encode value="<%= proFirst %>" context="html"/>
                            </option>
                            <% } %>
                        </select>
                    </div>
                </div>
                <input type="hidden" name="verCode" value="V03"/>
                <div class="col-sm-3">
                    <div class="mb-3">
                        <label for="xml_vdate">Service Start Date:</label>
                        <div class="input-group">
                            <input type="text" name="xml_vdate" class="form-control" id="xml_vdate"
                                   value="<carlos:encode value='<%= xml_vdate %>' context="htmlAttribute"/>" placeholder="yyyy-mm-dd"
                                   pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$" autocomplete="off"/>
                            <span class="input-group-text"><i class="fa-solid fa-calendar"></i></span>
                        </div>
                    </div><!--span2-->
                </div>
                <div class="col-sm-3">
                    <div class="mb-3">
    <label style="white-space: nowrap;" for="xml_appointment_date">Service End Date:
        <a href="javascript: function myFunction() {return false; }" onClick="fillEndDate('<%=DateUtils.sumDate("yyyy-MM-dd","-30")%>')" >30</a>
        <a href="javascript: function myFunction() {return false; }" onClick="fillEndDate('<%=DateUtils.sumDate("yyyy-MM-dd","-60")%>')" >60</a>
        <a href="javascript: function myFunction() {return false; }" onClick="fillEndDate('<%=DateUtils.sumDate("yyyy-MM-dd","-90")%>')" >90</a>
    </label>
                        <div class="input-group">
                            <input type="text" class="form-control" name="xml_appointment_date" placeholder="yyyy-mm-dd"
                                   id="xml_appointment_date" value="<carlos:encode value='<%= xml_appointment_date %>' context="htmlAttribute"/>"
                                   pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$" autocomplete="off"/>
                            <span class="input-group-text"><i class="fa-solid fa-calendar"></i></span>
                        </div>
                    </div><!--span3-->
                </div>
                <div class="col-sm-3">
                    <div class="mb-3">
                        <label for="demographicNo">Demographic:</label>
                        <%
                            String readonlyStr = "true".equals(readonly) ? "readonly" : "";
                        %>
                        <input type="text" class="form-control" id="demographicNo" name="demographicNo" size="6"
                               value="<carlos:encode value='<%= xml_demoNo %>' context="htmlAttribute"/>" <%=readonlyStr%> />
                    </div>
                </div>

            </div>
            <div class="row">
                <div class="col-lg-12">
                    <div class="mb-3">

                        <% String billTypes = request.getParameter("billTypes");
                            if ("true".equals(readonly)) {
                                // The Master Record's Invoice List opens on all of the patient's bills, and a blank
                                // status keeps All; a status picked from the radios then filters them, as on the
                                // clinic-wide page.
                                if (billTypes == null || billTypes.isBlank()) {
                                    billTypes = "%";
                                }
                            } else if (billTypes == null) {
                                billTypes = MSPReconcile.REJECTED;
                            }

                        %>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="radio" name="billTypes"
                                   value="<%=MSPReconcile.REJECTED%>"     <%=billTypes.equals(MSPReconcile.REJECTED) ? "checked" : ""%>/>
                            <label class="form-check-label">Rejected</label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="radio" name="billTypes"
                                   value="<%=MSPReconcile.NOTSUBMITTED%>" <%=billTypes.equals(MSPReconcile.NOTSUBMITTED) ? "checked" : ""%>/>
                            <label class="form-check-label">Not Submitted</label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="radio" name="billTypes"
                                   value="<%=MSPReconcile.SUBMITTED%>"    <%=billTypes.equals(MSPReconcile.SUBMITTED) ? "checked" : ""%>/>
                            <label class="form-check-label">Submitted</label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="radio" name="billTypes"
                                   value="<%=MSPReconcile.SETTLED%>"      <%=billTypes.equals(MSPReconcile.SETTLED) ? "checked" : ""%>/>
                            <label class="form-check-label">Settled</label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="radio" name="billTypes"
                                   value="<%=MSPReconcile.DELETED%>"      <%=billTypes.equals(MSPReconcile.DELETED) ? "checked" : ""%>/>
                            <label class="form-check-label">Deleted</label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="radio" name="billTypes"
                                   value="<%=MSPReconcile.HELD%>"         <%=billTypes.equals(MSPReconcile.HELD) ? "checked" : ""%>/>
                            <label class="form-check-label">Held</label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="radio" name="billTypes" value="<%=MSPReconcile.DATACENTERCHANGED%>"
                                   title="Data Center Changed" <%=billTypes.equals(MSPReconcile.DATACENTERCHANGED) ? "checked" : ""%>/>
                            <label class="form-check-label">DCC</label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="radio" name="billTypes" value="<%=MSPReconcile.PAIDWITHEXP%>"
                                   title="Paid with Explanation"     <%=billTypes.equals(MSPReconcile.PAIDWITHEXP) ? "checked" : ""%>/>
                            <label class="form-check-label">PwE</label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="radio" name="billTypes"
                                   value="<%=MSPReconcile.BADDEBT%>"      <%=billTypes.equals(MSPReconcile.BADDEBT) ? "checked" : ""%>/>
                            <label class="form-check-label">Bad Debt</label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="radio" name="billTypes"
                                   value="<%=MSPReconcile.REFUSED%>"      <%=billTypes.equals(MSPReconcile.REFUSED) ? "checked" : ""%>/>
                            <label class="form-check-label">Refused</label>
                        </div>
                        <div class="form-check form-check-inline">
                            <!--<input type="radio" name="billTypes" value="<%=MSPReconcile.WCB%>"          <%=billTypes.equals(MSPReconcile.WCB)?"checked":""%>/> WCB-->
                            <input class="form-check-input" type="radio" name="billTypes" value="<%=MSPReconcile.CAPITATED%>"
                                   title="Capitated"   <%=billTypes.equals(MSPReconcile.CAPITATED) ? "checked" : ""%>/>
                            <label class="form-check-label">Cap</label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="radio" name="billTypes" value="<%=MSPReconcile.DONOTBILL%>"
                                   title="Do Not Bill"    <%=billTypes.equals(MSPReconcile.DONOTBILL) ? "checked" : ""%>/>
                            <label class="form-check-label">DNBill</label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="radio" name="billTypes"
                                   value="<%=MSPReconcile.BILLPATIENT%>"  <%=billTypes.equals(MSPReconcile.BILLPATIENT) ? "checked" : ""%>/>
                            <label class="form-check-label">Bill Patient</label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="radio" name="billTypes" value="<%=MSPReconcile.PAIDPRIVATE%>"
                                   title="Paid Private"  <%=billTypes.equals(MSPReconcile.PAIDPRIVATE) ? "checked" : ""%>/>
                            <label class="form-check-label">Private</label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="radio" name="billTypes" value="<%=MSPReconcile.COLLECTION%>"
                                   title="Transfered to Collection"<%=billTypes.equals(MSPReconcile.COLLECTION) ? "checked" : ""%>/>
                            <label class="form-check-label">Collection</label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="radio" name="billTypes"
                                   value="%"                              <%=billTypes.equals("%") ? "checked" : ""%>/>
                            <label class="form-check-label">All</label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="radio" name="billTypes"
                                   value="?"                              <%=billTypes.equals("?") ? "checked" : ""%>/>
                            <label class="form-check-label">Fixable Receivables</label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="radio" name="billTypes"
                                   value="$"                              <%=billTypes.equals("$") ? "checked" : ""%>/>
                            <label class="form-check-label">Paid Bills</label>
                        </div>
                    </div>
                </div>
            </div>
            <div class="mb-3 float-end">
                <input type="hidden" name="submitted" value="yes"/>
                <input class="btn btn-primary" type="submit" name="Submit" value="Create Report">
            </div>

        </form>

    </div><!-- row well-->


    <%-- Absolute: this page sets <base href> to the context root, so a relative action posted to /reprocessBill (404). --%>
    <form name="ReProcessBillingForm" method="post" action="${pageContext.request.contextPath}/billing/CA/BC/reprocessBill">

        <input type="hidden" id="hiddenFilterType" name="hiddenFilterType"
               value="<carlos:encode value='<%= request.getParameter("billTypes") != null ? request.getParameter("billTypes") : "" %>' context="htmlAttribute"/>"><%-- nosemgrep: java.jsp.jsp-scriptlet-xss.jsp-scriptlet-xss --%>

        <%
            String dateBegin = request.getParameter("xml_vdate");
            String dateEnd = request.getParameter("xml_appointment_date");
            String demoNo = request.getParameter("demographicNo");

            MSPReconcile.BillSearch bSearch = msp.getBills(billTypes, providerview, dateBegin, dateEnd, demoNo, !showWCB, !showMSP, !showPRIV, !showICBC);
            boolean listsUnsentClaims = false;
            for (Object bill : bSearch.list) {
                listsUnsentClaims |= MSPReconcile.ICBCUNSENT.equals(((MSPReconcile.Bill) bill).reason);
            }
            if (listsUnsentClaims) {
        %>
        <div class="alert alert-warning" role="alert"><fmt:message key="billing.billingCorrection.alert.icbcUnsent"/></div>
        <% } %>

        <table class="table table-striped table-sm carlos-sort-arrows" data-carlos-table id="resultsTable">
            <thead>
            <tr>
                <th scope="col"><div class="form-check form-check-inline">
                    <input class="form-check-input" type="checkbox" id="checkAll" name="checkAll"><label for="checkAll" class="form-check-label">Select All</label></div></th>
                <th scope="col" title="INVOICE #"><span data-table-sort>INVOICE #</span></th>
                <th scope="col" title="LINE #"><span data-table-sort>SEQ #</span></th>
                <th scope="col" title="APP. DATE"><span data-table-sort>APP. DATE</span></th>
                <th scope="col" title="TYPE"><span data-table-sort>TYPE</span></th>
                <%
                    if (!"true".equals(readonly)) {
                %>
                <th scope="col" title="PATIENT"><span data-table-sort>PATIENT</span></th>
                <%}%>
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
            <%
                Map<Integer, BillingHistoryDao.PaymentTotals> paymentTotals = msp.getPaymentHistoryTotals(bSearch);

                Properties p2 = bSearch.getCurrentErrorMessages();
                Properties p = msp.currentC12Records();
                boolean bodd = true;
                boolean incorrectVal = false;
                boolean paidinCorrectval = false;
                String currentBillingNo = "";
                for (int i = 0; i < bSearch.list.size(); i++) {

                    incorrectVal = false;
                    paidinCorrectval = false;
                    MSPReconcile.Bill b = (MSPReconcile.Bill) bSearch.list.get(i);
                    BillingHistoryDao.PaymentTotals historyTotals = paymentTotals.getOrDefault(
                            Integer.valueOf(b.billMasterNo), BillingHistoryDao.PaymentTotals.ZERO);

                    bodd = currentBillingNo.equals(b.billing_no) ? !bodd : bodd; //for the color of rows
                    nItems++; //to calculate if it is the end of records
                    String rejected = isRejected(b.billMasterNo, p, b.isWCB(), request.getContextPath());
                    String rejected2 = isRejected(b.billMasterNo, p2, b.isWCB(), request.getContextPath());
                    BigDecimal valueToAdd = new BigDecimal("0.00");
                    try {
                        valueToAdd = new BigDecimal(b.amount).setScale(2, BigDecimal.ROUND_HALF_UP);
                    } catch (NumberFormatException | NullPointerException badValueException) {
                        incorrectVal = true;
                    }
                    total = total.add(valueToAdd);
                    BigDecimal valueToPaidAdd = new BigDecimal("0.00");
                    try {
                        double pAmount = msp.getAmountPaid(b.billMasterNo, b.billingtype, historyTotals);
                        valueToPaidAdd = BigDecimal.valueOf(pAmount).setScale(2, BigDecimal.ROUND_HALF_UP);
                    } catch (NumberFormatException badValueException) {
                        paidinCorrectval = true;
                    }
                    paidTotal = paidTotal.add(valueToPaidAdd);
                    BigDecimal amtOwed = null;
                    try {
                        if (!incorrectVal) {
                            amtOwed = BigDecimal.valueOf(msp.getAmountOwing(b.billMasterNo, b.amount, b.billingtype, historyTotals))
                                    .setScale(2, BigDecimal.ROUND_HALF_UP);
                            owedTotal = owedTotal.add(amtOwed);
                        }
                    } catch (NumberFormatException badValueException) {
                        // An unreadable amount remains unknown; query failures still propagate.
                    }
                    boolean unknownBalance = incorrectVal || paidinCorrectval || amtOwed == null;
                    incompleteTotals |= unknownBalance;

            %>

            <tr>
                <td>
                    <div class="form-check">
                        <input class="form-check-input" type="checkbox" id="billCheck_<%=b.getBilling_no()%>" name="billCheck"
                               <%= unknownBalance ? "disabled title=\"Correct unknown amounts before selecting this bill\"" : "" %>
                               value="<%=b.getBilling_no() + "_" + b.getBillMasterNo()%>">
                    </div>
                </td>
                <td data-sort-type="number" data-sort-value="<%=SafeEncode.forHtmlAttribute(b.billing_no)%>">
                    <%if ("Pri".equals(b.billingtype)) {%>
                    <a href="javascript:popupPage(800,800, '<%=request.getContextPath()%>/billing/CA/BC/billingViewReceipt?billing_no=<%=b.billing_no%>')"><%=b.billing_no%>
                    </a>
                    <%
                    } else {
                    %>
                    <%=b.billing_no%>
                    <%}%></td>


                <td><a href="javascript: function myFunction() {return false; }"
                       onClick="popupPage2(500,1020,'<%= request.getContextPath() %>/billing/CA/BC/ViewGenTAS00ByOfficeNo?officeNo=<%=b.billMasterNo%>','RecValues');"><%=b.seqNum%>
                </a></td>
                <td data-sort-type="date" data-sort-value="<%=SafeEncode.forHtmlAttribute(TableSortValues.dateValue(b.apptDate))%>"><%=b.apptDate%>
                </td>
                <td><%=b.billingtype%>
                </td>
                <%
                    if (!"true".equals(readonly)) {
                %>
                <td><a href="javascript: setDemographic('<%=SafeEncode.forJavaScriptAttribute(b.demoNo)%>');"><%=SafeEncode.forHtml(b.demoName)%>
                </a></td>
                <%}%>
                <td><%=SafeEncode.forHtml(b.providerLastName)%>,<%=SafeEncode.forHtml(b.providerFirstName)%>
                </td>
                <% String statusDesc = msp.getStatusDesc(b.reason); %>
                <td title="<%=SafeEncode.forHtmlAttribute(statusDesc)%>"><%=statusDesc == null ? "&nbsp;" : SafeEncode.forHtml(statusDesc)%>
                </td>


                <td><%=b.code%>
                </td>
                <td data-sort-type="number" data-sort-value="<%=SafeEncode.forHtmlAttribute(b.quantity)%>"
                    <%=isBadVal(incorrectVal)%>><%=b.quantity%>
                </td>
                <td data-sort-type="number" data-sort-value="<%=SafeEncode.forHtmlAttribute(incorrectVal ? "" : valueToAdd.toPlainString())%>"
                    <%=isBadVal(incorrectVal)%>><%=incorrectVal ? "Unknown" : nf.format(valueToAdd)%>
                </td>
                <td data-sort-type="number" data-sort-value="<%=SafeEncode.forHtmlAttribute(paidinCorrectval ? "" : valueToPaidAdd.toPlainString())%>"
                    <%=isBadVal(paidinCorrectval)%>><%=paidinCorrectval ? "Unknown" : nf.format(valueToPaidAdd)%>
                </td>
                <td data-sort-type="number" data-sort-value="<%=SafeEncode.forHtmlAttribute(amtOwed == null ? "" : amtOwed.toPlainString())%>"
                    <%=isBadVal(amtOwed == null)%>><%=amtOwed == null ? "Unknown" : nf.format(amtOwed)%>
                </td>
                <td><%=s(b.dx1)%>
                </td>

                <td>
                    <% if (adminAccess) { %>
                    <a href="javascript: popupPage(700,1000,'<%= request.getContextPath() %>/billing/CA/BC/reprocessBill?billingmaster_no=<%=b.billMasterNo%>&invoiceNo=<%=b.billing_no%>')">Edit </a>
                    <% } %>


                    <%=rejected%><%=rejected2%>
                </td>
            </tr>

            <% //}
                rowCount = rowCount + 1;
                currentBillingNo = b.billing_no;
                bodd = !bodd;
            }
                if (rowCount == 0) {
            %>
            <tr>
                <td style="background-color:white;"> No bills</td>
            </tr>
            <% }%>
            </tbody>
            <tfoot>
            <tr>
                <td></td>
                <td></td>
                <td></td>
                <td></td>
                <td></td>
                <c:if test="${param.filterPatient ne 'true'}">
                    <td></td>
                </c:if>
                <td>Count:</td>
                <td><%=bSearch.list.size()%>
                </td>
                <td></td>
                <td><%= incompleteTotals ? "Total (known amounts only):" : "Total:" %></td>
                <td><%=nf.format(total.doubleValue())%>
                </td>
                <td><%=nf.format(paidTotal.doubleValue())%>
                </td>
                <td><%=nf.format(owedTotal.doubleValue())%>
                </td>
                <td></td>
                <td></td>

            </tr>
            </tfoot>
        </table>


        <input type="hidden" id="submitOperation" name="submitOperation" value="">
        <div class="row">
            <button id="resubmitButton" type="submit" class="btn btn-primary"
                    onclick="setOperation('Reprocess and Resubmit Bill')">Reprocess And Resubmit
            </button>
            <button id="settleButton" type="submit" class="btn btn-primary" onclick="setOperation('Settle Bill')">
                Settle
            </button>
            <input class="btn d-print-none" type='button' name='print' value='Print' onClick='window.print()'>
        </div>
    </form>

    <script type="text/javascript">

        flatpickr("#xml_vdate", {dateFormat: "Y-m-d", allowInput: true});
        flatpickr("#xml_appointment_date", {dateFormat: "Y-m-d", allowInput: true});
    </script>
</div><!--container-->
</body>
</html>
<%!
    String isRejected(String billingNo, Properties p, boolean wcb, String contextPath) {
        String s = "";
        if (p.containsKey(billingNo)) {
            s = "<a href=\"javascript: popupPage(700,1000,'" + contextPath + "/billing/CA/BC/reprocessBill?billingmaster_no=" + billingNo + "')\" > " + p.getProperty(billingNo) + "</a>";
        }
        return s;
    }

    String s(String str) {
        if (str == null || str.length() == 0) {
            str = "";
        }
        return str;
    }

    String isBadVal(boolean valBad) {
        String retval = "";
        if (valBad) {
            retval = "style=\"background-color: red\" title=\"Unprocessable Value: value will not be included in total\"";
        }
        return retval;
    }
%>
