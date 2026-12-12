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

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_demographic" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_demographic");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>


<%@page import="io.github.carlos_emr.carlos.integration.mchcv.HCMagneticStripe" %>
<%@page import="io.github.carlos_emr.carlos.integration.mchcv.HCValidationResult" %>

<!doctype html>
<html lang="${pageContext.request.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <title><fmt:message key="demographic.demographicswipe.title"/></title>
    <link rel="stylesheet" href="<%= request.getContextPath() %>/web.css"/>
    <fmt:message key="demographic.demographicswipe.confirmReplace" var="replaceMessage"/>
    <fmt:message key="demographic.demographicswipe.cannotApply" var="cannotApply"/>
    <script>
        function Attach(lname, fname, hin, yob, mob, dob, vercode, sex, effyear, effmonth, effdate, endyear, endmonth, enddate) {
            // A stale popup must never copy a card into a different registration or chart.
            const owner = window.opener;
            const form = owner && !owner.closed && owner.demographicSwipePopup === window
                && (owner.document.forms.adddemographic || owner.document.forms.updatedelete);
            const adding = form && form.name === 'adddemographic';
            const fields = {
                last_name: lname, first_name: fname, hin, ver: vercode, sex,
                year_of_birth: yob, month_of_birth: mob, date_of_birth: dob,
                [adding ? 'inputDOB' : 'dob']: [yob, mob, dob].join('-'),
                eff_date_year: effyear, eff_date_month: effmonth, eff_date_date: effdate,
                hc_renew_date_year: endyear, hc_renew_date_month: endmonth, hc_renew_date_date: enddate
            };
            if (adding) {
                fields.eff_date = [effyear, effmonth, effdate].join('-');
                fields.hc_renew_date = [endyear, endmonth, enddate].join('-');
            }
            // Validate every target before assigning anything. Save rebuilds the hidden
            // date parts from the visible dates, so the two representations must agree.
            if (!form || Object.keys(fields).some(name => !form.elements.namedItem(name)
                    || form.elements.namedItem(name).disabled)) {
                alert('<carlos:encode value="${cannotApply}" context="javaScriptBlock"/>');
                return;
            }
            if (!adding && !confirm('<carlos:encode value="${replaceMessage}" context="javaScriptBlock"/>')) return;
            for (const [name, value] of Object.entries(fields)) {
                form.elements.namedItem(name).value = value;
            }
            window.close();
        }
    </script>
</head>


<body>
<main>
<span hidden id="card-year"><fmt:message key="global.year"/></span>
<span hidden id="card-month"><fmt:message key="admin.jobs.month"/></span>
<span hidden id="card-day"><fmt:message key="global.day"/></span>
<table role="presentation" border="0" cellspacing="0" cellpadding="0" width="100%">
    <tr bgcolor="#486ebd">
        <th align=CENTER NOWRAP><font face="Helvetica" color="#FFFFFF"><fmt:message key="demographic.demographicswipe.heading"/></font></th>
    </tr>
</table>
<table role="presentation" BORDER="0" CELLPADDING="1" CELLSPACING="0" WIDTH="100%"
       BGCOLOR="#C4D9E7">
    <%
        HCMagneticStripe hcMagneticStripe = (HCMagneticStripe) request.getAttribute("hcMagneticStripe");
        HCValidationResult validationResult = (HCValidationResult) request.getAttribute("validationResult");

        String responseCode = validationResult.getResponseCode();
        String responseDescription = validationResult.getResponseDescription();
        String responseAction = validationResult.getResponseAction();

        String firstName = validationResult.getFirstName();
        if (firstName == null) {
            firstName = hcMagneticStripe.getFirstName();
        }
        if (firstName != null) {
            firstName = firstName.toUpperCase();
        }

        String lastName = validationResult.getLastName();
        if (lastName == null) {
            lastName = hcMagneticStripe.getLastName();
        }
        if (lastName != null) {
            lastName = lastName.toUpperCase();
        }

        String birthDate = validationResult.getBirthDate();
        if (birthDate == null) {
            birthDate = hcMagneticStripe.getBirthDate();
        }

        String dobyear = birthDate.substring(0, 4);
        String dobmonth = birthDate.substring(4, 6);
        String dobdate = birthDate.substring(6, 8);

        String expiryDate = validationResult.getExpiryDate();
        if (expiryDate == null) {
            expiryDate = hcMagneticStripe.getExpiryDate();
        }

        String endyear = expiryDate.substring(0, 4);
        String endmonth = expiryDate.substring(4, 6);
        String enddate = expiryDate.substring(6, 8);

        String issueDate = validationResult.getIssueDate();
        if (issueDate == null) {
            issueDate = hcMagneticStripe.getIssueDate();
        }
        String effyear = issueDate.substring(0, 4);
        String effmonth = issueDate.substring(4, 6);
        String effdate = issueDate.substring(6, 8);

        String gender = validationResult.getGender();
        if (gender == null) {
            gender = hcMagneticStripe.getSex();
        }

        String healthNumber = hcMagneticStripe.getHealthNumber();
        String cardVersion = hcMagneticStripe.getCardVersion() != null
                ? hcMagneticStripe.getCardVersion().toUpperCase()
                : "";
    %>

    <tr>
        <td align="left"><font size="-1"><b><fmt:message key="demographic.demographicswipe.validationResult"/> </b></font></td>
        <td style="font-size: smaller;"><carlos:encode value='<%= responseDescription %>' context="html"/></td>
    </tr>
    <tr>
        <td align="left"><font size="-1"><b><fmt:message key="demographic.demographicswipe.responseAction"/> </b></font></td>
        <td style="font-size: smaller;">(<carlos:encode value='<%= responseCode %>' context="html"/>) <carlos:encode value='<%= responseAction %>' context="html"/></td>
    </tr>

    <tr>
        <td align="right"><b id="card-last_name"><fmt:message key="demographic.demographicswipe.lastName"/> </b></td>
        <td align="left"><input type="text" readonly name="last_name" aria-labelledby="card-last_name"
                                value="<carlos:encode value='<%= lastName %>' context="htmlAttribute"/>"></td>
        <td align="right"><b id="card-first_name"><fmt:message key="demographic.demographicswipe.firstName"/> </b></td>
        <td align="left"><input type="text" readonly name="first_name" aria-labelledby="card-first_name"
                                value="<carlos:encode value='<%= firstName %>' context="htmlAttribute"/>"></td>
    </tr>
    <tr valign="top">
        <td align="right"><b id="card-dob"><fmt:message key="demographic.demographiceditdemographic.formDOB"/></b><font size="-2">(yyyy-mm-dd)</font><b>:</b>
        </td>
        <td align="left">
            <table role="presentation" border="0" cellpadding="0" cellspacing="0">
                <tr>
                    <td><input type="text" readonly name="year_of_birth" aria-labelledby="card-dob card-year"
                               value="<carlos:encode value='<%= dobyear %>' context="htmlAttribute"/>" size="4" maxlength="4"></td>
                    <td>-</td>
                    <td><input type="text" readonly name="month_of_birth" aria-labelledby="card-dob card-month"
                               value="<carlos:encode value='<%= dobmonth %>' context="htmlAttribute"/>" size="2" maxlength="2"></td>
                    <td>-</td>
                    <td><input type="text" readonly name="date_of_birth" aria-labelledby="card-dob card-day"
                               value="<carlos:encode value='<%= dobdate %>' context="htmlAttribute"/>" size="2" maxlength="2"></td>
                </tr>
            </table>
        </td>
        <td style="text-align: right;"><label for="sex"><b><fmt:message key="demographic.patient.context.sex"/></b></label></td>
        <td style="text-align: left;"><input type="text" readonly id="sex" name="sex" value="<carlos:encode value='<%= gender %>' context="htmlAttribute"/>">
        </td>
    </tr>
    <tr valign="top">
        <td style="text-align: right;"><label for="hin"><b><fmt:message key="demographic.demographicswipe.hin"/> </b></label></td>
        <td style="text-align: left;"><input type="text" readonly id="hin" name="hin" value="<carlos:encode value='<%= healthNumber %>' context="htmlAttribute"/>"></td>
        <td align="right"><b id="card-ver"><fmt:message key="demographic.demographiceditdemographic.formVer"/></b></td>
        <td align="left"><input type="text" readonly name="ver" aria-labelledby="card-ver"
                                value="<carlos:encode value='<%= cardVersion %>' context="htmlAttribute"/>"></td>
    </tr>
    <tr valign="top">
        <td align="right"><b id="card-eff_date"><fmt:message key="demographic.demographicswipe.effDate"/></b></td>
        <td align="left">
            <table role="presentation" border="0" cellpadding="0" cellspacing="0">
                <tr>
                    <td><input type="text" readonly name="eff_date_year" aria-labelledby="card-eff_date card-year"
                               value="<carlos:encode value='<%= effyear %>' context="htmlAttribute"/>" size="4" maxlength="4"></td>
                    <td>-</td>
                    <td><input type="text" readonly name="eff_date_month" aria-labelledby="card-eff_date card-month"
                               value="<carlos:encode value='<%= effmonth %>' context="htmlAttribute"/>" size="2" maxlength="2"></td>
                    <td>-</td>
                    <td><input type="text" readonly name="eff_date_date" aria-labelledby="card-eff_date card-day"
                               value="<carlos:encode value='<%= effdate %>' context="htmlAttribute"/>" size="2" maxlength="2"></td>
                </tr>
            </table>
        </td>
        <td align="right"><b id="card-end_date"><fmt:message key="demographic.demographicswipe.renewDate"/></b></td>
        <td align="left">
            <table role="presentation" border="0" cellpadding="0" cellspacing="0">
                <tr>
                    <td><input type="text" readonly name="end_date_year" aria-labelledby="card-end_date card-year"
                               value="<carlos:encode value='<%= endyear %>' context="htmlAttribute"/>" size="4" maxlength="4"></td>
                    <td>-</td>
                    <td><input type="text" readonly name="end_date_month" aria-labelledby="card-end_date card-month"
                               value="<carlos:encode value='<%= endmonth %>' context="htmlAttribute"/>" size="2" maxlength="2"></td>
                    <td>-</td>
                    <td><input type="text" readonly name="end_date_date" aria-labelledby="card-end_date card-day"
                               value="<carlos:encode value='<%= enddate %>' context="htmlAttribute"/>" size="2" maxlength="2"></td>
                </tr>
            </table>
        </td>

    </tr>

</table>

<br>
<br>
<form><input type="button" name="Button1" value="<fmt:message key='demographic.demographicswipe.confirm'/>"
             onclick="javascript:Attach('<carlos:encode value='<%= lastName %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= firstName %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= healthNumber %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= dobyear %>' context="javaScriptAttribute"/>'
                     ,'<carlos:encode value='<%= dobmonth %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= dobdate %>' context="javaScriptAttribute"/>', '<carlos:encode value='<%= cardVersion %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= gender %>' context="javaScriptAttribute"/>', '<carlos:encode value='<%= effyear %>' context="javaScriptAttribute"/>', '<carlos:encode value='<%= effmonth %>' context="javaScriptAttribute"/>', '<carlos:encode value='<%= effdate %>' context="javaScriptAttribute"/>'
                     , '<carlos:encode value='<%= endyear %>' context="javaScriptAttribute"/>', '<carlos:encode value='<%= endmonth %>' context="javaScriptAttribute"/>', '<carlos:encode value='<%= enddate %>' context="javaScriptAttribute"/>');"><input
        type="button" name="Button" value="<fmt:message key='demographic.demographicswipe.cancel'/>" onclick=self.close();>
</form>
</main>
</body>
</html>
