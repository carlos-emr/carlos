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
<%@page import="io.github.carlos_emr.carlos.commn.ISO36612" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.PharmacyInfo" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver" %><%@ page import="io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>



<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>

<%@page import="java.util.List" %>

<%@page import="java.util.ArrayList, java.util.*, io.github.carlos_emr.carlos.commn.model.Drug, io.github.carlos_emr.carlos.commn.dao.*" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxMedicationReview" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.MedicationTimeline" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.UniqueMedicationList" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxPatientData" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxPharmacyData" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.DrugDao" %>
<%
    // Resolve the authorized Rx chart once for the header, pharmacy and prescriptions.
    RxSessionBean bean = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "r");
    if (bean == null || !bean.isValid()) {
        response.sendRedirect("error.html");
        return;
    }
%>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<%@ taglib uri="carlos" prefix="carlos" %>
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
%>

<%
    RxPatientData.Patient patient = RxSessionBeanResolver.resolvePatient(request, bean.getDemographicNo());
    if (patient == null) {
        response.sendRedirect("error.html");
        return;
    }
    pageContext.setAttribute("profilePatient", patient);
    String profileDemographicNo = String.valueOf(patient.getDemographicNo());
    String surname = patient.getSurname();
    String firstName = patient.getFirstName();
    String address = patient.getAddress();
    String city = patient.getCity();
    String province = ISO36612.forAddress(patient.getProvince());
    String postal = patient.getPostal();

    String userfirstname = (String) session.getAttribute("userfirstname");
    String userlastname = (String) session.getAttribute("userlastname");

    String ids = request.getParameter("ids");
    List<Integer> idFilter = null;
    if (ids != null) {
        idFilter = new ArrayList<Integer>();
        String[] tmp = ids.split(",");
        for (String t : tmp) {
            idFilter.add(Integer.parseInt(t));
        }
    }

    // Apply the legacy Current or All query to every chart in the profile before filtering by ID.
    boolean showall = "all".equals(request.getParameter("show"));
    DrugDao drugDao = SpringUtils.getBean(DrugDao.class);
    java.util.function.IntFunction<List<Drug>> lookup = chart -> showall
            ? drugDao.getPrescriptions(Integer.toString(chart), true)
            : drugDao.findByDemographicIdOrderByPosition(chart, false);
    List<Drug> prescriptDrugs = RxMedicationReview.complete(
            LoggedInInfo.getLoggedInInfoFromSession(request), bean.getDemographicNo(),
            lookup.apply(bean.getDemographicNo()), lookup);
    boolean omittedSelection = false;
    List<Drug> validOrders = new ArrayList<>();
    for (Drug order : prescriptDrugs) {
        if (MedicationTimeline.isVoidedOrSuperseded(order)) {
            if (idFilter != null && idFilter.contains(order.getId())) omittedSelection = true;
        } else {
            validOrders.add(order);
        }
    }
    prescriptDrugs = showall ? validOrders : UniqueMedicationList.legacyProfile(validOrders);
%>

<% RxPharmacyData pharmacyData = new RxPharmacyData();

    List<PharmacyInfo> pharmacyList = pharmacyData.getPharmacyFromDemographic(Integer.toString(bean.getDemographicNo()));
    String prefPharmacy = "";
    if (pharmacyList != null && !pharmacyList.isEmpty()) {
        prefPharmacy = pharmacyList.get(0).getName();
    }
%>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath()%>/js/global.js"></script>
        <title>Print Drug Profile</title>
        <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/rx/styles.css">

        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">

        <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>

    </head>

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
                        <td align="right"></td>
                    </tr>
                    <tr>
                        <td>
                            <div class="DivContentSectionHead"><fmt:message key="SearchDrug.section1Title"/></div>
                        </td>
                    </tr>
                    <tr>
                        <td><!-- <b><fmt:message key="SearchDrug.nameText"/></b>-->
                            <carlos:encode value='<%= surname %>'/>, <carlos:encode value='<%= firstName %>'/><br/>
                            <carlos:encode value='<%= address %>'/><br/>
                            <carlos:encode value='<%= city %>'/>, <carlos:encode value='<%= province %>'/> <carlos:encode value='<%= postal %>'/><br/><br/>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <b><fmt:message key="SearchDrug.ageText"/></b>
                            <c:if test="${not empty pageScope.profilePatient.DOB}">
                                ${carlos:forHtmlContent(pageScope.profilePatient.age)}
                            </c:if>
                            <b>Gender:</b> ${carlos:forHtmlContent(pageScope.profilePatient.sex)}
                            <b>HC:</b> ${carlos:forHtmlContent(pageScope.profilePatient.hin)}<br/>
                            <b>User:</b> ${carlos:forHtmlContent(userlastname)}, ${carlos:forHtmlContent(userfirstname)}<br/>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <table cellspacing="0" width="100%" cellpadding="0">
                                <tr>
                                    <td>
                                        <div class="DivContentSectionHead"><fmt:message key="SearchDrug.section2Title"/></div>
                                    </td>
                                    <td align="right" class="noPrint">
                                        <div class="DivContentSectionHead">
                                            <% if (showall) { %>
                                            <a href="<%= request.getContextPath() %>/rx/ViewPrintDrugProfile2?demographicNo=<carlos:encode value='<%= profileDemographicNo %>' context="uriComponent"/>">Show Current</a>
                                            <% } else { %>
                                            <a href="<%= request.getContextPath() %>/rx/ViewPrintDrugProfile2?show=all&demographicNo=<carlos:encode value='<%= profileDemographicNo %>' context="uriComponent"/>">Show All</a>
                                            <% } %>
                                            | <a href="javascript:void(0);window.print();">Print</a>
                                        </div>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <table>
                                <tr>
                                    <td width="100%"><!--<div class="Step1Text" style="width:100%">-->
                                        <table width="100%" cellpadding="3">
                                            <tr>
                                                <th align=left width=20%><b><fmt:message key="SearchDrug.msgRxDate"/></b></th>
                                                <th align=left width=100%><b><fmt:message key="SearchDrug.msgPrescription"/></b></th>
                                            </tr>

                                            <%

                                                if (omittedSelection) {
                                            %>
                                            <tr><td colspan="2" role="alert"><fmt:message key="carlosrx.print.omittedSelection"/></td></tr>
                                            <%
                                                }
                                                for (Drug drug : prescriptDrugs) {

                                                    if (idFilter != null && !idFilter.contains(drug.getId())) {
                                                        continue;
                                                    }
                                                    String styleColor = "";
                                            %>
                                            <tr>
                                                <td width=20% valign="top">
                                                    <a <%= styleColor%>
                                                            href="<%= request.getContextPath() %>/rx/ViewStaticScript2?demographicNo=<carlos:encode value='<%= String.valueOf(drug.getDemographicId()) %>' context="uriComponent"/>&regionalIdentifier=<carlos:encode value='<%= drug.getRegionalIdentifier() %>' context="uriComponent"/>&cn=<carlos:encode value='<%= drug.getCustomName() %>' context="uriComponent"/>&bn=<carlos:encode value='<%= drug.getBrandName() %>' context="uriComponent"/>"><%=drug.getRxDate()%>
                                                    </a>
                                                </td>
                                                <td width=100%>
                                                    <a <%= styleColor%>
                                                            href="<%= request.getContextPath() %>/rx/ViewStaticScript2?demographicNo=<carlos:encode value='<%= String.valueOf(drug.getDemographicId()) %>' context="uriComponent"/>&regionalIdentifier=<carlos:encode value='<%= drug.getRegionalIdentifier() %>' context="uriComponent"/>&cn=<carlos:encode value='<%= drug.getCustomName() %>' context="uriComponent"/>&bn=<carlos:encode value='<%= drug.getBrandName() %>' context="uriComponent"/>"><carlos:encode value='<%= drug.getFullOutLine().replaceAll(";", " ") %>' context="html"/>
                                                    </a>
                                                </td>
                                            </tr>
                                            <%
                                                }
                                            %>
                                        </table>

                                        </div>

                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>

                    <tr>
                        <td align="right" class="noPrint">
                            <div class="DivContentSectionHead">

                                <% if (showall) { %>
                                <a href="<%= request.getContextPath() %>/rx/ViewPrintDrugProfile2?demographicNo=<carlos:encode value='<%= profileDemographicNo %>' context="uriComponent"/>">Show Current</a>
                                <% } else { %>
                                <a href="<%= request.getContextPath() %>/rx/ViewPrintDrugProfile2?show=all&demographicNo=<carlos:encode value='<%= profileDemographicNo %>' context="uriComponent"/>">Show All</a>
                                <% } %>
                                | <a href="javascript:void(0);window.print();">Print</a>
                            </div>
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
