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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="demographic.zdemographicfulltitlesearch.msgDobFormat" var="dobFormatMessage"/>
<fmt:message key="admin.demographicmergerecord.confirmMerge" var="confirmMergeMessage"/>
<c:choose>
    <c:when test="${param.outcome eq 'success'}"><fmt:message key="admin.demographicmergerecord.msgMergeSuccess" var="outcomeMessage"/></c:when>
    <c:when test="${param.outcome eq 'failure'}"><fmt:message key="admin.demographicmergerecord.msgMergeFailed" var="outcomeMessage"/></c:when>
    <c:when test="${param.outcome eq 'successUnMerge'}"><fmt:message key="admin.demographicmergerecord.msgUnmergeSuccess" var="outcomeMessage"/></c:when>
    <c:when test="${param.outcome eq 'failureUnMerge'}"><fmt:message key="admin.demographicmergerecord.msgUnmergeFailed" var="outcomeMessage"/></c:when>
</c:choose>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.admin.mergeRec"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:script src="/share/javascript/dobSearchKeyword.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/admin/demographicmergerecord.js" defer="defer"/>
    <style>
        input[type="radio"] {
            margin-left: 8px;
        }
    </style>
</head>
<body>
<div class="container-fluid card card-body bg-body-tertiary"
     data-start="admin.demographicmergerecord"
     data-outcome-message="${carlos:forHtmlAttribute(outcomeMessage)}"
     data-dob-format-message="${carlos:forHtmlAttribute(dobFormatMessage)}"
     data-confirm-merge-message="${carlos:forHtmlAttribute(confirmMergeMessage)}">
    <h3><fmt:message key="admin.admin.mergeRec"/></h3>

    <form method="post" name="titlesearch" action="${pageContext.request.contextPath}/admin/DemographicMergeRecord"
          class="d-flex flex-wrap align-items-center gap-2" data-on-submit="admin.demographicmergerecord.search">
        <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>

        <label for="merge-keyword"><fmt:message key="admin.demographicmergerecord.searchPrompt"/></label>

        <input type="radio" id="merge-mode-name" name="search_mode" value="search_name" ${mergeSearch.mode() eq 'search_name' ? 'checked' : ''}>
        <label for="merge-mode-name"><fmt:message key="admin.demographicmergerecord.name"/></label>
        <input type="radio" id="merge-mode-phone" name="search_mode" value="search_phone" ${mergeSearch.mode() eq 'search_phone' ? 'checked' : ''}>
        <label for="merge-mode-phone"><fmt:message key="admin.demographicmergerecord.phone"/></label>
        <input type="radio" id="merge-mode-dob" name="search_mode" value="search_dob" ${mergeSearch.mode() eq 'search_dob' ? 'checked' : ''}>
        <label for="merge-mode-dob"><fmt:message key="admin.demographicmergerecord.dob"/></label>
        <input type="radio" id="merge-mode-address" name="search_mode" value="search_address" ${mergeSearch.mode() eq 'search_address' ? 'checked' : ''}>
        <label for="merge-mode-address"><fmt:message key="admin.demographicmergerecord.address"/></label>
        <input type="radio" id="merge-mode-hin" name="search_mode" value="search_hin" ${mergeSearch.mode() eq 'search_hin' ? 'checked' : ''}>
        <label for="merge-mode-hin"><fmt:message key="admin.demographicmergerecord.hin"/></label>

        <input type="text" id="merge-keyword" name="keyword" class="form-control"
               data-start="focus-and-select" data-on-input="admin.demographicmergerecord.formatDob"
               maxlength="100" value="${carlos:forHtmlAttribute(mergeSearch.keyword())}">
        <input type="hidden" name="orderby" value="last_name">
        <input type="hidden" name="limit1" value="0">
        <input type="hidden" name="limit2" value="10">

        <input class="btn btn-secondary" type="submit" name="button" value="<fmt:message key='Search'/>">
        <button class="btn btn-secondary" type="submit" name="mergedOnly" value="true"><fmt:message key="admin.demographicmergerecord.searchMergedRecords"/></button>
    </form>
</div>

<c:choose>
    <c:when test="${mergeSearch.keyword() ne null}">
        <i><fmt:message key="admin.demographicmergerecord.resultsBasedOnKeywords"/></i> : <carlos:encode value="${mergeSearch.keyword()}"/>

        <form id="search-sort" method="post" action="${pageContext.request.contextPath}/admin/DemographicMergeRecord">
            <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
            <input type="hidden" name="keyword" value="${carlos:forHtmlAttribute(mergeSearch.keyword())}"/>
            <input type="hidden" name="mergedOnly" value="${carlos:forHtmlAttribute(mergeSearch.merged())}"/>
            <input type="hidden" name="search_mode" value="${carlos:forHtmlAttribute(mergeSearch.mode())}"/>
            <input type="hidden" name="limit2" value="${carlos:forHtmlAttribute(mergeSearch.limit())}"/>
            <input type="hidden" name="limit1" value="0"/>
        </form>
        <form id="search-page" method="post" action="${pageContext.request.contextPath}/admin/DemographicMergeRecord">
            <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
            <input type="hidden" name="keyword" value="${carlos:forHtmlAttribute(mergeSearch.keyword())}"/>
            <input type="hidden" name="mergedOnly" value="${carlos:forHtmlAttribute(mergeSearch.merged())}"/>
            <input type="hidden" name="search_mode" value="${carlos:forHtmlAttribute(mergeSearch.mode())}"/>
            <input type="hidden" name="limit2" value="${carlos:forHtmlAttribute(mergeSearch.limit())}"/>
            <input type="hidden" name="orderby" value="${carlos:forHtmlAttribute(mergeSearch.orderBy())}"/>
        </form>
        <div class="text-center">
            <form method="post" name="mergeform" action="${pageContext.request.contextPath}/admin/MergePatientRecords"
                  data-on-submit="admin.demographicmergerecord.confirmMerge">
                <input type="hidden" name="provider_no" value="${carlos:forHtmlAttribute(providerNo)}"/>

                <table class="table table-striped table-sm">
                    <tr>
                        <th style="text-align:center; width:5%"></th>
                        <c:if test="${not mergeSearch.merged()}">
                            <th style="text-align:center; width:5%"><fmt:message key="admin.demographicmergerecord.mainRecord"/></th>
                        </c:if>
                        <th style="text-align:center; width:10%"><b><button type="submit" class="btn btn-link p-0" form="search-sort" name="orderby" value="demographic_no"><fmt:message key="admin.demographicmergerecord.demographic"/></button></b></th>
                        <th style="text-align:center; width:20%"><b><button type="submit" class="btn btn-link p-0" form="search-sort" name="orderby" value="last_name"><fmt:message key="admin.demographicmergerecord.lastName"/></button></b></th>
                        <th style="text-align:center; width:20%"><b><button type="submit" class="btn btn-link p-0" form="search-sort" name="orderby" value="first_name"><fmt:message key="admin.demographicmergerecord.firstName"/></button></b></th>
                        <th style="text-align:center; width:10%"><b><button type="submit" class="btn btn-link p-0" form="search-sort" name="orderby" value="age"><fmt:message key="admin.demographicmergerecord.age"/></button></b></th>
                        <th style="text-align:center; width:10%"><b><button type="submit" class="btn btn-link p-0" form="search-sort" name="orderby" value="roster_status"><fmt:message key="admin.demographicmergerecord.rosterStatus"/></button></b></th>
                        <th style="text-align:center; width:10%"><b><button type="submit" class="btn btn-link p-0" form="search-sort" name="orderby" value="sex"><fmt:message key="admin.demographicmergerecord.sex"/></button></b></th>
                        <th style="text-align:center; width:10%"><b><button type="submit" class="btn btn-link p-0" form="search-sort" name="orderby" value="date_of_birth"><fmt:message key="admin.demographicmergerecord.dobFormat"/></button></b></th>
                    </tr>
                    <c:forEach var="row" items="${mergeRows}">
                        <tr>
                            <c:choose>
                                <c:when test="${mergeSearch.merged() or row.headRecord()}">
                                    <td style="text-align:center; width:5%; height:25px"><input type="checkbox" name="records" value="${carlos:forHtmlAttribute(row.demographicNo())}"></td>
                                </c:when>
                                <c:otherwise>
                                    <td style="text-align:center; width:5%; height:25px">&nbsp;</td>
                                </c:otherwise>
                            </c:choose>
                            <c:if test="${not mergeSearch.merged()}">
                                <c:choose>
                                    <c:when test="${row.headRecord()}">
                                        <td style="text-align:center; width:5%; height:25px"><input type="radio" name="head" value="${carlos:forHtmlAttribute(row.demographicNo())}"></td>
                                    </c:when>
                                    <c:otherwise>
                                        <td style="text-align:center; width:5%; height:25px">&nbsp;</td>
                                    </c:otherwise>
                                </c:choose>
                            </c:if>
                            <td style="text-align:center; width:15%; height:25px">
                                <a href="${pageContext.request.contextPath}/demographic/DemographicEdit?demographic_no=${carlos:forUriComponent(row.head())}"
                                   data-on-click="open-window" data-window="labreport" data-window-size="960x660"><carlos:encode value="${row.demographicNo()}"/></a>
                            </td>
                            <td style="text-align:center; width:20%; height:25px"><carlos:encode value="${row.lastName()}"/></td>
                            <td style="text-align:center; width:20%; height:25px"><carlos:encode value="${row.firstName()}"/></td>
                            <td style="text-align:center; width:10%; height:25px"><carlos:encode value="${row.age()}"/></td>
                            <td style="text-align:center; width:10%; height:25px"><carlos:encode value="${row.rosterStatus()}"/></td>
                            <td style="text-align:center; width:10%; height:25px"><carlos:encode value="${row.sex()}"/></td>
                            <td style="text-align:center; width:10%; height:25px"><carlos:encode value="${row.formattedDob()}"/></td>
                        </tr>
                    </c:forEach>
                </table>

                <br>
                <c:choose>
                    <c:when test="${mergeSearch.merged()}">
                        <input type="submit" class="btn btn-warning btn-lg"
                               value="<fmt:message key='admin.demographicmergerecord.btnUnmergeSelected'/>"
                               formaction="${pageContext.request.contextPath}/admin/UnmergePatientRecords"/>
                    </c:when>
                    <c:otherwise>
                        <input type="submit" class="btn btn-primary btn-lg"
                               value="<fmt:message key='admin.demographicmergerecord.btnMergeSelected'/>"/>
                    </c:otherwise>
                </c:choose>
                <br/>
            </form>
            <c:if test="${mergeSearch.offset() - mergeSearch.limit() >= 0}">
                <button type="submit" class="btn btn-link p-0" form="search-page" name="limit1"
                        value="${carlos:forHtmlAttribute(mergeSearch.offset() - mergeSearch.limit())}"><fmt:message key="admin.demographicmergerecord.lastPage"/></button> |
            </c:if>
            <c:if test="${fn:length(mergeRows) == mergeSearch.limit()}">
                <button type="submit" class="btn btn-link p-0" form="search-page" name="limit1"
                        value="${carlos:forHtmlAttribute(mergeSearch.offset() + mergeSearch.limit())}"><fmt:message key="admin.demographicmergerecord.nextPage"/></button>
            </c:if>
        </div>
    </c:when>
    <c:otherwise>
        <h3 style="text-align:center"><fmt:message key="admin.demographicmergerecord.pleaseSearch"/></h3>
    </c:otherwise>
</c:choose>
</body>
</html>
