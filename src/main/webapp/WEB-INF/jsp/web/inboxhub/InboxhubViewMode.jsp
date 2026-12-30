<!--
Copyright (c) 2023. Magenta Health Inc. All Rights Reserved.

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
Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA
-->

<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>

<% if (Boolean.TRUE.equals(request.getAttribute("inboxDocumentsIncomplete"))) { %>
<div data-inbox-incomplete="true" role="alert" class="alert alert-warning"><%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlContent(
    io.github.carlos_emr.carlos.utility.LocaleUtils.getBundle(request.getLocale()).getString("inbox.documentsIncomplete")) %></div>
<% } %>
<fmt:setBundle basename="oscarResources"/>


<c:if test="${page eq 1}">
<div id="inboxViewItems" class="inbox-view-items pe-1">
</c:if>
    <c:if test="${page ge 1}">
    <c:forEach var="labResult" items="${labDocs}" varStatus="loopStatus">
        <div class="document-card card mb-1 shadow-sm" id="labdoc_${carlos:forHtmlAttribute(labResult.labType)}_${carlos:forHtmlAttribute(labResult.segmentID)}" data-segment-id="${carlos:forHtmlAttribute(labResult.segmentID)}" data-lab-type="${carlos:forHtmlAttribute(labResult.labType)}" style="height: 100%;">
            <div class="card-body">
                <div class="card-title fw-bold">
                    ${carlos:forHtml(labResult.labType)}:
                    <carlos:encode value='${labResult.patientName}' context="html"/>
                </div>
                <iframe
                    src="${carlos:forHtmlAttribute(labLinks[loopStatus.index])}"
                    width="100%"
                    height="100%"
                    style="padding-bottom: 25px;"
                    loading="lazy"
                    title="Lab Result Document">
                    <p><fmt:message key="inboxhub.view.iframeNotSupported"/></p>
                </iframe>
            </div>
        </div>
    </c:forEach>
    </c:if>
<c:if test="${page eq 1}">
</div>
<script>
    jQuery(document).ready(function() {
        // Scroll event handler to fetch more data when reaching the bottom
        jQuery("#inboxViewItems").on('scroll', function() {
            if (jQuery("#inboxViewItems").scrollTop() + jQuery("#inboxViewItems").innerHeight() >= jQuery("#inboxViewItems")[0].scrollHeight - 10) {
                if (!isFetchingData) {
                    fetchInboxhubViewData();
                }
            }
        });
    });
</script>
</c:if>
<c:if test="${!hasMoreData}">
<script>
    hasMoreData = false;
</script>
</c:if>
