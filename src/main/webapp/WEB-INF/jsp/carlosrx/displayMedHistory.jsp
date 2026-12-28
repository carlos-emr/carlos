<%--
    SPDX-License-Identifier: GPL-3.0-or-later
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
<security:oscarSec roleName="<%=roleName$%>" objectName="_rx" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_rx");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%@page import="java.util.*" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.util.RxUtil" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess" %>




<c:set var="ctx" value="${pageContext.request.contextPath}"/>

<%@page import="io.github.carlos_emr.carlos.utility.MiscUtils" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData" %>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <title>Medication history</title>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/carlosrx/styles.css">
<link rel="stylesheet" href="<%= request.getContextPath() %>/carlosrx/forms.css">
</head>
<body>
<%
    try {
        RxSessionBean bean = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "r");
        String randomId = request.getParameter("randomId");
        randomId = randomId != null ? randomId.trim() : null;
        boolean renderedHistory = false;
        if (bean != null && randomId != null && randomId.matches("\\d+")) {
            try {
                // A custom rename in another window advances the sequence without replacing
                // the card. Snapshot under the edit lock, then query outside that lock.
                RxPrescriptionData.Prescription rx;
                synchronized (bean) {
                    RxPrescriptionData.Prescription current = bean.getStashItem2(Integer.parseInt(randomId));
                    rx = current == null ? null : current.copyForCalculation();
                }
                String revision = request.getParameter("draftRevision");
                if (rx != null && revision != null && revision.equals(rx.getDraftRevision())
                        && Integer.toString(rx.getCalculationSequence()).equals(request.getParameter("calculationAck"))) {
                    // Resolve the heading and examples from one card in this request. A session-wide
                    // previous-instructions list can be overwritten by another tab for this patient.
                    String drugName = rx.getPrescribingName();
                    List<HashMap<String, String>> listMedHistory = RxUtil.getPreviousInstructions(rx,
                            bean.getDemographicNo(), LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo());
                    renderedHistory = true;
%>

<button type="button" class="rx-link"
   onclick="parent.mb.hide();"><img
        src="${carlos:forHtmlAttribute(ctx)}/images/close.png" border="0" alt="Close" TITLE="Close"
        style="position: absolute; top: 0.5em; right: 0.5em; "></button>
<br/><br/>
<table class="mhTable">
    <tr>
        <th colspan="3"
            style="text-align: center; font-style:normal;font-weight:bold;margin:0;font-family:sans-serif;font-size:80%"><carlos:encode value='<%= drugName %>' context="html"/> Rx
            Examples
        </th>
    </tr>
    <tr>
        <td style="text-align: center">Instruction</td>
        <td style="text-align: center">Special Instruction</td>
    </tr>
    <%
        int i = 0;
        // Rows rendered, NOT entries iterated: an entry whose instruction and special
        // instruction are both blank renders no row at all, so a list of those would
        // leave a header with nothing under it -- which is "the modal shows nothing"
        // from where the prescriber sits.
        int renderedRows = 0;
        for (HashMap<String, String> hm : listMedHistory) {
            String ins = hm.get("instruction");
            String specIns = hm.get("special_instruction");
            Boolean instructionExist = false;
            Boolean specialInstructionExist = false;
            if (ins != null && !ins.equalsIgnoreCase("null") && ins.trim().length() > 0) {
                instructionExist = true;
            }
            if (specIns != null && !specIns.equalsIgnoreCase("null") && specIns.trim().length() > 0) {
                specialInstructionExist = true;
            }
    %>
    <%if (instructionExist && specialInstructionExist) {%>
    <tr>
        <td><button type="button" class="rx-link" id="mhInst_<%=i%>"
                                     onclick="parent.addInstruction(this.textContent,'<carlos:encode value='<%= randomId %>' context="javaScriptAttribute"/>');parent.addSpecialInstruction(document.getElementById('mhSpecInst_<%=i%>').textContent,'<carlos:encode value='<%= randomId %>' context="javaScriptAttribute"/>');parent.mb.hide();"><carlos:encode value='<%= ins %>' context="html"/></button></td>
        <td><button type="button" class="rx-link" id="mhSpecInst_<%=i%>"
                                     onclick="parent.addSpecialInstruction(this.textContent,'<carlos:encode value='<%= randomId %>' context="javaScriptAttribute"/>');parent.mb.hide();"><carlos:encode value='<%= specIns %>' context="html"/></button></td>
    </tr>
    <%} else if (instructionExist && !specialInstructionExist) {%>
    <tr>
        <td><button type="button" class="rx-link"
                                     onclick="parent.addInstruction(this.textContent,'<carlos:encode value='<%= randomId %>' context="javaScriptAttribute"/>');parent.mb.hide();"><carlos:encode value='<%= ins %>' context="html"/></button></td>
        <td>&nbsp;</td>
    </tr>
    <%} else if (!instructionExist && specialInstructionExist) {%>
    <tr>
        <td>&nbsp;</td>
        <td><button type="button" class="rx-link"
                                     onclick="parent.addSpecialInstruction(this.textContent,'<carlos:encode value='<%= randomId %>' context="javaScriptAttribute"/>');parent.mb.hide();"><carlos:encode value='<%= specIns %>' context="html"/></button></td>
    </tr>
    <%}%>
    <%
                    if (instructionExist || specialInstructionExist) {
                        renderedRows++;
                    }
                    i++;
                }
                if (renderedRows == 0) {
    %>
    <tr>
        <td colspan="2"
            style="text-align: center; font-style:normal;font-family:sans-serif;font-size:80%;padding:0.75em;">
            No previous instructions recorded for this medication.
        </td>
    </tr>
    <%
                }
    %>
</table>
    <%
                } // end if (rx != null)
            } catch (NumberFormatException ignored) {
                // Out-of-range digit strings render the empty state below.
            }
        } // end if (bean != null && randomId != null && randomId.matches("\\d+"))

        if (!renderedHistory) {
    %>
<button type="button" class="rx-link"
   onclick="parent.mb.hide();"><img
        src="${carlos:forHtmlAttribute(ctx)}/images/close.png" border="0" alt="Close" TITLE="Close"
        style="position: absolute; top: 0.5em; right: 0.5em; "></button>
<br/><br/>
<div class="mhTable" style="font-style:normal;font-family:sans-serif;font-size:80%;padding:1em;">
    Medication history is unavailable.
</div>
    <%
        }
        } catch (Exception e) {
            MiscUtils.getLogger().error("Medication history unavailable ({})", e.getClass().getSimpleName());
            response.setStatus(500);
    %>
    <div role="alert">Medication history is unavailable.</div>
    <button type="button" class="rx-link" onclick="parent.mb.hide();">Close</button>
    <%
        }
    %>
</body>
</html>
