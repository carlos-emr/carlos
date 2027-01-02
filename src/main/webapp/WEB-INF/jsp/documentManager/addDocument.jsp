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
    Purpose: Collapsible Add Document / Add Link panel included by documentReport.jsp only when
             the caller holds _edoc write rights (DEF-085).
    Parameters: Reads page.addDocument() from DocumentReportViewModel.
    @since 2006
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="panel" value="${page.addDocument()}"/>
<fmt:message key="dms.error.descriptionTooLong" var="msgDescriptionTooLongText"/>
<fmt:message key="dms.error.linkDescriptionTooLong" var="msgLinkDescriptionTooLongText"/>
<fmt:message key="dms.addDocument.errorInvalidDate" var="msgInvalidDateText"/>
<fmt:message key="dms.addDocument.errorInvalidEntry" var="msgInvalidEntryText"/>
<fmt:message key="dms.addDocument.msgEnterNewDocType" var="msgEnterNewDocTypeText"/>
<carlos:script src="/js/documentManager/addDocument.js" defer="defer"/>

<div class="add-document-wrapper mb-2" id="addDocAccordion"
     data-start="documentManager.addDocument"
     data-settings="${carlos:forJsonAttribute(panel.settings())}"
     data-msg-description-too-long="${carlos:forHtmlAttribute(msgDescriptionTooLongText)}"
     data-msg-link-description-too-long="${carlos:forHtmlAttribute(msgLinkDescriptionTooLongText)}"
     data-msg-invalid-date="${carlos:forHtmlAttribute(msgInvalidDateText)}"
     data-msg-invalid-entry="${carlos:forHtmlAttribute(msgInvalidEntryText)}"
     data-msg-enter-new-doc-type="${carlos:forHtmlAttribute(msgEnterNewDocTypeText)}">

    <div class="docHeading btn-group mb-2">
        <button type="button" class="btn btn-secondary"
                data-bs-toggle="collapse" data-bs-target="#addDocDiv"
                aria-expanded="false" aria-controls="addDocDiv">
            <fmt:message key="dms.addDocument.msgAddDocument"/>
        </button>
        <button type="button" class="btn btn-secondary"
                data-bs-toggle="collapse" data-bs-target="#addLinkDiv"
                aria-expanded="false" aria-controls="addLinkDiv">
            <fmt:message key="dms.addDocument.AddLink"/>
        </button>
        <button type="button" class="btn btn-secondary"
                data-on-click="documentManager.addDocument.openAddHtml"
                data-url="${carlos:forHtmlAttribute(panel.addHtmlUrl())}">
            <fmt:message key="dms.addDocument.AddHTML"/>
        </button>
    </div>

    <div id="addDocDiv" class="collapse card card-body bg-body-tertiary mb-1" data-bs-parent="#addDocAccordion">
        <form action="${pageContext.request.contextPath}/documentManager/addDocument" method="POST"
              enctype="multipart/form-data" class="forms"
              data-on-submit="documentManager.addDocument.submitDoc">

            <div id="docAlertContainer"></div>

            <c:forEach var="errorKey" items="${panel.docErrorKeys()}">
                <div class="alert alert-danger alert-dismissible fade show" role="alert">
                    <strong><fmt:message key="global.error"/>:</strong> <fmt:message key="${errorKey}"/>
                    <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
                </div>
            </c:forEach>

            <input type="hidden" name="function" value="${carlos:forHtmlAttribute(panel.function())}"/>
            <input type="hidden" name="functionId" value="${carlos:forHtmlAttribute(panel.functionId())}"/>
            <input type="hidden" name="functionid" value="${carlos:forHtmlAttribute(panel.moduleId())}"/>
            <input type="hidden" name="parentAjaxId" value="${carlos:forHtmlAttribute(panel.parentAjaxId())}"/>
            <input type="hidden" name="curUser" value="${carlos:forHtmlAttribute(panel.curUser())}"/>
            <input type="hidden" name="appointmentNo" value="${carlos:forHtmlAttribute(panel.appointmentNo())}"/>
            <c:if test="${panel.showScheduleNav()}">
                <input type="hidden" name="scheduleNav" value="1"/>
            </c:if>

            <div class="mb-3">
                <label for="docType"><fmt:message key="dms.addDocument.labelType"/></label>
                <div class="input-group">
                    <select id="docType" class="form-select" name="docType">
                        <option value=""><fmt:message key="dms.addDocument.formSelect"/></option>
                        <c:forEach items="${panel.docTypes()}" var="doctype">
                            <option value="${carlos:forHtmlAttribute(doctype)}"<c:if test="${panel.docType() eq doctype}"> selected="selected"</c:if>><carlos:encode value="${doctype}"/></option>
                        </c:forEach>
                    </select>
                    <button type="button" id="docTypeinput" class="btn btn-secondary"
                            data-on-click="documentManager.addDocument.newDocType">
                        <fmt:message key="dms.documentEdit.formAddNewDocType"/>
                    </button>
                </div>
            </div>

            <div class="mb-3">
                <label for="docDesc"><fmt:message key="dms.addDocument.labelDescription"/></label>
                <%-- No maxlength: a browser clips a paste to maxlength in UTF-16 units before any check
                     runs. addDocument.js and AddEditDocumentController refuse one longer than
                     Document.DESCRIPTION_MAX_LENGTH code points. --%>
                <input type="text"
                       class="form-control<c:if test='${panel.docDescInvalid()}'> is-invalid</c:if>"
                       id="docDesc" name="docDesc" value="${carlos:forHtmlAttribute(panel.docDesc())}"
                       data-on-focus="documentManager.addDocument.clearDefault"/>
                <input type="hidden" name="docCreator" value="${carlos:forHtmlAttribute(panel.docCreator())}"/>
            </div>

            <div class="mb-3">
                <label for="observationDate"><fmt:message key="dms.addDocument.labelObservationDate"/></label>
                <input class="form-control" type="date" name="observationDate" id="observationDate"
                       value="${carlos:forHtmlAttribute(panel.observationDate())}"
                       data-on-click="documentManager.addDocument.clearDefaultDate"/>
            </div>

            <div class="mb-3">
                <label for="docClass"><fmt:message key="dms.addDocument.msgDocClass"/>:</label>
                <select name="docClass" id="docClass" class="form-select">
                    <option value=""><fmt:message key="dms.addDocument.formSelectClass"/></option>
                    <c:forEach items="${panel.reportClasses()}" var="reportClass">
                        <option value="${carlos:forHtmlAttribute(reportClass)}"<c:if test="${panel.docClass() eq reportClass}"> selected="selected"</c:if>><carlos:encode value="${reportClass}"/></option>
                    </c:forEach>
                </select>
            </div>

            <div class="mb-3">
                <label for="docSubClass"><fmt:message key="dms.addDocument.msgDocSubClass"/>:</label>
                <input type="text" name="docSubClass" id="docSubClass" class="form-control"
                       value="${carlos:forHtmlAttribute(panel.docSubClass())}"/>
                <div class="autocomplete_style" id="docSubClass_list"></div>
            </div>

            <div class="form-check mb-2">
                <input type="checkbox" class="form-check-input" id="restrictToProgram" name="restrictToProgram"<c:if test="${panel.restrictToProgram()}"> checked="checked"</c:if>/>
                <label class="form-check-label" for="restrictToProgram">
                    <fmt:message key="dms.addDocument.labelRestrictToProgram"/>
                </label>
            </div>

            <c:if test="${panel.providerModule()}">
                <div class="form-check mb-2">
                    <input type="checkbox" class="form-check-input" id="docPublic" name="docPublic"
                           value="checked"<c:if test="${panel.publicChecked()}"> checked="checked"</c:if>/>
                    <label class="form-check-label" for="docPublic">
                        <fmt:message key="dms.addDocument.labelPublic"/>
                    </label>
                </div>
            </c:if>

            <div class="mb-3">
                <label for="docFile"><fmt:message key="dms.addDocument.labelSelectDocument"/></label>
                <input type="file" name="docFile" id="docFile"
                       class="form-control<c:if test='${panel.docUploadError()}'> is-invalid</c:if>"/>
            </div>

            <div class="d-flex gap-2">
                <input type="submit" name="Submit" class="btn btn-primary"
                       value="<fmt:message key='dms.addDocument.btnAdd'/>"/>
                <input type="button" name="Button" class="btn btn-warning"
                       value="<fmt:message key='global.btnCancel'/>"
                       data-on-click="documentManager.addDocument.cancel"
                       data-url="${carlos:forHtmlAttribute(panel.cancelUrl())}"/>
            </div>
        </form>
    </div>

    <div id="addLinkDiv" class="collapse card card-body bg-body-tertiary" data-bs-parent="#addDocAccordion">
        <form action="${pageContext.request.contextPath}/documentManager/addLink" method="POST" class="forms"
              data-on-submit="documentManager.addDocument.submitLink">

            <div id="linkAlertContainer"></div>

            <c:forEach var="errorKey" items="${panel.linkErrorKeys()}">
                <div class="alert alert-danger alert-dismissible fade show" role="alert">
                    <strong><fmt:message key="global.error"/>:</strong> <fmt:message key="${errorKey}"/>
                    <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
                </div>
            </c:forEach>

            <input type="hidden" name="function" value="${carlos:forHtmlAttribute(panel.function())}"/>
            <input type="hidden" name="functionId" value="${carlos:forHtmlAttribute(panel.functionId())}"/>
            <input type="hidden" name="functionid" value="${carlos:forHtmlAttribute(panel.moduleId())}"/>
            <input type="hidden" name="observationDate" value="${carlos:forHtmlAttribute(panel.observationDate())}"/>
            <input type="hidden" name="appointmentNo" value="${carlos:forHtmlAttribute(panel.appointmentNo())}"/>
            <input type="hidden" name="docCreator" value="${carlos:forHtmlAttribute(panel.docCreator())}"/>
            <c:if test="${panel.showScheduleNav()}">
                <input type="hidden" name="scheduleNav" value="1"/>
            </c:if>

            <div class="mb-3">
                <label for="docType1"><fmt:message key="dms.addDocument.labelLinkType"/></label>
                <div class="input-group">
                    <select id="docType1" name="docType" class="form-select">
                        <option value=""><fmt:message key="dms.addDocument.formSelect"/></option>
                        <c:forEach items="${panel.docTypes()}" var="doctype">
                            <option value="${carlos:forHtmlAttribute(doctype)}"<c:if test="${panel.docType() eq doctype}"> selected="selected"</c:if>><carlos:encode value="${doctype}"/></option>
                        </c:forEach>
                    </select>
                    <button type="button" id="docTypeinput1" class="btn btn-secondary"
                            data-on-click="documentManager.addDocument.newDocTypeLink">
                        <fmt:message key="dms.documentEdit.formAddNewDocType"/>
                    </button>
                </div>
            </div>

            <div class="mb-3">
                <label for="docDesc2"><fmt:message key="dms.addDocument.labelDescription"/></label>
                <input type="text" name="docDesc" id="docDesc2"
                       maxlength="${carlos:forHtmlAttribute(panel.linkDescriptionMaxLen() * 2)}"
                       class="form-control<c:if test='${panel.linkDescInvalid()}'> is-invalid</c:if>"
                       value="${carlos:forHtmlAttribute(panel.docDesc())}"
                       data-on-focus="documentManager.addDocument.clearDefault"/>
            </div>

            <div class="mb-3">
                <label for="docClassB"><fmt:message key="dms.addDocument.msgDocClass"/></label>
                <select name="docClass" id="docClassB" class="form-select">
                    <option value=""><fmt:message key="dms.addDocument.formSelectClass"/></option>
                    <c:forEach items="${panel.reportClasses()}" var="reportClass">
                        <option value="${carlos:forHtmlAttribute(reportClass)}"<c:if test="${panel.docClass() eq reportClass}"> selected="selected"</c:if>><carlos:encode value="${reportClass}"/></option>
                    </c:forEach>
                </select>
            </div>

            <div class="mb-3">
                <label for="docSubClass2"><fmt:message key="dms.addDocument.msgDocSubClass"/></label>
                <input type="text" name="docSubClass" id="docSubClass2" class="form-control"
                       value="${carlos:forHtmlAttribute(panel.docSubClass())}"/>
                <div class="autocomplete_style" id="docSubClass_list2"></div>
            </div>

            <c:if test="${panel.providerModule()}">
                <div class="form-check mb-2">
                    <input type="checkbox" class="form-check-input" id="docPublicLink" name="docPublic"
                           value="checked"<c:if test="${panel.publicChecked()}"> checked="checked"</c:if>/>
                    <label class="form-check-label" for="docPublicLink">
                        <fmt:message key="dms.addDocument.labelPublic"/>
                    </label>
                </div>
            </c:if>

            <div class="mb-3">
                <label for="html"><fmt:message key="dms.addDocument.labelLink"/></label>
                <div class="input-group">
                    <%-- type="text" + inputmode="url" rather than type="url": a schemeless entry such as
                         www.example.org is valid here (AddEditHtmlController prepends https://). --%>
                    <input type="text" inputmode="url" autocomplete="url" id="html" name="html"
                           placeholder="https://www.example.org"
                           class="form-control<c:if test='${panel.linkUrlInvalid()}'> is-invalid</c:if>"
                           value="${carlos:forHtmlAttribute(panel.html())}"
                           data-on-focus="documentManager.addDocument.clearDefault"/>
                    <input class="btn btn-primary" type="submit" name="Submit"
                           value="<fmt:message key='dms.addDocument.btnAdd'/>"/>
                </div>
            </div>

            <div class="d-flex gap-2 mb-2">
                <input class="btn btn-warning" type="button" name="Button"
                       value="<fmt:message key='global.btnCancel'/>"
                       data-on-click="documentManager.addDocument.cancel"
                       data-url="${carlos:forHtmlAttribute(panel.cancelUrl())}"/>
            </div>

        </form>
    </div>

</div>
