<%--

    Copyright (c) 2024-2026. CARLOS EMR Project. All Rights Reserved.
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

    Maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

    Modifications by CARLOS Contributors, 2026.

--%>
<%@ page contentType="text/html; charset=UTF-8" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<carlos:scriptPolicy/>
<fmt:setLocale value="${page.langTag}"/>
<fmt:setBundle basename="oscarResources"/>
<c:choose>
<c:when test="${page.isNeedsSave()}">Save the letter before attaching chart documents.</c:when>
<c:otherwise>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(page.langTag)}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta charset="UTF-8">
    <title>Attach Files to Letter</title>
    <carlos:stylesheet href="/css/eform/attachEform.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/eform/attachEform.js" defer="defer"/>
</head>
<body>
    <h3>Attach Files to Letter</h3>
    <p>Patient Demographic: <carlos:encode value="${page.demoNo}"/></p>

    <form method="post" action="../eform/attachDoc">
        <input type="hidden" name="demoNo" value="${carlos:forHtmlAttribute(page.demoNo)}">
        <input type="hidden" name="requestId" value="${carlos:forHtmlAttribute(page.fdid)}">

        <div class="section">
            <h4 class="doc">Documents</h4>
            <div class="list">
                <c:choose>
                    <c:when test="${empty page.documents}">
                        <em class="muted">No documents available</em>
                    </c:when>
                    <c:otherwise>
                        <c:forEach items="${page.documents}" var="document">
                            <div class="item">
                                <label for="${carlos:forHtmlAttribute(document.checkboxId)}">
                                    <input type="checkbox" id="${carlos:forHtmlAttribute(document.checkboxId)}" name="docNo" value="${carlos:forHtmlAttribute(document.id)}" ${document.isChecked() ? 'checked' : ''}>
                                    <carlos:encode value="${document.description}"/>
                                    <c:if test="${document.isHasObservationDate()}">
                                        <span class="muted"><carlos:encode value="${document.observationDate}"/></span>
                                    </c:if>
                                </label>
                            </div>
                        </c:forEach>
                    </c:otherwise>
                </c:choose>
            </div>
        </div>

        <div class="section">
            <h4 class="lab">Labs</h4>
            <c:forEach items="${page.shownLabIds}" var="shownLab">
                <input type="hidden" name="shownLabNo" value="${carlos:forHtmlAttribute(shownLab)}">
            </c:forEach>
            <div class="list">
                <c:choose>
                    <c:when test="${empty page.labs and empty page.unavailableLabs}">
                        <em class="muted">No labs available</em>
                    </c:when>
                    <c:otherwise>
                        <c:forEach items="${page.labs}" var="lab">
                            <div class="item">
                                <label for="${carlos:forHtmlAttribute(lab.checkboxId)}">
                                    <input type="checkbox" id="${carlos:forHtmlAttribute(lab.checkboxId)}" name="labNo" value="${carlos:forHtmlAttribute(lab.segmentId)}" aria-labelledby="${carlos:forHtmlAttribute(lab.labelId)} ${carlos:forHtmlAttribute(lab.dateId)}" ${lab.isChecked() ? 'checked' : ''}>
                                    <span id="${carlos:forHtmlAttribute(lab.labelId)}"><carlos:encode value="${lab.labName}"/> (<carlos:encode value="${lab.segmentId}"/>)</span>
                                    <span id="${carlos:forHtmlAttribute(lab.dateId)}" class="muted"><carlos:encode value="${lab.formattedDate}"/></span>
                                </label>
                            </div>
                            <c:forEach items="${lab.versions}" var="version">
                                <div class="item item-indented">
                                    <label for="${carlos:forHtmlAttribute(version.checkboxId)}">
                                        <input type="checkbox" id="${carlos:forHtmlAttribute(version.checkboxId)}" name="labNo" value="${carlos:forHtmlAttribute(version.value)}" aria-labelledby="${carlos:forHtmlAttribute(version.labelId)} ${carlos:forHtmlAttribute(version.dateId)}" ${version.isChecked() ? 'checked' : ''}>
                                        <span id="${carlos:forHtmlAttribute(version.dateId)}" class="muted">Earlier version</span>
                                        <span id="${carlos:forHtmlAttribute(version.labelId)}"><carlos:encode value="${version.label}"/> (<carlos:encode value="${version.value}"/>)</span>
                                    </label>
                                </div>
                            </c:forEach>
                        </c:forEach>
                    </c:otherwise>
                </c:choose>
                <c:forEach items="${page.unavailableLabs}" var="missingLab">
                    <div class="item">
                        <label><input type="checkbox" name="labNo" value="${carlos:forHtmlAttribute(missingLab.rawId)}" checked>
                            <fmt:message var="unavailableLab" key="eform.attachment.unavailableLab">
                                <fmt:param value="${missingLab.displayId}"/>
                            </fmt:message>
                            <carlos:encode value="${unavailableLab}"/>
                        </label>
                    </div>
                </c:forEach>
            </div>
        </div>

        <div class="section">
            <h4 class="hrm">HRM</h4>
            <div class="list">
                <c:choose>
                    <c:when test="${empty page.hrms}">
                        <em class="muted">No HRM documents available</em>
                    </c:when>
                    <c:otherwise>
                        <c:forEach items="${page.hrms}" var="hrm">
                            <div class="item">
                                <input type="checkbox" id="${carlos:forHtmlAttribute(hrm.checkboxId)}" name="hrmNo" value="${carlos:forHtmlAttribute(hrm.id)}" aria-labelledby="${carlos:forHtmlAttribute(hrm.labelId)} ${carlos:forHtmlAttribute(hrm.dateId)}" ${hrm.isChecked() ? 'checked' : ''}>
                                <span id="${carlos:forHtmlAttribute(hrm.labelId)}"><carlos:encode value="${hrm.name}"/></span>
                                <span class="muted" id="${carlos:forHtmlAttribute(hrm.dateId)}"><carlos:encode value="${hrm.reportDate}"/></span>
                            </div>
                            <c:if test="${hrm.isHasVersions()}">
                                <details ${hrm.isVersionsOpen() ? 'open' : ''}>
                                    <summary><fmt:message key="encounter.oscarConsultationRequest.AttachDocPopup.earlierVersions"/></summary>
                                    <c:forEach items="${hrm.versions}" var="hrmVersion">
                                        <div class="item item-indented">
                                            <label for="${carlos:forHtmlAttribute(hrmVersion.checkboxId)}" aria-label="${carlos:forHtmlAttribute(hrmVersion.label)}">
                                                <input type="checkbox" id="${carlos:forHtmlAttribute(hrmVersion.checkboxId)}" name="hrmNo" value="${carlos:forHtmlAttribute(hrmVersion.id)}" ${hrmVersion.isChecked() ? 'checked' : ''}>
                                                <carlos:encode value="${hrmVersion.label}"/>
                                            </label>
                                        </div>
                                    </c:forEach>
                                </details>
                            </c:if>
                        </c:forEach>
                    </c:otherwise>
                </c:choose>
            </div>
        </div>

        <div class="section">
            <h4 class="eform">eForms</h4>
            <div class="list">
                <c:choose>
                    <c:when test="${empty page.eforms}">
                        <em class="muted">No eForms available</em>
                    </c:when>
                    <c:otherwise>
                        <c:forEach items="${page.eforms}" var="eForm">
                            <div class="item">
                                <input type="checkbox" id="${carlos:forHtmlAttribute(eForm.checkboxId)}" name="eFormNo" value="${carlos:forHtmlAttribute(eForm.id)}" aria-labelledby="${carlos:forHtmlAttribute(eForm.labelId)}" ${eForm.isChecked() ? 'checked' : ''}>
                                <span id="${carlos:forHtmlAttribute(eForm.labelId)}"><carlos:encode value="${eForm.displayName}"/></span>
                            </div>
                        </c:forEach>
                    </c:otherwise>
                </c:choose>
            </div>
        </div>

        <div class="section">
            <h4 class="form">Forms Current Only</h4>
            <div class="list">
                <c:if test="${page.isHasFormsUnavailableWarning()}">
                    <div class="alert-warning" role="alert"><carlos:encode value="${page.formsUnavailableWarning}"/></div>
                </c:if>
                <c:choose>
                    <c:when test="${empty page.forms and empty page.olderForms}">
                        <em class="muted">No encounter forms available</em>
                    </c:when>
                    <c:otherwise>
                        <c:forEach items="${page.forms}" var="form">
                            <div class="item">
                                <input type="checkbox" id="${carlos:forHtmlAttribute(form.checkboxId)}" name="formNo" value="${carlos:forHtmlAttribute(form.formId)}" aria-labelledby="${carlos:forHtmlAttribute(form.labelId)} ${carlos:forHtmlAttribute(form.dateId)}" ${form.isChecked() ? 'checked' : ''}>
                                <span id="${carlos:forHtmlAttribute(form.labelId)}"><carlos:encode value="${form.formName}"/></span>
                                <span class="muted" id="${carlos:forHtmlAttribute(form.dateId)}"><carlos:encode value="${form.edited}"/></span>
                            </div>
                        </c:forEach>
                        <c:forEach items="${page.olderForms}" var="form">
                            <div class="item">
                                <input type="checkbox" id="${carlos:forHtmlAttribute(form.checkboxId)}" name="formNo" value="${carlos:forHtmlAttribute(form.formId)}" aria-labelledby="${carlos:forHtmlAttribute(form.labelId)} ${carlos:forHtmlAttribute(form.dateId)}" checked>
                                <span class="muted">Earlier version</span>
                                <span id="${carlos:forHtmlAttribute(form.labelId)}"><carlos:encode value="${form.formName}"/></span>
                                <span class="muted" id="${carlos:forHtmlAttribute(form.dateId)}"><carlos:encode value="${form.edited}"/></span>
                            </div>
                        </c:forEach>
                    </c:otherwise>
                </c:choose>
            </div>
        </div>

        <div class="actions">
            <p id="attachmentStatus" role="alert"></p>
            <input type="submit" class="btn" value="Attach Selected">
            <input type="button" class="btn" value="Close" data-on-click="close-window">
        </div>
    </form>
</body>
</html>
</c:otherwise>
</c:choose>
