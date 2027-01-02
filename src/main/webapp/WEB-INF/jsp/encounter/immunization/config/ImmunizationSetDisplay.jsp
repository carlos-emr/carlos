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
<%@ page import="org.w3c.dom.*, io.github.carlos_emr.carlos.util.*" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.immunization.config.data.EctImmImmunizationSetData" %>
<%@ page import="io.github.carlos_emr.carlos.util.UtilXML" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>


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
    String setId = (String) request.getAttribute("setId");
    if (ScreenInput.positiveId(setId) == null) {
        ScreenInput.badRequest(response, out, "An immunization setId is required.");
        return;
    }
%>

<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title><fmt:message key="encounter.immunization.config.immunizationSetDisplay.title"/>
        </title>
        <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>

        <script language="javascript">
            function edit(nodeName) {
                window.open('<%= request.getContextPath() %>/encounter/immunization/ViewScheduleEdit?node=' + encodeURIComponent(nodeName));
            }

            function returnEdit(nodeName, givenDate, refusedDate, lot, provider, comments) {
                var frm = document.forms[0];

                var label;
                if (givenDate != null) {
                    label = givenDate;
                } else {
                    if (refusedDate != null) {
                        label = "Refused";
                    }
                }

                document.getElementById(nodeName + '_label').textContent = label;

                var setField = function (suffix, val) {
                    var el = (frm && frm.elements && frm.elements[nodeName + suffix])
                        || document.getElementById(nodeName + suffix);
                    if (el) el.value = val;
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
                    edit(btn.getAttribute('data-node-name') || '');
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
                } else {
                    tbl.style.display = 'none';
                }
            }

        </script>

    </head>
    <body onload="window.focus();">

    <form name="schedule">
        <%
            EctImmImmunizationSetData setData = new EctImmImmunizationSetData();
            String xmlString = setData.getSetXMLDoc(setId);

            if (xmlString == null || xmlString.isBlank()) {
                ScreenInput.badRequest(response, out, "Select an existing immunization set.");
                return;
            }
            Document xmlDoc = UtilXML.parseXML(xmlString);
            Element set = xmlDoc.getDocumentElement();
            String setNamed = set.getAttribute("name");

            int i = 0;
        %>
        <h1><fmt:message key="encounter.immunization.config.immunizationSetDisplay.msgSet"/>:
            <carlos:encode value='<%= setNamed %>' context="html"/>
        </h1>
        <table cellpadding=2 cellspacing=0 border="2px" rules="all"
               id="tblSet<%=i%>" style="margin-bottom: 10px">
            <%
                int colCount = -1;

                if (set.getAttribute("headers").equalsIgnoreCase("true")) {
            %>
            <tr>
                <td class="head">&nbsp;</td>
                <%

                    Element columnList = (Element) set.getElementsByTagName("columnList").item(0);
                    NodeList columns = columnList.getElementsByTagName("column");

                    for (int j = 0; j < columns.getLength(); j++) {
                        Element column = (Element) columns.item(j);

                %>
                <td class="head"><carlos:encode value='<%= column.getAttribute("name") %>' context="html"/>&nbsp;</td>
                <%

                        colCount = j + 2;
                    }

                %>
                <td class="head">Comments</td>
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
                <td class="head" id="<%=s%>"><%=genText(s)%>
                </td>
                        <%
        }else{
            %>

            <tr>
                <td class="head"><carlos:encode value='<%= sName %>' context="html"/>
                </td>
                <%
                    }

                    if (colCount > 0) {
                        int n = 0;
                        NodeList cells = row.getElementsByTagName("cell");
                        for (int k = 1; k < colCount; k++) {
                            Element cell = (Element) cells.item(n);
                            if (cell != null) {
                                if (String.valueOf(k).equals(cell.getAttribute("index"))) {
                                    String s = "tdSet" + i + "_Row" + j + "_Col" + k;
                %>
                <td id="<%=s%>"><%= genCell(s, cell)%>
                </td>
                <%
                    n++;
                } else {
                %>
                <td class="grey">&nbsp;</td>
                <%
                    }
                } else {
                %>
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
                <td id="<%=s%>"><%= genCell(s, cell)%>
                </td>
                <%
                } else {
                %>
                <td class="grey">&nbsp;</td>
                <%
                            }
                        }
                    }

                    String s = "tdSet" + i + "_Row" + j + "_comments";

                %>
                <td id="<%=s%>"><%= genText(s)%>
                </td>
                <%


                %>
            </tr>
            <%
                }

            %>
        </table>
        <%


        %> <%!
        String genText(String id) {
            String s = "<span style='width:100%'>";

            //  s += "<input type=text style='width:100%;' id='" + id + "_text'></input>";
            s += "&nbsp;";
            s += "</span>";

            return s;
        }

        String genCell(String id, Element cell) {
            String safeId = SafeEncode.forHtmlAttribute(id);
            String s = "<span style='width:100%'>";

            String givenDate = cell.getAttribute("givenDate");
            String refusedDate = cell.getAttribute("refusedDate");
            String lot = cell.getAttribute("lot");
            // A schedule saved before a namespace rename has "provider"; one saved during it has "providers".
            String provider = cell.getAttribute("providers").isEmpty() ? cell.getAttribute("provider") : cell.getAttribute("providers");
            String comments = cell.getAttribute("comments");

            s += "<input type=\"hidden\" id=\"" + safeId + "_givenDate\" name=\"" + safeId + "_givenDate\" value=\""
                    + SafeEncode.forHtmlAttribute(givenDate) + "\" />"
                    + "<input type=\"hidden\" id=\"" + safeId + "_refusedDate\" name=\"" + safeId + "_refusedDate\" value=\""
                    + SafeEncode.forHtmlAttribute(refusedDate) + "\" />"
                    + "<input type=\"hidden\" id=\"" + safeId + "_lot\" name=\"" + safeId + "_lot\" value=\""
                    + SafeEncode.forHtmlAttribute(lot) + "\" />"
                    + "<input type=\"hidden\" id=\"" + safeId + "_provider\" name=\"" + safeId + "_provider\" value=\""
                    + SafeEncode.forHtmlAttribute(provider) + "\" />"
                    + "<input type=\"hidden\" id=\"" + safeId + "_comments\" name=\"" + safeId + "_comments\" value=\""
                    + SafeEncode.forHtmlAttribute(comments) + "\" />";

            s += "<span id=\"" + safeId + "_label\">";
            if (givenDate.length() > 0) {
                s += SafeEncode.forHtmlContent(givenDate);
            } else {
                if (refusedDate.length() > 0) {
                    s += "Refused";
                }
            }
            s += "</span>";

            s += "<span style='width:100%; text-align:right'><button type=\"button\" class=\"imm-edit-trigger\" "
                    + "style=\"border:0;background:transparent;padding:0;cursor:pointer;\" "
                    + "data-node-name=\"" + safeId + "\"><img border=\"0\" src=\"../img/edit.gif\" alt=\"Edit\" /></button></span>";

            s += "</span>";

            return s;
        }


    %> <%/*++++++++++++++++++++++++++++++++++++++++++++++++++++++++++++++++++++++++++++++++++++++++++++++++++++++*/%>
    </form>

    </body>
</html>
