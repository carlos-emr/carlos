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
<%@ page pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>

<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver" %><%@ page import="io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess" %>
<%@page import="io.github.carlos_emr.carlos.utility.MiscUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.util.LimitedUseCode" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.sig.ParsedSig" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.util.RxUtil" %>
<%@ page import="io.github.carlos_emr.carlos.utility.DoseText" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxDrugData" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxCodesData" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.util.LimitedUseLookup" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxWriteScriptForm" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.LegacySigPreviewService" %>

<%@ page import="java.util.*" %>
<%long start = System.currentTimeMillis();%>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%
    String roleName2$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName2$%>" objectName="_rx" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_rx");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title><fmt:message key="WriteScript.title"/></title>
        <fmt:message key="WriteScript.reconcile.invalidDose" var="rxMsgInvalidDose"/>
        <fmt:message key="WriteScript.reconcile.manual" var="rxMsgManual"/>
        <fmt:message key="WriteScript.reconcile.missingName" var="rxMsgMissingName"/>
        <fmt:message key="WriteScript.reconcile.missingDose" var="rxMsgMissingDose"/>
        <fmt:message key="WriteScript.reconcile.missingDuration" var="rxMsgMissingDuration"/>
        <fmt:message key="WriteScript.reconcile.multiple" var="rxMsgMultiple"/>
        <fmt:message key="WriteScript.reconcile.asNeeded" var="rxMsgAsNeeded"/>
        <fmt:message key="WriteScript.reconcile.quantityRepeats" var="rxMsgQuantityRepeats"/>
        <fmt:message key="WriteScript.redrawSelectUnit" var="rxMsgRedrawSelectUnit"/>
        <fmt:message key="WriteScript.previewError" var="rxMsgPreviewError"/>

        <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/rx/styles.css">
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/javascript/Oscar.js"></script>
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/javascript/carlos-ajax.js"></script>
        <script type="text/javascript" src="${pageContext.request.contextPath}/share/javascript/rx-legacy-sig.js" integrity="sha384-NiwFdTkBhy5mrN2x/eX79jpsE+2jxj6fWD+KiSEFbTyxgrnyu/JdnyyBa8Msxavi"></script>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">

<%-- Rx state is per patient (#3875): expose this request's bean where the page's EL expects it. --%>
<%-- No bean for the request's patient (none named and none open, a patient whose Rx is not open,
     or a malformed/conflicting demographicNo): redirect and stop here, before any scriptlet below
     dereferences the bean (#3908). --%>
<% { RxSessionBean rxResolvedBean = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "r"); if (rxResolvedBean != null) { pageContext.setAttribute("RxSessionBean", rxResolvedBean); } else { response.sendRedirect("error.html"); return; } } %>
        <c:if test="${pageScope.RxSessionBean == null}">
            <c:redirect url="error.html"/>
        </c:if>

        <c:if test="${not empty pageScope.RxSessionBean}">
            <c:set var="bean" value="${pageScope.RxSessionBean}" scope="page"/>

            <c:if test="${bean.valid == false}">
                <c:redirect url="error.html"/>
            </c:if>

            <c:if test="${bean.stashIndex == -1}">
                <c:redirect url="/rx/searchDrug"><c:param name="demographicNo" value="${bean.demographicNo}"/><c:if test="${not empty param.chartContext}"><c:param name="chartContext" value="${param.chartContext}"/></c:if></c:redirect>
            </c:if>
        </c:if>

        <%
            RxSessionBean bean = (RxSessionBean) pageContext.findAttribute("bean");
            int n = pageContext.getAttributesScope("bean");
            Enumeration emn = pageContext.getAttributeNamesInScope(n);
            int specialStringLen = 0;
            String quan = "";
            Integer recordedRepeat = null;
            boolean isCustom = true;
            String atcCode = null;
            String regionalIdentifier = "";
            LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        %>
        <fmt:message key="WriteScript.msgQtyMitte" var="msgQtyMitte"/>
        <fmt:message key="oscarRx.favoriteNameLength" var="favoriteNameLength"/>
        <fmt:message key="SearchDrug.js.requestRefused" var="favoriteRequestRefused"/>
        <fmt:message key="oscarrx.editfavorites.msgchangessaved" var="favoriteSaved"/>
        <fmt:message key="WriteScript.msgRepeats" var="msgRepeats"/>
        <script language=javascript>

            var addTextView = 0;

            function showAddText(randId) {
                var addTextId = "addText_" + randId;
                var addTextWordId = "addTextWord_" + randId;
                oscarLog("randId=" + randId);
                if (addTextView == 0) {
                    document.getElementById(addTextId).style.display = '';
                    addTextView = 1;
                    document.getElementById(addTextWordId).textContent = "less";
                } else {
                    document.getElementById(addTextId).style.display = 'none';
                    addTextView = 0;
                    document.getElementById(addTextWordId).textContent = "more";
                }
            }

            // The write-script form is name="frm" (below); the legacy binding named the Struts 1
            // form bean, so every field handler on this page threw. This script runs in <head>,
            // before the form exists, so it is bound in pageLoad() (#3908).
            var frm = null;
            var freqMin;
            var freqMax;
            var orig = null;
            var first = true;
            var warningArray = new Array();

            function takeChg(debounceMs) {
                const customDose = frm.take.value === 'Other';
                frm.takeOther.parentElement.hidden = !customDose;
                if (!customDose) {
                    frm.takeOther.value = frm.take.value;
                }


                if (frm.take.value == '1/2') {
                    frm.takeOther.value = 0.5;
                }

                if (frm.take.value == '1/4') {
                    frm.takeOther.value = 0.25;
                }
                const parts = frm.takeOther.value.trim().split('-');
                const decimal = /^(?:\d{1,9}(?:\.\d{1,9})?|\.\d{1,9})$/;
                const scaledDose = part => {
                    const [whole, fraction = ''] = part.trim().split('.');
                    return BigInt((whole || '0') + fraction.padEnd(9, '0'));
                };
                const valid = parts.length <= 2 && parts.every(part => decimal.test(part.trim()) && scaledDose(part) > 0n)
                    && (parts.length === 1 || scaledDose(parts[0]) <= scaledDose(parts[1]));
                frm.takeOther.setCustomValidity(valid ? '' : '${carlos:forJavaScript(rxMsgInvalidDose)}');
                if (!valid) {
                    // An incomplete dose invalidates the previous automatic count until the next preview.
                    clearUnconfirmedQuantitySuggestion({available: false, quantityNotice: frm.takeOther.validationMessage});
                    return;
                }
                frm.takeMin.value = parts[0].trim();
                frm.takeMax.value = parts.at(-1).trim();
                calcQty(debounceMs);
            }

            function brandChg() {
                submitForm('update');
            }

            function submitForm(action) {
                oscarLog(frm);
                oscarLog("submitForm called");

                if (frm.takeOther?.validity && !frm.takeOther.reportValidity()) return;
                const pendingAutoQuantity = frm.autoQty?.checked && typeof RxLegacySig !== 'undefined'
                        && typeof RxLegacySig.hasPendingPreview === 'function'
                        && typeof refreshSuggestedQuantity === 'function'
                        && RxLegacySig.hasPendingPreview(frm, freqMin, freqMax);
                if (pendingAutoQuantity || frm._rxUnconfirmedAutoQuantity) {
                    const maximum = refreshSuggestedQuantity({synchronous: true, useCached: true});
                    if (typeof RxLegacySig !== 'undefined' && RxLegacySig.isValidSuggestedQuantity(maximum)) {
                        applyAutomaticQuantity(maximum);
                        if (typeof writeScriptDisplay === 'function') {
                            writeScriptDisplay();
                        }
                    } else {
                        var previewErr = '${carlos:forJavaScript(rxMsgPreviewError)}';
                        var noticeEl = document.getElementById('legacyQuantityNotice');
                        if (noticeEl) {
                            if (typeof noticeEl.setAttribute === 'function') {
                                noticeEl.setAttribute('role', 'alert');
                            }
                            if (!noticeEl.textContent) {
                                noticeEl.textContent = previewErr;
                            }
                        }
                        if (typeof alert === 'function') {
                            alert((noticeEl && noticeEl.textContent) || previewErr);
                        }
                        if (frm.quantity && typeof frm.quantity.focus === 'function') {
                            frm.quantity.focus();
                        }
                        return;
                    }
                }
                var quantityValid = chkQty(frm.quantity.value);
                var durationValid = validCourse();
                var durationControl = frm.cmbDuration.value === 'Other' ? frm.txtDuration : frm.cmbDuration;
                showEditorValidity(frm.quantity, 'quantityError', quantityValid);
                showEditorValidity(durationControl, 'durationError', durationValid);
                if (!durationValid || !quantityValid) {
                    (durationValid ? frm.quantity : durationControl).focus();
                    return;
                }
                if (frm.endDate && needsFavoriteEndDate()) {
                    frm.endDate.min = frm.rxDate.value.trim();
                    if (!frm.endDate.reportValidity()) return;
                }
                if ((Number(frm.takeMin?.value) > 0) !== (Number(frm.takeMax?.value) > 0) && !frm.special?.value.trim()) {
                    alert(frm.takeOther.placeholder);
                    frm.takeOther.focus();
                    return;
                }
                var unreconciled = typeof frm._rxUnreconciledSpecial === 'string';
                var manualDispensingConflict = frm._rxManuallyEditedFields
                    && frm._rxManuallyEditedFields.directions === frm.special.value
                    && replaceQuantityAndRepeats(frm.special.value, 'submit') === false;
                var manuallyCorrected = unreconciled && frm._rxManuallyEditedSpecial === frm.special.value
                    && frm.special.value !== frm._rxUnreconciledSpecial
                    && Object.entries(writtenPrescription()).every(([key, value]) =>
                        key === 'directions' || frm._rxManuallyEditedFields?.[key] === value);
                if (manualDispensingConflict || unreconciled && !manuallyCorrected
                        && JSON.stringify(frm._rxWrittenPrescription) !== JSON.stringify(writtenPrescription())) {
                    var reconcileMsg = '${carlos:forJavaScript(rxMsgManual)}';
                    oscarLog(reconcileMsg);
                    if (typeof alert === 'function') {
                        alert(reconcileMsg);
                    }
                    return;
                }
                oscarLog("else");
                frm.elements["action"].value = action;

                frm.submit();
            }

            function writtenPrescription() {
                const fields = ['customName', 'method', 'takeMin', 'takeMax', 'unit', 'route', 'frequencyCode',
                    'duration', 'durationUnit', 'quantity', 'unitName', 'repeat'];
                return {
                    ...Object.fromEntries(fields.map(name => [name, frm[name]?.value])),
                    methodText: frm.method?.options?.[frm.method.selectedIndex]?.text,
                    unitText: frm.unit?.options?.[frm.unit.selectedIndex]?.text,
                    routeText: frm.route?.options?.[frm.route.selectedIndex]?.text,
                    prn: frm.prn?.checked,
                    nosubs: frm.nosubs?.checked,
                    directions: frm.special.value
                };
            }

            function recordManualPrescriptionText(field) {
                frm._rxManuallyEditedSpecial = field.value;
                frm._rxManuallyEditedFields = writtenPrescription();
                // A free-text edit can change the treated eyes or introduce another dosing step.
                invalidateQuantitySuggestion();
            }

            function invalidateQuantitySuggestion() {
                if (frm.quantity.dataset?.dispensingSites) {
                    frm.quantity.dataset.dispensingSites = '0';
                    clearUnconfirmedQuantitySuggestion();
                }
            }

            function showEditorValidity(field, id, valid) {
                field.setAttribute('aria-invalid', String(!valid));
                document.getElementById(id).hidden = valid;
            }

            function unchangedFavoriteCourse() {
                const original = frm.duration.dataset;
                return original?.favoriteDuration === frm.duration.value && original.favoriteUnit === frm.durationUnit.value;
            }

            function needsFavoriteEndDate() {
                if (unchangedFavoriteCourse()) return true;
                // An accepted positive replacement course has a calculated end. A cleared course
                // can still exceed the date range when its time-based supply includes every fill.
                if (Number(frm.duration.value) !== 0) return false;
                const unit = (frm.unitName?.value || '').toLowerCase();
                const daysPerUnit = {d: 1, day: 1, days: 1, w: 7, wk: 7, wks: 7, week: 7, weeks: 7,
                    m: 30, mo: 30, mos: 30, month: 30, months: 30}[unit];
                if (typeof daysPerUnit !== 'number') return false;
                // The unchanged display may include its unit ("30 days"); the staged amount is "30".
                const supply = frm.quantity.value === frm.quantity.defaultValue
                        ? frm.endDate.dataset.stagedQuantity : frm.quantity.value;
                const parts = /^\+?(?:(\d+)\/(\d+)|(\d*)(?:\.(\d*))?)$/.exec(supply.trim());
                if (!parts) return false;
                const decimals = parts[4] || '';
                const numerator = BigInt(parts[1] || (parts[3] || '0') + decimals);
                const denominator = parts[2] ? BigInt(parts[2]) : 10n ** BigInt(decimals.length);
                const days = availableCourseDays();
                const fills = 1 + Math.max(0, Number(frm.repeat.value));
                return Number.isSafeInteger(days) && Number.isSafeInteger(fills) && denominator > 0n
                        && numerator * BigInt(daysPerUnit) * BigInt(fills) > BigInt(days) * denominator;
            }

            function availableCourseDays() {
                return (Date.UTC(9999, 11, 31) - Date.parse(frm.rxDate.value.trim())) / 86400000;
            }

            function validCourse() {
                if (unchangedFavoriteCourse()) return true;
                var value = frm.duration.value.trim();
                if (!value) return true;
                var whole = /^(?:\d+(?:\.0*)?|\.0+)$/.test(value);
                // Thirty-day months also represent exact days in tenths. Keep the check decimal-exact.
                if (!whole && !(frm.durationUnit.value === 'M' && /^\d*\.\d0*$/.test(value))) return false;
                var course = Number(value);
                if (course === 0) return true;
                var daysPerUnit = {D: 1, W: 7, M: 30}[frm.durationUnit.value];
                return course * daysPerUnit * (1 + Math.max(0, Number(frm.repeat.value))) <= availableCourseDays();
            }

            function chkQty(value) {
                var amount = value.trim();
                // A missing historical amount is distinct from zero. Authored quantities can also be unchanged.
                if (!amount) return value === '' && frm.quantity.defaultValue === '';
                if (value === frm.quantity.defaultValue) return true;
                return RxLegacySig.isBareQuantity(amount);
            }

            function changeDuration() {
                var freqId = frm.frequencyCode.selectedIndex;

                var dailyMin = freqMin[freqId];

                if (dailyMin < 1) {
                    var minDays = 1 / dailyMin;
                    var bySeven = minDays / 7;
                    var byThirty = minDays / 30;
                    var currentDur = frm.cmbDuration.value;

                    if (Math.floor(bySeven) == bySeven) {  //no remainder
                        frm.durationUnit.value = 'W';
                        if (currentDur < bySeven) {
                            frm.cmbDuration.value = bySeven;
                        }
                        //alert (bySeven);
                    } else {
                        if (Math.floor(byThirty) == byThirty) {  //no remainder
                            frm.durationUnit.value = 'M';
                            if (currentDur < byThirty) {
                                frm.cmbDuration.value = byThirty;
                            }
                            //alert (byThirty);
                        }
                    }

                }
                return true;
            }


            function calculateDuration(durUnit, durValue) {
                var dur = 1;
                switch (durUnit) {
                    case 'D': {
                        dur = durValue;
                        break;
                    }
                    case 'W': {
                        dur = (durValue * 7);
                        break;
                    }
                    case 'M': {
                        dur = (durValue * 30);
                        break;
                    }
                }
                return dur;
            }

            function quantitySuggestionUnavailable() {
                return RxLegacySig.quantitySuggestionUnavailable(frm);
            }

            function clearUnconfirmedQuantitySuggestion(result) {
                if (typeof RxLegacySig !== 'undefined' && typeof RxLegacySig.invalidatePreview === 'function') {
                    RxLegacySig.invalidatePreview(frm);
                }
                // Disabling Auto after a failed preview does not make the previous count a manual entry.
                if (frm.autoQty.checked && (result?.previewError || result?.available === false)) {
                    frm._rxUnconfirmedAutoQuantity = true;
                }
                frm.autoQty.checked = false;
                frm.sugQtyMin.value = '';
                frm.sugQtyMax.value = '';
                var noticeEl = document.getElementById('legacyQuantityNotice');
                if (noticeEl) {
                    var isError = Boolean(result?.previewError || (frm._rxUnconfirmedAutoQuantity && !result?.quantityNotice));
                    if (isError && typeof noticeEl.setAttribute === 'function') {
                        noticeEl.setAttribute('role', 'alert');
                    } else if (!isError && typeof noticeEl.removeAttribute === 'function') {
                        noticeEl.removeAttribute('role');
                    }
                    if (result && typeof result.quantityNotice === 'string' && (result.quantityNotice !== '' || !isError)) {
                        noticeEl.textContent = result.quantityNotice;
                    } else if (isError) {
                        noticeEl.textContent = (noticeEl.dataset && noticeEl.dataset.previewError)
                            || '${carlos:forJavaScript(rxMsgPreviewError)}';
                    } else {
                        noticeEl.textContent = '';
                    }
                }
                setQuantity();
            }

            function isBothEyes(route) {
                return /^O\.?U\.?$/i.test(route);
            }

            function applyAutomaticQuantity(maximum) {
                frm.quantity.value = String(maximum);
                frm.autoQty.checked = true;
                frm._rxUnconfirmedAutoQuantity = false;
            }

            function calcQty(debounceMs) {
                const oldRoute = frm._rxWrittenPrescription?.route;
                if (oldRoute !== undefined && frm.route.value !== oldRoute
                        && (frm.quantity.dataset?.dispensingSites === '2' || isBothEyes(oldRoute) || isBothEyes(frm.route.value))) {
                    invalidateQuantitySuggestion();
                }
                if (frm.cmbDuration.value == 'Other') {
                    frm.txtDuration.style.display = '';
                } else {
                    frm.txtDuration.style.display = 'none';
                    frm.txtDuration.value = frm.cmbDuration.value;
                }

                frm.duration.value = frm.txtDuration.value;

                // calculate repeats
                if (frm.cmbRepeat.value == 'Other') {
                    frm.txtRepeat.style.display = '';
                } else {
                    frm.txtRepeat.style.display = 'none';
                    frm.txtRepeat.value = frm.cmbRepeat.value;
                }

                frm.repeat.value = frm.txtRepeat.value;

                refreshSuggestedQuantity({
                    debounceMs: debounceMs || 0,
                    autoUpdateQuantity: true
                });
                writeScriptDisplay();
            }

            function useQtyMax() {
                const maximum = refreshSuggestedQuantity({synchronous: true, useCached: true});
                if (typeof RxLegacySig === 'undefined' || !RxLegacySig.isValidSuggestedQuantity(maximum)) return;
                frm.quantity.value = String(maximum);
                frm._rxUnconfirmedAutoQuantity = false;
                var noticeEl = document.getElementById('legacyQuantityNotice');
                if (noticeEl) {
                    noticeEl.textContent = '';
                }
                writeScriptDisplay();
            }

            function regexDebug(regRet) {
                alert(regRet.input + "\n" + regRet.index + " " + (regRet.index + regRet[0].length) + " " + regRet[0]);
            }

            function replaceScriptDisplay() {
                const original = frm.special.value;
                frm._rxManuallyEditedSpecial = null;
                clearWarning();
                const cannotRedraw = warning => {
                    frm._rxUnreconciledSpecial = original;
                    if (warning) addWarning(warning);
                    fillWarnings();
                };
                const nameEnd = original.indexOf('\n') + 1;
                if (nameEnd === 0) return cannotRedraw("${carlos:forJavaScript(rxMsgMissingName)}");

                const body = original.slice(nameEnd);
                const line = body.split('\n', 1)[0];
                const dose = /(?:\d+(?:[.,]\d+)?|\.\d+)(?:[ \t]*[/–-][ \t]*(?:\d+(?:[.,]\d+)?|\.\d+))*/.exec(line);
                const methodText = frm._rxWrittenPrescription?.methodText || frm.method?.options?.[frm.method.selectedIndex]?.text || '';
                const prefix = dose && line.slice(0, dose.index).trim();
                if (!dose || (prefix && prefix.toLowerCase() !== methodText.toLowerCase())) {
                    return cannotRedraw("${carlos:forJavaScript(rxMsgMissingDose)}");
                }

                const doseEnd = dose.index + dose[0].length;
                const afterDose = line.slice(doseEnd);
                const duration = /[ \t]+for[ \t]+(\d+(?:[.,]\d+)?(?:[ \t]*[/–-][ \t]*\d+(?:[.,]\d+)?)?)/i.exec(afterDose)
                    || /[ \t]+(\d+(?:[.,]\d+)?(?:[ \t]*[/–-][ \t]*\d+(?:[.,]\d+)?)?)(?=[ \t]*(?:Days?|Weeks?|Months?)\b)/i.exec(afterDose);
                if (!duration) return cannotRedraw("${carlos:forJavaScript(rxMsgMissingDuration)}");
                const durationStart = doseEnd + duration.index;
                const durationPrefix = duration[0].slice(0, -duration[1].length);
                const durationEnd = durationStart + duration[0].length;
                // A mixed dose, a timing/strength number, or a taper has no single safe replacement.
                const between = line.slice(doseEnd, durationStart).replace(/\bQ(?:\d+(?:-\d+)?H|\d+(?:Week|Month))\b/gi, '');
                if (/\p{N}/u.test(between) || /\bthen\b/i.test(line) || /\n[ \t]*then\b/i.test(body)) {
                    return cannotRedraw("${carlos:forJavaScript(rxMsgMultiple)}");
                }

                const previous = frm._rxWrittenPrescription ?? {};
                const current = writtenPrescription();
                const changed = field => current[field] !== previous[field]
                    || current[field + 'Text'] !== previous[field + 'Text'];
                if (frm.quantity.dataset?.calendarDependent === 'true' && changed('frequencyCode')) {
                    return cannotRedraw("${carlos:forJavaScript(rxMsgManual)}");
                }
                let needsManualEdit = false;
                // Historical directions can only be rewritten where the edited field has one recognizable location.
                const replaceField = (text, field, pattern, replacement, label) => {
                    if (!changed(field)) return text;
                    const matches = [...text.matchAll(pattern)];
                    if (matches.length !== 1) {
                        needsManualEdit = true;
                        addWarning("Could not update the " + label + " in the directions");
                        return text;
                    }
                    const match = matches[0];
                    return text.slice(0, match.index) + match[1] + replacement
                        + text.slice(match.index + match[0].length);
                };

                const method = replaceField(body.slice(0, dose.index), 'method',
                    /^([ \t]*)(?:Take|Apply|Rub(?: well)? in)(?=[ \t]*$)/g,
                    current.methodText, 'method');
                let doseDetails = body.slice(doseEnd, durationStart);
                const doseChanged = changed('takeMin') || changed('takeMax') || changed('unit');
                if (doseChanged) {
                    // An intervening duration or footer edit can change the text without confirming a manual dose.
                    doseDetails = RxLegacySig.redrawDoseDetails(frm.unit, doseDetails, changed('unit'),
                        Boolean(frm._rxManuallyEditedFields));
                    if (doseDetails === null || !(Number(current.takeMin) > 0 && Number(current.takeMax) > 0)) {
                        return cannotRedraw("${carlos:forJavaScript(rxMsgManual)}");
                    }
                }
                doseDetails = replaceField(doseDetails, 'route',
                    /(^|[ \t]+)(?:PO|SL|IM|SC|PATCH|TOP\.?|INH|SUPP|O\.D\.|O\.S\.|O\.U\.)(?=[ \t]|$)/g,
                    current.routeText, 'route');
                doseDetails = replaceField(doseDetails, 'frequencyCode',
                    /(^|[ \t]+)(?:OD|BID|TID|QID|Q1H|Q2H|Q1-2H|Q3-4H|Q4H|Q4-6H|Q6H|Q8H|Q12H|QAM|QPM|QHS|Q1Week|Q2Week|Q1Month|Q3Month|twice weekly)(?=[ \t]|$)/g,
                    current.frequencyCode, 'frequency');
                if (changed('prn') && (!/^\s*(?:take|apply|rub(?: well)? in)\b/i.test(line)
                        || !/\b(?:OD|BID|TID|QID|Q\d+(?:-\d+)?H|QAM|QPM|QHS|Q\d+(?:Week|Month)|daily|weekly|monthly)\b/i.test(doseDetails)
                        || /\bPRN\b/i.test(line.slice(durationEnd)))) {
                    return cannotRedraw("${carlos:forJavaScript(rxMsgAsNeeded)}");
                }
                if (changed('prn')) {
                    doseDetails = removePRNifNeeded(doseDetails).trimEnd();
                    if (getPRN(doseDetails)) doseDetails += ' PRN';
                }
                const tail = replaceField(body.slice(durationEnd), 'durationUnit',
                    /^([ \t]*)(?:Days?|Weeks?|Months?)(?=[ \t\r\n,;.]|$)/gi, getDurationUnit(), 'duration unit');
                if (needsManualEdit) return cannotRedraw();

                const manualEdit = frm._rxManuallyEditedFields?.directions === original;
                const updatedTail = replaceQuantityAndRepeats(tail, manualEdit ? 'redraw' : null);
                if (typeof updatedTail !== 'string') return cannotRedraw("${carlos:forJavaScript(rxMsgQuantityRepeats)}");
                const drugName = frm.brandName ? original.slice(0, nameEnd) : frm.customName.value + "\n";
                const doseText = doseChanged ? getTakeValue() : dose[0];
                const durationText = changed('duration') ? getDurationValue() : duration[1];
                frm.special.value = drugName + method + doseText + doseDetails + durationPrefix + durationText + updatedTail;
                frm._rxUnreconciledSpecial = null;
                frm._rxWrittenPrescription = writtenPrescription();
                fillWarnings();
            }

            function findInlineRepeatClause(rest, repeatLabels) {
                let best = null;
                for (const rLabel of repeatLabels.filter(Boolean)) {
                    const token = rLabel + ':';
                    const idx = rest.lastIndexOf(token);
                    if (idx <= 0 || (rest[idx - 1] !== ' ' && rest[idx - 1] !== '\t')) continue;
                    let sepStart = idx - 1;
                    while (sepStart > 0 && (rest[sepStart - 1] === ' ' || rest[sepStart - 1] === '\t')) {
                        sepStart--;
                    }
                    const digitsMatch = /^[ \t]*\d+/.exec(rest.slice(idx + token.length));
                    if (digitsMatch && (!best || sepStart > best.sepStart)) {
                        best = {
                            sepStart,
                            marker: rest.slice(sepStart, idx + token.length),
                            digitsLen: digitsMatch[0].length
                        };
                    }
                }
                return best;
            }

            function withUnit(amount, unit) {
                if (!amount) return '';
                return !unit || amount.toLowerCase().endsWith(' ' + unit.toLowerCase()) ? amount : amount + ' ' + unit;
            }

            function replaceQuantityAndRepeats(tail, manualMode = null) {
                // Replace the labeled lines or single-line trailer. A package description can contain
                // further numbers, none of which are the repeat count.
                const quantityNumber = /^[ \t]*(?:\d+[ \t]+\d+\/\d+|\d+\/\d+|\d+(?:\.\d+)?|\.\d+)/;
                function matchQuantitySpan(qtyRest) {
                    const numMatch = quantityNumber.exec(qtyRest);
                    if (!numMatch) return null;
                    let spanEnd = numMatch[0].length;
                    const afterNumber = qtyRest.slice(spanEnd);
                    // A comma introducing another digit can be a decimal or grouping separator.
                    if (/^[ \t]*,[ \t]*\d/.test(afterNumber)) return null;
                    // Stored unit fields can contain historical directions. Only replace a recognized package.
                    const unitMatch = /^[ \t]*(?:tabs?|tablets?|caps?|capsules?|mL|L|g|gm|mg|mcg|µg|units?|drops?|patch(?:es)?|puffs?|inhalations?|inhalers?|box(?:es)?|bottles?|tubes?|vials?|ampoules?|syringes?|pens?|packs?|blister[ \t]+packs?|sachets?|sprays?|squirts?|supps?|suppositor(?:y|ies)|pre-filled\/mL|days?|weeks?|months?|mo|d|w|m)(?=$|[ \t;,(])(?:[ \t]*\(\d+(?:\.\d+)?[ \t]*(?:mL|L|g|gm|mg|mcg|µg|units?|tabs?|tablets?|caps?|capsules?|puffs?|inhalations?|inhalers?|box(?:es)?|drops?|patch(?:es)?|vials?|ampoules?|syringes?|pens?|packs?|sachets?)\))?/i.exec(afterNumber);
                    if (unitMatch) {
                        spanEnd += unitMatch[0].length;
                    }
                    const remainder = qtyRest.slice(spanEnd);
                    if (!remainder.trim() || /^[ \t]*[;,]/.test(remainder)) {
                        return spanEnd;
                    }
                    return null;
                }
                function repeatSuffix(suffix) {
                    const flag = /^[ \t]+No Subs\b/i.exec(suffix);
                    // Require a decision if an unchecked historical checkbox disagrees with the written restriction.
                    if (flag && !frm.nosubs?.checked && frm._rxWrittenPrescription?.nosubs === false) return null;
                    if (flag) return frm.nosubs?.checked ? suffix : suffix.slice(flag[0].length);
                    return getNoSubs('') + suffix;
                }
                const lines = tail.split('\n');
                const quantityLabels = ['Qty', 'Mitte', 'Qty/Mitte', 'Qté/Mitte', 'Cant/Mitte', 'Ilość/Mitte', 'Qtd/Mitte', frm.dataset?.qtyLabel];
                const repeatLabels = ['Repeats', 'Répétitions', 'Repite', 'ponownie', 'Repetições', frm.dataset?.repeatsLabel];
                const label = line => line.split(':', 1)[0].trim().normalize('NFC');
                const quantityIndex = lines.findIndex(line => line.includes(':') && quantityLabels.includes(label(line)));
                const repeatsIndex = lines.findIndex(line => line.includes(':') && repeatLabels.includes(label(line)));
                const quantityText = withUnit(frm.quantity.value.trim(), frm.unitName.value.trim());
                const repeatText = frm.txtRepeat.value.trim();
                function comparable(value) {
                    return RxLegacySig.comparableDispensingUnit(value)
                        .replace(/^(\d+)\.(\d+)(?= |$)/, (_, integer, decimals) => {
                            const fraction = decimals.replace(/0+$/, '');
                            return integer + (fraction ? '.' + fraction : '');
                        });
                }
                // These tokens have already matched quantityNumber. Compare as fractions so large counts stay exact.
                function countRatio(number) {
                    if (number.includes('/')) {
                        const [top, bottom] = number.split('/');
                        const parts = top.split(' ');
                        const denominator = BigInt(bottom);
                        const numerator = parts.length === 1 ? BigInt(top) : BigInt(parts[0]) * denominator + BigInt(parts[1]);
                        return [numerator, denominator];
                    }
                    const [whole, decimals = ''] = number.split('.');
                    return [BigInt((whole || '0') + decimals), 10n ** BigInt(decimals.length)];
                }
                function matchesWrittenAmount(written, recorded) {
                    const amount = comparable(written);
                    const full = comparable(recorded);
                    if (amount === full) return true;
                    if (matchQuantitySpan(amount) !== amount.length || matchQuantitySpan(full) !== full.length) return false;
                    const left = quantityNumber.exec(amount)[0];
                    const right = quantityNumber.exec(full)[0];
                    const writtenUnit = comparable(amount.slice(left.length));
                    if (writtenUnit && writtenUnit !== comparable(full.slice(right.length))) return false;
                    const [leftCount, leftDenominator] = countRatio(left);
                    const [rightCount, rightDenominator] = countRatio(right);
                    return leftDenominator > 0n && rightDenominator > 0n
                        && leftCount * rightDenominator === rightCount * leftDenominator;
                }
                function reconciledAmount(written, count) {
                    const saved = frm._rxWrittenPrescription;
                    const recorded = withUnit(saved?.quantity || '', saved?.unitName || '');
                    let proposed = quantityText;
                    let prior = recorded;
                    // A measured package can exist only in the saved wording. Carry the size
                    // across a count edit only when the saved line confirms it for this container.
                    const size = /([ \t]*\([^()]+\))$/.exec(written);
                    if (size && saved?.directions) {
                        const savedLine = saved.directions.split('\n').find(line =>
                            line.includes(':') && quantityLabels.includes(label(line)));
                        if (savedLine) {
                            const rest = savedLine.slice(savedLine.indexOf(':') + 1);
                            const marker = findInlineRepeatClause(rest, repeatLabels);
                            const field = marker ? rest.slice(0, marker.sepStart) : rest;
                            const savedEnd = matchQuantitySpan(field);
                            if (savedEnd !== null && comparable(field.slice(0, savedEnd)) === comparable(recorded + size[0])) {
                                prior += size[0];
                                if (quantityText && comparable(frm.unitName.value) === comparable(saved.unitName)) proposed += size[0];
                            }
                        }
                    }
                    if (!manualMode) return proposed;
                    const proposedMatches = matchesWrittenAmount(written, proposed);
                    const allowPrior = manualMode === 'redraw';
                    if ((!proposedMatches && !(allowPrior && matchesWrittenAmount(written, prior)))
                            || (count.trim() !== repeatText && !(allowPrior && count.trim() === saved?.repeat))) return false;
                    return proposedMatches ? written : proposed;
                }
                function replaceSingle(index, isQuantity) {
                    const saved = frm._rxWrittenPrescription;
                    if (!saved || (isQuantity ? Boolean(saved.repeat) : Boolean(saved.quantity))) return null;
                    const line = lines[index];
                    const colon = line.indexOf(':') + 1;
                    // Leave notes and unsupported quantities for the prescriber to reconcile.
                    const parts = /^([ \t]*)(.*?)([ \t]+No Subs)?([ \t]+LU Code:[ \t]*\d+(?:[ \t]+LU Code:[ \t]*\d+)*)?([ \t]*\r?)$/i.exec(line.slice(colon));
                    if (!parts) return null;
                    const [, space, written, flag = '', codes = '', trailing = ''] = parts;
                    const original = isQuantity ? withUnit(saved.quantity, saved.unitName) : saved.repeat;
                    if (!written || !original) return null;
                    if (isQuantity ? matchQuantitySpan(written) !== written.length || !matchesWrittenAmount(written, original)
                            : !/^\d+$/.test(written) || comparable(written) !== comparable(original)) return null;
                    const qtyLabels = ['Qty', 'Qté/Mitte', 'Cant/Mitte', 'Ilość/Mitte', 'Qtd/Mitte'];
                    const countLabels = ['Repeats', 'Répétitions', 'Repite', 'ponownie', 'Repetições'];
                    const englishQuantity = isQuantity && ['Qty/Mitte', 'Mitte'].includes(label(line));
                    const language = englishQuantity ? 0 : (isQuantity ? qtyLabels : countLabels).indexOf(label(line));
                    const qtyLabel = qtyLabels[language] || frm.dataset?.qtyLabel || 'Qty';
                    const countLabel = countLabels[language] || frm.dataset?.repeatsLabel || 'Repeats';
                    const prefix = line.slice(0, colon) + space;
                    const next = isQuantity ? quantityText : repeatText;
                    const value = comparable(next) === comparable(original) ? written : next;
                    const amount = isQuantity ? value && prefix + value : quantityText && qtyLabel + ':' + quantityText;
                    const repeats = isQuantity ? repeatText && countLabel + ':' + repeatText : value && prefix + value;
                    const restriction = repeatSuffix(flag);
                    if (restriction === null || !amount && !repeats && restriction.trim()) return null;
                    lines[index] = [amount, repeats].filter(Boolean).join(' ') + restriction + codes + trailing;
                    return lines.join('\n');
                }
                if (lines.filter(line => line.includes(':') && quantityLabels.includes(label(line))).length > 1
                        || lines.filter(line => line.includes(':') && repeatLabels.includes(label(line))).length > 1) return null;
                if (quantityIndex < 0) return repeatsIndex < 0 ? null : replaceSingle(repeatsIndex, false);
                if (repeatsIndex >= 0 && repeatsIndex <= quantityIndex) return null;
                if (repeatsIndex < 0) {
                    const qtyLine = lines[quantityIndex];
                    const qtyPrefix = qtyLine.slice(0, qtyLine.indexOf(':') + 1);
                    const rest = qtyLine.slice(qtyPrefix.length);
                    const inlineRepeat = findInlineRepeatClause(rest, repeatLabels);
                    if (!inlineRepeat) return replaceSingle(quantityIndex, true);
                    const qtyRest = rest.slice(0, inlineRepeat.sepStart);
                    const spanEnd = matchQuantitySpan(qtyRest);
                    if (spanEnd === null) return null;
                    const countStart = inlineRepeat.sepStart + inlineRepeat.marker.length;
                    const amount = reconciledAmount(qtyRest.slice(0, spanEnd), rest.slice(countStart, countStart + inlineRepeat.digitsLen));
                    if (amount === false) return false;
                    const preservedQtyNote = qtyRest.slice(spanEnd);
                    const qtyTrail = preservedQtyNote.trim() ? preservedQtyNote : '';
                    const suffix = repeatSuffix(rest.slice(inlineRepeat.sepStart + inlineRepeat.marker.length + inlineRepeat.digitsLen));
                    if (suffix === null) return null;
                    lines[quantityIndex] = qtyPrefix + amount + qtyTrail
                        + (repeatText ? inlineRepeat.marker + repeatText : '') + suffix;
                    return lines.join('\n');
                }
                const oldRepeats = lines[repeatsIndex];
                const repeatPrefix = oldRepeats.slice(0, oldRepeats.indexOf(':') + 1);
                const repeatDetails = /^[ \t]*\d+/.exec(oldRepeats.slice(repeatPrefix.length));
                if (!repeatDetails) return null;
                const qtyLine = lines[quantityIndex];
                const qtyPrefix = qtyLine.slice(0, qtyLine.indexOf(':') + 1);
                const qtyRest = qtyLine.slice(qtyPrefix.length);
                const spanEnd = matchQuantitySpan(qtyRest);
                if (spanEnd === null) return null;
                const amount = reconciledAmount(qtyRest.slice(0, spanEnd), repeatDetails[0]);
                if (amount === false) return false;
                const preservedQtyNote = qtyRest.slice(spanEnd);
                const qtyTrail = preservedQtyNote.trim() ? preservedQtyNote : '';
                lines[quantityIndex] = qtyPrefix + amount + qtyTrail;
                const suffix = repeatSuffix(oldRepeats.slice(repeatPrefix.length + repeatDetails[0].length));
                if (suffix === null) return null;
                if (repeatText) lines[repeatsIndex] = repeatPrefix + repeatText + suffix;
                else if (suffix.trim()) lines[repeatsIndex] = suffix.trimStart();
                else lines.splice(repeatsIndex, 1);
                return lines.join('\n');
            }

            function removePRNifNeeded(str) {
                var retval = str;
                if (frm.prn.checked == false) {
                    retval = str.replace(/\bPRN\b[ \t]*/i, "");
                }
                return retval;
            }

            function getPRN(str) {
                var retval = "";
                if (frm.prn.checked) {//is PRN CHECKED?
                    var prnFindRegExp = /\bPRN\b/i;
                    var p = prnFindRegExp.exec(str);
                    if (!p) {//PRN not found
                        retval = "PRN ";
                    }
                }
                return retval;
            }

            function getNoSubs(str) {
                var retval = "";
                if (frm.nosubs.checked) {//is NOSUB CHECKED?
                    var noSubFindRegExp = /\bNo Subs\b/i;
                    var p = noSubFindRegExp.exec(str);
                    if (!p) {//NOSUB not found
                        retval = " No Subs ";
                    }
                }
                return retval;
            }

            function getTakeValue() {
                var retval = "";
                if (frm.take.value != 'Other') {
                    retval = frm.take.value;
                } else {
                    retval = frm.takeOther.value;
                }
                return retval;
            }

            function getDurationValue() {
                var retval = "";
                if (frm.cmbDuration.value == 'Other') {
                    retval = frm.txtDuration.value;
                } else {
                    retval = frm.cmbDuration.value;
                }
                return retval;
            }

            function getDurationUnit() {
                var retval = "";
                switch (frm.durationUnit.value) {
                    case 'D': {
                        retval = "Days";
                        break;
                    }
                    case 'W': {
                        retval = "Weeks";
                        break;
                    }
                    case 'M': {
                        retval = "Months";
                        break;
                    }
                }
                return retval;
            }

            function checkPatientCompliance(pc) {
                if (pc == "Y") {
                    if (frm.patientComplianceY.checked) frm.patientComplianceN.checked = false;
                } else if (pc == "N") {
                    if (frm.patientComplianceN.checked) frm.patientComplianceY.checked = false;
                }
                frm.elements['patientCompliance'].value = frm.patientComplianceY.checked ? 'true'
                    : frm.patientComplianceN.checked ? 'false' : '';
                writeScriptDisplay();
            }

            function writeScriptDisplay() {
                if (frm.customName && frm._rxWrittenPrescription
                        && frm.customName.value !== frm._rxWrittenPrescription.customName) {
                    invalidateQuantitySuggestion();
                    document.getElementById('productChangedNotice').hidden = false;
                }
                // The saved weekly count or multi-step directions cannot be safely reconstructed from single-step controls.
                if (!RxLegacySig.canRedrawDirections(frm)) first = true;

                var disabled = frm.customInstr.checked;

                if (disabled && frm._rxWrittenPrescription) {
                    const previous = frm._rxWrittenPrescription;
                    const current = writtenPrescription();
                    if (Object.keys(current).some(key => key !== 'directions' && current[key] !== previous[key])
                            && frm._rxUnreconciledSpecial == null) {
                        frm._rxUnreconciledSpecial = frm.special.value;
                        frm._rxManuallyEditedSpecial = null;
                    }
                }
                if (!disabled) {
                    if (first == false) {

                        var frm2 = document.forms.frm;

                        if ((Number(frm2.takeMin?.value) > 0) !== (Number(frm2.takeMax?.value) > 0)) {
                            frm._rxUnreconciledSpecial = frm.special.value;
                            addWarning(frm2.takeOther.placeholder);
                            fillWarnings();
                            return;
                        }
                        var preStr = "";

                        if (frm2.brandName) {
                            preStr = (frm2.brandName.value.trim() ? frm2.brandName.value : frm2.genericName?.value || "") + "\n";
                        } else {
                            preStr = frm2.customName.value + "\n";
                        }

                        preStr = preStr + frm2.method.options[frm2.method.selectedIndex].text + " ";

                        if (frm2.take.value != 'Other') {
                            preStr = preStr + frm2.take.value;
                        } else {
                            preStr = preStr + frm2.takeOther.value;
                        }

                        var resolvedUnit = RxLegacySig.resolveAdministrationUnit(frm2.unit);
                        if (!resolvedUnit.ok) {
                            frm._rxUnreconciledSpecial = frm.special.value;
                            if (typeof addWarning === 'function') addWarning("${carlos:forJavaScript(rxMsgRedrawSelectUnit)}");
                            if (typeof fillWarnings === 'function') fillWarnings();
                            return;
                        }
                        var doseUnitText = resolvedUnit.unit;
                        preStr = preStr + " " + doseUnitText;

                        // Keep the allocation when these generated directions are parsed again.
                        const sites = frm2.quantity.dataset?.dispensingSites;
                        let route = frm2.route.options[frm2.route.selectedIndex].text;
                        if (sites === '2') route = 'in each ' + (frm2.quantity.dataset.dispensingPlace || 'eye');
                        else if (sites === '1' && isBothEyes(route) && /^drops?$/i.test(doseUnitText)) {
                            route = 'total for both eyes';
                        }
                        preStr += ' ' + route;

                        preStr = preStr + " " + frm2.frequencyCode.value + " ";

                        if (frm2.prn.checked) {
                            preStr = preStr + "PRN ";
                        }

                        /////////////////////
                        preStr = preStr + "for ";
                        if (frm2.cmbDuration.value == 'Other') {
                            preStr = preStr + frm2.txtDuration.value;
                        } else {
                            preStr = preStr + frm2.cmbDuration.value;
                        }

                        // calculate duration units
                        /*switch(frm2.durationUnit.value){
                            case 'D':{
                                preStr = preStr + " Days";
                                break;
                            }
                            case 'W':{
                                preStr = preStr + " Weeks";
                                break;
                            }
                            case 'M':{
                                preStr = preStr + " Months";
                                break;
                            }
                        }
                       */
                        preStr = preStr + getDurationUnit();

                        if (frm2.quantity.value.trim()) {
                            preStr += "\n" + "${carlos:forJavaScript(msgQtyMitte)}:" + withUnit(frm2.quantity.value.trim(), frm2.unitName.value.trim());
                        }
                        if (frm2.txtRepeat.value.trim()) {
                            preStr += "\n" + "${carlos:forJavaScript(msgRepeats)}:" + frm2.txtRepeat.value;
                        }
                        if (frm2.nosubs.checked) {
                            preStr += (frm2.quantity.value.trim() || frm2.txtRepeat.value.trim() ? " " : "\n") + "No Subs";
                        }

                        preStr = preStr + "\n";
                        frm.special.value = preStr;
                        frm._rxUnreconciledSpecial = null;
                        frm._rxWrittenPrescription = writtenPrescription();
                        first = true;
                    } else {
                        replaceScriptDisplay();
                    }
                    //first = false;
                }
            }

            function addLuCode(codeToAdd) {
                appendPrescriptionText("LU Code: " + codeToAdd);
            }

            function appendPrescriptionText(text) {
                const before = frm.special.value;
                frm.special.value += text;
                if (frm._rxManuallyEditedSpecial === before) frm._rxManuallyEditedSpecial = frm.special.value;
                if (frm._rxManuallyEditedFields?.directions === before) frm._rxManuallyEditedFields.directions = frm.special.value;
            }

            function clearWarning() {
                warningArray = new Array();
            }

            function addWarning(addit) {
                warningArray[warningArray.length] = addit;
            }

            function fillWarnings() {
                //warningDiv
                // warningList

                var warningDiv = document.getElementById("warningDiv");
                var warningList = document.getElementById("warningList");

                while (warningList.hasChildNodes()) {
                    warningList.removeChild(warningList.firstChild);
                }
                for (i = 0; i < warningArray.length; i++) {
                    var newText = document.createTextNode(warningArray[i]);
                    var newNode = document.createElement("li");
                    newNode.appendChild(newText);
                    warningList.appendChild(newNode);
                }

                if (warningArray.length == 0) {
                    warningDiv.style.display = 'None';
                } else {
                    warningDiv.style.display = '';
                }

            }

            function restoreEditorSelect(select, value) {
                select.value = value;
                if (select.value !== value) {
                    select.add(new Option(value, value));
                    select.value = value;
                }
            }

            function refreshSuggestedQuantity(options) {
                var opts = options || {};
                return RxLegacySig.requestQuantityPreview({
                    frm: frm,
                    freqMin: freqMin,
                    freqMax: freqMax,
                    synchronous: opts.synchronous === true,
                    useCached: opts.useCached === true,
                    debounceMs: opts.debounceMs || 0,
                    autoUpdateQuantity: opts.autoUpdateQuantity === true,
                    previewErrorMessage: '${carlos:forJavaScript(rxMsgPreviewError)}',
                    setTimeout: opts.setTimeout,
                    clearTimeout: opts.clearTimeout,
                    CarlosAjax: typeof CarlosAjax !== 'undefined' ? CarlosAjax : null,
                    clearSuggestion: clearUnconfirmedQuantitySuggestion,
                    applySuggestion: function (result, meta) {
                        var noticeEl = document.getElementById('legacyQuantityNotice');
                        if (noticeEl) {
                            if (typeof noticeEl.removeAttribute === 'function') {
                                noticeEl.removeAttribute('role');
                            }
                            if (result && typeof result.quantityNotice === 'string') {
                                noticeEl.textContent = result.quantityNotice;
                            }
                        }
                        setQuantity();
                        if (meta && meta.allowAutoFill && (frm.autoQty.checked || frm._rxUnconfirmedAutoQuantity)) {
                            applyAutomaticQuantity(result.suggestedMaxText ?? result.suggestedMax);
                            if (meta.async) {
                                writeScriptDisplay();
                            }
                        }
                        if (typeof opts.onApplied === 'function') {
                            opts.onApplied(result, meta);
                        }
                    }
                });
            }

            function customQty(quan, debounceMs) {
                frm._rxUnconfirmedAutoQuantity = false;
                if (frm.autoQty) frm.autoQty.checked = false;
                if (typeof RxLegacySig !== 'undefined' && typeof RxLegacySig.markManualQuantityEdit === 'function') {
                    RxLegacySig.markManualQuantityEdit(frm);
                }
                if (quantitySuggestionUnavailable()) {
                    refreshSuggestedQuantity({debounceMs: 0});
                    return;
                }
                refreshSuggestedQuantity({
                    debounceMs: debounceMs || 0,
                    onApplied: function (result) {
                        if (frm.autoQty) {
                            var liveQty = frm.quantity ? frm.quantity.value : quan;
                            frm.autoQty.checked = Boolean(result && result.available
                                && liveQty != null && String(liveQty).trim() !== ''
                                && String(result.suggestedMaxText ?? result.suggestedMax) === String(liveQty).trim());
                        }
                    }
                });
            }

            function pageLoad() {
                frm = document.forms.frm;
                // Rendering an existing prescription must not recalculate its quantity or rewrite
                // its instructions. Dosing controls explicitly invoke calcQty when edited.
                if (frm.quantity && frm.quantity.dataset && frm.quantity.dataset.previewSeeded === 'true') {
                    if (typeof RxLegacySig !== 'undefined' && typeof RxLegacySig.seedInitialPreview === 'function') {
                        RxLegacySig.seedInitialPreview(frm, freqMin, freqMax);
                    }
                    if (typeof setQuantity === 'function') {
                        setQuantity();
                    }
                } else {
                    refreshSuggestedQuantity();
                }
                var txtQty = frm.quantity;
                if (txtQty.restrict) alert("YES");
                txtQty.restrict = "0-9";

                prepareOutsideProvider();
            }

            function prepareOutsideProvider() {
                var checked = frm.outsideProviderName.value.length > 0 || frm.outsideProviderOhip.value.length > 0;
                document.getElementById('ocheck').checked = checked;
                document.getElementById('otext').style.display = checked ? '' : 'none';
            }

            function showHideOutsideProvider() {
                if (document.getElementById('ocheck').checked) {
                    document.getElementById('otext').style.display = '';
                    frm.outsideProviderName.focus();
                } else {
                    frm.outsideProviderName.value = "";
                    frm.outsideProviderOhip.value = "";
                    document.getElementById('otext').style.display = 'none';
                }
            }
        </script>


        <script language="javascript">

            function showpic(picture) {
                if (document.getElementById) { // Netscape 6 and IE 5+

                    var targetElement = document.getElementById(picture);
                    var bal = document.getElementById("Calcs");

                    var offsetTrail = document.getElementById("Calcs");
                    var offsetLeft = 0;
                    var offsetTop = 0;
                    while (offsetTrail) {
                        offsetLeft += offsetTrail.offsetLeft;
                        offsetTop += offsetTrail.offsetTop;
                        offsetTrail = offsetTrail.offsetParent;
                    }
                    if (navigator.userAgent.indexOf("Mac") != -1 &&
                        typeof document.body.leftMargin != "undefined") {
                        offsetLeft += document.body.leftMargin;
                        offsetTop += document.body.topMargin;
                    }

                    targetElement.style.left = offsetLeft + bal.offsetWidth;
                    targetElement.style.top = offsetTop;
                    targetElement.style.visibility = 'visible';
                }
            }

            function hidepic(picture) {
                if (document.getElementById) { // Netscape 6 and IE 5+
                    var targetElement = document.getElementById(picture);
                    targetElement.style.visibility = 'hidden';
                }
            }

            function popperup(vheight, vwidth, varpage, pageName) { //open a new popup window
                hidepic('Layer1');
                var page = varpage;
                windowprops = "height=" + vheight + ",width=" + vwidth + ",status=yes,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=100,left=100";
                var popup = window.open(varpage, pageName, windowprops);
                popup.opener = self;
                popup.focus();
            }

            var resHidden = 0;

            function showUntrustedRes() {
                var list = document.querySelectorAll('div.untrustedResource');

                if (resHidden == 0) {
                    document.getElementById('showUntrustedResWord').textContent = 'hide';
                    list.forEach(function(el) { el.style.display = ''; });
                    resHidden = 1;
                } else {
                    document.getElementById('showUntrustedResWord').textContent = 'show';
                    list.forEach(function(el) { el.style.display = 'none'; });
                    resHidden = 0;
                }
            }




            var resHidden2 = 0;

            function showHiddenRes() {
                var list = document.querySelectorAll('div.hiddenResource');

                if (resHidden2 == 0) {
                    list.forEach(function(el) { el.style.display = ''; });
                    resHidden2 = 1;
                    document.getElementById('showHiddenResWord').textContent = 'hide';
                } else {
                    document.getElementById('showHiddenResWord').textContent = 'show';
                    list.forEach(function(el) { el.style.display = 'none'; });
                    resHidden2 = 0;
                }
            }
        </script>

        <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>


        <style>
            .link-button { background: none; border: 0; color: var(--bs-link-color, #0000EE); cursor: pointer; font: inherit; padding: 0; text-decoration: underline; }
        </style>
    </head>
    <body topmargin="0" leftmargin="0" vlink="#0000FF"
          onload="javascript:pageLoad();">
    <form id="addFavoriteWriteScriptForm" method="post" action="<%= request.getContextPath() %>/rx/addFavoriteWriteScript" style="display:none">
        <input type="hidden" name="randomId" value=""/>
        <input type="hidden" name="favoriteName" value=""/>
        <%-- The staged card is looked up in this window's patient's stash only (#3875). --%>
        <input type="hidden" name="demographicNo" value="<%= bean.getDemographicNo() %>"/>
    </form>

    <form id="RxStashForm" name="RxStashForm" action="${pageContext.request.contextPath}/rx/stash" method="post" style="display:none">
        <input type="hidden" name="action" value=""/>
        <input type="hidden" name="demographicNo" value="<%= bean.getDemographicNo() %>"/>
        <input type="hidden" name="randomId"/>
        <input type="hidden" name="draftRevision"/>
    </form>

    <% for (RxPrescriptionData.Prescription pendingCard : bean.getStash()) { if (pendingCard.getPendingSubmission() != null) { %>
    <p role="alert"><fmt:message key="oscarRx.pendingSubmission"/></p>
    <% break; } } %>
    <form action="${pageContext.request.contextPath}/rx/writeScript" method="post" id="frm" name="frm" data-qty-label="${carlos:forHtmlAttribute(msgQtyMitte)}" data-repeats-label="${carlos:forHtmlAttribute(msgRepeats)}">

    <input type="hidden" name="action" id="action"/>

    <%-- Printing persists the entire displayed stash; bind every card version, not only the editor. --%>
    <% for (RxPrescriptionData.Prescription draftCard : bean.getStash()) { %>
    <input type="hidden" name="draftRevision_<%= draftCard.getRandomId() %>" value="<carlos:encode value='<%= draftCard.getDraftRevision() %>' context="htmlAttribute"/>"/>
    <input type="hidden" name="calculationAck_<%= draftCard.getRandomId() %>" value="<%= draftCard.getCalculationSequence() %>"/>
    <% } %>

    <%


        // define current form
        RxWriteScriptForm thisForm = (RxWriteScriptForm) request.getAttribute("RxWriteScriptForm");
        RxPrescriptionData.Prescription stagedDose = null;
        ParsedSig stagedDirections = null;
        LegacySigPreviewService.LegacyEditorView legacyView = LegacySigPreviewService.legacyEditorView(null, null, request);

        if (thisForm == null) {
            thisForm = new RxWriteScriptForm();
            request.setAttribute("RxWriteScriptForm", thisForm);
        }

        if (thisForm != null) {
            if (bean.getStashIndex() > -1) { //new way
                RxPrescriptionData.Prescription rx = bean.getStashItem(bean.getStashIndex());
                stagedDose = rx;
                stagedDirections = RxUtil.readStoredDirections(rx);
                legacyView = LegacySigPreviewService.legacyEditorView(rx, stagedDirections, request);
    %>
    <%-- Bind this editor to the displayed card, including when another window moves the cursor. --%>
    <input type="hidden" name="randomId" value="<%= rx.getRandomId() %>"/>
    <input type="hidden" name="draftRevision" value="<carlos:encode value='<%= rx.getDraftRevision() %>' context="htmlAttribute"/>"/>
    <%
                RxDrugData drugData = new RxDrugData();
                thisForm.setDemographicNo(bean.getDemographicNo());
                thisForm.setRxDate(RxUtil.DateToString(rx.getRxDate(), "yyyy-MM-dd"));
                thisForm.setEndDate(RxUtil.DateToString(rx.getEndDate(), "yyyy-MM-dd"));
                thisForm.setWrittenDate(RxUtil.DateToString(rx.getWrittenDate(), "yyyy-MM-dd"));
                if (thisForm.getWrittenDate().length() == 0)
                    thisForm.setWrittenDate(RxUtil.DateToString(RxUtil.Today(), "yyyy-MM-dd"));


                isCustom = rx.usesCustomNameEditor();
                if (!isCustom) {
                    thisForm.setGenericName(rx.getGenericName());
                    thisForm.setBrandName(rx.getBrandName());
                    thisForm.setGCN_SEQNO(rx.getGCN_SEQNO());
                    thisForm.setCustomName("");
                } else {
                    thisForm.setGenericName("");
                    thisForm.setBrandName("");
                    thisForm.setGCN_SEQNO("0");
                    thisForm.setCustomName(rx.getCustomName());
                }

                quan = java.util.Objects.toString(rx.getRecordedQuantity(), "");
                thisForm.setTakeMin(rx.getTakeMinString());
                thisForm.setTakeMax(rx.getTakeMaxString());
                thisForm.setFrequencyCode(rx.getFrequencyCode());
                thisForm.setDuration(rx.getDuration());
                thisForm.setDurationUnit(rx.getDurationUnit());
                thisForm.setQuantity(quan);

                thisForm.setDosage(rx.getDosage());
                recordedRepeat = rx.getRecordedRepeat();
                thisForm.setRepeat(rx.getRepeat());
                thisForm.setLastRefillDate(RxUtil.DateToString(rx.getLastRefillDate(), "yyyy-MM-dd"));
                if (isEmpty(thisForm.getLastRefillDate())) thisForm.setLastRefillDate("yyyy-mm-dd");
                thisForm.setNosubs(rx.getNosubs());
                thisForm.setPrn(rx.getPrn());

                if (rx.getSpecial() == null || rx.getSpecial().length() < 6)
                    MiscUtils.getLogger().warn("The drug instructions passed to the display were blank or truncated");

                thisForm.setSpecial(rx.getSpecial());
                thisForm.setLongTerm(rx.getLongTerm());
                thisForm.setPastMed(rx.getPastMed());
                thisForm.setShortTerm(rx.getShortTerm());
                thisForm.setDispenseInternal(rx.getDispenseInternal());
                thisForm.setPatientCompliance(rx.getPatientCompliance());
                thisForm.setAtcCode(rx.getAtcCode());
                thisForm.setRegionalIdentifier(rx.getRegionalIdentifier());
                thisForm.setUnit(rx.getUnit());
                thisForm.setUnitName(rx.getUnitName());
                thisForm.setMethod(rx.getMethod());
                thisForm.setRoute(rx.getRoute());
                thisForm.setCustomInstr(rx.getCustomInstr());
                thisForm.setOutsideProviderName(rx.getOutsideProviderName());
                thisForm.setOutsideProviderOhip(rx.getOutsideProviderOhip());

                atcCode = rx.getAtcCode();
            } else {
                isCustom = org.apache.commons.lang3.StringUtils.isAllBlank(thisForm.getBrandName(), thisForm.getGenericName());
            }
        }
    %>
    <% regionalIdentifier = thisForm.getRegionalIdentifier(); %>
    <%

        // set patient info
        RxPatientData.Patient patient = RxPatientData.getPatient(loggedInInfo, thisForm.getDemographicNo());

        RxDrugData drug = new RxDrugData();

        java.util.ArrayList brands = null;
        java.util.ArrayList forms = null;
        java.util.ArrayList routes = null;
        java.util.Hashtable dosage = null;
        try {
            specialStringLen = thisForm.getSpecial().length();
        } catch (Exception strLenEx) {
            specialStringLen = 0;
        }
        String compString = null;

        Vector comps = (Vector) request.getAttribute("components");
        if (comps != null) {
            compString = new String();
            for (int c = 0; c < comps.size(); c++) {
                RxDrugData.DrugMonograph.DrugComponent dc = (RxDrugData.DrugMonograph.DrugComponent) comps.get(c);
                compString = compString + dc.name + " " + dc.strength + " " + dc.unit + "\n";
            }
        }

        RxCodesData codesData = new RxCodesData();

// create freq list
        RxCodesData.FrequencyCode[] freq = codesData.getFrequencyCodes();

// create special instructions list
        String[] spec = codesData.getSpecialInstructions();

        int i;
        String initialDailyMin = "";
        String initialDailyMax = "";
        String currentFreqCode = org.apache.commons.lang3.StringUtils.trimToEmpty(thisForm.getFrequencyCode());
        for (i = 0; i < freq.length; i++) {
            if (currentFreqCode.equals(freq[i].getFreqCode())) {
                initialDailyMin = org.apache.commons.lang3.StringUtils.defaultString(freq[i].getDailyMin());
                initialDailyMax = org.apache.commons.lang3.StringUtils.defaultString(freq[i].getDailyMax());
                break;
            }
        }
        LegacySigPreviewService.LegacyQuantityPreview initialPreview = LegacySigPreviewService.initialLegacyPreview(
                stagedDose,
                new LegacySigPreviewService.InitialPreviewInput(
                        thisForm.getTakeMin(),
                        thisForm.getTakeMax(),
                        thisForm.getFrequencyCode(),
                        initialDailyMin,
                        initialDailyMax,
                        thisForm.getDuration(),
                        thisForm.getDurationUnit(),
                        thisForm.getUnit(),
                        thisForm.getUnitName(),
                        quan),
                request);
        boolean initialAutoQty = initialPreview.available()
                && !isEmpty(quan)
                && initialPreview.suggestedMaxText().equals(quan.trim());
    %>

    <script language=javascript>
        freqMin = new Array(<%= freq.length%>);
        freqMax = new Array(<%= freq.length%>);

        <%for(i=0;i<freq.length;i++){%>
        freqMin[<%=i%>] = <%= freq[i].getDailyMin()%>;
        freqMax[<%=i%>] = <%= freq[i].getDailyMax()%>;
        <%}%>
    </script>

    <%-- Carries the window's patient: the per-patient Rx bean is resolved from it, and a save that
         does not name its patient is refused (#3875). --%>
    <input type="hidden" name="demographicNo" id="demographicNo" value="<%= bean.getDemographicNo() %>"/>
    <input type="hidden" name="dispenseInternal" value="<%= thisForm.getDispenseInternal() %>"/>
    <input type="hidden" name="shortTerm" value="<%= thisForm.getShortTerm() %>"/>
    <input type="hidden" name="patientCompliance" value="<%= thisForm.getPatientCompliance() == null ? "" : thisForm.getPatientCompliance().toString() %>"/>
    <input type="hidden" name="GCN_SEQNO" id="GCN_SEQNO" value="<carlos:encode value='<%= thisForm.getGCN_SEQNO() %>' context="htmlAttribute"/>"/>
    <input type="hidden" name="atcCode" id="atcCode" value="<carlos:encode value='<%= thisForm.getAtcCode() %>' context="htmlAttribute"/>"/>
    <input type="hidden" name="regionalIdentifier" id="regionalIdentifier" value="<carlos:encode value='<%= thisForm.getRegionalIdentifier() %>' context="htmlAttribute"/>"/>
    <input type="hidden" name="dosage" id="dosage" value="<carlos:encode value='<%= thisForm.getDosage() %>' context="htmlAttribute"/>"/>


    <table border="0" cellpadding="0" cellspacing="0" <% /*style="border-collapse: collapse"*/%> bordercolor="#111111"
           width="100%" height="100%">
        <%@ include file="TopLinks.jsp" %><!-- Row One included here-->
        <tr>
            <%@ include file="SideLinksNoEditFavorites.jsp" %><!-- <td></td>Side Bar File --->
            <td width="100%" style="border-left: 2px solid #A9A9A9; " height="100%" valign="top">
                <table cellpadding="0" cellspacing="2" style="border-collapse: collapse" bordercolor="#111111"
                       width="100%" height="100%">
                    <tr>
                        <td width="0%" valign="top">
                            <div class="DivCCBreadCrumbs">
                                <a href="<%= request.getContextPath() %>/rx/searchDrug?demographicNo=<%= bean.getDemographicNo() %>"> <fmt:message key="SearchDrug.title"/></a> >
                                <fmt:message key="ChooseDrug.title"/> >
                                <b><fmt:message key="WriteScript.title"/></b>
                            </div>
                        </td>
                    </tr>
                    <!----Start new rows here-->

                    <tr>
                        <td>
                            <div class="DivContentTitle"><fmt:message key="WriteScript.title"/></div>
                        </td>
                    </tr>

                    <tr>
                        <td>
                            <div class="DivContentSectionHead"><fmt:message key="WriteScript.section2Title"/>
                                for <carlos:encode value='<%= patient.getFirstName() %>' context="html"/> <carlos:encode value='<%= patient.getSurname() %>' context="html"/>
                            </div>
                        </td>
                    </tr>


                    <tr>
                        <td>
                            <table border=1 style="border: 1px solid #A9A9A9; ">

                                <% if (!isCustom) { %>
                                <tr>
                                    <td colspan=2>
                                        <fmt:message key="WriteScript.genericNameText"/>:
                                    </td>
                                    <td colspan=2>
                                        <input type="hidden" name="genericName" id="genericName" value="<carlos:encode value='<%= thisForm.getGenericName() %>' context="htmlAttribute"/>"/>
                                        <b><carlos:encode value="<%= thisForm.getGenericName() %>" context="html"/>
                                        </b>
                                        <%if (compString != null) {%>
                                        <a href="javascript: function myFunction() {return false; }"
                                           title="<carlos:encode value='<%= compString %>' context="htmlAttribute"/>"><fmt:message key="WriteScript.msgComponents"/></a>
                                        <%}%>
                                    </td>
                                    <td valign=top rowspan=9>
                                        <select size=20 name="selSpecial" ondblclick="javascript:cmdSpecial_click();">
                                            <%for (i = 0; i < spec.length; i++) {%>
                                            <option value="<carlos:encode value='<%= spec[i] %>' context="htmlAttribute"/>">
                                                <carlos:encode value='<%= spec[i] %>' context="html"/>
                                            </option>
                                            <%}%>
                                        </select>
                                    </td>
                                </tr>

                                <tr>
                                    <td colspan=2>
                                        <fmt:message key="WriteScript.brandNameText"/>:
                                    </td>
                                    <td colspan=2>
                                        <input type="hidden" name="brandName" id="brandName" value="<carlos:encode value='<%= thisForm.getBrandName() %>' context="htmlAttribute"/>"/>
                                        <b title="<carlos:encode value='<%= thisForm.getRegionalIdentifier() %>' context="htmlAttribute"/>"><carlos:encode value="<%= thisForm.getBrandName() %>" context="html"/>
                                        </b>
                                        <oscar:oscarPropertiesCheck property="SHOW_ODB_LINK" value="yes">
                                            <a href="javascript: function myFunction() {return false; }"
                                               onclick="javascript:popup(725,690,'http://216.176.50.202/formulary/SearchServlet?sort=genericName&section=1&pcg=%25&manufacturerID=%25&keywords=<carlos:encode value='<%= regionalIdentifier %>' context="uriComponent"/>&searchType=drugID&Search=Search&phrase=exact','ODBInfo')">ODB
                                                info</a>
                                        </oscar:oscarPropertiesCheck>
                                    </td>
                                    <!--<td >
                                        &nbsp;
                                    </td>-->
                                </tr>


                                <% } else { /* Custom Drug Entry */%>

                                <tr>
                                    <td colspan=2 valign="top">Custom Drug:</td>
                                    <td colspan=2><textarea name="customName" cols="50"
                                                                 rows="3"
                                                            onchange="javascript:writeScriptDisplay();"><carlos:encode value='<%= thisForm.getCustomName() %>' context="html"/></textarea>
                                        <output id="productChangedNotice" hidden><fmt:message key="WriteScript.quantityNotice.productChanged"/></output>
                                    </td>
                                    <td valign=top rowspan=8>
                                        <div style="z-index: 0;"><select size=20 name="selSpecial"
                                                                         ondblclick="javascript:cmdSpecial_click();">
                                            <%for (i = 0; i < spec.length; i++) {%>
                                            <option value="<carlos:encode value='<%= spec[i] %>' context="htmlAttribute"/>"><carlos:encode value='<%= spec[i] %>' context="html"/>
                                            </option>
                                            <%}%>
                                        </select></div>
                                    </td>
                                </tr>

                                <% } /* Custom */ %>

                                <tr>
                                    <td colspan=2><label for="rxDate"><fmt:message key="WriteScript.startDate"/></label>:</td>
                                    <td colspan=2><input type="text" name="rxDate" id="rxDate"  value="<carlos:encode value='<%= thisForm.getRxDate() %>' context="htmlAttribute"/>"/></td>
                                    <!--<td >
                                          &nbsp;
                                        </td>-->
                                </tr>


                                <% if (stagedDose != null && stagedDose.isFavoriteEndDateRequired()) { %>
                                <tr>
                                    <td colspan=2><label for="endDate"><fmt:message key="WriteScript.endDate"/></label>:</td>
                                    <td colspan=2><input type="date" id="endDate" name="endDate" required
                                            data-staged-quantity="<carlos:encode value='<%= DoseText.ofNumericText(stagedDose.getQuantity()) %>' context="htmlAttribute"/>"
                                            aria-describedby="favoriteEndHelp" value="<carlos:encode value='<%= RxUtil.DateToString(stagedDose.getAuthoredFavoriteEndDate(), "yyyy-MM-dd") %>' context="htmlAttribute"/>"/>
                                        <span id="favoriteEndHelp"><fmt:message key="WriteScript.favoriteCourseEndDate"/></span>
                                    </td>
                                </tr>
                                <% } %>
                                <tr>
                                    <td colspan=2><label class="rx-visually-hidden" for="legacyDoseMethod"><fmt:message key="WriteScript.method"/></label>
                                        <select id="legacyDoseMethod" name="method"
                                                               style="width:90px" onchange="calcQty();">
                                        <option value="Take">Take</option>
                                        <option value="Apply">Apply</option>
                                        <option value="Rub well in">Rub well in</option>
                                        <option value=""></option>
                                    </select></td>
                                    <td colspan=2><label class="rx-visually-hidden" for="legacyDoseAmount"><fmt:message key="WriteScript.amount"/></label>
                                        <select id="legacyDoseAmount" name="take" style="width: 72px"
                                                          onChange="javascript:takeChg();">
                                        <option value="1/4">1/4</option>
                                        <option value="1/2">1/2</option>
                                        <option value="1">1</option>
                                        <option value="1-2">1-2</option>
                                        <option value="1-3">1-3</option>
                                        <option value="2">2</option>
                                        <option value="2-3">2-3</option>
                                        <option value="3">3</option>
                                        <option value="3-4">3-4</option>
                                        <option value="4">4</option>
                                        <option value="5">5</option>
                                        <option value="6">6</option>
                                        <option value="7">7</option>
                                        <option value="8">8</option>
                                        <option value="9">9</option>
                                        <option value="Other">Other</option>
                                    </select>
                                            <fmt:message var="minimumOnly" key="colcamex.formBPMH.review.minimumOnly"><fmt:param value="<%= thisForm.getTakeMin() %>"/></fmt:message>
                                            <fmt:message var="maximumOnly" key="colcamex.formBPMH.review.maximumOnly"><fmt:param value="<%= thisForm.getTakeMax() %>"/></fmt:message>
                                        <label for="legacyCustomDose" hidden><fmt:message key="WriteScript.customDose"/>
                                            <input type="text" id="legacyCustomDose" name="takeOther" size="5"
                                                   data-minimum-only="${carlos:forHtmlAttribute(minimumOnly)}" data-maximum-only="${carlos:forHtmlAttribute(maximumOnly)}" onInput="takeChg(180);"/>
                                        </label>
                                        <label class="rx-visually-hidden" for="legacyDoseUnit"><fmt:message key="WriteScript.doseUnit"/></label>
                                        <select id="legacyDoseUnit" name="unit" style="width:80px" onchange="if (this.dataset) this.dataset.userSelected = 'true'; calcQty();"
                                                data-user-selected="false"
                                                data-drug-form="<carlos:encode value='<%= stagedDose != null ? org.apache.commons.lang3.StringUtils.defaultString(stagedDose.getDrugForm()) : "" %>' context="htmlAttribute"/>"
                                                data-strength-unit="<carlos:encode value='<%= org.apache.commons.lang3.StringUtils.defaultString(thisForm.getUnit()) %>' context="htmlAttribute"/>"
                                                data-administration-unit="<carlos:encode value='<%= legacyView.administrationUnit() %>' context="htmlAttribute"/>">
                                        <option value="tab">Tabs</option>
                                        <option value="mL">mL</option>
                                        <option value="sqrt">Squirts</option>
                                        <option value="gm">gm</option>
                                        <option value="mg">mg</option>
                                        <option value="micg">µg</option>
                                        <option value="drop">Drops</option>
                                        <option value="patc">Patch</option>
                                        <option value="puff">Puffs</option>
                                        <option value="units">Units</option>
                                        <option value="units">Inhalations</option>
                                        <option value=""></option>
                                    </select> <label class="rx-visually-hidden" for="legacyDoseRoute"><fmt:message key="WriteScript.route"/></label>
                                        <select id="legacyDoseRoute" name="route" style="width:80px"
                                                                onchange="calcQty();">
                                        <option value="PO">PO</option>
                                        <option value="SL">SL</option>
                                        <option value="IM">IM</option>
                                        <option value="SC">SC</option>
                                        <option value="TOP">TOP.</option>
                                        <option value="INH">INH</option>
                                        <option value="SUPP">SUPP</option>
                                        <option value="O.D.">O.D.</option>
                                        <option value="O.S.">O.S.</option>
                                        <option value="O.U.">O.U.</option>

                                        <option value=""></option>
                                    </select> <label class="rx-visually-hidden" for="legacyDoseFrequency"><fmt:message key="WriteScript.frequency"/></label>
                                        <select id="legacyDoseFrequency" name="frequencyCode" style="width:80px"
                                                                onchange="javascript:changeDuration();calcQty();">
                                        <%for (i = 0; i < freq.length; i++) {%>
                                        <option value="<carlos:encode value='<%= freq[i].getFreqCode() %>' context="htmlAttribute"/>"
                                                data-daily-min="<carlos:encode value='<%= freq[i].getDailyMin() %>' context="htmlAttribute"/>"
                                                data-daily-max="<carlos:encode value='<%= freq[i].getDailyMax() %>' context="htmlAttribute"/>">
                                            <carlos:encode value='<%= freq[i].getFreqCode() %>' context="html"/>
                                        </option>
                                        <%}%>
                                    </select> <input type="hidden" name="takeMin" id="takeMin" value="<carlos:encode value='<%= thisForm.getTakeMin() %>' context="htmlAttribute"/>"
                                            data-recorded-dose="<carlos:encode value='<%= thisForm.getTakeMin() %>' context="htmlAttribute"/>"
                                            data-exact-dose="<carlos:encode value='<%= stagedDose == null ? null : stagedDose.getExactTakeMin() %>' context="htmlAttribute"/>"/>
                                        <input type="hidden" name="takeMax" id="takeMax" value="<carlos:encode value='<%= thisForm.getTakeMax() %>' context="htmlAttribute"/>"
                                            data-recorded-dose="<carlos:encode value='<%= thisForm.getTakeMax() %>' context="htmlAttribute"/>"
                                            data-exact-dose="<carlos:encode value='<%= stagedDose == null ? null : stagedDose.getExactTakeMax() %>' context="htmlAttribute"/>"/>
                                        <script language=javascript>
                                            var frm = document.forms.frm;


                                            const minimum = Number(frm.takeMin.value) > 0;
                                            const maximum = Number(frm.takeMax.value) > 0;
                                            if (minimum && maximum) {
                                                frm.takeOther.value = Number(frm.takeMin.value) === Number(frm.takeMax.value)
                                                    ? frm.takeMin.value : frm.takeMin.value + '-' + frm.takeMax.value;
                                            } else {
                                                frm.takeOther.value = '';
                                                if (minimum || maximum) {
                                                    frm.takeOther.placeholder = frm.takeOther.dataset[minimum ? 'minimumOnly' : 'maximumOnly'];
                                                }
                                            }

                                            if (frm.takeOther.value == '0.5') {
                                                frm.takeOther.value = '1/2';
                                            }

                                            if (frm.takeOther.value == '0.25') {
                                                frm.takeOther.value = '1/4';
                                            }
                                            frm.take.value = frm.takeOther.value;
                                            if (!frm.takeOther.value || frm.take.value != frm.takeOther.value) {
                                                frm.take.value = 'Other';
                                                frm.takeOther.parentElement.hidden = false;
                                            }
                                        </script>
                                        <label for="prn"><fmt:message key="WriteScript.prn"/></label>
                                        <input type="checkbox" id="prn" name="prn" value="true" <%= thisForm.getPrn() ? "checked" : "" %> onchange="javascript:writeScriptDisplay();"/>
                                    </td>
                                    <!--<td>
                                            &nbsp;
                                        </td>-->
                                </tr>


                                <tr>
                                    <td colspan=2><label id="legacyDurationLabel" for="cmbDuration"><fmt:message key="WriteScript.msgFor"/></label>:</td>
                                    <td colspan=2><select name="cmbDuration" id="cmbDuration" aria-describedby="durationError" style="width: 72px"
                                                          onChange="javascript:calcQty();">
                                        <%for (i = 1; i < 15; i++) {%>
                                        <option value="<%= i%>"><%= i%>
                                        </option>
                                        <%}%>
                                        <option value="30">30</option>
                                        <option value="60">60</option>
                                        <option value="90">90</option>
                                        <option value="Other">Other</option>
                                    </select> <input type=text name="txtDuration" aria-labelledby="legacyDurationLabel" aria-describedby="durationError" size="4"
                                                     onchange="javascript:calcQty();" style="display: none"/>
                                        <select
                                                name="durationUnit" style="width:80px"
                                                onchange="javascript:calcQty();">
                                            <% if (stagedDose != null && stagedDose.isFavoriteCourse() && isEmpty(stagedDose.getDurationUnit())) { %>
                                            <option value="" selected></option>
                                            <% } %>
                                            <option value="D"><fmt:message key="WriteScript.msgDays"/></option>
                                            <option value="W"><fmt:message key="WriteScript.msgWeeks"/></option>
                                            <option value="M"><fmt:message key="WriteScript.msgMonths"/></option>
                                        </select> <input type="hidden" name="duration" id="duration"
                                                <% if (stagedDose != null && stagedDose.isFavoriteCourse()) { %>
                                                data-favorite-duration="<carlos:encode value='<%= stagedDose.getDuration() %>' context="htmlAttribute"/>"
                                                data-favorite-unit="<carlos:encode value='<%= stagedDose.getDurationUnit() %>' context="htmlAttribute"/>"
                                                <% } %>
                                                value="<carlos:encode value='<%= thisForm.getDuration() %>' context="htmlAttribute"/>"/>
                                        <span id="durationError" role="alert" hidden><fmt:message key="WriteScript.invalidCourseDuration"/></span>
                                        <script language=javascript>
                                            frm.txtDuration.value = frm.duration.value;

                                            frm.cmbDuration.value = frm.txtDuration.value;
                                            if (frm.cmbDuration.value != frm.txtDuration.value) {
                                                frm.cmbDuration.value = 'Other';
                                                frm.txtDuration.style.display = '';
                                            }
                                        </script>
                                    </td>
                                    <!--<td>
                                        &nbsp;
                                        </td>-->
                                </tr>

                                <tr>
                                    <td colspan=2><label for="legacyQuantity"><fmt:message key="WriteScript.quantity"/></label>: <label>auto<input type="checkbox"
                                                                                                         name="autoQty" <% if (initialAutoQty) { %>checked<% } %>/></label>
                                    </td>
                                    <td colspan="2" style="width:65%"><input type="text" name="quantity" id="legacyQuantity" aria-describedby="quantityError legacyQuantityNotice"
                                                                       size="8"
                                                                       data-preview-seeded="true"
                                                                       data-dispensing-sites="<carlos:encode value='<%= Integer.toString(stagedDirections == null ? 1 : stagedDirections.suggestionSites()) %>' context="htmlAttribute"/>"
                                                                       data-calendar-dependent="<carlos:encode value='<%= Boolean.toString(stagedDirections != null && stagedDirections.calendarDependent()) %>' context="htmlAttribute"/>"
                                                                       data-can-redraw="<carlos:encode value='<%= Boolean.toString(legacyView.canRedrawFromFields()) %>' context="htmlAttribute"/>"
                                                                       data-dispensing-place="<carlos:encode value='<%= stagedDirections == null ? "" : stagedDirections.pairedPlace() %>' context="htmlAttribute"/>"
                                                                       onchange="javascript:if( chkQty(this.value) ) {writeScriptDisplay(); customQty(this.value, 0);}"
                                                                       oninput="customQty(this.value, 180);" value="<carlos:encode value='<%= thisForm.getQuantity() %>' context="htmlAttribute"/>"/> <input
                                            type=button
                                            name="applySuggestedQuantity" value="<<" onclick="javascript:useQtyMax();"/>
                                        (<fmt:message key="WriteScript.msgCalculated"/>:&nbsp;<span id="lblSugQty"
                                                                                                     style="font-weight: bold"></span>&nbsp;
                                        )&nbsp;<label class="rx-visually-hidden" for="legacyDispensingUnit"><fmt:message key="WriteScript.dispensingUnit"/></label>
                                        <input type="text" name="unitName" id="legacyDispensingUnit" size="5" oninput="refreshSuggestedQuantity({debounceMs: 180});"
                                                          onchange="javascript:writeScriptDisplay();" value="<carlos:encode value='<%= thisForm.getUnitName() %>' context="htmlAttribute"/>"/> <input
                                                type=hidden name="sugQtyMin" value="<carlos:encode value='<%= initialPreview.available() ? initialPreview.suggestedMinText() : "" %>' context="htmlAttribute"/>"/> <input type=hidden
                                                                                      name="sugQtyMax" value="<carlos:encode value='<%= initialPreview.available() ? initialPreview.suggestedMaxText() : "" %>' context="htmlAttribute"/>"/>
                                        <span id="quantityError" role="alert" hidden><fmt:message key="WriteScript.msgQuantity"/></span>
                                        <output id="legacyQuantityNotice" data-preview-error="${carlos:forHtmlAttribute(rxMsgPreviewError)}"><carlos:encode value='<%= initialPreview.quantityNotice() %>'/></output>
                                        <script language="javascript">
                                            function setQuantity() {
                                                var path = "${carlos:forJavaScript(ctx)}";
                                                oscarLog("here1");
                                                oscarLog("path in setQuantity" + path);
                                                var sugQtyLbl = document.getElementById('lblSugQty');
                                                while (sugQtyLbl.hasChildNodes()) {
                                                    sugQtyLbl.removeChild(sugQtyLbl.firstChild);
                                                }
                                                frm.applySuggestedQuantity.disabled = frm.sugQtyMax.value === '';
                                                frm.autoQty.disabled = frm.applySuggestedQuantity.disabled;
                                                var newSugQty = frm.sugQtyMin.value;
                                                if (frm.sugQtyMin.value != frm.sugQtyMax.value) {
                                                    newSugQty = frm.sugQtyMin.value + ' - ' + frm.sugQtyMax.value;
                                                }
                                                sugQtyLbl.appendChild(document.createTextNode(newSugQty));
                                            }

                                            setQuantity();
                                        </script>
                                    </td>
                                    <!--<td>
                                            &nbsp;
                                        </td>-->
                                </tr>

                                <tr>
                                    <td colspan=2><fmt:message key="WriteScript.msgRepeats"/>:</td>
                                    <td colspan=2><select name="cmbRepeat" style="width: 72px"
                                                          onChange="javascript:calcQty();">
                                        <% if (recordedRepeat == null) { %><option value=""></option><% } %>
                                        <%for (i = 0; i < 9; i++) {%>
                                        <option value="<%= i%>"><%= i%>
                                        </option>
                                        <%}%>
                                        <option value="Other"><fmt:message key="WriteScript.msgOther"/></option>
                                    </select> <input type=text name="txtRepeat" size="5"
                                                     onchange="calcQty();" style="display: none"/>
                                        <input type="hidden" name="repeat" id="repeat" value="<carlos:encode value='<%= java.util.Objects.toString(recordedRepeat, "") %>' context="htmlAttribute"/>"/>
                                        <script language=javascript>
                                            frm.txtRepeat.value = frm.repeat.value;

                                            frm.cmbRepeat.value = frm.txtRepeat.value;
                                            if (frm.cmbRepeat.value != frm.txtRepeat.value) {
                                                frm.cmbRepeat.value = 'Other';
                                                frm.txtRepeat.style.display = '';
                                            }
                                        </script>
                                        &nbsp;
                                        <label for="nosubs"><fmt:message key="WriteScript.noSubs"/></label>:
                                        <input type="checkbox" id="nosubs" name="nosubs" value="true" <%= thisForm.getNosubs() ? "checked" : "" %> onchange="javascript:writeScriptDisplay();"/>
                                        &nbsp;
                                        <label for="lastRefillDate"><fmt:message key="WriteScript.msgLastRefillDate"/></label>:
                                        <input type="text" id="lastRefillDate" name="lastRefillDate" onfocus="javascript:lastRefillDate.value='';" value="<carlos:encode value='<%= thisForm.getLastRefillDate() %>' context="htmlAttribute"/>"/>
                                    </td>
                                </tr>
                                <tr>
                                    <td colspan=4>
                                        <label for="longTermFlag"><fmt:message key="WriteScript.msgLongTermMedication"/></label>:
                                        <input type="hidden" name="longTerm" value="<%= thisForm.getLongTerm() == null ? "" : thisForm.getLongTerm().toString() %>"/>
                                        <input type="checkbox" id="longTermFlag" name="longTermFlag" <%= Boolean.TRUE.equals(thisForm.getLongTerm()) ? "checked" : "" %> onchange="frm.elements['longTerm'].value = this.checked; writeScriptDisplay();"/>&nbsp;&nbsp;
                                        <label for="pastMedFlag"><fmt:message key="WriteScript.msgPastMedication"/></label>:
                                        <input type="hidden" name="pastMed" value="<%= thisForm.getPastMed() == null ? "" : thisForm.getPastMed().toString() %>"/>
                                        <input type="checkbox" id="pastMedFlag" name="pastMedFlag" <%= Boolean.TRUE.equals(thisForm.getPastMed()) ? "checked" : "" %> onchange="frm.elements['pastMed'].value = this.checked; writeScriptDisplay();"/>&nbsp;&nbsp;
                                        <span id="patientComplianceLabel"><fmt:message key="WriteScript.msgPatientCompliance"/>:</span>
                                        <label for="patientComplianceY"><fmt:message key="WriteScript.msgYes"/></label>
                                        <input type="checkbox" aria-describedby="patientComplianceLabel" id="patientComplianceY" name="patientComplianceY" <%= Boolean.TRUE.equals(thisForm.getPatientCompliance()) ? "checked" : "" %> onchange="javascript:checkPatientCompliance('Y');"/>
                                        <label for="patientComplianceN"><fmt:message key="WriteScript.msgNo"/></label>
                                        <input type="checkbox" aria-describedby="patientComplianceLabel" id="patientComplianceN" name="patientComplianceN" <%= Boolean.FALSE.equals(thisForm.getPatientCompliance()) ? "checked" : "" %> onchange="javascript:checkPatientCompliance('N');"/>
                                    </td>
                                </tr>
                                <tr>
                                    <td colspan=4>
                                        <label for="special"><fmt:message key="WriteScript.special"/>:</label> &nbsp; &nbsp; &nbsp; &nbsp;
                                        <input type="checkbox" id="customInstr" name="customInstr" value="true" <%= thisForm.getCustomInstr() ? "checked" : "" %>/><label for="customInstr"><fmt:message key="WriteScript.msgCustomInstructions"/></label>
                                        <script language=javascript>
                                            function cmdSpecial_click() {
                                                var frm = document.forms.frm;
                                                if (frm.selSpecial.selectedIndex > -1) {
                                                    var s = frm.selSpecial.value;

                                                    appendPrescriptionText(s + '\n');
                                                    invalidateQuantitySuggestion();
                                                }
                                            }
                                        </script>

                                        <table width=100% border=1>
                                            <tr>
                                                <td class="align-top"><textarea id="special" name="special" cols="50" oninput="recordManualPrescriptionText(this);"
                                                                         rows="5"><carlos:encode value='<%= thisForm.getSpecial() %>' context="html"/></textarea> <input type=button value="RD"
                                                                                                title="Redraw"
                                                                                                onclick="javascript:first = false; clearWarning(); writeScriptDisplay(); fillWarnings();"/>
                                                    <div id="warningDiv" style="display: none;">
                                                        <ul id="warningList">
                                                            <li><fmt:message key="WriteScript.msgWarning"/></li>
                                                        </ul>
                                                    </div>
                                                    <oscar:oscarPropertiesCheck property="billregion" value="ON">
                                                        <a target="_new"
                                                           href="https://www.healthinfo.moh.gov.on.ca/formulary/SearchServlet?searchType=drugID&keywords=<carlos:encode value='<%= regionalIdentifier %>' context="uriComponent"/>">ODB
                                                            lookup</a>
                                                        <%
                                                            ArrayList<LimitedUseCode> luList = LimitedUseLookup.getLUInfoForDin(regionalIdentifier);
                                                            if (luList != null) { %>

                                                        <table
                                                                style="border-width: 1px; border-spacing: 2px; border-style: outset; border-color: black;">
                                                            <tr>
                                                                <th colspan="2" align="left">Limited Use Codes</th>
                                                            </tr>


                                                            <%for (LimitedUseCode limitedUseCode : luList) {%>
                                                            <tr>
                                                                <td valign="top"><a
                                                                        onclick="event.preventDefault();addLuCode('<carlos:encode value='<%=limitedUseCode.getUseId()%>' context="javaScriptAttribute"/>')"
                                                                        href="#"><carlos:encode value='<%=limitedUseCode.getUseId()%>' context="html"/>
                                                                </a>&nbsp;
                                                                </td>
                                                                <td><carlos:encode value='<%= limitedUseCode.getTxt() %>' context="html"/>
                                                                </td>
                                                            </tr>
                                                            <%}%>
                                                        </table>
                                                        <%}%>
                                                    </oscar:oscarPropertiesCheck></td>
                                                <td valign=center><input type=button name="cmdSpecial"
                                                                         value="<<"
                                                                         onclick="cmdSpecial_click();"/>
                                                </td>

                                            </tr>
                                        </table>
                                    </td>

                                </tr>
                                <tr>
                                    <td colspan="5">
                                        <label for="ocheck"><fmt:message key="WriteScript.msgPrescribedByOutsideProvider"/></label>
                                        <input type="checkbox" id="ocheck"
                                               onclick="showHideOutsideProvider();"/> &nbsp;
                                        <span id="otext">
							    <b><label for="outsideProviderName"><fmt:message key="WriteScript.msgName"/></label>:</b>
                                            <input type="text" id="outsideProviderName" name="outsideProviderName" value="<carlos:encode value='<%= thisForm.getOutsideProviderName() %>' context="htmlAttribute"/>"/> &nbsp;
							    <b><label for="outsideProviderOhip"><fmt:message key="WriteScript.msgOHIPNO"/></label>:</b>
                                            <input type="text" id="outsideProviderOhip" name="outsideProviderOhip" value="<carlos:encode value='<%= thisForm.getOutsideProviderOhip() %>' context="htmlAttribute"/>"/>
							</span>
                                    </td>
                                </tr>
                                <tr>
                                    <td colspan="5">
                                      <label for="writtenDate"> <fmt:message key="WriteScript.msgRxWrittenDate"/>: </label>
                                            <input type="text" name="writtenDate" id="writtenDate"  value="<carlos:encode value='<%= thisForm.getWrittenDate() %>' context="htmlAttribute"/>"/>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>

                    <tr>
                        <td><!--3a-->
                            <table width="100%">
                                <tr>
                                    <td>
                                        <input type=button class="ControlPushButton" style="width: 55px"
                                               onclick="submitForm('update');"
                                               value="<fmt:message key="WriteScript.msgUpdate"/>"/>
                                        <input type=button class="ControlPushButton" style="width: 200px"
                                               onclick="submitForm('updateAddAnother');"
                                               value="<fmt:message key="WriteScript.msgUpdateAndGetNewDrug"/>"/>
                                        <input type=button class="ControlPushButton" style="width: 200px"
                                               onclick="submitForm('updateAndPrint');"
                                               value="<fmt:message key="WriteScript.msgUpdatePrintAndSave"/>"/>
                                    </td>
                                </tr>
                            </table>
                            <!-- input type=button class="ControlPushButton" style="width:200px" onclick="javascript:replaceScriptDisplay();" value="REPLACE" />
                                        <input type=button class="ControlPushButton" style="width:200px" onclick="javascript:fillWarnings();" value="RunWarning" /
                                        <input type=button class="ControlPushButton" style="width:200px" onclick="javascript:addWarning();" value="FillWarning" /-->

                            <!-- peice Went Here --> <%
                                //RxPatientData.Patient.Allergy[] allerg = (RxPatientData.Patient.Allergy[]) request.getAttribute("ALLERGIES");
                                RxSessionBean.AllergyCheck productAllergyCheck = bean.checkProductAllergies(loggedInInfo, atcCode, regionalIdentifier);
                                for (Allergy allerg : productAllergyCheck.warnings()) {
                            %>
                            <div style="background-color:<%=severityOfReactionColor(allerg.getSeverityOfReaction())%>;margin-right:100px;margin-left:20px;margin-top:10px;padding-left:10px;padding-top:10px;padding-bottom:5px;border-bottom: 2px solid gray;border-right: 2px solid #999;border-top: 1px solid #CCC;border-left: 1px solid #CCC;">
                                <b>Allergy:</b> <carlos:encode value="<%= allerg.getDescription() %>"/> <b>Reaction:</b>
                                <carlos:encode value="<%= allerg.getReaction() %>"/>
                                <b>Severity:</b> <%=severityOfReaction(allerg.getSeverityOfReaction())%>
                                <b>Onset of Reaction:</b> <%=onSetOfReaction(allerg.getOnsetOfReaction())%>
                            </div>
                            <% } %>
                            <% if (productAllergyCheck.failed()) { %>
                            <div role="alert"><fmt:message key="WriteScript.allergyCheck.failed"/></div>
                            <% } else { for (Allergy uncheckedAllergy : productAllergyCheck.unchecked()) { %>
                            <div role="alert"><fmt:message key="WriteScript.allergyCheck.unchecked"/>:
                                <carlos:encode value="<%= uncheckedAllergy.getDescription() %>"/></div>
                            <% } } %>

                            <div id="interactionsRx"></div>
                            <div id="renalDosing"></div>


                            <!--<div style="background-color:yellow;margin-right:100px;margin-left:20px;margin-top:10px;padding-left:10px;padding-top:10px;padding-bottom:5px;border-bottom: 2px solid gray;border-right: 2px solid #999;border-top: 1px solid #CCC;border-left: 1px solid #CCC;">
                                ACETAMINOPHEN	inhibits	BENZODIAZEPINE, long acting &nbsp;&nbsp;&nbsp;&nbsp;SIGNIFICANCE = MINOR &nbsp;&nbsp;&nbsp;EVIDENCE = POOR
                                </div>
                                <div style="background-color:red;margin-right:100px;margin-left:20px;margin-top:1px;padding-left:10px;padding-top:10px;padding-bottom:5px;border-bottom: 2px solid gray;border-right: 2px solid #999;border-top: 1px solid #CCC;border-left: 1px solid #CCC;">
                                ACETAMINOPHEN	inhibits	BENZODIAZEPINE, long acting &nbsp;&nbsp;&nbsp;&nbsp;SIGNIFICANCE = MINOR &nbsp;&nbsp;&nbsp;EVIDENCE = POOR
                                </div>-->
                            <script language=javascript>
                                function submitPending(randomId, draftRevision, action) { //calls stash action
                                    var path = "${carlos:forJavaScript(ctx)}";
                                    oscarLog("path in submitPending:" + path);
                                    var stashForm = document.forms["RxStashForm"];
                                    stashForm.elements["randomId"].value = randomId;
                                    stashForm.elements["draftRevision"].value = draftRevision;
                                    stashForm.elements["action"].value = action;
                                    stashForm.submit();
                                }
                            </script>
                      </td>
                    </tr>

                    <tr>
                        <td><!--5a-->
                            <div class="DivContentSectionHead"><fmt:message key="WriteScript.section5Title"/></div>
                        </td>
                    </tr>


                    <tr>
                        <td>
                            <script type="text/javascript">
                                function ShowDrugInfo(GN, din) {
                                    window.open("<%= request.getContextPath() %>/rx/drugInfo?GN=" + encodeURIComponent(GN)
                                        + (din && din !== "null" && din !== "0" ? "&DIN=" + encodeURIComponent(din) : ""), "_blank",
                                        "location=no, menubar=no, toolbar=no, scrollbars=yes, status=yes, resizable=yes");
                                }

                                function addFavorite(randomId, brandName) {
                                    const suggested = Array.from(brandName || '').slice(0, 50).join('');
                                    const favoriteName = window.prompt('Please enter a name for the Favorite:', suggested);
                                    if (favoriteName == null || !favoriteName.trim()) return;
                                    if (Array.from(favoriteName).length > 50) {
                                        window.alert('${carlos:forJavaScript(favoriteNameLength)}');
                                        return;
                                    }
                                    const form = document.getElementById('addFavoriteWriteScriptForm');
                                    const values = new URLSearchParams(new FormData(form));
                                    values.set('parameterValue', 'addFav2');
                                    values.set('randomId', randomId);
                                    values.set('favoriteName', favoriteName);
                                    const cards = document.getElementById('frm').elements;
                                    values.set('draftRevision', cards.namedItem('draftRevision_' + randomId)?.value ?? '');
                                    values.set('calculationAck', cards.namedItem('calculationAck_' + randomId)?.value ?? '');
                                    CarlosAjax.request(form.action, {method: 'post', parameters: values.toString(),
                                        onSuccess() { window.alert('${carlos:forJavaScript(favoriteSaved)}'); },
                                        onFailure() { window.alert('${carlos:forJavaScript(favoriteRequestRefused)}'); }
                                    });
                                }
                            </script>
                            <table width="100%">
                                <tr>
                                    <td width="60%" valign="top">
                                        <table cellspacing=0 cellpadding=5 width="100%">
                                            
                                            <c:forEach var="rx" items="${bean.stash}" varStatus="loopStatus">
                                                <c:set var="rx2" value="${rx}" />
                                                <c:choose>
                                                    <c:when test="${loopStatus.index == bean.stashIndex}">
                                                        <tr class="tblRowSelected">
                                                    </c:when>
                                                    <c:otherwise>
                                                        <tr>
                                                    </c:otherwise>
                                                </c:choose>
                                                <td>
                                                    <a href="javascript:submitPending('${rx.randomId}', '${carlos:forJavaScript(rx.draftRevision)}', 'edit');">
                                                        <fmt:message key="WriteScript.msgEdit"/>
                                                    </a>
                                                </td>
                                                <td>
                                                    <a href="javascript:submitPending('${rx.randomId}', '${carlos:forJavaScript(rx.draftRevision)}', 'delete');">
                                                        <fmt:message key="WriteScript.msgDelete"/>
                                                    </a>
                                                </td>
                                                <td>
                                                    <a href="javascript:submitPending('${rx.randomId}', '${carlos:forJavaScript(rx.draftRevision)}', 'edit');">
                                                        ${carlos:forHtml(rx.rxDisplay)}
                                                    </a>
                                                </td>
                                                <td>
                                                    <a href="${pageContext.request.contextPath}/rx/drugInfo?GN=${carlos:forUriComponent(rx2.genericName)}<c:if test="${not empty rx2.regionalIdentifier and rx2.regionalIdentifier ne 'null' and rx2.regionalIdentifier ne '0'}">&amp;DIN=${carlos:forUriComponent(rx2.regionalIdentifier)}</c:if>" onclick="ShowDrugInfo('${carlos:forJavaScriptAttribute(rx2.genericName)}', '${carlos:forJavaScriptAttribute(rx2.regionalIdentifier)}'); return false;">
                                                        <fmt:message key="WriteScript.msgInfo"/>
                                                    </a>
                                                </td>
                                                <td>
                                                    <c:if test="${not rx2.customNote}">
                                                        <c:set var="drugNameForFavorite" value="${rx2.prescribingName}"/>
                                                        <button type="button" class="link-button" onclick="addFavorite('${rx2.randomId}', '<carlos:encode value='<%= (String)pageContext.getAttribute("drugNameForFavorite") %>' context="javaScriptAttribute"/>');">
                                                            <fmt:message key="WriteScript.msgAddtoFavorites"/>
                                                        </button>
                                                    </c:if>
                                                </td>
                                                </tr>
                                            </c:forEach>

                                        </table>
                                    </td>
                                    <td width="40%"><%--
                                <div id="interactionsRx"></div>
                                <div id="renalDosing"></div>
                                --%>
                                        &nbsp;
                                    </td>
                                </tr>
                            </table>
                        </td>

        </tr>
    </table>
            </td>
        </tr>

    <tr>
        <td height="0%"
            style="border-bottom: 2px solid #A9A9A9; border-top: 2px solid #A9A9A9;"></td>
        <td height="0%"
            style="border-bottom: 2px solid #A9A9A9; border-top: 2px solid #A9A9A9;"></td>
    </tr>

    <tr>
        <td width="100%" height="0%" colspan="2">&nbsp;</td>
    </tr>

    <tr>
        <td width="100%" height="0%" style="padding: 5px;" bgcolor="#DCDCDC"
            colspan="2">
            <script language=javascript>
                <% if (specialStringLen == 0) { %>
                first = false;
                <% } %>

                // Preserve stored values, including historical options no longer in current lists.
                restoreEditorSelect(frm.elements['method'], '<carlos:encode value='<%= thisForm.getMethod() %>' context="javaScriptBlock"/>');
                restoreEditorSelect(frm.elements['unit'], '<carlos:encode value='<%= thisForm.getUnit() %>' context="javaScriptBlock"/>');
                restoreEditorSelect(frm.elements['route'], '<carlos:encode value='<%= thisForm.getRoute() %>' context="javaScriptBlock"/>');
                restoreEditorSelect(frm.elements['frequencyCode'], '<carlos:encode value='<%= thisForm.getFrequencyCode() %>' context="javaScriptBlock"/>');
                restoreEditorSelect(frm.elements['durationUnit'], '<carlos:encode value='<%= thisForm.getDurationUnit() %>' context="javaScriptBlock"/>');
                frm._rxWrittenPrescription = writtenPrescription();
                // Keep the stored instructions verbatim until a dosing control is edited.
                <oscar:oscarPropertiesCheck property="RENAL_DOSING_DS" value="yes">

                function getRenalDosingInformation(origRequest) {
                    var dummie = "";
                    var url = "<%= request.getContextPath() %>/rx/ViewRenalDosing";
                    var ran_number = Math.round(Math.random() * 1000000);
                    var params = "demographicNo=<%=bean.getDemographicNo()%>&atcCode=<carlos:encode value='<%= atcCode %>' context="uriComponent"/>&rand=" + ran_number;  //hack to get around ie caching the page
                    //alert(params);
                    var panel = document.getElementById('renalDosing');
                    var sequence = (panel.renalDosingRequest || 0) + 1;
                    panel.renalDosingRequest = sequence;
                    CarlosAjax.request(url, {method: 'GET', parameters: params, onComplete: function (transport) {
                        if (panel.renalDosingRequest !== sequence) return;
                        if (transport.status === 200 && transport.responseJSON && transport.responseJSON.renalState === 'no-guidance') {
                            panel.innerHTML = '';
                            return;
                        }
                        var fragment = document.createElement('template');
                        fragment.innerHTML = transport.responseText || '';
                        if (transport.status >= 200 && transport.status < 300 && fragment.content.querySelector('[data-renal-dosing-panel]')) {
                            panel.innerHTML = transport.responseText;
                        } else {
                            panel.innerHTML = '<p role="status"><fmt:message key="oscarRx.renal.unavailable"/> <button type="button"><fmt:message key="eform.download.msgRefresh"/></button></p>';
                            panel.querySelector('button').onclick = getRenalDosingInformation;
                        }
                    }});
                    //alert(origRequest.responseText);
                }

                getRenalDosingInformation();
                </oscar:oscarPropertiesCheck>

                function callReplacementWebService(url, id) {
                    oscarLog("in callReplacementWebService writescript.jsp: " + url + "--" + id);
                    var ran_number = Math.round(Math.random() * 1000000);
                    var params = "demographicNo=<%=bean.getDemographicNo()%>&atcCode=<carlos:encode value='<%= atcCode %>' context="uriComponent"/>&rand=" + ran_number;  //hack to get around ie caching the page
                    CarlosAjax.updater(id, url, {method: 'GET', parameters: params});
                }

                // callReplacementWebService("/rx/ViewInteractionDisplay",'interactionsRx');

            </script>
        </td>
    </tr>

    </table>
    </form>
    </body>
</html>
<%long end = System.currentTimeMillis() - start; %>

<%!

    String severityOfReaction(String s) {
        Hashtable h = new Hashtable();
        h.put("1", "Mild");
        h.put("2", "Moderate");
        h.put("3", "Severe");

        String retval = (String) h.get(s);
        if (retval == null) {
            retval = "Unknown";
        }
        return retval;
    }

    String severityOfReactionColor(String s) {
        Hashtable h = new Hashtable();
        h.put("1", "yellow");
        h.put("2", "orange");
        h.put("3", "red");

        String retval = (String) h.get(s);
        if (retval == null) {
            retval = "red";
        }
        return retval;
    }

    String onSetOfReaction(String s) {
        Hashtable h = new Hashtable();
        h.put("1", "Immediate");
        h.put("2", "Gradual");
        h.put("3", "Slow");

        String retval = (String) h.get(s);
        if (retval == null) {
            retval = "Unknown";
        }
        return retval;
    }

    boolean isEmpty(String s) {
        return (s == null || s.length() == 0);
    }
%>
