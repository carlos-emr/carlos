<!--
Copyright (c) 2023. Magenta Health Inc. All Rights Reserved.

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
Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA
-->

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:script src="/js/inboxhub/inboxhubForm.js" defer="defer"/>


<input type="hidden" class="totalDocsCount" id="totalDocsCount" value="${carlos:forHtmlAttribute(totalDocsCount)}" />
<input type="hidden" class="totalLabsCount" id="totalLabsCount" value="${carlos:forHtmlAttribute(totalLabsCount)}" />
<input type="hidden" class="totalHRMCount" id="totalHRMCount" value="${carlos:forHtmlAttribute(totalHRMCount)}" />
<input type="hidden" class="totalResultsCount" id="totalResultsCount" value="${carlos:forHtmlAttribute(totalResultsCount)}" />


<!-- Search form Accordion -->
<div class="accordion" id="inbox-hub-search" data-start="inboxhub.form"
     data-ack-toggle="${query.acknowledgedToday and query.status eq 'A' ? 'true' : 'false'}">
    <div class="accordion-item">
        <h2 class="accordion-header" id="headingSearch">
            <button class="accordion-button" type="button" data-bs-toggle="collapse" data-bs-target="#collapseSearch" aria-expanded="true" aria-controls="collapseSearch">
                <fmt:message key="inboxhub.form.search"/>
            </button>
        </h2>
        <div id="collapseSearch" class="accordion-collapse collapse show" aria-labelledby="headingSearch" data-bs-parent="#inbox-hub-search">
            <div class="accordion-body">
                 <form action="${pageContext.request.contextPath}/web/inboxhub/Inboxhub" method="post" id="inboxSearchForm" data-revoke-state="${carlos:forHtmlAttribute(param.inboxhubRevokeState)}" data-on-submit="inboxhub.search-submit">
                    <div class="m-2">
                        <input type="hidden" name="viewMode" id="btnViewMode" value="${query.viewMode ? 'true' : 'false'}">

                        <div class="mb-1">
                            <!--Provider-->
                            <label class="fw-bold text-uppercase">
                                <fmt:message key="inbox.inboxmanager.msgProviders"/>
                            </label>
                            <input type="hidden" name="searchAll" id="searchProviderAll" value="${carlos:forHtmlAttribute(query.searchAll)}"/>
                            <!-- Any Provider -->
                            <div class="form-check">
                                <input class="form-check-input" type="radio" name="providerRadios" value="option1" id="anyProvider" ${query.searchAll eq 'true' ? 'checked' : ''} data-on-click="inboxhub.provider-radio" data-search-all="true"/>
                                <label class="form-check-label" for="anyProvider"><fmt:message key="oscarMDS.search.formAnyProvider"/></label>
                            </div>
                            <!-- No Provier -->
                            <div class="form-check">
                                <input class="form-check-input" type="radio" name="providerRadios" value="option2" id="noProvider" ${query.searchAll eq 'false' ? 'checked' : ''} data-on-click="inboxhub.provider-radio" data-search-all="false"/>
                                <label class="form-check-label" for="noProvider"><fmt:message key="oscarMDS.search.formNoProvider"/></label>
                            </div>
                            <!-- Specific Provider -->
                            <div class="form-check">
                                <input class="form-check-input" type="radio" name="providerRadios" value="option3" id="specificProvider" ${query.searchAll eq '' ? 'checked' : ''} data-on-click="inboxhub.provider-radio" data-search-all="" />
                                <label class="form-check-label" for="specificProvider"><fmt:message key="oscarMDS.search.formSpecificProvider"/></label>
                                <div id="specificProviderId" class="ms-3">
                                    <input type="hidden" name="searchProviderNo" id="findProvider" value="${carlos:forHtmlAttribute(query.searchProviderNo)}"/>
                                    <div class="input-group input-group-sm">
                                        <input class="form-control pe-0 m-1" type="text" id="autocompleteProvider" name="searchProviderName" value="<carlos:encode value='${query.searchProviderName}' context="htmlAttribute"/>" placeholder="<fmt:message key='inboxhub.form.providerPlaceholder'/>"/>
                                    </div>
                                </div>
                            </div>
                        </div>

                        <div class="mb-1">
                            <!--Patient(s)-->
                            <label class="fw-bold text-uppercase">
                                <fmt:message key="inbox.inboxmanager.msgPatinets"/>
                            </label>
                            <!-- All Patients (including unmatched) -->
                            <input type="hidden" name="unmatched" id="unmatchedId" value="${carlos:forHtmlAttribute(query.unmatched)}"/>
                            <div class="form-check">
                                <input class="form-check-input" type="radio" name="patientsRadios" value="patientsOption1" id="allPatients" ${query.unmatched eq 'false' and query.patientFirstName eq '' and query.patientLastName eq '' and query.patientHealthNumber eq '' ? 'checked' : ''} data-on-click="inboxhub.patient-radio" data-unmatched="false"/>
                                <label class="form-check-label" for="allPatients"><fmt:message key="oscarMDS.search.formAllPatients"/></label>
                            </div>
                            <!-- Unmatched to Existing Patient -->
                            <div class="form-check">
                                <input class="form-check-input" type="radio" name="patientsRadios" value="patientsOption2" id="unmatchedPatients" ${query.unmatched eq 'true' ? 'checked' : ''} data-on-click="inboxhub.patient-radio" data-unmatched="true" />
                                <label class="form-check-label" for="unmatchedPatients"><fmt:message key="oscarMDS.search.formExistingPatient"/></label>
                            </div>
                            <!-- Specific Patient(s) -->
                            <div class="form-check">
                                <input class="form-check-input" type="radio" name="patientsRadios" value="patientsOption3" id="specificPatients" ${query.unmatched eq 'false' and (query.patientFirstName ne '' or query.patientLastName ne '' or query.patientHealthNumber ne '') ? 'checked' : ''} data-on-click="inboxhub.patient-radio" data-unmatched="false"/>
                                <label class="form-check-label" for="specificPatients"><fmt:message key="oscarMDS.search.formSpecificPatients"/></label> <br>
                                <div id="specificPatientsId" class="d-grid ms-3">
                                    <div class="input-group input-group-sm">
                                        <input class="form-control pe-0 m-1" type="text" name="patientFirstName" id="inputFirstName" value="<carlos:encode value='${query.patientFirstName}' context="htmlAttribute"/>" placeholder="<fmt:message key='admin.provider.formFirstName'/>"/>
                                    </div>
                                    <div class="input-group input-group-sm">
                                        <input class="form-control pe-0 mb-1 mx-1" type="text" name="patientLastName" id="inputLastName" value="<carlos:encode value='${query.patientLastName}' context="htmlAttribute"/>" placeholder="<fmt:message key='admin.provider.formLastName'/>"/>
                                    </div>
                                    <div class="input-group input-group-sm">
                                        <input class="form-control pe-0 mb-1 mx-1" type="text" name="patientHealthNumber" id="inputHIN" value="<carlos:encode value='${query.patientHealthNumber}' context="htmlAttribute"/>" placeholder="<fmt:message key='oscarMDS.index.msgHealthNumber'/>"/>
                                    </div>
                                    <div class="text-danger d-none ms-1" id="specificPatientErrorMessage"><fmt:message key="inboxhub.form.specificPatientError"/></div>
                                </div>
                            </div>
                        </div>

                        <div class="mb-1">
                            <!-- Date Range-->
                            <label class="fw-bold text-uppercase">
                                <fmt:message key="inbox.inboxmanager.msgDateRange"/>
                            </label>
                            <div id="dateId" class="inbox-form-date-range">
                                <div class="inbox-form-datepicker-wrapper mb-1 d-flex">
                                    <label class="my-auto pe" for="startDate"><fmt:message key="inboxhub.form.startDate"/></label>
                                    <div class="input-group input-group-sm d-inline-flex">
                                        <input class="form-control pe-0 inbox-form-datepicker-input" type="text" placeholder="<fmt:message key='inboxhub.form.datePlaceholder'/>" id="startDate" name="startDate" value="${carlos:forHtmlAttribute(query.startDate)}"/>
                                        <span class="input-group-text" for="startDate" id="startDateIcon"><i class="fa-solid fa-calendar"></i></span>
                                    </div>
                                    <i class="fa-solid fa-circle-xmark clear-btn" aria-hidden="true" id="clearStartDate"></i>
                                </div>
                                <div class="inbox-form-datepicker-wrapper d-flex">
                                    <label class="my-auto" for="endDate"><fmt:message key="inboxhub.form.endDate"/></label>
                                    <div class="input-group input-group-sm d-inline-flex">
                                        <input class="form-control pe-0 inbox-form-datepicker-input" type="text" placeholder="<fmt:message key='inboxhub.form.datePlaceholder'/>" id="endDate" name="endDate" value="${carlos:forHtmlAttribute(query.endDate)}"/>
                                        <span class="input-group-text" for="endDate" id="endDateIcon"><i class="fa-solid fa-calendar"></i></span>
                                    </div>
                                    <i class="fa-solid fa-circle-xmark clear-btn" aria-hidden="true" id="clearEndDate"></i>
                                </div>
                            </div>
                        </div>

                        <div class="mb-1">
                            <!--Type-->
                            <label class="fw-bold text-uppercase">
                                <fmt:message key="inbox.inboxmanager.msgType"/>
                            </label>
                            <div class="form-check">
                                <input type="checkbox" class="form-check-input" name="doc" value="true" ${query.doc || (!query.doc && !query.lab && !query.hrm) ? 'checked' : ''} id="btnDoc" autocomplete="off">
                                <label class="form-check-label" for="btnDoc"><fmt:message key="inbox.inboxmanager.msgTypeDocs"/></label><br>
                            </div>
                            <div class="form-check">
                                <input type="checkbox" class="form-check-input" name="lab" value="true" ${query.lab || (!query.doc && !query.lab && !query.hrm) ? 'checked' : ''} id="btnLab" autocomplete="off">
                                <label class="form-check-label" for="btnLab"><fmt:message key="inbox.inboxmanager.msgTypeLabs"/></label><br>
                            </div>

                            <c:if test="${!bcBillingRegion}">
                                <div class="form-check">
                                    <input type="checkbox" class="form-check-input" name="hrm" value="true" ${query.hrm || (!query.doc && !query.lab && !query.hrm) ? 'checked' : ''} id="btnHRM" autocomplete="off">
                                    <label class="form-check-label" for="btnHRM"><fmt:message key="inbox.inboxmanager.msgTypeHRM"/></label><br>
                                </div>
                            </c:if>
                        </div>

                        <div class="mb-1">
                            <!--Review Status-->
                            <label class="fw-bold text-uppercase">
                                <fmt:message key="inbox.inboxmanager.msgReviewStatus"/>
                            </label>
                            <input type="hidden" name="status" id="statusId" value="${carlos:forHtmlAttribute(query.status)}"/>
                            <%-- The toolbar's Acknowledged-today toggle, kept in the form so the Search button's
                                 full-page submit keeps it too (otherwise status=A comes back unbounded and pages in
                                 the whole acknowledged history). Disabled, and so never sent, while the toggle is off;
                                 syncAcknowledgedTodayField() keeps it in step with ackToggleState. --%>
                            <input type="hidden" name="acknowledgedToday" id="acknowledgedTodayId" value="true"
                                ${query.acknowledgedToday and query.status eq 'A' ? '' : 'disabled'}/>
                            <div class="form-check">
                                <input type="radio" class="form-check-input" name="statusReview" id="statusAll" value="All"
                                    ${empty query.status ? 'checked' : ''} data-on-click="inboxhub.status-radio" data-status="">
                                <label class="form-check-label" for="statusAll"><fmt:message key="inbox.inboxmanager.msgAll"/></label>
                            </div>
                            <div class="form-check">
                                <input type="radio" class="form-check-input" name="statusReview" id="statusNew" value="N"
                                    ${query.status eq 'N' ? 'checked' : ''} data-on-click="inboxhub.status-radio" data-status="N">
                                <label class="form-check-label" for="statusNew"><fmt:message key="inbox.inboxmanager.msgNew"/></label>
                            </div>
                            <div class="form-check">
                                <input type="radio" class="form-check-input" name="statusReview" id="statusAcknowledged" value="A"
                                    ${query.status eq 'A' ? 'checked' : ''} data-on-click="inboxhub.status-radio" data-status="A">
                                <label class="form-check-label" for="statusAcknowledged"><fmt:message key="inbox.inboxmanager.msgAcknowledged"/></label>
                            </div>
                            <div class="form-check">
                                <input type="radio" class="form-check-input" name="statusReview" id="statusFiled" value="F"
                                    ${query.status eq 'F' ? 'checked' : ''} data-on-click="inboxhub.status-radio" data-status="F">
                                <label class="form-check-label" for="statusFiled"><fmt:message key="inbox.inboxmanager.msgFiled"/></label>
                            </div>
                        </div>

                        <div class="mb-2">
                            <!--Abnormal-->
                            <label class="fw-bold text-uppercase">
                                <fmt:message key="inbox.inboxmanager.msgResultStatus"/>
                            </label>
                            <input type="hidden" name="abnormal" id="abnormalId" value="${carlos:forHtmlAttribute(query.abnormal)}"/>
                            <div class="form-check">
                                <input type="radio" class="form-check-input" name="abnormalResult" id="abnormalAll" value="All"
                                    ${query.abnormal eq 'all' ? 'checked' : ''} data-on-click="inboxhub.abnormal-radio" data-abnormal="all">
                                <label class="form-check-label" for="abnormalAll"><fmt:message key="inbox.inboxmanager.msgAll"/></label>
                            </div>
                            <div class="form-check">
                                <input type="radio" class="form-check-input" name="abnormalResult" id="Abnormal" value="Abnormal"
                                    ${query.abnormal eq 'abnormalOnly' ? 'checked' : ''} data-on-click="inboxhub.abnormal-radio" data-abnormal="abnormalOnly">
                                <label class="form-check-label" for="Abnormal"><fmt:message key="global.abnormal"/></label>
                            </div>
                            <div class="form-check">
                                <input type="radio" class="form-check-input" name="abnormalResult" id="abnormalNormal" value="Normal"
                                    ${query.abnormal eq 'normalOnly' ? 'checked' : ''} data-on-click="inboxhub.abnormal-radio" data-abnormal="normalOnly">
                                <label class="form-check-label" for="abnormalNormal"><fmt:message key="inbox.inboxmanager.msgNormal"/></label>
                            </div>
                        </div>

                        <!--Search Button-->
                        <div class="d-grid gap-1">
                            <button id="inboxhubFormSearchBtn" class="btn btn-primary btn-sm" type="submit" value='<fmt:message key="oscarMDS.search.btnSearch"/>'>
                                <span id="inboxhubFormSearchSpinner" class="spinner-border spinner-border-sm" role="status" aria-hidden="true" style="display: none;"></span>
                                <span id="inboxhubFormSearchText"><fmt:message key="oscarMDS.search.btnSearch"/></span>
                            </button>
                            <button type="button" class="btn btn-secondary btn-sm" data-on-click="inboxhub.reset"><fmt:message key="inboxhub.form.btnReset"/></button>
                        </div>
                    </div>
                </form>
            </div>
        </div>
    </div>
</div>
<!-- End of the Search form Accordion -->

<div id="inboxhubPatientSidebar" aria-live="polite">
    <button type="button" class="btn btn-sm btn-link" id="clearInboxhubPatient" hidden>
        <fmt:message key="inboxhub.form.clearPatientFilter"/>
    </button>
    <div class="text-danger" id="patientPageError" role="alert" hidden>
        <fmt:message key="inboxhub.form.ajaxError"/>
        <button type="button" class="btn btn-sm btn-outline-secondary" id="retryPatientPage">
            <fmt:message key="inboxhub.form.retryLoad"/>
        </button>
    </div>
    <span id="patientPageSpinner" class="spinner-border spinner-border-sm m-2" role="status" hidden>
        <span class="visually-hidden"><fmt:message key="inboxhub.list.loadingSearchResults"/></span>
    </span>
    <jsp:include page="InboxhubPatients.jsp"/>
</div>

