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

<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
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

<%@page import="io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Obx" %>
<%@page import="io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Obr" %>
<%@page import="io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7ObrDao" %>
<%@page import="io.github.carlos_emr.carlos.util.ConversionUtils" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7PidDao" %>
<%@page import="io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Pid" %>
<%@page import="io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Link" %>
<%@page import="io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Message" %>
<%@ page import="io.github.carlos_emr.MyDateFormat" %>
<%@ page import="io.github.carlos_emr.Misc" %>

<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%!
    private static String pathnetIdentifierLabel(String value) {
        if (value == null) return "";
        int separator = value.indexOf(' ');
        return separator < 0 ? value : value.substring(separator + 1);
    }
%>

<%
    int pid = ((Hl7Link) request.getAttribute("link")).getId();
    Hl7PidDao pidDao = SpringUtils.getBean(Hl7PidDao.class);
%>

<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <title>CARLOS PathNET - View Lab Report</title>
    <link rel="stylesheet" href="<%= request.getContextPath() %>/share/css/oscar.css">
    <script language="JavaScript">
        window.opener.location.reload();
    </script>
</head>
<body>
<form action="<%= request.getContextPath() %>/lab/CA/BC/SignPathnetReport" method="post">
    <table width="100%" class="DarkBG">
        <tr>
            <td height="40" width="25"></td>
            <td width="50%" align="left"><font color="#4D4D4D"><b><font
                    size="4">oscar<font size="3">PathNET - View Lab Report</font></font></b></font>
            </td>
            <td align="right" class="Text" nowrap>
                <c:set var="signed" value="${link.status eq 'S'}"/>
                <c:if test="${signed}">
                    <b>Signed Off By: </b><carlos:encode value="${empty signer ? link.providerNo : signer.formattedName}"/>
                    on <fmt:formatDate value="${link.signedOn}" pattern="yyyy-MM-dd HH:mm:ss"/>
                </c:if>
                <input type="hidden" name="pid" value="${link.id}"/>
                <label><input type="checkbox" onclick="this.form.submit();" ${signed ? 'checked disabled' : ''}/>Sign</label>
            </td>
        </tr>
    </table>
</form>
    <%
        Hl7Pid hl7pid = pidDao.find(pid);
        if (hl7pid != null) {
            Integer age = null;
            if (hl7pid.getDateOfBirth() != null) {
                java.util.GregorianCalendar calendar = new java.util.GregorianCalendar();
                calendar.setTime(hl7pid.getDateOfBirth());
                age = MyDateFormat.getAge(calendar.get(java.util.GregorianCalendar.YEAR), calendar.get(java.util.GregorianCalendar.MONTH), calendar.get(java.util.GregorianCalendar.DATE));
            }
    %>
    <table width="100%">
        <tr>
            <td colspan="4" align="right"><input type="button" name="print"
                                                 value="Print" onclick="window.print(); return false;"/></td>
        </tr>
        <tr>
            <td class="Text" width="100px">Patient:</td>
            <td class="Text"><carlos:encode value='<%= hl7pid.getPatientName() %>' context="html"/>
            </td>
            <td class="Text" align="right">DOB:</td>
            <td class="Text" width="100px"><carlos:encode value='<%= ConversionUtils.toDateString(hl7pid.getDateOfBirth()) %>' context="html"/>
            </td>
        </tr>
        <tr>
            <td class="Text">PHN:</td>
            <td class="Text"><carlos:encode value='<%= hl7pid.getExternalId() %>' context="html"/>
            </td>
            <td class="Text" align="right">Age:</td>
            <td class="Text"><%=age == null ? "" : age%>
            </td>
        </tr>
        <tr>
            <td class="Text"></td>
            <td class="Text"></td>
            <td class="Text" align="right">Sex:</td>
            <td class="Text"><carlos:encode value='<%= hl7pid.getSex() %>' context="html"/>
            </td>
        </tr>
        <tr>
            <td class="Text">Address:</td>
            <td class="Text" colspan="3"><%=SafeEncode.forHtml(hl7pid.getPatientAddress()).replaceAll("\\\\\\.br\\\\", " ")%>
            </td>
        </tr>
        <tr>
            <td class="Text">Phone:</td>
            <td class="Text"><carlos:encode value='<%= hl7pid.getHomeNumber() %>' context="html"/>
            </td>
            <td class="Text"></td>
            <td class="Text"></td>
        </tr>
        <%
            }

            Hl7ObrDao obrDao = SpringUtils.getBean(Hl7ObrDao.class);
            for (Hl7Obr hl7obr : obrDao.findByPid(pid)) {
                String fillerOrderNumber = Misc.check(hl7obr.getFillerOrderNumber(), "");
                int labSeparator = fillerOrderNumber.indexOf('-', 3);
                String labLabel = labSeparator < 0 ? fillerOrderNumber : fillerOrderNumber.substring(0, labSeparator);
        %>
        <tr>
            <td colspan="4">&nbsp;</td>
        </tr>
        <tr>
            <td class="Text">Lab:</td>
            <td class="Text"
                colspan="3"><carlos:encode value='<%= labLabel %>' context="html"/>
            </td>
        </tr>
        <tr>
            <td class="Text">Ordered By:</td>
            <td class="Text"><%=SafeEncode.forHtml(hl7obr.getOrderingProvider()).replaceAll("~", ",<br/>")%>
            </td>
            <td class="Text">Requested On:</td>
            <td class="Text"><carlos:encode value='<%= String.valueOf(hl7obr.getRequestedDateTime()) %>' context="html"/>
            </td>
        </tr>
        <tr>
            <td class="Text">Copies To:</td>
            <td class="Text"><%=SafeEncode.forHtml(hl7obr.getResultCopiesTo()).replaceAll("~", ",<br/>")%>
            </td>
            <td class="Text">Observed On:</td>
            <td class="Text"><carlos:encode value='<%= String.valueOf(hl7obr.getOberservationDateTime()) %>' context="html"/>
            </td>
        </tr>
        <%
            }

        %>
    </table>
    <table cellspacing="0" cellpadding="0" width="100%">
        <%
            boolean other = true;
            String section = "";
            for (Object[] o : obrDao.findLabResultsByPid(pid)) {
                Hl7Obr hl7_obr = (Hl7Obr) o[0];
                Hl7Obx hl7_obx = (Hl7Obx) o[1];

                if (hl7_obx.getSetId() == null || ConversionUtils.fromIntString(hl7_obx.getSetId()) == 1) {
                    if (!section.equalsIgnoreCase(hl7_obr.getDiagnosticServiceSectId())) {
                        section = hl7_obr.getDiagnosticServiceSectId();
        %>
        <tr>
            <td colspan="7">&nbsp;</td>
        </tr>
        <tr>
            <td class="Section"
                colspan="7"><%=((hl7_obr.getDiagnosticServiceSectId() != null) ? SafeEncode.forHtml(hl7_obr.getDiagnosticServiceSectId()) : "Other")%>
            </td>
        </tr>
        <%
            }
        %>
        <tr>
            <td colspan="7">&nbsp;</td>
        </tr>
        <tr>
            <td class="Text" colspan="3"><b>Service
                Id:</b><carlos:encode value='<%= pathnetIdentifierLabel(hl7_obr.getUniversalServiceId()) %>' context="html"/>
            </td>
            <td class="Text" nowrap><b>Last Modified:</b><carlos:encode value='<%= String.valueOf(hl7_obr.getResultsReportStatusChange()) %>' context="html"/>
            </td>
            <td class="Text" nowrap colspan="3"><b>Result
                Status:</b><%=(hl7_obr.getResultStatus().equalsIgnoreCase("f") ? "Final" : "Pending")%>
            </td>
        </tr>
        <tr>
            <td class="Text" valign="top">Note:</td>
            <td class="Text" colspan="6"><%=SafeEncode.forHtml(hl7_obx.getNote()).replaceAll("\\\\\\.br\\\\", " ")%>&nbsp;</td>
        </tr>
        <%
            }

            if (hl7_obx.getSetId() != null) {
                if ("1".equals(hl7_obx.getSetId())) {
                    other = true;
        %>
        <tr>
            <td>&nbsp;</td>
            <td style="width: 15%;" class="Header">Test</td>
            <td style="width: 5%;" class="Header">Flags</td>
            <td style="width: 55%;" class="Header">Results</td>
            <td style="width: 8%;" class="Header">Range</td>
            <td style="width: 8%;" class="Header">Units</td>
            <td class="Header">Note</td>
        </tr>
        <%
            }
        %>
        <tr>
            <td>&nbsp;</td>
            <td class="Text" nowrap
                class="<%=(other? "LightBG" : "WhiteBG")%>"><carlos:encode value='<%= pathnetIdentifierLabel(hl7_obx.getObservationIdentifier()) %>' context="html"/>
            </td>
            <td class="Text" nowrap class="<%=(other? "LightBG" : "WhiteBG")%>">
                <b><%=((hl7_obx.getAbnormalFlags().toUpperCase().equals("N")) ? "&nbsp;" : SafeEncode.forHtml(Misc.check(hl7_obx.getAbnormalFlags(), "", "&nbsp;")))%>
                </b></td>
            <td class="Text"
                class="<%=(other? "LightBG" : "WhiteBG")%>"><%=((hl7_obx.getAbnormalFlags().toUpperCase().equals("N")) ? SafeEncode.forHtml(hl7_obx.getObservationResults()) : "<b>" + SafeEncode.forHtml(hl7_obx.getObservationResults()) + "</b>").replaceAll("\\\\\\.br\\\\", " ")%>
            </td>
            <td class="Text" nowrap class="<%=(other? "LightBG" : "WhiteBG")%>"><carlos:encode value='<%= hl7_obx.getReferenceRange() %>' context="html"/>
            </td>
            <td class="Text" nowrap class="<%=(other? "LightBG" : "WhiteBG")%>"><carlos:encode value='<%= hl7_obx.getUnits() %>' context="html"/>
            </td>
            <%
                String rawObxNote = hl7_obx.getNote() != null ? hl7_obx.getNote() : "";
                String normalizedObxNote = rawObxNote.replace("\\.br\\", " ");
                String previewObxNote = normalizedObxNote.length() < 20
                        ? normalizedObxNote
                        : normalizedObxNote.substring(0, 20);
            %>
            <td class="Text" nowrap
                title="<carlos:encode value='<%= normalizedObxNote %>' context="htmlAttribute"/>"
                class="<%=(other? "LightBG" : "WhiteBG")%>"><carlos:encode value='<%= previewObxNote %>' context="html"/>
            </td>
        </tr>
        <%
                }
                other = !other;
            }
        %>
    </table>
    <%
        for (Object[] o : pidDao.findDocNotes(pid)) {
            Hl7Message hl7_message = (Hl7Message) o[1];
    %>
    <form action="<%= request.getContextPath() %>/lab/CA/BC/SavePathnetReportNotes" method="post">
        <input type="hidden" name="pid" value="${link.id}"/>
        <br>
        <label for="notes"><b>Notes:</b></label>
        <textarea id="notes" name="notes" rows="7"
                  style="width: 100%;"><carlos:encode value='<%= Misc.check(hl7_message.getNotes(), "") %>' context="html"/></textarea>
        <div class="LightBG" align="right"><input type="submit" value="Save"/></div>
    </form>
    <%
        }
    %>
</body>
</html>
