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
    Search Lab Reports popup form. Submits to /documentManager/InboxManageIndex.
    Model attribute `page` (LabSearchViewModel) is provided by InboxReportController#showSearch.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="oscarMDS.search.title"/></title>
    <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/checkDate.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/mds/search.js" defer="defer"/>
    <style>
        .autocomplete-prov {
            width: 300px;
        }
    </style>
</head>
<body>
<form id="searchFrm" method="POST" action="${pageContext.request.contextPath}/documentManager/InboxManageIndex"
      data-start="mds.search"
      data-on-submit="mds.search.check"
      data-provider-search-url="${pageContext.request.contextPath}/provider/SearchProviderForLab">
    <input type="hidden" name="providerNo" value="${carlos:forHtmlAttribute(page.providerNo)}">
    <table style="width: 100%; height: 100%;" class="MainTable" role="presentation">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRow">
                <table style="width: 100%;" role="presentation">
                    <tr>
                        <td class="MainTableTopRowLeftColumn" style="text-align: left; width: 20%;">
                            <fmt:message key="oscarMDS.search.title"/>
                        </td>
                        <td class="MainTableTopRowRightColumn">
                            <table style="width: 100%;" role="presentation">
                                <tr>
                                    <td style="text-align: left;">&nbsp;</td>
                                    <td style="text-align: center;">&nbsp;</td>
                                    <td style="text-align: right;">&nbsp;</td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td style="text-align: center; vertical-align: top;">
                <table class="MainTable" style="border-collapse: collapse;" role="presentation">
                    <tr>
                        <td class="Cell">
                            <div class="Field2">
                                <label for="lname"><fmt:message key="oscarMDS.search.formPatientLastName"/>:</label>
                            </div>
                        </td>
                        <td class="Cell">
                            <input type="text" id="lname" name="lname" size="40">
                        </td>
                    </tr>
                    <tr>
                        <td class="Cell">
                            <div class="Field2">
                                <label for="fname"><fmt:message key="oscarMDS.search.formPatientFirstName"/>:</label>
                            </div>
                        </td>
                        <td class="Cell">
                            <input type="text" id="fname" name="fname" size="40">
                        </td>
                    </tr>
                    <tr>
                        <td class="Cell">
                            <div class="Field2">
                                <label for="hnum"><fmt:message key="oscarMDS.search.formPatientHealthNumber"/>:</label>
                            </div>
                        </td>
                        <td class="Cell">
                            <input type="text" id="hnum" name="hnum" size="40">
                        </td>
                    </tr>
                    <tr>
                        <td class="Cell">
                            <div class="Field2">
                                <label for="startDate">Start Date:</label>
                            </div>
                        </td>
                        <td class="Cell">
                            <input type="date" name="startDate" id="startDate" size="40">
                        </td>
                    </tr>
                    <tr>
                        <td class="Cell">
                            <div class="Field2">
                                <label for="endDate">End Date:</label>
                            </div>
                        </td>
                        <td class="Cell">
                            <input type="date" name="endDate" id="endDate" size="40">
                        </td>
                    </tr>
                    <tr>
                        <td class="Cell">
                            <div class="Field2">
                                <label for="autocompleteprov"><fmt:message key="oscarMDS.search.formPhysician"/>:</label>
                            </div>
                        </td>
                        <td class="Cell">
                            <input type="radio" name="searchProviderAll" id="searchProviderAll" value="-1" data-on-dblclick="mds.search.clearRadio">
                            <label for="searchProviderAll"><fmt:message key="oscarMDS.search.formPhysicianAll"/></label>
                            <input type="radio" name="searchProviderAll" id="searchProviderUnclaimed" value="0" data-on-dblclick="mds.search.clearRadio">
                            <label for="searchProviderUnclaimed"><fmt:message key="oscarMDS.search.formPhysicianUnclaimed"/></label>
                            <input type="hidden" name="searchProviderNo" id="provfind"/>
                            <input type="text" id="autocompleteprov" class="autocomplete-prov" name="demographicKeyword"/>
                        </td>
                    </tr>
                    <tr>
                        <td class="Cell">
                            <div class="Field2">
                                <fmt:message key="oscarMDS.search.formReportStatus"/>:
                            </div>
                        </td>
                        <td class="Cell">
                            <input type="radio" name="status" id="statusAll" value="">
                            <label for="statusAll"><fmt:message key="oscarMDS.search.formReportStatusAll"/></label>
                            <input type="radio" name="status" id="statusNew" value="N" checked>
                            <label for="statusNew"><fmt:message key="oscarMDS.search.formReportStatusNew"/></label>
                            <input type="radio" name="status" id="statusAck" value="A">
                            <label for="statusAck"><fmt:message key="oscarMDS.search.formReportStatusAcknowledged"/></label>
                            <input type="radio" name="status" id="statusFiled" value="F">Filed
                        </td>
                    </tr>
                    <tr>
                        <td colspan="2" style="text-align: center;">
                            <input type="submit" value="<fmt:message key='oscarMDS.search.btnSearch'/>">
                            <input type="button" value="<fmt:message key='global.btnClose'/>" data-on-click="close-window">
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
    </table>
</form>
</body>
</html>
