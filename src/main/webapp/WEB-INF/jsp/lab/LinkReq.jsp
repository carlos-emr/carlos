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

<%@page import="io.github.carlos_emr.carlos.commn.model.EForm" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.EFormDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Demographic" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.DemographicDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.EFormData" %>
<%@page import="org.apache.commons.lang3.StringUtils" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.EFormGroup" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.EFormDataDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.EFormGroupDao" %>
<%@page import="io.github.carlos_emr.CarlosProperties" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.LabRequestReportLinkDao" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_lab" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_lab");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<!DOCTYPE HTML PUBLIC "-//W3C//DTD HTML 4.01 Transitional//EN"
"http://www.w3.org/TR/html4/loose.dtd">

<%@page import="io.github.carlos_emr.carlos.lab.gate.ViewLinkReq2Action" %>
<%@page import="io.github.carlos_emr.carlos.util.ConversionUtils" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.forms.FormsDao" %>
<%@page import="java.util.Date, java.util.Vector, io.github.carlos_emr.carlos.lab.LabRequestReportLink, io.github.carlos_emr.carlos.util.UtilDateUtilities" %>
<%
    LabRequestReportLinkDao linkDao = SpringUtils.getBean(LabRequestReportLinkDao.class);
    EFormGroupDao eformGroupDao = SpringUtils.getBean(EFormGroupDao.class);
    EFormDataDao eformDataDao = SpringUtils.getBean(EFormDataDao.class);
    DemographicDao demographicDao = SpringUtils.getBean(DemographicDao.class);
    EFormDao eformDao = SpringUtils.getBean(EFormDao.class);


    String table = request.getParameter("table"); //can be hl7TextMessage or labPatientPhysicianInfo (CML)
    String rptId = request.getParameter("rptid"); //this is the lab no.
    String reqId = request.getParameter("reqid"); //already has a link
    String linkReqId = request.getParameter("linkReqId"); //internal - make the link
    // The patient the report is filed under decides which requisitions are listed (ViewLinkReq2Action);
    // the opener's own patient number counts only for a report that has no patient yet.
    String demographicNo = (String) request.getAttribute(ViewLinkReq2Action.REQUISITION_PATIENT);
    if (demographicNo == null) {
        demographicNo = request.getParameter("demographicNo");
    }

    String sql = null;
    String reqDateLink = "";

    Vector<String> req_id = new Vector<String>();
    Vector<String> formCreated = new Vector<String>();
    Vector<String> patientName = new Vector<String>();
    Vector<String> formDisplayName = new Vector<String>();
    Vector<String> formName = new Vector<String>(); //formname or eformname
    Vector<Integer> formType = new Vector<Integer>(); //1=form, 2=eform

    io.github.carlos_emr.carlos.commn.model.LabRequestReportLink existingLink = null;

    boolean close = false;

    FormsDao dao = SpringUtils.getBean(FormsDao.class);
    boolean isOntario = CarlosProperties.getInstance().isOntarioBillingRegion();
    if (linkReqId == null || linkReqId.length() == 0) {
        if (reqId != null && reqId.length() > 0) {
            existingLink = linkDao.find(Integer.parseInt(reqId));
            reqDateLink = LabRequestReportLink.getRequestDate(reqId);
        }
        if (isOntario) {
            for (Object[] f : dao.findIdFormCreatedAndPatientNameFromFormLabReq07(demographicNo)) {
                Integer id = (Integer) f[0];
                Date frmCreated = (Date) f[1];
                String name = (String) f[2];

                req_id.add("form:formLabReq07:" + id);
                patientName.add(name);
                formCreated.add(UtilDateUtilities.DateToString(frmCreated, "yyyy-MM-dd"));
                formDisplayName.add("Lab Req 2007");
                formName.add("formLabReq07");
                formType.add(1);
            }

            for (Object[] f : dao.findIdFormCreatedAndPatientNameFromFormLabReq10(demographicNo)) {
                Integer id = (Integer) f[0];
                Date frmCreated = (Date) f[1];
                String name = (String) f[2];

                req_id.add("form:formLabReq10:" + id);
                patientName.add(name);
                formCreated.add(UtilDateUtilities.DateToString(frmCreated, "yyyy-MM-dd"));
                formDisplayName.add("Lab Req 2010");
                formName.add("formLabReq10");
                formType.add(1);
            }
        }

        String eformGroupName = CarlosProperties.getInstance().getProperty("lab_req_eform_group", "");

        if (!StringUtils.isEmpty(eformGroupName)) {
            boolean demoParamSupplied = demographicNo != null;
            Integer parsedDemoNo = null;
            if (demoParamSupplied && !demographicNo.trim().isEmpty()) {
                try {
                    parsedDemoNo = Integer.valueOf(demographicNo.trim());
                } catch (NumberFormatException ignored) {
                    parsedDemoNo = null;
                }
            }
            if (!demoParamSupplied || parsedDemoNo != null) {
                for (EFormGroup eformGroupItem : eformGroupDao.getByGroupName(eformGroupName)) {
                    int formId = eformGroupItem.getFormId();
                    if (formId > 0) {
                        EForm eform = eformDao.find(formId);
                        String eformDisplay = eform != null ? eform.getFormName() : String.valueOf(formId);

                        if (parsedDemoNo != null) {
                            for (EFormData eformData : eformDataDao.findByDemographicIdAndFormId(parsedDemoNo, formId)) {
                                req_id.add("eform:" + formId + ":" + eformData.getId());
                                Demographic d = demographicDao.getDemographicById(eformData.getDemographicId());
                                patientName.add(d != null ? d.getFormattedName() : "");
                                formCreated.add(UtilDateUtilities.DateToString(eformData.getFormDate(), "yyyy-MM-dd"));
                                formDisplayName.add(eformDisplay);
                                formName.add(String.valueOf(formId));
                                formType.add(2);
                            }
                        } else {
                            for (Integer fdid : eformDataDao.findAllFdidByFormId(formId)) {
                                EFormData eformData = eformDataDao.find(fdid);
                                if (eformData == null) {
                                    continue;
                                }
                                req_id.add("eform:" + formId + ":" + eformData.getId());
                                Demographic d = demographicDao.getDemographicById(eformData.getDemographicId());
                                patientName.add(d != null ? d.getFormattedName() : "");
                                formCreated.add(UtilDateUtilities.DateToString(eformData.getFormDate(), "yyyy-MM-dd"));
                                formDisplayName.add(eformDisplay);
                                formName.add(String.valueOf(formId));
                                formType.add(2);
                            }
                        }

                    }
                }
            }
        }


    } else if (request.getAttribute(ViewLinkReq2Action.REQUISITION_UNAVAILABLE) == null) { //Make the link

        if (linkReqId.equals("-1")) {
            LabRequestReportLink.delete(table, Long.valueOf(rptId));
            close = true;
        } else {
            String parts[] = linkReqId.split(":");

            if (parts.length >= 3 && parts[0].equals("form")) {
                if (isOntario) {
                    java.util.List<Object> dates = java.util.Collections.emptyList();
                    if (parts[1].equals("formLabReq07")) {
                        dates = dao.findFormCreatedFromFormLabReq07ById(ConversionUtils.fromIntString(parts[2]));
                    } else if (parts[1].equals("formLabReq10")) {
                        dates = dao.findFormCreatedFromFormLabReq10ById(ConversionUtils.fromIntString(parts[2]));
                    }
                    if (!dates.isEmpty()) {
                        String req_date = UtilDateUtilities.DateToString((Date) dates.get(0), "yyyy-MM-dd");
                        Long id = LabRequestReportLink.getIdByReport(table, Long.valueOf(rptId));
                        if (id == null) {
                            LabRequestReportLink.save(parts[1], Long.valueOf(parts[2]), req_date, table, Long.valueOf(rptId));
                        } else {
                            LabRequestReportLink.update(id, parts[1], Long.valueOf(parts[2]), req_date);
                        }
                        close = true;
                    }
                }
            } else if (parts.length >= 3 && parts[0].equals("eform")) {
                EFormData eformData = eformDataDao.find(Integer.parseInt(parts[2]));
                if (eformData != null) {
                    String req_date = UtilDateUtilities.DateToString(eformData.getFormDate(), "yyyy-MM-dd");
                    Long id = LabRequestReportLink.getIdByReport(table, Long.valueOf(rptId));
                    if (id == null) { //new report
                        LabRequestReportLink.save("eform_data", Long.valueOf(parts[2]), req_date, table, Long.valueOf(rptId));
                    } else {
                        LabRequestReportLink.update(id, "eform_data", Long.valueOf(parts[2]), req_date);
                    }
                    close = true;
                }
            }
        }
    }
%>



<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Link to Lab Requisition</title>
    <script>
        function closeItUp() {
            window.opener.refresh();
            window.close();
        }
    </script>
</head>
<body <%=(close) ? "onLoad=\"closeItUp()\" " : "" %>>

<% if (!close && linkReqId != null && !linkReqId.isEmpty()) { %>
    <p role="alert">The selected requisition is no longer available. No changes were saved.
        Close this window and reopen the picker to refresh the list.</p>
    <button type="button" onclick="window.close();">Close</button>
<% } else { %>
<form action="<%=request.getContextPath()%>/lab/ViewLinkReq" method="post">
    <input type="hidden" name="table" value="<carlos:encode value='<%= table != null ? table : "" %>' context="htmlAttribute"/>"/>
    <input type="hidden" name="rptid" value="<carlos:encode value='<%= rptId != null ? rptId : "" %>' context="htmlAttribute"/>"/>
    <input type="hidden" name="reqid" value="<carlos:encode value='<%= reqId != null ? reqId : "" %>' context="htmlAttribute"/>"/>

    <p>&nbsp;</p>
    Requisition Date: <carlos:encode value='<%= reqDateLink %>' context="html"/>
    <p>
        Link to Lab Requisition:
        <select name="linkReqId">
            <option value="-1">---</option>
            <%
                String matchingId = null;
                if (existingLink != null) {
                    if ("eform_data".equals(existingLink.getRequestTable())) {
                        EFormData eformData = eformDataDao.find(existingLink.getRequestId());
                        if (eformData != null) {
                            matchingId = "eform:" + eformData.getFormId() + ":" + existingLink.getRequestId();
                        }
                    } else {
                        matchingId = "form:" + existingLink.getRequestTable() + ":" + existingLink.getRequestId();
                    }
                }

                for (int i = 0; i < req_id.size(); i++) {
            %>
            <option value="<carlos:encode value='<%= req_id.get(i) %>' context="htmlAttribute"/>" <%=req_id.get(i).equals(matchingId) ? "selected" : ""%>><carlos:encode value='<%= formDisplayName.get(i) %>' context="html"/>
                : <carlos:encode value='<%= formCreated.get(i) %>' context="html"/> : <carlos:encode value='<%= patientName.get(i) %>' context="html"/>
            </option>
            <% } %>
        </select>
    <p>
        <input type="submit" value="Link"/>
        <input type="button" value="Cancel" onclick="window.close();"/>
</form>
<% } %>


</body>
</html>
