<%--

    Copyright (c) 2007 Peter Hutten-Czapski based on OSCAR general requirements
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
<security:oscarSec roleName="<%=roleName$%>"
                   objectName="_admin" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="canWriteClinicAdmin" value="${false}"/>
<security:oscarSec roleName="${sessionScope.userrole},${sessionScope.user}" objectName="_admin" rights="w"><c:set var="canWriteClinicAdmin" value="${true}"/></security:oscarSec>

<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
    <head>
        <meta charset="UTF-8"/>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="admin.admin.clinicAdmin"/></title>
        <script src="${pageContext.request.contextPath}/js/global.js"></script>
        <script src="${pageContext.request.contextPath}/share/javascript/Oscar.js"></script>
        <link href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet" type="text/css">
    </head>
    <body class="BodyStyle bg-light">
    <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>
    <div class="container py-3" style="max-width: 880px;">
        <h4 class="mb-3"><fmt:message key="admin.admin.clinicAdmin"/></h4>
        <c:if test="${saved}">
            <div class="alert alert-success py-2" role="status">Clinic information and clinical settings saved.</div>
        </c:if>
        <div class="card card-body bg-white shadow-sm">
            <form action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/admin/ManageClinicUpdate" method="post">
                <input type="hidden" name="id" value="${carlos:forHtmlAttribute(clinic.id)}"/>
                <input type="hidden" name="status" value="A"/>

                <div class="row g-3">
                    <div class="col-md-6">
                        <label class="form-label" for="clinicName"><fmt:message key="admin.provider.clinicName"/></label>
                        <input class="form-control" type="text" name="clinicName" id="clinicName" value="${carlos:forHtmlAttribute(clinic.clinicName)}" />
                    </div>
                    <div class="col-md-6">
                        <label class="form-label" for="clinicAddress"><fmt:message key="admin.provider.formAddress"/></label>
                        <input class="form-control" type="text" name="clinicAddress" id="clinicAddress" value="${carlos:forHtmlAttribute(clinic.clinicAddress)}" />
                    </div>
                    <div class="col-md-4">
                        <label class="form-label" for="clinicCity"><fmt:message key="oscarReport.oscarReportCatchment.msgCity"/></label>
                        <input class="form-control" type="text" name="clinicCity" id="clinicCity" value="${carlos:forHtmlAttribute(clinic.clinicCity)}" />
                    </div>
                    <div class="col-md-4">
                        <label class="form-label" for="clinicProvince"><fmt:message key="demographic.demographicaddrecordhtm.formprovince"/></label>
                        <input class="form-control" type="text" name="clinicProvince" id="clinicProvince" value="${carlos:forHtmlAttribute(clinic.clinicProvince)}" />
                    </div>
                    <div class="col-md-4">
                        <label class="form-label" for="clinicPostal"><fmt:message key="oscarReport.oscarReportCatchment.msgPostal"/></label>
                        <input class="form-control" type="text" name="clinicPostal" id="clinicPostal" value="${carlos:forHtmlAttribute(clinic.clinicPostal)}" />
                    </div>
                    <div class="col-md-4">
                        <label class="form-label" for="clinicPhone"><fmt:message key="appointment.addappointment.msgPhone"/></label>
                        <input class="form-control" data-carlos-phone="phone" type="text" name="clinicPhone" id="clinicPhone" value="${carlos:forHtmlAttribute(clinic.clinicPhone)}" />
                    </div>
                    <div class="col-md-4">
                        <label class="form-label" for="clinicFax"><fmt:message key="admin.provider.formFax"/></label>
                        <input class="form-control" data-carlos-phone="fax" type="text" name="clinicFax" id="clinicFax" value="${carlos:forHtmlAttribute(clinic.clinicFax)}" />
                    </div>
                    <div class="col-md-4">
                        <label class="form-label" for="clinicLocationCode"><fmt:message key="location"/>&nbsp;<fmt:message key="billing.billingDigSearch.formCode"/></label>
                        <input class="form-control" type="text" name="clinicLocationCode" id="clinicLocationCode" value="${carlos:forHtmlAttribute(clinic.clinicLocationCode)}" />
                    </div>
                    <div class="col-md-6" title="<fmt:message key="admin.clinicAdmin.multiPhoneTitle"/>">
                        <label class="form-label" for="clinicDelimPhone"><fmt:message key="appointment.addappointment.msgPhone"/>|<fmt:message key="appointment.addappointment.msgPhone"/></label>
                        <input class="form-control" data-carlos-phone="phone-list" type="text" name="clinicDelimPhone" id="clinicDelimPhone" value="${carlos:forHtmlAttribute(clinic.clinicDelimPhone)}" />
                    </div>
                    <div class="col-md-6" title="<fmt:message key="admin.clinicAdmin.multiFaxTitle"/>">
                        <label class="form-label" for="clinicDelimFax"><fmt:message key="admin.provider.formFax"/>|<fmt:message key="admin.provider.formFax"/></label>
                        <input class="form-control" data-carlos-phone="fax-list" type="text" name="clinicDelimFax" id="clinicDelimFax" value="${carlos:forHtmlAttribute(clinic.clinicDelimFax)}" />
                    </div>
                </div>

                <hr class="my-4"/>
                <h5 class="mb-3">Clinical Feature Settings</h5>
                <input type="hidden" name="clinicSettingsSubmitted" value="true"/>
                <div class="row g-3">
                    <div class="col-md-6">
                        <div class="form-check">
                            <input class="form-check-input" type="checkbox" name="enableDigitalSignatures"
                                   id="clinicEnableDigitalSignatures" value="true"
                                   ${clinicSettings.enableDigitalSignatures ? 'checked' : ''} />
                            <label class="form-check-label" for="clinicEnableDigitalSignatures">
                                Enable Digital Signatures (Rx, Consultations, eForms)
                            </label>
                        </div>
                    </div>
                    <div class="col-md-6">
                        <div class="form-check">
                            <input class="form-check-input" type="checkbox" name="enableGroupNotes"
                                   id="clinicEnableGroupNotes" value="true"
                                   ${clinicSettings.enableGroupNotes ? 'checked' : ''} />
                            <label class="form-check-label" for="clinicEnableGroupNotes">
                                Enable Group Notes
                            </label>
                        </div>
                    </div>
                    <div class="col-md-6">
                        <div class="form-check">
                            <input class="form-check-input" type="checkbox" name="enableEncounterTime"
                                   id="clinicEnableEncounterTime" value="true"
                                   ${clinicSettings.enableEncounterTime ? 'checked' : ''} />
                            <label class="form-check-label" for="clinicEnableEncounterTime">
                                Enable Encounter Time Entry
                            </label>
                        </div>
                    </div>
                    <div class="col-md-6">
                        <label class="form-label" for="clinicRxInteractionWarningLevel">
                            Default Rx Interaction Warning Level
                        </label>
                        <select class="form-select" name="rxInteractionWarningLevel" id="clinicRxInteractionWarningLevel">
                            <option value="0" ${clinicSettings.rxInteractionWarningLevel == 0 ? 'selected' : ''}>Not Specified (Show All)</option>
                            <option value="1" ${clinicSettings.rxInteractionWarningLevel == 1 ? 'selected' : ''}>Low (Minor, Moderate, Major)</option>
                            <option value="2" ${clinicSettings.rxInteractionWarningLevel == 2 ? 'selected' : ''}>Medium (Moderate, Major)</option>
                            <option value="3" ${clinicSettings.rxInteractionWarningLevel == 3 ? 'selected' : ''}>High (Major Only)</option>
                            <option value="4" ${clinicSettings.rxInteractionWarningLevel == 4 ? 'selected' : ''}>None (Suppress Warnings)</option>
                        </select>
                    </div>
                </div>

                <c:if test="${canWriteClinicAdmin}">
                    <div class="mt-4">
                        <input type="submit" value="<fmt:message key="global.btnSubmit"/>" class="btn btn-primary">
                    </div>
                </c:if>
            </form>
        </div>
    </div>
    </body>
</html>
