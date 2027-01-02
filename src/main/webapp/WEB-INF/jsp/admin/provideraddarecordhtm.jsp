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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.msgInputKeyword" var="msgInputKeyword"/>
<fmt:message key="admin.providerupdateprovider.msgChooseCollegeType" var="msgChooseCollegeType"/>
<fmt:message key="admin.providerupdateprovider.msgProviderNoNumber" var="msgProviderNoNumber"/>
<fmt:message key="admin.provideraddrecordhtm.suggest" var="suggestLabel"/>
<fmt:message key="admin.provideraddrecordhtm.btnProviderAddRecord" var="addProviderLabel"/>
<c:set var="ctx" value="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8">
        <link rel="icon" href="${ctx}/images/favicon.ico"/>
        <title><fmt:message key="admin.provideraddrecordhtm.title"/></title>
        <carlos:stylesheet href="/web.css"/>
        <carlos:stylesheet href="/css/admin/providerRecords.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/admin/provideraddarecordhtm.js" defer="defer"/>
    </head>

    <body class="provider-record-body" data-start="admin.providerAdd">
        <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>
    <div class="provider-record-page">
        <table class="provider-record-banner" role="presentation">
            <tr>
                <th><fmt:message key="admin.provideraddrecordhtm.description"/></th>
            </tr>
        </table>
        <form method="post" action="${ctx}/admin/ProviderAddARecord" name="searchprovider"
              data-on-submit="admin.providerAdd.validate"
              data-msg-input-keyword="${carlos:forHtmlAttribute(msgInputKeyword)}"
              data-msg-college-type="${carlos:forHtmlAttribute(msgChooseCollegeType)}"
              data-msg-provider-no-number="${carlos:forHtmlAttribute(msgProviderNoNumber)}">
            <%-- One save per rendering: a double click or a reload of the result adds no second provider. --%>
            <input type="hidden" name="${carlos:forHtmlAttribute(page.submissionParamName)}"
                   value="${carlos:forHtmlAttribute(page.submissionToken)}"/>
            <table class="provider-record-form-table" role="presentation">
                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.provider.formProviderNo"/><span class="provider-record-required">:</span></td>
                    <td>
                        <c:choose>
                            <c:when test="${page.autoProviderNo}">
                                <input type="text" name="provider_no" maxlength="6" readonly="readonly" value="-new-">
                            </c:when>
                            <c:otherwise>
                                <input type="text" name="provider_no" maxlength="6"/>
                                <input type="button" value="${carlos:forHtmlAttribute(suggestLabel)}"
                                       data-on-click="admin.providerAdd.suggestNo"
                                       data-suggested-no="${carlos:forHtmlAttribute(page.suggestedProviderNo)}"/>
                            </c:otherwise>
                        </c:choose>
                    </td>
                </tr>
                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.provider.formLastName"/><span class="provider-record-required">:</span></td>
                    <td><input type="text" name="last_name" maxlength="30"></td>
                </tr>
                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.provider.formFirstName"/><span class="provider-record-required">:</span></td>
                    <td><input type="text" name="first_name" maxlength="30"></td>
                </tr>

                <c:if test="${page.multisitesEnabled}">
                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.provider.sitesAssigned"/><span class="provider-record-required">:</span></td>
                    <td>
                        <c:forEach items="${page.sites}" var="site">
                            <input type="checkbox" name="sites" value="${carlos:forHtmlAttribute(site.siteId)}"><carlos:encode value="${site.name}"/><br/>
                        </c:forEach>
                    </td>
                </tr>
                </c:if>

                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.provider.formType"/><span class="provider-record-required">:</span></td>
                    <td><select id="provider_type" name="provider_type" data-on-change="admin.providerAdd.typeChanged">
                        <option value="receptionist"><fmt:message key="admin.provider.formType.optionReceptionist"/></option>
                        <option value="doctor" selected="selected"><fmt:message key="admin.provider.formType.optionDoctor"/></option>
                        <option value="nurse"><fmt:message key="admin.provider.formType.optionNurse"/></option>
                        <option value="resident"><fmt:message key="admin.provider.formType.optionResident"/></option>
                        <option value="midwife"><fmt:message key="admin.provider.formType.optionMidwife"/></option>
                        <option value="admin"><fmt:message key="admin.provider.formType.optionAdmin"/></option>
                    </select></td>
                </tr>
                <tr class="supervisor provider-record-supervisor-hidden">
                    <td class="provider-record-label">
                        <fmt:message key="admin.providerupdateprovider.assignedSupervisor"/>
                    </td>
                    <td>
                        <select id="supervisor" name="supervisor">
                            <option value=""><fmt:message key="admin.providerupdateprovider.pleaseAssignSupervisor"/></option>
                            <c:forEach items="${page.supervisors}" var="supervisor">
                                <option value="${carlos:forHtmlAttribute(supervisor.providerNo)}"><carlos:encode value="${supervisor.displayName}"/></option>
                            </c:forEach>
                        </select>
                    </td>
                </tr>
                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.provider.formSpecialty"/>:</td>
                    <td><input type="text" name="specialty" data-on-blur="admin.providerAdd.uppercase" maxlength="40"></td>
                </tr>
                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.provider.formTeam"/>:</td>
                    <td><input type="text" name="team" maxlength="20"></td>
                </tr>
                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.provider.formSex"/>:</td>
                    <td><select name="sex" id="sex">
                        <option value=""></option>
                        <c:forEach items="${page.genders}" var="gender">
                            <option value="${carlos:forHtmlAttribute(gender.code)}"><carlos:encode value="${gender.label}"/></option>
                        </c:forEach>
                    </select></td>
                </tr>
                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.provider.formDOB"/>:</td>
                    <td><input type="date" name="dob" max="9999-12-31"></td>
                </tr>
                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.provider.formAddress"/>:</td>
                    <td><input type="text" name="address" size="40" maxlength="40"></td>
                </tr>
                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.provider.formHomePhone"/>:</td>
                    <td><input data-carlos-phone="phone" type="text" name="phone" maxlength="40"></td>
                </tr>
                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.provider.formWorkPhone"/>:</td>
                    <td><input data-carlos-phone="phone" type="text" name="workphone" value="" maxlength="40"></td>
                </tr>
                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.provider.formEmail"/>:</td>
                    <td><input type="text" name="email" value=""></td>
                </tr>
                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.provider.formPager"/>:</td>
                    <td><input data-carlos-phone="phone" type="text" name="xml_p_pager" value=""></td>
                </tr>
                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.provider.formCell"/>:</td>
                    <td><input data-carlos-phone="phone" type="text" name="xml_p_cell" value=""></td>
                </tr>
                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.provider.formOtherPhone"/>:</td>
                    <td><input data-carlos-phone="phone" type="text" name="xml_p_phone2" value=""></td>
                </tr>
                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.provider.formFax"/>:</td>
                    <td><input data-carlos-phone="fax" type="text" name="xml_p_fax" value=""></td>
                </tr>
                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.provider.formOhipNo"/>:</td>
                    <td><input type="text" name="ohip_no" maxlength="20"></td>
                </tr>
                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.provider.formRmaNo"/>:</td>
                    <td><input type="text" name="rma_no" maxlength="20"></td>
                </tr>
                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.provider.formBillingNo"/>:</td>
                    <td><input type="text" name="billing_no" maxlength="20"></td>
                </tr>
                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.provider.formHsoNo"/>:</td>
                    <td><input type="text" name="hso_no" maxlength="10"></td>
                </tr>
                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.provider.formSpecialtyCode"/>:</td>
                    <td><input type="text" name="xml_p_specialty_code"></td>
                </tr>
                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.provider.formBillingGroupNo"/>:</td>
                    <td><input type="text" name="xml_p_billinggroup_no" maxlength="4" pattern="[A-Za-z0-9]{4}"
                               title="OHIP group number: 4 letters or digits (0000 for solo billing)"></td>
                </tr>
                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.provider.formCPSIDType"/>:</td>
                    <td>
                        <select name="practitionerNoType" id="practitionerNoType">
                            <option value=""><fmt:message key="admin.providerupdateprovider.selectBelow"/></option>
                            <c:forEach items="${page.practitionerNoTypes}" var="item">
                                <option value="${carlos:forHtmlAttribute(item.code)}"><carlos:encode value="${item.label}"/></option>
                            </c:forEach>
                        </select>
                    </td>
                </tr>
                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.provider.formCPSID"/>:</td>
                    <td><input type="text" name="practitionerNo" id="practitionerNo"></td>
                </tr>

                <c:if test="${page.rmaEnabled}">
                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.providerupdateprovider.defaultClinicNbr"/></td>
                    <td colspan="3">
                        <select name="xml_p_nbr">
                            <c:forEach items="${page.clinicNbrs}" var="nbr">
                                <option value="${carlos:forHtmlAttribute(nbr.code)}"><carlos:encode value="${nbr.label}"/></option>
                            </c:forEach>
                        </select>
                    </td>
                </tr>
                </c:if>

                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.providerupdateprovider.billCenter"/></td>
                    <td><select name="billcenter">
                        <option value=""></option>
                        <c:forEach items="${page.billCenters}" var="bc">
                            <option value="${carlos:forHtmlAttribute(bc.code)}" ${bc.preselected ? 'selected' : ''}><carlos:encode value="${bc.label}"/></option>
                        </c:forEach>
                    </select></td>
                </tr>

                <input type="hidden" name="provider_activity" value="">

                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.provider.formSlpUsername"/>:</td>
                    <td><input type="text" name="xml_p_slpusername"></td>
                </tr>
                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.provider.formSlpPassword"/>:</td>
                    <td><input type="text" name="xml_p_slppassword"></td>
                </tr>
                <tr>
                    <td class="provider-record-label"><fmt:message key="admin.provider.formStatus"/>:</td>
                    <td>
                        <input type="radio" id="statusActive" name="status" value="1" checked><label
                            for="statusActive"><fmt:message key="admin.provider.formStatusActive"/></label>
                        <input type="radio" id="statusInactive" name="status" value="0"><label for="statusInactive"><fmt:message key="admin.provider.formStatusInactive"/></label>
                    </td>
                </tr>
                <tr>
                    <td colspan="2" class="provider-record-actions">
                        <input type="submit" name="submitbtn" value="${carlos:forHtmlAttribute(addProviderLabel)}">
                    </td>
                </tr>
            </table>
        </form>
        <p></p>
    </div>
    </body>
</html>
