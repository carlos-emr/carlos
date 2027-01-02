<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 3
    of the License, or (at your option) any later version.

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
    Offers a clinician an exact, one-time approval for an eForm render the completeness gate refused.

    Shared by every eForm path that can be refused (download, save-as-eDoc). The target route and
    button label come from request attributes so the category list below exists exactly once: a
    per-path copy would drift, and a category missing from one copy is one those clinicians approve
    without ever seeing.

    Every category the completeness report carries is listed. That is deliberate and must stay that
    way: the approval token's digest binds to the COMPLETE issue set, so a category omitted here is
    one the clinician is being asked to approve without having seen it.

    The retry posts to eform/downloadEFormPdf, NOT back to eform/addEForm. addEForm calls
    saveEformData, which persists a new eForm on every submit, so re-posting to approve a render
    would duplicate the saved clinical record. It would also require carrying every form field —
    patient data — through this page as hidden inputs. The eForm is already saved by this point;
    only its rendering failed, so fdid, the demographic and the token are all the retry needs.

    @since 2026-07-26
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <title><fmt:message key="eform.renderMissingContent.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/css/eform/eformRenderMissingContent.css"/>
</head>
<body>
<div class="card missing-content-card">
    <div class="card-header bg-warning-subtle">
        <h5 class="mb-0"><fmt:message key="eform.renderMissingContent.heading"/></h5>
    </div>
    <div class="card-body">
        <p><carlos:encode value="${missingContentMessage}"/></p>
        <p class="text-muted small">
            <fmt:message key="eform.renderMissingContent.msgDecision"/>
        </p>
        <%-- The eForm is ALREADY SAVED at this point: AddEFormController persists it before the render
             runs, so this page is about PDF delivery only. Saying so explicitly is what stops a
             clinician treating Cancel as an undo and re-submitting, which would create a second
             eform_data row for one clinical act. --%>
        <p class="small"><strong><fmt:message key="eform.renderMissingContent.msgAlreadySaved"/></strong></p>
        <c:if test="${not empty requestScope.warningMessage}">
            <p class="alert alert-warning" role="alert"><carlos:encode value="${requestScope.warningMessage}"/></p>
        </c:if>
        <%-- Yes/no values are words in the page's language, not raw true/false (#6162). --%>
        <ul class="small">
            <li><fmt:message key="eform.renderIssue.failedContentResources"/>: <carlos:encode value="${failedContentResources}"/></li>
            <li><fmt:message key="eform.renderIssue.excludedContentElements"/>: <carlos:encode value="${excludedContentElements}"/></li>
            <li><fmt:message key="eform.renderIssue.signatureMissing"/>: <fmt:message key="${signatureMissing ? 'eform.renderIssue.yes' : 'eform.renderIssue.no'}"/></li>
            <li><fmt:message key="eform.renderIssue.providerStampMissing"/>: <fmt:message key="${providerStampMissing ? 'eform.renderIssue.yes' : 'eform.renderIssue.no'}"/></li>
            <li><fmt:message key="eform.renderIssue.timerCompatibilityFailure"/>: <fmt:message key="${timerCompatibilityFailure ? 'eform.renderIssue.yes' : 'eform.renderIssue.no'}"/></li>
            <li><fmt:message key="eform.renderIssue.severeConsoleErrors"/>: <carlos:encode value="${severeConsoleErrors}"/></li>
            <c:if test="${not empty severeConsoleErrorDetails}">
                <%-- PHI-safe per-error descriptions (script error type + source location only, no
                     page-authored message text) so the clinician can judge the errors before
                     approving the override. --%>
                <li><fmt:message key="eform.renderIssue.severeConsoleErrorDetails"/>:
                    <ul>
                        <c:forEach var="severeConsoleErrorDetail" items="${severeConsoleErrorDetails}">
                            <li><carlos:encode value="${severeConsoleErrorDetail}"/></li>
                        </c:forEach>
                        <%-- The detail list is deduplicated and capped (10 mirrors the renderer's
                             MAX_CONSOLE_DETAILS / packet MAX_PACKET_CONSOLE_DETAILS). Show the
                             overflow line only when the cap actually truncated the list: below the
                             cap, a count above the list size means repeats of the shown lines, not
                             hidden distinct errors. --%>
                        <c:if test="${fn:length(severeConsoleErrorDetails) ge 10 and severeConsoleErrors > fn:length(severeConsoleErrorDetails)}">
                            <fmt:message key="eform.renderIssue.severeConsoleErrorsMore" var="moreConsoleErrorsMsg">
                                <fmt:param value="${severeConsoleErrors - fn:length(severeConsoleErrorDetails)}"/>
                            </fmt:message>
                            <li><carlos:encode value="${moreConsoleErrorsMsg}"/></li>
                        </c:if>
                    </ul>
                </li>
            </c:if>
            <li><fmt:message key="eform.renderIssue.containedInteractions"/>: <carlos:encode value="${containedInteractions}"/></li>
            <li><fmt:message key="eform.renderIssue.decorativeExcludedElements"/>: <carlos:encode value="${decorativeExcludedElements}"/></li>
            <li><fmt:message key="eform.renderIssue.stabilizationCapped"/>: <fmt:message key="${stabilizationCapped ? 'eform.renderIssue.yes' : 'eform.renderIssue.no'}"/></li>
            <li><fmt:message key="eform.renderIssue.labDecisionSupportStubbed"/>: <fmt:message key="${labDecisionSupportStubbed ? 'eform.renderIssue.yes' : 'eform.renderIssue.no'}"/></li>
        </ul>
        <div class="d-flex gap-2 mt-3">
            <%-- The template id and patient ride in the action's query string: the eForm view this post returns is
                 shown at that URL, and APCache.js reads the form id from the page's own query string for every
                 lookup it sends. Without them each lookup there answered "Invalid fid" and the fields stayed blank
                 (#4979). The approval itself is still decided by the hidden fields and the one-time token. --%>
            <form method="post" action="${pageContext.request.contextPath}/${carlos:forUri(approvalAction)}<c:if test="${not empty approvalFormId}">?efmfid=${carlos:forUriComponent(approvalFormId)}&amp;efmdemographic_no=${carlos:forUriComponent(demographicNo)}</c:if>">
                <input type="hidden" name="fdid" value="<carlos:encode value="${fdid}" context="htmlAttribute"/>">
                <input type="hidden" name="demographicNo" value="<carlos:encode value="${demographicNo}" context="htmlAttribute"/>">
                <input type="hidden" name="parentAjaxId" value="eforms">
                <input type="hidden" name="renderApproval" value="<carlos:encode value="${renderApproval}" context="htmlAttribute"/>">
                <%-- A "Submit & PDF" submission closes its window after the download; the approved
                     download must still do so, so the intent travels with the retry. Display-only:
                     it is not bound into the approval digest. --%>
                <c:if test="${approvalAutoClose == 'true'}">
                    <input type="hidden" name="autoClose" value="true">
                </c:if>
                <button type="submit" class="btn btn-warning">
                    <fmt:message key="${approvalButtonLabelKey}"/>
                </button>
            </form>
            <%-- NOT history.back(): that returned the clinician to the populated, re-submittable form,
                 and re-submitting calls saveEformData again — eFormDataDao.persist is an unconditional
                 INSERT, so it produces a SECOND eform_data row for one clinical act plus any repeated
                 chart-template side effects. Navigate forward to the patient's eForm list instead, which
                 cannot resubmit and shows the row that was already saved. --%>
            <a class="btn btn-secondary"
               href="${pageContext.request.contextPath}/eform/efmpatientformlist?demographic_no=${carlos:forUriComponent(demographicNo)}&amp;parentAjaxId=eforms">
                <fmt:message key="eform.renderMissingContent.btnReturnToList"/>
            </a>
        </div>
    </div>
</div>
</body>
</html>
