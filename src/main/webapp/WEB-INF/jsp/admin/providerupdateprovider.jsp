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
  Purpose: Administration > Update Provider Record form (admin.provider edit).
  Features: edits the provider identity, contact, billing (OHIP number,
    specialty code, four-character OHIP group number: letters or digits,
    0000 for solo billing) and security settings, then posts to
    /admin/ProviderUpdate.
  Model: page (ProviderUpdateFormViewModel), prepared by ProviderUpdateFormViewModelAssembler.
  Script: /js/admin/providerUpdateForm.js.
  @since 2026-08-04
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8"/>
        <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
        <title><fmt:message key="admin.providerupdateprovider.title"/></title>
        <carlos:stylesheet href="/web.css"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/admin/providerUpdateForm.js" defer="defer"/>
    </head>

    <body style="margin-top: 0; margin-left: 0; margin-right: 0;">
        <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>
        <c:choose>
            <c:when test="${not page.found}">
                <div style="text-align: center;">
                    <table style="border: 0; border-spacing: 0; width: 100%;" role="presentation">
                        <tr style="background-color: #486ebd;">
                            <th><span style="font-family: Helvetica, Arial, sans-serif; color: #FFFFFF;"><fmt:message key="admin.providerupdateprovider.description"/></span></th>
                        </tr>
                    </table>
                    <p><fmt:message key="admin.provider.notFound"/></p>
                </div>
            </c:when>
            <c:otherwise>
                <div style="text-align: center;">
                    <table style="border: 0; border-spacing: 0; width: 100%;" role="presentation">
                        <tr style="background-color: #486ebd;">
                            <th><span style="font-family: Helvetica, Arial, sans-serif; color: #FFFFFF;"><fmt:message key="admin.providerupdateprovider.description"/></span></th>
                        </tr>
                    </table>

                    <form method="post"
                          action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/admin/ProviderUpdate"
                          name="updatearecord"
                          data-start="admin.providerUpdateForm"
                          data-settings="${carlos:forJsonAttribute(page.settings)}"
                          data-on-submit="admin.providerUpdateForm.submit">

                        <table style="border: 0; border-spacing: 0; width: 100%;" role="presentation">
                            <tr>
                                <td style="width: 50%; text-align: right;"><fmt:message key="admin.provider.formProviderNo"/>:</td>
                                <td style="text-align: left;">
                                    <carlos:encode value="${page.providerNo}" context="html"/>
                                    <input type="hidden" name="provider_no" value="${carlos:forHtmlAttribute(page.providerNo)}">
                                </td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formLastName"/>:</td>
                                <td style="text-align: left;"><input type="text" name="last_name"
                                           value="${carlos:forHtmlAttribute(page.lastName)}" maxlength="30"></td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formFirstName"/>:</td>
                                <td style="text-align: left;"><input type="text" name="first_name"
                                           value="${carlos:forHtmlAttribute(page.firstName)}" maxlength="30"></td>
                            </tr>

                            <c:if test="${page.multisitesEnabled}">
                                <tr>
                                    <td style="text-align: right;"><fmt:message key="admin.provider.sitesAssigned"/><span style="color: red;">:</span></td>
                                    <td style="text-align: left;">
                                        <%-- A browser sends nothing for a box without a tick. With this empty value the list arrives even then. --%>
                                        <input type="hidden" name="sites" value="">
                                        <c:forEach var="site" items="${page.sites}">
                                            <input type="checkbox" name="sites"
                                                   value="${carlos:forHtmlAttribute(site.siteId)}"
                                                   ${site.checked ? 'checked="checked"' : ''}
                                                   ${site.disabled ? 'disabled="disabled"' : ''}>
                                            <carlos:encode value="${site.siteName}" context="html"/><br/>
                                        </c:forEach>
                                    </td>
                                </tr>
                            </c:if>

                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formType"/>:</td>
                                <td style="text-align: left;">
                                    <select id="provider_type" name="provider_type" data-on-change="admin.providerUpdateForm.providerType">
                                        <c:forEach var="opt" items="${page.providerTypeOptions}">
                                            <option value="${carlos:forHtmlAttribute(opt.optionValue)}" ${opt.selected ? 'selected="selected"' : ''}><carlos:encode value="${opt.label}" context="html"/></option>
                                        </c:forEach>
                                    </select>
                                </td>
                            </tr>
                            <tr class="supervisor" style="${page.resident ? '' : 'display:none'}">
                                <td style="text-align: right;"><fmt:message key="admin.providerupdateprovider.assignedSupervisor"/></td>
                                <td style="text-align: left;">
                                    <select id="supervisor" name="supervisor">
                                        <option value=""><fmt:message key="admin.providerupdateprovider.pleaseAssignSupervisor"/></option>
                                        <c:forEach var="sup" items="${page.supervisors}">
                                            <option value="${carlos:forHtmlAttribute(sup.optionValue)}" ${sup.selected ? 'selected="selected"' : ''}><carlos:encode value="${sup.label}" context="html"/></option>
                                        </c:forEach>
                                    </select>
                                </td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formSpecialty"/>:</td>
                                <td style="text-align: left;"><input type="text" name="specialty"
                                           value="${carlos:forHtmlAttribute(page.specialty)}" maxlength="40"></td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formTeam"/>:</td>
                                <td style="text-align: left;"><input type="text" name="team"
                                           value="${carlos:forHtmlAttribute(page.team)}" maxlength="20"></td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formSex"/>:</td>
                                <td style="text-align: left;">
                                    <select name="sex" id="sex">
                                        <option value=""></option>
                                        <c:forEach var="sexOpt" items="${page.sexOptions}">
                                            <option value="${carlos:forHtmlAttribute(sexOpt.optionValue)}" ${sexOpt.selected ? 'selected="selected"' : ''}><carlos:encode value="${sexOpt.label}" context="html"/></option>
                                        </c:forEach>
                                    </select>
                                </td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formDOB"/>:</td>
                                <td style="text-align: left;"><input type="date" name="dob"
                                           value="${carlos:forHtmlAttribute(page.dob)}" max="9999-12-31"></td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formAddress"/>:</td>
                                <td style="text-align: left;"><input type="text" name="address"
                                           value="${carlos:forHtmlAttribute(page.address)}" size="40" maxlength="40"></td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formHomePhone"/>:</td>
                                <td style="text-align: left;"><input data-carlos-phone="phone" type="text" name="phone"
                                           value="${carlos:forHtmlAttribute(page.phone)}"></td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formWorkPhone"/>:</td>
                                <td style="text-align: left;"><input data-carlos-phone="phone" type="text" name="workphone"
                                           value="${carlos:forHtmlAttribute(page.workPhone)}" maxlength="50"></td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formEmail"/>:</td>
                                <td style="text-align: left;"><input type="text" name="email"
                                           value="${carlos:forHtmlAttribute(page.email)}" maxlength="50"></td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formPager"/>:</td>
                                <td style="text-align: left;"><input data-carlos-phone="phone" type="text" name="xml_p_pager"
                                           value="${carlos:forHtmlAttribute(page.pager)}"></td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formCell"/>:</td>
                                <td style="text-align: left;"><input data-carlos-phone="phone" type="text" name="xml_p_cell"
                                           value="${carlos:forHtmlAttribute(page.cell)}"></td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formOtherPhone"/>:</td>
                                <td style="text-align: left;"><input data-carlos-phone="phone" type="text" name="xml_p_phone2"
                                           value="${carlos:forHtmlAttribute(page.phone2)}"></td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formFax"/>:</td>
                                <td style="text-align: left;"><input data-carlos-phone="fax" type="text" name="xml_p_fax"
                                           value="${carlos:forHtmlAttribute(page.fax)}"></td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formOhipNo"/>:</td>
                                <td style="text-align: left;"><input type="text" name="ohip_no"
                                           value="${carlos:forHtmlAttribute(page.ohipNo)}" maxlength="20"></td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formRmaNo"/>:</td>
                                <td style="text-align: left;"><input type="text" name="rma_no"
                                           value="${carlos:forHtmlAttribute(page.rmaNo)}" maxlength="20"></td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formBillingNo"/>:</td>
                                <td style="text-align: left;"><input type="text" name="billing_no"
                                           value="${carlos:forHtmlAttribute(page.billingNo)}" maxlength="20"></td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formHsoNo"/>:</td>
                                <td style="text-align: left;"><input type="text" name="hso_no"
                                           value="${carlos:forHtmlAttribute(page.hsoNo)}" maxlength="10"></td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formStatus"/>:</td>
                                <td style="text-align: left;">
                                    <input type="radio" id="statusActive" name="status" value="1" ${page.activeStatus ? 'checked="checked"' : ''}><label
                                        for="statusActive"><fmt:message key="admin.provider.formStatusActive"/></label>
                                    <input type="radio" id="statusInactive" name="status" value="0" ${page.activeStatus ? '' : 'checked="checked"'}><label
                                        for="statusInactive"><fmt:message key="admin.provider.formStatusInactive"/></label>
                                </td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formSpecialtyCode"/>:</td>
                                <td style="text-align: left;"><input type="text" name="xml_p_specialty_code"
                                           value="${carlos:forHtmlAttribute(page.specialtyCode)}"></td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formBillingGroupNo"/>:</td>
                                <td style="text-align: left;"><input type="text" name="xml_p_billinggroup_no"
                                           value="${carlos:forHtmlAttribute(page.billingGroupNo)}"
                                           maxlength="4" pattern="[A-Za-z0-9]{4}"
                                           title="OHIP group number: 4 letters or digits (0000 for solo billing)"></td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formCPSIDType"/>:</td>
                                <td style="text-align: left;">
                                    <select name="practitionerNoType" id="practitionerNoType">
                                        <option value=""><fmt:message key="admin.providerupdateprovider.selectBelow"/></option>
                                        <c:choose>
                                            <c:when test="${page.lookupListAvailable}">
                                                <c:forEach var="llItem" items="${page.practitionerTypes}">
                                                    <option data-retired="${llItem.retired ? 'true' : 'false'}"
                                                            value="${carlos:forHtmlAttribute(llItem.optionValue)}"
                                                            ${llItem.selected ? 'selected="selected"' : ''}><carlos:encode value="${llItem.label}" context="html"/><c:if test="${llItem.retired}"> (<fmt:message key="admin.provider.formStatusInactive"/>)</c:if></option>
                                                </c:forEach>
                                            </c:when>
                                            <c:otherwise>
                                                <option value=""><fmt:message key="admin.providerupdateprovider.noneAvailable"/></option>
                                            </c:otherwise>
                                        </c:choose>
                                    </select>
                                </td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formCPSID"/>:</td>
                                <td style="text-align: left;"><input type="text" name="practitionerNo"
                                           value="${carlos:forHtmlAttribute(page.practitionerNo)}" maxlength="10"></td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formOfficialFirstName"/>:</td>
                                <td style="text-align: left;"><input type="text" name="officialFirstName"
                                           value="${carlos:forHtmlAttribute(page.officialFirstName)}" maxlength="255"></td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formOfficialSecondName"/>:</td>
                                <td style="text-align: left;"><input type="text" name="officialSecondName"
                                           value="${carlos:forHtmlAttribute(page.officialSecondName)}" maxlength="255"></td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formOfficialLastName"/>:</td>
                                <td style="text-align: left;"><input type="text" name="officialLastName"
                                           value="${carlos:forHtmlAttribute(page.officialLastName)}" maxlength="255"></td>
                            </tr>
                            <c:if test="${page.rmaEnabled}">
                                <tr>
                                    <td style="text-align: right;"><fmt:message key="admin.providerupdateprovider.defaultClinicNbr"/></td>
                                    <td style="text-align: left;">
                                        <select name="xml_p_nbr">
                                            <c:forEach var="nbr" items="${page.clinicNbrs}">
                                                <option value="${carlos:forHtmlAttribute(nbr.optionValue)}" ${nbr.selected ? 'selected="selected"' : ''}><carlos:encode value="${nbr.label}" context="html"/></option>
                                            </c:forEach>
                                        </select>
                                    </td>
                                </tr>
                            </c:if>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.providerupdateprovider.billCenter"/></td>
                                <td style="text-align: left;">
                                    <select name="billcenter">
                                        <option value=""></option>
                                        <c:forEach var="bc" items="${page.billCenters}">
                                            <option value="${carlos:forHtmlAttribute(bc.optionValue)}" ${bc.selected ? 'selected="selected"' : ''}><carlos:encode value="${bc.label}" context="html"/></option>
                                        </c:forEach>
                                    </select>
                                </td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formSlpUsername"/>:</td>
                                <td style="text-align: left;"><input type="text" name="xml_p_slpusername"
                                           value="${carlos:forHtmlAttribute(page.slpUsername)}"></td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.provider.formSlpPassword"/>:</td>
                                <td style="text-align: left;"><input type="text" name="xml_p_slppassword"
                                           value="${carlos:forHtmlAttribute(page.slpPassword)}"></td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><fmt:message key="provider.login.title.confidentiality"/>:</td>
                                <td style="text-align: left;"><input type="text" readonly="readonly" name="signed_confidentiality"
                                           value="${carlos:forHtmlAttribute(page.signedConfidentiality)}"></td>
                            </tr>
                            <tr>
                                <td colspan="2" style="text-align: center;">
                                    <input type="hidden" name="provider_activity" value="">
                                    <input type="submit" name="subbutton" value="<fmt:message key='admin.providerupdateprovider.btnSubmit'/>">
                                </td>
                            </tr>
                        </table>
                    </form>
                </div>
            </c:otherwise>
        </c:choose>
    </body>
</html>
