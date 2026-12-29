<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    SPDX-License-Identifier: GPL-3.0-or-later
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
<security:oscarSec roleName="<%=roleName$%>" objectName="_eChart" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_eChart");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.managers.SecurityInfoManager" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.immunization.data.*, io.github.carlos_emr.carlos.util.*, io.github.carlos_emr.carlos.demographic.data.*" %>
<%@ page import="org.w3c.dom.*" %>
<%@ page import="java.util.Optional" %>
<%@ page import="io.github.carlos_emr.carlos.demographic.data.DemographicData" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.immunization.data.EctImmImmunizationData" %>
<%@ page import="io.github.carlos_emr.carlos.util.UtilMisc" %>
<%@ page import="io.github.carlos_emr.carlos.util.UtilXML" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Demographic" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Immunizations" %>

<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%
    // The patient this request names: the chart or prevention link that opened the schedule, or
    // the form a save, template, delete or restore posted. Never the login-wide EctSessionBean,
    // which follows whichever chart was entered last in any window (issue #4673).
    String demoNo;
    try {
        demoNo = EncounterPatientContext.requireDemographicNo(request);
    } catch (IllegalArgumentException invalidPatient) {
        response.sendError(HttpServletResponse.SC_BAD_REQUEST, invalidPatient.getMessage());
        return;
    }
    // The record itself, as the schedule's own save, template, delete and restore check it: a
    // patient this user is excluded from is neither shown nor offered for change.
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    if (!SpringUtils.getBean(SecurityInfoManager.class).isAllowedAccessToPatientRecord(loggedInInfo, Integer.valueOf(demoNo))) {
        response.sendRedirect(request.getContextPath() + "/securityError?type=_demographic");
        return;
    }
    // Reading the record checks _demographic read for this patient.
    Demographic demographic = new DemographicData().getDemographic(loggedInInfo, demoNo);
    if (demographic == null) {
        response.sendError(HttpServletResponse.SC_NOT_FOUND);
        return;
    }
    String last_name = demographic.getLastName();
    String first_name = demographic.getFirstName();
    String sex = demographic.getSex();
    String age = demographic.getAge();

    Immunizations currentSchedule = new EctImmImmunizationData().getCurrentSchedule(demoNo);
    String sDoc = currentSchedule == null ? null : currentSchedule.getImmunizations();
    if (sDoc == null) {
        // demoNo is a validated, canonical patient number.
        response.sendRedirect("loadConfig?demographic_no=" + demoNo);
        return;
    }
    Document doc = UtilXML.parseXML(sDoc);
    Element root = doc.getDocumentElement();
    NodeList sets = root.getElementsByTagName("immunizationSet");

%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>



<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <title><fmt:message key="encounter.immunization.Schedule.title"/></title>
    <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/css/encounterStyles.css">
    <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>

    <script language="javascript">
        function onClose() {
            var x = window.confirm("Are you sure your wish to exit without saving?");
            if (x) {
                window.close();
            }
        }

        function edit(nodeName, colName) {
            windowprops = "height=443,width=630,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0";
            window.open("<%= request.getContextPath() %>/encounter/immunization/ViewScheduleEdit?node=" + encodeURIComponent(nodeName) + "&name=" + encodeURIComponent(colName)
                + "&demographic_no=<%= SafeEncode.forJavaScriptBlock(SafeEncode.forUriComponent(demoNo)) %>", "<fmt:message key='encounter.immunization.Schedule.msgRecordImm'/>", windowprops);
        }

        function returnEdit(nodeName, givenDate, refusedDate, lot, provider, comments) {
            var frm = document.forms[0];

            var label;
            if (givenDate != "") {
                label = givenDate;
            } else {
                if (refusedDate != "") {
                    label = "<fmt:message key="encounter.immunization.Schedule.msgRefused"/>" + " " + refusedDate;
                } else {
                    label = "";
                }
            }

            document.getElementById(nodeName + '_label').textContent = label;

            var setField = function (suffix, val) {
                if (frm && frm.elements && frm.elements[nodeName + suffix]) {
                    frm.elements[nodeName + suffix].value = val;
                }
            };
            setField('_givenDate', givenDate);
            setField('_refusedDate', refusedDate);
            setField('_lot', lot);
            setField('_provider', provider);
            setField('_comments', comments);
        }

        document.addEventListener('click', function (ev) {
            var btn = ev.target && ev.target.closest ? ev.target.closest('.imm-edit-trigger') : null;
            if (btn) {
                ev.preventDefault();
                edit(btn.getAttribute('data-node-name') || '', btn.getAttribute('data-col-name') || '');
            }
        });

        function showSet(tblName, ev) {
            var tbl = document.getElementById(tblName);
            var b = false;

            if (ev.target != null) {
                if (ev.target.checked) {
                    b = true;
                }
            } else {
                if (event.srcElement.checked) {
                    b = true;
                }
            }

            if (b == true) {
                tbl.style.display = '';
                //document.tblSetBar.style.display='';
                // document.getElementById("tblSetBar").style.display='';
            } else {
                tbl.style.display = 'none';
                // document.getElementById("tblSetBar").style.display='none';
            }
        }

        function showSetName(tblName, chkId) {
            var tbl = document.getElementById(tblName);
            var b = false;

            if (chkId != null) {
                if (document.getElementById(chkId).checked) {
                    document.getElementById(chkId).checked = false;
                    b = false;
                } else {
                    document.getElementById(chkId).checked = true;
                    b = true;
                }
            }

            if (b == true) {
                tbl.style.display = '';
                // document.getElementById("tblSetBar").style.display='';
            } else {
                tbl.style.display = 'none';
                // document.getElementById("tblSetBar").style.display='none';
            }
        }

    </script>

</head>
<body class="BodyStyle" vlink="#0000FF">
<!--  -->
<table class="MainTable" id="scrollNumber1" name="encounterTable">
    <tr class="MainTableTopRow">
        <td class="MainTableTopRowLeftColumn">
            <fmt:message key="encounter.immunization.Schedule.msgImm"/>
        </td>
        <td class="MainTableTopRowRightColumn">
            <table class="TopStatusBar">
                <tr>
                    <td class="Header"
                        style="padding-left:2px;padding-right:2px;border-right:2px solid #003399;text-align:left;font-size:80%;font-weight:bold;width:100%;"
                        NOWRAP>
                        <carlos:encode value='<%= last_name %>' context="html"/>, <carlos:encode value='<%= first_name %>' context="html"/> <carlos:encode value='<%= sex %>' context="html"/> <carlos:encode value='<%= age %>' context="html"/>
                    </td>
                    <td>
                    </td>
                    <td style="text-align:right" NOWRAP>
                        <a href="javascript:window.close();"><fmt:message key="global.btnClose"/></a> |
                    </td>
                </tr>
            </table>
        </td>
    </tr>
    <tr style="vertical-align:top">
        <td class="MainTableLeftColumn">

        </td>
        <td class="MainTableRightColumn">
            <form action="${pageContext.request.contextPath}/encounter/immunization/saveSchedule" method="post">
                <input type="hidden" name="demographic_no" value="<carlos:encode value='<%= demoNo %>' context="htmlAttribute"/>">
                <table name="encounterTableRightCol" width="100%">
                    <tr>
                        <td>

                            <table border=0>
                                <tr>
                                    <td>

                                        <input type="button" value="<fmt:message key="global.btnSave"/>"
                                               onclick="formSubmit('Save');" style="width:100px"/>
                                    </td>
                                    <td align="right">
                                        <input type="button"
                                               value="<fmt:message key="encounter.immunization.Schedule.btnConf"/>"
                                               onclick="formSubmit('Configure');" style="width:100px"/>
                                    </td>
                                    <td>
                                        <input type="button" value="Show All" onclick="formSubmit('ShowAll');"
                                               style="width:100px"/>
                                    </td>
                                    <td>
                                        <input type="button" value="<fmt:message key="global.btnClose"/>"
                                               onclick="window.close();" style="width:100px"/>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                    <tr>
                        <td>

                            <input type="hidden" name="scheduleVersion" value="<%= currentSchedule.getId() %>"/>
                            <input type="hidden" name="xmlDoc" value='<%= UtilMisc.encode64(UtilXML.toXML(doc)) %>'/>
                            <%

                                for (int i = 0; i < sets.getLength(); i++) {
                                    Element set = (Element) sets.item(i);

                                    String status = set.getAttribute("status");
                                    String showDeleted = (String) request.getAttribute("showDeleted");
                                    if (showDeleted == null) {
                                        showDeleted = "";
                                    }

                                    if ((status != null && !status.equals("deleted")) || showDeleted.equals("true")) {
                                        String fontStyle = "";
                                        if (status.equals("deleted")) {
                                            fontStyle = "style=\"text-decoration: line-through;\"";
                                        } %>
                            <div style="font-weight: bold">
                                <input type="checkbox" onclick="javascript:showSet('tblSet<%=i%>', event);"
                                       id="chkSet<%=i%>"/>
                                <a href=#
                                   onclick="javascript:showSetName('tblSet<%=i%>', 'chkSet<%=i%>');" <%=fontStyle%> >
                                    <carlos:encode value='<%= set.getAttribute("name") %>' context="html"/>
                                </a>
                                &nbsp;&nbsp;

                                <% if (!status.equals("deleted")) { %>
                                <a href="javascript:void(0)"
                                   onclick="if(confirm('Are you sure you want to delete this record ?')){submitScheduleMutation('delete', <%=i%>)}">del</a>
                                <%} else {%>
                                <a href="javascript:void(0)"
                                   onclick="if(confirm('Are you sure you want to restore this record ?')){submitScheduleMutation('restore', <%=i%>)}">restore</a>
                                <%}%>

                            </div>
                            <%}%>
                            <table cellpadding=2 cellspacing=0 border="2px" rules="all" id="tblSet<%=i%>"
                                   style="display:none">
                                <%

                                    int colCount = -1;
                                    Element columnList = (Element) set.getElementsByTagName("columnList").item(0);
                                    NodeList columns = columnList.getElementsByTagName("column");

                                    if (set.getAttribute("headers").equalsIgnoreCase("true")) {%>
                                <tr>
                                    <td class="head">&nbsp;</td>
                                    <%
                                        for (int j = 0; j < columns.getLength(); j++) {
                                            Element column = (Element) columns.item(j);%>
                                    <td class="head"><carlos:encode value='<%= column.getAttribute("name") %>' context="html"/>&nbsp;</td>
                                    <%
                                            colCount = j + 2;
                                        }
                                    %>
                                    <td class="head"><fmt:message key="encounter.immunization.Schedule.msgComments"/></td>
                                </tr>
                                <%
                                    }
                                    Element rowList = (Element) set.getElementsByTagName("rowList").item(0);
                                    NodeList rows = rowList.getElementsByTagName("row");

                                    for (int j = 0; j < rows.getLength(); j++) {
                                        Element row = (Element) rows.item(j);

                                        String sName = row.getAttribute("name");
                                        if (sName.length() < 1) {
                                            String s = "tdSet" + i + "_Row" + j + "_name";
                                %>
                                <tr>
                                    <td class="head" id="<%=s%>"><%=genText(s, "")%>
                                    </td>
                                            <%   }else{%>

                                <tr>
                                    <td class="head"><carlos:encode value='<%= sName %>' context="html"/>
                                    </td>
                                    <% }

                                        if (colCount > 0) {
                                            int n = 0;
                                            NodeList cells = row.getElementsByTagName("cell");
                                            for (int k = 1; k < colCount; k++) {
                                                Element cell = (Element) cells.item(n);
                                                if (cell != null) {
                                                    if (String.valueOf(k).equals(cell.getAttribute("index"))) {
                                                        String s = "tdSet" + i + "_Row" + j + "_Col" + k; %>
                                    <td class="normal"
                                        id="<%=s%>"><%= genCell(s, cell, sName + " - " + ((Element) columns.item(k - 1)).getAttribute("name"))%>
                                    </td>
                                    <% n++;
                                    } else { %>
                                    <td class="grey">&nbsp;</td>
                                    <%
                                        }
                                    } else { %>
                                    <td class="grey">&nbsp;</td>
                                    <%
                                            }
                                        }
                                    } else {
                                        NodeList cells = row.getElementsByTagName("cell");
                                        for (int k = 0; k < cells.getLength(); k++) {
                                            Element cell = (Element) cells.item(k);

                                            if (cell.getAttribute("index").equals(String.valueOf(k + 1))) {
                                                String s = "tdSet" + i + "_Row" + j + "_Col" + (k + 1);
                                    %>
                                    <td id="<%=s%>"><%= genCell(s, cell, "")%>
                                    </td>
                                    <%} else {%>
                                    <td class="grey">&nbsp;</td>
                                    <%
                                                }
                                            }
                                        }

                                        String sID = "tdSet" + i + "_Row" + j + "_comments";
                                        Node comment = row.getElementsByTagName("comments").item(0);
                                        Optional<String> editable = comment == null
                                                ? Optional.of("") : UtilXML.getEditableText(comment);
                                    %>
                                    <td id="<%=sID%>"><%= editable.isPresent() ? genText(sID, editable.get())
                                            : SafeEncode.forHtmlContent(comment.getTextContent()) %></td>
                                </tr>
                                <%
                                    }
                                %>
                            </table>
                            <%
                                    //}
                                }

                            %> <%!
                            String genText(String id, String value) {
                                String s = "\n<span style='width:100%'>"
                                        + "<input type=text style='width:100%;' name='"
                                        + SafeEncode.forHtmlAttribute(id) + "_text' value='" + SafeEncode.forHtmlAttribute(value) + "'></input>"
                                        + "</span>\n";

                                return s;
                            }

                            String genCell(String id, Element cell, String colName) {
                                String s = "\n<span style='width:100%'>";

                                String givenDate = cell.getAttribute("givenDate");
                                String refusedDate = cell.getAttribute("refusedDate");
                                String lot = cell.getAttribute("lot");
                                // A schedule saved before a namespace rename has "provider"; one saved during it has "providers".
                                String provider = cell.getAttribute("providers").isEmpty() ? cell.getAttribute("provider") : cell.getAttribute("providers");
                                String comments = cell.getAttribute("comments");

                                String safeId = SafeEncode.forHtmlAttribute(id);
                                s += "<input type=hidden name='" + safeId + "_givenDate' value='" + SafeEncode.forHtmlAttribute(givenDate) + "' />"
                                        + "<input type=hidden name='" + safeId + "_refusedDate' value='" + SafeEncode.forHtmlAttribute(refusedDate) + "' />"
                                        + "<input type=hidden name='" + safeId + "_lot' value='" + SafeEncode.forHtmlAttribute(lot) + "' />"
                                        + "<input type=hidden name='" + safeId + "_provider' value='" + SafeEncode.forHtmlAttribute(provider) + "' />"
                                        + "<input type=hidden name='" + safeId + "_comments' value='" + SafeEncode.forHtmlAttribute(comments) + "' />";

                                s += "<span id='" + safeId + "_label' style='font-size:8pt;width:75px'>";
                                if (givenDate.length() > 0) {
                                    s += SafeEncode.forHtml(givenDate);
                                } else {
                                    if (refusedDate.length() > 0) {
                                        s += "Refused " + SafeEncode.forHtml(refusedDate);
                                    } else {
                                        s += "&nbsp;";
                                    }
                                }
                                s += "</span>";

                                s += "<span style='text-align:right;width:15px'><button type=\"button\" class=\"imm-edit-trigger\" "
                                        + "style=\"border:0;background:transparent;padding:0;cursor:pointer;\" "
                                        + "data-node-name=\"" + safeId + "\" data-col-name=\"" + SafeEncode.forHtmlAttribute(colName) + "\">"
                                        + "<img border=\"0\" src=\"img/edit.gif\" alt=\"Edit\" /></button></span>";
                                s += "</span>\n";

                                return s;
                            }
                        %>
                            <script language="javascript">
                                function submitScheduleMutation(method, index) {
                                    var form = document.getElementById('scheduleMutationForm');
                                    form.elements.namedItem('method').value = method;
                                    form.elements.namedItem('tblSet').value = index;
                                    form.submit();
                                }

                                function formSubmit(action) {
                                    document.forms[0].hdnAction.value = action;
                                    document.forms[0].submit();
                                }
                            </script>
                            <table>
                                <tr>
                                    <td><input type="hidden" name="hdnAction"/></td>
                                    <td><input type="button"
                                               value="<fmt:message key="global.btnSave"/>"
                                               onclick="formSubmit('Save');" style="width: 100px"/></td>
                                    <td><input type="button"
                                               value="<fmt:message key="encounter.immunization.Schedule.btnConf"/>"
                                               onclick="formSubmit('Configure');" style="width: 100px"/></td>
                                    <td><input type="button" value="Show All"
                                               onclick="formSubmit('ShowAll');" style="width: 100px"/></td>
                                    <td><input type="button"
                                               value="<fmt:message key="global.btnClose"/>"
                                               onclick="window.close();" style="width: 100px"/></td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                    <!----End new rows here-->
                </table>
            </form></td>
    </tr>
    <tr>
        <td class="MainTableBottomRowLeftColumn"></td>
        <td class="MainTableBottomRowRightColumn"></td>
    </tr>
</table>

<%-- Keep this separate from the save form: HTML does not permit nested forms. --%>
<form id="scheduleMutationForm" method="post" action="${pageContext.request.contextPath}/encounter/immunization/deleteSchedule" style="display:none">
    <input type="hidden" name="scheduleVersion" value="<%= currentSchedule.getId() %>"/>
    <input type="hidden" name="method"/>
    <input type="hidden" name="tblSet"/>
    <%-- The name the redisplayed schedule (this page) and the action read; it was demoNo (#4673). --%>
    <input type="hidden" name="demographic_no" value="<carlos:encode value='<%= demoNo %>' context="htmlAttribute"/>"/>
</form>
</body>
</html>
