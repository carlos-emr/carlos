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

<%@ page import="io.github.carlos_emr.carlos.decision.AnnualReviewConfig" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>

<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <title>CHECK LIST</title>
    <link rel="stylesheet" href="<%= SafeEncode.forHtmlAttribute(request.getContextPath()) %>/decision/antenatal/antenatalrecord.css">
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
<form name="checklistedit" action="<%= SafeEncode.forHtmlAttribute(request.getContextPath()) %>/decision/annualreview/SaveAnnualReviewChecklist" method="POST">
    <%
        String editorXml = (String) request.getAttribute("annualReviewXml");
        String revision = request.getParameter("revision");
        if (editorXml == null) {
            try {
                editorXml = AnnualReviewConfig.CHECKLIST.read(application);
                revision = AnnualReviewConfig.revision(editorXml);
            } catch (java.io.IOException unavailable) {
                response.setStatus(500);
                %><p role="alert">Cannot read the configuration. Check storage and the 1 MiB editor limit.</p></form></body></html><%
                return;
            }
        }
        if (request.getAttribute("annualReviewError") != null) {
    %>
        <p role="alert"><%= SafeEncode.forHtmlContent((String) request.getAttribute("annualReviewError")) %></p>
    <% } %>
    <input type="hidden" name="revision" value="<%= SafeEncode.forHtmlAttribute(revision == null ? "" : revision) %>">
    <table border="0" cellspacing="0" cellpadding="0" width="100%">
        <tr bgcolor="#486ebd">
            <th style="text-align: center; color: white; font-family: Arial, Helvetica, sans-serif">
                <label for="annualReviewXml">Annual Review Checklist</label>
            </th>
            <th width="25%" nowrap>
                <div align="right"><input type='submit' name='submit'
                                          value=' Save '> <input type="button" name="Button"
                                                                 value="&nbsp;<%=request.getParameter("submit")!=null?" Exit ":"Cancel"%>&nbsp;"<%-- nosemgrep: java.jsp.jsp-scriptlet-xss.jsp-scriptlet-xss --%>
                                                                 onClick="onExit();">&nbsp;
                </div>
            </th>
        </tr>
        <tr>
            <td colspan="2">
                <textarea id="annualReviewXml" name="checklist" cols="100" rows="32" style="width: 100%"><%= SafeEncode.forHtmlContent(editorXml) %></textarea>
            </td>
        </tr>
        <TR>
            <td>Use XML entities for special characters in text (&amp;amp;, &amp;lt; and &amp;gt;).
            </td>
        </tr>
    </table>
    <input type='submit' name='submit' value=' Save '> <input
        type="button" name="Button" value=" Exit " onClick="onExit();">
</form>
</body>
</html>
