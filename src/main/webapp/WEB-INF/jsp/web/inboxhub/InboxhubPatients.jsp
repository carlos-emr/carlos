<%--
    Copyright (c) 2026 CARLOS Contributors.
    Copyright (c) 2023 Magenta Health Inc.
    SPDX-License-Identifier: GPL-3.0-or-later

    Render unmatched counts immediately. Only the authorized sidebar request supplies
    patientRows and patientPage, already filtered and bounded by ManageInboxhubController.
--%>
<%@ page import="io.github.carlos_emr.CarlosProperties" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<div class="category-list" id="inboxPatientCategories" data-patient-page="${carlos:forHtmlAttribute(requestScope.patientPage)}">
    <c:set var="allTypes" value="${!query.doc and !query.lab and !query.hrm}" />
    <c:set var="showHRM" value="${(query.hrm or allTypes) and (query.abnormalBool == null or !query.abnormalBool)}" />

    <c:if test="${ categoryData.unmatchedDocs gt 0 or categoryData.unmatchedLabs gt 0 or categoryData.unmatchedHRMCount gt 0}">
    <!-- Unmatched List Accordion -->
    <div class="accordion mt-1" id="inbox-hub-unmatched-list">
        <div class="accordion-item">
            <h2 class="accordion-header" id="headingUnmatchedList">
                <a class="text-decoration-none accordion-button ${carlos:forHtmlAttribute(param.providerNo eq 0 ? '' : 'collapsed')}" type="button" data-bs-toggle="collapse" data-bs-target="#collapseUnmatched" aria-expanded="false" aria-controls="collapseUnmatched">
                    <fmt:message key="inbox.inboxmanager.msgUnmatched"/>
                </a>
            </h2>
            <div id="collapseUnmatched" class="accordion-collapse collapse ${carlos:forHtmlAttribute(param.providerNo eq 0 ? 'show' : '')}" aria-labelledby="headingUnmatchedList" data-bs-parent="#inbox-hub-unmatched-list">
                <div class="accordion-body my-2 ms-3">
                    <div class="accordion-item border-0">
                        <div class="accordion-header category-list-header d-flex" id="headingUnmatchedAll">
                            <c:set var="unmatchedDocCount" value="${ categoryData.unmatchedDocs }" />
                            <c:set var="unmatchedLabCount" value="${ categoryData.unmatchedLabs }" />
                            <c:set var="unmatchedHrmCount" value="${ categoryData.unmatchedHRMCount }" />
                            <c:set var="totalUnmatchedCount" value="0" />
                            <c:set var="totalUnmatchedCount" value="${totalUnmatchedCount
                                + (query.doc or allTypes ? categoryData.unmatchedDocs : 0)
                                + (query.lab or allTypes ? categoryData.unmatchedLabs : 0)
                                + (showHRM ? categoryData.unmatchedHRMCount : 0)}" />
                            <span class="collapse-btn" data-bs-toggle="collapse" data-bs-target="#collapseUnmatchedAll" aria-expanded="true" aria-controls="collapseUnmatchedAll"></span>
                            <a id="patient0all" href="#" class="text-decoration-none text-wrap text-start collapse-heading btn category-btn py-1 px-0 ms-3" data-patient="0" data-type="all">
                                <fmt:message key="inbox.inboxmanager.msgAll"/> (<span id="patientNumDocs0">${carlos:forHtml(totalUnmatchedCount)}</span>)
                            </a>
                        </div>
                        <div id="collapseUnmatchedAll" class="accordion-collapse collapse show" aria-labelledby="headingUnmatchedAll">
                            <div class="accordion-body collapse-sub-category-list">
                                <ul class="list-unstyled" id="labdoc0showSublist">
                                    <c:if test="${ not empty categoryData.unmatchedDocs and (query.doc or allTypes) }" >
                                    <li>
                                        <a id="patient0docs" href="#" class="btn category-btn text-decoration-none" data-patient="0" data-type="doc" title="<fmt:message key='inboxhub.list.documents'/>">
                                            <fmt:message key="inboxhub.list.documents"/> (<span id="pDocNum_0">${carlos:forHtml(categoryData.unmatchedDocs)}</span>)
                                        </a>
                                    </li>
                                    </c:if>
                                    <c:if test="${ not empty categoryData.unmatchedLabs and (query.lab or allTypes) }" >
                                    <li>
                                        <a id="patient0hl7s" href="#" class="btn category-btn text-decoration-none" data-patient="0" data-type="lab" title="<fmt:message key='inboxhub.form.hl7'/>">
                                            <fmt:message key="inboxhub.form.hl7"/> (<span id="pLabNum_0">${carlos:forHtml(categoryData.unmatchedLabs)}</span>)
                                        </a>
                                    </li>
                                    </c:if>
                                    <c:if test="${ not empty categoryData.unmatchedHRMCount and !CarlosProperties.getInstance().isBritishColumbiaBillingRegion() and showHRM}" >
                                    <li>
                                        <a id="patient0hrms" href="#" class="btn category-btn text-decoration-none" data-patient="0" data-type="hrm" title="<fmt:message key='inboxhub.form.hrm'/>">
                                            <fmt:message key="inboxhub.form.hrm"/> (<span id="pHRMNum_0">${carlos:forHtml(categoryData.unmatchedHRMCount)}</span>)
                                        </a>
                                    </li>
                                    </c:if>
                                </ul>
                            </div>
                        </div>
                    </div>
                </div>
            </div>
        </div>
    </div>
    <!-- End of the Unmatched Accordion -->
    </c:if>
    <c:if test="${ not empty requestScope.patientPage and !query.unmatched}">
    <!-- Matched List Accordion -->
    <div class="accordion mt-1" id="inbox-hub-matched-list">
        <div class="accordion-item">
            <h2 class="accordion-header" id="headingMatchedList">
                <button class="accordion-button" type="button" data-bs-toggle="collapse" data-bs-target="#collapseMatched" aria-expanded="true" aria-controls="collapseMatched">
                    <fmt:message key="inboxhub.form.matched"/>
                </button>
            </h2>
            <div id="collapseMatched" class="accordion-collapse collapse show" aria-labelledby="headingMatchedList" data-bs-parent="#inbox-hub-matched-list">
                <div class="accordion-body my-2 ms-3">
                    <div class="d-flex align-items-center justify-content-between me-3">
                        <button type="button" class="btn btn-sm btn-outline-secondary" data-step="-1"
                                ${requestScope.patientPage eq 1 ? 'disabled' : ''}><fmt:message key="global.previousPage"/></button>
                        <span>${carlos:forHtml(requestScope.patientPage)}</span>
                        <button type="button" class="btn btn-sm btn-outline-secondary" data-step="1"
                                ${requestScope.morePatients ? '' : 'disabled'}><fmt:message key="global.nextPage"/></button>
                    </div>
                    <c:if test="${empty requestScope.patientRows}">
                        <fmt:message key="admin.billingreferralAdmin.msgNoResults"/>
                    </c:if>
                    <c:forEach items="${requestScope.patientRows}" var="patient">
                    <c:set var="patientId" value="${patient.id}" />
                    <c:set var="patientName" value="${ patient.lastName }, ${patient.firstName}" />
                    <%-- HRMs are included in the patient's document count. --%>
                    <c:set var="docCount" value="${ patient.docCount - patient.hrmCount }" />
                    <c:set var="labCount" value="${ patient.labCount }" />
                    <c:set var="hrmCount" value="${ patient.hrmCount }" />
                    <c:set var="numDocs" value="0" />
                    <c:set var="numDocs" value="${numDocs
                                + (query.doc or allTypes ? docCount : 0)
                                + (query.lab or allTypes ? labCount : 0)
                                + (showHRM ? hrmCount : 0)}" />
                    <div class="accordion-item border-0">
                        <div class="accordion-header category-list-header d-flex" id="headingPatient${carlos:forHtmlAttribute(patientId)}MatchedAll">
                            <span class="collapse-btn collapsed" data-bs-toggle="collapse" data-bs-target="#collapsePatient${carlos:forHtmlAttribute(patientId)}MatchedAll" aria-expanded="false" aria-controls="collapsePatient${carlos:forHtmlAttribute(patientId)}MatchedAll"></span>
                            <a id="patient${carlos:forHtmlAttribute(patientId)}all" href="#" class="text-decoration-none text-wrap text-start collapse-heading btn category-btn py-1 px-0 ms-3" data-patient="${carlos:forHtmlAttribute(patientId)}" data-type="all" title="<carlos:encode value='${patientName}' context="htmlAttribute"/>">
                                <carlos:encode value='${patientName}' context="html"/> (<span id="patientNumDocs${carlos:forHtmlAttribute(patientId)}">${carlos:forHtml(numDocs)}</span>)
                            </a>
                        </div>
                        <div id="collapsePatient${carlos:forHtmlAttribute(patientId)}MatchedAll" class="accordion-collapse collapse" aria-labelledby="headingPatient${carlos:forHtmlAttribute(patientId)}MatchedAll">
                            <div class="accordion-body collapse-sub-category-list">
                                <ul class="list-unstyled" id="labdoc${carlos:forHtmlAttribute(patientId)}showSublist">
                                    <c:if test="${not empty docCount and (query.doc or allTypes)}">
                                    <li>
                                        <a id="patient${carlos:forHtmlAttribute(patientId)}docs" href="#" class="btn category-btn text-decoration-none" data-patient="${carlos:forHtmlAttribute(patientId)}" data-type="doc" title="<fmt:message key='inboxhub.list.documents'/>">
                                            <fmt:message key="inboxhub.list.documents"/> (<span id="pDocNum_${carlos:forHtmlAttribute(patientId)}">${carlos:forHtml(docCount)}</span>)
                                        </a>
                                    </li>
                                    </c:if>
                                    <c:if test="${not empty labCount and (query.lab or allTypes)}">
                                    <li>
                                        <a id="patient${carlos:forHtmlAttribute(patientId)}hl7s" href="#" class="btn category-btn text-decoration-none" data-patient="${carlos:forHtmlAttribute(patientId)}" data-type="lab" title="<fmt:message key='inboxhub.form.hl7'/>">
                                            <fmt:message key="inboxhub.form.hl7"/> (<span id="pLabNum_${carlos:forHtmlAttribute(patientId)}">${carlos:forHtml(labCount)}</span>)
                                        </a>
                                    </li>
                                    </c:if>
                                    <c:if test="${not empty hrmCount and !CarlosProperties.getInstance().isBritishColumbiaBillingRegion() and showHRM}">
                                    <li>
                                        <a id="patient${carlos:forHtmlAttribute(patientId)}hrms" href="#" class="btn category-btn text-decoration-none" data-patient="${carlos:forHtmlAttribute(patientId)}" data-type="hrm" title="<fmt:message key='inboxhub.form.hrm'/>">
                                            <fmt:message key="inboxhub.form.hrm"/> (<span id="pHRMNum_${carlos:forHtmlAttribute(patientId)}">${carlos:forHtml(hrmCount)}</span>)
                                        </a>
                                    </li>
                                    </c:if>
                                </ul>
                            </div>
                        </div>
                    </div>
                    </c:forEach>
                </div>
            </div>
        </div>
    </div>
    <!-- End of the Matched Accordion -->
    </c:if>
</div>
