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
<%--
  Purpose: Administration > Add a Provider Record form (admin.provider add).
  Features: captures the provider identity, contact, billing (OHIP number,
    specialty code, four-character OHIP group number: letters or digits,
    0000 for solo billing) and security settings, then posts to
    /admin/ProviderAddARecord.
  Parameters: none on entry; the form fields are read by the add action.
  @since 2026-08-04
--%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ page import="java.util.*,io.github.carlos_emr.carlos.providers.data.*" %>
<%@ page import="io.github.carlos_emr.CarlosProperties" %>
<%@ page import="org.springframework.web.context.support.WebApplicationContextUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.LookupListItem" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.LookupList" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.managers.LookupListManager" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.ClinicNbr" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.ClinicNbrDao" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.SiteDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Site" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.ProviderDataDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.ProviderData" %>
<%@ page import="io.github.carlos_emr.carlos.commn.Gender" %>
<%@ page import="io.github.carlos_emr.carlos.providers.data.ProviderBillCenter" %>
<%@ page import="io.github.carlos_emr.carlos.commn.IsPropertiesOn" %>
<%@ page import="io.github.carlos_emr.carlos.utility.FormSubmissionGuard" %>
<%
    String curProvider_no = (String) session.getAttribute("user");
    //display the main providers page
    //includeing the providers name and a month calendar

    ProviderDataDao providerDataDao = SpringUtils.getBean(ProviderDataDao.class);
    List<ProviderData> list = providerDataDao.findAll();
    List<Integer> providerList = new ArrayList<>();
    for (ProviderData h : list) {
        try {
            String pn = h.getId();
            providerList.add(Integer.valueOf(pn));
        } catch (
                Exception e) {/*empty*/} /*No need to do anything. Just want to avoid a NumberFormatException from providers numbers with alphanumeric Characters*/
    }

    String suggestProviderNo = "";
    for (Integer i = 1; i < 1000000; i++) {
        if (!providerList.contains(i)) {
            suggestProviderNo = i.toString();
            break;
        }
    }
%>
<%
    String roleName$ = session.getAttribute("userrole") + "," + session.getAttribute("user");
    boolean isSiteAccessPrivacy = false;
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin,_admin.userAdmin" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin&type=_admin.userAdmin");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>
<security:oscarSec objectName="_site_access_privacy" roleName="<%=roleName$%>" rights="r" reverse="false">
<%
    isSiteAccessPrivacy = true;
%>
</security:oscarSec>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%=request.getContextPath()%>/js/global.js"></script>
        <script type="text/javascript" src="<%=request.getContextPath()%>/library/jquery/jquery-3.7.1.min.js"></script>
        <script src="<%=request.getContextPath()%>/library/jquery/jquery-compat.js"></script>
        <title><fmt:message key="admin.provideraddrecordhtm.title"/></title>
        <link rel="stylesheet" href="<%= request.getContextPath() %>/web.css">
        <script LANGUAGE="JavaScript">
            <!--
            function setfocus() {
                document.searchprovider.provider_no.focus();
                document.searchprovider.provider_no.select();
            }

            function onsub() {
                if (document.searchprovider.provider_no.value == "" ||
                    document.searchprovider.last_name.value == "" ||
                    document.searchprovider.first_name.value == "" ||
                    document.searchprovider.provider_type.value == "") {
                    alert("<fmt:message key="global.msgInputKeyword"/>");
                    return false;
                }


                if (document.searchprovider.practitionerNo.value != "") {
                    var val = document.searchprovider.practitionerNoType.options[document.searchprovider.practitionerNoType.selectedIndex].value;
                    if (val == "") {
                        alert("Please choose a College Type");
                        return false;
                    }
                }
                if (!(document.searchprovider.provider_no.value == "-new-" || document.searchprovider.provider_no.value.match(/^[1-9]\d*$/))) {
                    alert("Provider No. must be a number.");
                    return false;
                } else {
                    return true;
                }

            }

            function upCaseCtrl(ctrl) {
                ctrl.value = ctrl.value.toUpperCase();
            }

            jQuery(document).ready(function () {
                    jQuery("#provider_type").change(function () {

                            if (jQuery("#provider_type").val() == "resident") {
                                jQuery(".supervisor").slideDown(600);
                                jQuery("#supervisor").focus();

                            } else {
                                if (jQuery(".supervisor").is(":visible")) {
                                    jQuery(".supervisor").slideUp(600);
                                }
                            }
                        }
                    )

                }
            );


            //-->
        </script>
    </head>

    <body onLoad="setfocus()" topmargin="0" leftmargin="0" rightmargin="0">
        <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>
    <center>
        <table border="0" cellspacing="0" cellpadding="0" width="100%">
            <tr bgcolor="#486ebd">
                <th align="CENTER"><font face="Helvetica" color="#FFFFFF"><fmt:message key="admin.provideraddrecordhtm.description"/></font></th>
            </tr>
        </table>
        <form method="post" action="${pageContext.request.contextPath}/admin/ProviderAddARecord" name="searchprovider" onsubmit="return onsub()">
            <%-- One save per rendering: a double click or a reload of the result adds no second provider. --%>
            <input type="hidden" name="<%= FormSubmissionGuard.PARAMETER %>"
                   value="<carlos:encode value='<%= FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.PROVIDER_ADD, null) %>' context="htmlAttribute"/>"/>
            <table cellspacing="0" cellpadding="2" width="90%" border="0">
                <tr>
                    <td width="50%" align="right"><fmt:message key="admin.provider.formProviderNo"/><font color="red">:</font></td>
                    <td>
                        <%
                            if (CarlosProperties.getInstance().isProviderNoAuto()) {
                        %> <input
                            type="text" name="provider_no" maxlength="6" readonly="readonly"
                            value="-new-"> <%
                    } else {%>
                        <input type="text" name="provider_no" maxlength="6"/>
                        <input type="button" value='<fmt:message key="admin.provideraddrecordhtm.suggest"/>'
                               onclick="provider_no.value='<%=suggestProviderNo%>'"
                        <%}%>
                    </td>
                </tr>
                <tr>
                    <td>
                        <div align="right"><fmt:message key="admin.provider.formLastName"/><font color="red">:</font></div>
                    </td>
                    <td><input type="text" name="last_name" maxlength="30"></td>
                </tr>
                <tr>
                    <td>
                        <div align="right"><fmt:message key="admin.provider.formFirstName"/><font color="red">:</font></div>
                    </td>
                    <td><input type="text" name="first_name" maxlength="30">
                    </td>
                </tr>

                <%
                    if (IsPropertiesOn.isMultisitesEnable()) {
                %>
                <tr>
                    <td>
                        <div align="right"><fmt:message key="admin.provider.sitesAssigned"/><font color="red">:</font>
                        </div>
                    </td>
                    <td>
                        <%
                            SiteDao siteDao = (SiteDao) WebApplicationContextUtils.getWebApplicationContext(application).getBean(SiteDao.class);
                            List<Site> sites = (isSiteAccessPrivacy ? siteDao.getActiveSitesByProviderNo(curProvider_no) : siteDao.getAllActiveSites());
                            for (int i = 0; i < sites.size(); i++) {
                        %>
                        <input type="checkbox" name="sites"
                               value="<%=sites.get(i).getSiteId()%>"><carlos:encode value='<%= sites.get(i).getName() %>'/><br/>
                        <%
                            }
                        %>
                    </td>
                </tr>
                <%
                    }
                %>

                <tr>
                    <td align="right"><fmt:message key="admin.provider.formType"/><font
                            color="red">:</font></td>
                    <td><!--input type="text" name="provider_type" --> <%

                    %> <select id="provider_type" name="provider_type">
                        <option value="receptionist"><fmt:message key="admin.provider.formType.optionReceptionist"/></option>
                        <option value="doctor" selected="selected"><fmt:message key="admin.provider.formType.optionDoctor"/></option>
                        <option value="nurse"><fmt:message key="admin.provider.formType.optionNurse"/></option>
                        <option value="resident"><fmt:message key="admin.provider.formType.optionResident"/></option>
                        <option value="midwife"><fmt:message key="admin.provider.formType.optionMidwife"/></option>
                        <option value="admin"><fmt:message key="admin.provider.formType.optionAdmin"/></option>
                    </select>
                    </td>
                </tr>
                <%

                    List<ProviderData> providerL = providerDataDao.findAllBilling("1");
                %>
                <tr class="supervisor" style="display:none">
                    <td align="right">
                        <fmt:message key="admin.providerupdateprovider.assignedSupervisor"/>
                    </td>
                    <td>
                        <select id="supervisor" name="supervisor">
                            <option value=""><fmt:message key="admin.providerupdateprovider.pleaseAssignSupervisor"/></option>
                                    <%
                    for( ProviderData p : providerL ) {
                    %>
                            <option value="<carlos:encode value='<%= p.getId() %>' context="htmlAttribute"/>"><carlos:encode value='<%= p.getLastName() + ", " + p.getFirstName() %>'/>
                            </option>

                                    <%
                    }
                    %>
                    </td>
                </tr>
                
                    <tr>
                        <td align="right"><fmt:message key="admin.provider.formSpecialty"/>:
                        </td>
                        <td><input type="text" name="specialty"
                                   onBlur="upCaseCtrl(this)" maxlength="40"></td>
                    </tr>
                    <tr>
                        <td align="right"><fmt:message key="admin.provider.formTeam"/>:
                        </td>
                        <td><input type="text" name="team" maxlength="20"></td>
                    </tr>
                    <tr>
                        <td align="right"><fmt:message key="admin.provider.formSex"/>:
                        </td>
                        <td><select name="sex" id="sex">
                            <option value=""></option>
                            <% for (Gender gn : Gender.values()) { %>
                            <option value=<%=gn.name()%>><%=gn.getText()%>
                            </option>
                            <% } %>
                        </select>
                        </td>
                    </tr>
                    <tr>
                        <td align="right"><fmt:message key="admin.provider.formDOB"/>(<font
                                size="-1"><i><fmt:message key="admin.provideraddrecordhtm.dateFormat"/></i></font>):
                        </td>
                        <td><input type="text" name="dob" maxlength="11"></td>
                    </tr>
                    <tr>
                        <td align="right"><fmt:message key="admin.provider.formAddress"/>:
                        </td>
                        <td><input type="text" name="address" size="40" maxlength="40">
                        </td>
                    </tr>
                    <tr>
                        <td align="right"><fmt:message key="admin.provider.formHomePhone"/>:
                        </td>
                        <td><input data-carlos-phone="phone" type="text" name="phone" maxlength="40"></td>
                    </tr>
                    <tr>
                        <td align="right"><fmt:message key="admin.provider.formWorkPhone"/>:
                        </td>
                        <td><input data-carlos-phone="phone" type="text" name="workphone" value="" maxlength="40">
                        </td>
                    </tr>
                    <tr>
                        <td align="right"><fmt:message key="admin.provider.formEmail"/>:
                        </td>
                        <td><input type="text" name="email" value=""></td>
                    </tr>
                    <tr>
                        <td align="right"><fmt:message key="admin.provider.formPager"/>:
                        </td>
                        <td><input data-carlos-phone="phone" type="text" name="xml_p_pager" value=""></td>
                    </tr>
                    <tr>
                        <td align="right"><fmt:message key="admin.provider.formCell"/>:
                        </td>
                        <td><input data-carlos-phone="phone" type="text" name="xml_p_cell" value=""></td>
                    </tr>
                    <tr>
                        <td align="right"><fmt:message key="admin.provider.formOtherPhone"/>:
                        </td>
                        <td><input data-carlos-phone="phone" type="text" name="xml_p_phone2" value=""></td>
                    </tr>
                    <tr>
                        <td align="right"><fmt:message key="admin.provider.formFax"/>:
                        </td>
                        <td><input data-carlos-phone="fax" type="text" name="xml_p_fax" value=""></td>
                    </tr>
                    <tr>
                        <td align="right"><fmt:message key="admin.provider.formOhipNo"/>:
                        </td>
                        <td><input type="text" name="ohip_no" maxlength="20"></td>
                    </tr>
                    <tr>
                        <td align="right"><fmt:message key="admin.provider.formRmaNo"/>:
                        </td>
                        <td><input type="text" name="rma_no" maxlength="20"></td>
                    </tr>
                    <tr>
                        <td align="right"><fmt:message key="admin.provider.formBillingNo"/>:
                        </td>
                        <td><input type="text" name="billing_no" maxlength="20">
                        </td>
                    </tr>
                    <tr>
                        <td align="right"><fmt:message key="admin.provider.formHsoNo"/>:
                        </td>
                        <td><input type="text" name="hso_no" maxlength="10"></td>
                    </tr>
                    <tr>
                        <td align="right"><fmt:message key="admin.provider.formSpecialtyCode"/>:
                        </td>
                        <td><input type="text" name="xml_p_specialty_code"></td>
                    </tr>
                    <tr>
                        <td align="right"><fmt:message key="admin.provider.formBillingGroupNo"/>:
                        </td>
                        <td><input type="text" name="xml_p_billinggroup_no" maxlength="4" pattern="[A-Za-z0-9]{4}"
                                   title="OHIP group number: 4 letters or digits (0000 for solo billing)"></td>
                    </tr>
                    <tr>
                        <td align="right"><fmt:message key="admin.provider.formCPSIDType"/>:
                        </td>
                        <td>
                            <select name="practitionerNoType" id="practitionerNoType">
                                <option value=""><fmt:message key="admin.providerupdateprovider.selectBelow"/></option>
                                <%
                                    LookupListManager lookupListManager = SpringUtils.getBean(LookupListManager.class);
                                    LookupList ll = lookupListManager.findLookupListByName(LoggedInInfo.getLoggedInInfoFromSession(request), "practitionerNoType");
                                    if (ll != null) {
                                        for (LookupListItem llItem : ll.getItems()) {
                                            if (!Boolean.TRUE.equals(llItem.isActive())) continue;
                                %>
                                <option value="<carlos:encode value='<%= llItem.getValue() == null ? "" : llItem.getValue() %>' context="htmlAttribute"/>"><carlos:encode value='<%= llItem.getLabel() == null ? "" : llItem.getLabel() %>' context="html"/>
                                </option>
                                <%
                                        }
                                    }
                                %>
                            </select>

                        </td>
                    </tr>
                    <tr>
                        <td align="right"><fmt:message key="admin.provider.formCPSID"/>:
                        </td>
                        <td><input type="text" name="practitionerNo" id="practitionerNo"></td>
                    </tr>

                    <%
                        if (CarlosProperties.getInstance().getBooleanProperty("rma_enabled", "true")) {
                    %>
                    <tr>
                        <td align="right"><fmt:message key="admin.providerupdateprovider.defaultClinicNbr"/></td>
                        <td colspan="3">
                            <select name="xml_p_nbr">
                                <%
                                    ClinicNbrDao clinicNbrDao = SpringUtils.getBean(ClinicNbrDao.class);
                                    ArrayList<ClinicNbr> clinicNbrs = clinicNbrDao.findAll();
                                    for (ClinicNbr nbr : clinicNbrs) {
                                        String nbrValue = nbr.getNbrValue() != null ? nbr.getNbrValue() : "";
                                        String nbrLabel = nbrValue + " | " + (nbr.getNbrString() != null ? nbr.getNbrString() : "");
                                %>
                                <option value="<carlos:encode value='<%= nbrValue %>' context="htmlAttribute"/>"><carlos:encode value='<%= nbrLabel %>' context="html"/></option>
                                <% } %>
                            </select>
                        </td>
                    </tr>
                    <%} %>

                    <tr>
                        <td align="right"><fmt:message key="admin.providerupdateprovider.billCenter"/></td>
                        <td><select name="billcenter">
                            <option value=""></option>
                            <%
                                ProviderBillCenter billCenter = new ProviderBillCenter();
                                String billCode = "";
                                String codeDesc = "";
                                Enumeration<?> keys = billCenter.getAllBillCenter().propertyNames();
                                String defaultBillCenter = CarlosProperties.getInstance().getProperty("default_bill_center", "");

                                for (int i = 0; i < billCenter.getAllBillCenter().size(); i++) {

                                    billCode = (String) keys.nextElement();

                                    String selectedBillCenter = "";
                                    if (billCode.equalsIgnoreCase(defaultBillCenter))
                                        selectedBillCenter = "selected=\"selected\"";

                                    codeDesc = billCenter.getAllBillCenter().getProperty(billCode);
                            %>
                            <option value=<%= billCode %> <%=selectedBillCenter%>><%= codeDesc%>
                            </option>
                            <%
                                }
                            %>
                        </select></td>
                    </tr>

                    <input type="hidden" name="provider_activity" value="">

                    <tr>
                        <td align="right"><fmt:message key="admin.provider.formSlpUsername"/>:
                        </td>
                        <td><input type="text" name="xml_p_slpusername"></td>
                    </tr>
                    <tr>
                        <td align="right"><fmt:message key="admin.provider.formSlpPassword"/>:
                        </td>
                        <td><input type="text" name="xml_p_slppassword"></td>
                    </tr>
                    <tr>
                        <td align="right"><fmt:message key="admin.provider.formStatus"/>:
                        </td>
                        <td>
                            <input type="radio" id="statusActive" name="status" value="1" checked><label
                                for="statusActive"><fmt:message key="admin.provider.formStatusActive"/></label>
                            <input type="radio" id="statusInactive" name="status" value="0"><label for="statusInactive"><fmt:message key="admin.provider.formStatusInactive"/></label>
                        </td>
                    </tr>

                
                <tr>
                    <td colspan="2">
                        <div align="center">

                            <input type="submit" name="submitbtn"
                                   value="<fmt:message key="admin.provideraddrecordhtm.btnProviderAddRecord"/>">
                        </div>
                    </td>
                </tr>
            </table>
        </form>

        <p></p>


    </center>
    </body>
</html>
