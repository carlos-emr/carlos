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
    Purpose: Multi-page stored document viewer popup.
    Parameters: page (MultiPageDocDisplayViewModel populated by DocumentBrowserController#showAllPages).
    @since 2008
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.javascript.calendar" var="calendarLang"/>
<fmt:message key="dms.documentReport.msgDelete" var="msgDeleteText"/>
<fmt:message key="oscarMDS.segmentDisplay.msgCommentNotSaved" var="msgCommentNotSavedText"/>
<fmt:message key="oscarMDS.segmentDisplay.btnAcknowledge" var="btnAcknowledgeText"/>
<fmt:message key="oscarMDS.index.btnForward" var="btnForwardText"/>
<fmt:message key="oscarMDS.index.btnFile" var="btnFileText"/>
<fmt:message key="global.btnClose" var="btnCloseText"/>
<fmt:message key="global.btnPrint" var="btnPrintText"/>
<fmt:message key="global.btnSave" var="btnSaveText"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <title><fmt:message key="oscarMDS.segmentDisplay.title"/></title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
    <carlos:stylesheet href="/share/calendar/calendar.css"/>
    <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
    <carlos:stylesheet href="/css/showDocument.css"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
    <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
    <carlos:script src="/share/calendar/lang/${calendarLang}" defer="defer"/>
    <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosAutocomplete.js" defer="defer"/>
    <carlos:script src="/js/demographicProviderAutocomplete.js" defer="defer"/>
    <carlos:script src="/js/documentImageLoader.js" defer="defer"/>
    <%@ include file="/WEB-INF/jsp/documentManager/documentMutationScripts.jspf" %>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/share/javascript/oscarMDSIndex.js" defer="defer"/>
    <carlos:script src="/js/documentManager/multiPageDocDisplay.js" defer="defer"/>
    <style>
        .multi-page-hidden {
            display: none;
        }

        .multi-page-nav {
            text-align: right;
            font-weight: bold;
        }

        .multi-page-status {
            color: red;
        }

        .multi-page-save-ok {
            display: none;
            color: blue;
        }

        .multi-page-mrp-fail {
            color: red;
            font-style: italic;
            display: none;
        }
    </style>
</head>
<body class="multiPage">
<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>

<div id="labdoc_${carlos:forHtmlAttribute(page.docId())}"
     data-start="documentManager.multiPageDocDisplay"
     data-settings="${carlos:forJsonAttribute(page.settings())}"
     data-msg-delete="${carlos:forHtmlAttribute(msgDeleteText)}"
     data-msg-comment-not-saved="${carlos:forHtmlAttribute(msgCommentNotSavedText)}">
    <table class="docTable">
        <tr>
            <td colspan="8">
                <div class="multi-page-nav">
                    <c:if test="${page.multiPage()}">
                        <button type="button" id="firstP" class="link-button multi-page-hidden"
                                data-on-click="documentManager.multiPageDocDisplay.firstPage"
                                data-doc-id="${carlos:forHtmlAttribute(page.docId())}">First</button>
                        <button type="button" id="prevP" class="link-button multi-page-hidden"
                                data-on-click="documentManager.multiPageDocDisplay.prevPage"
                                data-doc-id="${carlos:forHtmlAttribute(page.docId())}">Prev</button>
                        <button type="button" id="nextP" class="link-button"
                                data-on-click="documentManager.multiPageDocDisplay.nextPage"
                                data-doc-id="${carlos:forHtmlAttribute(page.docId())}">Next</button>
                        <button type="button" id="lastP" class="link-button"
                                data-on-click="documentManager.multiPageDocDisplay.lastPage"
                                data-doc-id="${carlos:forHtmlAttribute(page.docId())}">Last</button>
                    </c:if>
                </div>
                <div id="docDispPDF_${carlos:forHtmlAttribute(page.docId())}">
                    <img id="docImg_${carlos:forHtmlAttribute(page.docId())}"
                         src="${carlos:forHtmlAttribute(page.imageUrl())}"
                         alt="${carlos:forHtmlAttribute(page.docDescription())}"/>
                </div>
            </td>
            <td class="valign-top" style="width: 30%;">
                <fieldset>
                    <legend>Patient: <carlos:encode value="${page.demoName()}"/></legend>
                    <table class="docInfoTable">
                        <tr>
                            <td><fmt:message key="inboxmanager.document.DocumentUploaded"/></td>
                            <td><carlos:encode value="${page.dateTimeStamp()}"/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key="inboxmanager.document.ContentType"/></td>
                            <td><carlos:encode value="${page.contentType()}"/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key="inboxmanager.document.NumberOfPages"/></td>
                            <td>
                                <span id="viewedPage_${carlos:forHtmlAttribute(page.docId())}">1</span>
                                / <span id="numPages_${carlos:forHtmlAttribute(page.docId())}">${carlos:forHtmlContent(page.numOfPageStr())}</span>
                            </td>
                        </tr>
                    </table>

                    <form id="forms_${carlos:forHtmlAttribute(page.docId())}"
                          data-on-submit="documentManager.multiPageDocDisplay.save">
                        <input type="hidden" name="documentId" value="${carlos:forHtmlAttribute(page.docId())}"/>
                        <input type="hidden" name="saved" id="saved${carlos:forHtmlAttribute(page.docId())}"
                               value="${page.hasPatient() ? 'true' : 'false'}"/>
                        <table>
                            <tr>
                                <td><fmt:message key="dms.documentReport.msgDocType"/>:</td>
                                <td>
                                    <select name="docType" id="docType_${carlos:forHtmlAttribute(page.docId())}">
                                        <option value=""><fmt:message key="dms.addDocument.formSelect"/></option>
                                        <c:forEach items="${page.docTypes()}" var="doctype">
                                            <option value="${carlos:forHtmlAttribute(doctype)}"<c:if test="${page.docType() eq doctype}"> selected="selected"</c:if>><carlos:encode value="${doctype}"/></option>
                                        </c:forEach>
                                    </select>
                                </td>
                            </tr>
                            <tr>
                                <td><fmt:message key="dms.documentReport.msgDocDesc"/>:</td>
                                <td>
                                    <input id="docDesc_${carlos:forHtmlAttribute(page.docId())}" type="text"
                                           name="documentDescription"
                                           value="${carlos:forHtmlAttribute(page.docDescription())}"/>
                                </td>
                            </tr>
                            <tr>
                                <td><fmt:message key="inboxmanager.document.ObservationDateMsg"/></td>
                                <td>
                                    <input id="observationDate${carlos:forHtmlAttribute(page.docId())}"
                                           name="observationDate" type="text"
                                           value="${carlos:forHtmlAttribute(page.observationDate())}"/>
                                    <button type="button" id="obsdate${carlos:forHtmlAttribute(page.docId())}"
                                            class="plain-button"
                                            data-on-mouseover="documentManager.multiPageDocDisplay.renderCalendar"
                                            data-input-id="observationDate${carlos:forHtmlAttribute(page.docId())}">
                                        <img title="Calendar" src="${pageContext.request.contextPath}/images/cal.gif" alt="Calendar"/>
                                    </button>
                                </td>
                            </tr>
                            <tr>
                                <td><fmt:message key="inboxmanager.document.DemographicMsg"/></td>
                                <td>
                                    <input id="demofind${carlos:forHtmlAttribute(page.docId())}" type="hidden" name="demog"
                                           value="${carlos:forHtmlAttribute(page.demographicId())}"/>
                                    <input id="demofindName${carlos:forHtmlAttribute(page.docId())}" type="hidden" name="demofindName"
                                           value="${carlos:forHtmlAttribute(page.demoName())}"/>
                                    <c:choose>
                                        <c:when test="${page.hasPatient()}">
                                            <carlos:encode value="${page.demoName()}"/>
                                        </c:when>
                                        <c:otherwise>
                                            <input type="text" id="autocompletedemo${carlos:forHtmlAttribute(page.docId())}"
                                                   name="demographicKeyword"
                                                   data-on-change="documentManager.multiPageDocDisplay.checkSave"
                                                   data-doc-id="${carlos:forHtmlAttribute(page.docId())}"/>
                                        </c:otherwise>
                                    </c:choose>
                                    <br/>
                                    <input id="mrp_${carlos:forHtmlAttribute(page.docId())}" type="checkbox"
                                           name="demoLink"
                                           data-on-click="documentManager.multiPageDocDisplay.sendMrp"/>
                                    <label for="mrp_${carlos:forHtmlAttribute(page.docId())}">Send to MRP</label>
                                    <span id="mrp_fail_${carlos:forHtmlAttribute(page.docId())}" class="multi-page-mrp-fail">
                                        <fmt:message key="inboxmanager.document.SendToMRPFailedMsg"/>
                                    </span>
                                </td>
                            </tr>
                            <tr>
                                <td><fmt:message key="inboxmanager.document.FlagProviderMsg"/></td>
                                <td>
                                    <input type="hidden" name="provi" id="provfind${carlos:forHtmlAttribute(page.docId())}"/>
                                    <input type="text" id="autocompleteprov${carlos:forHtmlAttribute(page.docId())}"
                                           name="providerKeyword"/>
                                    <div id="providerList${carlos:forHtmlAttribute(page.docId())}"></div>
                                </td>
                            </tr>
                            <tr>
                                <td>
                                    <span id="saveSucessMsg_${carlos:forHtmlAttribute(page.docId())}" class="multi-page-save-ok">
                                        <fmt:message key="inboxmanager.document.SuccessfullySavedMsg"/>
                                    </span>
                                </td>
                                <td>
                                    <input type="submit" name="save" id="save${carlos:forHtmlAttribute(page.docId())}"
                                           value="${carlos:forHtmlAttribute(btnSaveText)}"
                                           <c:if test="${not page.hasPatient()}">disabled="disabled"</c:if>/>
                                </td>
                            </tr>
                            <tr>
                                <td colspan="2">
                                    <fmt:message key="inboxmanager.document.LinkedProvidersMsg"/>
                                    <ul>
                                        <c:forEach items="${page.linkedProviders()}" var="linkedName">
                                            <li><carlos:encode value="${linkedName}"/></li>
                                        </c:forEach>
                                    </ul>
                                </td>
                            </tr>
                        </table>
                    </form>
                </fieldset>

                <c:if test="${not empty page.acknowledgements()}">
                    <fieldset>
                        <table style="width: 100%;">
                            <tr>
                                <td class="align-center bg-white">
                                    <div class="FieldData">
                                        <c:forEach items="${page.acknowledgements()}" var="ack">
                                            <carlos:encode value="${ack.providerName()}"/> :
                                            <span class="multi-page-status"><carlos:encode value="${ack.statusLabel()}"/></span>
                                            &nbsp;
                                            <carlos:encode value="${ack.timestamp()}"/>,&nbsp;
                                            comment: <carlos:encode value="${ack.comment()}"/>
                                            <br/>
                                        </c:forEach>
                                    </div>
                                </td>
                            </tr>
                        </table>
                    </fieldset>
                </c:if>

                <fieldset>
                    <legend><span class="FieldData"><i>Next Appointment: <carlos:encode value="${page.nextApptText()}"/></i></span></legend>
                    <form id="reassignForm_${carlos:forHtmlAttribute(page.docId())}"
                          name="reassignForm_${carlos:forHtmlAttribute(page.docId())}" method="post" action="">
                        <input type="hidden" name="flaggedLabs" value="${carlos:forHtmlAttribute(page.docId())}"/>
                        <input type="hidden" name="selectedProviders" value=""/>
                        <input type="hidden" name="labType" value="DOC"/>
                        <input type="hidden" name="labType${carlos:forHtmlAttribute(page.docId())}DOC" value="imNotNull"/>
                        <input type="hidden" name="providerNo" value="${carlos:forHtmlAttribute(page.providerNo())}"/>
                        <input type="hidden" name="favorites" value=""/>
                        <input type="hidden" name="ajax" value="yes"/>
                    </form>
                </fieldset>

                <fieldset>
                    <legend><fmt:message key="inboxmanager.document.Comment"/></legend>
                    <form name="acknowledgeForm_${carlos:forHtmlAttribute(page.docId())}"
                          id="acknowledgeForm_${carlos:forHtmlAttribute(page.docId())}"
                          method="post" action=""
                          data-on-submit="documentManager.multiPageDocDisplay.acknowledge">
                        <input type="hidden" name="segmentID" value="${carlos:forHtmlAttribute(page.docId())}"/>
                        <input type="hidden" name="multiID" value="${carlos:forHtmlAttribute(page.docId())}"/>
                        <input type="hidden" name="providerNo" value="${carlos:forHtmlAttribute(page.providerNo())}"/>
                        <input type="hidden" name="status" value="A"/>
                        <input type="hidden" name="labType" value="DOC"/>
                        <input type="hidden" name="ajaxcall" value="yes"/>
                        <textarea name="comment" cols="40" rows="4"></textarea>
                        <br/>
                        <input type="submit" value="${carlos:forHtmlAttribute(btnAcknowledgeText)}"/>
                        <input type="button" class="smallButton" value="Comment"
                               data-on-click="documentManager.multiPageDocDisplay.comment"
                               data-doc-id="${carlos:forHtmlAttribute(page.docId())}"
                               data-ack-status="${carlos:forHtmlAttribute(page.curAckStatus())}"/>
                        <input type="button" class="smallButton" value="${carlos:forHtmlAttribute(btnForwardText)}"
                               data-on-click="documentManager.multiPageDocDisplay.forward"
                               data-doc-id="${carlos:forHtmlAttribute(page.docId())}"/>
                        <input type="button" class="smallButton" value="${carlos:forHtmlAttribute(btnFileText)}"
                               data-on-click="documentManager.multiPageDocDisplay.file"
                               data-doc-id="${carlos:forHtmlAttribute(page.docId())}"/>
                        <input type="button" value=" ${carlos:forHtmlAttribute(btnCloseText)} "
                               data-on-click="close-window"/>
                        <input type="button" value=" ${carlos:forHtmlAttribute(btnPrintText)} "
                               data-on-click="documentManager.multiPageDocDisplay.popup"
                               data-height="700" data-width="960"
                               data-window-name="file download"
                               data-url="${carlos:forHtmlAttribute(page.downloadUrl())}"/>
                        <c:if test="${page.hasPatient()}">
                            <input type="button" value="Msg"
                                   data-on-click="documentManager.multiPageDocDisplay.popup"
                                   data-height="700" data-width="960"
                                   data-window-name="msg"
                                   data-url="${carlos:forHtmlAttribute(page.msgUrl())}"/>
                            <input type="button" value="Tickler"
                                   data-on-click="documentManager.multiPageDocDisplay.popup"
                                   data-height="450" data-width="600"
                                   data-window-name="tickler"
                                   data-url="${carlos:forHtmlAttribute(page.ticklerUrl())}"/>
                            <input type="button" value="eChart"
                                   data-on-click="documentManager.multiPageDocDisplay.popup"
                                   data-height="710" data-width="1024"
                                   data-window-name="encounter"
                                   data-url="${carlos:forHtmlAttribute(page.eChartUrl())}"/>
                            <c:if test="${page.showDelete()}">
                                <input type="button" value="Delete"
                                       data-on-click="documentManager.multiPageDocDisplay.deleteDoc"
                                       data-doc-id="${carlos:forHtmlAttribute(page.docId())}"
                                       data-doc-description="${carlos:forHtmlAttribute(page.docDescription())}"/>
                            </c:if>
                        </c:if>
                    </form>
                </fieldset>
            </td>
        </tr>
        <tr>
            <td colspan="8">
                <div class="multi-page-nav">
                    <c:if test="${page.multiPage()}">
                        <button type="button" id="firstP2" class="link-button multi-page-hidden"
                                data-on-click="documentManager.multiPageDocDisplay.firstPage"
                                data-doc-id="${carlos:forHtmlAttribute(page.docId())}">First</button>
                        <button type="button" id="prevP2" class="link-button multi-page-hidden"
                                data-on-click="documentManager.multiPageDocDisplay.prevPage"
                                data-doc-id="${carlos:forHtmlAttribute(page.docId())}">Prev</button>
                        <button type="button" id="nextP2" class="link-button"
                                data-on-click="documentManager.multiPageDocDisplay.nextPage"
                                data-doc-id="${carlos:forHtmlAttribute(page.docId())}">Next</button>
                        <button type="button" id="lastP2" class="link-button"
                                data-on-click="documentManager.multiPageDocDisplay.lastPage"
                                data-doc-id="${carlos:forHtmlAttribute(page.docId())}">Last</button>
                    </c:if>
                </div>
            </td>
            <td>&nbsp;</td>
        </tr>
        <tr>
            <td colspan="9">
                <hr style="width: 100%; border-color: blue;"/>
            </td>
        </tr>
    </table>
</div>
</body>
</html>
