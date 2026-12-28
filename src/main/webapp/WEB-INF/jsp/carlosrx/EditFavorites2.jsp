<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxDrugData" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxCodesData" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData" %><%--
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
    Edits the prescribing session provider's favorite medication templates.
    The parameter-free GET renders this page. Saving posts favoriteId and the edited
    dose, duration/unit, quantity, repeat and instruction fields to updateFavorite2.
    Duration options retain the saved unit independently from its duration text.
    All free-text medication fields are encoded for their HTML output context.
    Each editable control has a row-specific id and an associated accessible label.

    @since 2026-12-26
--%>
<!DOCTYPE html>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>


<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/carlosrx/js/rx.js"></script>
        <title>Edit Favorites</title>
        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">

<%-- Rx state is per patient (#3875): expose this request's bean where the page's EL expects it. --%>
<%-- No bean for the request's patient (none named and none open, a patient whose Rx is not open,
     or a malformed/conflicting demographicNo): redirect and stop here, before any scriptlet below
     dereferences the bean (#3908). --%>
<% { RxSessionBean rxResolvedBean = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "r"); if (rxResolvedBean != null) { pageContext.setAttribute("RxSessionBean", rxResolvedBean); } else { response.sendRedirect("error.html"); return; } } %>
        <c:if test="${empty RxSessionBean}">
            <c:redirect url="error.html"/>
        </c:if>
        <c:if test="${not empty RxSessionBean}">
            <c:set var="bean" value="${RxSessionBean}" scope="page"/>
            <c:if test="${bean.valid == false}">
                <c:redirect url="error.html"/>
            </c:if>
        </c:if>
        <%
            RxSessionBean bean = (RxSessionBean) pageContext.findAttribute("bean");
        %>
        <script src="${carlos:forHtmlAttribute(ctx)}/carlosrx/js/rx-patient-context.js"
                data-demographic-no="${carlos:forHtmlAttribute(bean.demographicNo)}"
                data-chart-context="<%= SafeEncode.forHtmlAttribute(io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.token(request)) %>"></script>
        <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/carlosrx/styles.css">
        <style>
            .rx-favorite-label-hidden {
                position: absolute;
                width: 1px;
                height: 1px;
                padding: 0;
                margin: -1px;
                overflow: hidden;
                clip: rect(0, 0, 0, 0);
                white-space: nowrap;
                border: 0;
            }
        </style>


        <%
            RxPrescriptionData rxData = new RxPrescriptionData();
            RxDrugData drugData = new RxDrugData();

            RxPrescriptionData.Favorite[] favorites = rxData.getFavorites(bean.getProviderNo());
            RxPrescriptionData.Favorite f;

            RxCodesData.FrequencyCode[] freq = new RxCodesData().getFrequencyCodes();

            int i, j;
        %>


        <script language=javascript>
            function ajaxUpdateRow(rowId) {
                var get = document.forms.DispForm;
                var success = document.getElementById("saveSuccess_" + rowId);
                success.style.display = "none";
                var err = false;
                var favoriteId = eval('get.fldFavoriteId' + rowId).value;
                var favoriteName = eval('get.fldFavoriteName' + rowId).value;
                var customName = eval('get.fldCustomName' + rowId).value;
                var takeMinField = get['fldTakeMin' + rowId];
                var takeMaxField = get['fldTakeMax' + rowId];
                var takeMin = takeMinField.value;
                var takeMax = takeMaxField.value;
                function validDose(field) {
                    const text = field.value.trim();
                    const value = Number(text);
                    return text !== '' && Number.isFinite(value)
                        && (value >= 0 || (value === -1 && Number(field.defaultValue) === -1));
                }
                var frequencyCode = eval('get.fldFrequencyCode' + rowId).value;
                var duration = eval('get.fldDuration' + rowId).value;
                var durationUnit = eval('get.fldDurationUnit' + rowId).value;
                var quantityField = eval('get.fldQuantity' + rowId);
                var quantity = quantityField.value;
                var repeatField = document.getElementById('fldRepeat' + rowId);
                var repeat = repeatField.value;
                var nosubs = eval('get.fldNosubs' + rowId).checked;
                var prn = eval('get.fldPrn' + rowId).checked;
                var customInstr = eval('get.customInstr' + rowId).checked;
                var special = eval('get.fldSpecial' + rowId).value;
                // URLSearchParams handles encoding automatically

                if (favoriteName == null || favoriteName.length < 1) {
                    alert('Please enter a favorite name.');
                    err = true;
                }
                if (!validDose(takeMinField)) {
                    alert('Incorrect entry in field Take Min.');
                    err = true;
                }
                if (!validDose(takeMaxField)) {
                    alert('Incorrect entry in field Take Max.');
                    err = true;
                }
                if (quantity.length < 1) {
                    alert('Incorrect entry in field Quantity.');
                    err = true;
                }
                if (repeat === '' ? repeatField.defaultValue !== '' : !/^\d{1,4}$/.test(repeat)) {
                    alert('Incorrect entry in field Repeat.');
                    err = true;
                }

                if (err == false) {
                    var params = new URLSearchParams();
                    params.append('favoriteId', favoriteId);
                    params.append('favoriteName', favoriteName);
                    params.append('customName', customName);
                    params.append('takeMin', takeMin);
                    params.append('takeMax', takeMax);
                    params.append('frequencyCode', frequencyCode);
                    params.append('duration', duration);
                    params.append('durationUnit', duration.trim() ? durationUnit : '');
                    params.append('quantity', quantity);
                    params.append('quantityIncludesUnit', 'true');
                    params.append('repeat', repeat);
                    params.append('nosubs', nosubs);
                    params.append('prn', prn);
                    params.append('customInstr', customInstr);
                    params.append('special', special);
                    var csrfEl = document.querySelector('input[name="CSRF-TOKEN"]');
                    if (csrfEl) params.append('CSRF-TOKEN', csrfEl.value);
                    var url = "${carlos:forJavaScript(ctx)}" + "/carlosrx/updateFavorite2?method=ajaxEditFavorite";

                    var csrfToken = csrfEl ? csrfEl.value : '';
                    return fetch(url, {
                        method: "post",
                        credentials: 'same-origin',
                        headers: {
                            'Content-Type': 'application/x-www-form-urlencoded',
                            'X-Requested-With': 'XMLHttpRequest',
                            'CSRF-TOKEN': csrfToken
                        },
                        body: params.toString(),
                    })
                        .then(async function (response) {
                            // Fetch resolves at headers. Finish the response before
                            // reporting success or allowing a subsequent navigation.
                            await response.text();
                            if (response.status === 204 && !response.redirected) {
                                takeMinField.defaultValue = takeMin;
                                takeMaxField.defaultValue = takeMax;
                                repeatField.defaultValue = repeat;
                                success.style.display = "block";
                            } else {
                                alert("Server Error " + response.status);
                                success.style.display = "none";
                            }
                        })
                        .catch(function () {
                            success.style.display = "none";
                            console.error('Failed to save favorite.');
                            alert('An error occurred while saving. Please refresh and try again.');
                        });

                }
            }


            function deleteRow(rowId) {
                var fId = eval('document.forms.DispForm.fldFavoriteId' + rowId).value;
                var fName = eval('document.forms.DispForm.fldFavoriteName' + rowId).value;

                if (confirm('Are you sure you want to delete favorite: \n' + fName + '?')) {
                    document.forms.RxDeleteFavoriteForm.favoriteId.value = fId;
                    document.forms.RxDeleteFavoriteForm.submit();
                }
            }

        </script>


    <link rel="stylesheet" href="<%= request.getContextPath() %>/carlosrx/forms.css">
</head>
    <body>
<p><a href="<%= request.getContextPath() %>/carlosrx/favoriteGroups?demographicNo=<%= bean.getDemographicNo() %>"><fmt:message key="oscarRx.groups.title"/></a></p>
    <form action="${pageContext.request.contextPath}/carlosrx/updateFavorite2" method="post">
        <input type="hidden" name="demographicNo" value="${bean.demographicNo}"/>
        <input type="hidden" name="favoriteId"/>
        <input type="hidden" name="favoriteName" id="favoriteName"/>
        <input type="hidden" name="customName" id="customName"/>
        <input type="hidden" name="takeMin" id="takeMin"/>
        <input type="hidden" name="takeMax" id="takeMax"/>
        <input type="hidden" name="frequencyCode" id="frequencyCode"/>
        <input type="hidden" name="duration" id="duration"/>
        <input type="hidden" name="durationUnit" id="durationUnit"/>
        <input type="hidden" name="quantity" id="quantity"/>
        <input type="hidden" name="repeat" id="repeat"/>
        <input type="hidden" name="nosubs" id="nosubs"/>
        <input type="hidden" name="prn" id="prn"/>
        <input type="hidden" name="special" id="special"/>
        <input type="hidden" name="customInstr" id="customInstr"/>
    </form>

    <form name="RxDeleteFavoriteForm" action="${pageContext.request.contextPath}/carlosrx/deleteFavorite2" method="post">
        <input type="hidden" name="demographicNo" value="${bean.demographicNo}"/>
        <input type="hidden" name="favoriteId"/>
    </form>

    <table role="presentation" style="width:100%;"
           id="AutoNumber1">
        <tr>
            <td>
                <h1><fmt:message key="StaticScript.title.EditFavorites"/></h1>
            </td>
        </tr>
        <tr>

            <td style="width:100%; height:100%; vertical-align:top">
                <table role="presentation" style="width:100%; height:100%">
                    <tr>
                        <td style="width:10%; vertical-align:top">
                            <div class="DivCCBreadCrumbs"><a href="<%= request.getContextPath() %>/carlosrx/searchDrug?demographicNo=${bean.demographicNo}"> <fmt:message key="SearchDrug.title"/></a> > <b><fmt:message key="StaticScript.title.EditFavorites"/></b></div>
                        </td>
                    </tr>


                    <!----Start new rows here-->

                    <tr>
                        <td>
                            <div class=DivContentPadding>
                                <a class="ControlPushButton" href="${carlos:forHtmlAttribute(ctx)}/carlosrx/searchDrug?demographicNo=${bean.demographicNo}">Back to Search For Drug</a>
                            </div>
                        </td>
                    </tr>

                    <tr>
                        <td>
                            <div class="DivContentPadding">
                                <form name="DispForm">
                                    <table role="presentation" class="rx-padded">
                                        <%
                                            for (i = 0; i < favorites.length; i++) {
                                                f = favorites[i];
                                                boolean isCustom = f.usesCustomNameEditor();

                                                pageContext.setAttribute("favoriteRow", i);
                                        %>
                                        <tr class=tblRow style="background-color:#F5F5F5" name="record${favoriteRow}Line1">
                                            <td colspan=2><label for="fldFavoriteName${favoriteRow}"><b>Favorite Name:</b></label><input type=hidden
                                                                                      name="fldFavoriteId${favoriteRow}"
                                                                                      value="<%= f.getFavoriteId() %>"/>
                                                <input type=text size="50" name="fldFavoriteName${favoriteRow}" id="fldFavoriteName${favoriteRow}"
                                                       class=tblRow size=80 value="<%= SafeEncode.forHtmlAttribute(f.getFavoriteName()) %>"/>&nbsp;&nbsp;&nbsp;
                                            </td>
                                            <td>
                                                <span id="saveSuccess_${favoriteRow}" style="display:none;color:red">Changes
                                                    saved!</span>
                                            </td>
                                            <td colspan=5><button type="button" class="rx-link"
                                                             onclick="javascript:ajaxUpdateRow(${favoriteRow});">Save
                                                Changes</button>&nbsp;&nbsp;&nbsp; <button type="button" class="rx-link" onclick="deleteRow(${favoriteRow});">Delete
                                                Favorite</button></td>
                                        </tr>
                                        <% if (!isCustom) { %>
                                        <tr class=tblRow style="background-color:#F5F5F5" name="record${favoriteRow}Line2">
                                            <td><b>Brand Name:</b><%= SafeEncode.forHtmlContent(f.getBN()) %>
                                            </td>
                                            <td colspan=5><b>Generic Name:</b><%= SafeEncode.forHtmlContent(f.getGN()) %>
                                            </td>
                                            <td colspan=1>&nbsp; <input type="hidden"
                                                                        name="fldCustomName${favoriteRow}" value="<%= SafeEncode.forHtmlAttribute(f.getCustomName()) %>"/></td>
                                        </tr>
                                        <% } else { %>
                                        <tr class=tblRow style="background-color:#F5F5F5" name="record${favoriteRow}Line2">
                                            <td colspan=7><label for="fldCustomName${favoriteRow}"><b>Custom Drug Name:</b></label> <input type=text
                                                                                          size="50"
                                                                                          id="fldCustomName${favoriteRow}" name="fldCustomName${favoriteRow}"
                                                                                          class=tblRow size=80
                                                                                          value="<%= SafeEncode.forHtmlAttribute(f.getCustomName()) %>"/>
                                            </td>
                                        </tr>
                                        <% } %>
                                        <tr class=tblRow style="background-color:#F5F5F5" name="record${favoriteRow}Line3">
                                            <td style="white-space: nowrap"><label for="fldTakeMin${favoriteRow}"><b>Take:</b></label> <input type=text
                                                                           id="fldTakeMin${favoriteRow}" name="fldTakeMin${favoriteRow}" class=tblRow size=3
                                                                           value="<%= SafeEncode.forHtmlAttribute(f.getTakeMinString()) %>"/>
                                                <span>to</span> <label class="rx-favorite-label-hidden" for="fldTakeMax${favoriteRow}">Maximum dose</label><input
                                                        type=text id="fldTakeMax${favoriteRow}" name="fldTakeMax${favoriteRow}" class=tblRow size=3
                                                        value="<%= SafeEncode.forHtmlAttribute(f.getTakeMaxString()) %>"/>
                                                <label class="rx-favorite-label-hidden" for="fldFrequencyCode${favoriteRow}">Frequency</label><select
                                                        id="fldFrequencyCode${favoriteRow}" name="fldFrequencyCode${favoriteRow}" class=tblRow>
                                                    <%
                                                        String savedFrequency = f.getFrequencyCode();
                                                        boolean catalogued = java.util.Arrays.stream(freq)
                                                                .anyMatch(code -> code.getFreqCode().equals(savedFrequency));
                                                        if (savedFrequency == null || savedFrequency.isBlank()) {
                                                    %>
                                                    <option value="" selected="selected"></option>
                                                    <%
                                                        } else if (!catalogued) {
                                                    %>
                                                    <option value="<%= SafeEncode.forHtmlAttribute(savedFrequency) %>" selected="selected"><%= SafeEncode.forHtmlContent(savedFrequency) %></option>
                                                    <%
                                                        }
                                                        for (j = 0; j < freq.length; j++) {
                                                    %>
                                                    <option
                                                            value="<%= SafeEncode.forHtmlAttribute(freq[j].getFreqCode()) %>"
                                                            <%
                                                                if (!freq[j].getFreqCode().isBlank() && freq[j].getFreqCode().equals(savedFrequency)) {
                                                            %>
                                                            selected="selected"
                                                            <%
                                                                }
                                                            %>><%= SafeEncode.forHtmlContent(freq[j].getFreqCode()) %>
                                                    </option>
                                                    <%
                                                        }

                                                        String duration = f.getDuration() == null ? "" : f.getDuration();

                                                    %>
                                                </select> <label for="fldDuration${favoriteRow}"><b>Duration:</b></label> <input type=text id="fldDuration${favoriteRow}" name="fldDuration${favoriteRow}"
                                                                             class=tblRow size=3
                                                                             value="<%= SafeEncode.forHtmlAttribute(duration) %>"/>
                                                <label class="rx-favorite-label-hidden" for="fldDurationUnit${favoriteRow}">Duration unit</label><select
                                                        id="fldDurationUnit${favoriteRow}" name="fldDurationUnit${favoriteRow}" class=tblRow>
                                                    <% if (!"D".equals(f.getDurationUnit()) && !"W".equals(f.getDurationUnit())
                                                            && !"M".equals(f.getDurationUnit())) { %>
                                                    <option selected value="<carlos:encode value='<%= f.getDurationUnit() %>' context="htmlAttribute"/>"><carlos:encode value='<%= f.getDurationUnit() %>' context="html"/></option>
                                                    <% } %>
                                                    <option
                                                            <%
                                                                if ("D".equals(f.getDurationUnit())) { %>
                                                            selected="selected"
                                                            <% }
                                                            %>
                                                            value="D">Day(s)
                                                    </option>
                                                    <option
                                                            <%
                                                                if ("W".equals(f.getDurationUnit())) { %>
                                                            selected="selected"
                                                            <% }
                                                            %>
                                                            value="W">Week(s)
                                                    </option>
                                                    <option
                                                            <%
                                                                if ("M".equals(f.getDurationUnit())) { %>
                                                            selected="selected"
                                                            <% }
                                                            %>
                                                            value="M">Month(s)
                                                    </option>
                                                </select></td>
                                            <td></td>

                                            <td style="white-space: nowrap"><label for="fldQuantity${favoriteRow}"><b>Quantity:</b></label> <input type=text
                                                                               id="fldQuantity${favoriteRow}" name="fldQuantity${favoriteRow}" class=tblRow
                                                                               data-has-dispense-unit="<%= io.github.carlos_emr.carlos.prescript.util.RxUtil.recordedDispenseUnit(f.getUnitName()) != null %>"
                                                                               size=5
                                                                               value="<%= SafeEncode.forHtmlAttribute(f.getQuantityWithUnit()) %>"/></td>
                                            <td></td>
                                            <td><label for="fldRepeat${favoriteRow}"><b>Repeats:</b></label><input type=text id="fldRepeat${favoriteRow}" name="fldRepeat${favoriteRow}"
                                                                      class=tblRow size=3 value="<%= java.util.Objects.toString(f.getRecordedRepeat(), "") %>"/>
                                            </td>

                                            <td><label for="fldNosubs${favoriteRow}"><b>No Subs:</b></label><input type=checkbox
                                                                      id="fldNosubs${favoriteRow}" name="fldNosubs${favoriteRow}" <% if (f.getNosubs() == true) { %>
                                                                      checked
                                                    <%} %> class=tblRow size=1 value="on"/></td>
                                            <td><label for="fldPrn${favoriteRow}"><b>PRN:</b></label><input type=checkbox id="fldPrn${favoriteRow}" name="fldPrn${favoriteRow}"
                                                    <% if (f.getPrn() == true) { %> checked <%} %> class=tblRow size=1
                                                                  value="on"/></td>
                                        </tr>
                                        <tr style="background-color:#F5F5F5">
                                            <td colspan=7>
                                                <table role="presentation">
                                                    <tr>
                                                        <td><label for="fldSpecial${favoriteRow}"><b>Special Instructions:</b></label><br/>
                                                            <label for="customInstr${favoriteRow}">Custom Instructions:</label>&nbsp;<input type="checkbox"
                                                                                             id="customInstr${favoriteRow}" name="customInstr${favoriteRow}" <% if(f.getCustomInstr()) { %>
                                                                                             checked
                                                                    <%}%>></td>
                                                        <td style="width: 100%">
                                                            <%
                                                                String s = f.getSpecial();
                                                                if (s == null || s.equals("null"))
                                                                    s = "";
                                                            %>
                                                            <textarea id="fldSpecial${favoriteRow}" name="fldSpecial${favoriteRow}" style="width: 100%"
                                                                      rows=5><%=SafeEncode.forHtmlContent(s.trim())%></textarea></td>
                                                    </tr>
                                                </table>
                                            </td>
                                        </tr>

                                        <tr>
                                            <td colspan=7>
                                                <hr>
                                            </td>
                                        </tr>
                                        <tr>
                                            <td colspan="7"></td>
                                        </tr>
                                        <tr>
                                            <td colspan="7"></td>
                                        </tr>

                                        <% } //for i %>

                                    </table>
                                </form>
                        </td>
                        </div>
                    </tr>

                    <tr>
                        <td>
                            <div class=DivContentPadding>
                                <a class="ControlPushButton" href="${carlos:forHtmlAttribute(ctx)}/carlosrx/searchDrug?demographicNo=${bean.demographicNo}">Back to Search For Drug</a>
                            </div>
                        </td>
                    </tr>

                    <!----End new rows here-->

                    <tr style="height: 100%">
                        <td></td>
                    </tr>
                </table>
            </td>
        </tr>
    </table>
    </body>
</html>
