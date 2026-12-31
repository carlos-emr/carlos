<%--

    Copyright (c) 2014-2015. KAI Innovations Inc. All Rights Reserved.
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
    KAI Innovations Inc.
    KAIInnovations.com
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="http://www.oscar-emr.com/tags/integration" prefix="i" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<jsp:include page="/WEB-INF/jsp/mcedt/messages.jsp"/>
<form action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/mcedt/sentList" method="post"
      onsubmit="ShowSpin(true);">
    <label class="inline" for="serviceId">Billing Number:</label>
    <select id="serviceId" name="serviceId">
        <c:forEach var="id" items="${serviceIds}">
            <option value="${carlos:forHtmlAttribute(id)}" ${id eq sentPage.filter.serviceId ? 'selected' : ''}>
                ${carlos:forHtml(id)}
            </option>
        </c:forEach>
    </select>

    <label class="inline" for="resourceType">Resource Type:</label>
    <select id="resourceType" name="resourceType" class="form-select w-auto d-inline-block">
        <option value=""> - All - </option>
        <c:forEach var="type" items="${mcedtTypeList.data}">
            <option value="${carlos:forHtmlAttribute(type.resourceType)}"
                ${type.resourceType eq sentPage.filter.resourceType ? 'selected' : ''}>
                ${carlos:forHtml(type.resourceType)} -
                ${carlos:forHtml(type.access)} -
                ${carlos:forHtml(type.descriptionEn)}
            </option>
        </c:forEach>
    </select>

    <label class="inline" for="status">Status:</label>
    <select id="status" name="status">
        <option value=""> - All - </option>
        <c:forEach var="status" items="${resourceStatusValues}">
            <option value="${status}" ${status eq sentPage.filter.status ? 'selected' : ''}>${status}</option>
        </c:forEach>
    </select>

    <label class="inline" for="pageNo">Page #:</label>
    <select id="pageNo" name="pageNo">
        <c:forEach var="number" begin="1" end="${sentPage.pages}">
            <option value="${number}" ${number eq sentPage.filter.pageNo ? 'selected' : ''}>${number}</option>
        </c:forEach>
    </select>
    <button type="submit" class="noBorder blackBox flatLink font12 small">Load Page</button>
</form>
<%-- The forms of the files below: the billing number is that of the list, whatever is picked above in the meantime. --%>
<form action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/mcedt/sentDelete" method="post"
      id="formDelete" onsubmit="ShowSpin(true);">
    <input type="hidden" name="serviceId" value="${carlos:forHtmlAttribute(sentPage.filter.serviceId)}"/>
    <input type="hidden" name="resourceType" value="${carlos:forHtmlAttribute(sentPage.filter.resourceType)}"/>
    <input type="hidden" name="status" value="${carlos:forHtmlAttribute(sentPage.filter.status)}"/>
    <input type="hidden" name="pageNo" value="${carlos:forHtmlAttribute(sentPage.filter.pageNo)}"/>
</form>
<form action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/mcedt/reSubmit" method="post"
      id="formSubmit" onsubmit="ShowSpin(true);">
    <input type="hidden" name="serviceId" value="${carlos:forHtmlAttribute(sentPage.filter.serviceId)}"/>
    <input type="hidden" name="resourceType" value="${carlos:forHtmlAttribute(sentPage.filter.resourceType)}"/>
    <input type="hidden" name="status" value="${carlos:forHtmlAttribute(sentPage.filter.status)}"/>
    <input type="hidden" name="pageNo" value="${carlos:forHtmlAttribute(sentPage.filter.pageNo)}"/>
</form>
<form action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/mcedt/resourceInfo" method="get"
      id="formInfo" onsubmit="ShowSpin(true);">
    <input type="hidden" name="serviceId" value="${carlos:forHtmlAttribute(sentPage.filter.serviceId)}"/>
</form>
* You may select a maximum of 5 files at a time to delete from MC-EDT
<br/>** Only files with upload status can be deleted or submitted from/to MC-EDT.
<c:choose>
    <c:when test="${not empty sentPage.files}">
        <%-- Enter on a box would press Delete Selected. The boxes are not inside their form, so the table listens. --%>
        <table class="table scrollable whiteBox" width="100%" border="0" cellspacing="0" cellpadding="5"
               style="margin:5px 0 15px;"
               onkeydown="if (event.key === 'Enter' && event.target.tagName === 'INPUT' && !['submit', 'button', 'image', 'reset', 'file'].includes(event.target.type)) event.preventDefault();">
            <thead>
            <tr class="greenBox">
                <th>Select</th>
                <th>ID</th>
                <th>Date</th>
                <th>Type</th>
                <th>File Name</th>
                <th>Status</th>
                <th>Re Submit</th>
                <th>File Info</th>
            </tr>
            </thead>
            <tbody>
            <c:forEach var="file" items="${sentPage.files}" varStatus="row">
                <tr bgcolor="${row.index % 2 == 0 ? '#FFF' : '#EEE'}">
                    <td>
                        <c:if test="${file.status eq 'UPLOADED'}">
                            <fmt:message key="mcedt.mailbox.selectFile" var="selectFile"><fmt:param value="${file.name}"/></fmt:message>
                            <input type="checkbox" form="formDelete" name="resourceId"
                                   aria-label="${carlos:forHtmlAttribute(selectFile)}"
                                   value="${carlos:forHtmlAttribute(file.id)}"/>
                        </c:if>
                    </td>
                    <td>${carlos:forHtml(file.id)}</td>
                    <td><fmt:formatDate value="${file.created}" pattern="MM/dd/yyyy hh:mm"/></td>
                    <td>${carlos:forHtml(file.type)}</td>
                    <td>${carlos:forHtml(file.name)}</td>
                    <td>${carlos:forHtml(file.status)}</td>
                    <td>
                        <c:if test="${file.status eq 'UPLOADED'}">
                            <button type="submit" form="formSubmit" name="resourceId"
                                    value="${carlos:forHtmlAttribute(file.id)}"
                                    class="noBorder blackBox flatLink font12 small">Submit
                            </button>
                        </c:if>
                    </td>
                    <td>
                        <button type="submit" form="formInfo" name="resourceId"
                                value="${carlos:forHtmlAttribute(file.id)}"
                                class="noBorder blackBox flatLink font12 small">Display Info
                        </button>
                    </td>
                </tr>
            </c:forEach>
            </tbody>
        </table>
    </c:when>
    <c:otherwise>
        <h3>No documents found.</h3>
    </c:otherwise>
</c:choose>
<button type="button" id="unselect" class="noBorder blackBox flatLink font12 rightMargin5 needsFile" disabled>
    Un-Select All
</button>
<button type="submit" form="formDelete" class="noBorder blackBox flatLink font12 needsFile" disabled
        onclick="return confirm('Please confirm that you would like to delete the selected files');">
    Delete Selected
</button>

<c:if test="${not empty detail.data}">
    <style type="text/css">
        .web_dialog_overlay {
            position: fixed;
            top: 0;
            right: 0;
            bottom: 0;
            left: 0;
            background: #000000;
            opacity: .15;
            z-index: 101;
        }

        .web_dialog {
            position: fixed;
            width: 380px;
            height: 280px;
            top: 50%;
            left: 50%;
            margin-left: -190px;
            margin-top: -100px;
            background-color: #ffffff;
            border: 1px solid #191919;
            padding: 20px;
            z-index: 102;
        }

        .web_dialog_title {
            background-color: #6EC864;
            padding: 5px;
            color: #fff;
        }
    </style>
    <script type="text/javascript">
        function closeInfo() {
            $('#overlay, #dialog').hide();
            return false;
        }
    </script>
    <div id="overlay" class="web_dialog_overlay"></div>
    <div id="dialog" class="web_dialog">
        <table style="width: 100%; border: 0px;" cellpadding="5" cellspacing="0">
            <c:forEach var="file" items="${detail.data}">
                <tr>
                    <td class="web_dialog_title">File Info</td>
                    <td class="web_dialog_title" style="text-align: right;">
                        <a href="#" style="color: #fff;" onclick="return closeInfo();">X</a>
                    </td>
                </tr>
                <tr>
                    <td>ID</td>
                    <td>${carlos:forHtml(file.resourceID)}</td>
                </tr>
                <tr>
                    <td>Created</td>
                    <td><fmt:formatDate value="${i:toDate(file.createTimestamp)}"/></td>
                </tr>
                <tr>
                    <td>Description</td>
                    <td>${carlos:forHtml(file.description)}</td>
                </tr>
                <tr>
                    <td>Resource type</td>
                    <td>${carlos:forHtml(file.resourceType)}</td>
                </tr>
                <tr>
                    <td>Modified</td>
                    <td><fmt:formatDate value="${i:toDate(file.modifyTimestamp)}"/></td>
                </tr>
                <tr>
                    <td>Result</td>
                    <td>${carlos:forHtml(file.result.code)} - ${carlos:forHtml(file.result.msg)}</td>
                </tr>
                <tr>
                    <td>Status</td>
                    <td>${carlos:forHtml(file.status)}</td>
                </tr>
                <tr>
                    <td colspan="2" style="text-align: center;">
                        <button type="button" class="noBorder blackBox flatLink" onclick="closeInfo();">Close</button>
                    </td>
                </tr>
            </c:forEach>
        </table>
    </div>
</c:if>
