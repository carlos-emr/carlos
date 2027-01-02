<%--

    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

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
    1-Click Clinical Program Referral Form.
    Full HTML5 document so CsrfGuardScriptInjectionFilter injects CSRFGuard tokens.

    @since 2026-12-13
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1"/>
    <title>Refer Patient to Clinical Program</title>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/programs/programReferralForm.js" defer="defer"/>
</head>
<body class="bg-light">
<div class="container py-3" style="max-width: 720px;"
     data-start="programs.referralForm"
     data-referral-saved="${referralSaved ? 'true' : 'false'}"
     data-demographic-no="${carlos:forHtmlAttribute(empty referralForm.demographicNo ? '0' : referralForm.demographicNo)}">
    <div class="d-flex justify-content-between align-items-center mb-3">
        <div>
            <h4 class="mb-0">Refer Patient to Clinical Program</h4>
            <c:if test="${not empty patientDisplayName}">
                <small class="text-muted">Patient: <strong>${carlos:forHtml(patientDisplayName)}</strong> (#${carlos:forHtml(referralForm.demographicNo)})</small>
            </c:if>
        </div>
        <a class="btn btn-outline-secondary btn-sm" href="${pageContext.request.contextPath}/programs/ProgramWaitlist">Programs &amp; Waitlist</a>
    </div>

    <c:if test="${not empty actionMessages}">
        <div class="alert alert-success py-2" role="status">
            <c:forEach var="msg" items="${actionMessages}">
                <div>${carlos:forHtml(msg)}</div>
            </c:forEach>
        </div>
    </c:if>
    <c:if test="${not empty actionErrors}">
        <div class="alert alert-danger py-2" role="alert">
            <c:forEach var="err" items="${actionErrors}">
                <div>${carlos:forHtml(err)}</div>
            </c:forEach>
        </div>
    </c:if>

    <div class="card shadow-sm">
        <div class="card-body">
            <form action="${pageContext.request.contextPath}/programs/ProgramReferralSave" method="post">
                <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(referralForm.demographicNo)}"/>

                <div class="mb-3">
                    <label for="refProgramId" class="form-label fw-semibold">Clinical Program</label>
                    <select id="refProgramId" name="programId" class="form-select" required data-on-change="programs.referralProgram">
                        <option value="">-- Select Program --</option>
                        <c:forEach var="prog" items="${availablePrograms}">
                            <option value="${carlos:forHtmlAttribute(prog.id)}"
                                    data-confidential="${prog.confidential ? 'true' : 'false'}"
                                    data-waitlist="${prog.waitlistEnabled ? 'true' : 'false'}"
                                    data-at-capacity="${atCapacityFlags[prog.id] == true}"
                                    data-enrolled="${carlos:forHtmlAttribute(visibleEnrolledCounts[prog.id])}"
                                    data-capacity="${carlos:forHtmlAttribute(visibleCapacities[prog.id])}"
                                    <c:if test="${referralForm.programId == prog.id}">selected</c:if>>
                                ${carlos:forHtml(prog.name)}
                                <c:if test="${prog.confidential}"> [Confidential]</c:if>
                            </option>
                        </c:forEach>
                    </select>
                    <div id="capacityWarning" class="alert alert-warning py-2 mt-2 d-none" role="alert"></div>
                </div>

                <div class="row g-3 mb-3">
                    <div class="col-md-6">
                        <label for="refPriority" class="form-label fw-semibold">Priority</label>
                        <select id="refPriority" name="priority" class="form-select">
                            <option value="ROUTINE" <c:if test="${empty referralForm.priority or referralForm.priority == 'ROUTINE'}">selected</c:if>>Routine</option>
                            <option value="PRIORITY" <c:if test="${referralForm.priority == 'PRIORITY'}">selected</c:if>>Priority</option>
                            <option value="URGENT" <c:if test="${referralForm.priority == 'URGENT'}">selected</c:if>>Urgent</option>
                        </select>
                    </div>
                    <div class="col-md-6">
                        <label for="refAssignedProvider" class="form-label fw-semibold">Assign To (optional)</label>
                        <select id="refAssignedProvider" name="assignedProviderNo" class="form-select">
                            <option value="">-- Program Default Lead --</option>
                            <c:forEach var="prov" items="${activeProviders}">
                                <option value="${carlos:forHtmlAttribute(prov.providerNo)}"
                                        <c:if test="${referralForm.assignedProviderNo == prov.providerNo}">selected</c:if>>
                                    ${carlos:forHtml(prov.formattedName)} (${carlos:forHtml(prov.providerNo)})
                                </option>
                            </c:forEach>
                        </select>
                    </div>
                </div>

                <div class="mb-3">
                    <label for="refReason" class="form-label fw-semibold">Reason for Referral</label>
                    <input id="refReason" type="text" name="reason" class="form-control" maxlength="255"
                           value="${carlos:forHtmlAttribute(referralForm.reason)}" placeholder="Brief clinical indication"/>
                </div>

                <div class="mb-3">
                    <label for="refNotes" class="form-label fw-semibold">Referral Notes</label>
                    <textarea id="refNotes" name="notes" class="form-control" rows="3" maxlength="4000">${carlos:forHtml(referralForm.notes)}</textarea>
                </div>

                <div id="ticklerToggleWrapper" class="form-check mb-3">
                    <input id="refCreateTickler" class="form-check-input" type="checkbox" name="createTickler" value="true"
                           <c:if test="${referralForm.createTickler}">checked</c:if>/>
                    <label class="form-check-label" for="refCreateTickler">
                        Create a non-PHI follow-up Tickler for the assigned provider
                    </label>
                </div>

                <div id="capacityConfirmWrapper" class="form-check mb-3 d-none">
                    <input id="refConfirmOverCapacity" class="form-check-input" type="checkbox" name="confirmOverCapacity" value="true"/>
                    <label class="form-check-label text-danger fw-semibold" for="refConfirmOverCapacity">
                        Confirm referral even though this program is currently at or above capacity
                    </label>
                </div>

                <div class="d-flex gap-2">
                    <button type="submit" class="btn btn-primary">Submit Referral</button>
                    <button type="button" class="btn btn-outline-secondary" data-on-click="close-window">Close</button>
                </div>
            </form>
        </div>
    </div>
</div>
</body>
</html>
