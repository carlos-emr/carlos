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

    Modifications by CARLOS Contributors, 2026.
    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<!DOCTYPE html>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="demographic.demographiclabelprintsetting.msgPx" var="pxLabel"/>
<fmt:message key="demographic.demographiclabelprintsetting.msgLabel" var="labelWord"/>
<fmt:message key="demographic.demographiclabelprintsetting.msgNumeberOfLabel" var="countWord"/>
<fmt:message key="demographic.demographiclabelprintsetting.btnPrintPreviewPrint" var="previewPrintLabel"/>
<fmt:message key="global.btnBack" var="backLabel"/>

<html lang="${pageContext.request.locale.language}">
<head>
    <carlos:scriptPolicy/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="demographic.demographiclabelprintsetting.title"/></title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/css/demographic/demographiclabelprintsetting.css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/demographic/demographiclabelprintsetting.js" defer="defer"/>
</head>
<body>
<h4><fmt:message key="demographic.demographiclabelprintsetting.msgMainLabel"/></h4>

<c:if test="${not page.found}">
    <fmt:message key="demographic.demographiclabelprintsetting.msgFailed"/>
</c:if>

<form method="post" name="labelprint" action="${pageContext.request.contextPath}/demographic/ViewDemographicPrintDemographic">
    <div class="card card-body bg-body-tertiary">
        <table class="label-settings-table">
            <thead>
            <tr class="label-settings-header">
                <th scope="col"><fmt:message key="demographic.demographiclabelprintsetting.msgLabel"/></th>
                <th scope="col"><fmt:message key="demographic.demographiclabelprintsetting.msgNumeberOfLabel"/></th>
                <th scope="col">
                    <fmt:message key="demographic.demographiclabelprintsetting.msgLocation"/>
                    <input type="hidden" name="address" value="${carlos:forHtmlAttribute(page.address)}"/>
                    <input type="hidden" name="chart_no" value="${carlos:forHtmlAttribute(page.chartNo)}"/>
                    <input type="hidden" name="city" value="${carlos:forHtmlAttribute(page.city)}"/>
                    <input type="hidden" name="dob" value="${carlos:forHtmlAttribute(page.dob)}"/>
                    <input type="hidden" name="first_name" value="${carlos:forHtmlAttribute(page.firstName)}"/>
                    <input type="hidden" name="hin" value="${carlos:forHtmlAttribute(page.hin)}"/>
                    <input type="hidden" name="last_name" value="${carlos:forHtmlAttribute(page.lastName)}"/>
                    <input type="hidden" name="phone" value="${carlos:forHtmlAttribute(page.phone)}"/>
                    <input type="hidden" name="phone2" value="${carlos:forHtmlAttribute(page.phone2)}"/>
                    <input type="hidden" name="postal" value="${carlos:forHtmlAttribute(page.postal)}"/>
                    <input type="hidden" name="providername" value="${carlos:forHtmlAttribute(page.providerName)}"/>
                    <input type="hidden" name="province" value="${carlos:forHtmlAttribute(page.province)}"/>
                    <input type="hidden" name="sex" value="${carlos:forHtmlAttribute(page.sex)}"/>
                    <input type="hidden" name="age" value="${carlos:forHtmlAttribute(page.ageText)}"/>
                </th>
            </tr>
            </thead>
            <tbody>
            <tr>
                <td class="align-center">
                    <table role="presentation" class="label-preview-outer">
                        <tr>
                            <td class="label-preview-box">
                                <span id="copytext1" class="copytext">
                                    <b><carlos:encode value="${page.lastName}"/>,&nbsp;<carlos:encode value="${page.firstName}"/></b><br/>
                                    &nbsp;&nbsp;&nbsp;&nbsp;<carlos:encode value="${page.hin}"/><br/>
                                    &nbsp;&nbsp;&nbsp;&nbsp;<carlos:encode value="${page.dob}"/>&nbsp;<carlos:encode value="${page.sex}"/><br/>
                                    <br/>
                                    <b><carlos:encode value="${page.lastName}"/>,&nbsp;<carlos:encode value="${page.firstName}"/></b><br/>
                                    &nbsp;&nbsp;&nbsp;&nbsp;<carlos:encode value="${page.hin}"/><br/>
                                    &nbsp;&nbsp;&nbsp;&nbsp;<carlos:encode value="${page.dob}"/>&nbsp;<carlos:encode value="${page.sex}"/><br/>
                                </span>
                            </td>
                        </tr>
                    </table>
                </td>
                <td class="label-count-cell">
                    <button type="button" class="link-button" data-on-click="label-setting.new-patient">
                        <fmt:message key="demographic.demographiclabelprintsetting.btnNewPatientLabel"/>
                    </button><br/><br/>
                    <input type="checkbox" id="label1checkbox" name="label1checkbox" value="checked" aria-label="${carlos:forHtmlAttribute(labelWord)} 1"/>
                    <input type="text" id="label1no" name="label1no" size="2" maxlength="2" aria-label="${carlos:forHtmlAttribute(countWord)} 1"
                           value="${carlos:forHtmlAttribute(page.label1No)}"/>
                </td>
                <td rowspan="5" class="label-location-cell">
                    <div class="mb-3">
                        <label class="form-label" for="labelLeft"><fmt:message key="demographic.demographiclabelprintsetting.formLeft"/>:</label>
                        <div>
                            <input type="text" id="labelLeft" class="form-control form-control-sm d-inline-block w-auto" name="left"
                                   placeholder="${carlos:forHtmlAttribute(pxLabel)}"
                                   maxlength="3" value="${carlos:forHtmlAttribute(page.labelLeft)}"/>&nbsp;<carlos:encode value="${pxLabel}"/>
                        </div>
                    </div>
                    <div class="mb-3">
                        <label class="form-label" for="labelTop"><fmt:message key="demographic.demographiclabelprintsetting.formTop"/>:</label>
                        <div>
                            <input type="text" id="labelTop" class="form-control form-control-sm d-inline-block w-auto" name="top" maxlength="3"
                                   value="${carlos:forHtmlAttribute(page.labelTop)}"
                                   placeholder="${carlos:forHtmlAttribute(pxLabel)}"/>&nbsp;<carlos:encode value="${pxLabel}"/>
                        </div>
                    </div>
                    <div class="mb-3">
                        <label class="form-label" for="labelHeight"><fmt:message key="demographic.demographiclabelprintsetting.formHeight"/>:</label>
                        <div>
                            <input type="text" id="labelHeight" class="form-control form-control-sm d-inline-block w-auto" name="height" maxlength="3"
                                   value="${carlos:forHtmlAttribute(page.labelHeight)}"
                                   placeholder="${carlos:forHtmlAttribute(pxLabel)}"/>&nbsp;<carlos:encode value="${pxLabel}"/>
                        </div>
                    </div>
                    <div class="mb-3">
                        <label class="form-label" for="labelGap"><fmt:message key="demographic.demographiclabelprintsetting.formGap"/>:</label>
                        <div>
                            <input type="text" id="labelGap" class="form-control form-control-sm d-inline-block w-auto" name="gap" size="3" maxlength="3"
                                   value="${carlos:forHtmlAttribute(page.labelGap)}"
                                   placeholder="${carlos:forHtmlAttribute(pxLabel)}"/>&nbsp;<carlos:encode value="${pxLabel}"/>
                        </div>
                    </div>
                </td>
            </tr>
            <tr>
                <td class="align-center">
                    <table role="presentation" class="label-preview-outer">
                        <tr>
                            <td class="label-preview-box">
                                <span id="copytext2" class="copytext">
                                    <b><carlos:encode value="${page.lastName}"/>,&nbsp;<carlos:encode value="${page.firstName}"/>&nbsp;<carlos:encode value="${page.chartNo}"/></b><br/>
                                    <carlos:encode value="${page.address}"/><br/>
                                    <carlos:encode value="${page.city}"/>,&nbsp;<carlos:encode value="${page.province}"/>,&nbsp;<carlos:encode value="${page.postal}"/><br/>
                                    <fmt:message key="demographic.demographiclabelprintsetting.msgHome"/>:&nbsp;<carlos:encode value="${page.phone}"/><br/>
                                    <carlos:encode value="${page.dob}"/>&nbsp;<carlos:encode value="${page.sex}"/><br/>
                                    <carlos:encode value="${page.hin}"/><br/>
                                    <fmt:message key="demographic.demographiclabelprintsetting.msgBus"/>:<c:choose><c:when test="${empty page.phone2}">&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;</c:when><c:otherwise><carlos:encode value="${page.phone2}"/>&nbsp;</c:otherwise></c:choose>&nbsp;
                                    <fmt:message key="demographic.demographiclabelprintsetting.msgDr"/>&nbsp;<carlos:encode value="${page.providerName}"/><br/>
                                </span>
                            </td>
                        </tr>
                    </table>
                </td>
                <td class="label-count-cell">
                    <input type="checkbox" id="label2checkbox" name="label2checkbox" value="checked" checked aria-label="${carlos:forHtmlAttribute(labelWord)} 2"/>
                    <input type="text" id="label2no" name="label2no" size="2" maxlength="2" aria-label="${carlos:forHtmlAttribute(countWord)} 2"
                           value="${carlos:forHtmlAttribute(page.label2No)}"/>
                </td>
            </tr>
            <tr>
                <td class="align-center">
                    <table role="presentation" class="label-preview-outer">
                        <tr>
                            <td class="label-preview-box">
                                <span id="copytext3" class="copytext">
                                    <carlos:encode value="${page.lastName}"/>,&nbsp;<carlos:encode value="${page.firstName}"/><br/>
                                    <carlos:encode value="${page.address}"/><br/>
                                    <carlos:encode value="${page.city}"/>,&nbsp;<carlos:encode value="${page.province}"/>,&nbsp;<carlos:encode value="${page.postal}"/><br/>
                                </span>
                            </td>
                        </tr>
                    </table>
                </td>
                <td class="label-count-cell">
                    <input type="checkbox" id="label3checkbox" name="label3checkbox" value="checked" aria-label="${carlos:forHtmlAttribute(labelWord)} 3"/>
                    <input type="text" id="label3no" name="label3no" size="2" maxlength="2" aria-label="${carlos:forHtmlAttribute(countWord)} 3"
                           value="${carlos:forHtmlAttribute(page.label3No)}"/>
                </td>
            </tr>
            <tr>
                <td class="align-center">
                    <table role="presentation" class="label-preview-outer">
                        <tr>
                            <td class="label-preview-box">
                                <span id="copytext4" class="copytext">
                                    <carlos:encode value="${page.firstName}"/>&nbsp;<carlos:encode value="${page.lastName}"/><br/>
                                    <carlos:encode value="${page.address}"/><br/>
                                    <carlos:encode value="${page.city}"/>,&nbsp;<carlos:encode value="${page.province}"/>,&nbsp;<carlos:encode value="${page.postal}"/><br/>
                                </span>
                            </td>
                        </tr>
                    </table>
                </td>
                <td class="label-count-cell">
                    <input type="checkbox" id="label4checkbox" name="label4checkbox" value="checked" aria-label="${carlos:forHtmlAttribute(labelWord)} 4"/>
                    <input type="text" id="label4no" name="label4no" size="2" maxlength="2" aria-label="${carlos:forHtmlAttribute(countWord)} 4"
                           value="${carlos:forHtmlAttribute(page.label4No)}"/>
                </td>
            </tr>
            <tr>
                <td class="align-center">
                    <table role="presentation" class="label-preview-outer">
                        <tr>
                            <td class="label-preview-box">
                                <span id="copytext5" class="copytext">
                                    <carlos:encode value="${page.chartNo}"/> &nbsp;&nbsp;<carlos:encode value="${page.lastName}"/>, <carlos:encode value="${page.firstName}"/><br/>
                                    <carlos:encode value="${page.address}"/>, <carlos:encode value="${page.city}"/>, <carlos:encode value="${page.province}"/>, <carlos:encode value="${page.postal}"/><br/>
                                    <carlos:encode value="${page.dob}"/> &nbsp;&nbsp;&nbsp;<carlos:encode value="${page.ageText}"/> <carlos:encode value="${page.sex}"/> &nbsp;<carlos:encode value="${page.hin}"/><br/>
                                    <carlos:encode value="${page.phone}"/>&nbsp;&nbsp;&nbsp;<c:choose><c:when test="${empty page.phone2}">&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;</c:when><c:otherwise><carlos:encode value="${page.phone2}"/>&nbsp;</c:otherwise></c:choose><br/>
                                    <carlos:encode value="${page.refDoc}"/>
                                </span>
                            </td>
                        </tr>
                    </table>
                </td>
                <td class="label-count-cell">
                    <input type="checkbox" id="label5checkbox" name="label5checkbox" value="checked" aria-label="${carlos:forHtmlAttribute(labelWord)} 5"/>
                    <input type="text" id="label5no" name="label5no" size="2" maxlength="2" aria-label="${carlos:forHtmlAttribute(countWord)} 5"
                           value="${carlos:forHtmlAttribute(page.label5No)}"/>
                </td>
            </tr>
            <tr>
                <td class="label-actions-cell" colspan="3"><br/>
                    <input type="submit" name="Submit" class="btn btn-primary"
                           value="${carlos:forHtmlAttribute(previewPrintLabel)}"/>
                    <input type="button" class="btn btn-link" name="button"
                           value="${carlos:forHtmlAttribute(backLabel)}"
                           data-on-click="label-setting.close"/>
                </td>
            </tr>
            </tbody>
        </table>
    </div>
</form>
</body>
</html>