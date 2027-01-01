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
  Purpose: Supports billingShortcutPg2 in the Ontario billing workflow.
  Expected request model data includes: shortcutPg2Model, and hospitalBillSaved after a save.
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%@page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}" xmlns="http://www.w3.org/1999/xhtml">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/ON/billingShortcutPg2.js" defer="defer"/>
    <title>CARLOS Billing</title>
</head>

<body topmargin="0">

<table border="0" cellpadding="0" cellspacing="2" width="100%"
       bgcolor="#CCCCFF">
    <form method="post" name="titlesearch" action="${pageContext.request.contextPath}/billing/CA/ON/BillingShortcutPg2Save" data-on-submit="billing.shortcut.pg2.save">
        <input type="hidden" value="" name="submitType"/>
        <%-- One bill per rendering of this confirmation (issue #4225); FormSubmissionGuard.PARAMETER. --%>
        <input type="hidden" name="carlosFormSubmission" value="<carlos:encode value='${formSubmissionToken}' context='htmlAttribute'/>"/>
        <tr>
            <td>
                <table border="0" cellspacing="0" cellpadding="0" width="100%">
                    <tr>
                        <td><b>Confirmation </b></td>
                        <td></td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td>
                <table border="0" cellspacing="0" cellpadding="0" width="100%">
                    <tr bgcolor="#33CCCC">
                        <td nowrap bgcolor="#FFCC99" width="10%" align="center"><carlos:encode value="${shortcutPg2Model.demographicName}" context="html"/>
                            <carlos:encode value="${shortcutPg2Model.displaySex}" context="html"/>
                            DOB: <carlos:encode value="${shortcutPg2Model.demoDobYy}" context="html"/>/<carlos:encode value="${shortcutPg2Model.demoDobMm}" context="html"/>/<carlos:encode value="${shortcutPg2Model.demoDobDd}" context="html"/>
                            HIN: <carlos:encode value="${shortcutPg2Model.demoHin}" context="html"/>
                        </td>
                        <%-- Notices are rendered as encoded text from structured model entries. --%>
                        <td bgcolor="#99CCCC" align="center"><c:forEach var="__notice" items="${shortcutPg2Model.notices}"><br><span style="color:${__notice.kind eq 'error' ? 'red' : 'orange'};"><carlos:encode value="${__notice.text}" context="html"/></span><br></c:forEach>
                        </td>
                    </tr>
                </table>

                <table border="1" cellspacing="0" cellpadding="0" width="100%"
                       bordercolorlight="#99A005" bordercolordark="#FFFFFF"
                       bgcolor="#FFFFFF">
                    <tr>
                        <td width="50%">

                            <table border="1" cellspacing="2" cellpadding="0" width="100%"
                                   bordercolorlight="#99A005" bordercolordark="#FFFFFF"
                                   bgcolor="ivory">
                                <tr>
                                    <td nowrap width="30%" align="center" valign="top"><b>Service
                                        Date</b><br>
                                        <%-- Each newline-split service date is encoded individually and separated by <br>. --%>
                                        <c:forEach var="__day" items="${shortcutPg2Model.billDates}" varStatus="__dayStatus"><c:if test="${__dayStatus.index > 0}"><br></c:if><carlos:encode value="${__day}" context="html"/></c:forEach>
                                    </td>
                                    <td align="center" width="33%"><b>Diagnostic Code</b><br>
                                        <carlos:encode value="${shortcutPg2Model.dxCode}" context="html"/>
                                        <hr>
                                        <b>Cal.% mode</b><br>
                                        <carlos:encode value="${shortcutPg2Model.rulePerc}" context="html"/>
                                    </td>
                                    <td valign="top"><b>Refer.
                                        Doctor</b><br><carlos:encode value="${shortcutPg2Model.referralDocName}" context="html"/><br>
                                        <b>Refer. Doctor #</b><br><carlos:encode value="${shortcutPg2Model.referralCodeParam}" context="html"/>
                                    </td>
                                </tr>
                            </table>

                        </td>
                        <td valign="top">

                            <table border="1" cellspacing="2" cellpadding="0" width="100%"
                                   bordercolorlight="#99A005" bordercolordark="#FFFFFF"
                                   bgcolor="#EEEEFF">
                                <tr>
                                    <td nowrap width="30%"><b>Billing Physician</b></td>
                                    <td width="20%"><carlos:encode value="${shortcutPg2Model.billingProviderLabel}" context="html"/>
                                    </td>
                                    <td nowrap width="30%"><b>Assig. Physician</b></td>
                                    <td width="20%"><carlos:encode value="${shortcutPg2Model.assignedProviderLabel}" context="html"/>
                                    </td>
                                </tr>
                                <tr>

                                    <td width="30%"><b>Visit Type</b></td>
                                    <td width="20%"><carlos:encode value="${shortcutPg2Model.visitTypeLabel}" context="html"/>
                                    </td>

                                    <td width="30%"><b>Billing Type</b></td>
                                    <td width="20%"><carlos:encode value="${shortcutPg2Model.billTypeLabel}" context="html"/>
                                    </td>
                                </tr>
                                <tr>
                                    <td><b>Visit Location</b></td>
                                    <td colspan="3"><carlos:encode value="${shortcutPg2Model.visitLocationLabel}" context="html"/>
                                    </td>
                                </tr>
                                <tr>
                                    <td><b>SLI Code</b></td>
                                    <td>
                                        <c:choose>
                                            <c:when test="${shortcutPg2Model.sliNotApplicable}">
                                        Not Applicable &nbsp;
                                            </c:when>
                                            <c:otherwise>
                                        <carlos:encode value="${shortcutPg2Model.sliCode}" context="html"/> &nbsp;
                                            </c:otherwise>
                                        </c:choose>
                                    </td>
                                </tr>
                                <tr>
                                    <td><b>Admission Date</b></td>
                                    <td><carlos:encode value="${shortcutPg2Model.admissionDate}" context="html"/>
                                    </td>
                                    <td colspan="2"></td>

                                </tr>
                            </table>

                        </td>
                    </tr>
                </table>

            </td>

        </tr>
        <tr>
            <td align="center">
                <table border="1" width="50%" bordercolorlight="#99A005"
                       bordercolordark="#FFFFFF">

                    <%-- Calculation rows are rendered from structured model entries with
                         every value encoded in the view (#7283). --%>
                    <c:forEach var="__calc" items="${shortcutPg2Model.calculationRows}">
                        <c:choose>
                            <c:when test="${__calc.kind eq 'heading'}">
                                <tr><td colspan="2"><carlos:encode value="${__calc.description}" context="html"/></td></tr>
                            </c:when>
                            <c:when test="${__calc.kind eq 'line' or __calc.kind eq 'percentage'}">
                                <tr bgcolor="#EEEEFF"><td align="right" width="20%"><carlos:encode value="${__calc.code}" context="html"/></td><td align="right"><carlos:encode value="${__calc.description}" context="html"/></td></tr>
                            </c:when>
                            <c:when test="${__calc.kind eq 'adjust'}">
                                <tr bgcolor="ivory"><td align="right" colspan="2"><carlos:encode value="${__calc.description}" context="html"/></td><td align="right"><carlos:encode value="${__calc.amount}" context="html"/></td></tr>
                            </c:when>
                            <c:when test="${__calc.kind eq 'unpriced'}">
                                <tr bgcolor="#FFDDDD"><td align="right" width="20%"><carlos:encode value="${__calc.code}" context="html"/></td><td align="right"><carlos:encode value="${__calc.description}" context="html"/></td></tr>
                            </c:when>
                            <c:when test="${__calc.kind eq 'total'}">
                                <tr><td align="right" colspan="2"><carlos:encode value="${__calc.description}" context="html"/></td></tr>
                            </c:when>
                            <c:when test="${__calc.kind eq 'grandTotal'}">
                                <tr><td align="right" colspan="2"><b><carlos:encode value="${__calc.description}" context="html"/></b></td></tr>
                            </c:when>
                        </c:choose>
                    </c:forEach>
                    <c:if test="${hospitalBillSaved}"><br>Billing records were added.<br></c:if>

                    <tr>

                        <td colspan='2' align='center' bgcolor="silver">
                            <input type="submit" value="Back to Edit"
                                   formaction="${pageContext.request.contextPath}/billing/CA/ON/billingShortcutPg1View"
                                   data-on-click="billing.shortcut.pg2.submitType" data-submit-type="Back to Edit" style="width: 120px;"/>
                            <%-- No Save while the page names an error (a service date a code has no
                                 fee on, a missing date, a unit Ministry claims cannot carry): the save
                                 would be refused, and Back to Edit keeps the entries (#7300). --%>
                            <c:if test="${not shortcutPg2Model.saveRefused and not hospitalBillSaved}">
                            <input type="submit" value="Save"
                                   data-on-click="billing.shortcut.pg2.submitType" data-submit-type="Save" style="width: 120px;"/>
                            <input type="submit" value="Save and Back"
                                   formaction="${pageContext.request.contextPath}/billing/CA/ON/BillingShortcutPg2SaveAndBack"
                                   data-on-click="billing.shortcut.pg2.submitType" data-submit-type="Save and Back" style="width: 120px;"/>
                            </c:if>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>

        <%-- Everything that the first page has sent: the save reads the bill from it, and Back to Edit shows it again. --%>
        <c:forEach var="__echo" items="${shortcutPg2Model.requestParamEchoes}">
        <input type="hidden" name="<carlos:encode value='${__echo.key}' context='htmlAttribute'/>"
               value="<carlos:encode value='${__echo.value}' context='htmlAttribute'/>">
        </c:forEach>
        <input type="hidden" name="hc_type" value="<carlos:encode value="${shortcutPg2Model.demoHcType}" context="htmlAttribute"/>">
        <input type="hidden" name="referralCode" value="<carlos:encode value="${shortcutPg2Model.referralDoctorOhip}" context="htmlAttribute"/>">
        <input type="hidden" name="sex" value="<carlos:encode value="${shortcutPg2Model.demoSex}" context="htmlAttribute"/>">
        <input type="hidden" name="proOHIPNO" value="<carlos:encode value="${shortcutPg2Model.providerOhipNo}" context="htmlAttribute"/>">
    </form>

</table>

<c:if test="${hospitalBillSaved}">
<div data-start="billing.shortcut.pg2.saved"></div>
</c:if>

</body>
</html>
