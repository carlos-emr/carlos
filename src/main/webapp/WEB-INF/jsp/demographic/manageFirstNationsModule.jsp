<%--

    Copyright 2015. Trimara Corporation. All Rights Reserved.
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

<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib uri="carlos" prefix="carlos" %>

<%--
    Valid INAC is 10 digits: first 3 = band, next 5 = family unit, last 2 = family position.
    If not begins with "T", "N", "B" or "9-digit number starting with a "1" and ending with a "5"" all have less than
    10 digits.
 --%>
<carlos:script src="/js/demographic/first-nations.js"/>

<%-- Shared by a grid on Add and a spanning cell on Edit. Keep every label bound in both layouts. --%>
<div class="col-12">
    <c:choose>
        <c:when test="${not firstNations.showBandNumberOnly}">
            <div class="row mb-2 align-items-center">
                <label for="statusNum" class="col-sm-2 text-sm-end fw-bold col-form-label py-0">Status Number:</label>
                <div class="col-sm-4">
                    <input type="text" class="form-control" id="statusNum" name="statusNum" maxlength="10" size="10"
                           value="${carlos:forHtmlAttribute(firstNations.demoExt['statusNum'])}">
                    <input type="hidden" name="statusNumOrig" value="${carlos:forHtmlAttribute(firstNations.demoExt['statusNum'])}">
                </div>
                <label for="fNationCom" class="col-sm-2 text-sm-end fw-bold col-form-label py-0">First Nation Community:</label>
                <div class="col-sm-4">
                    <select id="fNationCom" name="fNationCom" class="form-select">
                        <option value="">--</option>
                        <c:forEach items="${firstNations.firstNationCommunities.items}" var="firstNationCommunity">
                            <option value="${carlos:forHtmlAttribute(firstNationCommunity.value)}"${firstNationCommunity.value eq firstNations.demoExt['fNationCom'] ? ' selected' : ''}>
                                <carlos:encode value="${firstNationCommunity.label}"/>
                            </option>
                        </c:forEach>
                    </select>
                    <input type="hidden" name="labelfNationCom" id="labelfNationCom"
                           value="${carlos:forHtmlAttribute(firstNations.demoExt['labelfNationCom'])}">
                </div>
            </div>
            <div class="row mb-2 align-items-center">
                <label for="fNationFamilyNumber" class="col-sm-2 text-sm-end fw-bold col-form-label py-0">Family Number:</label>
                <div class="col-sm-4">
                    <input type="text" class="form-control" id="fNationFamilyNumber" name="fNationFamilyNumber"
                           value="${carlos:forHtmlAttribute(firstNations.demoExt['fNationFamilyNumber'])}">
                </div>
                <label for="fNationFamilyPosition" class="col-sm-2 text-sm-end fw-bold col-form-label py-0">Family Position:</label>
                <div class="col-sm-4">
                    <input type="text" class="form-control" id="fNationFamilyPosition" name="fNationFamilyPosition"
                           value="${carlos:forHtmlAttribute(firstNations.demoExt['fNationFamilyPosition'])}">
                </div>
            </div>
            <div class="row mb-2 align-items-center">
                <label for="ethnicity" class="col-sm-2 text-sm-end fw-bold col-form-label py-0">First Nation Status:</label>
                <div class="col-sm-4">
                    <select id="ethnicity" name="ethnicity" class="form-select">
                        <option value="-1"${firstNations.ethnicityCode eq -1 ? ' selected' : ''}>Not Set</option>
                        <option value="1"${firstNations.ethnicityCode eq 1 ? ' selected' : ''}>On-reserve</option>
                        <option value="2"${firstNations.ethnicityCode eq 2 ? ' selected' : ''}>Off-reserve</option>
                        <option value="3"${firstNations.ethnicityCode eq 3 ? ' selected' : ''}>Non-status On-reserve</option>
                        <option value="4"${firstNations.ethnicityCode eq 4 ? ' selected' : ''}>Non-status Off-reserve</option>
                        <option value="5"${firstNations.ethnicityCode eq 5 ? ' selected' : ''}>Metis</option>
                        <option value="6"${firstNations.ethnicityCode eq 6 ? ' selected' : ''}>Inuit</option>
                        <option value="11"${firstNations.ethnicityCode eq 11 ? ' selected' : ''}>Homeless</option>
                        <option value="12"${firstNations.ethnicityCode eq 12 ? ' selected' : ''}>Out of Country Residents</option>
                        <option value="13"${firstNations.ethnicityCode eq 13 ? ' selected' : ''}>Other</option>
                    </select>
                    <input type="hidden" name="ethnicityOrig" value="${carlos:forHtmlAttribute(firstNations.demoExt['ethnicity'])}">
                </div>
            </div>
        </c:when>
        <c:otherwise>
            <div class="row mb-2 align-items-center">
                <label for="statusNum" class="col-sm-2 text-sm-end fw-bold col-form-label py-0">Status Number:</label>
                <div class="col-sm-4">
                    <input type="text" class="form-control" id="statusNum" name="statusNum" maxlength="10" size="10"
                           value="${carlos:forHtmlAttribute(firstNations.demoExt['statusNum'])}">
                    <input type="hidden" name="statusNumOrig" value="${carlos:forHtmlAttribute(firstNations.demoExt['statusNum'])}">
                </div>
                <label for="ethnicity" class="col-sm-2 text-sm-end fw-bold col-form-label py-0">First Nation Status:</label>
                <div class="col-sm-4">
                    <select id="ethnicity" name="ethnicity" class="form-select">
                        <option value="-1"${firstNations.ethnicityCode eq -1 ? ' selected' : ''}>Not Set</option>
                        <option value="1"${firstNations.ethnicityCode eq 1 ? ' selected' : ''}>On-reserve</option>
                        <option value="2"${firstNations.ethnicityCode eq 2 ? ' selected' : ''}>Off-reserve</option>
                        <option value="3"${firstNations.ethnicityCode eq 3 ? ' selected' : ''}>Non-status On-reserve</option>
                        <option value="4"${firstNations.ethnicityCode eq 4 ? ' selected' : ''}>Non-status Off-reserve</option>
                        <option value="5"${firstNations.ethnicityCode eq 5 ? ' selected' : ''}>Metis</option>
                        <option value="6"${firstNations.ethnicityCode eq 6 ? ' selected' : ''}>Inuit</option>
                        <option value="11"${firstNations.ethnicityCode eq 11 ? ' selected' : ''}>Homeless</option>
                        <option value="12"${firstNations.ethnicityCode eq 12 ? ' selected' : ''}>Out of Country Residents</option>
                        <option value="13"${firstNations.ethnicityCode eq 13 ? ' selected' : ''}>Other</option>
                    </select>
                    <input type="hidden" name="ethnicityOrig" value="${carlos:forHtmlAttribute(firstNations.demoExt['ethnicity'])}">
                </div>
            </div>
        </c:otherwise>
    </c:choose>
</div>
