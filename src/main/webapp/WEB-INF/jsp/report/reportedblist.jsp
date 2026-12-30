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

<%@ taglib uri="carlos" prefix="carlos" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_report,_admin.reporting" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_report&type=_admin.reporting");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>
<%
    String curUser_no = (String) session.getAttribute("user");

    int parsedLimit1 = 0;
    int parsedLimit2 = 1500;
    try {
        if (request.getParameter("limit1") != null) {
            parsedLimit1 = Integer.parseInt(request.getParameter("limit1").trim());
        }
        if (request.getParameter("limit2") != null) {
            parsedLimit2 = Integer.parseInt(request.getParameter("limit2").trim());
        }
    } catch (NumberFormatException e) {
        response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid pagination parameters");
        return;
    }
    if (parsedLimit1 < 0 || parsedLimit1 > 1_000_000 || parsedLimit2 < 1 || parsedLimit2 > 1500) {
        response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Pagination parameters out of range");
        return;
    }
    String strLimit1 = String.valueOf(parsedLimit1);
    String strLimit2 = String.valueOf(parsedLimit2);

    String startDate = null, endDate = null;
    if (request.getParameter("startDate") != null) startDate = request.getParameter("startDate");
    if (request.getParameter("endDate") != null) endDate = request.getParameter("endDate");
%>
<%@ page import="java.util.*, io.github.carlos_emr.*"
         errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>

<jsp:useBean id="providerNameBean" class="io.github.carlos_emr.Dict" scope="page"/>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.ReportTemp" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Form" %>

<%@ page import="io.github.carlos_emr.carlos.commn.dao.FormDao" %>
<%@ page import="io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver" %>
<%@ page import="io.github.carlos_emr.carlos.util.ConversionUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%
    ResourceBundle bundle = io.github.carlos_emr.carlos.utility.LocaleUtils.getBundle(request.getLocale());
%>
<%
    ProviderDao providerDao = SpringUtils.getBean(ProviderDao.class);
    FormDao formDao = SpringUtils.getBean(FormDao.class);
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
%>

<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <title><%= bundle.getString("report.reportedblist.title") %></title>
    <link rel="stylesheet" href="<%= request.getContextPath() %>/css/receptionistapptstyle.css">
    <script language="JavaScript">
        <!--
        function setfocus() {
//  document.titlesearch.keyword.focus();
//  document.titlesearch.keyword.select();
        }

        //-->
    </SCRIPT>
    <!--base target="pt_srch_main"-->
</head>
<body onLoad="setfocus()" topmargin="0" leftmargin="0" rightmargin="0">

<table border="0" cellspacing="0" cellpadding="0" width="100%">
    <tr bgcolor="#486ebd">
        <th align=CENTER><font face="Helvetica" color="#FFFFFF"><%= bundle.getString("report.reportedblist.header.list") %></font></th>
        <th align="right" width="10%" NOWRAP><input type="button"
                                                    name="Button" value="<%= bundle.getString("global.btnPrint") %>" onClick="window.print()"> <input
                type="button" name="Button" value="<%= bundle.getString("global.btnCancel") %>" onClick="window.close()">
        </th>
    </tr>
</table>

<CENTER>
    <table width="100%" border="1" bgcolor="#ffffff" cellspacing="0"
           cellpadding="1">
        <tr bgcolor="silver">
            <TH>&nbsp;</TH>
            <TH align="center"><b>#</b></TH>
            <TH align="center" width="10%" nowrap><b><%= bundle.getString("report.reportedblist.header.edb") %></b></TH>
            <TH align="center" width="30%"><b><%= bundle.getString("report.reportedblist.header.patientName") %></b></TH>
            <!--TH align="center" width="20%"><b>Demog' No </b></TH-->
            <TH align="center" width="5%"><b><%= bundle.getString("report.reportedblist.header.age") %></b></TH>
            <TH align="center" width="5%"><b><%= bundle.getString("report.reportedblist.header.gravida") %></b></TH>
            <TH align="center" width="10%"><b><%= bundle.getString("report.reportedblist.header.term") %></b></TH>
            <TH align="center" width="30%"><b><%= bundle.getString("report.reportedblist.header.phone") %></b></TH>
            <TH align="center"><b><%= bundle.getString("report.reportedblist.header.provider") %></b></TH>
        </tr>
        <%
            GregorianCalendar now = new GregorianCalendar();
            int curYear = now.get(Calendar.YEAR);
            int curMonth = (now.get(Calendar.MONTH) + 1);
            int curDay = now.get(Calendar.DAY_OF_MONTH);
            int age = 0;
            for (Provider p : providerDao.getActiveProviders()) {
                providerNameBean.setDef(p.getProviderNo(), new String(p.getFormattedName()));
            }

            // Read-only in-memory computation: never wipes or writes the shared reporttemp table on GET (#6628).
            Date filterStartDate = ConversionUtils.fromDateString(startDate);
            List<ReportTemp> inMemoryRows = new ArrayList<>();
            List<Integer> candidateDemographics = new ArrayList<>();
            for (Form f : formDao.findAllGroupByDemographicNo()) {
                Form f1 = formDao.search_form_no(f.getDemographicNo(), "ar%");
                if (f1 != null) {
                    String edbStr = f1.getContent() != null
                            ? (SxmlMisc.getXmlContent(f1.getContent(), "xml_fedb") != null ? SxmlMisc.getXmlContent(f1.getContent(), "xml_fedb") : "0001-01-01")
                            : "0001-01-01";
                    Date edbDate = MyDateFormat.getSysDate(edbStr);
                    if (filterStartDate != null && (edbDate == null || edbDate.before(filterStartDate))) {
                        continue;
                    }
                    String demoName = f1.getContent() != null
                            ? (SxmlMisc.getXmlContent(f1.getContent(), "xml_name") != null ? SxmlMisc.getXmlContent(f1.getContent(), "xml_name") : "")
                            : "";
                    String address = "<age>" + (SxmlMisc.getXmlContent(f1.getContent(), "xml_age") != null ? SxmlMisc.getXmlContent(f1.getContent(), "xml_age") : "") + "</age>"
                            + "<gravida>" + (SxmlMisc.getXmlContent(f1.getContent(), "xml_gra") != null ? SxmlMisc.getXmlContent(f1.getContent(), "xml_gra") : "") + "</gravida>"
                            + "<term>" + (SxmlMisc.getXmlContent(f1.getContent(), "xml_term") != null ? SxmlMisc.getXmlContent(f1.getContent(), "xml_term") : "") + "</term>"
                            + "<phone>" + (SxmlMisc.getXmlContent(f1.getContent(), "xml_hp") != null ? SxmlMisc.getXmlContent(f1.getContent(), "xml_hp") : "") + "</phone>";

                    ReportTemp temp = new ReportTemp();
                    temp.setId(new io.github.carlos_emr.carlos.commn.model.ReportTempPK());
                    temp.getId().setDemographicNo(f1.getDemographicNo());
                    temp.getId().setEdb(edbDate);
                    temp.setDemoName(demoName);
                    temp.setProviderNo(f1.getProviderNo());
                    temp.setAddress(address);
                    inMemoryRows.add(temp);
                    candidateDemographics.add(f1.getDemographicNo());
                }
            }

            Set<Integer> allowedDemographics = ReportCohortAccessResolver.fromSpring()
                    .filterAllowedDemographics(loggedInInfo, candidateDemographics);
            List<ReportTemp> filteredRows = new ArrayList<>();
            for (ReportTemp row : inMemoryRows) {
                if (allowedDemographics.contains(row.getId().getDemographicNo())) {
                    filteredRows.add(row);
                }
            }
            filteredRows.sort(Comparator.comparing(
                    (ReportTemp r) -> r.getId().getEdb(),
                    Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparingInt(r -> r.getId().getDemographicNo()));
            int fromIndex = Math.min(parsedLimit1, filteredRows.size());
            int toIndex = Math.min(fromIndex + parsedLimit2, filteredRows.size());
            List<ReportTemp> pageRows = filteredRows.subList(fromIndex, toIndex);

            boolean bodd = false;
            int nItems = 0;

            for (ReportTemp rt : pageRows) {

                bodd = bodd ? false : true; //for the color of rows
                nItems++;
        %>
        <tr bgcolor="<%=bodd?"ivory":"white"%>">
            <td align="center"><%=nItems%>
            </td>
            <td align="center"
                nowrap><carlos:encode value="<%= ConversionUtils.toDateString(rt.getId().getEdb()).replace('-', '/') %>" context="html"/>
            </td>
            <td><carlos:encode value='<%= rt.getDemoName() %>' context="html"/>
            </td>
            <!--td align="center" ><%=rt.getId().getDemographicNo()%> </td-->
            <td><carlos:encode value='<%= SxmlMisc.getXmlContent(rt.getAddress(), "age") %>' context="html"/>
            </td>
            <td><carlos:encode value='<%= SxmlMisc.getXmlContent(rt.getAddress(), "gravida") %>' context="html"/>
            </td>
            <td><carlos:encode value='<%= SxmlMisc.getXmlContent(rt.getAddress(), "term") %>' context="html"/>
            </td>
            <td nowrap><carlos:encode value='<%= SxmlMisc.getXmlContent(rt.getAddress(), "phone") %>' context="html"/>
            </td>
            <td><carlos:encode value='<%= providerNameBean.getShortDef(rt.getProviderNo(), "", 11) %>' context="html"/>
            </td>
        </tr>
        <%
            }


        %>

    </table>
    <CENTER><br>
            <%
    int nLastPage=0,nNextPage=0;
    int intLimit2=Integer.parseInt(strLimit2);
    nNextPage=intLimit2+Integer.parseInt(strLimit1);
    nLastPage=Integer.parseInt(strLimit1)-intLimit2;
    String encodedStartDate = SafeEncode.forUriComponent(startDate != null ? startDate : "");
    String encodedEndDate = SafeEncode.forUriComponent(endDate != null ? endDate : "");
    if(nLastPage>=0) {
%> <a
                href="<%= request.getContextPath() %>/report/ViewReportedblist?startDate=<%=encodedStartDate%>&endDate=<%=encodedEndDate%>&limit1=<%=nLastPage%>&limit2=<%=intLimit2%>"><%= bundle.getString("report.reportedblist.lastPage") %></a> | <%
  }
  if(nItems==intLimit2) {
%> <a
                href="<%= request.getContextPath() %>/report/ViewReportedblist?startDate=<%=encodedStartDate%>&endDate=<%=encodedEndDate%>&limit1=<%=nNextPage%>&limit2=<%=intLimit2%>">
            <%= bundle.getString("report.reportedblist.nextPage") %></a> <%}%>

</body>
</html>
