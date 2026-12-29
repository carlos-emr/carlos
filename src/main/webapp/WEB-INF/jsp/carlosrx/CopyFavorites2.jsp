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
    Copies selected medication favourites to the signed-in provider. Uses the provider selection,
    submitted favourite ids and the count returned by the copy action.

    @since 2026-12-26
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<%@ page import="java.util.*" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver" %><%@ page import="io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Favorites" %>
<%@ page import="io.github.carlos_emr.carlos.utility.DoseText" %>
<%
    // CopyFavoritesController authorizes the source and prepares this model before rendering.
    ProviderDao providerDao = SpringUtils.getBean(ProviderDao.class);
    String providerNo = (String) request.getAttribute("providerNo");
    boolean share = Boolean.TRUE.equals(request.getAttribute("shareFavorites"));
    List<String> allProviders = (List<String>) request.getAttribute("sharedProviders");
    if (allProviders == null) allProviders = Collections.emptyList();
    String copyProviderNo = (String) request.getAttribute("copyProviderNo");
    if (copyProviderNo == null) copyProviderNo = "";
%>

<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath()%>/js/global.js"></script>
        <title><fmt:message key="SearchDrug.title.CopyFavorites"/></title>
        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">

<%-- Rx state is per patient (#3875): expose this request's bean where the page's EL expects it. --%>
<%-- No bean for the request's patient (none named and none open, a patient whose Rx is not open,
     or a malformed/conflicting demographicNo): redirect and stop here, before any scriptlet below
     dereferences the bean (#3908). --%>
<% { RxSessionBean rxResolvedBean = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "r"); if (rxResolvedBean != null) { pageContext.setAttribute("RxSessionBean", rxResolvedBean); } else { response.sendRedirect("error.html"); return; } } %>
        <c:choose>
            <c:when test="${empty RxSessionBean}">
                <c:redirect url="error.html"/>
            </c:when>
            <c:otherwise>
                <c:set var="bean" value="${RxSessionBean}" scope="page"/>
                <c:if test="${not bean.valid}">
                    <c:redirect url="error.html"/>
                </c:if>
            </c:otherwise>
        </c:choose>

        <c:set var="bean" value="${RxSessionBean}" scope="page"/>
        <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/carlosrx/styles.css">
    <link rel="stylesheet" href="<%= request.getContextPath() %>/carlosrx/forms.css">
</head>

    <script language="javascript">
        function update() {
            document.getElementsByName("dispatch")[0].value = 'update';
        }
        function copy() {
            document.getElementsByName("dispatch")[0].value = 'copy';
        }
    </script>

    <body>
        <form action="<%= request.getContextPath()%>/carlosrx/copyFavorite2" method="post">
        <input type="hidden" name="demographicNo" value="${bean.demographicNo}"/>
            <input type="hidden" name="dispatch" value="refresh"/>
            <input type="hidden" name="countFavorites" value="${fn:length(copyFavorites)}"/>

            <table role="presentation" style="border-collapse: collapse" class="rx-layout">
                <%@ include file="TopLinks.jsp"%>

                <tr>
                    <td style="width: 100%">
                        <table role="presentation" style="height: 100%">
                            <tr>
                                <td>
                                    <div class="DivCCBreadCrumbs">
                                        <a href="<%= request.getContextPath() %>/carlosrx/searchDrug?demographicNo=${bean.demographicNo}">
                                            <fmt:message key="SearchDrug.title"/>
                                        </a> >
                                        <b>
                                            <fmt:message key="SearchDrug.title.CopyFavorites"/>
                                        </b>
                                    </div>
                                </td>
                            </tr>
                            <tr>
                                <td>
                                    <div class="DivContentPadding">
                                        <a class="ControlPushButton" href="${carlos:forHtmlAttribute(ctx)}/carlosrx/searchDrug?demographicNo=${bean.demographicNo}">Back to Search For Drug</a>
                                    </div>
                                </td>
                            </tr>

                            <tr>
                                <td>
                                    <fieldset class="DivContentPadding">
                                        <legend>Share my favorites</legend>
                                        <label><input type="radio" name="rb_share" value="1" <%= share ? "checked" : "" %>/> Allow other providers to copy my favorites</label>
                                        <label><input type="radio" name="rb_share" value="0" <%= !share ? "checked" : "" %>/> Keep my favorites private</label>
                                        <input type="button" value="Save sharing preference" onclick="update();this.form.submit();"/>
                                    </fieldset>
                                    <c:if test="${not empty copiedFavoritesCount}">
                                        <p><output>${carlos:forHtmlContent(copiedFavoritesCount)} favorites copied to your favorites.</output></p>
                                    </c:if>
                                </td>
                            </tr>
                            <tr>
                                <td>
                                    <div class="DivContentPadding">
                                        <div class="DivContentTitle">Choose a provider who shares favorites</div>
                                    </div>
                                </td>
                            </tr>

                            <tr>
                                <td>
                                    <div class="DivContentPadding">
                                        <table role="presentation" class="rx-padded">
                                            <tr>
                                                <td>
                                                    <select name="ddl_provider" aria-label="Provider sharing favorites" onchange="this.form.elements.dispatch.value='refresh';this.form.submit();">
                                                        <option value=""> Select Provider</option>
                                                        <% for (String sharedProviderNo : allProviders) {
                                                            if (sharedProviderNo.equals(providerNo)) continue;
                                                            Provider sharedProvider = providerDao.getProvider(sharedProviderNo);
                                                            if (sharedProvider == null) continue;
                                                        %>
                                                            <option value="<carlos:encode value='<%= sharedProviderNo %>' context="htmlAttribute"/>"
                                                                <%= sharedProviderNo.equals(copyProviderNo) ? "selected" : "" %>>
                                                                <carlos:encode value='<%= sharedProvider.getFormattedName() %>'/>
                                                            </option>
                                                        <% } %>
                                                    </select>
                                                    <input type="button" onclick="copy();this.form.submit();" value="Copy to my Favorites" name="b_copy"/>
                                                </td>
                                            </tr>

                                            <c:forEach var="fav" items="${copyFavorites}" varStatus="status">
                                                <c:set var="i" value="${status.index}" />
                                                <c:set var="isCustom" value="${empty fn:trim(fav.bn) and not empty fn:trim(fav.customName)}" />

                                                <tr class="tblRow" style="background-color:#F5F5F5" name="record${i}Line1">
                                                    <td colspan="2">
                                                        <input type="checkbox" name="selected${i}" id="selected${i}" value="1"/>
                                                        <label for="selected${i}"><b>Copy ${carlos:forHtmlContent(fav.favoriteName)}</b></label>
                                                        <input type="hidden" name="fldFavoriteId${i}" value="${fav.id}"/>
                                                    </td>
                                                </tr>

                                                <tr class="tblRow" style="background-color:#F5F5F5" name="record${i}Line2">
                                                    <td><b>Drug:</b> ${carlos:forHtmlContent(isCustom ? fav.customName : fav.bn)}</td>
                                                    <td colspan="5"><b>Generic Name:</b> ${carlos:forHtmlContent(fav.gn)}</td>
                                                </tr>

                                                <tr class="tblRow" style="background-color:#F5F5F5" name="record${i}Line3">
                                                    <%-- EL prints a floating-point dose of 1 as "1.0": a trailing zero, which is
                                                         read as ten times the dose (#6185). The favorites.takemin and takemax
                                                         columns are single precision, so the entity's double is narrowed before
                                                         it is written; a widened 0.1 would print as 0.10000000149011612. --%>
                                                    <% Favorites copyFavorite = (Favorites) pageContext.getAttribute("fav"); %>
                                                    <td><b>Take:</b> <carlos:encode value='<%= DoseText.of((float) copyFavorite.getTakeMin()) %>'/> to <carlos:encode value='<%= DoseText.of((float) copyFavorite.getTakeMax()) %>'/></td>
                                                    <td><b>Instructions:</b> ${carlos:forHtmlContent(fav.special)}</td>
                                                </tr>
                                            </c:forEach>
                                        </table>
                                    </div>
                                </td>
                            </tr>
                        </table>
                    </td>
                </tr>
            </table>
        </form>
    </body>
</html>
