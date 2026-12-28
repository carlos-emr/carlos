<%--
    Edits the prescribing session provider's favorite medication templates.
    The parameter-free GET renders this page; saving posts favoriteId and the edited
    dose, duration/unit, quantity, repeat and instruction fields to updateFavorite2.
    Duration options retain the saved unit independently from its numeric duration.
    All free-text medication fields are encoded for their HTML output context.
    Each editable control has a row-specific id and an associated accessible label.
--%>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver" %><%@ page import="io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxDrugData" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxCodesData" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData" %><%--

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
<fmt:setBundle basename="oscarResources"/>


<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/share/javascript/rx.js"></script>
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
        <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/rx/styles.css">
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
                if (duration.trim() && isNaN(duration)) {
                    alert('Incorrect entry in field Duration.');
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
                    var url = "${carlos:forJavaScript(ctx)}" + "/rx/updateFavorite2?method=ajaxEditFavorite";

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


    </head>
    <body>
<p><a href="<%= request.getContextPath() %>/rx/favoriteGroups?demographicNo=<%= bean.getDemographicNo() %>"><fmt:message key="oscarRx.groups.title"/></a></p>
    <form action="${pageContext.request.contextPath}/rx/updateFavorite2" method="post">
        <input type="hidden" name="demographicNo" value="${bean.demographicNo}"/>
        <input type="hidden" name="favoriteId" id="favoriteId"/>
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

    <form name="RxDeleteFavoriteForm" action="${pageContext.request.contextPath}/rx/deleteFavorite2" method="post">
        <input type="hidden" name="demographicNo" value="${bean.demographicNo}"/>
        <input type="hidden" name="favoriteId" id="favoriteId"/>
    </form>

    <table style="width:100%;"
           id="AutoNumber1">
        <tr>
            <td>
                <h1><fmt:message key="StaticScript.title.EditFavorites"/></h1>
                <!-- <%@ include file="TopLinks.jsp"%>--><!-- Row One included here-->
            </td>
        </tr>
        <tr>

            <td style="width:100%; height:100%; vertical-align:top">
                <table style="width:100%; height:100%">
                    <tr>
                        <td style="width:10%; vertical-align:top">
                            <div class="DivCCBreadCrumbs"><a href="<%= request.getContextPath() %>/rx/searchDrug?demographicNo=${bean.demographicNo}"> <fmt:message key="SearchDrug.title"/></a> > <b><fmt:message key="StaticScript.title.EditFavorites"/></b></div>
                        </td>
                    </tr>


                    <!----Start new rows here-->

                    <tr>
                        <td>
                            <div class=DivContentPadding><input type=button
                                                                value="Back to Search For Drug"
                                                                class="ControlPushButton"
                                                                onClick="javascript:window.location.href='<%= request.getContextPath() %>/rx/searchDrug?demographicNo=${bean.demographicNo}';"/>
                            </div>
                        </td>
                    </tr>

                    <tr>
                        <td>
                            <div class="DivContentPadding">
                                <form name="DispForm">
                                    <table cellspacing=0 cellpadding=2>
                                        <%
                                            String style;

                                            for (i = 0; i < favorites.length; i++) {
                                                f = favorites[i];
                                                boolean isCustom = f.usesCustomNameEditor();

                                                style = "style='background-color:#F5F5F5'";
                                        %>
                                        <tr class=tblRow <%= style %> name="record<%= i%>Line1">
                                            <td colspan=2><label for="fldFavoriteName<%= i%>"><b>Favorite Name:</b></label><input type=hidden
                                                                                      name="fldFavoriteId<%= i%>"
                                                                                      value="<%= f.getFavoriteId() %>"/>
                                                <input type=text size="50" name="fldFavoriteName<%= i%>" id="fldFavoriteName<%= i%>"
                                                       class=tblRow size=80 value="<%= SafeEncode.forHtmlAttribute(f.getFavoriteName()) %>"/>&nbsp;&nbsp;&nbsp;
                                            </td>
                                            <td>
                                                <a id="saveSuccess_<%=i%>" style="display:none;color:red">Changes
                                                    saved!</a>
                                            </td>
                                            <td colspan=5><a href="javascript:void(0);"
                                                             onclick="javascript:ajaxUpdateRow(<%= i%>);">Save
                                                Changes</a>&nbsp;&nbsp;&nbsp; <a href="javascript:deleteRow(<%= i%>);">Delete
                                                Favorite</a></td>
                                        </tr>
                                        <% if (!isCustom) { %>
                                        <tr class=tblRow <%= style %> name="record<%= i%>Line2">
                                            <td><b>Brand Name:</b><%= SafeEncode.forHtmlContent(f.getBN()) %>
                                            </td>
                                            <td colspan=5><b>Generic Name:</b><%= SafeEncode.forHtmlContent(f.getGN()) %>
                                            </td>
                                            <td colspan=1>&nbsp; <input type="hidden"
                                                                        name="fldCustomName<%= i%>" value="<%= SafeEncode.forHtmlAttribute(f.getCustomName()) %>"/></td>
                                        </tr>
                                        <% } else { %>
                                        <tr class=tblRow <%= style %> name="record<%= i%>Line2">
                                            <td colspan=7><label for="fldCustomName<%= i%>"><b>Custom Drug Name:</b></label> <input type=text
                                                                                          size="50"
                                                                                          id="fldCustomName<%= i%>" name="fldCustomName<%= i%>"
                                                                                          class=tblRow size=80
                                                                                          value="<%= SafeEncode.forHtmlAttribute(f.getCustomName()) %>"/>
                                            </td>
                                        </tr>
                                        <% } %>
                                        <tr class=tblRow <%= style %> name="record<%= i%>Line3">
                                            <td nowrap><label for="fldTakeMin<%= i%>"><b>Take:</b></label> <input type=text
                                                                           id="fldTakeMin<%= i%>" name="fldTakeMin<%= i%>" class=tblRow size=3
                                                                           value="<%= SafeEncode.forHtmlAttribute(f.getTakeMinString()) %>"/>
                                                <span>to</span> <label class="rx-favorite-label-hidden" for="fldTakeMax<%= i%>">Maximum dose</label><input
                                                        type=text id="fldTakeMax<%= i%>" name="fldTakeMax<%= i%>" class=tblRow size=3
                                                        value="<%= SafeEncode.forHtmlAttribute(f.getTakeMaxString()) %>"/>
                                                <label class="rx-favorite-label-hidden" for="fldFrequencyCode<%= i%>">Frequency</label><select
                                                        id="fldFrequencyCode<%= i%>" name="fldFrequencyCode<%= i%>" class=tblRow>
                                                    <%
                                                        String savedFrequency = f.getFrequencyCode();
                                                        boolean catalogued = java.util.Arrays.stream(freq)
                                                                .anyMatch(code -> code.getFreqCode().equals(savedFrequency));
                                                        if (savedFrequency != null && !savedFrequency.isBlank() && !catalogued) {
                                                    %>
                                                    <option value="<%= SafeEncode.forHtmlAttribute(savedFrequency) %>" selected="selected"><%= SafeEncode.forHtmlContent(savedFrequency) %></option>
                                                    <%
                                                        }
                                                        for (j = 0; j < freq.length; j++) {
                                                    %>
                                                    <option
                                                            value="<%= SafeEncode.forHtmlAttribute(freq[j].getFreqCode()) %>"
                                                            <%
                                                                if (freq[j].getFreqCode().equals(savedFrequency)) {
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
                                                </select> <label for="fldDuration<%= i%>"><b>Duration:</b></label> <input type=text id="fldDuration<%= i%>" name="fldDuration<%= i%>"
                                                                             class=tblRow size=3
                                                                             value="<%= SafeEncode.forHtmlAttribute(duration) %>"/>
                                                <label class="rx-favorite-label-hidden" for="fldDurationUnit<%= i%>">Duration unit</label><select
                                                        id="fldDurationUnit<%= i%>" name="fldDurationUnit<%= i%>" class=tblRow>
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

                                            <td nowrap><label for="fldQuantity<%= i%>"><b>Quantity:</b></label> <input type=text
                                                                               id="fldQuantity<%= i%>" name="fldQuantity<%= i%>" class=tblRow
                                                                               data-has-dispense-unit="<%= io.github.carlos_emr.carlos.prescript.util.RxUtil.recordedDispenseUnit(f.getUnitName()) != null %>"
                                                                               size=5
                                                                               value="<%= SafeEncode.forHtmlAttribute(f.getQuantityWithUnit()) %>"/></td>
                                            <td></td>
                                            <td><label for="fldRepeat<%= i%>"><b>Repeats:</b></label><input type=text id="fldRepeat<%= i%>" name="fldRepeat<%= i%>"
                                                                      class=tblRow size=3 value="<%= java.util.Objects.toString(f.getRecordedRepeat(), "") %>"/>
                                            </td>

                                            <td><label for="fldNosubs<%= i%>"><b>No Subs:</b></label><input type=checkbox
                                                                      id="fldNosubs<%= i%>" name="fldNosubs<%= i%>" <% if (f.getNosubs() == true) { %>
                                                                      checked
                                                    <%} %> class=tblRow size=1 value="on"/></td>
                                            <td><label for="fldPrn<%= i%>"><b>PRN:</b></label><input type=checkbox id="fldPrn<%= i%>" name="fldPrn<%= i%>"
                                                    <% if (f.getPrn() == true) { %> checked <%} %> class=tblRow size=1
                                                                  value="on"/></td>
                                        </tr>
                                        <tr <%= style %>>
                                            <td colspan=7>
                                                <table>
                                                    <tr>
                                                        <td><label for="fldSpecial<%= i%>"><b>Special Instructions:</b></label><br/>
                                                            <label for="customInstr<%=i%>">Custom Instructions:</label>&nbsp;<input type="checkbox"
                                                                                             id="customInstr<%=i%>" name="customInstr<%=i%>" <% if(f.getCustomInstr()) { %>
                                                                                             checked
                                                                    <%}%>></td>
                                                        <td width="100%">
                                                            <%
                                                                String s = f.getSpecial();
                                                                if (s == null || s.equals("null"))
                                                                    s = "";
                                                            %>
                                                            <textarea id="fldSpecial<%= i%>" name="fldSpecial<%= i%>" style="width: 100%"
                                                                      rows=5><%=SafeEncode.forHtmlContent(s.trim())%></textarea></td>
                                                    </tr>
                                                </table>
                                            </td>
                                        </tr>

                                        <tr>
                                            <td colspan=7 valign=center>
                                                <hr width=100%>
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
                            <div class=DivContentPadding><input type=button
                                                                value="Back to Search For Drug"
                                                                class="ControlPushButton"
                                                                onClick="javascript:window.location.href='<%= request.getContextPath() %>/rx/searchDrug?demographicNo=${bean.demographicNo}';"/>
                            </div>
                        </td>
                    </tr>

                    <!----End new rows here-->

                    <tr height="100%">
                        <td></td>
                    </tr>
                </table>
            </td>
        </tr>
    </table>
    </body>
</html>
