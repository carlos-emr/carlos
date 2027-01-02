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
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
    <head>
        <meta charset="UTF-8">
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title>CARLOS Jobs</title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
        <carlos:stylesheet href="/share/css/demographicProviderAutocomplete.css" media="all"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
        <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
        <carlos:script src="/js/demographicProviderAutocomplete.js" defer="defer"/>
        <carlos:script src="/js/carlosAutocomplete.js" defer="defer"/>
        <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/encounter/flowsheet/carlosFlowsheetAdd.js" defer="defer"/>
    </head>

    <body data-start="encounter.flowsheetAdd" data-settings="${carlos:forJsonAttribute(page.settings())}">
    <h2>Add New Custom Flowsheet</h2>
    <br/>
    <p id="save-error" role="alert" hidden><fmt:message key="flowsheet.addError"/></p>
    <form id="theForm">
        <table style="width:30%" class="table table-striped table-hover table-sm">

            <tr>
                <td><b>Name:</b></td>
                <td><input type="text" name="name" value=""/></td>
            </tr>

            <tr>
                <td><b>Template:</b></td>
                <td>
                    <select name="template" id="template" data-on-change="encounter.flowsheetAdd.templateChange">
                        <option value="">Select Below</option>
                    </select>
                </td>
            </tr>
            <tr>
                <td><b>Scope:</b></td>
                <td>
                    <select name="scope" id="scope" required data-on-change="encounter.flowsheetAdd.scopeChange">
                        <option value="">Select Below</option>
                        <option value="${carlos:forHtmlAttribute(page.clinicScope())}" ${page.clinicSelected() ? 'selected="selected"' : ''}>
                            Clinic
                        </option>
                        <option value="${carlos:forHtmlAttribute(page.providerScope())}" ${page.providerSelected() ? 'selected="selected"' : ''}>
                            Provider
                        </option>
                        <option value="${carlos:forHtmlAttribute(page.patientScope())}" ${page.patientSelected() ? 'selected="selected"' : ''}>
                            Patient
                        </option>
                    </select>
                </td>
            </tr>
            <tr style="display:none" id="providerTR">
                <td><b>Provider:</b></td>
                <td>
                    <input type="text" name="providerAC" id="providerAC"/>
                    <div id="provider_choices" class="autocomplete"></div>
                </td>
            </tr>
            <tr style="display:none" id="patientTR">
                <td><b>Patient:</b></td>
                <td>
                    <input type="text" name="demographicAC" id="demographicAC"/>
                    <div id="demographic_choices" class="autocomplete"></div>
                </td>
            </tr>
            <tr>
                <td><b>Triggers:</b></td>
                <td><input type="text" name="triggers" id="triggers" value=""/> (codeSystem:code[,codeSystem:code]+)
                </td>
            </tr>
            <tr>
                <td><b>Recommendation Colour:</b></td>
                <td><input type="text" name="recommendationColour" id="recommendationColour" value=""/></td>
            </tr>
            <tr>
                <td><b>Warning Colour:</b></td>
                <td><input type="text" name="warningColour" id="warningColour" value=""/></td>
            </tr>
            <tr>
                <td colspan="2">
                    <input type="button" class="btn btn-primary" value="Save" data-on-click="encounter.flowsheetAdd.save"/>
                </td>
            </tr>
        </table>
        <input type="hidden" name="providerNo" id="providerNo" value=""/>
        <input type="hidden" name="demographicNo" id="demographicNo" value=""/>
    </form>
    </body>
</html>