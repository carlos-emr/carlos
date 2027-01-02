<%--
    SPDX-License-Identifier: GPL-3.0-or-later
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
    ChartNotesAjax.jsp — AJAX endpoint that returns rendered note HTML fragments.

    Called by notesLoader() in newCaseManagementView.js via CarlosAjax.updater().
    Returns a batch of notes (controlled by offset/numToReturn params) as HTML
    inserted into #encMainDiv.

    @since 2006-01-01
--%>

<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib prefix="casemgmt" tagdir="/WEB-INF/tags/casemgmt" %>
<fmt:setBundle basename="oscarResources"/>
<c:choose>
    <c:when test="${page.missingNotes}">
        <div class="alert alert-danger" role="alert">
            Unable to load encounter notes. Please refresh the page.
            If the problem persists, contact your administrator.
        </div>
    </c:when>
    <c:otherwise>
        <c:forEach var="note" items="${page.notes}">
            <div id="${carlos:forHtmlAttribute(note.noteIdAttribute)}"
                 style="display: ${note.noteDisplay == 'none' ? 'none' : 'block'};${note.cursorStyle == 'cursor: pointer;' ? ' cursor: pointer;' : ''}"
                 class="${carlos:forHtmlAttribute(note.noteClassAttribute)}">

                <input type="hidden" id="signed${carlos:forHtmlAttribute(note.globalNoteId)}" value="${note.signed ? 'true' : 'false'}"/>
                <input type="hidden" id="full${carlos:forHtmlAttribute(note.globalNoteId)}" value="${note.full ? 'true' : 'false'}"/>
                <input type="hidden" id="bgColour${carlos:forHtmlAttribute(note.globalNoteId)}" value="${carlos:forHtmlAttribute(note.bgColour)}"/>
                <input type="hidden" id="editWarn${carlos:forHtmlAttribute(note.globalNoteId)}" value="${note.editWarn ? 'true' : 'false'}"/>
                <c:if test="${note.emailNote}">
                    <input type="hidden" id="emailNote${carlos:forHtmlAttribute(note.globalNoteId)}" value="true"/>
                </c:if>

                <div id="n${carlos:forHtmlAttribute(note.globalNoteId)}" class="note-contents">
                    <c:choose>
                        <c:when test="${note.editingSavedNote}">
                            <div class="tool-button print-button">
                                <%@ include file="/WEB-INF/jsp/casemgmt/notePrintControl.jspf" %>
                            </div>
                            <textarea tabindex="7" cols="84" rows="10"
                                      class="txtArea boxsizingBorder ${note.signed ? '' : 'unsigned-textarea'}" wrap="soft"
                                      style="line-height: 1.1em;" name="caseNote_note"
                                      id="caseNote_note${carlos:forHtmlAttribute(page.savedId)}"><carlos:encode value="${note.savedNoteText}"/></textarea>

                            <div class="sig ${note.signed ? '' : 'note-unsigned'}" id="sig${carlos:forHtmlAttribute(note.globalNoteId)}">
                                <c:set var="issueList" value="${note.issueList}" scope="request"/>
                                <%@ include file="/WEB-INF/jsp/casemgmt/noteIssueList.jsp" %>
                            </div>
                        </c:when>
                        <c:otherwise>
                            <c:choose>
                                <c:when test="${note.minMaxMode == 'min'}">
                                    <fmt:message key="encounter.MinDisplay.title" var="minDisplayTitle"/>
                                    <img title="${carlos:forHtmlAttribute(minDisplayTitle)}" id="quitImg${carlos:forHtmlAttribute(note.globalNoteId)}"
                                         alt="${carlos:forHtmlAttribute(minDisplayTitle)}" data-note-action="min"
                                         style="float: right; margin-right: 5px; margin-bottom: 3px; margin-top: 2px;"
                                         src="${pageContext.request.contextPath}/encounter/graphics/triangle_up.gif"/>
                                </c:when>
                                <c:when test="${note.minMaxMode == 'full'}">
                                    <fmt:message key="encounter.MaxDisplay.title" var="maxDisplayTitle"/>
                                    <img title="${carlos:forHtmlAttribute(maxDisplayTitle)}" id="quitImg${carlos:forHtmlAttribute(note.globalNoteId)}"
                                         name="fullViewTrigger" alt="Maximize Display" data-note-action="full"
                                         style="float: right; margin-right: 5px; margin-top: 2px;"
                                         src="${pageContext.request.contextPath}/encounter/graphics/triangle_down.gif"/>
                                </c:when>
                            </c:choose>

                            <c:if test="${note.groupNote}">
                                <div style="background-color:#33FFCC; text-align:right">
                                    Group Note - Editable note in this <a href="#"
                                                                          data-note-action="client" data-url="${carlos:forHtmlAttribute(note.groupNoteClientUrl)}">client</a>
                                </div>
                                <c:if test="${note.groupNoteNewerVersion}">
                                    <div class="group-note-newer-version" style="background-color:#33FFCC; text-align:right">
                                        <fmt:message key="encounter.groupNote.newerVersion.msg"/>
                                    </div>
                                </c:if>
                            </c:if>

                            <c:if test="${note.showPrintControl}">
                                <%@ include file="/WEB-INF/jsp/casemgmt/notePrintControl.jspf" %>
                            </c:if>

                            <c:if test="${note.showEditLink}">
                                <fmt:message key="encounter.edit.msgEdit" var="editNoteTitle"/>
                                <a title="${carlos:forHtmlAttribute(editNoteTitle)}" id="edit${carlos:forHtmlAttribute(note.globalNoteId)}"
                                   href="#" data-note-action="${carlos:forHtmlAttribute(note.editAction)}"
                                   style="float: right; margin-right: 5px;">
                                    <fmt:message key="encounter.edit.msgEdit"/>
                                </a>
                            </c:if>

                            <c:if test="${note.emailNote}">
                                <c:choose>
                                    <c:when test="${note.emailMinMaxMode == 'min'}">
                                        <img title="Minimize Display" id="readOnlyQuitImg${carlos:forHtmlAttribute(note.globalNoteId)}"
                                             style="float: right;" alt="Minimize Display" data-note-action="minReadOnly"
                                             data-note-id="${carlos:forHtmlAttribute(note.globalNoteId)}"
                                             src="${pageContext.request.contextPath}/encounter/graphics/triangle_up.gif">
                                    </c:when>
                                    <c:otherwise>
                                        <fmt:message key="encounter.MaxDisplay.title" var="emailMaxTitle"/>
                                        <img title="${carlos:forHtmlAttribute(emailMaxTitle)}" id="fullImg${carlos:forHtmlAttribute(note.globalNoteId)}"
                                             alt="Maximize Display" data-note-action="full" style="float: right;"
                                             src="${pageContext.request.contextPath}/encounter/graphics/triangle_down.gif"/>
                                    </c:otherwise>
                                </c:choose>
                            </c:if>

                            <c:if test="${not empty note.viewLinkAction}">
                                <div class="view-links" style="${note.magicNote ? carlos:forHtmlAttribute(note.bgColour) : ''}">
                                    <c:if test="${not empty note.viewLinkProblem}">
                                        <i class="fa-solid fa-triangle-exclamation" role="img"
                                           aria-label="${carlos:forHtmlAttribute(note.viewLinkProblem)}"
                                           title="${carlos:forHtmlAttribute(note.viewLinkProblem)}"></i>
                                    </c:if>
                                    <c:choose>
                                        <c:when test="${not empty note.viewLinkTitleKey}">
                                            <fmt:message key="${note.viewLinkTitleKey}" var="resolvedViewTitle"/>
                                        </c:when>
                                        <c:otherwise>
                                            <c:set var="resolvedViewTitle" value="${note.viewLinkTitleText}"/>
                                        </c:otherwise>
                                    </c:choose>
                                    <a class="links" title="${carlos:forHtmlAttribute(resolvedViewTitle)}"
                                       id="view${carlos:forHtmlAttribute(note.globalNoteId)}"
                                       href="#"
                                       data-note-action="${carlos:forHtmlAttribute(note.viewLinkAction)}"
                                       data-url="${carlos:forHtmlAttribute(note.viewLinkUrl)}"
                                       <c:if test="${not empty note.viewLinkWindow}">data-window="${carlos:forHtmlAttribute(note.viewLinkWindow)}"</c:if>
                                       <c:if test="${note.viewLinkAction == 'popup' and note.viewLinkLabelKey == 'encounter.view.rxView'}">style="float: right; margin-right: 5px;"</c:if>
                                       <c:if test="${note.viewLinkAction == 'document'}">style="float: right;"</c:if>><fmt:message key="${note.viewLinkLabelKey}"/></a>
                                </div>
                            </c:if>

                            <div id="wrapper${carlos:forHtmlAttribute(note.globalNoteId)}" style="${note.magicNote ? carlos:forHtmlAttribute(note.bgColour) : ''}">
                                <div id="txt${carlos:forHtmlAttribute(note.globalNoteId)}" name="${note.readonlyExpandable ? 'expandableReadonlyNoteText' : ''}">
                                    <c:choose>
                                        <c:when test="${note.bodyMode == 'formatted'}"><div class="note-md"><casemgmt:noteMarkup nodes="${note.formattedNodes}"/></div><template class="note-src"><carlos:encode value="${note.rawNote}"/></template></c:when>
                                        <c:when test="${note.bodyMode == 'plain'}">${carlos:forHtmlContentWithBreaks(note.rawNote)}</c:when>
                                        <c:otherwise><carlos:encode value="${note.shortText}"/></c:otherwise>
                                    </c:choose>
                                </div>

                                <c:if test="${note.showObservationInWrapper}">
                                    <div id="observation${carlos:forHtmlAttribute(note.globalNoteId)}" style="display:ruby;">
                                        <fmt:message key="encounter.encounterDate.title"/>:&nbsp;
                                        <span id="obs${carlos:forHtmlAttribute(note.globalNoteId)}"><carlos:encode value="${note.observationDateText}"/></span>
                                        <c:if test="${note.showCppRevision}">
                                            &nbsp;<fmt:message key="encounter.noteRev.title"/>
                                            <c:choose>
                                                <c:when test="${note.hasRevision}">
                                                    <a style="color:#ddddff;" href="#"
                                                       data-note-action="history"
                                                       data-note-id="${carlos:forHtmlAttribute(note.cppHistoryNoteId)}"><carlos:encode value="${note.cppRevisionText}"/></a>
                                                </c:when>
                                                <c:otherwise>N/A</c:otherwise>
                                            </c:choose>
                                        </c:if>
                                    </div>
                                </c:if>
                            </div>

                            <c:if test="${note.showBottomMin}">
                                <fmt:message key="encounter.MinDisplay.title" var="bottomMinTitle"/>
                                <img title="${carlos:forHtmlAttribute(bottomMinTitle)}" id="bottomQuitImg${carlos:forHtmlAttribute(note.globalNoteId)}"
                                     alt="${carlos:forHtmlAttribute(bottomMinTitle)}" data-note-action="min"
                                     style="float: right; margin-right: 5px; margin-bottom: 3px;"
                                     src="${pageContext.request.contextPath}/encounter/graphics/triangle_up.gif"/>
                            </c:if>

                            <c:if test="${note.showSignatureBlock}">
                                <div id="sig${carlos:forHtmlAttribute(note.globalNoteId)}" class="sig" style="${note.emailNote ? carlos:forHtmlAttribute(note.bgColour) : ''}">
                                    <div id="sumary${carlos:forHtmlAttribute(note.globalNoteId)}" style="${note.emailNote ? 'color: #FFF !important' : ''}">
                                        <div id="observation${carlos:forHtmlAttribute(note.globalNoteId)}" style="float: right; margin-right: 3px;">
                                            <fmt:message key="encounter.encounterDate.title"/>:&nbsp;
                                            <span id="obs${carlos:forHtmlAttribute(note.globalNoteId)}"><carlos:encode value="${note.observationDateText}"/></span>&nbsp;
                                            <c:if test="${not note.emailNote}">
                                                <fmt:message key="encounter.noteRev.title"/>
                                                <c:choose>
                                                    <c:when test="${note.hasRevision}">
                                                        <a href="#" data-note-action="history"
                                                           data-note-id="${carlos:forHtmlAttribute(note.globalNoteId)}"><carlos:encode value="${note.revision}"/></a>
                                                    </c:when>
                                                    <c:otherwise>N/A</c:otherwise>
                                                </c:choose>
                                            </c:if>
                                        </div>

                                        <c:if test="${not note.emailNote}">
                                            <div>
                                                <span style="float: left;"><fmt:message key="encounter.editors.title"/>:</span>
                                                <ul style="list-style: none inside none; margin: 0;">
                                                    <c:forEach var="editorName" items="${note.editorNames}" varStatus="edStatus">
                                                        <c:if test="${edStatus.index % 2 == 0}">
                                                            <li><carlos:encode value="${editorName}"/>;
                                                        </c:if>
                                                        <c:if test="${edStatus.index % 2 != 0}">
                                                            <carlos:encode value="${editorName}"/></li>
                                                        </c:if>
                                                        <c:if test="${edStatus.last and edStatus.index % 2 == 0}">
                                                            </li>
                                                        </c:if>
                                                    </c:forEach>
                                                    <c:if test="${empty note.editorNames}"><li></li></c:if>
                                                </ul>
                                            </div>
                                        </c:if>

                                        <c:if test="${note.showEncounterTime}">
                                            <div style="clear: right; margin-right: 3px; float: right;">
                                                <fmt:message key="encounter.encounterTime.title"/>:&nbsp;<span id="encTime${carlos:forHtmlAttribute(note.globalNoteId)}"><carlos:encode value="${note.encounterTime}"/></span>
                                            </div>
                                        </c:if>

                                        <c:if test="${not note.emailNote}">
                                            <div style="clear: right; margin-right: 3px; float: right;">
                                                <fmt:message key="encounter.encType.title"/>:&nbsp;
                                                <span id="encType${carlos:forHtmlAttribute(note.globalNoteId)}"><c:if test="${not empty note.encounterType}">&quot;<carlos:encode value="${note.encounterType}"/>&quot;</c:if></span>
                                            </div>

                                            <div>
                                                <span style="float: left;"><fmt:message key="encounter.assignedIssues.title"/></span>
                                                <c:if test="${not empty note.issueDescriptions}">
                                                    <ul style="float: left; list-style:none; margin: 0;">
                                                        <c:forEach var="issueDescription" items="${note.issueDescriptions}">
                                                            <li><carlos:encode value="${issueDescription}"/></li>
                                                        </c:forEach>
                                                    </ul>
                                                </c:if>
                                                <br style="clear: both;"/>
                                            </div>
                                        </c:if>

                                        <c:if test="${note.emailNote}">
                                            <div>Email Note</div>
                                        </c:if>
                                    </div>
                                </div>
                            </c:if>
                        </c:otherwise>
                    </c:choose>
                </div>
            </div>
        </c:forEach>

        <c:if test="${page.renderFallbackEditor}">
            <div id="nc${carlos:forHtmlAttribute(page.offset)}${carlos:forHtmlAttribute(page.savedId)}" class="note noteRounded encounter-note">
                <input type="hidden" id="signed${carlos:forHtmlAttribute(page.savedId)}" value="false"/>
                <input type="hidden" id="full${carlos:forHtmlAttribute(page.savedId)}" value="true"/>
                <input type="hidden" id="bgColour${carlos:forHtmlAttribute(page.savedId)}" value="color:#000000;background-color:#CCCCFF;"/>
                <input type="hidden" id="editWarn${carlos:forHtmlAttribute(page.savedId)}" value="false"/>
                <div id="n${carlos:forHtmlAttribute(page.savedId)}">
                    <textarea tabindex="7" cols="84" rows="10" class="txtArea boxsizingBorder" wrap="soft"
                              style="line-height: 1.1em;" name="caseNote_note"
                              id="caseNote_note${carlos:forHtmlAttribute(page.savedId)}"><carlos:encode value="${page.fallbackNoteText}"/></textarea>
                    <div class="sig" id="sig${carlos:forHtmlAttribute(page.savedId)}">
                        <c:set var="issueList" value="${page.fallbackIssueList}" scope="request"/>
                        <%@ include file="/WEB-INF/jsp/casemgmt/noteIssueList.jsp" %>
                    </div>
                </div>
            </div>
        </c:if>

        <%-- Each successful batch has a marker, including the zero-note end of a chart.
             Only the current request may consume its state and start an editor. --%>
        <div hidden data-note-batch
             data-size="${carlos:forHtmlAttribute(page.noteSize)}"
             data-offset="${carlos:forHtmlAttribute(page.offset)}"
             data-max-id="${carlos:forHtmlAttribute(page.maxId)}"
             data-found="${page.found ? 'true' : 'false'}"
             data-saved-id="${carlos:forHtmlAttribute(page.savedId)}"
             data-initial="${page.initialBatch ? 'true' : 'false'}"
             data-restored-draft-pending="${page.restoredDraftPending ? 'true' : 'false'}"
             data-locked="${page.locked ? 'true' : 'false'}"
             data-same-user="${page.sameUser ? 'true' : 'false'}"
             data-lock-address="${carlos:forHtmlAttribute(page.lockAddress)}"
             data-single-line="${page.singleLine ? 'true' : 'false'}"
             data-reason="${carlos:forHtmlAttribute(page.reason)}">
            <c:forEach var="unlockedId" items="${page.unlockedNotes}">
                <span data-unlocked="${carlos:forHtmlAttribute(unlockedId)}"></span>
            </c:forEach>
            <c:if test="${page.noteBody != null}">
                <span data-body="${carlos:forHtmlAttribute(page.noteBody)}"></span>
            </c:if>
            <c:forEach var="templateName" items="${page.templateNames}">
                <span data-template="${carlos:forHtmlAttribute(templateName)}"></span>
            </c:forEach>
        </div>
        <%-- An HTML parser can auto-close a truncated data-note-batch. Check the raw end too. --%>
        <!--carlos-note-batch-end-->
    </c:otherwise>
</c:choose>
