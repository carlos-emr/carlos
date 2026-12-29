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
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="/struts-tags" prefix="s" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="roleName$" value="${sessionScope.userrole},${sessionScope.user}"/>
<c:set var="canWriteProgram" value="${false}"/>
<security:oscarSec roleName="${roleName$}" objectName="_program" rights="w"><c:set var="canWriteProgram" value="${true}"/></security:oscarSec>
<c:if test="${not canWriteProgram}">
    <c:redirect url="/securityError?type=_program"/>
</c:if>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1"/>
    <title>Refer Patient to Clinical Program</title>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
</head>
<body class="bg-light">
<s:set var="refForm" scope="page" value="referralForm"/>
<div class="container py-3" style="max-width: 720px;">
    <div class="d-flex justify-content-between align-items-center mb-3">
        <div>
            <h4 class="mb-0">Refer Patient to Clinical Program</h4>
            <c:if test="${not empty patientDisplayName}">
                <small class="text-muted">Patient: <strong>${carlos:forHtml(patientDisplayName)}</strong> (#${carlos:forHtml(refForm.demographicNo)})</small>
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
            <form action="${pageContext.request.contextPath}/programs/ProgramReferral" method="post">
                <input type="hidden" name="method" value="refer"/>
                <input type="hidden" name="referralForm.demographicNo" value="${carlos:forHtmlAttribute(refForm.demographicNo)}"/>

                <div class="mb-3">
                    <label for="refProgramId" class="form-label fw-semibold">Clinical Program</label>
                    <select id="refProgramId" name="referralForm.programId" class="form-select" required onchange="syncProgramMeta()">
                        <option value="">-- Select Program --</option>
                        <c:forEach var="prog" items="${availablePrograms}">
                            <option value="${carlos:forHtmlAttribute(prog.id)}"
                                    data-confidential="${prog.confidential}"
                                    data-waitlist="${prog.waitlistEnabled}"
                                    data-at-capacity="${atCapacityFlags[prog.id] == true}"
                                    data-enrolled="${visibleEnrolledCounts[prog.id] != null ? visibleEnrolledCounts[prog.id] : ''}"
                                    data-capacity="${visibleCapacities[prog.id] != null ? visibleCapacities[prog.id] : ''}"
                                    <c:if test="${refForm.programId == prog.id}">selected</c:if>>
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
                        <select id="refPriority" name="referralForm.priority" class="form-select">
                            <option value="ROUTINE" <c:if test="${empty refForm.priority or refForm.priority == 'ROUTINE'}">selected</c:if>>Routine</option>
                            <option value="PRIORITY" <c:if test="${refForm.priority == 'PRIORITY'}">selected</c:if>>Priority</option>
                            <option value="URGENT" <c:if test="${refForm.priority == 'URGENT'}">selected</c:if>>Urgent</option>
                        </select>
                    </div>
                    <div class="col-md-6">
                        <label for="refAssignedProvider" class="form-label fw-semibold">Assign To (optional)</label>
                        <select id="refAssignedProvider" name="referralForm.assignedProviderNo" class="form-select">
                            <option value="">-- Program Default Lead --</option>
                            <c:forEach var="prov" items="${activeProviders}">
                                <option value="${carlos:forHtmlAttribute(prov.providerNo)}"
                                        <c:if test="${refForm.assignedProviderNo == prov.providerNo}">selected</c:if>>
                                    ${carlos:forHtml(prov.formattedName)} (${carlos:forHtml(prov.providerNo)})
                                </option>
                            </c:forEach>
                        </select>
                    </div>
                </div>

                <div class="mb-3">
                    <label for="refReason" class="form-label fw-semibold">Reason for Referral</label>
                    <input id="refReason" type="text" name="referralForm.reason" class="form-control" maxlength="255"
                           value="${carlos:forHtmlAttribute(refForm.reason)}" placeholder="Brief clinical indication"/>
                </div>

                <div class="mb-3">
                    <label for="refNotes" class="form-label fw-semibold">Referral Notes</label>
                    <textarea id="refNotes" name="referralForm.notes" class="form-control" rows="3" maxlength="4000">${carlos:forHtml(refForm.notes)}</textarea>
                </div>

                <div id="ticklerToggleWrapper" class="form-check mb-3">
                    <input id="refCreateTickler" class="form-check-input" type="checkbox" name="referralForm.createTickler" value="true"
                           <c:if test="${refForm.createTickler}">checked</c:if>/>
                    <label class="form-check-label" for="refCreateTickler">
                        Create a non-PHI follow-up Tickler for the assigned provider
                    </label>
                </div>

                <div id="capacityConfirmWrapper" class="form-check mb-3 d-none">
                    <input id="refConfirmOverCapacity" class="form-check-input" type="checkbox" name="referralForm.confirmOverCapacity" value="true"/>
                    <label class="form-check-label text-danger fw-semibold" for="refConfirmOverCapacity">
                        Confirm referral even though this program is currently at or above capacity
                    </label>
                </div>

                <div class="d-flex gap-2">
                    <button type="submit" class="btn btn-primary">Submit Referral</button>
                    <button type="button" class="btn btn-outline-secondary" onclick="window.close();">Close</button>
                </div>
            </form>
        </div>
    </div>
</div>
<script>
    function syncProgramMeta() {
        var sel = document.getElementById('refProgramId');
        var opt = sel && sel.options[sel.selectedIndex];
        var ticklerWrap = document.getElementById('ticklerToggleWrapper');
        var ticklerCb = document.getElementById('refCreateTickler');
        var capWarn = document.getElementById('capacityWarning');
        var capConfirmWrap = document.getElementById('capacityConfirmWrapper');
        if (!opt || !opt.value) {
            capWarn.classList.add('d-none');
            capConfirmWrap.classList.add('d-none');
            return;
        }
        var isConfidential = opt.getAttribute('data-confidential') === 'true';
        if (isConfidential) {
            ticklerCb.checked = false;
            ticklerWrap.classList.add('d-none');
        } else {
            ticklerWrap.classList.remove('d-none');
        }
        var atCapacity = opt.getAttribute('data-at-capacity') === 'true';
        var cap = parseInt(opt.getAttribute('data-capacity') || '', 10);
        var enrolledAttr = opt.getAttribute('data-enrolled');
        var enrolled = enrolledAttr !== null && enrolledAttr !== '' ? parseInt(enrolledAttr, 10) : NaN;
        if (atCapacity) {
            if (!isNaN(cap) && cap > 0 && !isNaN(enrolled)) {
                capWarn.textContent = 'Enrolled: ' + enrolled + ' / ' + cap + ' (At Capacity)';
            } else {
                capWarn.textContent = 'This program is currently at or above capacity.';
            }
            capWarn.classList.remove('d-none');
            capConfirmWrap.classList.remove('d-none');
        } else {
            capWarn.classList.add('d-none');
            capConfirmWrap.classList.add('d-none');
        }
    }
    syncProgramMeta();
    <c:if test="${referralSaved}">
    try {
        var bc = new BroadcastChannel('carlos-clinical-programs');
        bc.postMessage({ type: 'referral-updated', demographicNo: ${refForm.demographicNo != null ? refForm.demographicNo : 0} });
        bc.close();
    } catch (e) { /* BroadcastChannel optional */ }
    </c:if>
</script>
</body>
</html>
