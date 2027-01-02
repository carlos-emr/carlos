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

<%

    String user_no = (String) session.getAttribute("user");
%>
<%@ page import="java.util.*, java.io.*, io.github.carlos_emr.*"
         errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ page import="io.github.carlos_emr.carlos.decision.AntenatalConfigLocation" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ page import="javax.xml.parsers.SAXParser" %>
<%@ page import="javax.xml.parsers.ParserConfigurationException" %>
<%@ page import="org.xml.sax.InputSource" %>
<%@ page import="org.xml.sax.SAXException" %>
<%@ page import="org.xml.sax.helpers.DefaultHandler" %>
<%@ page import="io.github.carlos_emr.carlos.utility.XmlUtils" %>
<%@ page import="io.github.carlos_emr.carlos.managers.SecurityInfoManager" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%@ page import="java.nio.charset.StandardCharsets" %>

<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <title>ANTENATAL CHECK LIST</title>
    <link rel="stylesheet" href="antenatalrecord.css">
    <script language="JavaScript">
        <!--


        function onExit() {
            if (confirm("Are you sure to exit WITHOUT saving the form?")) window.close();
        }

        //-->
    </SCRIPT>
</head>
<body onLoad="setfocus()" bgcolor="#c4e9f6" bgproperties="fixed"
      topmargin="0" leftmargin="1" rightmargin="1">
<form name="checklistedit" action="<%= request.getContextPath() %>/decision/antenatal/obarchecklistedit_99_12"
      method="POST">
    <%
        String checklistName = "desantenatalplannerchecklist_99_12.xml";
        String saveError = null;
        String submittedChecklist = null;
        if (request.getParameter("submit") != null && request.getParameter("submit").compareTo(" Save ") == 0) {
            // Security check — only admins may overwrite the shared checklist template
            LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
            SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
            if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)) {
                throw new SecurityException("missing required sec object (_admin w)");
            }

            String checklist = request.getParameter("checklist");
            if (checklist != null) {
                // Validate submitted XML with a hardened SAX parser.
                // Parsing ensures the document is well-formed before it is written to disk
                // and later consumed by DesAntenatalPlannerChecklist_99_12.
                try {
                    SAXParser saxParser = XmlUtils.createSecureSAXParserFactory().newSAXParser();
                    saxParser.parse(new InputSource(new StringReader(checklist)), new DefaultHandler());

                    // XML is well-formed and safe — write the raw (un-encoded) document to disk
                    try (FileWriter inf = new FileWriter(AntenatalConfigLocation.configuredPath(checklistName).toFile(), StandardCharsets.UTF_8)) {
                        inf.write(checklist);
                    }
                } catch (SAXException | ParserConfigurationException e) {
                    submittedChecklist = checklist;
                    saveError = "Save failed: submitted content is not valid XML or contains unsafe constructs. Please correct the XML and try again.";
                } catch (IOException storageFailure) {
                    submittedChecklist = checklist;
                    saveError = "Save failed: unable to write the checklist. Check the document directory.";
                }
            }
        }
    %>
    <table border="0" cellspacing="0" cellpadding="0" width="100%">
        <tr bgcolor="#486ebd">
            <th align=CENTER><font face="Arial, Helvetica, sans-serif"
                                   color="#FFFFFF">Antenatal Check List</font></th>
            <th width="25%" nowrap>
                <div align="right"><a href=#
                                      onClick="popupPage(450,900,'ar1risk_99_12.htm')"><font
                        color="#FFFF66">View Risk Number</font></a> <input type='submit'
                                                                           name='submit' value=' Save '> <input
                        type="button"
                        name="Button"
                        value="&nbsp;<%=request.getParameter("submit")!=null?" Exit ":"Cancel"%>&nbsp;"<%-- nosemgrep: java.jsp.jsp-scriptlet-xss.jsp-scriptlet-xss --%>
                        onClick="onExit();">&nbsp;
                </div>
            </th>
        </tr>
        <% if (saveError != null) { %>
        <tr>
            <td colspan="2" style="color: red; padding: 4px;"><carlos:encode value='<%= saveError %>' context="html"/></td>
        </tr>
        <% } %>
        <tr>
            <td align=CENTER colspan="2"><font
                    face="Times New Roman, Times, serif"> <textarea
                    name="checklist" cols="100" rows="38" style="width: 100%">
<%
    if (submittedChecklist != null) {
        SafeEncode.forHtmlContent(out, submittedChecklist);
    } else {
        // As in the planner, prefer the clinic override to the default bundled in the WAR.
        File override = AntenatalConfigLocation.readableOverride(checklistName);
        try (InputStream source = override != null
                ? new FileInputStream(override)
                : application.getResourceAsStream("/decision/antenatal/" + checklistName)) {
            if (source != null) {
                BufferedReader reader = new BufferedReader(new InputStreamReader(source, StandardCharsets.UTF_8));
                String line;
                while ((line = reader.readLine()) != null) {
                    out.println(SafeEncode.forHtmlContent(line));
                }
            }
        }
    }
%>
</textarea> </font></td>
        </tr>
        <TR>
            <td><b>Note:</b> The XML document is validated on save. Malformed XML or documents containing DOCTYPE declarations will be rejected.
            </td>
        </tr>
    </table>
    <input type='submit' name='submit' value=' Save '> <input
        type="button" name="Button" value=" Exit " onClick="onExit();">
</form>
</body>
</html>
