<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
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
<security:oscarSec roleName="<%=roleName$%>" objectName="_lab" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_lab");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@page import="io.github.carlos_emr.carlos.commn.model.PatientLabRouting" %>
<%@page import="io.github.carlos_emr.carlos.util.ConversionUtils" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao" %>
<%@page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ page
        import="java.util.*, io.github.carlos_emr.carlos.mds.data.*, io.github.carlos_emr.carlos.lab.ca.on.CML.*, io.github.carlos_emr.carlos.lab.LabRequestReportLink, io.github.carlos_emr.carlos.log.*, io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%

    String segmentID = request.getParameter("segmentID");
    MDSSegmentData mDSSegmentData = new MDSSegmentData();

    CMLLabTest lab = new CMLLabTest();
    lab.populateLab(segmentID);

    Long reqIDL = LabRequestReportLink.getIdByReport("labPatientPhysicianInfo", Long.valueOf(segmentID));
    String reqID = reqIDL == null ? "" : reqIDL.toString();
    reqIDL = LabRequestReportLink.getRequestTableIdByReport("labPatientPhysicianInfo", Long.valueOf(segmentID));
    String reqTableID = reqIDL == null ? "" : reqIDL.toString();

%>
<%

    PatientLabRoutingDao dao = SpringUtils.getBean(PatientLabRoutingDao.class);
    PatientLabRouting routing = dao.findByLabNo(ConversionUtils.fromIntString(segmentID));

    String demographicID = "";
    if (routing != null) {
        demographicID = ConversionUtils.toIntString(routing.getDemographicNo());
    }

    if (lab.demographicNo != null && !lab.demographicNo.equals("null")) {
        LogAction.addLog((String) session.getAttribute("user"), LogConst.READ, LogConst.CON_HL7_LAB, segmentID, request.getRemoteAddr(), lab.demographicNo);
    } else {
        LogAction.addLog((String) session.getAttribute("user"), LogConst.READ, LogConst.CON_HL7_LAB, segmentID, request.getRemoteAddr());
    }
%>
<%
    /*
    String ackStatus = request.getParameter("status");
    if ( request.getParameter("searchProviderNo") == null || request.getParameter("searchProviderNo").equals("") ) {
        ackStatus = "U";
    } */
//mDSSegmentData.populateMDSSegmentData(segmentID);

//PatientData.Patient pd = new PatientData().getPatient(segmentID);
    String AbnFlag = "";
%>
<!DOCTYPE HTML PUBLIC "-//W3C//DTD HTML 4.01 Transitional//EN">
<%@page import="io.github.carlos_emr.carlos.utility.MiscUtils" %>
<%@ page import="io.github.carlos_emr.carlos.log.LogAction" %>
<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.log.LogConst" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ page import="io.github.carlos_emr.carlos.lab.ca.on.CML.CMLLabTest" %>
<%@ page import="io.github.carlos_emr.carlos.mds.data.ReportStatus" %>
<%@ page import="io.github.carlos_emr.carlos.mds.data.MDSSegmentData" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <base href="<%= request.getScheme() + "://" + request.getServerName() + ":" + request.getServerPort() + request.getContextPath() + "/" %>">
    <title><%= SafeEncode.forHtmlContent(lab.pLastName) %>, <%= SafeEncode.forHtmlContent(lab.pFirstName) %> <fmt:message key="oscarMDS.segmentDisplay.title"/></title>
    <script language="javascript" type="text/javascript"
            src="<%= request.getContextPath() %>/share/javascript/Oscar.js"></script>
    <link rel="stylesheet" type="text/css"
          href="<%= request.getContextPath() %>/share/css/OscarStandardLayout.css">
    <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>
</head>

<script language="JavaScript">
    function getComment() {
        var ret = true;
        var commentVal = prompt('<fmt:message key="oscarMDS.segmentDisplay.msgComment"/>', '');

        if (commentVal == null)
            ret = false;
        else
            document.acknowledgeForm.comment.value = commentVal;

        return ret;
    }

    function popupStart(vheight, vwidth, varpage, windowname) {
        var page = varpage;
        windowprops = "height=" + vheight + ",width=" + vwidth + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes";
        var popup = window.open(varpage, windowname, windowprops);
    }

    function linkreq(rptId, reqId) {
        var link = "<%= request.getContextPath() %>/lab/ViewLinkReq?table=labPatientPhysicianInfo&rptid=" + rptId + "&reqid=" + reqId + "<%=demographicID != null ? "&demographicNo=" + demographicID : ""%>";
        window.open(link, "linkwin", "width=500, height=200");
    }
</script>

<body>
<% if (!lab.versionChainReliable) { %>
<div class="alert alert-warning" role="alert"><fmt:message key="cml.versionChain.unavailable"/></div>
<% } %>
<!-- form forwarding of the lab -->
<form name="reassignForm" method="post" action="<%= request.getContextPath() %>/lab/CA/ON/Forward"><input
        type="hidden" name="flaggedLabs"
        value="<carlos:encode value='<%= segmentID %>' context="htmlAttribute"/>"/> <input
        type="hidden" name="selectedProviders" value=""/>
    <input type="hidden" name="favorites" value=""/>
    <input type="hidden" name="labType" value="CML"/>
    <%
        String safeSegmentId = null;
        try {
            safeSegmentId = Integer.toString(Integer.parseInt(StringUtils.noNull(segmentID)));
        } catch (NumberFormatException e) {
            safeSegmentId = null;
        }
    %>
    <% if (safeSegmentId != null) { %>
    <input type="hidden" name="labType<%= safeSegmentId %>CML"
           value="imNotNull"/> <%-- segmentID must remain digits-only here so the generated parameter name stays valid and matches server-side lookup --%>
    <% } %>
    <input type="hidden" name="providerNo"
           value="<carlos:encode value='<%= StringUtils.noNull(request.getParameter("providerNo")) %>' context="htmlAttribute"/>"/>
</form>
<form name="acknowledgeForm" method="post"
      action="<%=request.getContextPath()%>/oscarMDS/UpdateStatus">

    <table width="100%" height="100%" border="0" cellspacing="0"
           cellpadding="0">
        <tr>
            <td valign="top">
                <table width="100%" border="0" cellspacing="0" cellpadding="3">
                    <tr>
                        <td align="left" class="MainTableTopRowRightColumn" width="100%">
                            <input type="hidden" name="segmentID"
                                   value="<carlos:encode value='<%= segmentID %>' context="htmlAttribute"/>"/> <input
                                type="hidden" name="providerNo"
                                value="<carlos:encode value='<%= StringUtils.noNull(request.getParameter("providerNo")) %>' context="htmlAttribute"/>"/> <input
                                type="hidden" name="status" value="A"/> <input type="hidden"
                                                                               name="comment" value=""/> <input
                                type="hidden" name="labType"
                                value="CML"/> <% if (request.getParameter("providerNo") != null /*&& ! mDSSegmentData.getAcknowledgedStatus(request.getParameter("providerNo")) */) { %>
                            <input type="submit"
                                   value="<fmt:message key="oscarMDS.segmentDisplay.btnAcknowledge"/>"
                                   onclick="return getComment();"> <% } %> <input type="button"
                                                                                  class="smallButton"
                                                                                  value="<fmt:message key="oscarMDS.index.btnForward"/>"
                                                                                  onClick="popupStart(397, 700, '<%= request.getContextPath() %>/oscarMDS/ViewSelectProvider', 'providerselect')">
                            <input type="button" value=" <fmt:message key="global.btnClose"/> "
                                   onClick="window.close()"> <input type="button"
                                                                    value=" <fmt:message key="global.btnPrint"/> "
                                                                    onClick="window.print()"> <% if (lab.getDemographicNo() != null && !lab.getDemographicNo().equals("") && !lab.getDemographicNo().equalsIgnoreCase("null")) { %>
                            <input type="button" value="Msg"
                                   onclick="popup(700,960,'${pageContext.request.contextPath}/messenger/SendDemoMessage?demographic_no=<%=lab.getDemographicNo()%>','msg')"/>
                            <input type="button" value="Tickler"
                                   onclick="popup(450,600,'${pageContext.request.contextPath}/tickler/ForwardDemographicTickler?demographic_no=<%=lab.getDemographicNo()%>','tickler')"/>
                            <% } %> <% if (request.getParameter("searchProviderNo") != null) { // we were called from e-chart %>
                            <input type="button"
                                   <c:set var="__enc_1"><carlos:encode value='<%= segmentID %>' context="uriComponent"/></c:set>
                                   value=" <fmt:message key="oscarMDS.segmentDisplay.btnEChart"/> "
                                   onClick="popupStart(360, 680, '${pageContext.request.contextPath}/oscarMDS/SearchPatient?labType=CML&segmentID=<carlos:encode value='${__enc_1}' context="javaScriptAttribute"/>&name=<%=java.net.URLEncoder.encode(lab.pLastName+", "+lab.pFirstName )%>', 'searchPatientWindow')">
                            <% } %>
                            <input type="button" value="Req# <%=reqTableID%>" title="Link to Requisition"
                                   onclick="linkreq('<carlos:encode value='<%= segmentID %>' context="javaScriptAttribute"/>','<%=reqID%>');"/>
                            <span class="Field2"><i>Next Appointment: <oscar:nextAppt
                                    demographicNo="<%=lab.getDemographicNo()%>"/></i></span></td>
                    </tr>
                </table>


                <table width="100%" border="1" cellspacing="0" cellpadding="3"
                       bgcolor="#9999CC" bordercolordark="#bfcbe3">
                    <%
                        if (lab.multiLabId != null) {
                            String[] multiID = lab.multiLabId.split(",");
                            if (multiID.length > 1) {
                    %>
                    <tr>
                        <td class="Cell" colspan="2" align="middle">
                            <div class="Field2">Version:&#160;&#160; <%
                                for (int i = 0; i < multiID.length; i++) {
                                    if (multiID[i].equals(segmentID)) {
                            %>v<%= i + 1 %>&#160;<%
                            } else {
                                if (request.getParameter("searchProviderNo") != null) { // null if we were called from e-chart
                            %><a
                                    href="<%= request.getContextPath() %>/lab/CA/ON/ViewCMLDisplay?segmentID=<%=multiID[i]%>&multiID=<%=lab.multiLabId%>&providerNo=<carlos:encode value='<%= StringUtils.noNull(request.getParameter("providerNo")) %>' context="uriComponent"/>&searchProviderNo=<carlos:encode value='<%= StringUtils.noNull(request.getParameter("searchProviderNo")) %>' context="uriComponent"/>">v<%= i + 1 %>
                            </a>&#160;<%
                            } else {
                            %><a
                                    href="<%= request.getContextPath() %>/lab/CA/ON/ViewCMLDisplay?segmentID=<%=multiID[i]%>&multiID=<%=lab.multiLabId%>&providerNo=<carlos:encode value='<%= StringUtils.noNull(request.getParameter("providerNo")) %>' context="uriComponent"/>">v<%= i + 1 %>
                            </a>&#160;<%
                                        }
                                    }
                                }
                            %>
                            </div>
                        </td>
                    </tr>
                    <%
                            }
                        }
                    %>
                    <tr>
                        <td width="66%" align="middle" class="Cell">
                            <div class="Field2"><fmt:message key="oscarMDS.segmentDisplay.formDetailResults"/></div>
                        </td>
                        <td width="33%" align="middle" class="Cell">
                            <div class="Field2"><fmt:message key="oscarMDS.segmentDisplay.formResultsInfo"/></div>
                        </td>
                    </tr>
                    <tr>
                        <td bgcolor="white" valign="top">
                            <table valign="top" border="0" cellpadding="2" cellspacing="0"
                                   width="100%">
                                <tr valign="top">
                                    <td valign="top" width="33%" align="left">
                                        <table width="100%" border="0" cellpadding="2" cellspacing="0"
                                               valign="top">
                                            <tr>
                                                <td valign="top" align="left">
                                                    <table valign="top" border="0" cellpadding="3" cellspacing="0"
                                                           width="100%">
                                                        <tr>
                                                            <td colspan="2" nowrap>
                                                                <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formPatientName"/>: </strong>
                                                                </div>
                                                            </td>
                                                            <td colspan="2" nowrap>
                                                                <div class="FieldData" nowrap="nowrap">
                                                                    <% if (request.getParameter("searchProviderNo") == null) { // we were called from e-chart %>
                                                                    <a href="javascript:window.close()"><carlos:encode value='<%= lab.pLastName %>' context="html"/>
                                                                        , <carlos:encode value='<%= lab.pFirstName %>' context="html"/>
                                                                    </a>
                                                                    <% } else { // we were called from lab module %>
                                                                                             <c:set var="__enc_2"><carlos:encode value='<%= segmentID %>' context="uriComponent"/></c:set>
                                                   <a
                                                                            href="${pageContext.request.contextPath}/oscarMDS/SearchPatient?labType=CML&amp;segmentID=<carlos:encode value='${__enc_2}' context="htmlAttribute"/>&amp;name=<%=java.net.URLEncoder.encode(lab.pLastName+", "+lab.pFirstName )%>" onclick="popupStart(360, 680, this.href, 'searchPatientWindow'); return false;">
                                                                        <carlos:encode value='<%= lab.pLastName %>' context="html"/>, <carlos:encode value='<%= lab.pFirstName %>' context="html"/>
                                                                    </a> <% } %></div>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td colspan="2" nowrap>
                                                                <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formDateBirth"/>: </strong>
                                                                </div>
                                                            </td>
                                                            <td colspan="2" nowrap>
                                                                <div class="FieldData" nowrap="nowrap"><%= SafeEncode.forHtmlContent(lab.pDOB) %>
                                                                </div>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td colspan="2" nowrap>
                                                                <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formAge"/>: </strong><%= SafeEncode.forHtmlContent(lab.getAge()) %> <%
                                                                    try {
                                                                        lab.getAge();
                                                                    } catch (Exception e) {
                                                                        MiscUtils.getLogger().error("Error", e);
                                                                    }

                                                                %>
                                                                </div>
                                                            </td>
                                                            <td colspan="2" nowrap>
                                                                <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formSex"/>: </strong><%= SafeEncode.forHtmlContent(lab.pSex) %>
                                                                </div>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td colspan="2" nowrap>
                                                                <div class="FieldData"><strong>
                                                                    <% if (!lab.pHealthNum.startsWith("X")) {%>
                                                                    <fmt:message key="oscarMDS.segmentDisplay.formHealthNumber"/> <%} else {%>
                                                                    <fmt:message key="oscarMDS.segmentDisplay.formMDSIDNumber"/>
                                                                    <%}%></strong></div>
                                                            </td>
                                                            <td colspan="2" nowrap>
                                                                <div class="FieldData"
                                                                     nowrap="nowrap"><%= SafeEncode.forHtmlContent(lab.pHealthNum) %>
                                                                </div>
                                                            </td>
                                                        </tr>
                                                    </table>
                                                </td>
                                                <td width="33%" valign="top">
                                                    <table valign="top" border="0" cellpadding="3" cellspacing="0"
                                                           width="100%">
                                                        <tr>
                                                            <td nowrap>
                                                                <div align="left" class="FieldData">
                                                                    <strong><fmt:message key="oscarMDS.segmentDisplay.formHomePhone"/>: </strong>
                                                                </div>
                                                            </td>
                                                            <td nowrap>
                                                                <div align="left" class="FieldData"
                                                                     nowrap="nowrap"><%= SafeEncode.forHtmlContent(lab.pPhone) %>
                                                                </div>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td nowrap>
                                                                <div align="left" class="FieldData">
                                                                    <strong><fmt:message key="oscarMDS.segmentDisplay.formWorkPhone"/>: </strong>
                                                                </div>
                                                            </td>
                                                            <td nowrap>
                                                                <div align="left" class="FieldData" nowrap="nowrap">
                                                                    &nbsp;
                                                                </div>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td nowrap>
                                                                <div align="left" class="FieldData"
                                                                     nowrap="nowrap"></div>
                                                            </td>
                                                            <td nowrap>
                                                                <div align="left" class="FieldData"
                                                                     nowrap="nowrap"></div>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td nowrap>
                                                                <div align="left" class="FieldData">
                                                                    <strong><fmt:message key="oscarMDS.segmentDisplay.formPatientLocation"/>: </strong>
                                                                </div>
                                                            </td>
                                                            <td nowrap>
                                                                <div align="left" class="FieldData"
                                                                     nowrap="nowrap"><%=""/*not sure on what goes here*/%>
                                                                </div>
                                                            </td>
                                                        </tr>
                                                    </table>
                                                </td>
                                            </tr>
                                        </table>
                                    </td>
                                </tr>
                            </table>
                        </td>
                        <td bgcolor="white" valign="top">
                            <table width="100%" border="0" cellspacing="0" cellpadding="1">
                                <tr>
                                    <td>
                                        <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formDateService"/>:</strong></div>
                                    </td>
                                    <td>
                                        <div class="FieldData" nowrap="nowrap"><%= SafeEncode.forHtmlContent(lab.serviceDate) %>
                                        </div>
                                    </td>
                                </tr>
                                <tr>
                                    <td>
                                        <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formReportStatus"/>:</strong></div>
                                    </td>
                                    <td>
                                        <div class="FieldData"
                                             nowrap="nowrap"><%= ((String) (lab.status.equals("F") ? "Final" : "Partial"))%>
                                        </div>
                                    </td>
                                </tr>
                                <tr>
                                    <td></td>
                                </tr>
                                <tr>
                                    <td nowrap>
                                        <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formClientRefer"/>:</strong></div>
                                    </td>
                                    <td nowrap>
                                        <div class="FieldData" nowrap="nowrap"><%= SafeEncode.forHtmlContent(lab.docNum) %>
                                        </div>
                                    </td>
                                </tr>
                                <tr>
                                    <td>
                                        <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formAccession"/>:</strong></div>
                                    </td>
                                    <td>
                                        <div class="FieldData" nowrap="nowrap"><%= SafeEncode.forHtmlContent(lab.accessionNum) %>
                                        </div>
                                    </td>
                                </tr>
                                <tr>
                                    <td>
                                        <div class="FieldData"><strong>&nbsp;</strong></div>
                                    </td>
                                    <td>
                                        <div class="FieldData" nowrap="nowrap">&nbsp;</div>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                    <tr>
                        <td bgcolor="white" colspan="2">
                            <table width="100%" border="0" cellpadding="0" cellspacing="0"
                                   bordercolor="#CCCCCC">
                                <tr>
                                    <td bgcolor="white">
                                        <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formRequestingClient"/>: </strong> <%= SafeEncode.forHtmlContent(lab.docName) %>
                                        </div>
                                    </td>
                                    <td bgcolor="white">
                                        <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formReportToClient"/>: </strong> <%= ""/*mDSSegmentData.providers.admittingDoctor not sure*/%>
                                        </div>
                                    </td>
                                    <td bgcolor="white" align="right">
                                        <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formCCClient"/>: </strong> <%="" /* mDSSegmentData.providers.consultingDoctor*/ %>
                                        </div>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                    <% if (!lab.status.equals("U")) { %>
                    <tr>
                        <td align="center" bgcolor="white" colspan="2">
                            <%
                                String[] multiID = lab.multiLabId.split(",");
                                boolean startFlag = false;
                                for (int j = multiID.length - 1; j >= 0; j--) {
                                    if (multiID[j].equals(segmentID))
                                        startFlag = true;
                                    if (startFlag) {
                                        ArrayList statusArray = lab.getStatusArray(multiID[j]);
                                        if (statusArray.size() > 0) {
                            %>

                            <table width="100%" height="20" cellpadding="2" cellspacing="2">
                                <tr>
                                    <% if (multiID.length > 1) { %>
                                    <td align="center" bgcolor="white" width="20%" valign="top">
                                        <div class="FieldData"><b>Version:</b> v<%= j + 1 %>
                                        </div>
                                    </td>
                                    <td align="left" bgcolor="white" width="80%" valign="top">
                                            <% }else{ %>

                                    <td align="center" bgcolor="white">
                                        <% } %>
                                        <div class="FieldData">
                                            <!--center--> <% for (int i = 0; i < statusArray.size(); i++) {
                                            ReportStatus report = (ReportStatus) statusArray.get(i); %>
                                            <%= SafeEncode.forHtmlContent(report.getProviderName()) %> : <span
                                                style="color:red"><%= SafeEncode.forHtmlContent(report.getStatus()) %>
                                        </span>
                                            <% if (report.getStatus().equals("Acknowledged")) { %> <%= SafeEncode.forHtmlContent(report.getTimestamp()) %>
                                            ,
                                            <%= SafeEncode.forHtmlContent((report.getComment().equals("") ? "no comment" : "comment : " + report.getComment())) %>
                                            <% } %> <br>
                                            <% }
                                                if (statusArray.size() == 0) {
                                            %><font
                                                color="red">N/A</font>
                                            <%
                                                }
                                            %> <!--/center-->
                                        </div>
                                    </td>
                                </tr>
                            </table>
                            <%
                                        }
                                    }
                                }
                            %>
                        </td>
                    </tr>
                    <% } %>
                </table>


                <% int linenum = 0;
                    String highlight = "#E0E0FF";

                    ArrayList groupLabs = lab.getGroupResults(lab.labResults);

                    for (int i = 0; i < groupLabs.size(); i++) {
                        linenum = 0;
                        CMLLabTest.GroupResults gResults = (CMLLabTest.GroupResults) groupLabs.get(i);
                %>
                <table style="page-break-inside: avoid;" bgcolor="#003399" border="0"
                       cellpadding="0" cellspacing="0" width="100%">
                    <tr>
                        <td colspan="4" height="7">&nbsp;</td>
                    </tr>
                    <tr>
                        <td bgcolor="#FFCC00" width="200" height="22" valign="bottom">
                            <div class="Title2"><%= SafeEncode.forHtmlContent(gResults.groupName) %>
                            </div>
                        </td>
                        <td align="right" bgcolor="#FFCC00" width="100">&nbsp;</td>
                        <td width="9">&nbsp;</td>
                        <td width="*">&nbsp;</td>
                    </tr>
                </table>

                <table width="100%" border="0" cellspacing="0" cellpadding="2"
                       bgcolor="#CCCCFF" bordercolor="#9966FF" bordercolordark="#bfcbe3"
                       name="tblDiscs" id="tblDiscs">
                    <tr class="Field2" style="font-weight:bold;">
                        <td width="25%" align="middle" valign="bottom" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formTestName"/></td>
                        <td width="15%" align="middle" valign="bottom" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formResult"/></td>
                        <td width="5%" align="middle" valign="bottom" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formAbn"/></td>
                        <td width="15%" align="middle" valign="bottom" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formReferenceRange"/></td>
                        <td width="10%" align="middle" valign="bottom" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formUnits"/></td>
                        <td width="15%" align="middle" valign="bottom" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formDateTimeCompleted"/></td>
                        <td width="5%" align="middle" valign="bottom" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formTestLocation"/></td>
                        <td width="5%" align="middle" valign="bottom" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formNew"/></td>
                    </tr>

                    <%
                        //int linenum = 1;
                        ArrayList labs = gResults.getLabResults();
                        for (int l = 0; l < labs.size(); l++) {

                            CMLLabTest.LabResult thisResult = (CMLLabTest.LabResult) labs.get(l);
                            String lineClass = "NormalRes";
                            if (thisResult.abn != null && thisResult.abn.equals("A")) {
                                lineClass = "AbnormalRes";
                            }
                            if (thisResult.isLabResult()) {
                    %>

                    <tr bgcolor="<%=(linenum % 2 == 1 ? highlight : "")%>"
                        class="<%=lineClass%>">
                        <td valign="top" align="left"><a
                                href="<%= request.getContextPath() %>/lab/CA/ON/ViewLabValues?testName=<%=SafeEncode.forUriComponent(thisResult.testName)%>&demo=<%=lab.getDemographicNo()%>&labType=CML"><%= SafeEncode.forHtmlContent(thisResult.testName) %>
                        </a></td>
                        <td align="center"><%= SafeEncode.forHtmlContent(thisResult.result) %>
                        </td>
                        <td align="center"><%= SafeEncode.forHtmlContent(thisResult.abn) %>
                        </td>
                        <td align="center"><%= SafeEncode.forHtmlContent(thisResult.getReferenceRange()) %>
                        </td>
                        <td align="center"><%= SafeEncode.forHtmlContent(thisResult.units) %>
                        </td>
                        <td align="center"><%= SafeEncode.forHtmlContent(lab.collectionDate) %>
                        </td>
                        <td align="center"><%= SafeEncode.forHtmlContent(thisResult.locationId) %>
                        </td>
                        <td align="center"><%=""/*thisResult.resultStatus*/ %>
                        </td>
                    </tr>
                    <% } else {%>
                    <tr bgcolor="<%=(linenum % 2 == 1 ? highlight : "")%>"
                        class="<%=lineClass%>">
                        <td valign="top" align="left" colspan="8"><pre
                                style="margin-left: 100px;"><%= SafeEncode.forHtmlContent(thisResult.description) %></pre>
                        </td>

                    </tr>

                    <% }%>

                    <%}/*for lab.size*/%>
                </table>
                <% //} // end if microbiology or not microbiology
                }  // for i=0... (headers) %> <!-- <table border="0" width="100%" cellpadding="5" cellspacing="0" bgcolor="white">
                <tr class="Field2">
                    <td width="20%" class="Cell2">
                        <div class="Field2" align="left">
                            <font color="white"></font>
                        </div>
                    </td>
                    <td width="60%" class="Cell2" valign="center" align="middle"><font color="white"><i>END
                        OF REPORT</i></font></td>
                    <td width="20%" class="Cell2" valign="center" align="right">&nbsp;</td>
                </tr>
            </table> -->
                <table width="100%" border="0" cellspacing="0" cellpadding="3"
                       class="MainTableBottomRowRightColumn" bgcolor="#003399">
                    <tr>
                        <td align="left" width="50%">
                            <% if (request.getParameter("providerNo") != null /*&& ! mDSSegmentData.getAcknowledgedStatus(request.getParameter("providerNo")) */) { %>
                            <input type="submit"
                                   value="<fmt:message key="oscarMDS.segmentDisplay.btnAcknowledge"/>"
                                   onclick="getComment()"> <% } %> <input type="button"
                                                                          class="smallButton"
                                                                          value="<fmt:message key="oscarMDS.index.btnForward"/>"
                                                                          onClick="popupStart(397, 700, '<%= request.getContextPath() %>/oscarMDS/ViewSelectProvider', 'providerselect')">
                            <input type="button" value=" <fmt:message key="global.btnClose"/> "
                                   onClick="window.close()"> <input type="button"
                                                                    value=" <fmt:message key="global.btnPrint"/> "
                                                                    onClick="window.print()"> <% if (lab.getDemographicNo() != null && !lab.getDemographicNo().equals("") && !lab.getDemographicNo().equalsIgnoreCase("null")) { %>
                            <input type="button" value="Msg"
                                   onclick="popup(700,960,'<%=request.getContextPath()%>/messenger/SendDemoMessage?demographic_no=<%=lab.getDemographicNo()%>','msg')"/>
                            <input type="button" value="Tickler"
                                   onclick="popup(450,600,'${pageContext.request.contextPath}/tickler/ForwardDemographicTickler?demographic_no=<%=lab.getDemographicNo()%>','tickler')"/>
                            <% } %> <% if (request.getParameter("searchProviderNo") != null) { // we were called from e-chart %>
                            <input type="button"
                                   <c:set var="__enc_3"><carlos:encode value='<%= segmentID %>' context="uriComponent"/></c:set>
                                   value=" <fmt:message key="oscarMDS.segmentDisplay.btnEChart"/> "
                                   onClick="popupStart(360, 680, '${pageContext.request.contextPath}/oscarMDS/SearchPatient?labType=CML&segmentID=<carlos:encode value='${__enc_3}' context="javaScriptAttribute"/>&name=<%=java.net.URLEncoder.encode(lab.pLastName+", "+lab.pFirstName )%>', 'searchPatientWindow')">
                            <% } %>
                        </td>
                        <td width="50%" valign="center" align="left"><span
                                class="Field2"><i><fmt:message key="oscarMDS.segmentDisplay.msgReportEnd"/></i></span></td>

                    </tr>
                </table>
            </td>
        </tr>
    </table>

</form>

</body>
</html>
