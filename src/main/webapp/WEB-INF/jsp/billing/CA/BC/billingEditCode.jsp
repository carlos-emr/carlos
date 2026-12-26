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
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin.billing,_admin" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin&type=_admin.billing");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>

<%@ page import="java.util.*" %>
<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.util.ConversionUtils" %>

<html>

    <%@ page
            import="io.github.carlos_emr.carlos.commn.dao.BillingServiceDao,io.github.carlos_emr.carlos.utility.SpringUtils,io.github.carlos_emr.carlos.commn.model.*" %>
    <%@ page import="io.github.carlos_emr.carlos.commn.model.BillingService" %>
    <%BillingServiceDao billingServiceDao = (BillingServiceDao) SpringUtils.getBean(BillingServiceDao.class); %>

    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/javascript/carlos-ajax.js"></script>
        <title>Edit Billing Code</title>
        <link rel="stylesheet" type="text/css"
              href="<%= request.getContextPath() %>/encounter/encounterStyles.css">
        <script type="text/javascript">
            function setValues() {

            }


        </script>

        <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>
    </head>

    <body class="BodyStyle" vlink="#0000FF" onLoad="setValues()">
    <!--  -->
    <table class="MainTable" id="scrollNumber1" name="encounterTable">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn">billing</td>
            <td class="MainTableTopRowRightColumn">


                <table class="TopStatusBar">
                    <tr>
                        <td>Edit Billing Code <carlos:encode value='<%= StringUtils.noNull(request.getParameter("code")) %>' context="html"/> -- <carlos:encode value='<%= StringUtils.noNull(request.getParameter("desc")) %>' context="html"/>
                        </td>
                        <td>&nbsp;</td>
                        <td style="text-align: right">
                            <a href="javascript:popupStart(300,400,'<%=request.getContextPath()%>/encounter/ViewHelp')"><fmt:message key="global.help"/></a> |
                            <a href="<%=request.getContextPath()%>/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a>
                            |
                            <a href="<%=request.getContextPath()%>/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td class="MainTableLeftColumn" valign="top">&nbsp; &nbsp;</td>
            <td class="MainTableRightColumn">
                <table border="1" width="600px">
                    <tr>
                        <th colspan="5"><carlos:encode value='<%= StringUtils.noNull(request.getParameter("code")) %>' context="html"/> -- <carlos:encode value='<%= StringUtils.noNull(request.getParameter("desc")) %>' context="html"/>
                        </th>
                    </tr>
                    <tr>
                        <th>#</th>
                            <%-- th></th --%>
                        <th>Value</th>
                        <th>Billing Service Date</th>
                        <th>Termination Date</th>
                        <th>&nbsp;</th>
                    </tr>
                    <%
                        List<BillingService> bills = billingServiceDao.findBillingCodesByCode(request.getParameter("code"), "BC");
                        int i = 0;
                        for (BillingService bs : bills) {
                            i++;
                            // A missing date (a code added before Add stored an end date) shows, and posts back, as empty.
                            String serviceDate = ConversionUtils.toDateString(bs.getBillingserviceDate());
                            String terminationDate = ConversionUtils.toDateString(bs.getTerminationDate());
                    %>
                    <tr>

                        <td><carlos:encode value='<%= String.valueOf(bs.getBillingserviceNo()) %>' context="html"/>
                            <input type="hidden" name="id<%=i%>" id="id<%=i%>" value="<carlos:encode value='<%= String.valueOf(bs.getBillingserviceNo()) %>' context="htmlAttribute"/>"/>
                        </td>
                            <%-- td><%=bs.getDescription()%></td --%>
                        <td><span id="val<%=i%>"><carlos:encode value='<%= bs.getValue() %>' context="html"/></span>
                            <input type="text" name="value" id="ival<%=i%>" value="<carlos:encode value='<%= bs.getValue() %>' context="htmlAttribute"/>"
                                   style="display:none;"/>
                        </td>
                        <td><span id="billservice<%=i%>"><carlos:encode value='<%= serviceDate %>' context="html"/></span>
                            <input type="text" name="billservice" id="ibillservice<%=i%>"
                                   value="<carlos:encode value='<%= serviceDate %>' context="htmlAttribute"/>" style="display:none;"/>
                        </td>
                        <td><span id="termdate<%=i%>"><carlos:encode value='<%= terminationDate %>' context="html"/></span>
                            <input type="text" name="termdate" id="itermdate<%=i%>" value="<carlos:encode value='<%= terminationDate %>' context="htmlAttribute"/>"
                                   style="display:none;"/>
                        </td>
                        <td><a id="edit<%=i%>" href="javascript: void(0);"
                               onclick="editCode('<%=i%>','<carlos:encode value='<%= String.valueOf(bs.getBillingserviceNo()) %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= bs.getValue() %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= serviceDate %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= terminationDate %>' context="javaScriptAttribute"/>');">edit</a>
                            <a id="save<%=i%>" style="display:none;" href="javascript: void(0);"
                               onclick="saveCode('<%=i%>','<carlos:encode value='<%= String.valueOf(bs.getBillingserviceNo()) %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= bs.getValue() %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= serviceDate %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= terminationDate %>' context="javaScriptAttribute"/>');">save</a>
                            <span id="working<%=i%>" style="display:none;">...</span>
                        </td>
                    </tr>
                    <%}%>
                </table>


                <form action="${pageContext.request.contextPath}/billing/CA/BC/billingEditCode" method="post">
                    <input type="hidden" name="whereTo" value="<carlos:encode value='<%= StringUtils.noNull(request.getParameter("whereTo")) %>' context="htmlAttribute"/>"/>
                    <input type="hidden" name="method" value="returnToSearch"/>
                    <input type="submit" name="submit" value="Back"/>
                </form>


                <script type="text/javascript">
                    function editCode(id, billingserviceNo, Value, BillingserviceDate, TerminationDate) {
                        document.getElementById('val' + id).style.display = 'none';
                        document.getElementById('ival' + id).style.display = '';
                        document.getElementById('billservice' + id).style.display = 'none';
                        document.getElementById('ibillservice' + id).style.display = '';
                        document.getElementById('termdate' + id).style.display = 'none';
                        document.getElementById('itermdate' + id).style.display = '';
                        document.getElementById('edit' + id).style.display = 'none';
                        document.getElementById('save' + id).style.display = '';

                    }


                    // The save answers each date as the epoch milliseconds of its midnight on the server, or null for a
                    // code with no end date. Read it in UTC: in the browser's own zone, a browser west of a UTC server
                    // would show the day before (right for any server at or west of UTC, which covers Canada).
                    function shownDate(value) {
                        if (value === null || value === undefined || value === '') {
                            return '';
                        }
                        if (typeof value === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(value)) {
                            return value;
                        }
                        var d = new Date(typeof value === 'object' ? value.time : value);
                        if (isNaN(d.getTime())) {
                            return '';
                        }
                        return d.getUTCFullYear() + '-' + String(d.getUTCMonth() + 1).padStart(2, '0') + '-' + String(d.getUTCDate()).padStart(2, '0');
                    }

                    function saveCode(id, billingserviceNo, Value, BillingserviceDate, TerminationDate) {
                        var url = ('billingEditCode?method=ajaxCodeUpdate');
                        document.getElementById('save' + id).style.display = 'none';
                        document.getElementById('working' + id).style.display = '';

                        function restoreSaveButton() {
                            document.getElementById('working' + id).style.display = 'none';
                            document.getElementById('save' + id).style.display = '';
                        }

                        var ran_number = Math.round(Math.random() * 1000000);
                        var params = {
                            codeId: document.getElementById('id' + id).value,
                            id: id,
                            val: document.getElementById('ival' + id).value,
                            billService: document.getElementById('ibillservice' + id).value,
                            termDate: document.getElementById('itermdate' + id).value,
                            rand: ran_number
                        };
                        CarlosAjax.request(url, {
                            method: 'post', parameters: params,
                            onSuccess: function (transport) {
                                var data;
                                try {
                                    data = JSON.parse(transport.responseText);
                                } catch (e) {
                                    restoreSaveButton();
                                    alert('Unable to save billing code. Please verify the values and try again.');
                                    return;
                                }
                                if (!data || data.id == null) {
                                    restoreSaveButton();
                                    alert('Unable to save billing code. Please verify the values and try again.');
                                    return;
                                }
                                var rowId = data.id;
                                document.getElementById('val' + rowId).textContent = data.value;
                                document.getElementById('billservice' + rowId).textContent = shownDate(data.billingserviceDate);
                                document.getElementById('termdate' + rowId).textContent = shownDate(data.terminationDate);
                                document.getElementById('val' + rowId).style.display = '';
                                document.getElementById('ival' + rowId).style.display = 'none';
                                document.getElementById('billservice' + rowId).style.display = '';
                                document.getElementById('ibillservice' + rowId).style.display = 'none';
                                document.getElementById('termdate' + rowId).style.display = '';
                                document.getElementById('itermdate' + rowId).style.display = 'none';
                                document.getElementById('edit' + rowId).style.display = '';
                                document.getElementById('working' + rowId).style.display = 'none';
                            },
                            onFailure: function (transport) {
                                restoreSaveButton();
                                // A refused price is answered with its reason; any other failure has none to show.
                                var reason;
                                try {
                                    reason = JSON.parse(transport.responseText).error;
                                } catch (e) {
                                    reason = null;
                                }
                                alert(reason || 'Unable to save billing code. Please verify the values and try again.');
                            }
                        });


                    }


                </script>

            </td>
        </tr>
        <tr>
            <td class="MainTableBottomRowLeftColumn"></td>
            <td class="MainTableBottomRowRightColumn"></td>
        </tr>
    </table>
    </body>
</html>
