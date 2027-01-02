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
<%@ page import="io.github.carlos_emr.carlos.utility.ScreenInput" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>



<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver" %><%@ page import="io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxPatientData" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData" %>
<%@ page import="io.github.carlos_emr.carlos.util.DateUtils" %>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_rx" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_rx");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
    String scriptNo = request.getParameter("scriptNo");
    if (scriptNo == null || scriptNo.isBlank()) {
        ScreenInput.badRequest(response, out, "A prescription scriptNo is required.");
        return;
    }
%>

<%-- Rx state is per patient (#3875): expose this request's bean where the page's EL expects it. --%>
<%-- No bean for the request's patient (none named and none open, a patient whose Rx is not open,
     or a malformed/conflicting demographicNo): redirect and stop here, before any scriptlet below
     dereferences the bean (#3908). --%>
<% { RxSessionBean rxResolvedBean = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "r"); if (rxResolvedBean != null) { pageContext.setAttribute("RxSessionBean", rxResolvedBean); } else { response.sendRedirect("error.html"); return; } } %>
<c:if test="${empty RxSessionBean}">
    <c:redirect url="error.html"/>
</c:if>
<c:if test="${not empty pageScope.RxSessionBean}">
    <%
        // Directly access the RxSessionBean from the session
        RxSessionBean bean = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "r");
        if (bean != null && !bean.isValid()) {
            response.sendRedirect("error.html");
            return; // Ensure no further JSP processing
        }
    %>
</c:if>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title>Prescription Print History</title>
        <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/rx/styles.css">

        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">

        <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>

    </head>
    <%
        RxPatientData.Patient patient = RxSessionBeanResolver.resolvePatient(request);
        //load prescription
        RxPrescriptionData.Prescription[] prescribedDrugs = patient.getPrescribedDrugScripts();
        RxPrescriptionData.Prescription prescription = null;
        for (int x = 0; x < prescribedDrugs.length; x++) {
            if (prescribedDrugs[x].getScript_no() != null && prescribedDrugs[x].getScript_no().equals(scriptNo)) {
                prescription = prescribedDrugs[x];
            }
        }
        if (prescription == null) {
            ScreenInput.badRequest(response, out, "Select a prescription for this patient.");
            return;
        }
        ProviderDao providerDao = (ProviderDao) SpringUtils.getBean(ProviderDao.class);

    %>

    <body topmargin="0" leftmargin="0" vlink="#0000FF">
    <table border="0" cellpadding="0" cellspacing="0"
           style="border-collapse: collapse" bordercolor="#111111" width="100%"
           id="AutoNumber1" height="100%">
        <tr>
            <td width="100%" height="100%" valign="top"><!--Column Two Row Two-->
                <table cellpadding="0" cellspacing="2"
                       style="border-collapse: collapse" bordercolor="#111111" width="100%"
                       height="100%">
                    <!----Start new rows here-->
                    <tr>
                        <td align="right"><span><input type="button"
                                                       onclick="window.print();" value="Print" class="printCell"></span>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <div class="DivContentSectionHead">Prescription Print History</div>
                        </td>
                    </tr>

                    <tr>
                        <td>
                            <table>
                                <tr>
                                    <td width="100%"><!--<div class="Step1Text" style="width:100%">-->
                                        <table width="100%" cellpadding="3">
                                            <tr>
                                                <th align="left" width="50%" nowrap="nowrap"><b>Print Date</b></th>
                                                <th align="left" width="50%" nowrap="nowrap"><b>Provider</b></th>
                                            </tr>
                                            <%
                                                java.util.Date originalPrintDate = prescription.getPrintDate();
                                                String originalProviderNo = prescription.getProviderNo();
                                            %>
                                            <tr>
                                                <td width="50%" valign="top"
                                                    nowrap="nowrap"><%=DateUtils.formatDate(originalPrintDate, request.getLocale()) %>
                                                </td>
                                                <td width="50%" valign="top"
                                                    nowrap="nowrap"><carlos:encode value='<%= providerDao.getProvider(originalProviderNo).getFormattedName() %>' context="html"/>
                                                </td>
                                            </tr>

                                            <%
                                                String datesReprinted = prescription.getDatesReprinted();
                                                if (datesReprinted == null) datesReprinted = "";
                                                String datesReprintedArr[] = datesReprinted.split(",");
                                                for (int x = 0; x < datesReprintedArr.length; x++) {
                                                    String drp = null;
                                                    String pn = null;
                                                    String providerName = "";
                                                    if (datesReprintedArr[x].indexOf(";") != -1) {
                                                        String t[] = datesReprintedArr[x].split(";");
                                                        drp = t[0];
                                                        pn = t[1];
                                                        providerName = providerDao.getProvider(pn).getFormattedName();
                                                    } else {
                                                        drp = datesReprintedArr[x];
                                                    }
                                            %>
                                            <tr>
                                                <td style="width: 50%; vertical-align: top; white-space: nowrap;"><carlos:encode value='<%= drp %>' context="html"/>
                                                </td>
                                                <td style="width: 50%; vertical-align: top; white-space: nowrap;"><carlos:encode value='<%= providerName %>' context="html"/>
                                                </td>
                                            </tr>
                                            <%
                                                }
                                            %>
                                        </table>

                                        </div>
                                        <div style="margin-top: 10px; margin-left: 20px; width: 100%">
                                            <table width="100%" cellspacing=0 cellpadding=0>
                                                <tr>

                                                </tr>
                                            </table>
                                            <!--</div>-->
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>


                    <!----End new rows here-->
                    <tr height="100%">
                        <td></td>
                    </tr>
                </table>
            </td>
        </tr>


    </table>


    </body>
</html>
