<%--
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
    Preview2.jsp: prescription print preview (CARLOS Rx).

    Renders the printable prescription from RxPreviewViewModel populated by
    PrintedPrescriptionController. Keeps the non-write /carlosrx/ViewPreview2 form action.

    @since 2004-02-05
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="dms.incomingDocs.page" var="pageLabel"/>
<fmt:message key="dms.incomingDocs.of" var="ofLabel"/>
<fmt:message key="RxPreview.msgTel" var="msgTel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
    <head>
        <meta charset="UTF-8">
        <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
        <title><fmt:message key="RxPreview.title"/></title>
        <style media="print">
            .noprint {
                display: none;
            }

            @page {
                margin: 10mm;
                @bottom-center {
                    content: "${carlos:forCssString(pageLabel)} " counter(page) " ${carlos:forCssString(ofLabel)} " counter(pages);
                    font: 9pt Arial, sans-serif;
                }
            }

            body { margin: 0; }
            #pwTable {
                overflow-wrap: anywhere;
                width: 400px;
                height: 500px;
                border: 2px outset gray;
                border-collapse: collapse;
            }
            :where(#pwTable) th, :where(#pwTable) td { padding: 10px; }
            .rxDetails .rx-contacts { height: 100px; }
            .rxDetails tr:first-child th:first-child { width: 100px; }
            .rxDetails th[colspan] { height: 75px; }
            tfoot td { height: 25px; }
            tfoot tr:first-child td:first-child { width: 25%; }
            tfoot tr:first-child td:last-child { width: 75%; }
            tfoot td[colspan] { height: 55px; }
            #pharmInfo:not(:empty) { clear: both; margin-top: 4px; }
            #additNotes:empty {
                display: none;
            }

            /* Chromium only repeats table groups below a quarter of the printable height.
               Contact details and optional clinic material stay in the body, outside those groups. */
            #pwTable thead th {
                padding: 3px;
            }
            #pwTable .rxExtras,
            #pwTable .rxDetails {
                break-inside: avoid;
            }
            #pwTable .rxExtras img {
                max-width: 100%;
                height: auto;
            }
        </style>
        <style id="compactPrint" media="print and (max-height: 230mm)">
            /* Keep the page footer clear. The compact preflight in actions.js uses these margins. */
            @page { margin: 6mm 6mm 10mm; }
            #pwTable {
                width: 100%;
                height: auto;
                table-layout: fixed;
            }
            #pwTable .rxDetails tr {
                display: table-cell;
                vertical-align: top;
                width: 50%;
                border-bottom: 2px solid;
            }
            #pwTable .rxDetails th {
                display: block;
                width: auto;
                height: auto;
                border: none;
                padding: 3px;
            }
            /* Keep clinic and patient/pharmacy details in balanced columns. On A6 an
               oversized header can leave the first signed sheet without a medication. */
            #pwTable .rxDetails th, #pwTable .rxDetails th * {
                font-size: 10px;
                line-height: 1.1;
            }
            #pwTable .rxDetails tr:first-child th:first-child {
                float: left;
            }
            #halfLetterPrint img {
                width: 32px;
            }
            #pwTable .rxDetails span:not(.noprint) {
                display: block;
                float: none !important;
            }
            #pwTable .rxExtras td {
                padding: 2px;
            }
            #pwTable tfoot td {
                height: auto;
                padding: 1px 3px;
            }
            #pwTable tfoot td:has(#signature) {
                font-size: 0;
            }
            #signature {
                width: min(100%, 180px) !important;
                height: auto !important;
                aspect-ratio: 5 / 1;
            }
        </style>
        <style media="all">
            .rxDetails th { vertical-align: top; }
            tfoot tr, .rxExtras tr:has(#additNotes), .rx-promotion { vertical-align: bottom; }
            .rx-promotion { text-align: center; }

            #pwTable .rxExtras img[alt="qr_code"] {
                float: right;
                margin-left: 4px;
                width: min(42%, 170px);
            }

            html {
                overscroll-behavior: none;
            }

            * {
                font-family: Arial, "Helvetica Neue", Helvetica, sans-serif !important;
                font-size: 12px;
                -webkit-font-smoothing: antialiased;
                -moz-osx-font-smoothing: grayscale;
            }

            #fax-success {
                color: green;
            }

            th {
                border-bottom: 2px solid;
                text-align: left;
            }
        </style>
        <style id="paperSize" media="print"></style>
        <carlos:stylesheet href="/carlosrx/print/preview.css" media="screen"/>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/rx/preview.js" defer="defer"/>
    </head>
    <body>
    <form action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/carlosrx/ViewPreview2" method="post" id="preview2Form"
          data-print-review="${carlos:forHtmlAttribute(preview.printReview)}"
          data-script-id="${carlos:forHtmlAttribute(preview.scriptId)}">
        <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(preview.demographicNo)}"/>
        <input type="hidden" name="previewReview" value="${carlos:forHtmlAttribute(preview.printReview)}"/>
        <input type="hidden" name="previewSignatureId" value=""/>
        <input type="hidden" name="previewCommentHash" value=""/>
        <table id="pwTable">
            <thead>
                <c:if test="${preview.hasVoidedOrder}">
                    <tr><th colspan="2" id="voidedOrder" role="alert"><fmt:message key="carlosrx.print.voidedOrder"/></th></tr>
                </c:if>
                <tr>
                    <th colspan="2">
                        <span style="float:right"><carlos:encode value="${preview.rxDateLong}" context="html"/></span>
                        <carlos:encode value="${preview.patientFirstName}" context="html"/> <carlos:encode value="${preview.patientSurname}" context="html"/>
                        <c:if test="${empty preview.infirmaryAddress}">
                            <br><span id="printClinicName"><carlos:encode value="${preview.clinicDisplayName}" context="html"/></span>
                        </c:if>
                    </th>
                </tr>
            </thead>
            <tbody class="rxDetails">
            <tr>
                <th scope="col">
                    <button type="button" id="halfLetterPrint" disabled="disabled" title="Print in a half letter size paper"
                            style="border:0;background:transparent;padding:0;cursor:pointer"
                            data-method="${carlos:forHtmlAttribute(preview.halfLetterMethod)}"
                            data-on-click="rx-preview.half-letter">
                        <img src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/rx.gif" alt="Print prescription on half-letter paper"/>
                    </button>
                    <input type="hidden" name="doctorName" value="${carlos:forHtmlAttribute(preview.doctorName)}"/>
                    <c:choose>
                        <c:when test="${empty preview.infirmaryAddress}">
                            <input type="hidden" name="clinicName" value="${carlos:forHtmlAttribute(preview.clinicTitleHidden)}"/>
                        </c:when>
                        <c:otherwise>
                            <input type="hidden" name="clinicName" value="${carlos:forHtmlAttribute(preview.infirmaryAddress)}"/>
                        </c:otherwise>
                    </c:choose>
                    <input type="hidden" name="clinicPhone" value="${carlos:forHtmlAttribute(preview.clinicPhone)}"/>
                    <input type="hidden" id="finalFax" name="clinicFax" value="${carlos:forHtmlAttribute(preview.clinicFaxHidden)}"/>
                    <input type="hidden" name="patientName" value="${carlos:forHtmlAttribute(preview.patientFirstName)} ${carlos:forHtmlAttribute(preview.patientSurname)}"/>
                    <input type="hidden" name="patientDOB" value="${carlos:forHtmlAttribute(preview.patientDob)}"/>
                    <input type="hidden" name="faxPharmacyId" value="${carlos:forHtmlAttribute(preview.pharmacyId)}"/>
                    <input type="hidden" name="pharmaFax" value="${carlos:forHtmlAttribute(preview.pharmaFax)}"/>
                    <input type="hidden" name="pharmaName" value="${carlos:forHtmlAttribute(preview.pharmaName)}"/>
                    <input type="hidden" name="pracNo" value="${carlos:forHtmlAttribute(preview.pracNo)}"/>
                    <input type="hidden" name="showPatientDOB" value="${carlos:forHtmlAttribute(preview.showPatientDob)}"/>
                    <input type="hidden" name="pdfId" id="pdfId" value=""/>
                    <input type="hidden" name="patientAddress" value="${carlos:forHtmlAttribute(preview.patientAddress)}"/>
                    <input type="hidden" name="patientCityPostal" value="${carlos:forHtmlAttribute(preview.patientCityPostal)}"/>
                    <input type="hidden" name="patientHIN" value="${carlos:forHtmlAttribute(preview.patientHin)}"/>
                    <input type="hidden" name="bandNumber" value="${carlos:forHtmlAttribute(preview.bandNumber)}"/>
                    <input type="hidden" name="patientPhone" value="${carlos:forHtmlAttribute(msgTel)}: ${carlos:forHtmlAttribute(preview.patientPhone)}"/>
                    <input type="hidden" name="rxDate" value="${carlos:forHtmlAttribute(preview.rxDateHidden)}"/>
                    <input type="hidden" name="sigDoctorName" value="${carlos:forHtmlAttribute(preview.doctorName)}"/>
                </th>
                <th id="rxContacts" class="rx-contacts">
                    <div id="clinicAddress">
                        <b><carlos:encode value="${preview.doctorName}" context="html"/></b><br>
                        <c:choose>
                            <c:when test="${empty preview.infirmaryAddress}">
                                <span class="noprint"><carlos:encode value="${preview.clinicDisplayName}" context="html"/><br></span>
                                <carlos:encode value="${preview.clinicAddress}" context="html"/><br>
                                <carlos:encode value="${preview.clinicCity}" context="html"/>&nbsp;&nbsp;<carlos:encode value="${preview.clinicProvince}" context="html"/>&nbsp;&nbsp;<carlos:encode value="${preview.clinicPostal}" context="html"/>
                                <c:if test="${not empty preview.pracNo}">
                                    <br><fmt:message key="RxPreview.PractNo"/>:<carlos:encode value="${preview.pracNo}" context="html"/>
                                </c:if>
                                <br>
                                <fmt:message key="RxPreview.msgTel"/>: <carlos:encode value="${preview.clinicPhone}" context="html"/><br>
                                <c:if test="${preview.rxFaxEnabled}">
                                    <fmt:message key="RxPreview.msgFax"/>: <carlos:encode value="${preview.clinicFax}" context="html"/><br>
                                </c:if>
                            </c:when>
                            <c:otherwise>
                                <carlos:encode value="${preview.infirmaryAddress}" context="html"/><br>
                                <fmt:message key="RxPreview.msgTel"/>: <carlos:encode value="${preview.clinicPhone}" context="html"/><br>
                                <c:if test="${preview.rxFaxEnabled}">
                                    <fmt:message key="RxPreview.msgFax"/>: <carlos:encode value="${preview.clinicFax}" context="html"/>
                                </c:if>
                            </c:otherwise>
                        </c:choose>
                    </div>
                </th>
            </tr>
            <tr>
                <th colspan="2">
                    <span style="float: left">
                        <span class="noprint"><carlos:encode value="${preview.patientFirstName}" context="html"/> <carlos:encode value="${preview.patientSurname}" context="html"/></span>
                        <c:choose>
                            <c:when test="${preview.showPatientDob}">
                                <fmt:message key="RxPreview.msgDOB"/> <carlos:encode value="${preview.patientDob}" context="html"/><br>
                            </c:when>
                            <c:otherwise>
                                <br class="noprint">
                            </c:otherwise>
                        </c:choose>
                        <carlos:encode value="${preview.patientAddress}" context="html"/><br>
                        <carlos:encode value="${preview.patientCityPostal}" context="html"/><br>
                        <carlos:encode value="${preview.patientPhone}" context="html"/><br>
                        <c:if test="${preview.showRxBandNumber and not empty preview.bandNumber}">
                            <span class="rx-paper-only"><br/>
                                <b><fmt:message key="io.github.carlos_emr.carlos.rx.bandNumber"/></b>
                                <carlos:encode value="${preview.bandNumber}" context="html"/>
                            </span>
                        </c:if>
                        <b>
                            <c:if test="${preview.showRxHin}">
                                <fmt:message key="io.github.carlos_emr.carlos.rx.hin"/><carlos:encode value="${preview.patientHin}" context="html"/>
                            </c:if>
                        </b><br>
                    </span>
                    <span class="noprint" style="float:right">
                        <carlos:encode value="${preview.rxDateLong}" context="html"/>
                    </span>
                    <div id="pharmInfo"></div>
                </th>
            </tr>
            </tbody>
            <tfoot>
            <c:if test="${not preview.hasVoidedOrder}">
                <tr>
                    <td><fmt:message key="RxPreview.msgSignature"/>:</td>
                    <td style="border-bottom: 2px solid;">
                        <img id="signature" data-signature-id="${carlos:forHtmlAttribute(preview.signatureId)}"
                             style="width:300px; height:60px" src="${carlos:forHtmlAttribute(preview.signatureUrl)}"
                             alt="digital_signature"/>
                        <input type="hidden" name="imgFile" id="imgFile" value=""/>
                        &nbsp;
                    </td>
                </tr>
            </c:if>
            <tr>
                <td>
                    <%-- Topaz signature pad support removed - HTML5 signature capture is now standard --%>
                </td>
                <td>
                    &nbsp; <carlos:encode value="${preview.doctorName}" context="html"/>
                    <c:if test="${not empty preview.pracNo and preview.pracNo ne 'null'}">
                        <br>
                        &nbsp;<fmt:message key="RxPreview.PractNo"/> <carlos:encode value="${preview.pracNo}" context="html"/>
                    </c:if>
                </td>
            </tr>
            <c:if test="${preview.reprint}">
                <tr>
                    <td colspan="2">
                        <span style="float:right; font-size:10px;">
                            <fmt:message key="RxPreview.msgReprintBy"/> <carlos:encode value="${preview.reprintedBy}" context="html"/> <br>
                            <fmt:message key="RxPreview.msgOrigPrinted"/>:&nbsp;<c:choose>
                                <c:when test="${empty preview.originalPrintDate}">
                                    <fmt:message key="WriteScript.msgUnknown"/>
                                </c:when>
                                <c:otherwise>
                                    <carlos:encode value="${preview.originalPrintDate}" context="html"/>
                                </c:otherwise>
                            </c:choose><br>
                            <fmt:message key="RxPreview.msgTimesPrinted"/>:&nbsp;<carlos:encode value="${preview.numPrints}" context="html"/>
                        </span>
                        <input type="hidden" name="origPrintDate" value="${carlos:forHtmlAttribute(preview.originalPrintDate)}"/>
                        <input type="hidden" name="numPrints" value="${carlos:forHtmlAttribute(preview.numPrints)}"/>
                        <input type="hidden" name="rxReprint" value="true"/>
                    </td>
                </tr>
            </c:if>
            </tfoot>
            <tbody>
            <c:forEach var="med" items="${preview.medications}">
                <c:if test="${med.lastDrug}">
                    </tbody>
                    <tbody class="rxExtras">
                </c:if>
                <tr style="page-break-inside: avoid;">
                    <td colspan="2">
                        <c:if test="${med.showQr}">
                            <img id="prescriptionQr" hidden="hidden" data-url="${carlos:forHtmlAttribute(med.qrUrl)}" alt="qr_code"/>
                        </c:if>
                        <input type="hidden" name="previewMedication" value="${carlos:forHtmlAttribute(med.rawOutLine)}"/>
                        <div class="rx-directions">
                            <c:if test="${med.error}">
                                <span style="color:red;font-size:16px;font-weight:bold">An error occurred, please write a new prescription.</span><br />
                            </c:if>
                            <c:forEach var="line" items="${med.lines}" varStatus="lineStatus"><carlos:encode value="${line}" context="html"/><c:if test="${not lineStatus.last}"><br /></c:if></c:forEach>
                        </div>
                    </td>
                </tr>
            </c:forEach>
            <tr>
                <c:choose>
                    <c:when test="${preview.hasVoidedOrder}">
                        <td colspan="2" style="white-space: pre-wrap"><carlos:encode value="${preview.historyComment}" context="html"/></td>
                    </c:when>
                    <c:otherwise>
                        <td colspan="2" id="additNotes"></td>
                    </c:otherwise>
                </c:choose>
            </tr>
            <input type="hidden" name="rx" value="${carlos:forHtmlAttribute(preview.rxForPdf)}"/>
            <input type="hidden" name="rx_no_newlines" value="${carlos:forHtmlAttribute(preview.rxNoNewlines)}"/>
            <input type="hidden" name="additNotes" value=""/>
            <c:forEach var="footerRow" items="${preview.rxFooterRows}">
                <c:choose>
                    <c:when test="${not empty footerRow.cssClass}"><tr class="${carlos:forHtmlAttribute(footerRow.cssClass)}"></c:when>
                    <c:otherwise><tr></c:otherwise>
                </c:choose>
                    <c:forEach var="footerCell" items="${footerRow.cells}">
                        <c:choose>
                            <c:when test="${not empty footerCell.colspan and not empty footerCell.cssClass}">
                                <td colspan="${carlos:forHtmlAttribute(footerCell.colspan)}" class="${carlos:forHtmlAttribute(footerCell.cssClass)}"><carlos:encode value="${footerCell.text}" context="html"/></td>
                            </c:when>
                            <c:when test="${not empty footerCell.colspan}">
                                <td colspan="${carlos:forHtmlAttribute(footerCell.colspan)}"><carlos:encode value="${footerCell.text}" context="html"/></td>
                            </c:when>
                            <c:when test="${not empty footerCell.cssClass}">
                                <td class="${carlos:forHtmlAttribute(footerCell.cssClass)}"><carlos:encode value="${footerCell.text}" context="html"/></td>
                            </c:when>
                            <c:otherwise>
                                <td><carlos:encode value="${footerCell.text}" context="html"/></td>
                            </c:otherwise>
                        </c:choose>
                    </c:forEach>
                </tr>
            </c:forEach>
            <c:if test="${not empty preview.promoText}">
                <tr class="rx-promotion">
                    <td colspan="2" style="font-size: 9px">
                        <carlos:encode value="${preview.promoText}" context="html"/>
                    </td>
                </tr>
            </c:if>
            </tbody>
        </table>
        <div class="noprint" id="faxDisclaimer" hidden="hidden"><carlos:encode value="${preview.faxDisclaimer}" context="html"/></div>
    </form>
    </body>
</html>
