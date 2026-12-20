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
<!DOCTYPE html>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>

<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title>Measurement Mapping Configuration</title>
        <!-- css -->
        <link href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet"> <!-- Bootstrap -->
        <script defer src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/measurementMapPopup.js" integrity="sha384-NpvQRLkHZ1ETg86MiFHPfOTLnY1JGYAFpo+Eph/Slqia0kCD1gRNqBkew/JVBpjE"></script>

    </head>
    <body>
    <form id="measurementMapForm" data-outcome="${carlos:forHtmlAttribute(param.outcome)}"
      method="post" name="LOINC" action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/encounter/oscarMeasurements/NewMeasurementMap"><input
            type="hidden" name="identifier" value="">
        <table style="width:100%">
            <tr class="MainTableTopRow">
                <td class="MainTableTopRow" colspan="9" align="left">
                    <table style="width:100%">
                        <tr>
                            <td><input type="button" class="btn btn-secondary"
                                       value=" <fmt:message key="global.btnClose"/> "
                                       id="closeMapping"></td>
                            <td style="text-align:right"><a
                                    href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a> | <a
                                    href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a></td>
                        </tr>
                    </table>
                </td>
            </tr>
        </table>
        <div class="card card-body bg-body-tertiary">
            <table>
                <tr>
                    <th colspan="2" class="Header">Add New Loinc
                        Code
                    </th>
                </tr>
                <tr>
                    <td>Loinc Code:</td>
                    <td><input type="text"
                               name="loinc_code"></td>
                </tr>
                <tr>
                    <td>Name:</td>
                    <td><input type="text" name="name"></td>
                </tr>
                <tr>
                    <td><input
                            type="submit" class="btn btn-secondary" value=" Add Loinc Code ">
                    </td>
                </tr>
                <tr>
                    <td colspan="2">NOTE: <a
                            href="https://loinc.org" target="RELMA" rel="noopener">It
                        is suggested that you use the RELMA application to help determine
                        correct loinc codes.</a></td>
                </tr>
            </table>
        </div>
    </form>
    </body>
</html>