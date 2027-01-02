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
    Fragment rendering one test row for oscarMDS/CreateLab.jsp.
    Loaded either via <jsp:include> (with restoredLabRowId set) or via
    GET /oscarMDS/ViewCreateLabTest (with testRowId set by LabEntryController#showTest).
    Requires _lab write privilege (enforced by LabEntryController).
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:script src="/js/carlosPage.js" defer="defer"/>
<carlos:script src="/js/mds/createLab.js" defer="defer"/>
<c:set var="rowId" value="${not empty restoredLabRowId ? restoredLabRowId : (not empty testRowId ? testRowId : '0')}"/>
<c:set var="rowPrefix" value="test_${rowId}."/>
<c:set var="rowValDate" value="${submittedLab[rowPrefix.concat('valDate')]}"/>
<c:set var="rowFlag" value="${submittedLab[rowPrefix.concat('flag')]}"/>
<c:set var="rowStatus" value="${submittedLab[rowPrefix.concat('stat')]}"/>
<c:set var="rowCodeType" value="${submittedLab[rowPrefix.concat('codeType')]}"/>
<c:set var="rowCode" value="${submittedLab[rowPrefix.concat('code')]}"/>
<c:set var="rowTestName" value="${submittedLab[rowPrefix.concat('lab_test_name')]}"/>
<c:set var="rowTestDesc" value="${submittedLab[rowPrefix.concat('test_descr')]}"/>
<c:set var="rowCodeVal" value="${submittedLab[rowPrefix.concat('codeVal')]}"/>
<c:set var="rowCodeUnit" value="${submittedLab[rowPrefix.concat('codeUnit')]}"/>
<c:set var="rowRefLow" value="${submittedLab[rowPrefix.concat('refRangeLow')]}"/>
<c:set var="rowRefHigh" value="${submittedLab[rowPrefix.concat('refRangeHigh')]}"/>
<c:set var="rowRefText" value="${submittedLab[rowPrefix.concat('refRangeText')]}"/>
<c:set var="rowNotes" value="${submittedLab[rowPrefix.concat('labnotes')]}"/>
<c:set var="rowBlocked" value="${submittedLab[rowPrefix.concat('blocked')]}"/>
<c:set var="safeRowId" value="${carlos:forHtmlAttribute(rowId)}"/>
<fmt:message key="oscarMDS.createLab.validation.testDate" var="testDateRequiredMsg"/>
<fmt:message key="oscarMDS.createLab.validation.testName" var="testNameRequiredMsg"/>
<div id="test_${safeRowId}" class="card mb-2" data-start="mds.createLab.testRow" data-row-id="${safeRowId}">
    <div class="card-body py-2">
        <input type="hidden" name="test_${safeRowId}.id" value="${safeRowId}"/>
        <div class="row g-2 mb-2">
            <div class="col-md-5">
                <label class="form-label form-label-sm mb-0" for="test_${safeRowId}.valDate"><fmt:message key="oscarMDS.createLab.date"/> <span class="text-danger">*</span></label>
                <div class="input-group input-group-sm">
                    <input type="text" class="form-control form-control-sm" name="test_${safeRowId}.valDate" id="test_${safeRowId}.valDate" value="${carlos:forHtmlAttribute(rowValDate)}" required>
                    <button type="button" class="input-group-text" id="test_${safeRowId}.valDate_cal" aria-label="<fmt:message key='oscarMDS.createLab.date'/>">
                        <img src="${pageContext.request.contextPath}/images/cal.gif" alt="">
                    </button>
                </div>
                <div class="invalid-feedback">${carlos:forHtmlContent(testDateRequiredMsg)}</div>
            </div>
            <div class="col-md-3">
                <label class="form-label form-label-sm mb-0" for="test_${safeRowId}.flag"><fmt:message key="oscarMDS.createLab.flag"/></label>
                <select class="form-select form-select-sm" name="test_${safeRowId}.flag" id="test_${safeRowId}.flag">
                    <option value=""${empty rowFlag ? ' selected' : ''}><fmt:message key="oscarMDS.createLab.flagNone"/></option>
                    <option value="A"${rowFlag eq 'A' ? ' selected' : ''}><fmt:message key="oscarMDS.createLab.flagAbnormal"/></option>
                    <option value="N"${rowFlag eq 'N' ? ' selected' : ''}><fmt:message key="oscarMDS.createLab.flagNormal"/></option>
                </select>
            </div>
            <div class="col-md-4">
                <label class="form-label form-label-sm mb-0" for="test_${safeRowId}.stat"><fmt:message key="oscarMDS.createLab.status"/></label>
                <select class="form-select form-select-sm" name="test_${safeRowId}.stat" id="test_${safeRowId}.stat">
                    <option value="F"${empty rowStatus || rowStatus eq 'F' ? ' selected' : ''}><fmt:message key="oscarMDS.createLab.statusFinal"/></option>
                    <option value="P"${rowStatus eq 'P' ? ' selected' : ''}><fmt:message key="oscarMDS.createLab.statusPartial"/></option>
                </select>
            </div>
        </div>
        <div class="row g-2 mb-2">
            <div class="col-md-3">
                <label class="form-label form-label-sm mb-0" for="test_${safeRowId}.codeType"><fmt:message key="oscarMDS.createLab.codeType"/></label>
                <select class="form-select form-select-sm" name="test_${safeRowId}.codeType" id="test_${safeRowId}.codeType">
                    <option value="ST"${empty rowCodeType || rowCodeType eq 'ST' ? ' selected' : ''}><fmt:message key="oscarMDS.createLab.codeTypeShortText"/></option>
                    <option value="FT"${rowCodeType eq 'FT' ? ' selected' : ''}><fmt:message key="oscarMDS.createLab.codeTypeFormattedText"/></option>
                </select>
            </div>
            <div class="col-md-3">
                <label class="form-label form-label-sm mb-0" for="test_${safeRowId}.code"><fmt:message key="oscarMDS.createLab.code"/></label>
                <input type="text" class="form-control form-control-sm" name="test_${safeRowId}.code" id="test_${safeRowId}.code" value="${carlos:forHtmlAttribute(rowCode)}"/>
            </div>
            <div class="col-md-3">
                <label class="form-label form-label-sm mb-0" for="test_${safeRowId}.lab_test_name"><fmt:message key="oscarMDS.createLab.testName"/> <span class="text-danger">*</span></label>
                <input type="text" class="form-control form-control-sm" name="test_${safeRowId}.lab_test_name" id="test_${safeRowId}.lab_test_name" value="${carlos:forHtmlAttribute(rowTestName)}" pattern="${carlos:forHtmlAttribute(testNamePattern)}" required/>
                <div class="invalid-feedback">${carlos:forHtmlContent(testNameRequiredMsg)}</div>
            </div>
            <div class="col-md-3">
                <label class="form-label form-label-sm mb-0" for="test_${safeRowId}.test_descr"><fmt:message key="oscarMDS.createLab.testDescription"/></label>
                <input type="text" class="form-control form-control-sm" name="test_${safeRowId}.test_descr" id="test_${safeRowId}.test_descr" value="${carlos:forHtmlAttribute(rowTestDesc)}"/>
            </div>
        </div>
        <div class="row g-2 mb-2">
            <div class="col-md-2">
                <label class="form-label form-label-sm mb-0" for="test_${safeRowId}.codeVal"><fmt:message key="oscarMDS.createLab.value"/></label>
                <input type="text" class="form-control form-control-sm" name="test_${safeRowId}.codeVal" id="test_${safeRowId}.codeVal" value="${carlos:forHtmlAttribute(rowCodeVal)}"/>
            </div>
            <div class="col-md-2">
                <label class="form-label form-label-sm mb-0" for="test_${safeRowId}.codeUnit"><fmt:message key="oscarMDS.createLab.unit"/></label>
                <input type="text" class="form-control form-control-sm" name="test_${safeRowId}.codeUnit" id="test_${safeRowId}.codeUnit" value="${carlos:forHtmlAttribute(rowCodeUnit)}"/>
            </div>
            <div class="col-md-2">
                <label class="form-label form-label-sm mb-0" for="test_${safeRowId}.refRangeLow"><fmt:message key="oscarMDS.createLab.refRangeLow"/></label>
                <input type="text" class="form-control form-control-sm" name="test_${safeRowId}.refRangeLow" id="test_${safeRowId}.refRangeLow" value="${carlos:forHtmlAttribute(rowRefLow)}"/>
            </div>
            <div class="col-md-2">
                <label class="form-label form-label-sm mb-0" for="test_${safeRowId}.refRangeHigh"><fmt:message key="oscarMDS.createLab.refRangeHigh"/></label>
                <input type="text" class="form-control form-control-sm" name="test_${safeRowId}.refRangeHigh" id="test_${safeRowId}.refRangeHigh" value="${carlos:forHtmlAttribute(rowRefHigh)}"/>
            </div>
            <div class="col-md-4">
                <label class="form-label form-label-sm mb-0" for="test_${safeRowId}.refRangeText"><fmt:message key="oscarMDS.createLab.refRangeText"/></label>
                <input type="text" class="form-control form-control-sm" name="test_${safeRowId}.refRangeText" id="test_${safeRowId}.refRangeText" value="${carlos:forHtmlAttribute(rowRefText)}"/>
            </div>
        </div>
        <div class="row g-2 align-items-end">
            <div class="col-md-6">
                <label class="form-label form-label-sm mb-0" for="test_${safeRowId}.labnotes"><fmt:message key="oscarMDS.createLab.labNotes"/></label>
                <textarea class="form-control form-control-sm" name="test_${safeRowId}.labnotes" id="test_${safeRowId}.labnotes" rows="2">${carlos:forHtmlContent(rowNotes)}</textarea>
            </div>
            <div class="col-md-3">
                <label class="form-label form-label-sm mb-0" for="test_${safeRowId}.blocked"><fmt:message key="oscarMDS.createLab.blockedResult"/></label>
                <select class="form-select form-select-sm" name="test_${safeRowId}.blocked" id="test_${safeRowId}.blocked">
                    <option value=""${empty rowBlocked ? ' selected' : ''}><fmt:message key="oscarMDS.createLab.blockedNo"/></option>
                    <option value="BLOCKED"${rowBlocked eq 'BLOCKED' ? ' selected' : ''}><fmt:message key="oscarMDS.createLab.blockedYes"/></option>
                </select>
            </div>
            <div class="col-md-3 text-end">
                <button type="button" class="btn btn-outline-danger btn-sm"
                        data-on-click="mds.createLab.deleteTest"
                        data-row-id="${safeRowId}"><fmt:message key="oscarMDS.createLab.delete"/></button>
            </div>
        </div>
    </div>
</div>
