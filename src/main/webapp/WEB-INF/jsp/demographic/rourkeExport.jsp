<!DOCTYPE html>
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

<%--
    Rourke export administration: selects a patient set, creates an export, and lists downloads.
    Parameters: patientSet and contact/vendor fields for POST; method=getFile and zipFile for download.
    Access: administrator read privilege; download authorization is also enforced by the controller.
    All stored contact, set, and file labels are encoded for their output context.
    @since 2026-10-02
--%>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_demographic");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@page import="io.github.carlos_emr.carlos.commn.dao.DataExportDao" %>
<%@page import="org.apache.commons.lang3.time.DateFormatUtils" %>
<%@page import="io.github.carlos_emr.carlos.report.data.DemographicSets" %>
<%@page import="java.util.List" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.DataExport" %>
<%@include file="/WEB-INF/jsp/casemgmt/taglibs.jsp" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="ctx" value="${pageContext.request.contextPath}" scope="request"/>
<%
    DemographicSets ds = new DemographicSets();
    List<String> setsList = ds.getDemographicSets();
%>
<!DOCTYPE html PUBLIC "-//W3C//DTD HTML 4.01 Transitional//EN" "http://www.w3.org/TR/html4/loose.dtd">
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="rourkeExport.title"/></title>
    <link href="<%=request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
</head>
<body>
<div class="container-fluid card card-body bg-body-tertiary">
    <c:if test="${not empty visitsMissing}">
        <div class="alert alert-danger" role="alert"><fmt:message key="rourkeExport.visitsMissing"><fmt:param value="${visitsMissing}"/></fmt:message></div>
    </c:if>
    <form action="${pageContext.request.contextPath}/demographic/eRourkeExport" method="post">

        <h3><fmt:message key="rourkeExport.vendorInformation"/></h3>
        <table class="table-sm">
            <tr>
                <td><fmt:message key="rourkeExport.organizationName"/></td>
                <td><input type="text" name="orgName" class="right" /></td>
            </tr>
            <tr>
                <td><fmt:message key="rourkeExport.contactLastName"/></td>
                <td><input type="text" name="contactLName" class="right" /></td>
            </tr>
            <tr>
                <td><fmt:message key="rourkeExport.contactFirstName"/></td>
                <td><input type="text" name="contactFName" class="right" /></td>
            </tr>
            <tr>
                <td><fmt:message key="rourkeExport.contactPhone"/></td>
                <td><input type="text" name="contactPhone" class="right" /></td>
            </tr>
            <tr>
                <td><fmt:message key="rourkeExport.contactEmail"/></td>
                <td><input type="text" name="contactEmail" class="right" /></td>
            </tr>
            <tr>
                <td><fmt:message key="rourkeExport.contactUsername"/></td>
                <td><input type="text" name="contactUserName" class="right" /></td>
            </tr>
            <tr>
                <td><fmt:message key="rourkeExport.vendorBusinessName"/></td>
                <td><input type="text" name="vendorBusinessName" class="right" /></td>
            </tr>
            <tr>
                <td><fmt:message key="rourkeExport.vendorId"/></td>
                <td><input type="text" name="vendorId" class="right" readonly="true" /></td>
            </tr>
            <tr>
                <td><fmt:message key="rourkeExport.vendorCommonName"/></td>
                <td><input type="text" name="vendorCommonName" class="right" readonly="true" /></td>
            </tr>
            <tr>
                <td><fmt:message key="rourkeExport.vendorSoftware"/></td>
                <td><input type="text" name="vendorSoftware" class="right" readonly="true" /></td>
            </tr>
            <tr>
                <td><fmt:message key="rourkeExport.vendorSoftwareCommonName"/></td>
                <td><input type="text" name="vendorSoftwareCommonName" class="right" readonly="true" /></td>
            </tr>
            <tr>
                <td><fmt:message key="rourkeExport.vendorSoftwareVer"/></td>
                <td><input type="text" name="vendorSoftwareVer" class="right" readonly="true" /></td>
            </tr>
            <tr>
                <td><fmt:message key="rourkeExport.vendorInstallDate"/></td>
                <td><input type="text" name="installDate" class="right" readonly="true" /></td>
            </tr>

            <tr>
                <td>
                    <fmt:message key="rourkeExport.extractType"/>
                </td>
                <td>
                    <select name="extractType" id="extractType">
                        <option value="<%=DataExportDao.ROURKE%>"><%=DataExportDao.ROURKE%>
                        </option>
                    </select>
                </td>
            </tr>

            <tr>
                <td>
                    <fmt:message key="rourkeExport.patientSet"/>
                </td>
                <td>
                    <select name="patientSet" id="patientSet">
                        <option value="-1"><fmt:message key="rourkeExport.selectSet"/></option>
                        <%
                            String setName;
                            for (int idx = 0; idx < setsList.size(); ++idx) {
                                setName = setsList.get(idx);
                        %>
                        <option value="<carlos:encode value='<%=setName%>' context="htmlAttribute"/>"><carlos:encode value='<%=setName%>' context="html"/>
                        </option>
                        <%
                            }
                        %>
                    </select>
                </td>
            </tr>

            <tr>
                <td colspan="2" align="right">

                    <input class="btn btn-primary" type="submit" value="<fmt:message key='rourkeExport.runReport'/>"/>
                </td>
            </tr>
        </table>

        <h3><fmt:message key="rourkeExport.previousReports"/></h3>
        <table class="table table-striped  table-sm">
            <tr>
                <th><fmt:message key="rourkeExport.runDate"/></th>
                <th><fmt:message key="rourkeExport.file"/></th>
                <th><fmt:message key="rourkeExport.user"/></th>
                <th><fmt:message key="rourkeExport.type"/></th>
            </tr>
            <%
                List<DataExport> dataExportList = (List<DataExport>) request.getAttribute("dataExportList");
                for (int idx = dataExportList.size() - 1; idx >= 0; --idx) {
                    DataExport dataExport = dataExportList.get(idx);
                    String file = dataExport.getFile();
            %>
            <tr>
                <td><%=DateFormatUtils.format(dataExport.getDaterun().getTime(), DateFormatUtils.ISO_DATETIME_FORMAT.getPattern()) %>
                </td>
                <td>
                    <a href='${carlos:forHtmlAttribute(ctx)}/demographic/eRourkeExport?method=getFile&amp;zipFile=<carlos:encode value='<%=file%>' context="uriComponent"/>'><carlos:encode value='<%=file%>' context="html"/>
                    </a></td>
                <td><carlos:encode value='<%=dataExport.getUser()%>' context="html"/></td>
                <td><carlos:encode value='<%=dataExport.getType()%>' context="html"/>
                </td>
            </tr>
            <%
                }
            %>
        </table>
    </form>
</div>
</body>
</html>
