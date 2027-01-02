<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.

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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  Purpose: Supports updateINRbilling in the Ontario billing workflow.
  Expected request model data includes: inrUpdateModel.
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%--
    updateINRbilling.jsp

    Purpose:
        HTML form for editing a single INR billing row's service code and
        diagnostic code, or removes it. Posts to DbUpdateINRbilling or
        DbDeleteINRbilling.

    Data binding:
        All dynamic values come from request attribute `inrUpdateModel`
        (an InrBillingUpdateViewModel).

    @since 2026-04-26
--%>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/ON/inr/updateINRbilling.js" defer="defer"/>
    <title>UPDATE INR BILLING</title>
    <carlos:stylesheet href="/web.css"/>
</head>

<body topmargin="0" leftmargin="0" rightmargin="0">
<div data-start="billing.inrUpdate.focus"></div>
<table border="0" cellspacing="0" cellpadding="0" width="100%">
    <tr bgcolor="#486ebd">
        <th align=CENTER NOWRAP><font face="Helvetica" color="#FFFFFF">UPDATE
            INR BILLING</font></th>
    </tr>
</table>

<table BORDER="0" CELLPADDING="1" CELLSPACING="0" WIDTH="100%"
       BGCOLOR="#C4D9E7">
    <FORM NAME="serviceform" ACTION="${pageContext.request.contextPath}/billing/CA/ON/inr/DbUpdateINRbilling" METHOD="POST">
        <tr valign="top">
            <td rowspan="2" ALIGN="right" valign="middle">
                <div align="center">
                    <p>&nbsp;</p>
                    <table width="80%" border="1" cellspacing="0" cellpadding="0">
                        <tr>
                            <td colspan="3"><font
                                    face="Verdana, Arial, Helvetica, sans-serif" size="1"></font></td>
                        </tr>
                        <tr>
                            <td width="29%"><font face="Arial, Helvetica, sans-serif"
                                                  color="#000000" size="1">Demographic Name </font></td>
                            <td width="50%"><font
                                    face="Verdana, Arial, Helvetica, sans-serif" size="1"> <input
                                    type="hidden" name="demono" value="<carlos:encode value='${inrUpdateModel.demoNo}' context='htmlAttribute'/>" size="20">
                                <input type="hidden" name="billinginr_no" value="<carlos:encode value='${inrUpdateModel.billingInrNo}' context='htmlAttribute'/>">
                                <input type="text" name="demo_name" value="<carlos:encode value='${inrUpdateModel.demoName}' context='htmlAttribute'/>"
                                       size="20" readonly> </font></td>
                            <td rowspan="9" width="21%" valign="middle">
                                <p><br>
                                </p>
                            </td>
                        </tr>
                        <tr>
                            <td width="29%"><font size="1"
                                                  face="Arial, Helvetica, sans-serif">Demographic HIN</font></td>
                            <td width="50%"><input type="text" name="demo_hin"
                                                   value="<carlos:encode value='${inrUpdateModel.demoHin}' context='htmlAttribute'/>" size="20" readonly></td>
                        </tr>
                        <tr>
                            <td width="29%"><font size="1"
                                                  face="Arial, Helvetica, sans-serif">Demographic DOB</font></td>
                            <td width="50%"><input type="text" name="demo_dob"
                                                   value="<carlos:encode value='${inrUpdateModel.demoDob}' context='htmlAttribute'/>" size="20" readonly></td>
                        </tr>
                        <tr>
                            <td width="29%"><font face="Arial, Helvetica, sans-serif"
                                                  color="#000000" size="1">Service Code </font></td>
                            <td width="50%"><font
                                    face="Verdana, Arial, Helvetica, sans-serif" size="1"> <input
                                    type="text" name="service_code" size="10"
                                    value="<carlos:encode value='${inrUpdateModel.serviceCode}' context='htmlAttribute'/>"> <input
                                    type="hidden" name="service_unit" value="1"> </font></td>
                        </tr>
                        <tr>
                            <td width="29%"><font size="1"
                                                  face="Arial, Helvetica, sans-serif">Diagnostic Code</font></td>
                            <td width="50%"><input type="text" name="diag_code" size="20"
                                                   value="<carlos:encode value='${inrUpdateModel.dxCode}' context='htmlAttribute'/>"></td>
                        </tr>
                        <tr>
                            <td width="29%"><font
                                    face="Verdana, Arial, Helvetica, sans-serif" color="#0000FF"
                                    size="1"><b><i> <input type="SUBMIT" value="update"> </i></b></font></td>
                            <td width="50%"><font
                                    face="Verdana, Arial, Helvetica, sans-serif" size="1"> <input
                                    type="SUBMIT" value="delete"
                                    formaction="${pageContext.request.contextPath}/billing/CA/ON/inr/DbDeleteINRbilling"> </font></td>
                        </tr>
                    </table>
                    <p><font face="Verdana" color="#0000FF"><b><i> </i></b></font> <br>
                    </p>
                </div>
            </td>
        </tr>
    </form>
</table>
</body>
</html>
