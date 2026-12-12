<%--

    Copyright 2015. Trimara Corporation. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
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

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_demographic" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_demographic");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@page import="java.util.*" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.DemographicExtDao" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.managers.LookupListManager" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.LookupList" %>
<%@ page import="io.github.carlos_emr.CarlosProperties" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%
    String demographic_no = request.getParameter("demo");
    DemographicExtDao demographicExtDao = SpringUtils.getBean(DemographicExtDao.class);

    Map<String, String> demoExt = null;
    if (demographic_no != null) {
        demoExt = demographicExtDao.getAllValuesForDemo(Integer.valueOf(demographic_no));
    }
    pageContext.setAttribute("demoExt", demoExt);

    // demographicExt.value is free-form TEXT, but the First Nation Status <select>
    // below picks its selected option with `eq 12` style comparisons. EL coerces
    // BOTH sides of those to Long, so any stored ethnicity that is not a number
    // throws ELException and 500s the whole master record — the same untrusted
    // field this page HTML-attribute encodes elsewhere. Normalize once here:
    // unparseable becomes null, and `null eq 12` is simply false in EL.
    Long ethnicityCode = null;
    if (demoExt != null && demoExt.get("ethnicity") != null) {
        try {
            ethnicityCode = Long.valueOf(demoExt.get("ethnicity").trim());
        } catch (NumberFormatException ignored) {
            ethnicityCode = null;
        }
    }
    pageContext.setAttribute("ethnicityCode", ethnicityCode);

    LookupListManager lookupListManager = SpringUtils.getBean(LookupListManager.class);
    LookupList firstNationCommunities = lookupListManager.findLookupListByName(LoggedInInfo.getLoggedInInfoFromSession(request), "firstNationCommunity");
    pageContext.setAttribute("firstNationCommunities", firstNationCommunities);
%>

<%--
    Valid INAC is 10 digits: first 3 = band, next 5 = family unit, last 2 = family position.
    If not begins with "T", "N", "B" or "9-digit number starting with a "1" and ending with a "5"" all have less than
    10 digits.
 --%>
<script type="text/javascript">
    //<!--
    document.addEventListener('DOMContentLoaded', function () {

        // True once the user has explicitly chosen "--" in the community select.
        // The blank option makes an empty community a legitimate choice, so the
        // status-number auto-fill below must not overwrite a deliberate clear; it
        // still fills a community that was simply never set.
        //
        // The flag lives only in this page, so rebuild it from what was saved: entering a
        // 10-digit status number fills an empty community, so a record saved with such a
        // number and an empty community holds a deliberate clear. Without this, the first
        // blur after a reload wrote the band prefix back and the next save undid the clear.
        var savedStatusNumber = document.querySelector("[name='statusNumOrig']");
        var savedCommunity = document.getElementById('fNationCom');
        var communityClearedByUser = !!(savedCommunity && !savedCommunity.value
            && savedStatusNumber && savedStatusNumber.value.length == 10);

        // all that is needed is a full band number OR a Band Name/number, Family Number
        // and family position.

        function evaluateNumber(number) {
            var band;
            var family;
            var familyPositionDigits;
            if (number) {
                var length = number.length;

                if (length == 10) {
                    band = number.substring(0, 3);
                    family = number.substring(3, 8);
                    familyPositionDigits = number.substring(8, 10);

                    // fNationCom is rendered only when showBandNumberOnly is off
                    // (see the property check further down), so every access to it
                    // has to tolerate its absence.
                    var communityField = document.getElementById('fNationCom');
                    if (communityField && !communityField.value) {
                        if (!communityClearedByUser) {
                            communityField.value = band;
                            if (communityField.value) {
                                document.getElementById('labelfNationCom').value =
                                    communityField.options[communityField.selectedIndex].text.trim();
                            }
                        }
                    }
                    var familyNumber = document.getElementById('fNationFamilyNumber');
                    var familyPosition = document.getElementById('fNationFamilyPosition');
                    if (familyNumber && !familyNumber.value) {
                        familyNumber.value = family;
                    }
                    if (familyPosition && !familyPosition.value) {
                        familyPosition.value = familyPositionDigits;
                    }
                }
            }

        }

        // The editable fields are already rendered; no global focus handler is required.


        document.getElementById('statusNum').addEventListener('blur', function () {
            evaluateNumber(document.getElementById('statusNum').value);

            var identity = document.querySelector("[name='aboriginal']");
            if (identity && !identity.disabled) {
                identity.value = document.getElementById('statusNum').value ? "Yes" : "";
            }
        });

        // Same guard, and it matters more here: an unguarded addEventListener on a
        // null element threw a TypeError out of this DOMContentLoaded handler under
        // showBandNumberOnly, which is the one configuration the element is absent
        // in -- taking every listener registered after it down with it.
        var communitySelect = document.getElementById('fNationCom');
        if (communitySelect) {
            communitySelect.addEventListener('change', function () {
                var selectedOption = communitySelect.options[communitySelect.selectedIndex];
                document.getElementById('labelfNationCom').value = communitySelect.value ? selectedOption.text.trim() : '';
                communityClearedByUser = !communitySelect.value;
            });
        }

    });
    //-->
</script>

<%-- Shared by a grid on Add and a spanning cell on Edit. Keep every label bound in both layouts. --%>
<div class="col-12">
    <div class="row mb-2 align-items-center">
        <label for="statusNum" class="col-sm-2 text-sm-end fw-bold col-form-label py-0">Status Number:</label>
        <div class="col-sm-4">
            <input type="text" class="form-control" id="statusNum" name="statusNum" maxlength="10" size="10"
                   value="${carlos:forHtmlAttribute(demoExt['statusNum'])}">
            <input type="hidden" name="statusNumOrig" value="${carlos:forHtmlAttribute(demoExt['statusNum'])}">
        </div>
        <% if ("false".equals(CarlosProperties.getInstance().getProperty("showBandNumberOnly", "true"))) { %>
        <label for="fNationCom" class="col-sm-2 text-sm-end fw-bold col-form-label py-0">First Nation Community:</label>
        <div class="col-sm-4">
            <select id="fNationCom" name="fNationCom" class="form-select">
                <option value="">--</option>
                <c:forEach items="${firstNationCommunities.items}" var="firstNationCommunity">
                    <option value="${carlos:forHtmlAttribute(firstNationCommunity.value)}" ${firstNationCommunity.value eq demoExt["fNationCom"] ? 'selected' : '' }>
                        ${carlos:forHtml(firstNationCommunity.label)}
                    </option>
                </c:forEach>
            </select>
            <input type="hidden" name="labelfNationCom" id="labelfNationCom"
                   value="${carlos:forHtmlAttribute(demoExt['labelfNationCom'])}">
        </div>
    </div>
    <div class="row mb-2 align-items-center">
        <label for="fNationFamilyNumber" class="col-sm-2 text-sm-end fw-bold col-form-label py-0">Family Number:</label>
        <div class="col-sm-4">
            <input type="text" class="form-control" id="fNationFamilyNumber" name="fNationFamilyNumber"
                   value="${carlos:forHtmlAttribute(demoExt['fNationFamilyNumber'])}">
        </div>
        <label for="fNationFamilyPosition" class="col-sm-2 text-sm-end fw-bold col-form-label py-0">Family Position:</label>
        <div class="col-sm-4">
            <input type="text" class="form-control" id="fNationFamilyPosition" name="fNationFamilyPosition"
                   value="${carlos:forHtmlAttribute(demoExt['fNationFamilyPosition'])}">
        </div>
    </div>
    <div class="row mb-2 align-items-center">
        <% } %>
        <label for="ethnicity" class="col-sm-2 text-sm-end fw-bold col-form-label py-0">First Nation Status:</label>
        <div class="col-sm-4">
            <select id="ethnicity" name="ethnicity" class="form-select">
                <option value="-1" ${ ethnicityCode eq -1 ? 'selected' : '' } >Not Set</option>
                <option value="1" ${ ethnicityCode eq 1 ? 'selected' : '' } >On-reserve</option>
                <option value="2" ${ ethnicityCode eq 2 ? 'selected' : '' } >Off-reserve</option>
                <option value="3" ${ ethnicityCode eq 3 ? 'selected' : '' } >Non-status On-reserve</option>
                <option value="4" ${ ethnicityCode eq 4 ? 'selected' : '' } >Non-status Off-reserve</option>
                <option value="5" ${ ethnicityCode eq 5 ? 'selected' : '' } >Metis</option>
                <option value="6" ${ ethnicityCode eq 6 ? 'selected' : '' } >Inuit</option>
                <option value="11" ${ ethnicityCode eq 11 ? 'selected' : '' } >Homeless</option>
                <option value="12" ${ ethnicityCode eq 12 ? 'selected' : '' } >Out of Country Residents</option>
                <option value="13" ${ ethnicityCode eq 13 ? 'selected' : '' } >Other</option>
            </select>
            <input type="hidden" name="ethnicityOrig" value="${carlos:forHtmlAttribute(demoExt['ethnicity'])}">
        </div>
    </div>
</div>
