<%--
    Copyright (c) 2024. Magenta Health. All Rights Reserved.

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

    This software was written for
    Magenta Health
    Toronto, Ontario, Canada

    SPDX-License-Identifier: GPL-3.0-or-later
--%>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fmt" uri="jakarta.tags.fmt" %>
<%@ taglib prefix="fn" uri="jakarta.tags.functions" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:if test="${not empty emailStatusResults}">
<carlos:script src="/js/admin/emailStatusResults.js" defer="defer"/>
</c:if>
<c:forEach items="${ emailStatusResults }" var="emailStatusResult" varStatus="loop">
<!-- Email Card -->
<div class="card email-status-card mt-1">
    <div class="card-body vertical-status-divider vertical-status-divider-${carlos:forHtmlAttribute(fn:toLowerCase(emailStatusResult.status))}" id="cardBody${carlos:forHtmlAttribute(emailStatusResult.logId)}">
        <table class="email-info-table table table-borderless">
            <tr>
                <th>Subject</th>
                <td>${carlos:forHtml(emailStatusResult.subject)}</td>                      
            </tr>
            <tr>
                <th>From</th>
                <td>${carlos:forHtml(emailStatusResult.senderFullName)} &lt;${carlos:forHtml(emailStatusResult.senderEmail)}&gt;</td>
            </tr>
            <tr>
                <th>To</th>
                <td>${carlos:forHtml(emailStatusResult.recipientFullName)} &lt;${carlos:forHtml(emailStatusResult.recipientEmail)}&gt;</td>
            </tr>
            <tr>
                <th>Encryption</th>
                <td>
                <c:choose>
                    <c:when test="${emailStatusResult.isEncrypted}">
                        <i class="fa-solid fa-lock"></i> Encrypted
                    </c:when>
                    <c:otherwise>
                        <i class="fa-solid fa-unlock"></i> Unencrypted
                    </c:otherwise>
                </c:choose>
                </td>
            </tr>
        </table>
        
        <table class="table table-borderless">
            <tr>
                <td class="status-and-date">
                    <div class="status-tag status-tag-${carlos:forHtmlAttribute(fn:toLowerCase(emailStatusResult.status))}" id="emailStatus${carlos:forHtmlAttribute(emailStatusResult.logId)}" 
                        ${ empty emailStatusResult.errorMessage ? '' : "data-bs-toggle='popover'" } data-bs-trigger='hover click' data-bs-content="${carlos:forHtmlAttribute(emailStatusResult.errorMessage)}">
                        <fmt:message key="admin.manageEmails.status.${emailStatusResult.status}"/>
                    </div>
                    <div class="date-time text-muted">
                        ${carlos:forHtml(emailStatusResult.createdDate)} &#x2022; ${carlos:forHtml(emailStatusResult.createdTime)} 
                        <c:if test="${not empty emailStatusResult.providerFullName}">
							by ${carlos:forHtml(emailStatusResult.providerFullName)}
						</c:if>
                    </div>
                </td>
                <td class="action-menu">
                    <c:if test="${emailStatusResult.status eq 'FAILED' or (emailStatusResult.status eq 'UNCONFIRMED' and not emailStatusResult.stillSending)}">
                        <button type="button" class="btn btn-outline-secondary btnResolve" id="btnResolve${carlos:forHtmlAttribute(emailStatusResult.logId)}" data-email-log-id="${carlos:forHtmlAttribute(emailStatusResult.logId)}"><i class="fa-solid fa-circle-check"></i> Resolve</button>
                    </c:if>
                    <c:if test="${not emailStatusResult.stillSending}">
                        <button type="button" class="btn btn-success btnResend" id="btnResend${carlos:forHtmlAttribute(emailStatusResult.logId)}" data-email-log-id="${carlos:forHtmlAttribute(emailStatusResult.logId)}"><i class="fa-solid fa-envelope"></i> Copy and Open as New Email to Patient</button>
                    </c:if>
                    <c:if test="${emailStatusResult.status eq 'UNCONFIRMED'}">
                        <p class="mb-0 text-muted" id="deliveryNote${carlos:forHtmlAttribute(emailStatusResult.logId)}"><fmt:message key="admin.manageEmails.deliveryUnconfirmed"/>
                            <c:if test="${emailStatusResult.stillSending}"><fmt:message key="admin.manageEmails.waitForOutcome"/></c:if></p>
                    </c:if>
                </td>
            </tr>
        </table>
    </div>
</div>
<!-- End Email Card -->
</c:forEach>
