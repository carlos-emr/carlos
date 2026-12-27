<%--

    Copyright (c) 2001-2002. Department of <fmt:message key="form.rourke.family"/> Medicine, McMaster University. <fmt:message key="form.rourke.all"/> Rights Reserved.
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
    Department of <fmt:message key="form.rourke.family"/> Medicine
    McMaster University
    Hamilton
    Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>


<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName2$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName2$%>" objectName="_form" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_form");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib prefix="guides" tagdir="/WEB-INF/tags" %>
<fmt:setBundle basename="oscarResources"/>
<%-- Messages written into JavaScript strings. Each is captured here (var= writes nothing) and
     encoded where it is used: a translation may contain a quote (French "dates d'observation"),
     which ended the string, so the form script failed to parse in that language. --%>
<fmt:message key="encounter.formRourke2006.frmError" var="rourkeMeasurementError"/>
<fmt:message key="form.rourke.startOfPregnancyError" var="rourkeStartOfPregnancyError"/>
<fmt:message key="form.rourke2020.saving" var="rourkeSavingMessage"/>
<fmt:message key="form.rourke2020.preparingPrint" var="rourkePreparingPrintMessage"/>
<fmt:message key="form.rourke2020.printNotSaved" var="rourkePrintNotSavedMessage"/>


<%@ page import="io.github.carlos_emr.carlos.form.*" %>
<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>

<%@ page import="io.github.carlos_emr.carlos.form.FrmRecord" %>
<%@ page import="io.github.carlos_emr.carlos.form.FrmRecordFactory" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ include file="demographicMeasurementModal.jsp" %>

<%

    String formClass = "Rourke2020";
    int demoNo = Integer.parseInt(request.getParameter("demographic_no"));
    int formId = Integer.parseInt(request.getParameter("formId"));
    int provNo = Integer.parseInt((String) session.getAttribute("user"));
    FrmRecord rec = (new FrmRecordFactory()).factory(formClass);
    LoggedInInfo editorActor = LoggedInInfo.getLoggedInInfoFromSession(request);
    java.util.Properties props = rec instanceof FrmRourke2020Record && !"1".equals(request.getParameter("view"))
            ? ((FrmRourke2020Record) rec).getEditorRecord(editorActor, demoNo, formId)
            : rec.getFormRecord(editorActor, demoNo, formId);
    request.setAttribute("frmProperties", props);
    request.setAttribute("frmRecord", rec);
%>
<!DOCTYPE html>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <link rel="stylesheet" type="text/css"
          href="<%= request.getContextPath() %>/library/jquery/jquery-ui-1.14.2.min.css"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/library/jquery/jquery-3.7.1.min.js"></script>
    <script src="<%= request.getContextPath() %>/library/jquery/jquery-compat.js"></script>
    <script type="text/javascript"
            src="<%= request.getContextPath() %>/library/jquery/jquery-ui-1.14.2.min.js"></script>

    <script>
        jQuery(document).ready(function () {
            jQuery(function () {
                jQuery("#rourke2020-tabs").tabs({
                    activate: function (event, ui) {
                        let selected = ui.newPanel[0];
                        if (selected.id === "tab-all") {
                            // tab button that shows all tabs.
                            jQuery(".tab-page").show();
                            // selected.hide();
                        } else {
                            jQuery(".tab-page").hide();
                            jQuery(selected).show();
                        }
                        adjustSizes();
                    }
                });
            });
        })
    </script>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <script defer src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/form/form-completion.js?v=3" integrity="sha384-vU0vntY7QfcnOlPBu5SXKj/K3ERd1w+gde/tcIlsWRuB1IJmFPKYNXUkgLKaRDrg"></script>
    <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/javascript/forms/form-saved-revision.js?v=2" integrity="sha384-BiG9mXJV8jCxMA3fD/Z2G/9fIM1BG+y1+7RmQZbDswA7/fR85W4glZb9vrjSTWH8"></script>
    <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/javascript/forms/forms-timed-autosave.js?v=7" integrity="sha384-ful4P68ksGcW8uMHBb6HCnIewPRnWKxjsiPc3uMhJ9wts2/PjKWmk+sSxqxP9TDE"></script>
    <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/javascript/forms/form-revision-autosave.js?v=9" integrity="sha384-xZjHycsi5/Spu1vXGHyzKFWrqrc/4MHfGg5lqq1wSFnYlZEDUwBhywqnPhEDLFBi"></script>
    <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/javascript/forms/form-choice-history.js?v=3" integrity="sha384-E/1lX2jxVaJ9kPmd6wN+UsKeInj2nNe84eLdbHAqwWLZCcjA5OO/LMaWAwh/DpCf"></script>
    <guides:legacyRourkeAge birthDate="${frmProperties.c_birthDate}" chooseByAge="true"/>
    <title><%= SafeEncode.forHtmlContent("Rourke2020 Record for " + props.getProperty("c_pName", "") + " DOB: " + props.getProperty("c_birthDate", ""))%>
    </title>

    <link rel="stylesheet" type="text/css" href="rourkeStyle.css">
    <!-- calendar stylesheet -->
    <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/calendar/calendar.css" title="win2k-cold-1"/>

    <!-- main calendar program -->
    <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar.js"></script>

    <!-- language for the calendar -->
    <script type="text/javascript"
            src="<%= request.getContextPath() %>/share/calendar/lang/<fmt:message key='global.javascript.calendar'/>"></script>

    <!-- the following script defines the Calendar.setup helper function, which makes
           adding a calendar a matter of 1 or 2 lines of code. -->
    <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar-setup.js"></script>

    <!-- popup hover help js code -->
    <script type="text/javascript" src="<%= request.getContextPath() %>/share/javascript/carlos-hover-layer.js"></script>

    <!--Text Area text max limit code -->
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/carlosTextCounter.js"></script>
    <%
        String project_home = request.getContextPath().substring(1);
    %>

    <script type="text/javascript">

        function showNotes() {
            popPage('./Rourke2020_Ontario_English_Notes.pdf', 'Rourke2020_Ontario_English_Notes.pdf');
        }

        function del(names) {
            var arrElem = names.split(",");
            var elem;

            for (var idx = 0; idx < arrElem.length; ++idx) {
                elem = document.getElementById(arrElem[idx]);
                elem.checked = false;
            }

        }

        var redElements = new Array("p1_breastFeeding1wOkConcerns", "p1_breastFeeding2wOkConcerns", "p1_breastFeeding1mOkConcerns", "p2_breastFeeding2mOkConcerns", "p2_breastFeeding4mOkConcerns", "p2_breastFeeding6mOkConcerns", "p2_vitaminD2mOkConcerns", "p1_vitaminD1mOkConcerns", "p1_vitaminD2wOkConcerns", "p1_vitaminD1wOkConcerns", "p2_vitaminD6mOkConcerns", "p2_vitaminD4mOkConcerns", "p3_breastFeeding9mOkConcerns", "p3_breastFeeding12mOkConcerns", "p3_breastFeeding15mOkConcerns", "p4_breastFeeding18mOkConcerns", "p1_carSeatOkConcerns", "p1_sleepPosOkConcerns", "p1_cribSafetyOkConcerns", "p1_firearmSafetyOkConcerns", "p2_carSeatOkConcerns", "p2_sleepPosOkConcerns", "p3_carSeatOkConcerns", "p3_poisonsOkConcerns", "p3_firearmSafetyOkConcerns", "p4_carSeat18mOkConcerns", "p4_firearmSafetyOkConcerns",
            "p3_sleepCryOkConcerns", "p2_sleepCryOkConcerns", "p1_homeVisitOkConcerns", "p2_homeVisitOkConcerns", "p3_homeVisitOkConcerns", "p2_teethingOkConcerns", "p3_teethingOkConcerns", "p4_dentalCareOkConcerns", "p4_dentalCleaningOkConcerns", "p1_2ndSmokeOkConcerns", "p2_2ndSmokeOkConcerns", "p3_2ndSmokeOkConcerns", "p4_2ndSmokeOkConcerns", "p4_dayCareOkConcerns", "p1_eyes1wNo", "p1_eyes2wNo", "p1_corneal1mNo", "p1_eyes1mNo", "p2_eyes2mOkConcerns", "p2_corneal2mOkConcerns", "p2_eyes4mOkConcerns", "p2_corneal4mOkConcerns", "p2_eyes6mOkConcerns", "p2_corneal6mOkConcerns", "p3_eyes9mOkConcerns", "p3_corneal9mOkConcerns", "p3_eyes12mOkConcerns",
            "p3_corneal12mOkConcerns", "p3_eyes15mOkConcerns", "p3_corneal15mOkConcerns", "p4_eyes18mOkConcerns", "p4_corneal18mOkConcerns", "p4_eyes24mOkConcerns", "p4_corneal24mOkConcerns", "p4_eyes48mOkConcerns", "p4_corneal48mOkConcerns", "p1_pkuThyroid1wOkConcerns", "p1_hemoScreen1wOkConcerns", "p3_antiHB9mOkConcerns");

        var amberElements = new Array("p1_breastFeeding1wNo", "p1_breastFeeding1wNotDiscussed", "p1_breastFeeding2wNo", "p1_breastFeeding2wNotDiscussed", "p1_breastFeeding1mNo", "p1_breastFeeding1mNotDiscussed", "p2_breastFeeding2mNo", "p2_breastFeeding2mNotDiscussed", "p2_breastFeeding4mNo", "p2_breastFeeding4mNotDiscussed", "p2_breastFeeding6mNo", "p2_breastFeeding6mNotDiscussed", "p3_breastFeeding9mNo", "p3_breastFeeding9mNotDiscussed", "p3_breastFeeding12mNo", "p3_breastFeeding12mNotDiscussed", "p3_breastFeeding15mNo", "p3_breastFeeding15mNotDiscussed", "p4_breastFeeding18mNo", "p4_breastFeeding18mNotDiscussed", "p1_vitaminD1wNo", "p1_vitaminD1wNotDiscussed", "p1_vitaminD2wNo", "p1_vitaminD2wNotDiscussed", "p1_vitaminD1mNo", "p1_vitaminD1mNotDiscussed", "p1_vitaminD2mNo", "p1_vitaminD2mNotDiscussed", "p1_vitaminD4mNo", "p1_vitaminD4mNotDiscussed", "p1_vitaminD6mNo", "p1_vitaminD6mNotDiscussed",
            "p1_carSeatNotDiscussed", "p4_foodguide24mNo", "p4_foodguide48mNo", "p1_sleepPosNotDiscussed", "p1_cribSafetyNotDiscussed", "p1_firearmSafetyNotDiscussed", "p2_carSeatNotDiscussed", "p2_sleepPosNotDiscussed", "p3_carSeatNotDiscussed", "p3_poisonsNotDiscussed", "p3_firearmSafetyNotDiscussed", "p4_carSeat18mNotDiscussed", "p4_firearmSafetyNotDiscussed", "p3_sleepCryNotDiscussed", "p2_sleepCryNotDiscussed", "p1_homeVisitNotDiscussed", "p2_homeVisitNotDiscussed", "p3_homeVisitNotDiscussed", "p2_teethingNotDiscussed", "p3_teethingNotDiscussed", "p4_dentalCareNotDiscussed", "p4_dentalCleaningNotDiscussed",
            "p1_2ndSmokeNotDiscussed", "p2_2ndSmokeNotDiscussed", "p3_2ndSmokeNotDiscussed", "p4_2ndSmokeNotDiscussed", "p4_dayCareNotDiscussed", "p1_eyes1wNotDiscussed", "p1_eyes2wNotDiscussed", "p1_corneal1mNotDiscussed", "p1_eyes1mNotDiscussed", "p2_eyes2mNotDiscussed", "p2_corneal2mNotDiscussed", "p2_eyes4mNotDiscussed", "p2_corneal4mNotDiscussed", "p2_eyes6mNotDiscussed", "p2_corneal6mNotDiscussed", "p3_eyes9mNotDiscussed", "p3_corneal9mNotDiscussed", "p3_eyes12mNotDiscussed", "p3_corneal12mNotDiscussed", "p3_eyes15mNotDiscussed", "p3_corneal15mNotDiscussed", "p4_eyes18mNotDiscussed", "p4_corneal18mNotDiscussed",
            "p4_eyes24mNotDiscussed", "p4_corneal24mNotDiscussed", "p4_eyes48mNotDiscussed", "p4_corneal48mNotDiscussed", "p1_pkuThyroid1wNotDiscussed", "p1_hemoScreen1wNotDiscussed", "p1_hepatitisVaccine1wNo", "p3_antiHB9mNotDiscussed", "p1_hepatitisVaccine1mNo", "p2_hepatitisVaccine6mNo");

        function setColour(element) {
            var red = "#C11B17";
            var amber = "#FDD017";
            var white = "#FFFFFF";
            var black = "#000000";
            var linkColour = "#486EBD";
            var colour = "";
            var txtElement = element;
            var idx;
            var colourIsSet = false;
            var pattern1 = /No$/;
            var pattern2 = /Concerns$/;
            //if( element.id == "p1_sucks2wNo") {
            for (idx = 0; idx < redElements.length; ++idx) {
                if (element.id == redElements[idx]) {
                    colour = red;
                    colourIsSet = true;
                    break;
                }
            }

            if (!colourIsSet) {
                for (idx = 0; idx < amberElements.length; ++idx) {
                    if (element.id == amberElements[idx]) {
                        colour = amber;
                        colourIsSet = true;
                        break;
                    }
                }
            }

            if (!colourIsSet && (element.id.match(pattern1) || element.id.match(pattern2) != null)) {
                colour = amber;
            }

            var cache = element;
            element = element.parentNode;
            var child;
            while ((element = element.nextSibling) != null) {

                colourIsSet = false;
                if (element.nodeName == "TD") {
                    cache = element;

                    for (idx = 0; idx < element.childNodes.length; ++idx) {
                        child = element.childNodes[idx];

                        if (child.nodeName == "#text" && child.nodeValue.replace(/^\s+|\s+$/, '') != "") {
                            element.style.backgroundColor = colour;
                            colourIsSet = true;
                            break;
                        } else if (child.nodeName == "A" || child.nodeName == "B" || child.nodeName == "I") {
                            element.style.backgroundColor = colour;
                            colourIsSet = true;

                            if (colour == red) {
                                child.style.color = white;
                                var anchorCheck = child.childNodes[0];
                                if (anchorCheck.nodeName == "A") {
                                    anchorCheck.style.color = white;
                                }
                            } else {
                                child.style.color = black;
                                var anchorCheck = child.childNodes[0];
                                if (anchorCheck.nodeName == "A") {
                                    anchorCheck.style.color = linkColour;
                                }
                            }
                            break;
                        }
                    } //while there are children to check

                    if (colourIsSet) {
                        break;
                    }
                }
            }

            //if we are on last element then above loop will not execute
            //check for that here
            if (element == null && !colourIsSet) {
                cache = cache.nextSibling;  //most likely element was input so check for text next
                if (cache != null && cache.nodeName == "#text" && cache.nodeValue.replace(/^\s+|\s+$/, '') != "") {
                    cache.parentNode.style.backgroundColor = colour;
                }
            }
            //}
        }


        function onCheck(a, groupName) {
            if (a.checked) {
                var s = groupName;
                unCheck(s);
                a.checked = true;
                setColour(a);
            }
        }

        function unCheck(s) {

            for (var frm = 0; frm < document.forms.length; ++frm) {
                for (var i = 0; i < document.forms[frm].elements.length; i++) {

                    if (document.forms[frm].elements[i].id.indexOf(s) != -1 && document.forms[frm].elements[i].id.indexOf(s) < 1) {
                        document.forms[frm].elements[i].checked = false;

                    }
                }
            }
        }

        function reset() {
            document.forms[0].target = "";
            document.forms[0].action = "/<%=project_home%>/form/formname";
        }

        function onGraph(url, name) {
            if (formsTimedAutosaver?.reportBlocked()) return false;
            // After confirmation the chart reads the saved revision. An incomplete draft
            // still blocks every save and must stay in this window for correction.
            if (formsTimedAutosaver?.hasEdits() || checkMeasures()) {
                const graph = new URL(url, document.baseURI);
                graph.searchParams.set('formId', document.forms.frmP1.elements.namedItem('formId').value);
                popPage(graph.href, name);
            } else {
                alert('${carlos:forJavaScript(rourkeMeasurementError)}');
            }
        }

        function onPrint() {
            return onPrintAll();
        }

        let printWaiting = false;

        // The server makes the PDF from the stored record, so unsaved entries are stored first.
        function onPrintAll() {
            if (printWaiting || formsTimedAutosaver?.manualPending) return false;
            const notice = document.getElementById('unavailable-print');
            if (notice && !window.confirm(notice.textContent)) return false;
            let unsaved = formsTimedAutosaver?.hasUnsavedEntries();
            const entryError = unsaved ? findEntryError() : '';
            if (entryError) alert(entryError);
            // A draft that cannot be saved can only print the previous revision,
            // with explicit confirmation. Never resubmit an unconfirmed write.
            if (entryError || formsTimedAutosaver?.saveBlocked || !unsaved && formsTimedAutosaver?.demographicsRefreshed) {
                if (!Number(document.forms.frmP1.elements.namedItem('formId').value)
                        || formsTimedAutosaver.reportBlocked()) return false;
                unsaved = false;
            }
            const form = document.forms["frmP1"];
            const printAction = "<%= request.getContextPath() %>/form/formname?__title=Rourke+Baby+Report&__cfgfile=Rourke2020printCfgPg1&__cfgfile=Rourke2020printCfgPg2&__cfgfile=Rourke2020printCfgPg3&__cfgfile=Rourke2020printCfgPg4&__template=Rourke2020&submit=printAllJasperReport";
            const printTarget = 'rourke2020Print' + Date.now();
            const printWindow = window.open('', printTarget);
            if (printWindow) {
                printWindow.document.body.textContent = '<carlos:encode value="${rourkePreparingPrintMessage}" context="javascript"/>';
            }
            if (!unsaved) {
                form.action = printAction;
                form.target = printWindow ? printTarget : '_blank';
                return true;
            }

            printWaiting = true;
            formsTimedAutosaver.saveThen(function () {
                printWaiting = false;
                form.action = printAction;
                form.target = printWindow ? printTarget : '_blank';
                form.submit();
            }, function () {
                printWaiting = false;
                if (printWindow) {
                    printWindow.close();
                }
                alert(findEntryError() || '${carlos:forJavaScript(rourkePrintNotSavedMessage)}');
            });
            return false;
        }

        /* What keeps the entries from being saved, as a message for the user; empty when nothing does. */
        function findEntryError() {
            if (!checkMeasures()) {
                return '${carlos:forJavaScript(rourkeMeasurementError)}';
            }
            return checkStartOfPregnancy() ? '' : '${carlos:forJavaScript(rourkeStartOfPregnancyError)}';
        }

        /* The start of pregnancy may be missing. The server refuses the same dates: RourkeStartOfPregnancyValidator. */
        function checkStartOfPregnancy() {
            const text = document.getElementById("c_startOfGestation").value.trim();
            // The server accepts d/M/yyyy or ISO yyyy-MM-dd. Only the slash format allows single digits.
            if (text.includes("-") && !/^\d{4}-\d{2}-\d{2}$/.test(text)) return false;
            const start = calendarDay(text);
            const ageAtBirth = completedAge(text, document.getElementById("c_birthDate").value);
            return text === "" || (start !== null && start.year >= 1900 && !(ageAtBirth && ageAtBirth.days < 0));
        }

        /*We have to check that measurements are numeric and an observation date has
         *been entered for that measurment
         */
        function checkMeasures() {
            var measurements = new Array(12);
            measurements[0] = ["p1_ht1w", "p1_wt1w", "p1_hc1w"];
            measurements[1] = ["p1_ht2w", "p1_wt2w", "p1_hc2w"];
            measurements[2] = ["p1_ht1m", "p1_wt1m", "p1_hc1m"];
            measurements[3] = ["p2_ht2m", "p2_wt2m", "p2_hc2m"];
            measurements[4] = ["p2_ht4m", "p2_wt4m", "p2_hc4m"];
            measurements[5] = ["p2_ht6m", "p2_wt6m", "p2_hc6m"];
            measurements[6] = ["p3_ht9m", "p3_wt9m", "p3_hc9m"];
            measurements[7] = ["p3_ht12m", "p3_wt12m", "p3_hc12m"];
            measurements[8] = ["p3_ht15m", "p3_wt15m", "p3_hc15m"];
            measurements[9] = ["p4_ht18m", "p4_wt18m", "p4_hc18m"];
            measurements[10] = ["p4_ht24m", "p4_wt24m", "p4_hc24m", "p4_bmi24m"];
            measurements[11] = ["p4_ht48m", "p4_wt48m", "p4_bmi48m"];
            let dates = ["p1_date1w", "p1_date2w", "p1_date1m", "p2_date2m", "p2_date4m", "p2_date6m", "p3_date9m", "p3_date12m", "p3_date15m", "p4_date18m", "p4_date24m", "p4_date48m"];
            for (let dateIdx = 0; dateIdx < dates.length; ++dateIdx) {
                let date = dates[dateIdx];
                for (let elemIdx = 0; elemIdx < measurements[dateIdx].length; ++elemIdx) {
                    let elem = document.forms["frmP1"].elements[measurements[dateIdx][elemIdx]];

                    if (elem.value.length > 0 && (isNaN(elem.value) || document.getElementById(date).value.length == 0)) {
                        return false;
                    }
                }

            }

            return true;
        }

        function popPage(pageUrl, pageName) {
            let windowProps = "height=700,width=960,location=yes,scrollbars=yes,menubar=yes,toolbars=yes,resizable=yes,status=yes,screenX=50,screenY=50,top=20,left=20";
            let popup = window.open(pageUrl, pageName, windowProps);
            popup.focus();
        }


        function wtEnglish2Metric(obj) {
            const decimalNumberRegexPattern = /^\d+(\.\d)?$/; //using regex to test for a decimal number is better than something like !isNaN(parseFloat(inputString)) because parseFloat will accept scientific notation (E.g. 1e10 would be considered a valid number)
            if (obj.value == "") {
                alert("You have attempted to convert the value in this field from pounds to kilograms.\r\n\r\nThere is no value though. Please enter a value in pounds (e.g. 7.9) and try again.");
            } else if (!decimalNumberRegexPattern.test(obj.value)) {
                alert("You have attempted to convert the value in this field from pounds to kilograms.\r\n\r\nThe value does not appear to be numeric though. Please enter a value in pounds (e.g. 7.9) and try again.");
            } else {
                let weight = obj.value;
                let weightM = Math.round(weight * 10 * 0.4536) / 10;
                if (confirm("You have triggered an tool that converts values from pounds to kilograms automatically.\r\n\r\nAre you sure you want to replace " + weight + " with " + weightM + "?")) {
                    obj.value = weightM;
                    obj.dispatchEvent(new Event('change', {bubbles: true}));
                }
            }
        }

        function htEnglish2Metric(obj) {
            const imperialRegexPattern = /^\d+'(\d+")?$/;
            if (obj.value == "") {
                alert("You have attempted to convert the value in this field from imperial to metric.\r\n\r\nThere is no value though. Please enter a value in feet (e.g. 5'8\") and try again.");
            } else if (!imperialRegexPattern.test(obj.value)) {
                alert("You have attempted to convert the value in this field from imperial to metric.\r\n\r\nThe value is not in exactly this format though #'#\" (e.g. 5'8\"). Please try again.");
            } else {
                let height = obj.value;
                feet = height.substring(0, height.indexOf("'"));
                inch = height.substring(height.indexOf("'"));
                if (inch.length == 1) {
                    inch = 0;
                } else {
                    inch = inch.charAt(inch.length - 1) == '"' ? inch.substring(0, inch.length - 1) : inch;
                    inch = inch.substring(1);
                }
                let heightM = Math.round((feet * 30.48 + inch * 2.54) * 10) / 10;
                if (confirm("You have triggered an tool that converts values from imperial to metric automatically.\r\n\r\nAre you sure you want to replace " + height + " with " + heightM + "?")) {
                    obj.value = heightM;
                    obj.dispatchEvent(new Event('change', {bubbles: true}));
                }
            }
        }

        //Remove date from textbox
        function resetDate(textbox) {
            if (textbox.value && textbox._flatpickr) {
                // A clear must also reset the calendar. Flatpickr emits the change event.
                textbox._flatpickr.setDate(null, true);
                textbox._flatpickr.close();
                return;
            }
            if (textbox.value.length > 0)
                textbox.value = "";
            else {
                var date = new Date();
                var mth = date.getMonth() + 1;
                textbox.value = date.getDate() + "/" + mth + "/" + date.getFullYear();
            }
            textbox.dispatchEvent(new Event('change', {bubbles: true}));
        }

        function resetDateUsingID(id) {
            const inputField = document.getElementById(id);
            if (inputField.value.length > 0) {
                resetDate(inputField);
            }
        }

        //set as default "not discussed" for all radio buttons if no value is set for a group
        //e.g. if no value is found for p3_formulaFeeding9m then set p3_formulaFeeding9mNotDiscussed to checked
        function setDefaultValues() {
            // An explicitly unanswered stored choice is different from a new question.
            const unanswered = new Set(document.getElementById('frmP1').dataset.emptyChoices.split(' '));
            var currentElem;
            var currentgroup;
            var notDiscussed;
            var isChecked = false;
            var pattern = /\'.+\'/;
            var clickHandler;

            for (var frms = 0; frms < document.forms.length; ++frms) {
                for (var idx = 0; idx < document.forms[frms].elements.length; ++idx) {
                    if (document.forms[frms].elements[idx].type == "radio") {
                        clickHandler = document.forms[frms].elements[idx].getAttributeNode('onclick');
                        if (clickHandler != null) {
                            //We need to capture the group name which is present in onclick call to onCheck(this,group)
                            currentElem = new String(pattern.exec(clickHandler.value));
                            currentElem = currentElem.substring(1, currentElem.length - 1);
                            if (idx == 0) {
                                currentgroup = currentElem;
                            }

                            if (currentgroup != currentElem) {
                                if (!isChecked) {
                                    notDiscussed = document.getElementById(currentgroup + "NotDiscussed");
                                    if (showFormChoiceHint(notDiscussed, unanswered)) {
                                        notDiscussed.checked = true;
                                        setColour(notDiscussed);
                                    }
                                }
                                currentgroup = currentElem;
                                isChecked = false;
                            }

                            if (document.forms[frms].elements[idx].checked) {
                                isChecked = true;
                                setColour(document.forms[frms].elements[idx]);
                            }
                        }
                    }
                }

                //capture last element if necessary
                if (!isChecked) {
                    notDiscussed = document.getElementById(currentgroup + "NotDiscussed");
                    if (showFormChoiceHint(notDiscussed, unanswered)) {
                        notDiscussed.checked = true;
                    }
                }

            }
        }

        function initTextAreas() {

            //set text box counters
            var txtBirthRem = new ylib.widget.TextCounter("c_birthRemarks", 84, 3);
            var txtriskFact = new ylib.widget.TextCounter("c_riskFactors", 90, 3);
            var txtConcern1w = new ylib.widget.TextCounter("p1_pConcern1w", 200, 5);
            var txtConcern2w = new ylib.widget.TextCounter("p1_pConcern2w", 220, 5);
            var txtConcern1m = new ylib.widget.TextCounter("p1_pConcern1m", 230, 5);
            var txtDevelopment1w = new ylib.widget.TextCounter("p1_development1w", 360, 9);
            var txtDevelopment2w = new ylib.widget.TextCounter("p1_development2w", 396, 9);
            var txtDevelopment1m = new ylib.widget.TextCounter("p1_development1m", 230, 5);
            var txtProblems1w = new ylib.widget.TextCounter("p1_problems1w", 120, 3);
            var txtProblems2w = new ylib.widget.TextCounter("p1_problems2w", 220, 5);
            var txtProblems1m = new ylib.widget.TextCounter("p1_problems1m", 230, 5);

            var txttwo = new ylib.widget.TextCounter("p2_pConcern2m", 195, 5);
            var txtthree = new ylib.widget.TextCounter("p2_pConcern4m", 220, 5);
            var txtfour = new ylib.widget.TextCounter("p2_pConcern6m", 235, 5);
            var txtfive = new ylib.widget.TextCounter("p2_nutrition2m", 234, 6);
            var txtsix = new ylib.widget.TextCounter("p2_nutrition4m", 264, 6);
            var txtseven = new ylib.widget.TextCounter("p2_development2m", 123, 3);
            var txteight = new ylib.widget.TextCounter("p2_development4m", 205, 5);
            var txtnine = new ylib.widget.TextCounter("p2_development6m", 140, 3);
            var txtten = new ylib.widget.TextCounter("p2_problems2m", 246, 6);
            var txteleven = new ylib.widget.TextCounter("p2_problems4m", 246, 6);
            var txttwelve = new ylib.widget.TextCounter("p2_problems6m", 230, 5);

            var txtConcern9m = new ylib.widget.TextCounter("p3_pConcern9m", 195, 5);
            var txtConcern12m = new ylib.widget.TextCounter("p3_pConcern12m", 245, 5);
            var txtConcern15m = new ylib.widget.TextCounter("p3_pConcern15m", 205, 5);
            var txtNutrition12m = new ylib.widget.TextCounter("p3_nutrition12m", 245, 5);
            var txtNutrition15m = new ylib.widget.TextCounter("p3_nutrition15m", 245, 6);
            var txtDevelopment9m = new ylib.widget.TextCounter("p3_development9m", 90, 2);
            var txtDevelopment12m = new ylib.widget.TextCounter("p3_development12m", 170, 4);
            var txtDevelopment15m = new ylib.widget.TextCounter("p3_development15m", 208, 4);
            var txtProblems9m = new ylib.widget.TextCounter("p3_problems9m", 117, 3);
            var txtProblems12m = new ylib.widget.TextCounter("p3_problems12m", 208, 4);
            var txtProblems15m = new ylib.widget.TextCounter("p3_problems15m", 190, 5);

            var txtConcern18m = new ylib.widget.TextCounter("p4_pConcern18m", 180, 4);
            var txtConcern24m = new ylib.widget.TextCounter("p4_pConcern24m", 180, 4);
            var txtConcern48m = new ylib.widget.TextCounter("p4_pConcern48m", 180, 4);
            var txtProblems18m = new ylib.widget.TextCounter("p4_problems18m", 180, 4);
            var txtProblems24m = new ylib.widget.TextCounter("p4_problems24m", 180, 4);
            var txtProblems48m = new ylib.widget.TextCounter("p4_problems48m", 180, 4);
        }

        function adjustSizes() {
            // Helper: get element by ID and its offsetHeight (replaces Prototype's $() and .getHeight())
            function _el(id) { return document.getElementById(id); }
            function _h(id) { var e = _el(id); return e ? e.offsetHeight : 0; }
            function _sh(id, h) { var e = _el(id); if (e) e.style.height = h + 'px'; }

            var divs = new Array("patientInfo", "growthA", "growthB", "nutrition", "education", "development", "physicalExam", "problemsPlans", "immunization");
            var curDiv;
            var subDiv;
            var maxHeight = 0;
            var tmpHeight;
            var page;
            var divIdx;

            //calculate max height of related divs across all 4 pages
            for (divIdx = 0; divIdx < divs.length; ++divIdx) {
                maxHeight = 0;

                for (page = 1; page < 5; ++page) {
                    curDiv = divs[divIdx] + "p" + page;
                    tmpHeight = _h(curDiv);

                    if (tmpHeight > maxHeight) {
                        maxHeight = tmpHeight;
                    }

                } //end for each page

                for (page = 1; page < 5; ++page) {
                    curDiv = divs[divIdx] + "p" + page;
                    _sh(curDiv, maxHeight);
                }
            }

            //Firefox expands tables fine, goolge chrome does not; need to set height of tables
            //wish i had time to dispense with the tables and format via divs alone
            var tables = new Array("ntp1", "ntp2", "ntp3", "ntp4");
            var curTable;

            //set nutrition tables height
            curDiv = "nutritionp1";
            for (var idx = 0; idx < tables.length; ++idx) {
                for (var tableIdx = 1; tableIdx < 4; ++tableIdx) {
                    curTable = tables[idx] + tableIdx;
                    _sh(curTable, _h(curDiv));
                }
            }

            //set education tables height
            let educationP1ElemHeight = _h("educationp1");
            _sh("edt1", educationP1ElemHeight);
            _sh("edt2", educationP1ElemHeight);
            _sh("edt3", educationP1ElemHeight);
            _sh("edt41", educationP1ElemHeight);
            _sh("edt42", educationP1ElemHeight);

            //set development tables height
            let developmentP1ElemHeight = _h("developmentp1");
            _sh("dt11", developmentP1ElemHeight);
            _sh("dt12", developmentP1ElemHeight);
            _sh("dt13", developmentP1ElemHeight);
            _sh("dt21", developmentP1ElemHeight);
            _sh("dt22", developmentP1ElemHeight);
            _sh("dt23", developmentP1ElemHeight);
            _sh("dt31", developmentP1ElemHeight);
            _sh("dt32", developmentP1ElemHeight);
            _sh("dt33", developmentP1ElemHeight);
            _sh("dt41", developmentP1ElemHeight);

            //set physical exam tables height
            tables = new Array("pt1", "pt2", "pt3", "pt4");
            curDiv = "physicalExamp1";
            for (var idx = 0; idx < tables.length; ++idx) {
                for (var tableIdx = 1; tableIdx < 4; ++tableIdx) {
                    curTable = tables[idx] + tableIdx;
                    _sh(curTable, _h(curDiv));
                }
            }

            //set problems and plan tables height
            let problemsPlansP1ElemHeight = _h("problemsPlansp1");
            _sh("prbt23", problemsPlansP1ElemHeight);
            _sh("prbt31", problemsPlansP1ElemHeight);
            _sh("prbt32", problemsPlansP1ElemHeight);

            //set immunization tables height
            let immunizationP1ElemHeight = _h("immunizationp1");
            _sh("immt11", immunizationP1ElemHeight);
            _sh("immt12", immunizationP1ElemHeight);
            _sh("immt13", immunizationP1ElemHeight);
            _sh("immt23", _h("immunizationp2"));
            _sh("immt31", _h("immunizationp3"));
            _sh("immt41", _h("immunizationp4"));
        }

        function init() {

            //Set default choices where no saved data is present
            //Change colour of elements red and amber depending on
            //level of evidence
            setDefaultValues();

            //set age
            calcAge();

            //adjust height of divs/tables so they align properly
            adjustSizes();
            // The opening state includes the hints assigned above.
            if (formsTimedAutosaver) formsTimedAutosaver.matchesSaved = formsTimedAutosaver.captureControls();

            var updated = "<%=SafeEncode.forJavaScript(props.getProperty("updated",""))%>";
            if (updated == "true") {
                if (formsTimedAutosaver) formsTimedAutosaver.demographicsRefreshed = true;
                alert("Synchronizing demographic information\nRemember to save changes");
            }
        }

    </script>
    <style>
        #rourke2020-tabs .measurement-button {
            background: none;
            border: 0;
            padding: 0;
            font: inherit;
            color: #486ebd;
            text-decoration: underline;
            cursor: pointer;
        }

        .panel-page {
            display: flex;
            flex-direction: row;
            justify-content: flex-start;
            width: 100% !important;
            align-items: stretch;
        }

        .ui-widget-content {
            border: none !important;
        }

        /* For checkmark image underline */
        .checkmark-img-wrapper {
            position: relative;
            cursor: pointer;
        }

        .checkmark-img-wrapper:after {
            content: '';
            position: absolute;
            bottom: 2px;
            left: 6px;
            width: 10px;
            height: 1px;
            background-color: black;
        }
    </style>
</head>
<body onload="init()">
<output id="rourkeSaveStatus" aria-live="polite" style="display:block;position:sticky;top:0;background:#fff;z-index:10001"></output>
<fmt:message key="error.nativeForm.staleAutosave" var="staleAutosaveMessage"/>
<fmt:message key="error.nativeForm.savedReport" var="savedReportMessage"/>
<fmt:message key="error.nativeForm.pendingSave" var="pendingSaveMessage"/>
<fmt:message key="error.nativeForm.failedSave" var="failedSaveMessage"/>
<fmt:message key="error.nativeForm.staleEditor" var="staleSaveMessage"/>
<fmt:message key="error.nativeForm.unconfirmedSave" var="unconfirmedSaveMessage"/>
<fmt:message key="error.nativeForm.newerEdits" var="newerEditsMessage"/>
<fmt:message key="chartspace.layout.reload" var="reloadChartMessage"/>
<fmt:message key="error.nativeForm.savedForm" var="savedFormMessage"/>
<fmt:message key="error.nativeForm.addressNotUpdated" var="addressWarningMessage"/>
<form id="frmP1" name="frmP1"
      data-stale-save="<carlos:encode value='${staleSaveMessage}' context='htmlAttribute'/>"
      data-unconfirmed-save="<carlos:encode value='${unconfirmedSaveMessage}' context='htmlAttribute'/>"
      data-newer-edits="<carlos:encode value='${newerEditsMessage}' context='htmlAttribute'/>"
      data-reload-chart="<carlos:encode value='${reloadChartMessage}' context='htmlAttribute'/>"
      data-saved-form="<carlos:encode value='${savedFormMessage}' context='htmlAttribute'/>"
      data-saved-report="<carlos:encode value='${savedReportMessage}' context='htmlAttribute'/>"
      data-pending-save="<carlos:encode value='${pendingSaveMessage}' context='htmlAttribute'/>"
      data-failed-save="<carlos:encode value='${failedSaveMessage}' context='htmlAttribute'/>"
      data-stale-autosave="<carlos:encode value='${staleAutosaveMessage}' context='htmlAttribute'/>"
      data-address-warning="<carlos:encode value='${addressWarningMessage}' context='htmlAttribute'/>"
      data-empty-choices="<carlos:encode value='${frmProperties.__emptyChoices}' context='htmlAttribute'/>"
      action="${pageContext.request.contextPath}/form/formname" method="post">
    <c:if test="${frmProperties.__unavailableChoices eq 'true'}">
        <div id="unavailable-choices" role="alert"
             data-fields="<carlos:encode value='${frmProperties.__unavailableFields}' context='htmlAttribute'/>">
            <fmt:message key="form.rourke.unavailableChoices"/>
        </div>
        <span id="unavailable-print" hidden><fmt:message key="form.rourke.printUnavailableChoices"/></span>
    </c:if>
    <div id="rourke2020-tabs">
        <ul id="tab-list">
            <li><a href="#tab-cp1"><fmt:message key="form.rourke.pageI"/></a></li>
            <li><a href="#tab-cp2"><fmt:message key="form.rourke.pageI"/>I</a></li>
            <li><a href="#tab-cp3"><fmt:message key="form.rourke.pageI"/>II</a></li>
            <li><a href="#tab-cp4"><fmt:message key="form.rourke.pageI"/>V</a></li>
            <li><a href="#tab-all"><fmt:message key="form.rourke.all"/></a></li>
        </ul>
        <div class="panel-page" id="panel-page">
            <div class="tab-page" id="tab-cp1">
                <jsp:include page="formRourke2020p1.jsp"/>
            </div>
            <div class="tab-page" id="tab-cp2">
                <jsp:include page="formRourke2020p2.jsp"/>
            </div>
            <div class="tab-page" id="tab-cp3">
                <jsp:include page="formRourke2020p3.jsp"/>
            </div>
            <div class="tab-page" id="tab-cp4">
                <jsp:include page="formRourke2020p4.jsp"/>
            </div>
            <div class="tab-page" id="tab-all"></div>
        </div>
    </div>
</form>
<form id="frmPopUp" method="get" action=""></form>
<form id="graph" method="post" action=""></form>
<script type="text/javascript">
    let validationFailedMessage = 'Unable to autosave: Measurements must be numeric and observation dates for each measurement are required.';
    const unavailable = document.getElementById('unavailable-choices');
    const captureRevision = bindFormChoiceHistory(document.getElementById('frmP1'), unavailable,
        () => formsTimedAutosaver?.formChangedEvent());
    const formsTimedAutosaver = unavailable ? null : new RevisionedFormAutosave({
        formId: 'frmP1', interval: 10000, endpoint: '<%=request.getContextPath()%>/form/formname',
        validate: () => {
            formsTimedAutosaver.validationFailedMessage = checkMeasures()
                ? 'Unable to autosave: ${carlos:forJavaScript(rourkeStartOfPregnancyError)}' : validationFailedMessage;
            return !findEntryError();
        },
        invalidMessage: validationFailedMessage, status: 'saveMessageDiv', captureRevision
    });

    function restoreSaveStatus() {
        document.getElementById('rourkeSaveStatus').textContent = '';
        document.getElementById('frmP1').removeAttribute('aria-busy');
    }

    function onSave() {
        return saveRourkeForm('save', "<fmt:message key='global.msgWannaSave'/>");
    }

    function onSaveExit() {
        return saveRourkeForm('exit', "<fmt:message key='global.msgSaveExit'/>");
    }

    function saveRourkeForm(action, confirmation) {
        // Print already saves edits made while it waits. A second POST would create another record.
        if (printWaiting) {
            formsTimedAutosaver.setMessageDivs('${carlos:forJavaScript(rourkePreparingPrintMessage)}');
            return false;
        }
        if (unavailable || formsTimedAutosaver.manualBlocked()) return false;
        const entryError = findEntryError();
        if (entryError) {
            alert(entryError);
        } else if (confirm(confirmation)) {
            reset();
            document.getElementById("frmP1").action += "?submit=" + action;
            document.getElementById('rourkeSaveStatus').textContent = '<carlos:encode value="${rourkeSavingMessage}" context="javascript"/>';
            document.getElementById('frmP1').setAttribute('aria-busy', 'true');
            formsTimedAutosaver.submitManual(action, restoreSaveStatus);
        }
        return false;
    }

    let limitRowsTextAreas = document.getElementsByClassName('limit-rows');
    Array.from(limitRowsTextAreas).forEach(function (element) {
        element.addEventListener('keydown', onNoNewLineTextareaKeyDown);
    });


    function onNoNewLineTextareaKeyDown(event) {
        if (event.keyCode === 13 && !event.shiftKey) { // disable hitting enter on textarea
            event.preventDefault();
        }
    }

    function selectAllOkRadioButtons(column) {
        if (unavailable) return false;
        const columnIndex = jQuery(column).index() + 1;
        let columnCellCount = 0;
        for (let i = 0; i < columnIndex; i++) {
            const prevColspan = parseInt(jQuery(column).prevAll().eq(i).attr('colspan')) || 1;
            columnCellCount += prevColspan;
        }

        jQuery(column).closest('table').find('tbody tr').each(function () {
            let colCount = 0;
            jQuery(this).find('td').each(function () {
                const colspan = jQuery(this).attr('colspan');
                if (colspan === undefined || colspan === false) {
                    colCount += 1;
                } else {
                    colCount += parseInt(colspan);
                }
                if (colCount >= columnCellCount) {
                    jQuery(this).find('input[type="radio"][id$="Ok"]').each(function () {
                        jQuery(this).prop('checked', true);
                        if (typeof jQuery(this).attr('onclick') !== 'undefined') {
                            jQuery(this).click();
                        }
                    });
                    return false; // Break out of the loop
                }
            });
        });
    }
</script>
</body>
</html>
