<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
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

    SPDX-License-Identifier: GPL-2.0-or-later
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib prefix="csrf" uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="vm" value="${requestScope.hrmReportViewModel}"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<fmt:message key="oscarMDS.segmentDisplay.labResults" var="labResultsReason"/>
<fmt:message key="dms.error.descriptionTooLong" var="descriptionTooLongMsg"/>

<c:choose>
    <c:when test="${vm != null and vm.accessRefused}">
        <div class="hrm-report-refused" role="alert"><fmt:message key="demographic.demographiceditdemographic.accessDenied"/></div>
    </c:when>
    <c:otherwise>
        <c:if test="${not vm.inboxInline}">
            <!DOCTYPE html>
            <html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
            <head>
                <meta charset="UTF-8">
                <title><fmt:message key="hrm.displayHRMDocList.reportTitle"/></title>
                <link rel="stylesheet" type="text/css" href="${carlos:forHtmlAttribute(ctx)}/library/jquery/jquery-ui.theme-1.14.2.min.css">
                <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/library/jquery/jquery-3.7.1.min.js"></script>
                <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/library/jquery/jquery-compat.js"></script>
                <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/library/jquery/jquery-ui-1.14.2.min.js"></script>
                <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/share/javascript/Oscar.js"></script>
                <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/js/demographicProviderAutocomplete.js"></script>
                <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/js/carlosAutocomplete.js"></script>
                <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/hospitalReportManager/hrmActions.js"></script>
            </head>
            <body>
        </c:if>

        <c:set var="docId" value="${vm.reportId}"/>
        <c:set var="hasLinkedPatient" value="${not empty vm.linkedDemographicNo}"/>

        <script type="text/javascript">
            var contextpath = "${carlos:forJavaScriptBlock(ctx)}";
            if (typeof window.hrmReportPopup !== "function") {
                window.hrmReportPopup = function (reportId, fallbackDemoNo, actionKind, curDate, reasonEncoded) {
                    var hiddenEl = document.getElementById("demofind" + reportId + "hrm");
                    var demoNo = "";
                    if (hiddenEl) {
                        var rawVal = String(hiddenEl.value || "").trim();
                        if (!rawVal || rawVal === "-1" || rawVal.toLowerCase() === "null") {
                            return false;
                        }
                        demoNo = rawVal;
                    } else {
                        demoNo = String(fallbackDemoNo || "").trim();
                        if (!demoNo || demoNo === "-1" || demoNo.toLowerCase() === "null") {
                            return false;
                        }
                    }
                    var encDemo = encodeURIComponent(demoNo);
                    var encReport = encodeURIComponent(String(reportId));
                    var url = "";
                    var title = "hrmAction";
                    if (actionKind === "msg") {
                        url = contextpath + "/messenger/SendDemoMessage?demographic_no=" + encDemo;
                        title = "msg";
                    } else if (actionKind === "tickler") {
                        url = contextpath + "/tickler/ForwardDemographicTickler?docType=HRM&docId=" + encReport + "&demographic_no=" + encDemo;
                        title = "tickler";
                    } else if (actionKind === "echart") {
                        url = contextpath + "/encounter/IncomingEncounter?updateParent=false&reason=" + reasonEncoded
                            + "&curDate=" + encodeURIComponent(curDate || "")
                            + "&appointmentNo=&appointmentDate=&startTime=&status=&demographicNo=" + encDemo;
                        title = "echart";
                    } else if (actionKind === "master") {
                        url = contextpath + "/demographic/DemographicEdit?demographic_no=" + encDemo;
                        title = "master";
                    } else if (actionKind === "appt") {
                        url = contextpath + "/demographic/DemographicApptHistory?orderby=appttime&dboperation=appt_history&limit1=0&limit2=25&demographic_no=" + encDemo;
                        title = "appt";
                    }
                    if (!url) {
                        return false;
                    }
                    if (typeof popup2 === "function") {
                        popup2(700, 960, 0, 0, url, title);
                    } else {
                        window.open(url, title, "height=700,width=960,scrollbars=yes,resizable=yes");
                    }
                    return false;
                };
            }
        </script>

        <div id="hrmdoc_${carlos:forHtmlAttribute(docId)}"
             data-inbox-inline="${carlos:forHtmlAttribute(vm.inboxInline)}"
             data-inbox-window="${carlos:forHtmlAttribute(vm.inWindow)}">

            <c:choose>
                <c:when test="${not vm.reportParsed}">
                    <div role="alert" class="alert alert-warning">
                        <h3>Hospital report could not be loaded or was not found.</h3>
                    </div>
                </c:when>
                <c:otherwise>
                    <div id="buttonBox" class="hrm-button-bar">
                        <input type="button" id="msgBtn_${carlos:forHtmlAttribute(docId)}" value="Msg"
                               <c:if test="${not hasLinkedPatient}">disabled="disabled"</c:if>
                               onclick="return window.hrmReportPopup('${carlos:forJavaScriptAttribute(docId)}', '${carlos:forJavaScriptAttribute(vm.linkedDemographicNo)}', 'msg', '${carlos:forJavaScriptAttribute(vm.currentDateIso)}', '${carlos:forUriComponent(labResultsReason)}');"/>
                        <input type="button" id="mainTickler_${carlos:forHtmlAttribute(docId)}" value="Tickler"
                               <c:if test="${not hasLinkedPatient}">disabled="disabled"</c:if>
                               onclick="return window.hrmReportPopup('${carlos:forJavaScriptAttribute(docId)}', '${carlos:forJavaScriptAttribute(vm.linkedDemographicNo)}', 'tickler', '${carlos:forJavaScriptAttribute(vm.currentDateIso)}', '${carlos:forUriComponent(labResultsReason)}');"/>
                        <input type="button" id="mainEchart_${carlos:forHtmlAttribute(docId)}" value="E-Chart"
                               <c:if test="${not hasLinkedPatient}">disabled="disabled"</c:if>
                               onclick="return window.hrmReportPopup('${carlos:forJavaScriptAttribute(docId)}', '${carlos:forJavaScriptAttribute(vm.linkedDemographicNo)}', 'echart', '${carlos:forJavaScriptAttribute(vm.currentDateIso)}', '${carlos:forUriComponent(labResultsReason)}');"/>
                        <input type="button" id="mainMaster_${carlos:forHtmlAttribute(docId)}" value="Master"
                               <c:if test="${not hasLinkedPatient}">disabled="disabled"</c:if>
                               onclick="return window.hrmReportPopup('${carlos:forJavaScriptAttribute(docId)}', '${carlos:forJavaScriptAttribute(vm.linkedDemographicNo)}', 'master', '${carlos:forJavaScriptAttribute(vm.currentDateIso)}', '${carlos:forUriComponent(labResultsReason)}');"/>
                        <input type="button" id="mainApptHistory_${carlos:forHtmlAttribute(docId)}" value="Appt History"
                               <c:if test="${not hasLinkedPatient}">disabled="disabled"</c:if>
                               onclick="return window.hrmReportPopup('${carlos:forJavaScriptAttribute(docId)}', '${carlos:forJavaScriptAttribute(vm.linkedDemographicNo)}', 'appt', '${carlos:forJavaScriptAttribute(vm.currentDateIso)}', '${carlos:forUriComponent(labResultsReason)}');"/>
                    </div>

                    <div id="hrmReportContent">
                        <div id="hrmHeader">
                            <h3>${carlos:forHtml(vm.reportClass)}<c:if test="${not empty vm.reportSubClass}"> - ${carlos:forHtml(vm.reportSubClass)}</c:if></h3>
                        </div>

                        <div id="hrmNotice">
                            <c:if test="${vm.notMostCurrentVersion}">
                                <div role="alert" class="alert alert-warning hrm-older-version-notice">
                                    This is not the most current version of this report.
                                </div>
                            </c:if>
                            <c:if test="${fn:length(vm.relatedReports) > 1}">
                                <span id="similarNotice${carlos:forHtmlAttribute(docId)}">
                                    Related reports:
                                    <c:forEach var="rel" items="${vm.relatedReports}">
                                        <c:choose>
                                            <c:when test="${rel.current}">
                                                [${carlos:forHtml(rel.id)}]
                                            </c:when>
                                            <c:otherwise>
                                                <a href="${carlos:forHtmlAttribute(ctx)}/hospitalReportManager/Display?id=${carlos:forUriComponent(rel.id)}">[${carlos:forHtml(rel.id)}]</a>
                                            </c:otherwise>
                                        </c:choose>
                                    </c:forEach>
                                    <a href="#" onclick="makeIndependent('${carlos:forJavaScriptAttribute(docId)}'); return false;">(Make Independent)</a>
                                </span>
                                <span id="similarstatus${carlos:forHtmlAttribute(docId)}"></span>
                            </c:if>
                        </div>

                        <div class="hrm-report-body">
                            <c:choose>
                                <c:when test="${vm.binary}">
                                    <c:set var="downloadBaseUrl" value="${ctx}/hospitalReportManager/HRMDownloadFile?hash=${carlos:forUriComponent(vm.downloadHash)}"/>
                                    <c:choose>
                                        <c:when test="${vm.mediaPreviewKind eq 'PDF'}">
                                            <iframe src="${carlos:forHtmlAttribute(downloadBaseUrl)}&amp;disposition=inline"
                                                    title="HRM PDF Report"
                                                    style="width:100%; height:80vh; border:0;"></iframe>
                                        </c:when>
                                        <c:when test="${vm.mediaPreviewKind eq 'IMAGE'}">
                                            <img src="${carlos:forHtmlAttribute(downloadBaseUrl)}&amp;disposition=inline"
                                                 alt="HRM Report Attachment" style="max-width:100%;"/>
                                        </c:when>
                                    </c:choose>
                                    <p>
                                        <a href="${carlos:forHtmlAttribute(downloadBaseUrl)}">Download Attachment (${carlos:forHtml(vm.fileExtension)})</a>
                                    </p>
                                </c:when>
                                <c:otherwise>
                                    <div class="hrm-text-content">
                                        <c:forEach var="line" items="${vm.textLines}" varStatus="st">
                                            ${carlos:forHtml(line)}<c:if test="${not st.last}"><br /></c:if>
                                        </c:forEach>
                                    </div>
                                </c:otherwise>
                            </c:choose>
                        </div>
                    </div>

                    <div id="infoBox" class="hrm-info-sidebar">
                        <div><strong>Report Date:</strong> ${carlos:forHtml(vm.reportDate)}</div>
                        <div>
                            <strong>Demographic Info:</strong>
                            ${carlos:forHtml(vm.patientLegalName)}
                            <c:if test="${not empty vm.patientDob}"> | DOB: ${carlos:forHtml(vm.patientDob)}</c:if>
                            <c:if test="${not empty vm.patientGender}"> | ${carlos:forHtml(vm.patientGender)}</c:if>
                            <c:if test="${not empty vm.patientHcn}"> | HCN: ${carlos:forHtml(vm.patientHcn)}</c:if>
                            <c:if test="${not empty vm.patientAddress}"> | ${carlos:forHtml(vm.patientAddress)}</c:if>
                            <c:if test="${not empty vm.patientPhone}"> | ${carlos:forHtml(vm.patientPhone)}</c:if>
                        </div>
                        <div><strong>Report Class:</strong> ${carlos:forHtml(vm.reportClass)}</div>
                        <div>
                            <strong>Subclass:</strong> ${carlos:forHtml(vm.reportSubClass)}
                            <span id="subclassstatus${carlos:forHtmlAttribute(docId)}"></span>
                            <c:forEach var="sc" items="${vm.subClasses}">
                                <div>
                                    ${carlos:forHtml(sc.subClass)}<c:if test="${not empty sc.mnemonic}">:${carlos:forHtml(sc.mnemonic)}</c:if>
                                    <c:if test="${not empty sc.description}"> (${carlos:forHtml(sc.description)})</c:if>
                                    <c:if test="${not sc.active}">
                                        <a href="#" onclick="makeActiveSubClass('${carlos:forJavaScriptAttribute(docId)}', '${carlos:forJavaScriptAttribute(sc.id)}'); return false;">(Make Active)</a>
                                    </c:if>
                                </div>
                            </c:forEach>
                            <c:forEach var="asc" items="${vm.accompanyingSubClasses}">
                                <div>
                                    ${carlos:forHtml(asc.subClass)}<c:if test="${not empty asc.mnemonic}">:${carlos:forHtml(asc.mnemonic)}</c:if>
                                    <c:if test="${not empty asc.description}"> (${carlos:forHtml(asc.description)})</c:if>
                                    <c:if test="${not empty asc.dateTime}"> - ${carlos:forHtml(asc.dateTime)}</c:if>
                                </div>
                            </c:forEach>
                        </div>
                        <div><strong>Source Author:</strong> ${carlos:forHtml(vm.sendingAuthor)}</div>

                        <div class="hrm-linked-demographic">
                            <strong>Linked Demographic:</strong>
                            <div id="demostatus${carlos:forHtmlAttribute(docId)}">
                                <c:choose>
                                    <c:when test="${hasLinkedPatient}">
                                        ${carlos:forHtml(vm.linkedDemographicName)}
                                        <a href="#" onclick="removeDemoFromHrm('${carlos:forJavaScriptAttribute(docId)}'); return false;">(remove)</a>
                                    </c:when>
                                    <c:otherwise>
                                        <i>Not currently linked</i>
                                    </c:otherwise>
                                </c:choose>
                            </div>
                            <input type="hidden" id="demofind${carlos:forHtmlAttribute(docId)}hrm"
                                   value="${carlos:forHtmlAttribute(vm.linkedDemographicNo)}"/>
                            <label>
                                <input type="checkbox" id="activeOnly${carlos:forHtmlAttribute(docId)}hrm"
                                       checked="checked"
                                       onclick="setupHrmDemoAutoCompletion('${carlos:forJavaScriptAttribute(docId)}')"/>
                                Active Only
                            </label>
                            <input type="text" id="autocompletedemo${carlos:forHtmlAttribute(docId)}hrm"
                                   <c:if test="${hasLinkedPatient}">style="display:none;"</c:if>/>
                        </div>

                        <div class="hrm-assigned-providers">
                            <strong>Assigned Providers:</strong>
                            <span id="provstatus${carlos:forHtmlAttribute(docId)}"></span>
                            <div id="assignedProviders${carlos:forHtmlAttribute(docId)}">
                                <c:choose>
                                    <c:when test="${empty vm.assignedProviders}">
                                        <i>No providers currently assigned</i>
                                    </c:when>
                                    <c:otherwise>
                                        <c:forEach var="prov" items="${vm.assignedProviders}">
                                            ${carlos:forHtml(prov.name)}<c:if test="${prov.signedOff}"><abbr title="${carlos:forHtmlAttribute(prov.signedOffTimestamp)}"> (Signed-Off ${carlos:forHtml(prov.signedOffTimestamp)})</abbr></c:if>
                                            <a href="#" onclick="removeProvFromHrm('${carlos:forJavaScriptAttribute(prov.id)}', '${carlos:forJavaScriptAttribute(docId)}'); return false;">(remove)</a><br/>
                                        </c:forEach>
                                    </c:otherwise>
                                </c:choose>
                            </div>
                            <c:if test="${not empty vm.unmatchedProviders}">
                                <div class="hrm-unmatched-providers">
                                    Unmatched Recipient(s):
                                    <c:forEach var="unmatched" items="${vm.unmatchedProviders}" varStatus="st">
                                        ${carlos:forHtml(unmatched)}<c:if test="${not st.last}">, </c:if>
                                    </c:forEach>
                                </div>
                            </c:if>
                            <div id="providerList${carlos:forHtmlAttribute(docId)}hrm">
                                <input type="hidden" id="provfind${carlos:forHtmlAttribute(docId)}hrm" value=""/>
                                <input type="text" id="autocompleteprov${carlos:forHtmlAttribute(docId)}hrm" placeholder="Assign provider..."/>
                                <div id="autocomplete_choicesprov${carlos:forHtmlAttribute(docId)}hrm"></div>
                            </div>
                        </div>

                        <div class="hrm-categorization">
                            <strong>Category:</strong>
                            <div id="showCategory_${carlos:forHtmlAttribute(docId)}"
                                 <c:if test="${vm.activeCategory == null}">style="display:none;"</c:if>>
                                <span id="hrmCategory_${carlos:forHtmlAttribute(docId)}"><c:if test="${vm.activeCategory != null}">${carlos:forHtml(vm.activeCategory.name)}</c:if></span>
                                <a href="#" onclick="editCategory('${carlos:forJavaScriptAttribute(docId)}'); return false;">(edit)</a>
                            </div>
                            <div id="chooseCategory_${carlos:forHtmlAttribute(docId)}"
                                 <c:if test="${vm.activeCategory != null}">style="display:none;"</c:if>>
                                <select id="selectedCategory_${carlos:forHtmlAttribute(docId)}"
                                        onchange="updateCategory('${carlos:forJavaScriptAttribute(docId)}')">
                                    <option value="">-- Select Category --</option>
                                    <c:forEach var="cat" items="${vm.allCategories}">
                                        <option value="${carlos:forHtmlAttribute(cat.id)}"
                                                <c:if test="${vm.activeCategory != null and vm.activeCategory.id == cat.id}">selected="selected"</c:if>>
                                            ${carlos:forHtml(cat.name)}
                                        </option>
                                    </c:forEach>
                                </select>
                            </div>
                            <span id="categorystatus${carlos:forHtmlAttribute(docId)}"></span>
                        </div>

                        <div class="hrm-print-signoff">
                            <form method="post" action="${carlos:forHtmlAttribute(ctx)}/hospitalReportManager/PrintHRMReport">
                                <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
                                <input type="hidden" name="segmentId" value="${carlos:forHtmlAttribute(docId)}"/>
                                <input type="hidden" name="hrmReportId" value="${carlos:forHtmlAttribute(docId)}"/>
                                <c:choose>
                                    <c:when test="${vm.inboxInline}">
                                        <input type="button" value="Print" onclick="printHrm('${carlos:forJavaScriptAttribute(docId)}')"/>
                                    </c:when>
                                    <c:otherwise>
                                        <input type="submit" value="Print"/>
                                    </c:otherwise>
                                </c:choose>
                            </form>
                            <input type="hidden" id="save${carlos:forHtmlAttribute(docId)}hrm" value=""/>
                            <c:choose>
                                <c:when test="${vm.currentProviderSignedOff}">
                                    <input type="button" id="signoff${carlos:forHtmlAttribute(docId)}"
                                           value="Revoke Sign-Off"
                                           onclick="revokeSignOffHrm('${carlos:forJavaScriptAttribute(docId)}')"/>
                                </c:when>
                                <c:otherwise>
                                    <input type="button" id="signoff${carlos:forHtmlAttribute(docId)}"
                                           value="Sign-Off"
                                           onclick="signOffHrm('${carlos:forJavaScriptAttribute(docId)}')"/>
                                </c:otherwise>
                            </c:choose>
                            <span id="signoffstatus${carlos:forHtmlAttribute(docId)}"></span>
                        </div>
                    </div>

                    <div id="duplicateAndSimilarBox">
                        <c:if test="${not empty vm.childReports}">
                            <div class="hrm-child-reports">
                                Child reports:
                                <c:forEach var="child" items="${vm.childReports}">
                                    <a href="${carlos:forHtmlAttribute(ctx)}/hospitalReportManager/Display?id=${carlos:forUriComponent(child.id)}">[${carlos:forHtml(child.id)}]</a>
                                </c:forEach>
                            </div>
                        </c:if>
                    </div>

                    <div id="descriptionBox">
                        <label for="descriptionField_${carlos:forHtmlAttribute(docId)}_hrm">Description:</label>
                        <input type="text"
                               id="descriptionField_${carlos:forHtmlAttribute(docId)}_hrm"
                               size="100"
                               data-max-code-points="${carlos:forHtmlAttribute(vm.descriptionMaxCodePoints)}"
                               data-too-long-message="${carlos:forHtmlAttribute(descriptionTooLongMsg)}"
                               value="${carlos:forHtmlAttribute(vm.description)}"/>
                        <input type="button" value="Set Description"
                               onclick="setDescription('${carlos:forJavaScriptAttribute(docId)}')"/>
                        <span id="descriptionstatus${carlos:forHtmlAttribute(docId)}"></span>
                    </div>

                    <div id="commentBox">
                        <c:set var="commentCount" value="${fn:length(vm.comments)}"/>
                        <h4>Displaying ${carlos:forHtml(commentCount)} <c:choose><c:when test="${commentCount == 1}">comment</c:when><c:otherwise>comments</c:otherwise></c:choose></h4>
                        <div>
                            <textarea id="commentField_${carlos:forHtmlAttribute(docId)}_hrm" rows="3" cols="80"></textarea>
                            <input type="button" value="Add Comment"
                                   onclick="addComment('${carlos:forJavaScriptAttribute(docId)}')"/>
                            <span id="commentstatus${carlos:forHtmlAttribute(docId)}"></span>
                        </div>
                        <c:forEach var="cItem" items="${vm.comments}">
                            <div class="documentComment">
                                <strong>${carlos:forHtml(cItem.providerName)}</strong>
                                <c:if test="${not empty cItem.commentTime}"> (${carlos:forHtml(cItem.commentTime)})</c:if>:
                                <span>${carlos:forHtml(cItem.comment)}</span>
                                <a href="#" onclick="deleteComment('${carlos:forJavaScriptAttribute(cItem.id)}', '${carlos:forJavaScriptAttribute(docId)}'); return false;">(Delete this comment)</a>
                            </div>
                        </c:forEach>
                    </div>

                    <div id="metadataBox">
                        <div><strong>Source Facility:</strong> ${carlos:forHtml(vm.sourceFacility)}</div>
                        <div><strong>Sending Facility ID:</strong> ${carlos:forHtml(vm.sendingFacilityId)}</div>
                        <div><strong>Sending Facility Report No:</strong> ${carlos:forHtml(vm.sendingFacilityReportNo)}</div>
                        <div><strong>Time Received:</strong> ${carlos:forHtml(vm.timeReceived)}</div>
                    </div>

                    <div id="duplicatesMessage">
                        <c:if test="${vm.versionHistory.incomplete}">
                            <div role="alert"><fmt:message key="hrm.version.unavailable"/></div>
                        </c:if>
                        <c:if test="${not empty vm.versionHistory.versions}">
                            <h4><fmt:message key="hrm.version.history"/></h4>
                            <table>
                                <tbody>
                                    <c:forEach var="ver" items="${vm.versionHistory.versions}">
                                        <tr>
                                            <td>
                                                <c:choose>
                                                    <c:when test="${hasLinkedPatient}">
                                                        <a href="${carlos:forHtmlAttribute(ctx)}/hospitalReportManager/Display?id=${carlos:forUriComponent(ver.id)}&amp;demographicNo=${carlos:forUriComponent(vm.linkedDemographicNo)}"
                                                           onclick="window.open(this.href, null); return false;">${carlos:forHtml(ver.label)}</a>
                                                    </c:when>
                                                    <c:otherwise>
                                                        <a href="${carlos:forHtmlAttribute(ctx)}/hospitalReportManager/Display?id=${carlos:forUriComponent(ver.id)}"
                                                           onclick="window.open(this.href, null); return false;">${carlos:forHtml(ver.label)}</a>
                                                    </c:otherwise>
                                                </c:choose>
                                            </td>
                                        </tr>
                                    </c:forEach>
                                </tbody>
                            </table>
                        </c:if>
                    </div>

                    <script type="text/javascript">
                        (function () {
                            var hrmDocId = "${carlos:forJavaScriptBlock(docId)}";
                            if (typeof setupHrmDemoAutoCompletion === "function") {
                                setupHrmDemoAutoCompletion(hrmDocId);
                            }
                            if (typeof initProviderAutocomplete === "function") {
                                initProviderAutocomplete("#autocompleteprov" + hrmDocId + "hrm", contextpath, function (item) {
                                    if (item && item.value) {
                                        var provField = document.getElementById("provfind" + hrmDocId + "hrm");
                                        if (provField) {
                                            provField.value = item.value;
                                        }
                                        addProvToHrm(hrmDocId, item.value);
                                    }
                                });
                            }
                        })();
                    </script>
                </c:otherwise>
            </c:choose>
        </div>

        <c:if test="${not vm.inboxInline}">
            </body>
            </html>
        </c:if>
    </c:otherwise>
</c:choose>
