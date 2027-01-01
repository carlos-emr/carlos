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
<security:oscarSec roleName="<%=roleName$%>" objectName="_billing" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_billing");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>




<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="java.util.*, io.github.carlos_emr.carlos.entities.*" %>
<%@ page import="io.github.carlos_emr.carlos.entities.WCB" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.ViewWcbForms2Action" %>

<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>

<%@taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<%
    String demographicNo = (String) request.getAttribute(ViewWcbForms2Action.PATIENT_ATTRIBUTE);
    String wcbid = request.getParameter("wcbid");
    String billingcode = request.getParameter("billingcode");

    // Pre-compute commonly used encoded values
    String encodedDemoNo = SafeEncode.forJavaScriptAttribute(SafeEncode.forUriComponent(StringUtils.noNull(demographicNo)));
    String encodedDemoNoJs = SafeEncode.forJavaScriptAttribute(StringUtils.noNull(demographicNo));
    String encodedProvNo = SafeEncode.forJavaScriptAttribute(SafeEncode.forUriComponent(StringUtils.noNull((String) session.getAttribute("user"))));
    String encodedBillingCode = SafeEncode.forJavaScriptAttribute(SafeEncode.forUriComponent(StringUtils.noNull(billingcode)));
    // This list is inserted into the bill form at <ctx>/billing, so its links name the full route (#4864).
    String encodedContextPath = SafeEncode.forJavaScriptAttribute(request.getContextPath());
    String encodedUserJs = SafeEncode.forJavaScriptAttribute(StringUtils.noNull((String) session.getAttribute("user")));
%>

<div>
    <div>
        <label> WCB Forms available to attach.</label> <a
            onclick="var billForm = document.BillingCreateBillingForm, physician = billForm && billForm.xml_provider ? billForm.xml_provider.value : ''; if (!physician || physician === 'none') { physician = '<%= encodedUserJs %>'; } popup(700,960,'<%= encodedContextPath %>/billing/CA/BC/viewformwcb?demographic_no=<%= encodedDemoNo %>&formId=0&provNo=' + encodeURIComponent(physician) + '&parentAjaxId=forms&hideToBill=true','<%= encodedDemoNoJs %>NEWWCB'); return false;"
            href="javascript:void(0);">New WCB Form</a> <br>
    </div>
    <table class="table table-striped table-sm">
        <tr bgcolor="#CCCCFF">
            <td>&nbsp;</td>
            <td>&nbsp;</td>
            <th>Date of Injury</th>
            <th>Created On</th>
            <th>Diagnosis</th>
            <th title="Verify Form Not Needed Errors">Verify FNN</th>
            <th title="Verify Form Needed Errors">Verify FN</th>
        </tr>
        <%
            BillingmasterDAO billingmasterDAO = (BillingmasterDAO) SpringUtils.getBean(BillingmasterDAO.class);
            List<WCB> l = billingmasterDAO.getWCBForms(demographicNo);
            if (l.isEmpty()) {
        %>
        <tr>
            <td colspan="7"><fmt:message key="oscar.billing.CA.BC.billingBC.wcb.noForms"/></td>
        </tr>
        <%
            }
            for (WCB wcb : l) {
                request.setAttribute("wcb", (Object) wcb);
        %>
        <tr>
            <td><input type="radio" name="WCBid" value="<%=wcb.getId()%>" <%=checked(wcbid, wcb.getId())%> /></td>
            <td><a href="javascript:void(0);"
                   onclick="checkifSet('<carlos:encode value='<%= StringUtils.noNull(wcb.getW_icd9()) %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= StringUtils.noNull(wcb.getW_feeitem()) %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= StringUtils.noNull(wcb.getW_extrafeeitem()) %>' context="javaScriptAttribute"/>');">Populate</a>
            </td>
            <td align="middle">
                <a onclick="popup(700,960,'<%= encodedContextPath %>/billing/CA/BC/viewformwcb?demographic_no=<%= encodedDemoNo %>&formId=<%=wcb.getId()%>&provNo=<%= encodedProvNo %>&parentAjaxId=forms&billingcode=<%= encodedBillingCode %>&hideToBill=true','<%= encodedDemoNoJs %>NEWWCB'); return false;"
                   href="javascript:void(0);"><fmt:formatDate pattern="yyyy-MM-dd" value="${wcb.w_doi}"/></a>

            </td>
            <td><fmt:formatDate pattern="yyyy-MM-dd HH:mm" value="${wcb.formCreated}"/></td>
            <td><carlos:encode value='<%= StringUtils.noNull(wcb.getW_diagnosis()) %>' context="html"/>&nbsp;</td>


            <%
                if (wcb.verifyFormNotNeeded() != null && wcb.verifyFormNotNeeded().size() > 0) {
                    List<String> errs = wcb.verifyFormNotNeeded();
            %>
            <td data-carlos-tooltip-header="To bill WCB without a form the following is needed" data-carlos-tooltip-body="<%for (String s : errs) { %><fmt:message key="<%=s%>" var="tooltipMessage"/><%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute((String) pageContext.getAttribute("tooltipMessage")) %>&#10;<%  }%>">
                    <%}else{%>
            <td>
                <%}%>

                <%=wcb.verifyFormNotNeeded().size()%>
            </td>


            <%
                if (wcb.verifyEverythingOnForm() != null && wcb.verifyEverythingOnForm().size() > 0) {
                    List<String> errs = wcb.verifyEverythingOnForm();
            %>
            <td data-carlos-tooltip-header="To bill WCB with a form the following is needed" data-carlos-tooltip-body="<%for (String s : errs) { %><fmt:message key="<%=s%>" var="tooltipMessage"/><%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute((String) pageContext.getAttribute("tooltipMessage")) %>&#10;<%  }%>">
                    <%}else{%>
            <td>
                <%}%>
                <%=wcb.verifyEverythingOnForm().size()%>
            </td>


        </tr>
        <%}%>
    </table>
</div>


<%!
    String checked(String s, int i) {
        if (s == null || s.isEmpty()) return "";
        try {
            int b = Integer.parseInt(s);
            if (b == i) {
                return "checked";
            }
        } catch (NumberFormatException e) {
            // wcbid parameter is not a valid integer -- default to unchecked
        }
        return "";
    }
%>
