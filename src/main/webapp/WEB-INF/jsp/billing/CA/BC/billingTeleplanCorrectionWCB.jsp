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
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib uri="carlos" prefix="carlos" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_billing" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_billing");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@page import="io.github.carlos_emr.*" %>
<%@page import="java.util.*, java.sql.*" %>
<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>

<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.ClinicLocationDao" %>


<%@ page import="io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao" %>

<%@ page import="io.github.carlos_emr.carlos.billing.CA.dao.BillingDetailDao" %>

<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO" %>
<%@ page import="io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanC12" %>
<%@ page import="io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanC12Dao" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.administration.TeleplanCorrectionFormWCB" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.MSP.MspErrorCodes" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.data.BillingFormData" %>
<%@ page import="io.github.carlos_emr.CarlosProperties" %>
<%
    ProviderDao providerDao = SpringUtils.getBean(ProviderDao.class);
    DiagnosticCodeDao diagnosticCodeDao = SpringUtils.getBean(DiagnosticCodeDao.class);
    ClinicLocationDao clinicLocationDao = (ClinicLocationDao) SpringUtils.getBean(ClinicLocationDao.class);
    BillingDetailDao billingDetailDao = SpringUtils.getBean(BillingDetailDao.class);
    BillingmasterDAO billingMasterDao = SpringUtils.getBean(BillingmasterDAO.class);
    TeleplanC12Dao teleplanC12Dao = SpringUtils.getBean(TeleplanC12Dao.class);
%>


<%
    List<Object[]> results = billingMasterDao.select_user_bill_report_wcb(Integer.parseInt(request.getParameter("billing_no")));
    if (results.isEmpty()) {
        response.sendError(409, "Cannot identify one WorkSafeBC form for this claim. Check the invoice and patient.");
        return;
    }
    BillingmasterDAO.WcbCorrection correction = BillingmasterDAO.WcbCorrection.fromDisplay(results.getFirst());
    TeleplanCorrectionFormWCB form = new TeleplanCorrectionFormWCB(results);
    Properties codes = new MspErrorCodes();
    BillingFormData billform = new BillingFormData();
    String billRegion = CarlosProperties.getInstance().getProperty("billRegion", "BC");
    List<BillingFormData.BillingVisit> billvisit = billform.getVisitType(billRegion);
    request.setAttribute("billvisit", billvisit);
%>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">
        <title>CARLOS Billing - Correction</title>

        <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>

        <link rel="stylesheet" href="<%= request.getContextPath() %>/share/css/oscar.css">
        <link rel="stylesheet" type="text/css" media="all"
              href="<%= request.getContextPath() %>/share/calendar/calendar.css" title="win2k-cold-1"/>
        <script src="<%= request.getContextPath() %>/share/javascript/Oscar.js"></script>
        <script src="<%= request.getContextPath() %>/share/calendar/calendar.js"></script>
        <script
                src="<%= request.getContextPath() %>/share/calendar/lang/<fmt:message key="global.javascript.calendar"/>"
                type="text/javascript"></script>
        <script src="<%= request.getContextPath() %>/share/calendar/calendar-setup.js"
                type="text/javascript"></script>

        <script type="text/javascript">
            function openCorrectionCodes(action, fieldId, width) {
                const field = document.getElementById(fieldId);
                const url = new URL("support/" + action, window.location.href);
                url.searchParams.set("form", field.form.name);
                url.searchParams.set("field", field.name);
                url.searchParams.set("searchStr", field.value);
                popup(400, width, url.href, field.name);
            }
        </script>
    </head>
    <body>
    <form name="TeleplanCorrectionFormWCB" action="${pageContext.request.contextPath}/billing/CA/BC/billingTeleplanCorrectionWCB" method="post">
        <table width="100%" border="0" cellspacing="0" cellpadding="0">
            <tr bgcolor="#000000">
                <td height="40" width="10%"></td>
                <td width="90%" align="left">
                    <p><font face="Verdana, Arial, Helvetica, sans-serif"
                             color="#FFFFFF"> <b> <font
                            face="Arial, Helvetica, sans-serif" size="4"> oscar <font
                            size="3">Billing - Correction</font> </font> </b> </font></p>
                </td>
            </tr>
        </table>
        <table width="100%">
            <tr>
                <td colspan="2" class="SectionHead"><a href=#
                                                       <c:set var="__enc_1"><carlos:encode value='<%= StringUtils.noNull(form.getDemographicNumber()) %>' context="uriComponent"/></c:set>
                                                       onClick="popup(700,900,'<%= request.getContextPath() %>/demographic/DemographicEdit?demographic_no=<carlos:encode value='${__enc_1}' context="javaScriptAttribute"/>','
                                                           <fmt:message key="encounter.Index.popupPage2Window"/>');return false;"
                                                       title="<fmt:message key="provider.appointmentProviderAdminDay.msgMasterFile"/>">Patient
                    Information</a>
                    <input type="hidden"
                           name="demographicNumber" id="demographicNumber"
                        value="<carlos:encode value='<%= StringUtils.noNull(form.getDemographicNumber()) %>' context="htmlAttribute"/>"/></td>
            </tr>
            <tr>
                <%-- The save copies these details from the chart, so typing here would be lost. --%>
                <td colspan="2" id="chartDetailsNote"><fmt:message key="oscar.billing.CA.BC.billingBC.wcb.correction.chartDetails"/></td>
            </tr>
            <tr>
                <td width="50%" align="left" valign="top">
                    <table width="100%">
                        <tr>
                            <td class="FormLabel"><label for="firstName">First Name:</label></td>
                            <td><input type="text" name="firstName" id="firstName" readonly
                                           value="<carlos:encode value='<%= StringUtils.noNull(form.getFirstName()) %>' context="htmlAttribute"/>"/></td>
                        </tr>
                        <tr>
                            <td class="FormLabel"><label for="w_mname">Middle Initial:</label></td>
                            <td><input type="text" name="w_mname" id="w_mname" maxlength="1"
                                           value="<carlos:encode value='<%= StringUtils.noNull(form.getW_mname()) %>' context="htmlAttribute"/>"/></td>
                        </tr>
                        <tr>
                            <td class="FormLabel"><label for="lastName">Last Name:</label></td>
                            <td><input type="text" name="lastName" id="lastName" readonly
                                           value="<carlos:encode value='<%= StringUtils.noNull(form.getLastName()) %>' context="htmlAttribute"/>"/></td>
                        </tr>
                        <tr>
                            <td class="FormLabel"><label for="yearOfBirth">Date Of Birth:</label></td>
                            <td><fmt:message key="encounter.search.demographicSearch.formBirthMonth" var="birthMonthLabel"/>
                                <fmt:message key="encounter.search.demographicSearch.formBirthDay" var="birthDayLabel"/>
                                <input type="text" name="yearOfBirth" id="yearOfBirth" readonly
                                           value="<carlos:encode value='<%= StringUtils.noNull(form.getYearOfBirth()) %>' context="htmlAttribute"/>" maxlength="4" size="4"/>
                                <input type="text" name="monthOfBirth" aria-label="${carlos:forHtmlAttribute(birthMonthLabel)}" readonly value="<carlos:encode value='<%= StringUtils.noNull(form.getMonthOfBirth()) %>' context="htmlAttribute"/>"
                                    maxlength="2" size="2"/> <input type="text" name="dayOfBirth" aria-label="${carlos:forHtmlAttribute(birthDayLabel)}" readonly
                                                                        value="<carlos:encode value='<%= StringUtils.noNull(form.getDayOfBirth()) %>' context="htmlAttribute"/>" maxlength="2"
                                                                        size="2"/> Age:(
                                <carlos:encode value='<%= StringUtils.noNull(form.getAge()) %>' context="html"/> )
                            </td>
                        </tr>
                        <tr>
                            <td class="FormLabel"><label for="hin">HIN (PHN):</label></td>
                            <td><input type="text" name="hin" id="hin" readonly value="<carlos:encode value='<%= StringUtils.noNull(form.getHin()) %>' context="htmlAttribute"/>" /></td>
                        </tr>
                        <tr>
                            <td class="FormLabel"><label for="w_gender">Gender:</label></td>
                            <td><input type="text" readonly="true" name="w_gender" id="w_gender"
                                           value="<carlos:encode value='<%= StringUtils.noNull(form.getW_gender()) %>' context="htmlAttribute"/>"/></td>
                        </tr>
                    </table>
                </td>
                <td width="50%" align="left" valign="top">
                    <table width="100%">
                        <tr>
                            <td style="width: 100px;" class="FormLabel"><label for="w_area">Area code:</label></td>
                            <td><input type="text" name="w_area" id="w_area" readonly value="<carlos:encode value='<%= StringUtils.noNull(form.getW_area()) %>' context="htmlAttribute"/>" />
                            </td>
                        </tr>
                        <tr>
                            <td style="width: 100px;" class="FormLabel"><label for="w_phone">Phone:</label></td>
                            <td><input type="text" name="w_phone" id="w_phone" readonly
                                           value="<carlos:encode value='<%= StringUtils.noNull(form.getW_phone()) %>' context="htmlAttribute"/>"/></td>
                        </tr>
                        <tr>
                            <td style="width: 100px;" class="FormLabel"><label for="address">Address:</label></td>
                            <td><input type="text" name="address" id="address" readonly
                                           value="<carlos:encode value='<%= StringUtils.noNull(form.getAddress()) %>' context="htmlAttribute"/>"/></td>
                        </tr>
                        <tr>
                            <td style="width: 100px;" class="FormLabel"><label for="city">City:</label></td>
                            <td><input type="text" name="city" id="city" readonly value="<carlos:encode value='<%= StringUtils.noNull(form.getCity()) %>' context="htmlAttribute"/>" />
                            </td>
                        </tr>
                        <tr>
                            <td class="FormLabel"><label for="province">Province:</label></td>
                            <td><input type="text" name="province" id="province" readonly
                                           value="<carlos:encode value='<%= StringUtils.noNull(form.getProvince()) %>' context="htmlAttribute"/>"/></td>
                        </tr>
                        <tr>
                            <td style="width: 100px;" class="FormLabel"><label for="postal">Postal:</label></td>
                            <td><input type="text" name="postal" id="postal" readonly value="<carlos:encode value='<%= StringUtils.noNull(form.getPostal()) %>' context="htmlAttribute"/>" />
                            </td>
                        </tr>
                    </table>
                </td>
                <!-- -->
            </tr>
        </table>
        <table width="100%" border="0" cellspacing="0" cellpadding="0">
            <tr valign="top">
                <td width="50%">
                    <table width="100%">
                        <tr>
                            <td colspan="2" class="SectionHead">Employer Information</td>
                        </tr>
                        <tr>
                            <td width="50%" align="left" valign="top">
                                <table width="100%">
                                    <tr>
                                        <td class="FormLabel">Name:</td>
                                        <td><input type="text" name="w_empname"
                                                       value="<carlos:encode value='<%= StringUtils.noNull(form.getW_empname()) %>' context="htmlAttribute"/>"/></td>
                                    </tr>
                                    <tr>
                                        <td class="FormLabel">Area code:</td>
                                        <td><input type="text" name="w_emparea"
                                                       value="<carlos:encode value='<%= StringUtils.noNull(form.getW_emparea()) %>' context="htmlAttribute"/>"/></td>
                                    </tr>
                                    <tr>
                                        <td class="FormLabel">Phone:</td>
                                        <td><input type="text" name="w_empphone"
                                                       value="<carlos:encode value='<%= StringUtils.noNull(form.getW_empphone()) %>' context="htmlAttribute"/>"/></td>
                                    </tr>
                                </table>
                            </td>
                            <td width="50%" align="left" valign="top">
                                <table width="100%">
                                    <tr>
                                        <td width="175" class="FormLabel">Operating Address:</td>
                                        <td><input type="text" name="w_opaddress"
                                                       value="<carlos:encode value='<%= StringUtils.noNull(form.getW_opaddress()) %>' context="htmlAttribute"/>"/></td>
                                    </tr>
                                    <tr>
                                        <td width="175" class="FormLabel">Operating City:</td>
                                        <td><input type="text" name="w_opcity"
                                                       value="<carlos:encode value='<%= StringUtils.noNull(form.getW_opcity()) %>' context="htmlAttribute"/>"/></td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                    </table>
                </td>
                <td>
                    <table width="100%">
                        <tr>
                            <td width="100%" colspan="4" class="SectionHead">Assessment</td>
                        </tr>
                        <tr>
                            <td>Capability:</td>
                            <td><select name="w_capability" id="w_capability">
                                <option value=""></option>
                                <option value="Y" <%="Y".equals(form.getW_capability()) ? "selected" : ""%>>Yes</option>
                                <option value="N" <%="N".equals(form.getW_capability()) ? "selected" : ""%>>No</option>
                            </select></td>
                            <td>Rehab:</td>
                            <td><select name="w_rehab" id="w_rehab">
                                <option value=""></option>
                                <option value="Y" <%="Y".equals(form.getW_rehab()) ? "selected" : ""%>>Yes</option>
                                <option value="N" <%="N".equals(form.getW_rehab()) ? "selected" : ""%>>No</option>
                            </select></td>
                        </tr>
                        <tr>
                            <td>Rehab Type:</td>
                            <td><select name="w_rehabtype" id="w_rehabtype">
                                <option value=""></option>
                                <option value="C" <%="C".equals(form.getW_rehabtype()) ? "selected" : ""%>>Work Conditioning</option>
                                <option value="O" <%="O".equals(form.getW_rehabtype()) ? "selected" : ""%>>Other</option>
                            </select></td>
                            <td>To Follow:</td>
                            <td><select name="w_tofollow" id="w_tofollow">
                                <option value=""></option>
                                <option value="Y" <%="Y".equals(form.getW_tofollow()) ? "selected" : ""%>>Yes</option>
                                <option value="N" <%="N".equals(form.getW_tofollow()) ? "selected" : ""%>>No</option>
                            </select></td>
                        </tr>


            </tr>
            <td>Advisor:</td>
            <td><select name="w_wcbadvisor" id="w_wcbadvisor">
                <option value=""></option>
                <option value="Y" <%="Y".equals(form.getW_wcbadvisor()) ? "selected" : ""%>>Yes</option>
                <option value="N" <%="N".equals(form.getW_wcbadvisor()) ? "selected" : ""%>>No</option>
            </select></td>
            </tr>
        </table>
        </td>
        </tr>
        </table>
        <table width="100%">
            <tr>
                <td colspan="2" class="SectionHead">Claim Information ( <carlos:encode value='<%= StringUtils.noNull(form.getDataSequenceNo()) %>' context="html"/>
                    )
                </td>
            </tr>
            <tr>
                <td width="50%" align="left" valign="top">
                    <table width="100%">
                        <tr>
                            <td class="FormLabel">WCB Claim No:</td>
                            <td><input type="text" name="w_wcbno"
                                           value="<carlos:encode value='<%= StringUtils.noNull(form.getW_wcbno()) %>' context="htmlAttribute"/>"/></td>
                        </tr>
                        <tr>
                            <td class="FormLabel">Billing Physician</td>
                            <td><select style="font-size:80%;" name="providerNo">
                                <%
                                    String proFirst = "", proLast = "", proOHIP = "", proNo = "";
                                    boolean physicianListed = false;
                                    for (Provider p : providerDao.getActiveProviders()) {
                                        if (p.getOhipNo() != null && !p.getOhipNo().isEmpty()) {
                                            proFirst = p.getFirstName();
                                            proLast = p.getLastName();
                                            proOHIP = p.getProviderNo();
                                            physicianListed |= proOHIP.equals(form.getProviderNo());
                                %>
                                <option value="<carlos:encode value='<%= proOHIP %>' context="htmlAttribute"/>" <%=proOHIP.equals(form.getProviderNo()) ? "selected" : ""%>><carlos:encode value='<%= proOHIP %>' context="html"/>                    |
                                    <carlos:encode value='<%= proLast %>' context="html"/>                    ,
                                    <carlos:encode value='<%= proFirst %>' context="html"/>
                                </option>
                                <%
                                        }
                                    }
                                    if (!physicianListed) {
                                %>
                                <%-- An inactive physician. The save reads a blank as "keep the recorded one". --%>
                                <option value="" selected><carlos:encode value='<%= StringUtils.noNull(form.getProviderNo()) %>' context="html"/></option>
                                <% } %>
                            </select></td>
                        </tr>
                        <tr>
                            <td class="FormLabel">Practioner Num:</td>
                            <td><carlos:encode value='<%= StringUtils.noNull(form.getW_pracno()) %>' context="html"/>
                            </td>
                        </tr>
                        <tr>
                            <td class="FormLabel">Payee Num:</td>
                            <td><carlos:encode value='<%= StringUtils.noNull(form.getW_payeeno()) %>' context="html"/>
                            </td>
                        </tr>
                        <tr>
                            <td class="FormLabel">Regular Physician:</td>
                            <td><select name="w_rphysician" id="w_rphysician">
                                <option value=""></option>
                                <option value="Y" <%="Y".equals(form.getW_rphysician()) ? "selected" : ""%>>Yes</option>
                                <option value="N" <%="N".equals(form.getW_rphysician()) ? "selected" : ""%>>No</option>
                            </select></td>
                        </tr>
                        <tr>
                            <td class="FormLabel">Duration:</td>
                            <td><select name="w_duration" id="w_duration">
                                <option value=""></option>
                                <option value="1" <%="1".equals(form.getW_duration()) ? "selected" : ""%>>0-6 months</option>
                                <option value="2" <%="2".equals(form.getW_duration()) ? "selected" : ""%>>7-12 months</option>
                                <option value="9" <%="9".equals(form.getW_duration()) ? "selected" : ""%>> &gt;
                                    12 months</option>
                            </select></td>
                        </tr>
                        <tr>
                            <td class="FormLabel">Billing Unit:</td>
                            <td><input type="text" name="billingUnit"
                                           value="<carlos:encode value='<%= StringUtils.noNull(form.getBillingUnit()) %>' context="htmlAttribute"/>"/></td>
                        </tr>
                        <%--<tr>

					<td class="FormLabel">Billing Code:</td>

					<td><input type="checkbox" name="billingCode" value="<%=form.getBillingCode()%>" />

					<a onClick="popup('400', '600', 'support/billingcodes.jsp?form=TeleplanCorrectionFormWCB&field=billingCode', 'Code');">Service</a>

					</td>

				</tr>--%>
                        <tr>
                            <td class="FormLabel"><label for="billingAmount">Bill Amount:</label></td>
                            <td><input type="text" name="billingAmount" id="billingAmount" readonly
                                           value="<carlos:encode value='<%= StringUtils.noNull(form.getBillingAmount()) %>' context="htmlAttribute"/>"/>
                                <%-- A correction keeps the billed amount. --%>
                                <a href="#" id="editBillAmount"
                                   onclick="popup(700,1000,'${pageContext.request.contextPath}/billing/CA/BC/reprocessBill?billingmaster_no=<carlos:encode value='<%= StringUtils.noNull(form.getId()) %>' context="uriComponent"/>','editBill');return false;"><fmt:message key="oscar.billing.CA.BC.billingBC.wcb.correction.editAmount"/></a></td>
                        </tr>
                        <tr>
                            <td class="FormLabel" title="Internal Adjustment">Int. Adj.</td>
                            <td><label> Amount: <input name="adjAmount"
                                                       type="text" size="7" maxlength="7"> </label> <label> <input
                                    type="checkbox" name="adjType" value="1"/> debit </label></td>
                        </tr>
                        <tr>
                            <td class="FormLabel"><label for="w_icd9">ICD 9:</label></td>
                            <td><input type="text" name="w_icd9" id="w_icd9" maxlength="5" value="<carlos:encode value='<%= StringUtils.noNull(form.getW_icd9()) %>' context="htmlAttribute"/>" />
                                <button type="button" onclick="openCorrectionCodes('Icd9', 'w_icd9', 575)">Codes</button>
                            </td>
                        </tr>
                        <tr>
                            <td class="FormLabel"><label for="w_bp">Body Part:</label></td>
                            <td><input type="text" name="w_bp" id="w_bp" maxlength="5" value="<carlos:encode value='<%= StringUtils.noNull(form.getW_bp()) %>' context="htmlAttribute"/>" />
                                <button type="button" onclick="openCorrectionCodes('BodyPart', 'w_bp', 650)">Codes</button>
                            </td>
                        </tr>
                        <tr>
                            <td class="FormLabel">Side:</td>
                            <td colspan="2"><select name="w_side" id="w_side">
                                <option value=""></option>
                                <option value="B" <%="B".equals(form.getW_side()) ? "selected" : ""%>>Left and Right</option>
                                <option value="L" <%="L".equals(form.getW_side()) ? "selected" : ""%>>Left</option>
                                <option value="N" <%="N".equals(form.getW_side()) ? "selected" : ""%>>Not Applicable</option>
                                <option value="R" <%="R".equals(form.getW_side()) ? "selected" : ""%>>Right</option>
                            </select></td>
                        </tr>
                        <tr>
                            <td class="FormLabel"><label for="w_noi">Nature Of Injury:</label></td>
                            <td><input type="text" name="w_noi" id="w_noi" maxlength="5" value="<carlos:encode value='<%= StringUtils.noNull(form.getW_noi()) %>' context="htmlAttribute"/>" />
                                <button type="button" onclick="openCorrectionCodes('NatureInjury', 'w_noi', 800)">Codes</button>
                            </td>
                        </tr>
                        <tr>
                            <td class="FormLabel"><label for="wcbFeeItem">Fee Item:</label></td>
                            <td>
                                <%
                                    boolean extraFee = org.apache.commons.lang3.StringUtils.isNotBlank(form.getBillingCode())
                                            && form.getBillingCode().equals(form.getW_extrafeeitem())
                                            && !form.getBillingCode().equals(form.getW_feeitem());
                                    String feeCode = extraFee ? form.getW_extrafeeitem() : form.getW_feeitem();
                                    pageContext.setAttribute("feeField", extraFee ? "w_extrafeeitem" : "w_feeitem");
                                %>
                                <input type="text" id="wcbFeeItem" name="${carlos:forHtmlAttribute(feeField)}" maxlength="5"
                                       value="<carlos:encode value='<%= StringUtils.noNull(feeCode) %>' context="htmlAttribute"/>"/>
                                <button type="button" onclick="openCorrectionCodes('BillingFeeItem', 'wcbFeeItem', 575)">Codes</button>
                            </td>
                        </tr>
                        <tr>
                            <td class="FormLabel">Service Location:</td>
                            <td><% request.setAttribute("serviceLocationValue", StringUtils.noNull(form.getServiceLocation())); %>
                                <select name="serviceLocation" style="font-size:80%;">
                                <c:forEach var="bill" items="${billvisit}">
                                    <c:if test="${bill.visitType eq requestScope['serviceLocationValue']}"><c:set var="locationListed" value="true"/></c:if>
                                    <option value="${carlos:forHtmlAttribute(bill.visitType)}" ${bill.visitType eq requestScope['serviceLocationValue'] ? 'selected' : ''}>
                                            ${carlos:forHtml(bill.description)}
                                    </option>
                                </c:forEach>
                                <c:if test="${not locationListed}">
                                    <option value="${carlos:forHtmlAttribute(requestScope['serviceLocationValue'])}" selected>${carlos:forHtml(requestScope['serviceLocationValue'])}</option>
                                </c:if>
                            </select></td>
                        </tr>
                        <tr>
                            <td class="FormLabel"><label for="w_reporttype">Report Type:</label></td>
                            <td><input type="text" name="w_reporttype" id="w_reporttype" maxlength="1"
                                           value="<carlos:encode value='<%= StringUtils.noNull(form.getW_reporttype()) %>' context="htmlAttribute"/>"/></td>
                        </tr>
                        <tr>


                            <td colspan="2">
                                <%
                                    String status = form.getStatus() != null ? form.getStatus() : "";
                                    String statusCodes[] = {"O", "P", "N", "B", "X", "T", "C", "D"};
                                    request.setAttribute("codes", statusCodes);

                                %>
                                <!-- includes the Billing Type Drop Down List -->
                                <jsp:include flush="false" page="billType_frag.jsp">
                                    <jsp:param name="BillType" value="<%=status%>"/>
                                </jsp:include>
                            </td>
                        </tr>
                    </table>
                </td>
                <td width="50%" align="left" valign="top">
                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <td>
                                <table width="100%">
                                    <tr>
                                        <td class="FormLabel">Disabled from Work:</td>
                                        <td>
                                            <select name="w_work">
                                                <option value=""></option>
                                                <option value="Y" <%="Y".equals(form.getW_work()) ? "selected" : ""%>>Yes</option>
                                                <option value="N" <%="N".equals(form.getW_work()) ? "selected" : ""%>>No</option>
                                            </select>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="FormLabel">Date Of Injury:</td>
                                        <td>
                                            <input type="text" readonly="readonly" name="w_doi" value="<carlos:encode value='<%= StringUtils.noNull(form.getW_doi()) %>' context="htmlAttribute"/>"
                                                       id="w_doi"/>
                                            <a id="hlIDate">Date</a>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="FormLabel">Service Date:</td>
                                        <td>
                                            <input type="text" readonly="readonly" name="w_servicedate"
                                                       value="<carlos:encode value='<%= StringUtils.noNull(form.getW_servicedate()) %>' context="htmlAttribute"/>" id="w_servicedate"/>
                                            <a id="hlSDate">Date</a>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="FormLabel">Work Date:</td>
                                        <td>
                                            <input type="text" readonly="readonly" name="w_workdate"
                                                       value="<carlos:encode value='<%= StringUtils.noNull(form.getW_workdate()) %>' context="htmlAttribute"/>" id="w_workdate"/>
                                            <a id="hlWDate">Date</a>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="FormLabel">Estimate:</td>
                                        <td>
                                            <select name="w_estimate">
                                                <option value=""></option>
                                                <option value="0" <%="0".equals(form.getW_estimate()) ? "selected" : ""%>>At Work</option>
                                                <option value="1" <%="1".equals(form.getW_estimate()) ? "selected" : ""%>>1-6 days</option>
                                                <option value="2" <%="2".equals(form.getW_estimate()) ? "selected" : ""%>>7-13 days</option>
                                                <option value="3" <%="3".equals(form.getW_estimate()) ? "selected" : ""%>>14-20 days</option>
                                                <option value="9" <%="9".equals(form.getW_estimate()) ? "selected" : ""%>> &gt;
                                                    20 days
                                                </option>
                                            </select></td>
                                    </tr>
                                    <tr>
                                        <td class="FormLabel">Estimate Date:</td>
                                        <td><input type="text" readonly="true" name="w_estimatedate"
                                                       value="<carlos:encode value='<%= StringUtils.noNull(form.getW_estimatedate()) %>' context="htmlAttribute"/>" id="w_estimatedate"/>
                                            <a id="hlEDate">Date</a></td>
                                    </tr>
                                    <tr>
                                        <td class="FormLabel">First Treatment:</td>
                                        <td><input type="text" name="w_ftreatment"
                                                       value="<carlos:encode value='<%= StringUtils.noNull(form.getW_ftreatment()) %>' context="htmlAttribute"/>"/></td>
                                    </tr>
                                    <tr>
                                        <td class="FormLabel"><label for="w_problem">Prior or other problems:</label></td>
                                        <td><textarea style="width:100%" name="w_problem" id="w_problem"><carlos:encode value='<%= StringUtils.noNull(form.getW_problem()) %>' context="html"/></textarea></td>
                                    </tr>
                                    <tr>
                                        <td class="FormLabel"><label for="w_diagnosis">Diagnosis:</label></td>
                                        <td><textarea style="width:100%" name="w_diagnosis" id="w_diagnosis"><carlos:encode value='<%= StringUtils.noNull(form.getW_diagnosis()) %>' context="html"/></textarea></td>
                                    </tr>
                                    <tr>
                                        <td class="FormLabel"><label for="w_clinicinfo">Clinical Info:</label></td>
                                        <td><textarea style="width:100%" name="w_clinicinfo" id="w_clinicinfo"><carlos:encode value='<%= StringUtils.noNull(form.getW_clinicinfo()) %>' context="html"/></textarea></td>
                                    </tr>
                                    <tr>
                                        <td class="FormLabel"><label for="w_capreason">Physical or psychological restrictions:</label></td>
                                        <td><textarea style="width:100%" name="w_capreason" id="w_capreason"><carlos:encode value='<%= StringUtils.noNull(form.getW_capreason()) %>' context="html"/></textarea></td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr>
                            <td>&nbsp;</td>
                        </tr>
                    </table>
                </td>
            </tr>
        </table>
        <table width="100%" border="0" cellspacing="0" cellpadding="0">
            <tr valign="top">
                <td width="50%">
                    <table width="100%" border="0">
                        <tr class="SectionHead">
                            <td>Error Report</td>
                        </tr>
                        <tr>
                            <td align="left" valign="top">
                                <ul>
                                    <%
                                        if ("" != request.getParameter("billing_no")) {

                                            String desc = null;
                                            for (TeleplanC12 result : teleplanC12Dao.select_c12_record("O", request.getParameter("billing_no"))) {

                                                String seqNum = result.getDataSeq();

                                                if (result.getExp1() != null && codes.get(result.getExp1()) != null && !((String) codes.get(result.getExp1())).trim().equals("")) {
                                    %>
                                    <li><carlos:encode value='<%= seqNum + " " + result.getExp1() + " - " + codes.get(result.getExp1()) %>' context="html"/>
                                    </li>
                                    <%
                                        }
                                        if (result.getExp2() != null && codes.get(result.getExp2()) != null && !((String) codes.get(result.getExp2())).trim().equals("")) {
                                    %>
                                    <li><carlos:encode value='<%= seqNum + " " + result.getExp2() + " - " + codes.get(result.getExp2()) %>' context="html"/>
                                    </li>
                                    <%
                                        }
                                        if (result.getExp3() != null && codes.get(result.getExp3()) != null && !((String) codes.get(result.getExp3())).trim().equals("")) {
                                    %>
                                    <li><carlos:encode value='<%= seqNum + " " + result.getExp3() + " - " + codes.get(result.getExp3()) %>' context="html"/>
                                    </li>
                                    <%
                                        }
                                        if (result.getExp4() != null && codes.get(result.getExp4()) != null && !((String) codes.get(result.getExp4())).trim().equals("")) {
                                    %>
                                    <li><carlos:encode value='<%= seqNum + " " + result.getExp4() + " - " + codes.get(result.getExp4()) %>' context="html"/>
                                    </li>
                                    <%
                                        }
                                        if (result.getExp5() != null && codes.get(result.getExp5()) != null && !((String) codes.get(result.getExp5())).trim().equals("")) {
                                    %>
                                    <li><carlos:encode value='<%= seqNum + " " + result.getExp5() + " - " + codes.get(result.getExp5()) %>' context="html"/>
                                    </li>
                                    <%
                                        }
                                        if (result.getExp6() != null && codes.get(result.getExp6()) != null && !((String) codes.get(result.getExp6())).trim().equals("")) {
                                    %>
                                    <li><carlos:encode value='<%= seqNum + " " + result.getExp6() + " - " + codes.get(result.getExp6()) %>' context="html"/>
                                    </li>
                                    <%
                                        }
                                        if (result.getExp7() != null && codes.get(result.getExp7()) != null && !((String) codes.get(result.getExp7())).trim().equals("")) {
                                    %>
                                    <li><carlos:encode value='<%= seqNum + " " + result.getExp7() + " - " + codes.get(result.getExp7()) %>' context="html"/>
                                    </li>
                                    <%
                                                }


                                            } //for results
                                        } //if billingNo

                                    %>
                                </ul>
                            </td>
                        </tr>
                    </table>
                </td>
                <td>
                    <jsp:include flush="false" page="billTransactions.jsp">
                        <jsp:param name="billNo" value="<%=StringUtils.noNull(form.getBillingNo())%>"/>
                    </jsp:include>
                </td>
            </tr>
        </table>
        <table width="100%">
        </table>
        <input type="hidden" name="correctionFormId" value="<carlos:encode value='<%= String.valueOf(correction.formId()) %>' context="htmlAttribute"/>"/>
        <input type="hidden" name="correctionVersion" value="<carlos:encode value='<%= correction.version() %>' context="htmlAttribute"/>"/>
        <input type="hidden" name="billingNo" id="billingNo" value="<carlos:encode value='<%= StringUtils.noNull(form.getBillingNo()) %>' context="htmlAttribute"/>"/>
        <%-- The page's only id field: Struts joins a repeated field ("41, 41"), which the save cannot read. --%>
        <input type="hidden" name="id" id="id" value="<carlos:encode value='<%= StringUtils.noNull(form.getId()) %>' context="htmlAttribute"/>"/>
        <table width="100%">
            <tr>
                <td colspan="2" align="center" class="SectionHead"><a
                        href="<%= request.getContextPath() %>/billing/CA/BC/billingTeleplanCorrectionWCB?billing_no=<carlos:encode value='<%= StringUtils.noNull(form.getId()) %>' context="uriComponent"/>">Refresh</a>
                    | <input type="button" name="Button" value="Close"
                             onClick="window.close();"> | <input type="button"
                                                                 name="Button" value="Print" onClick="window.print();">
                    | <%if (!status.equals("S")) {%>
                    <input type="submit" name="submit" value="Submit" />
                    <%-- A settled claim is not sent again, so settling must not force an answer nobody has. --%>
                    <input type="submit" name="submit" value="Settle Bill" formnovalidate/>
                    <%}%>
                </td>
            </tr>
        </table>
        <script language='javascript'>

            Calendar.setup({
                inputField: "w_servicedate",
                ifFormat: "%Y-%m-%d",
                showsTime: false,
                button: "hlSDate",
                singleClick: true,
                step: 1
            });

            //Calendar.setup({inputField:"w_servidedate",ifFormat:"y-mm-dd",button:"hlSDate",align:"Bl",singleClick:true});

            //Calendar.setup({inputField:"w_doi",ifFormat:"y-mm-dd",button:"hlIDate",align:"Bl",singleClick:true});

            Calendar.setup({
                inputField: "w_doi",
                ifFormat: "%Y-%m-%d",
                showsTime: false,
                button: "hlIDate",
                singleClick: true,
                step: 1
            });


            //Calendar.setup({inputField:"w_workdate",ifFormat:"y-mm-dd",button:"hlWDate",align:"Bl",singleClick:true});

            Calendar.setup({
                inputField: "w_workdate",
                ifFormat: "%Y-%m-%d",
                showsTime: false,
                button: "hlWDate",
                singleClick: true,
                step: 1
            });

            //Calendar.setup({inputField:"w_estimatedate",ifFormat:"y-mm-dd",button:"hlEDate",align:"Bl",singleClick:true});

            Calendar.setup({
                inputField: "w_estimatedate",
                ifFormat: "%Y-%m-%d",
                showsTime: false,
                button: "hlEDate",
                singleClick: true,
                step: 1
            });

            // WorkSafeBC wants these two answers only after a Yes. The save checks the same.
            function requireAnswerAfterYes(questionId, answerId) {
                const question = document.getElementById(questionId);
                const answer = document.getElementById(answerId);
                const update = () => {
                    answer.required = question.value === "Y";
                };
                question.addEventListener("change", update);
                update();
            }

            requireAnswerAfterYes("w_rphysician", "w_duration");
            requireAnswerAfterYes("w_rehab", "w_rehabtype");

        </script>
    </form>
    </body>
</html>
