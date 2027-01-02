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
<html lang="${pageContext.response.locale.language}">



    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="form.formBCAR2020pg1.title"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">

        <carlos:stylesheet media="all" href="/share/calendar/calendar.css" title="win2k-cold-1"/>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/css/multiselect-dropdown.css"/>
        <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
        <carlos:stylesheet href="/css/formBCAR2020.css"/>

        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <fmt:message key="global.javascript.calendar" var="calendarTexts"/>
        <carlos:script src="/share/calendar/lang/${calendarTexts}" defer="defer"/>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <%-- The measurement dialog loads its own jQuery. Include it before this page's jQuery, jQuery UI and
             plugins (the order Rourke 2020 uses): included after them, it replaced the jQuery they had attached
             to, so the page's start-up failed on .dialog and Save never became enabled (issue #4919). --%>
        <%@ include file="demographicMeasurementModal.jsp" %>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
        <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
        <carlos:script src="/js/multiselect-dropdown.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
        <carlos:script src="/js/jquery.are-you-sure.js" defer="defer"/>
        <carlos:script src="/js/formBCAR2020Record.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosBcar2020Page.js" defer="defer"/>

        <!-- Field Naming Scheme throughout BCAR2020
                c_XXXX Is a checkbox field
                d_XXXX Is a textbox field containing a date
                t_XXXX Is a textbox field containing text
                s_XXXX Is a drop down field (select field)
        -->
    </head>

<body bgproperties="fixed">
    <div id="maincontent" class="flex-container">
<div id="content_bar" class="innertube">
            <form action="${pageContext.request.contextPath}/form/BCAR2020Save" method="post" data-start="bcar2020" data-settings="${carlos:forJsonAttribute(page.settings)}">
                <input type="hidden" id="demographicNo" name="demographicNo" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
                <input type="hidden" id="formId" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
                <input type="hidden" name="provider_no" value="${carlos:forHtmlAttribute(page.providerNo)}"/>
                <input type="hidden" id="user" name="provNo" value="${carlos:forHtmlAttribute(page.provNo)}"/>

                <input type="hidden" name="forwardTo" value="${carlos:forHtmlAttribute(page.pageNo)}"/>
                <input type="hidden" name="pageNo" value="${carlos:forHtmlAttribute(page.pageNo)}"/>
                <input type="hidden" name="formCreated" value="${carlos:forHtmlAttribute(page.values['formCreated'])}"/>

                <input type="hidden" id="printPg1" name="printPg1" value=""/>
                <input type="hidden" id="printPg2" name="printPg2" value=""/>
                <input type="hidden" id="printPg3" name="printPg3" value=""/>
                <input type="hidden" id="printPg4" name="printPg4" value=""/>
                <input type="hidden" id="printPg5" name="printPg5" value=""/>
                <input type="hidden" id="printPg6" name="printPg6" value=""/>

                <!-- Option Header -->
                <table class="sectionHeader hidePrint">
                    <tr>
                        <td align="left" rowspan="2" width="58%" style="padding:10px !important;">
                            <input type="submit" class="btn btn-primary" data-bcar-button="save" data-on-click="bcar2020.save" value="<fmt:message key='global.save'/>"/>
                            <input type="submit" class="btn btn-secondary" data-bcar-button="save-exit" data-on-click="bcar2020.save-exit" value="<fmt:message key='global.saveExit'/>"/>

                            <input type="submit" class="btn btn-danger" data-bcar-button="exit" data-on-click="bcar2020.exit" value="<fmt:message key='global.btnExit'/>"/>
                            <input type="submit" class="btn btn-secondary" data-on-click="bcar2020.print" value="<fmt:message key='global.btnPrint'/>"/>
                            <span style="display:none"><input id="printBtn" type="submit" value="PrintIt"/></span>

                        </td>
                        <td align="right" rowspan="2" width="5%" valign="top">
                            <b>
                                <fmt:message key="form.formBCAR2020pg3.label.edit"/>
                            </b>
                        </td>
                        <td align="right" width="37%">
                            <b>
                                <a href="#" data-on-click="bcar2020.page-change" data-page-no="1"><fmt:message key="form.formBCAR2020pg3.link.part1"/></a>
                            </b>
                            |
                            <a href="#" data-on-click="bcar2020.page-change" data-page-no="2"><fmt:message key="form.formBCAR2020pg3.link.part2page1"/></a>
                            |
                            <a href="#" data-on-click="bcar2020.page-change" data-page-no="3"><fmt:message key="form.formBCAR2020pg3.link.part2page2"/></a>
                        </td>
                    </tr>
                    <tr>
                        <td align="right">
                            <a href="#" data-on-click="bcar2020.page-change" data-page-no="6" class="small10"><fmt:message key="form.formBCAR2020pg3.link.attachments"/></a>
                            |
                            <a href="#" data-on-click="bcar2020.page-change" data-page-no="4" class="small10"><fmt:message key="form.formBCAR2020pg3.link.referencePage1"/></a>
                            |
                            <a href="#" data-on-click="bcar2020.page-change" data-page-no="5" class="small10"><fmt:message key="form.formBCAR2020pg3.link.referencePage2"/></a>
                        </td>
                    </tr>
                </table>

                <!-- Page Heading -->
                <table border="0">
                    <tr>
                        <th align="left"><fmt:message key="form.formBCAR2020pg1.heading.record"/> <font size="-2"><fmt:message key="form.formBCAR2020pg3.heading.subtitle"/></font></th>
                    </tr>
                </table>

                <table border="0" class="small9">
                    <tr>
                        <td width="60%">
                            <!-- Demographics and Background-->
                            <table border="1">
                                <tr>
                                    <td width="50%" colspan="2">
                                        <span class="title">1.</span> <fmt:message key="form.formBCAR2020pg1.label.primaryCareProvider"/><br/>
                                        <input type="text" name="t_primaryCareProvider" style="width: 100%" size="30"
                                               maxlength="100"
                                               value="${carlos:forHtmlAttribute(page.values['t_primaryCareProvider'])}"/>
                                    </td>
                                    <td width="50%" colspan="2">
                                        <fmt:message key="form.formBCAR2020pg1.label.familyPhysician"/><br/>
                                        <input type="text" name="t_familyPhysician" style="width: 100%" size="30"
                                               maxlength="100"
                                               value="${carlos:forHtmlAttribute(page.values['t_familyPhysician'])}"/>
                                    </td>
                                </tr>
                                <tr>
                                    <td width="25%">
                                        <fmt:message key="form.formBCAR2020pg1.label.patientSurname"/><br/>
                                        <input type="text" name="t_patientSurname" style="width: 100%" size="30"
                                               maxlength="100"
                                               value="${carlos:forHtmlAttribute(page.values['t_patientSurname'])}"
                                               title="This field is readonly, please update the master demographic"
                                               readonly/>
                                    </td>
                                    <td width="25%">
                                        <fmt:message key="form.formBCAR2020pg1.label.patientGivenName"/><br/>
                                        <input type="text" name="t_patientGivenName" style="width: 100%" size="30"
                                               maxlength="100"
                                               value="${carlos:forHtmlAttribute(page.values['t_patientGivenName'])}"
                                               title="This field is readonly, please update the master demographic"
                                               readonly/>
                                    </td>
                                    <td width="25%">
                                        <fmt:message key="form.formBCAR2020pg1.label.dob"/> <span class="sub-text">(dd/mm/yyyy)</span><br/>
                                        <input type="text" name="t_patientDOB" style="width: 100%" size="30"
                                               maxlength="12"
                                               value="${carlos:forHtmlAttribute(page.values['t_patientDOB'])}"
                                               title="This field is readonly, please update the master demographic"
                                               readonly/>
                                    </td>
                                    <td width="25%">
                                        <fmt:message key="form.formBCAR2020pg1.label.ageAtEDD"/><br/>
                                        <input type="text" name="t_ageAtEDD" class="calcField"
                                               data-on-dblclick="bcar2020.calc-age-at-edd" data-edd="${carlos:forHtmlAttribute(page.values['d_confirmedEDD'])}"
                                               style="width: 100%" size="30" maxlength="10"
                                               value="${carlos:forHtmlAttribute(page.values['t_ageAtEDD'])}"/>
                                    </td>
                                </tr>
                                <tr>
                                    <td width="25%">
                                        <fmt:message key="form.formBCAR2020pg1.label.surnameAtBirth"/><br/>
                                        <input type="text" name="t_patientSurnameAtBirth" style="width: 100%" size="30"
                                               maxlength="100"
                                               value="${carlos:forHtmlAttribute(page.values['t_patientSurnameAtBirth'])}"/>
                                    </td>
                                    <td width="25%">
                                        <fmt:message key="form.formBCAR2020pg1.label.preferredNamePronoun"/><br/>
                                        <input type="text" name="t_patientPreferredName" style="width: 100%" size="30"
                                               maxlength="100"
                                               value="${carlos:forHtmlAttribute(page.values['t_patientPreferredName'])}"/>
                                    </td>
                                    <td width="25%">
                                        <fmt:message key="form.formBCAR2020pg1.label.languagePreferred"/><br/>
                                        <select name="s_languagePreferred" style="width: 100%">
                                            <option value="ENG">English</option>
                                            <option value="FRA">French</option>
                                            <option value="AAR">Afar</option>
                                            <option value="AFR">Afrikaans</option>
                                            <option value="AKA">Akan</option>
                                            <option value="SQI">Albanian</option>
                                            <option value="ASE">American Sign Language (ASL)</option>
                                            <option value="AMH">Amharic</option>
                                            <option value="ARA">Arabic</option>
                                            <option value="ARG">Aragonese</option>
                                            <option value="HYE">Armenian</option>
                                            <option value="ASM">Assamese</option>
                                            <option value="AVA">Avaric</option>
                                            <option value="AYM">Aymara</option>
                                            <option value="AZE">Azerbaijani</option>
                                            <option value="BAM">Bambara</option>
                                            <option value="BAK">Bashkir</option>
                                            <option value="EUS">Basque</option>
                                            <option value="BEL">Belarusian</option>
                                            <option value="BEN">Bengali</option>
                                            <option value="BIS">Bislama</option>
                                            <option value="BOS">Bosnian</option>
                                            <option value="BRE">Breton</option>
                                            <option value="BUL">Bulgarian</option>
                                            <option value="MYA">Burmese</option>
                                            <option value="CAT">Catalan</option>
                                            <option value="KHM">Central Khmer</option>
                                            <option value="CHA">Chamorro</option>
                                            <option value="CHE">Chechen</option>
                                            <option value="YUE">Chinese Cantonese</option>
                                            <option value="CMN">Chinese Mandarin</option>
                                            <option value="CHV">Chuvash</option>
                                            <option value="COR">Cornish</option>
                                            <option value="COS">Corsican</option>
                                            <option value="CRE">Cree</option>
                                            <option value="HRV">Croatian</option>
                                            <option value="CES">Czech</option>
                                            <option value="DAN">Danish</option>
                                            <option value="DIV">Dhivehi</option>
                                            <option value="NLD">Dutch</option>
                                            <option value="DZO">Dzongkha</option>
                                            <option value="EST">Estonian</option>
                                            <option value="EWE">Ewe</option>
                                            <option value="FAO">Faroese</option>
                                            <option value="FIJ">Fijian</option>
                                            <option value="FIL">Filipino</option>
                                            <option value="FIN">Finnish</option>
                                            <option value="FUL">Fulah</option>
                                            <option value="GLG">Galician</option>
                                            <option value="LUG">Ganda</option>
                                            <option value="KAT">Georgian</option>
                                            <option value="DEU">German</option>
                                            <option value="GRN">Guarani</option>
                                            <option value="GUJ">Gujarati</option>
                                            <option value="HAT">Haitian</option>
                                            <option value="HAU">Hausa</option>
                                            <option value="HEB">Hebrew</option>
                                            <option value="HER">Herero</option>
                                            <option value="HIN">Hindi</option>
                                            <option value="HMO">Hiri Motu</option>
                                            <option value="HUN">Hungarian</option>
                                            <option value="ISL">Icelandic</option>
                                            <option value="IBO">Igbo</option>
                                            <option value="IND">Indonesian</option>
                                            <option value="IKU">Inuktitut</option>
                                            <option value="IPK">Inupiaq</option>
                                            <option value="GLE">Irish</option>
                                            <option value="ITA">Italian</option>
                                            <option value="JPN">Japanese</option>
                                            <option value="JAV">Javanese</option>
                                            <option value="KAL">Kalaallisut</option>
                                            <option value="KAN">Kannada</option>
                                            <option value="KAU">Kanuri</option>
                                            <option value="KAS">Kashmiri</option>
                                            <option value="KAZ">Kazakh</option>
                                            <option value="KIK">Kikuyu</option>
                                            <option value="KIN">Kinyarwanda</option>
                                            <option value="KIR">Kirghiz</option>
                                            <option value="KOM">Komi</option>
                                            <option value="KON">Kongo</option>
                                            <option value="KOR">Korean</option>
                                            <option value="KUA">Kuanyama</option>
                                            <option value="KUR">Kurdish</option>
                                            <option value="LAO">Lao</option>
                                            <option value="LAV">Latvian</option>
                                            <option value="LIM">Limburgan</option>
                                            <option value="LIN">Lingala</option>
                                            <option value="LIT">Lithuanian</option>
                                            <option value="LUB">Luba-Katanga</option>
                                            <option value="LTZ">Luxembourgish</option>
                                            <option value="MKD">Macedonian</option>
                                            <option value="MLG">Malagasy</option>
                                            <option value="MSA">Malay</option>
                                            <option value="MAL">Malayalam</option>
                                            <option value="MLT">Maltese</option>
                                            <option value="GLV">Manx</option>
                                            <option value="MRI">Maori</option>
                                            <option value="MAR">Marathi</option>
                                            <option value="MAH">Marshallese</option>
                                            <option value="ELL">Greek</option>
                                            <option value="MON">Mongolian</option>
                                            <option value="NAU">Nauru</option>
                                            <option value="NAV">Navajo</option>
                                            <option value="NDO">Ndonga</option>
                                            <option value="NEP">Nepali</option>
                                            <option value="NDE">North Ndebele</option>
                                            <option value="SME">Northern Sami</option>
                                            <option value="NOR">Norwegian</option>
                                            <option value="NOB">Norwegian Bokm&#229;l</option>
                                            <option value="NNO">Norwegian Nynorsk</option>
                                            <option value="NYA">Nyanja</option>
                                            <option value="OCI">Occitan (post 1500)</option>
                                            <option value="OJI">Ojibwa</option>
                                            <option value="OJC">Oji-cree</option>
                                            <option value="ORI">Oriya</option>
                                            <option value="ORM">Oromo</option>
                                            <option value="OSS">Ossetian</option>
                                            <option value="PAN">Panjabi</option>
                                            <option value="FAS">Persian</option>
                                            <option value="POL">Polish</option>
                                            <option value="POR">Portuguese</option>
                                            <option value="PUS">Pashto</option>
                                            <option value="QUE">Quechua</option>
                                            <option value="RON">Romanian</option>
                                            <option value="ROH">Romansh</option>
                                            <option value="RUN">Rundi</option>
                                            <option value="RUS">Russian</option>
                                            <option value="SMO">Samoan</option>
                                            <option value="SAG">Sango</option>
                                            <option value="SRD">Sardinian</option>
                                            <option value="GLA">Scottish Gaelic</option>
                                            <option value="SRP">Serbian</option>
                                            <option value="SNA">Shona</option>
                                            <option value="III">Sichuan Yi</option>
                                            <option value="SND">Sindhi</option>
                                            <option value="SIN">Sinhala</option>
                                            <option value="SGN"><fmt:message key="form.formBCAR2020pg1.option.otherSignLanguage"/></option>
                                            <option value="SLK">Slovak</option>
                                            <option value="SLV">Slovenian</option>
                                            <option value="SOM">Somali</option>
                                            <option value="NBL">South Ndebele</option>
                                            <option value="SOT">Southern Sotho</option>
                                            <option value="SPA">Spanish</option>
                                            <option value="SUN">Sundanese</option>
                                            <option value="SWA">Swahili (macrolanguage)</option>
                                            <option value="SSW">Swati</option>
                                            <option value="SWE">Swedish</option>
                                            <option value="TGL">Tagalog</option>
                                            <option value="TAH">Tahitian</option>
                                            <option value="TGK">Tajik</option>
                                            <option value="TAM">Tamil</option>
                                            <option value="TAT">Tatar</option>
                                            <option value="TEL">Telugu</option>
                                            <option value="THA">Thai</option>
                                            <option value="BOD">Tibetan</option>
                                            <option value="TIR">Tigrinya</option>
                                            <option value="TON">Tonga (Tonga Islands)</option>
                                            <option value="TSO">Tsonga</option>
                                            <option value="TSN">Tswana</option>
                                            <option value="TUR">Turkish</option>
                                            <option value="TUK">Turkmen</option>
                                            <option value="TWI">Twi</option>
                                            <option value="UIG">Uighur</option>
                                            <option value="UKR">Ukrainian</option>
                                            <option value="URD">Urdu</option>
                                            <option value="UZB">Uzbek</option>
                                            <option value="VEN">Venda</option>
                                            <option value="VIE">Vietnamese</option>
                                            <option value="WLN">Walloon</option>
                                            <option value="CYM">Welsh</option>
                                            <option value="FRY">Western Frisian</option>
                                            <option value="WOL">Wolof</option>
                                            <option value="XHO">Xhosa</option>
                                            <option value="YID">Yiddish</option>
                                            <option value="YOR">Yoruba</option>
                                            <option value="ZHA">Zhuang</option>
                                            <option value="ZUL">Zulu</option>
                                            <option value="OTH"><fmt:message key="global.other"/></option>
                                            <option value="UN">Unknown</option>
                                        </select>
                                    </td>
                                    <td width="25%">
                                        <fmt:message key="form.formBCAR2020pg1.label.relationshipStatus"/><br/>
                                        <select name="s_relationshipStatus" style="width: 100%">
                                            <option value="MA"><fmt:message key="form.formBCAR2020pg1.option.married"/></option>
                                            <option value="LI"><fmt:message key="form.formBCAR2020pg1.option.livingWithPartner"/></option>
                                            <option value="SI"><fmt:message key="form.formBCAR2020pg1.option.single"/></option>
                                            <option value="SE"><fmt:message key="form.formBCAR2020pg1.option.separatedOrDivorced"/></option>
                                            <option value="WI"><fmt:message key="form.formBCAR2020pg1.option.widowed"/></option>
                                            <option value="NA"><fmt:message key="form.formBCAR2020pg1.option.preferNotToAnswer"/></option>
                                            <option value="UN"><fmt:message key="form.formBCAR2020pg1.option.unknown"/></option>
                                        </select>
                                    </td>
                                </tr>
                                <tr>
                                    <td width="50%" colspan="2">
                                        <fmt:message key="form.formBCAR2020pg1.label.highestEducation"/><br/>
                                        <select name="s_highestEducation" style="width: 100%">
                                            <option value="LH"><fmt:message key="form.formBCAR2020pg1.option.lessThanHighSchool"/></option>
                                            <option value="HS"><fmt:message key="form.formBCAR2020pg1.option.highSchoolDiploma"/></option>
                                            <option value="TD"><fmt:message key="form.formBCAR2020pg1.option.tradeCertificate"/></option>
                                            </option>
                                            <option value="UD"><fmt:message key="form.formBCAR2020pg1.option.undergraduateDegree"/></option>
                                            <option value="PD"><fmt:message key="form.formBCAR2020pg1.option.postgraduateDegree"/></option>
                                            <option value="UN"><fmt:message key="form.formBCAR2020pg1.option.unknown"/></option>
                                        </select>
                                    </td>
                                    <td width="50%" colspan="2">
                                        <fmt:message key="form.formBCAR2020pg1.label.occupation"/><br/>
                                        <input type="text" name="t_occupation" style="width: 100%" size="30"
                                               maxlength="100"
                                               value="${carlos:forHtmlAttribute(page.values['t_occupation'])}"/>
                                    </td>
                                </tr>
                                <tr>
                                    <td colspan="4">
                                        <table border="0">
                                            <tr>
                                                <td width="35%" class="alignTop borderRight">
                                                    <table border="0">
                                                        <tr>
                                                            <td width="55%">
                                                                <fmt:message key="form.formBCAR2020pg1.label.indigenousIdentity"/>
                                                            </td>
                                                            <td width="45%">
                                                                <input type="checkbox"
                                                                       name="c_indIdentFirstNations" ${page.checked('c_indIdentFirstNations')} /><fmt:message key="form.formBCAR2020pg1.option.firstNations"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td>
                                                                <input type="checkbox"
                                                                       name="c_indIdentNoResponse" ${page.checked('c_indIdentNoResponse')} /><fmt:message key="form.formBCAR2020pg1.option.noResponse"/>
                                                            </td>
                                                            <td>
                                                                <input type="checkbox"
                                                                       name="c_indIdentMetis" ${page.checked('c_indIdentMetis')} /><fmt:message key="form.formBCAR2020pg1.option.metis"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td>
                                                                <input type="checkbox"
                                                                       name="c_indIdentNone" ${page.checked('c_indIdentNone')} /><fmt:message key="form.formBCAR2020pg1.option.none"/>
                                                            </td>
                                                            <td>
                                                                <input type="checkbox"
                                                                       name="c_indIdentInuk" ${page.checked('c_indIdentInuk')} /><fmt:message key="form.formBCAR2020pg1.option.inuk"/>
                                                            </td>
                                                        </tr>
                                                    </table>
                                                </td>
                                                <td width="15%" class="alignTop borderRight">
                                                    <input type="checkbox"
                                                           name="c_indIdentStatus" ${page.checked('c_indIdentStatus')} /><fmt:message key="form.formBCAR2020pg1.option.status"/>
                                                    <br/>
                                                    <input type="checkbox"
                                                           name="c_indIdentNonStatus" ${page.checked('c_indIdentNonStatus')} /><fmt:message key="form.formBCAR2020pg1.option.nonStatus"/>
                                                </td>
                                                <td width="25%" class="alignTop borderRight">
                                                    <input type="checkbox"
                                                           name="c_indIdentLiveOnReserve" ${page.checked('c_indIdentLiveOnReserve')} /><fmt:message key="form.formBCAR2020pg1.option.liveOnReserve"/> <br/>
                                                    <input type="checkbox"
                                                           name="c_indIdentLiveOffReserve" ${page.checked('c_indIdentLiveOffReserve')} /><fmt:message key="form.formBCAR2020pg1.option.liveOffReserve"/> <br/>
                                                    <input type="checkbox"
                                                           name="c_indIdentLiveOnOffReserve" ${page.checked('c_indIdentLiveOnOffReserve')} /><fmt:message key="form.formBCAR2020pg1.option.liveOnOffReserve"/>
                                                </td>
                                                <td width="25%">
                                                    <div>
                                                        <div class="div-left">
                                                            <fmt:message key="form.formBCAR2020pg1.label.ethnicity"/>
                                                        </div>
                                                        <div class="div-right">
                                                            <select class="multiselect-dropdown" id="ethnicitySelectPicker"
                                                                    multiple data-header="Select Ethnicity" data-width="80px">
                                                                <option value="Indigenous/Aboriginal">
                                                                    <fmt:message key="form.formBCAR2020pg1.option.indigenousAboriginal"/>
                                                                </option>
                                                                <option value="European-Western"
                                                                        data-subtext="(eg. English, Italian)">
                                                                    <fmt:message key="form.formBCAR2020pg1.option.europeanWestern"/>
                                                                </option>
                                                                <option value="European-Eastern"
                                                                        data-subtext="(eg. Russian, Polish)">
                                                                    <fmt:message key="form.formBCAR2020pg1.option.europeanEastern"/>
                                                                </option>
                                                                <option value="Asian-East"
                                                                        data-subtext="(eg. Chinese, Japanese, Korean)">
                                                                    <fmt:message key="form.formBCAR2020pg1.option.asianEast"/>
                                                                </option>
                                                                <option value="Asian-South"
                                                                        data-subtext="(eg. Indian, Pakistani, Sri Lankan)">
                                                                    <fmt:message key="form.formBCAR2020pg1.option.asianSouth"/>
                                                                </option>
                                                                <option value="Asian-South East"
                                                                        data-subtext="(eg. Malaysian, Filipino)">
                                                                    <fmt:message key="form.formBCAR2020pg1.option.asianSouthEast"/>
                                                                </option>
                                                                <option value="Middle Eastern"
                                                                        data-subtext="(eg. Iranian, Lebanese)">Middle
                                                                    <fmt:message key="form.formBCAR2020pg1.option.middleEastern"/>
                                                                </option>
                                                                <option value="African"><fmt:message key="form.formBCAR2020pg1.option.african"/></option>
                                                                <option value="Caribbean"><fmt:message key="form.formBCAR2020pg1.option.caribbean"/></option>
                                                                <option value="Latin American"
                                                                        data-subtext="(eg. Argentinian, Chilean)">Latin
                                                                    <fmt:message key="form.formBCAR2020pg1.option.latinAmerican"/>
                                                                </option>
                                                                <option value="Do not know" data-subtext=""><fmt:message key="form.formBCAR2020pg1.option.doNotKnow"/>
                                                                </option>
                                                                <option value="Prefer not to answer" data-subtext="">
                                                                    <fmt:message key="form.formBCAR2020pg1.option.preferNotToAnswer"/>
                                                                </option>
                                                            </select>
                                                        </div>
                                                    </div>
                                                    <textarea name="t_ethnicity" style="width: 100%" size="30"
                                                              maxlength="200"
                                                              title="${carlos:forHtmlAttribute(page.values['t_ethnicity'])}">${carlos:forHtmlContent(page.values['t_ethnicity'])}</textarea>
                                                </td>
                                            </tr>
                                        </table>
                                    </td>
                                </tr>
                            </table>
                        </td>
                        <td width="40%">
                            <!-- Addressograph/Label -->
                            <table border="0">
                                <tr>
                                    <td width="50%">
                                        <fmt:message key="form.formBCAR2020pg1.label.surname"/><br/>
                                        <input type="text" name="t_patientSurname" style="width: 100%" size="30"
                                               maxlength="100"
                                               value="${carlos:forHtmlAttribute(page.values['t_patientSurname'])}"
                                               title="This field is readonly, please update the master demographic"
                                               readonly/>
                                    </td>
                                    <td width="50%" colspan="2">
                                        <fmt:message key="form.formBCAR2020pg1.label.givenName"/><br/>
                                        <input type="text" name="t_patientGivenName" style="width: 100%" size="30"
                                               maxlength="100"
                                               value="${carlos:forHtmlAttribute(page.values['t_patientGivenName'])}"
                                               title="This field is readonly, please update the master demographic"
                                               readonly/>
                                    </td>
                                </tr>
                                <tr>
                                    <td colspan="3">
                                        <fmt:message key="form.formBCAR2020pg1.label.address"/><br/>
                                        <input type="text" name="t_patientAddress" style="width: 100%" size="60"
                                               maxlength="100"
                                               value="${carlos:forHtmlAttribute(page.values['t_patientAddress'])}"/>
                                    </td>
                                </tr>
                                <tr>
                                    <td width="50%">
                                        <fmt:message key="form.formBCAR2020pg1.label.city"/><br/>
                                        <input type="text" name="t_patientCity" style="width: 100%" size="60"
                                               maxlength="50"
                                               value="${carlos:forHtmlAttribute(page.values['t_patientCity'])}"/>
                                    </td>
                                    <td width="25%">
                                        <fmt:message key="form.formBCAR2020pg1.label.province"/><br/>
                                        <input type="text" name="t_patientProvince" style="width: 100%" size="60"
                                               maxlength="80"
                                               value="${carlos:forHtmlAttribute(page.values['t_patientProvince'])}"/>
                                    </td>
                                    <td width="25%">
                                        <fmt:message key="form.formBCAR2020pg1.label.postalCode"/><br/>
                                        <input type="text" name="t_patientPostal" style="width: 100%" size="60"
                                               maxlength="10"
                                               value="${carlos:forHtmlAttribute(page.values['t_patientPostal'])}"/>
                                    </td>
                                </tr>
                                <tr>
                                    <td colspan="3">
                                        <table border="0">
                                            <tr>
                                                <td width="33%">
                                                    <fmt:message key="form.formBCAR2020pg1.label.homePhoneNumber"/>
                                                </td>
                                                <td width="33%">
                                                    <fmt:message key="form.formBCAR2020pg1.label.workPhoneNumber"/>
                                                </td>
                                                <td width="34%">
                                                    <fmt:message key="form.formBCAR2020pg1.label.cellPhoneNumber"/>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td>
                                                    <input type="text" name="t_patientPhone" style="width: 100%"
                                                           size="60" maxlength="15"
                                                           value="${carlos:forHtmlAttribute(page.values['t_patientPhone'])}"/>
                                                </td>
                                                <td>
                                                    <input type="text" name="t_patientPhoneWork" style="width: 100%"
                                                           size="60" maxlength="15"
                                                           value="${carlos:forHtmlAttribute(page.values['t_patientPhoneWork'])}"/>
                                                </td>
                                                <td>
                                                    <input type="text" name="t_patientPhoneCell" style="width: 100%"
                                                           size="60" maxlength="15"
                                                           value="${carlos:forHtmlAttribute(page.values['t_patientPhoneCell'])}"/>
                                                </td>
                                            </tr>
                                        </table>
                                    </td>
                                </tr>
                                <tr>
                                    <td colspan="3">
                                        <fmt:message key="form.formBCAR2020pg1.label.personalHealthNumber"/><br/>
                                        <input type="text" name="t_patientHIN" style="width: 100%" size="60"
                                               maxlength="10"
                                               value="${carlos:forHtmlAttribute(page.values['t_patientHIN'])}"
                                               title="This field is readonly, please update the master demographic"
                                               readonly/>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                    <tr>
                        <td colspan="2">
                            <!-- Partner Informations -->
                            <table border="1">
                                <tr>
                                    <td width="25%">
                                        <fmt:message key="form.formBCAR2020pg1.label.partnerName"/><br/>
                                        <input type="text" name="t_partnerName" style="width: 100%" size="60"
                                               maxlength="80"
                                               value="${carlos:forHtmlAttribute(page.values['t_partnerName'])}"/>
                                    </td>
                                    <td width="25%">
                                        <fmt:message key="form.formBCAR2020pg1.label.occupation"/><br/>
                                        <input type="text" name="t_partnerOccupation" style="width: 100%" size="60"
                                               maxlength="80"
                                               value="${carlos:forHtmlAttribute(page.values['t_partnerOccupation'])}"/>
                                    </td>
                                    <td width="35%">
                                        <fmt:message key="form.formBCAR2020pg1.label.biologicalFather"/><br/>
                                        <div class="flex-row">
                                            <div class="flex-column" style="padding-right:5px;flex-wrap: nowrap;">
                                                <input type="checkbox" name="biologicalFatherSameCheck"/><fmt:message key="form.formBCAR2020pg1.option.sameAsPartner"/>
                                            </div>
                                            <div class="flex-double-column">
                                                <input type="text" name="t_biologicalFatherName" size="30"
                                                       maxlength="80"
                                                       value="${carlos:forHtmlAttribute(page.values['t_biologicalFatherName'])}"/>
                                            </div>
                                        </div>
                                    </td>
                                    <td width="5%">
                                        <fmt:message key="form.formBCAR2020pg1.label.age"/><br/>
                                        <input type="text" name="t_biologicalFatherAge" style="width: 100%" size="60"
                                               maxlength="80"
                                               value="${carlos:forHtmlAttribute(page.values['t_biologicalFatherAge'])}"/>
                                    </td>
                                    <td width="10%">
                                        <fmt:message key="form.formBCAR2020pg1.label.ethnicity"/><br/>
                                        <input type="text" name="t_biologicalFatherEthnicity" style="width: 100%"
                                               size="60" maxlength="80"
                                               value="${carlos:forHtmlAttribute(page.values['t_biologicalFatherEthnicity'])}"/>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                    <tr>
                        <td colspan="2">
                            <!-- Allergy Information -->
                            <table border="1">
                                <tr>
                                    <td width="25%" class="alignTop">
                                        <div class="flex-row">
                                            <div class="flex-row flex-justify">
                                                <div>
                                                    <span class="title">2.</span> <span class="allergy"><fmt:message key="form.formBCAR2020pg1.label.allergies"/></span>
                                                    <span class="sub-text">(incl. reaction)</span>
                                                </div>
                                                <div>
                                                    <input type="checkbox"
                                                           name="c_allergiesNone" ${page.checked('c_allergiesNone')} /><fmt:message key="form.formBCAR2020pg1.option.none"/>
                                                </div>
                                            </div>
                                            <div class="flex-row">
                                                <input type="text" name="t_allergies" style="width: 100%" size="45"
                                                       maxlength="37" class="calcField" data-on-dblclick="bcar2020.append-notify"
                                                       value="${carlos:forHtmlAttribute(page.values['t_allergies'])}"/>
                                            </div>
                                        </div>
                                    </td>
                                    <td width="50%">
                                        <div class="flex-row flex-justify">
                                            <div>
                                                <fmt:message key="form.formBCAR2020pg1.label.medicationsOtc"/><br \>
                                                <input type="text" name="t_medications" size="45" maxlength="40"
                                                       class="calcField" data-on-dblclick="bcar2020.append-notify"
                                                       value="${carlos:forHtmlAttribute(page.values['t_medications'])}"/>
                                            </div>
                                            <div class="flex-stack">
                                                <div>
                                                    <input type="checkbox"
                                                           name="c_preconceptionFolicAcid" ${page.checked('c_preconceptionFolicAcid')} /><fmt:message key="form.formBCAR2020pg1.label.preconceptionFolicAcid"/>
                                                </div>
                                                <div>
                                                    <input type="checkbox"
                                                           name="c_t1FolicAcid" ${page.checked('c_t1FolicAcid')} /><fmt:message key="form.formBCAR2020pg1.label.t1FolicAcid"/>
                                                </div>
                                            </div>
                                        </div>

                                    </td>
                                    <td width="25%">
                                        <div class="flex-row">
                                            <div>
                                                <fmt:message key="form.formBCAR2020pg1.label.beliefsPractices"/> <span
                                                    class="sub-text">(eg. Jehovah's Witness)</span>
                                            </div>
                                            <div>
                                                <input type="text" name="t_beliefs" style="width: 100%;" size="60"
                                                       maxlength="150"
                                                       value="${carlos:forHtmlAttribute(page.values['t_beliefs'])}"/>
                                            </div>
                                        </div>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                    <tr>
                        <td colspan="2">
                            <!-- Contraceptive Information -->
                            <table border="1">
                                <tr>
                                    <td width="14%">
                                        <span class="title">3.</span> <fmt:message key="form.formBCAR2020pg1.label.contraceptivesType"/><br/>
                                        <input type="text" name="t_contraceptiveType" class="text-style" size="30"
                                               maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_contraceptiveType'])}"/>
                                    </td>
                                    <td width="12%">
                                        <fmt:message key="form.formBCAR2020pg1.label.lastUsed"/> <span class="sub-text">(dd/mm/yyyy)</span><br/>
                                        <div class="div-center" style="margin-top:1px;">
                                            <input type="text" id="d_contraceptiveLastUsed"
                                                   name="d_contraceptiveLastUsed"
                                                   title="3. Contraceptives - Last Used - Date" size="11"
                                                   maxlength="150"
                                                   value="${carlos:forHtmlAttribute(page.values['d_contraceptiveLastUsed'])}"/>
                                            <img src="${pageContext.request.contextPath}/images/cal.gif" id="d_contraceptiveLastUsed_cal">
                                        </div>
                                    </td>
                                    <td width="12%">
                                        <fmt:message key="form.formBCAR2020pg1.label.pregnancyPlanned"/><br/>
                                        <div class="div-center">
                                            <input type="checkbox"
                                                   name="c_pregnancyPlannedYes" ${page.checked('c_pregnancyPlannedYes')} /><fmt:message key="global.yes"/>
                                            <input type="checkbox"
                                                   name="c_pregnancyPlannedNo" ${page.checked('c_pregnancyPlannedNo')} /><fmt:message key="global.no"/>
                                        </div>
                                    </td>
                                    <td width="11%">
                                        <fmt:message key="form.formBCAR2020pg1.label.lmp"/><span class="sub-text">(dd/mm/yyyy)</span><br/>
                                        <div class="div-center" style="margin-top:1px;">
                                            <input type="text" name="d_LMP" id="d_LMP" title="LMP" size="10"
                                                   maxlength="150"
                                                   value="${carlos:forHtmlAttribute(page.values['d_LMP'])}"/>
                                            <img src="${pageContext.request.contextPath}/images/cal.gif" id="d_LMP_cal">
                                        </div>
                                    </td>
                                    <td width="14%">
                                        <fmt:message key="form.formBCAR2020pg1.label.eddByLMP"/><span class="sub-text">(dd/mm/yyyy)</span><br/>
                                        <div class="div-center" style="margin-top:1px;">
                                            <input type="text" name="d_EDDByLMP" id="d_EDDByLMP" title="EDD by LMP"
                                                   class="calcField" data-on-dblclick="bcar2020.calc-by-lmp" size="10"
                                                   maxlength="150"
                                                   value="${carlos:forHtmlAttribute(page.values['d_EDDByLMP'])}"/>
                                            <img src="${pageContext.request.contextPath}/images/cal.gif" id="d_EDDByLMP_cal">
                                        </div>
                                    </td>
                                    <td width="12%">
                                        <fmt:message key="form.formBCAR2020pg1.label.datingUS"/><span class="sub-text">(dd/mm/yyyy)</span><br/>
                                        <div class="div-center" style="margin-top:1px;">
                                            <input type="text" name="d_datingUS" id="d_datingUS" title="Dating US"
                                                   size="10" maxlength="150"
                                                   value="${carlos:forHtmlAttribute(page.values['d_datingUS'])}"/>
                                            <img src="${pageContext.request.contextPath}/images/cal.gif" id="d_datingUS_cal">
                                        </div>
                                    </td>
                                    <td width="12%">
                                        <fmt:message key="form.formBCAR2020pg1.label.gaByUS"/><span class="sub-text">(wks/days)</span><br/>
                                        <div class="div-center" style="margin-top:1px;">
                                            <input type="text" name="t_GAByUS" id="t_GAByUS" class="calcField"
                                                   title="GA by US" size="7" maxlength="150"
                                                   value="${carlos:forHtmlAttribute(page.values['t_GAByUS'])}"
                                                   data-on-dblclick="bcar2020.calc-ga" data-result="t_GAByUS" data-edd="d_EDDByUS" data-comparison="d_datingUS"/>
                                        </div>
                                    </td>
                                    <td width="13%">
                                        <fmt:message key="form.formBCAR2020pg1.label.eddByUS"/><span class="sub-text">(dd/mm/yyyy)</span><br/>
                                        <div class="div-center" style="margin-top:1px;">
                                            <input type="text" name="d_EDDByUS" id="d_EDDByUS" title="EDD by US"
                                                   size="10" maxlength="150"
                                                   value="${carlos:forHtmlAttribute(page.values['d_EDDByUS'])}"/>
                                            <img src="${pageContext.request.contextPath}/images/cal.gif" id="d_EDDByUS_cal">
                                        </div>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                    <tr>
                        <td colspan="2">
                            <!-- Obstetrical History -->
                            <table border="0">
                                <tr>
                                    <td width="16%">
                                        <span class="title"><fmt:message key="form.formBCAR2020pg1.section.obstetricalHistory"/></span>
                                    </td>
                                    <td width="84%">
                                        <span class="title">G</span>ravida
                                        <input type="text" name="t_gravida" size="4" maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_gravida'])}"/>
                                        <span class="title">T</span>erm
                                        <input type="text" name="t_term" size="4" maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_term'])}"/>
                                        <span class="title">P</span>reterm
                                        <input type="text" name="t_preterm" size="4" maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_preterm'])}"/>
                                        <span class="title">A</span>bortus (Induced
                                        <input type="text" name="t_abortusInduced" size="4" maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_abortusInduced'])}"/>
                                        <fmt:message key="form.formBCAR2020pg1.label.spontaneous"/>
                                        <input type="text" name="t_abortusSpontaneous" size="4" maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_abortusSpontaneous'])}"/>
                                        )
                                        <span class="title">L</span>iving
                                        <input type="text" name="t_living" size="4" maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_living'])}"/>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                    <tr>
                        <td colspan="2">
                            <table border="1">
                                <tr class="th-small">
                                    <th width="11%"><fmt:message key="form.formBCAR2020pg1.label.dateHeader"/><br/><span class="sub-text">(dd/mm/yyyy)</span></th>
                                    <th width="10%"><fmt:message key="form.formBCAR2020pg1.label.placeOfBirth"/></th>
                                    <th width="5%"><fmt:message key="form.formBCAR2020pg1.label.ga"/><br/><span class="sub-text">(wks/days)</span></th>
                                    <th width="8%"><fmt:message key="form.formBCAR2020pg1.label.durationOfLabour"/><br/><span class="sub-text">(hrs)</span></th>
                                    <th width="12%"><fmt:message key="form.formBCAR2020pg1.label.modeOfBirth"/></th>
                                    <th width="30%"><fmt:message key="form.formBCAR2020pg1.label.perinatalComplicationsComments"/></th>
                                    <th width="4%"><fmt:message key="form.formBCAR2020pg1.label.sex"/></th>
                                    <th width="6%"><fmt:message key="form.formBCAR2020pg1.label.birthWeight"/><br> <span class="sub-text">(g)</span></th>
                                    <th><fmt:message key="form.formBCAR2020pg1.label.breastfed"/><br/><span class="sub-text">(mos)</span></th>
                                    <th width="9%"><fmt:message key="form.formBCAR2020pg1.label.childsPresentHealth"/></th>
                                </tr>
                                <!-- Past Pregnancy Row 1-->
                                <tr>
                                    <td>
                                        <div class="div-center" style="margin-top:1px;">
                                            <input type="text" name="d_obHistoryDate1" id="d_obHistoryDate1"
                                                   title="<fmt:message key='form.formBCAR2020pg1.title.obstetricalHistoryDate'/>" size="10" maxlength="150"
                                                   value="${carlos:forHtmlAttribute(page.values['d_obHistoryDate1'])}"/>
                                            <img src="${pageContext.request.contextPath}/images/cal.gif" id="d_obHistoryDate1_cal">
                                        </div>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryBirthPlace1" class="text-style" size="60"
                                               maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryBirthPlace1'])}"/>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryGA1" class="text-style" size="60"
                                               maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryGA1'])}"/>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryLabourDuration1" class="text-style"
                                               size="60" maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryLabourDuration1'])}"/>
                                    </td>
                                    <td>
                                        <div style="width:auto;">
                                            <input type="text" list="birthmode" name="t_obHistoryBirthMode1"
                                                   placeholder="<fmt:message key='form.formBCAR2020pg1.placeholder.doubleClickForSelection'/>"
                                                   class="data-list-input text-style"
                                                   value="${carlos:forHtmlAttribute(page.values['t_obHistoryBirthMode1'])}"/>
                                            <datalist id="birthmode">
                                            <option value=""><fmt:message key="form.formBCAR2020pg1.option.other"/></option>
                                                <option value="SVD">SVD</option>
                                                <option value="CSec"><fmt:message key="form.formBCAR2020pg1.option.cSection"/></option>
                                                <option value="Vac"><fmt:message key="form.formBCAR2020pg1.option.vacuum"/></option>
                                                <option value="For"><fmt:message key="form.formBCAR2020pg1.option.forceps"/></option>
                                            </datalist>

                                        </div>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryComments1" class="text-style" size="60"
                                               maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryComments1'])}"/>
                                    </td>
                                    <td>
                                        <select name="s_obHistorySex1" style="width: 100%">
                                            <option value=""></option>
                                            <option value="M" title="<fmt:message key='form.formBCAR2020pg1.option.male'/>">M</option>
                                            <option value="F" title="<fmt:message key='form.formBCAR2020pg1.option.female'/>">F</option>
                                            <option value="U" title="<fmt:message key='form.formBCAR2020pg1.option.undifferentiated'/>">U</option>
                                            <option value="O" title="<fmt:message key='form.formBCAR2020pg1.option.other'/>">O</option>
                                        </select>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryBirthWeight1" class="text-style" size="60"
                                               maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryBirthWeight1'])}"/>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryBreastFed1" class="text-style" size="60"
                                               maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryBreastFed1'])}"/>
                                    </td>
                                    <td>
                                        <div style="width:auto;">
                                            <datalist id="childhealth">
                                                <option value=""><fmt:message key="form.formBCAR2020pg1.option.other"/></option>
                                                <option value="A&W"><fmt:message key="form.formBCAR2020pg1.option.aw"/></option>
                                            </datalist>
                                            <input type="text" list="childhealth"
                                                   placeholder="<fmt:message key='form.formBCAR2020pg1.placeholder.doubleClickForSelection'/>"
                                                   class="data-list-input text-style" name="t_obHistoryPresentHealth1"
                                                   maxlength="150"
                                                   value="${carlos:forHtmlAttribute(page.values['t_obHistoryPresentHealth1'])}"/>
                                        </div>
                                    </td>
                                </tr>
                                <!-- Past Pregnancy Row 2-->
                                <tr>
                                    <td>
                                        <div class="div-center" style="margin-top:1px;">
                                            <input type="text" name="d_obHistoryDate2" id="d_obHistoryDate2"
                                                   title="<fmt:message key='form.formBCAR2020pg1.title.obstetricalHistoryDate'/>" size="10" maxlength="150"
                                                   value="${carlos:forHtmlAttribute(page.values['d_obHistoryDate2'])}"/>
                                            <img src="${pageContext.request.contextPath}/images/cal.gif" id="d_obHistoryDate2_cal">
                                        </div>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryBirthPlace2" class="text-style" size="60"
                                               maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryBirthPlace2'])}"/>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryGA2" class="text-style" size="60"
                                               maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryGA2'])}"/>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryLabourDuration2" class="text-style"
                                               size="60" maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryLabourDuration2'])}"/>
                                    </td>
                                    <td>
                                        <div style="width:auto;">
                                            <datalist id="birthmode2">
                                                <option value=""><fmt:message key="form.formBCAR2020pg1.option.other"/></option>
                                                <option value="SVD">SVD</option>
                                                <option value="C-section"><fmt:message key="form.formBCAR2020pg1.option.cSection"/></option>
                                                <option value="Vacuum"><fmt:message key="form.formBCAR2020pg1.option.vacuum"/></option>
                                                <option value="Forceps"><fmt:message key="form.formBCAR2020pg1.option.forceps"/></option>
                                                <option value="Vacuum and Forceps"><fmt:message key="form.formBCAR2020pg1.option.vacuumAndForceps"/></option>
                                                <option value="Forceps Trial and C-section"><fmt:message key="form.formBCAR2020pg1.option.forcepsTrialAndCSection"/></option>
                                                </option>
                                            </datalist>
                                            <input type="text" name="t_obHistoryBirthMode2" list="birthmode2"
                                                   placeholder="<fmt:message key='form.formBCAR2020pg1.placeholder.doubleClickForSelection'/>"
                                                   class="data-list-input text-style" maxlength="150"
                                                   value="${carlos:forHtmlAttribute(page.values['t_obHistoryBirthMode2'])}"/>
                                        </div>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryComments2" class="text-style" size="60"
                                               maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryComments2'])}"/>
                                    </td>
                                    <td>
                                        <select name="s_obHistorySex2" style="width: 100%">
                                            <option value=""></option>
                                            <option value="M" title="<fmt:message key='form.formBCAR2020pg1.option.male'/>">M</option>
                                            <option value="F" title="<fmt:message key='form.formBCAR2020pg1.option.female'/>">F</option>
                                            <option value="U" title="<fmt:message key='form.formBCAR2020pg1.option.undifferentiated'/>">U</option>
                                            <option value="O" title="<fmt:message key='form.formBCAR2020pg1.option.other'/>">O</option>
                                        </select>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryBirthWeight2" class="text-style" size="60"
                                               maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryBirthWeight2'])}"/>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryBreastFed2" class="text-style" size="60"
                                               maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryBreastFed2'])}"/>
                                    </td>
                                    <td>
                                        <div style="width:auto;">
                                            <datalist id="childhealth2">
                                                <option value=""><fmt:message key="form.formBCAR2020pg1.option.other"/></option>
                                                <option value="A&W"><fmt:message key="form.formBCAR2020pg1.option.aw"/></option>
                                            </datalist>
                                            <input type="text" name="t_obHistoryPresentHealth2" list="childhealth2"
                                                   placeholder="<fmt:message key='form.formBCAR2020pg1.placeholder.doubleClickForSelection'/>"
                                                   class="data-list-input text-style" maxlength="150"
                                                   value="${carlos:forHtmlAttribute(page.values['t_obHistoryPresentHealth2'])}"/>
                                        </div>
                                    </td>
                                </tr>
                                <!-- Past Pregnancy Row 3-->
                                <tr>
                                    <td>
                                        <div class="div-center" style="margin-top:1px;">
                                            <input type="text" name="d_obHistoryDate3" id="d_obHistoryDate3"
                                                   title="<fmt:message key='form.formBCAR2020pg1.title.obstetricalHistoryDate'/>" size="10" maxlength="150"
                                                   value="${carlos:forHtmlAttribute(page.values['d_obHistoryDate3'])}"/>
                                            <img src="${pageContext.request.contextPath}/images/cal.gif" id="d_obHistoryDate3_cal">
                                        </div>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryBirthPlace3" class="text-style" size="60"
                                               maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryBirthPlace3'])}"/>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryGA3" class="text-style" size="60"
                                               maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryGA3'])}"/>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryLabourDuration3" class="text-style"
                                               size="60" maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryLabourDuration3'])}"/>
                                    </td>
                                    <td>
                                        <div style="width:auto;">
                                            <datalist id="birthmode3">
                                                <option value=""><fmt:message key="form.formBCAR2020pg1.option.other"/></option>
                                                <option value="SVD">SVD</option>
                                                <option value="C-section"><fmt:message key="form.formBCAR2020pg1.option.cSection"/></option>
                                                <option value="Vacuum"><fmt:message key="form.formBCAR2020pg1.option.vacuum"/></option>
                                                <option value="Forceps"><fmt:message key="form.formBCAR2020pg1.option.forceps"/></option>
                                                <option value="Vacuum and Forceps"><fmt:message key="form.formBCAR2020pg1.option.vacuumAndForceps"/></option>
                                                <option value="Forceps Trial and C-section"><fmt:message key="form.formBCAR2020pg1.option.forcepsTrialAndCSection"/></option>
                                                </option>
                                            </datalist>
                                            <input type="text" name="t_obHistoryBirthMode3" list="birthmode3"
                                                   placeholder="<fmt:message key='form.formBCAR2020pg1.placeholder.doubleClickForSelection'/>"
                                                   class="data-list-input text-style" maxlength="150"
                                                   value="${carlos:forHtmlAttribute(page.values['t_obHistoryBirthMode3'])}"/>
                                        </div>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryComments3" class="text-style" size="60"
                                               maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryComments3'])}"/>
                                    </td>
                                    <td>
                                        <select name="s_obHistorySex3" style="width: 100%">
                                            <option value=""></option>
                                            <option value="M" title="<fmt:message key='form.formBCAR2020pg1.option.male'/>">M</option>
                                            <option value="F" title="<fmt:message key='form.formBCAR2020pg1.option.female'/>">F</option>
                                            <option value="U" title="<fmt:message key='form.formBCAR2020pg1.option.undifferentiated'/>">U</option>
                                            <option value="O" title="<fmt:message key='form.formBCAR2020pg1.option.other'/>">O</option>
                                        </select>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryBirthWeight3" class="text-style" size="60"
                                               maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryBirthWeight3'])}"/>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryBreastFed3" class="text-style" size="60"
                                               maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryBreastFed3'])}"/>
                                    </td>
                                    <td>
                                        <div style="width:auto;">
                                            <datalist id="childhealth3">
                                                <option value=""><fmt:message key="form.formBCAR2020pg1.option.other"/></option>
                                                <option value="A&W"><fmt:message key="form.formBCAR2020pg1.option.aw"/></option>
                                            </datalist>
                                            <input type="text" name="t_obHistoryPresentHealth3" list="childhealth3"
                                                   placeholder="<fmt:message key='form.formBCAR2020pg1.placeholder.doubleClickForSelection'/>"
                                                   class="data-list-input text-style" maxlength="150"
                                                   value="${carlos:forHtmlAttribute(page.values['t_obHistoryPresentHealth3'])}"/>
                                        </div>
                                    </td>
                                </tr>
                                <!-- Past Pregnancy Row 4-->
                                <tr>
                                    <td>
                                        <div class="div-center" style="margin-top:1px;">
                                            <input type="text" name="d_obHistoryDate4" id="d_obHistoryDate4"
                                                   title="<fmt:message key='form.formBCAR2020pg1.title.obstetricalHistoryDate'/>" size="10" maxlength="150"
                                                   value="${carlos:forHtmlAttribute(page.values['d_obHistoryDate4'])}"/>
                                            <img src="${pageContext.request.contextPath}/images/cal.gif" id="d_obHistoryDate4_cal">
                                        </div>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryBirthPlace4" class="text-style" size="60"
                                               maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryBirthPlace4'])}"/>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryGA4" class="text-style" size="60"
                                               maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryGA4'])}"/>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryLabourDuration4" class="text-style"
                                               size="60" maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryLabourDuration4'])}"/>
                                    </td>
                                    <td>
                                        <div style="width:auto;">
                                            <datalist id="birthmode4">
                                                <option value=""><fmt:message key="form.formBCAR2020pg1.option.other"/></option>
                                                <option value="SVD">SVD</option>
                                                <option value="C-section"><fmt:message key="form.formBCAR2020pg1.option.cSection"/></option>
                                                <option value="Vacuum"><fmt:message key="form.formBCAR2020pg1.option.vacuum"/></option>
                                                <option value="Forceps"><fmt:message key="form.formBCAR2020pg1.option.forceps"/></option>
                                                <option value="Vacuum and Forceps"><fmt:message key="form.formBCAR2020pg1.option.vacuumAndForceps"/></option>
                                                <option value="Forceps Trial and C-section"><fmt:message key="form.formBCAR2020pg1.option.forcepsTrialAndCSection"/></option>
                                                </option>
                                            </datalist>
                                            <input type="text" name="t_obHistoryBirthMode4" list="birthmode4"
                                                   placeholder="<fmt:message key='form.formBCAR2020pg1.placeholder.doubleClickForSelection'/>"
                                                   class="data-list-input text-style" maxlength="150"
                                                   value="${carlos:forHtmlAttribute(page.values['t_obHistoryBirthMode4'])}"/>
                                        </div>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryComments4" class="text-style" size="60"
                                               maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryComments4'])}"/>
                                    </td>
                                    <td>
                                        <select name="s_obHistorySex4" style="width: 100%">
                                            <option value=""></option>
                                            <option value="M" title="<fmt:message key='form.formBCAR2020pg1.option.male'/>">M</option>
                                            <option value="F" title="<fmt:message key='form.formBCAR2020pg1.option.female'/>">F</option>
                                            <option value="U" title="<fmt:message key='form.formBCAR2020pg1.option.undifferentiated'/>">U</option>
                                            <option value="O" title="<fmt:message key='form.formBCAR2020pg1.option.other'/>">O</option>
                                        </select>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryBirthWeight4" class="text-style" size="60"
                                               maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryBirthWeight4'])}"/>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryBreastFed4" class="text-style" size="60"
                                               maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryBreastFed4'])}"/>
                                    </td>
                                    <td>
                                        <div style="width:auto;">
                                            <datalist id="childhealth4">
                                                <option value=""><fmt:message key="form.formBCAR2020pg1.option.other"/></option>
                                                <option value="A&W"><fmt:message key="form.formBCAR2020pg1.option.aw"/></option>
                                            </datalist>
                                            <input type="text" name="t_obHistoryPresentHealth4" list="childhealth4"
                                                   placeholder="<fmt:message key='form.formBCAR2020pg1.placeholder.doubleClickForSelection'/>"
                                                   class="data-list-input text-style" maxlength="150"
                                                   value="${carlos:forHtmlAttribute(page.values['t_obHistoryPresentHealth4'])}"/>
                                        </div>
                                    </td>
                                </tr>
                                <!-- Past Pregnancy Row 5-->
                                <tr>
                                    <td>
                                        <div class="div-center" style="margin-top:1px;">
                                            <input type="text" name="d_obHistoryDate5" id="d_obHistoryDate5"
                                                   title="<fmt:message key='form.formBCAR2020pg1.title.obstetricalHistoryDate'/>" size="10" maxlength="150"
                                                   value="${carlos:forHtmlAttribute(page.values['d_obHistoryDate5'])}"/>
                                            <img src="${pageContext.request.contextPath}/images/cal.gif" id="d_obHistoryDate5_cal">
                                        </div>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryBirthPlace5" class="text-style" size="60"
                                               maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryBirthPlace5'])}"/>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryGA5" class="text-style" size="60"
                                               maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryGA5'])}"/>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryLabourDuration5" class="text-style"
                                               size="60" maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryLabourDuration5'])}"/>
                                    </td>
                                    <td>
                                        <div style="width:auto;">
                                            <datalist id="birthmode5">
                                                <option value=""><fmt:message key="form.formBCAR2020pg1.option.other"/></option>
                                                <option value="SVD">SVD</option>
                                                <option value="C-section"><fmt:message key="form.formBCAR2020pg1.option.cSection"/></option>
                                                <option value="Vacuum"><fmt:message key="form.formBCAR2020pg1.option.vacuum"/></option>
                                                <option value="Forceps"><fmt:message key="form.formBCAR2020pg1.option.forceps"/></option>
                                                <option value="Vacuum and Forceps"><fmt:message key="form.formBCAR2020pg1.option.vacuumAndForceps"/></option>
                                                <option value="Forceps Trial and C-section"><fmt:message key="form.formBCAR2020pg1.option.forcepsTrialAndCSection"/></option>
                                                </option>
                                            </datalist>
                                            <input type="text" name="t_obHistoryBirthMode5" list="birthmode5"
                                                   placeholder="<fmt:message key='form.formBCAR2020pg1.placeholder.doubleClickForSelection'/>"
                                                   class="data-list-input text-style" maxlength="150"
                                                   value="${carlos:forHtmlAttribute(page.values['t_obHistoryBirthMode5'])}"/>
                                        </div>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryComments5" class="text-style" size="60"
                                               maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryComments5'])}"/>
                                    </td>
                                    <td>
                                        <select name="s_obHistorySex5" style="width: 100%">
                                            <option value=""></option>
                                            <option value="M" title="<fmt:message key='form.formBCAR2020pg1.option.male'/>">M</option>
                                            <option value="F" title="<fmt:message key='form.formBCAR2020pg1.option.female'/>">F</option>
                                            <option value="U" title="<fmt:message key='form.formBCAR2020pg1.option.undifferentiated'/>">U</option>
                                            <option value="O" title="<fmt:message key='form.formBCAR2020pg1.option.other'/>">O</option>
                                        </select>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryBirthWeight5" class="text-style" size="60"
                                               maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryBirthWeight5'])}"/>
                                    </td>
                                    <td>
                                        <input type="text" name="t_obHistoryBreastFed5" class="text-style" size="60"
                                               maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_obHistoryBreastFed5'])}"/>
                                    </td>
                                    <td>
                                        <div style="width:auto;">
                                            <datalist id="childhealth5">
                                                <option value=""><fmt:message key="form.formBCAR2020pg1.option.other"/></option>
                                                <option value="A&W"><fmt:message key="form.formBCAR2020pg1.option.aw"/></option>
                                            </datalist>
                                            <input type="text" name="t_obHistoryPresentHealth5" list="childhealth5"
                                                   placeholder="<fmt:message key='form.formBCAR2020pg1.placeholder.doubleClickForSelection'/>"
                                                   class="data-list-input text-style" maxlength="150"
                                                   value="${carlos:forHtmlAttribute(page.values['t_obHistoryPresentHealth5'])}"/>
                                        </div>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                    <tr>
                        <td colspan="2">
                            <table border="1">
                                <tr height="320px">
                                    <td width="33%">
                                        <!-- Present Pregnancy -->
                                        <span class="title"><fmt:message key="form.formBCAR2020pg1.section.presentPregnancy"/></span><br/>
                                        <table border="0" class="noColumn">
                                            <tr>
                                                <th width="8%"><span class="title"><a href="#" id="presentPregnancyNo"
                                                                                      class="noLink"
                                                                                      title="<fmt:message key='form.formBCAR2020pg1.title.setAllPresentPregnancyToNo'/>"><fmt:message key="global.no"/></a></span>
                                                </th>
                                                <th width="8%"><span class="title"><fmt:message key="global.yes"/></span></th>
                                                <th width="84%"><span class="sub-text">(specify)</span></th>
                                            </tr>
                                            <tr>
                                                <td>
                                                    <input type="checkbox"
                                                           name="c_presentPregnancyARTNo" ${page.checked('c_presentPregnancyARTNo')} />
                                                </td>
                                                <td>
                                                    <input type="checkbox"
                                                           name="c_presentPregnancyARTYes" ${page.checked('c_presentPregnancyARTYes')} />
                                                </td>
                                                <td>
                                                    <fmt:message key="form.formBCAR2020pg1.label.art"/> <span class="sub-text">(<fmt:message key="form.formBCAR2020pg1.label.selectOneOnly"/>)</span>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td></td>
                                                <td></td>
                                                <td><input type="checkbox"
                                                           name="c_presentPregnancyARTOvaStim" ${page.checked('c_presentPregnancyARTOvaStim')} /><fmt:message key="form.formBCAR2020pg1.option.ovarStimOnly"/>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td></td>
                                                <td></td>
                                                <td><input type="checkbox"
                                                           name="c_presentPregnancyARTIUIOnly" ${page.checked('c_presentPregnancyARTIUIOnly')} /><fmt:message key="form.formBCAR2020pg1.option.iuiOnly"/>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td></td>
                                                <td></td>
                                                <td><input type="checkbox"
                                                           name="c_presentPregnancyARTOvaStimIUI" ${page.checked('c_presentPregnancyARTOvaStimIUI')} /><fmt:message key="form.formBCAR2020pg1.option.ovarStimAndIui"/>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td></td>
                                                <td></td>
                                                <td>
                                                    <div class="divFlex">
                                                        <input type="checkbox"
                                                               name="c_presentPregnancyARTIVF" ${page.checked('c_presentPregnancyARTIVF')} />
                                                        <fmt:message key="form.formBCAR2020pg1.option.ivf"/> <span class="sub-text">(<fmt:message key="form.formBCAR2020pg1.label.embryosTransferred"/>)</span>
                                                        <input type="text" name="t_presentPregnancyARTIVFDetails"
                                                               size="10" maxlength="150"
                                                               value="${carlos:forHtmlAttribute(page.values['t_presentPregnancyARTIVFDetails'])}"/>
                                                    </div>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td></td>
                                                <td></td>
                                                <td>
                                                    <div class="divFlex">
                                                        <input type="checkbox"
                                                               name="c_presentPregnancyARTICSI" ${page.checked('c_presentPregnancyARTICSI')} />
                                                        <fmt:message key="form.formBCAR2020pg1.option.icsi"/> <span class="sub-text">(<fmt:message key="form.formBCAR2020pg1.label.embryosTransferred"/>)</span>
                                                        <input type="text" name="t_presentPregnancyARTICSIDetails"
                                                               size="10" maxlength="150"
                                                               value="${carlos:forHtmlAttribute(page.values['t_presentPregnancyARTICSIDetails'])}"/>
                                                    </div>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td></td>
                                                <td></td>
                                                <td>
                                                    <div class="divFlex">
                                                        <input type="checkbox"
                                                               name="c_presentPregnancyARTOther" ${page.checked('c_presentPregnancyARTOther')} />
                                                        <fmt:message key="form.formBCAR2020pg1.option.other"/>
                                                        <input type="text" name="t_presentPregnancyARTOtherDetails"
                                                               size="20" maxlength="150"
                                                               value="${carlos:forHtmlAttribute(page.values['t_presentPregnancyARTOtherDetails'])}"/>
                                                    </div>
                                                </td>
                                            </tr>
                                            <tr><td>
<input type="checkbox" name="c_presentPregnancyBleedingNo" ${page.checked('c_presentPregnancyBleedingNo')}/>
</td><td>
<input type="checkbox" name="c_presentPregnancyBleedingYes" ${page.checked('c_presentPregnancyBleedingYes')}/>
</td><td>
<div class="divFlex">
<fmt:message key="form.formBCAR2020pg1.toggle.presentPregnancyBleeding"/>
<input type="text" name="t_presentPregnancyBleedingDetails" size="10" maxlength="150" value="${carlos:forHtmlAttribute(page.values['t_presentPregnancyBleedingDetails'])}"/>
</div></td></tr>
                                            <tr><td>
<input type="checkbox" name="c_presentPregnancyNauseaNo" ${page.checked('c_presentPregnancyNauseaNo')}/>
</td><td>
<input type="checkbox" name="c_presentPregnancyNauseaYes" ${page.checked('c_presentPregnancyNauseaYes')}/>
</td><td>
<div class="divFlex">
<fmt:message key="form.formBCAR2020pg1.toggle.presentPregnancyNausea"/>
<input type="text" name="t_presentPregnancyNauseaDetails" size="10" maxlength="150" value="${carlos:forHtmlAttribute(page.values['t_presentPregnancyNauseaDetails'])}"/>
</div></td></tr>
                                            <tr><td>
<input type="checkbox" name="c_presentPregnancyTravelNo" ${page.checked('c_presentPregnancyTravelNo')}/>
</td><td>
<input type="checkbox" name="c_presentPregnancyTravelYes" ${page.checked('c_presentPregnancyTravelYes')}/>
</td><td>
<div class="divFlex">
<fmt:message key="form.formBCAR2020pg1.toggle.presentPregnancyTravel"/>
<input type="text" name="t_presentPregnancyTravelDetails" size="10" maxlength="150" value="${carlos:forHtmlAttribute(page.values['t_presentPregnancyTravelDetails'])}"/>
</div></td></tr>
                                            <tr><td>
<input type="checkbox" name="c_presentPregnancyInfectionNo" ${page.checked('c_presentPregnancyInfectionNo')}/>
</td><td>
<input type="checkbox" name="c_presentPregnancyInfectionYes" ${page.checked('c_presentPregnancyInfectionYes')}/>
</td><td>
<div class="divFlex">
<fmt:message key="form.formBCAR2020pg1.toggle.presentPregnancyInfection"/>
<input type="text" name="t_presentPregnancyInfectionDetails" size="10" maxlength="150" value="${carlos:forHtmlAttribute(page.values['t_presentPregnancyInfectionDetails'])}"/>
</div></td></tr>
                                            <tr><td>
<input type="checkbox" name="c_presentPregnancyOtherNo" ${page.checked('c_presentPregnancyOtherNo')}/>
</td><td>
<input type="checkbox" name="c_presentPregnancyOtherYes" ${page.checked('c_presentPregnancyOtherYes')}/>
</td><td>
<div class="divFlex">
<fmt:message key="form.formBCAR2020pg1.option.other"/>
<input type="text" name="t_presentPregnancyOtherDetails" size="10" maxlength="150" value="${carlos:forHtmlAttribute(page.values['t_presentPregnancyOtherDetails'])}"/>
</div></td></tr>
                                        </table>
                                    </td>
                                    <td width="33%" rowspan="2">
                                        <!-- Medical History -->
                                        <span class="title"><fmt:message key="form.formBCAR2020pg1.section.medicalHistory"/></span><br/>
                                        <table border="0" class="noColumn">
                                            <tr>
                                                <th width="8%"><span class="title"><a href="#" id="medicalHistoryNo"
                                                                                      class="noLink"
                                                                                      title="<fmt:message key='form.formBCAR2020pg1.title.setAllMedicalHistoryToNo'/>"><fmt:message key="global.no"/></a></span>
                                                </th>
                                                <th width="8%"><span class="title"><fmt:message key="global.yes"/></span></th>
                                                <th width="84%"><span class="sub-text">(specify)</span></th>
                                            </tr>
                                            <tr><td>
<input type="checkbox" name="c_medicalHistorySurgeryNo" ${page.checked('c_medicalHistorySurgeryNo')}/>
</td><td>
<input type="checkbox" name="c_medicalHistorySurgeryYes" ${page.checked('c_medicalHistorySurgeryYes')}/>
</td><td>
<div class="divFlex">
<fmt:message key="form.formBCAR2020pg1.toggle.medicalHistorySurgery"/>
<input type="text" name="t_medicalHistorySurgeryDetails" size="10" maxlength="150" value="${carlos:forHtmlAttribute(page.values['t_medicalHistorySurgeryDetails'])}"/>
</div></td></tr>
                                            <tr><td>
<input type="checkbox" name="c_medicalHistoryAnestheticComplicationsNo" ${page.checked('c_medicalHistoryAnestheticComplicationsNo')}/>
</td><td>
<input type="checkbox" name="c_medicalHistoryAnestheticComplicationsYes" ${page.checked('c_medicalHistoryAnestheticComplicationsYes')}/>
</td><td>
<div class="divFlex">
<fmt:message key="form.formBCAR2020pg1.toggle.anestheticComplications"/>
<input type="text" name="t_medicalHistoryAnestheticComplicationsDetails" size="10" maxlength="150" value="${carlos:forHtmlAttribute(page.values['t_medicalHistoryAnestheticComplicationsDetails'])}"/>
</div></td></tr>
                                            <tr><td>
<input type="checkbox" name="c_medicalHistoryNeuroNo" ${page.checked('c_medicalHistoryNeuroNo')}/>
</td><td>
<input type="checkbox" name="c_medicalHistoryNeuroYes" ${page.checked('c_medicalHistoryNeuroYes')}/>
</td><td>
<div class="divFlex">
<fmt:message key="form.formBCAR2020pg1.toggle.neuro"/>
<input type="text" name="t_medicalHistoryNeuroDetails" size="10" maxlength="150" value="${carlos:forHtmlAttribute(page.values['t_medicalHistoryNeuroDetails'])}"/>
</div></td></tr>
                                            <tr><td>
<input type="checkbox" name="c_medicalHistoryRespNo" ${page.checked('c_medicalHistoryRespNo')}/>
</td><td>
<input type="checkbox" name="c_medicalHistoryRespYes" ${page.checked('c_medicalHistoryRespYes')}/>
</td><td>
<div class="divFlex">
<fmt:message key="form.formBCAR2020pg1.toggle.resp"/>
<input type="text" name="t_medicalHistoryRespDetails" size="10" maxlength="150" value="${carlos:forHtmlAttribute(page.values['t_medicalHistoryRespDetails'])}"/>
</div></td></tr>
                                            <tr>
                                                <td>
                                                    <input type="checkbox"
                                                           name="c_medicalHistoryCVNo" ${page.checked('c_medicalHistoryCVNo')} />
                                                </td>
                                                <td>
                                                    <input type="checkbox"
                                                           name="c_medicalHistoryCVYes" ${page.checked('c_medicalHistoryCVYes')} />
                                                </td>
                                                <td>
                                                    CV:
                                                    <input type="checkbox"
                                                           name="c_medicalHistoryCVHypert" ${page.checked('c_medicalHistoryCVHypert')} />Hypertension
                                                    <input type="checkbox"
                                                           name="c_medicalHistoryCVPrevHypert" ${page.checked('c_medicalHistoryCVPrevHypert')} />Prev.
                                                    hypert. in preg.
                                                </td>
                                            </tr>
                                            <tr>
                                                <td></td>
                                                <td></td>
                                                <td style="padding-left:25px;">
                                                    <div class="divFlex">
                                                        <input type="checkbox"
                                                               name="c_medicalHistoryCVOther" ${page.checked('c_medicalHistoryCVOther')} />
                                                    <fmt:message key="form.formBCAR2020pg1.option.other"/>
                                                        <input type="text" name="t_medicalHistoryCVOtherDetails"
                                                               size="30" maxlength="150"
                                                               value="${carlos:forHtmlAttribute(page.values['t_medicalHistoryCVOtherDetails'])}"/>
                                                    </div>
                                                </td>
                                            </tr>
                                            <tr><td>
<input type="checkbox" name="c_medicalHistoryAbdoNo" ${page.checked('c_medicalHistoryAbdoNo')}/>
</td><td>
<input type="checkbox" name="c_medicalHistoryAbdoYes" ${page.checked('c_medicalHistoryAbdoYes')}/>
</td><td>
<div class="divFlex">
<fmt:message key="form.formBCAR2020pg1.toggle.abdoGI"/>
<input type="text" name="t_medicalHistoryAbdoDetails" size="10" maxlength="150" value="${carlos:forHtmlAttribute(page.values['t_medicalHistoryAbdoDetails'])}"/>
</div></td></tr>
                                            <tr><td>
<input type="checkbox" name="c_medicalHistoryGyneNo" ${page.checked('c_medicalHistoryGyneNo')}/>
</td><td>
<input type="checkbox" name="c_medicalHistoryGyneYes" ${page.checked('c_medicalHistoryGyneYes')}/>
</td><td>
<div class="divFlex">
<fmt:message key="form.formBCAR2020pg1.toggle.gyneGU"/>
<input type="text" name="t_medicalHistoryGyneDetails" size="10" maxlength="150" value="${carlos:forHtmlAttribute(page.values['t_medicalHistoryGyneDetails'])}"/>
</div></td></tr>
                                            <tr>
                                                <td>
                                                    <input type="checkbox"
                                                           name="c_medicalHistoryHematologyNo" ${page.checked('c_medicalHistoryHematologyNo')} />
                                                </td>
                                                <td>
                                                    <input type="checkbox"
                                                           name="c_medicalHistoryHematologyYes" ${page.checked('c_medicalHistoryHematologyYes')} />
                                                </td>
                                                <td>
                                                    <fmt:message key="form.formBCAR2020pg1.toggle.hematology"/>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td></td>
                                                <td colspan="2">
                                                    <div class="divFlex">
                                                        <input type="text" name="t_medicalHistoryHematologyDetails"
                                                               size="30" maxlength="150"
                                                               value="${carlos:forHtmlAttribute(page.values['t_medicalHistoryHematologyDetails'])}"/>
                                                    </div>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td>
                                                    <input type="checkbox"
                                                           name="c_medicalHistoryEndocrineNo" ${page.checked('c_medicalHistoryEndocrineNo')} />
                                                </td>
                                                <td>
                                                    <input type="checkbox"
                                                           name="c_medicalHistoryEndocrineYes" ${page.checked('c_medicalHistoryEndocrineYes')} />
                                                </td>
                                                <td>
                                                    <div class="flex-container">
                                                        <div class="flex-row">
                                                            <div class="flex-column-title">
                                                                <fmt:message key="form.formBCAR2020pg1.toggle.endocrineHeading"/>
                                                            </div>
                                                            <div class="flex-quad-column">
                                                            </div>
                                                        </div>
                                                        <div class="flex-row">
                                                            <div class="flex-column-title">
                                                            </div>
                                                            <div class="flex-column">
                                                                <input type="checkbox"
                                                                       name="c_medicalHistoryEndocrineT1DM" ${page.checked('c_medicalHistoryEndocrineT1DM')} />
                                                                T1DM
                                                            </div>
                                                            <div class="flex-column">
                                                                <input type="checkbox"
                                                                       name="c_medicalHistoryEndocrineT2DM" ${page.checked('c_medicalHistoryEndocrineT2DM')} />
                                                                T2DM
                                                            </div>
                                                            <div class="flex-double-column">
                                                                <input type="checkbox"
                                                                       name="c_medicalHistoryEndocrinePrevGDM" ${page.checked('c_medicalHistoryEndocrinePrevGDM')} />
                                                                Prev. GDM
                                                            </div>
                                                        </div>
                                                        <div class="flex-row">
                                                            <div class="flex-column-title"></div>
                                                            <div class="flex-quad-column">
                                                                <input type="checkbox"
                                                                       name="c_medicalHistoryEndocrineThyroid" ${page.checked('c_medicalHistoryEndocrineThyroid')} />
                                                                Thyroid
                                                            </div>
                                                        </div>
                                                        <div class="flex-row">
                                                            <div class="flex-column-title"></div>
                                                            <div class="flex-quad-column">
                                                                <div class="divFlex">
                                                                    <input type="checkbox"
                                                                           name="c_medicalHistoryEndocrineOther" ${page.checked('c_medicalHistoryEndocrineOther')} />
                                                        <fmt:message key="form.formBCAR2020pg1.option.other"/>
                                                                    <input type="text"
                                                                           name="t_medicalHistoryEndocrineOtherDetails"
                                                                           size="20" maxlength="150"
                                                                           value="${carlos:forHtmlAttribute(page.values['t_medicalHistoryEndocrineOtherDetails'])}"/>
                                                                </div>
                                                            </div>
                                                        </div>
                                                    </div>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td>
                                                    <input type="checkbox"
                                                           name="c_medicalHistoryMentalNo" ${page.checked('c_medicalHistoryMentalNo')} />
                                                </td>
                                                <td>
                                                    <input type="checkbox"
                                                           name="c_medicalHistoryMentalYes" ${page.checked('c_medicalHistoryMentalYes')} />
                                                </td>
                                                <td>
                                                    <div class="flex-container">
                                                        <div class="flex-row">
                                                            <div class="flex-column-title">
                                                                <fmt:message key="form.formBCAR2020pg1.toggle.mentalHealthHeading"/>
                                                            </div>
                                                            <div class="flex-quad-column">
                                                            </div>
                                                        </div>
                                                        <div class="flex-row">
                                                            <div class="flex-column-title">
                                                            </div>
                                                            <div class="flex-quad-column">
                                                                <input type="checkbox"
                                                                       name="c_medicalHistoryMHAnxiety" ${page.checked('c_medicalHistoryMHAnxiety')} />
                                                                <fmt:message key="form.formBCAR2020pg1.toggle.anxiety"/>
                                                            </div>
                                                        </div>
                                                        <div class="flex-row">
                                                            <div class="flex-column-title"></div>
                                                            <div class="flex-double-column">
                                                                <input type="checkbox"
                                                                       name="c_medicalHistoryMHDepression" ${page.checked('c_medicalHistoryMHDepression')} />
                                                                <fmt:message key="form.formBCAR2020pg1.toggle.depression"/>
                                                            </div>
                                                            <div class="flex-double-column">
                                                                <input type="checkbox"
                                                                       name="c_medicalHistoryMHPrevPPD" ${page.checked('c_medicalHistoryMHPrevPPD')} />
                                                                <fmt:message key="form.formBCAR2020pg1.toggle.prevPpd"/>
                                                            </div>
                                                        </div>
                                                        <div class="flex-row">
                                                            <div class="flex-column-title">
                                                            </div>
                                                            <div class="flex-quad-column">
                                                                <input type="checkbox"
                                                                       name="c_medicalHistoryMHBipolar" ${page.checked('c_medicalHistoryMHBipolar')} />
                                                                <fmt:message key="form.formBCAR2020pg1.toggle.bipolar"/>
                                                            </div>
                                                        </div>
                                                        <div class="flex-row">
                                                            <div class="flex-column-title">
                                                            </div>
                                                            <div class="flex-quad-column">
                                                                <input type="checkbox"
                                                                       name="c_medicalHistoryMHEatingDisorder" ${page.checked('c_medicalHistoryMHEatingDisorder')} />
                                                                <fmt:message key="form.formBCAR2020pg1.toggle.eatingDisorder"/>
                                                            </div>
                                                        </div>
                                                        <div class="flex-row">
                                                            <div class="flex-column-title">
                                                            </div>
                                                            <div class="flex-quad-column">
                                                                <input type="checkbox"
                                                                       name="c_medicalHistoryMHSubstanceUse" ${page.checked('c_medicalHistoryMHSubstanceUse')} />
                                                                <fmt:message key="form.formBCAR2020pg1.toggle.substanceUseDisorderHeading"/>
                                                            </div>
                                                        </div>
                                                        <div class="flex-row">
                                                            <div class="flex-column-title-alt">
                                                            </div>
                                                            <div class="flex-quad-column">
                                                                <input type="checkbox"
                                                                       name="c_medicalHistoryMHMethadone" ${page.checked('c_medicalHistoryMHMethadone')} />
                                                                <fmt:message key="form.formBCAR2020pg1.toggle.methadone"/>
                                                            </div>
                                                        </div>
                                                        <div class="flex-row">
                                                            <div class="flex-column-title-alt">
                                                            </div>
                                                            <div class="flex-quad-column">
                                                                <input type="checkbox"
                                                                       name="c_medicalHistoryMHSuboxone" ${page.checked('c_medicalHistoryMHSuboxone')} />
                                                                <fmt:message key="form.formBCAR2020pg1.toggle.suboxone"/>
                                                            </div>
                                                        </div>
                                                        <div class="flex-row">
                                                            <div class="flex-column-title">
                                                            </div>
                                                            <div class="flex-quad-column">
                                                                <div class="divFlex">
                                                                    <input type="checkbox"
                                                                           name="c_medicalHistoryMHOther" ${page.checked('c_medicalHistoryMHOther')} />
                                                                    <fmt:message key="form.formBCAR2020pg1.option.other"/>
                                                                    <input type="text"
                                                                           name="t_medicalHistoryMHOtherDetails"
                                                                           size="10" maxlength="150"
                                                                           value="${carlos:forHtmlAttribute(page.values['t_medicalHistoryMHOtherDetails'])}"/>
                                                                </div>
                                                            </div>
                                                        </div>
                                                    </div>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td>
                                                    <input type="checkbox"
                                                           name="c_medicalHistoryInfectiousNo" ${page.checked('c_medicalHistoryInfectiousNo')} />
                                                </td>
                                                <td>
                                                    <input type="checkbox"
                                                           name="c_medicalHistoryInfectiousYes" ${page.checked('c_medicalHistoryInfectiousYes')} />
                                                </td>
                                                <td>
                                                    <div class="flex-container">
                                                        <div class="flex-row">
                                                            <div class="flex-column-title">
                                                                <fmt:message key="form.formBCAR2020pg1.toggle.infectiousDiseasesHeading"/>
                                                            </div>
                                                            <div class="flex-quad-column">
                                                            </div>
                                                        </div>
                                                        <div class="flex-row">
                                                            <div class="flex-column-title">
                                                            </div>
                                                            <div class="flex-quad-column">
                                                                <input type="checkbox"
                                                                       name="c_medicalHistoryIDVaricella" ${page.checked('c_medicalHistoryIDVaricella')} />
                                                                <fmt:message key="form.formBCAR2020pg1.toggle.varicella"/>
                                                            </div>
                                                        </div>
                                                        <div class="flex-row">
                                                            <div class="flex-column-title">
                                                            </div>
                                                            <div class="flex-quad-column">
                                                                <input type="checkbox"
                                                                       name="c_medicalHistoryIDHSV" ${page.checked('c_medicalHistoryIDHSV')} />
                                                                <fmt:message key="form.formBCAR2020pg1.toggle.hsv"/>
                                                            </div>
                                                        </div>
                                                        <div class="flex-row">
                                                            <div class="flex-column-title">
                                                            </div>
                                                            <div class="flex-quad-column">
                                                                <div class="divFlex">
                                                                    <input type="checkbox"
                                                                           name="c_medicalHistoryIDOther" ${page.checked('c_medicalHistoryIDOther')} />
                                                                    <fmt:message key="form.formBCAR2020pg1.option.other"/>
                                                                    <input type="text"
                                                                           name="t_medicalHistoryIDOtherDetails"
                                                                           size="10" maxlength="150"
                                                                           value="${carlos:forHtmlAttribute(page.values['t_medicalHistoryIDOtherDetails'])}"/>
                                                                </div>
                                                            </div>
                                                        </div>
                                                    </div>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td>
                                                    <input type="checkbox"
                                                           name="c_medicalHistoryImmunizationsNo" ${page.checked('c_medicalHistoryImmunizationsNo')} />
                                                </td>
                                                <td>
                                                    <input type="checkbox"
                                                           name="c_medicalHistoryImmunizationsYes" ${page.checked('c_medicalHistoryImmunizationsYes')} />
                                                </td>
                                                <td>
                                                    <div class="flex-container">
                                                        <div class="flex-row">
                                                            <div class=flex-column-title">
                                                                <fmt:message key="form.formBCAR2020pg1.toggle.immunizationsHeading"/>
                                                            </div>
                                                            <div class="flex-quad-column">
                                                            </div>
                                                        </div>
                                                        <div class="flex-row">
                                                            <div class="flex-column-title">
                                                            </div>
                                                            <div class="flex-quad-column">
                                                                <input type="checkbox"
                                                                       name="c_medicalHistoryImmunizationsFlu" ${page.checked('c_medicalHistoryImmunizationsFlu')} />
                                                                <fmt:message key="form.formBCAR2020pg1.toggle.flu"/>
                                                                <span class="sub-text">(dd/mm/yyyy)</span>
                                                                <input type="text"
                                                                       id="d_medicalHistoryImmunizationsFluDate"
                                                                       name="d_medicalHistoryImmunizationsFluDate"
                                                                       title="Medical History - Immunizations Flu - Date"
                                                                       size="10" maxlength="150"
                                                                       value="${carlos:forHtmlAttribute(page.values['d_medicalHistoryImmunizationsFluDate'])}"/>
                                                                <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                     id="d_medicalHistoryImmunizationsFluDate_cal">
                                                            </div>
                                                        </div>
                                                        <div class="flex-row">
                                                            <div class="flex-column-title">
                                                            </div>
                                                            <div class="flex-quad-column">
                                                                <input type="checkbox"
                                                                       name="c_medicalHistoryImmunizationsTDAP" ${page.checked('c_medicalHistoryImmunizationsTDAP')} />
                                                                <fmt:message key="form.formBCAR2020pg1.toggle.tdap"/>
                                                                <span class="sub-text">(dd/mm/yyyy)</span>
                                                                <input type="text"
                                                                       id="d_medicalHistoryImmunizationsTDAPDate"
                                                                       name="d_medicalHistoryImmunizationsTDAPDate"
                                                                       title="Medical History - Immunizations TDAP - Date"
                                                                       size="8" maxlength="150"
                                                                       value="${carlos:forHtmlAttribute(page.values['d_medicalHistoryImmunizationsTDAPDate'])}"/>
                                                                <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                     id="d_medicalHistoryImmunizationsTDAPDate_cal">
                                                            </div>
                                                        </div>
                                                        <div class="flex-row">
                                                            <div class="flex-column-title">
                                                            </div>
                                                            <div class="flex-quad-column">
                                                                <div class="divFlex">
                                                                    <input type="checkbox"
                                                                           name="c_medicalHistoryImmunizationsOther" ${page.checked('c_medicalHistoryImmunizationsOther')} />
                                                                    <fmt:message key="form.formBCAR2020pg1.option.other"/>
                                                                    <input type="text"
                                                                           name="t_medicalHistoryImmunizationsOtherDetails"
                                                                           size="10" maxlength="150"
                                                                           value="${carlos:forHtmlAttribute(page.values['t_medicalHistoryImmunizationsOtherDetails'])}"/>
                                                                </div>
                                                            </div>
                                                        </div>
                                                    </div>
                                                </td>
                                            </tr>
                                            <tr><td>
<input type="checkbox" name="c_medicalHistoryOtherNo" ${page.checked('c_medicalHistoryOtherNo')}/>
</td><td>
<input type="checkbox" name="c_medicalHistoryOtherYes" ${page.checked('c_medicalHistoryOtherYes')}/>
</td><td>
<div class="divFlex">
<fmt:message key="form.formBCAR2020pg1.option.other"/>
<input type="text" name="t_medicalHistoryOtherDetails" size="10" maxlength="150" value="${carlos:forHtmlAttribute(page.values['t_medicalHistoryOtherDetails'])}"/>
</div></td></tr>
                                        </table>
                                    </td>
                                    <td width="33%" rowspan="2">
                                        <table style="border-collapse: collapse;">
                                            <tr>
                                                <td>
                                                    <!-- Lifestyle/Social Concerns -->
                                                    <span class="title"><fmt:message key="form.formBCAR2020pg1.section.lifestyle"/></span><br/>
                                                    <table border="0" style="border-bottom:black thin solid;"
                                                           class="noColumn">
                                                        <tr>
                                                            <th width="8%"><span class="title"><a href="#"
                                                                                                  id="lifestyleSocialNo"
                                                                                                  class="noLink"
                                                                                                  title="<fmt:message key='form.formBCAR2020pg1.title.setAllLifestyleToNo'/>"><fmt:message key="global.no"/></a></span>
                                                            </th>
                                                            <th width="8%"><span class="title"><fmt:message key="global.yes"/></span></th>
                                                            <th width="84%"><span class="sub-text">(specify)</span></th>
                                                        </tr>
                                                        <tr><td>
<input type="checkbox" name="c_lifestyleDietNo" ${page.checked('c_lifestyleDietNo')}/>
</td><td>
<input type="checkbox" name="c_lifestyleDietYes" ${page.checked('c_lifestyleDietYes')}/>
</td><td>
<div class="divFlex">
<fmt:message key="form.formBCAR2020pg1.toggle.lifestyleDiet"/>
<input type="text" name="t_lifestyleDietDetails" size="10" maxlength="150" value="${carlos:forHtmlAttribute(page.values['t_lifestyleDietDetails'])}"/>
</div></td></tr>
                                                        <tr><td>
<input type="checkbox" name="c_lifestyleExerciseNo" ${page.checked('c_lifestyleExerciseNo')}/>
</td><td>
<input type="checkbox" name="c_lifestyleExerciseYes" ${page.checked('c_lifestyleExerciseYes')}/>
</td><td>
<div class="divFlex">
<fmt:message key="form.formBCAR2020pg1.toggle.lifestyleExercise"/>
<input type="text" name="t_lifestyleExerciseDetails" size="10" maxlength="150" value="${carlos:forHtmlAttribute(page.values['t_lifestyleExerciseDetails'])}"/>
</div></td></tr>
                                                        <tr><td>
<input type="checkbox" name="c_lifestyleFinancialNo" ${page.checked('c_lifestyleFinancialNo')}/>
</td><td>
<input type="checkbox" name="c_lifestyleFinancialYes" ${page.checked('c_lifestyleFinancialYes')}/>
</td><td>
<div class="divFlex">
<fmt:message key="form.formBCAR2020pg1.toggle.lifestyleFinancial"/>
<input type="text" name="t_lifestyleFinancialDetails" size="10" maxlength="150" value="${carlos:forHtmlAttribute(page.values['t_lifestyleFinancialDetails'])}"/>
</div></td></tr>
                                                        <tr><td>
<input type="checkbox" name="c_lifestyleHousingNo" ${page.checked('c_lifestyleHousingNo')}/>
</td><td>
<input type="checkbox" name="c_lifestyleHousingYes" ${page.checked('c_lifestyleHousingYes')}/>
</td><td>
<div class="divFlex">
<fmt:message key="form.formBCAR2020pg1.toggle.lifestyleHousing"/>
<input type="text" name="t_lifestyleHousingDetails" size="10" maxlength="150" value="${carlos:forHtmlAttribute(page.values['t_lifestyleHousingDetails'])}"/>
</div></td></tr>
                                                        <tr><td>
<input type="checkbox" name="c_lifestyleTransportationNo" ${page.checked('c_lifestyleTransportationNo')}/>
</td><td>
<input type="checkbox" name="c_lifestyleTransportationYes" ${page.checked('c_lifestyleTransportationYes')}/>
</td><td>
<div class="divFlex">
<fmt:message key="form.formBCAR2020pg1.toggle.lifestyleTransportation"/>
<input type="text" name="t_lifestyleTransportationDetails" size="10" maxlength="150" value="${carlos:forHtmlAttribute(page.values['t_lifestyleTransportationDetails'])}"/>
</div></td></tr>
                                                        <tr><td>
<input type="checkbox" name="c_lifestyleSafetyNo" ${page.checked('c_lifestyleSafetyNo')}/>
</td><td>
<input type="checkbox" name="c_lifestyleSafetyYes" ${page.checked('c_lifestyleSafetyYes')}/>
</td><td>
<div class="divFlex">
<fmt:message key="form.formBCAR2020pg1.toggle.lifestyleSafety"/>
<input type="text" name="t_lifestyleSafetyDetails" size="10" maxlength="150" value="${carlos:forHtmlAttribute(page.values['t_lifestyleSafetyDetails'])}"/>
</div></td></tr>
                                                        <tr>
                                                            <td>
                                                                <input type="checkbox"
                                                                       name="c_lifestyleGenderViolNo" ${page.checked('c_lifestyleGenderViolNo')} />
                                                            </td>
                                                            <td>
                                                                <input type="checkbox"
                                                                       name="c_lifestyleGenderViolYes" ${page.checked('c_lifestyleGenderViolYes')} />
                                                            </td>
                                                            <td>
                                                                <div class="flex-container">
                                                                    <div class="flex-row">
                                                                        <div class="flex-column-title-alt">
                                                                            <fmt:message key="form.formBCAR2020pg1.section.genderBasedViolence"/>
                                                                        </div>
                                                                    </div>
                                                                    <div class="flex-row">
                                                                        <div class="flex-column-title">
                                                                        </div>
                                                                        <div class="flex-double-column">
                                                                            <input type="checkbox"
                                                                                   name="c_lifestyleGenderViolPartner" ${page.checked('c_lifestyleGenderViolPartner')} />
                                                                            <fmt:message key="form.formBCAR2020pg1.option.partner"/>
                                                                        </div>
                                                                        <div class="flex-double-column">
                                                                            <input type="checkbox"
                                                                                   name="c_lifestyleGenderViolNonPartner" ${page.checked('c_lifestyleGenderViolNonPartner')} />
                                                                            <fmt:message key="form.formBCAR2020pg1.option.nonPartner"/>
                                                                        </div>
                                                                    </div>
                                                                </div>
                                                            </td>
                                                        </tr>
                                                        <tr><td>
<input type="checkbox" name="c_lifestyleRelationshipsNo" ${page.checked('c_lifestyleRelationshipsNo')}/>
</td><td>
<input type="checkbox" name="c_lifestyleRelationshipsYes" ${page.checked('c_lifestyleRelationshipsYes')}/>
</td><td>
<div class="divFlex">
<fmt:message key="form.formBCAR2020pg1.toggle.relationshipsSupport"/>
<input type="text" name="t_lifestyleRelationshipsDetails" size="10" maxlength="150" value="${carlos:forHtmlAttribute(page.values['t_lifestyleRelationshipsDetails'])}"/>
</div></td></tr>
                                                        <tr><td>
<input type="checkbox" name="c_lifestyleOtherNo" ${page.checked('c_lifestyleOtherNo')}/>
</td><td>
<input type="checkbox" name="c_lifestyleOtherYes" ${page.checked('c_lifestyleOtherYes')}/>
</td><td>
<div class="divFlex">
<fmt:message key="form.formBCAR2020pg1.option.other"/>
<input type="text" name="t_lifestyleOtherDetails" size="10" maxlength="150" value="${carlos:forHtmlAttribute(page.values['t_lifestyleOtherDetails'])}"/>
</div></td></tr>

                                                    </table>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td>
                                                    <!-- Substance Use -->
                                                    <table border="0" style="border-bottom:whitesmoke thin solid;">
                                                        <tr>
                                                            <th width="38%"><span class="title"><fmt:message key="form.formBCAR2020pg1.section.substanceUse"/></span>
                                                            </th>
                                                            <th width="33%"><span
                                                                    class="sub-title"><fmt:message key="form.formBCAR2020pg1.section.substanceUse3Mo"/></span></th>
                                                            <th width="29%"><span class="sub-title"><fmt:message key="form.formBCAR2020pg1.section.substanceUseDuring"/></span>
                                                            </th>
                                                        </tr>
                                                        <tr>
                                                            <td>
                                                                <span class="sub-title"><fmt:message key="form.formBCAR2020pg1.label.alcohol"/></span>
                                                            </td>
                                                            <td>
                                                                <input type="checkbox"
                                                                       name="c_substance3MoAlcoholNo" ${page.checked('c_substance3MoAlcoholNo')} />
                                                                <fmt:message key="global.no"/>
                                                                <input type="checkbox"
                                                                       name="c_substance3MoAlcoholYes" ${page.checked('c_substance3MoAlcoholYes')} />
                                                                <fmt:message key="global.yes"/>:
                                                            </td>
                                                            <td>
                                                                <input type="checkbox"
                                                                       name="c_substancePregAlcoholNo" ${page.checked('c_substancePregAlcoholNo')} />
                                                                <fmt:message key="global.no"/>
                                                                <input type="checkbox"
                                                                       name="c_substancePregAlcoholYes" ${page.checked('c_substancePregAlcoholYes')} />
                                                                <fmt:message key="global.yes"/>:
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td>
                                                                <fmt:message key="form.formBCAR2020pg1.label.drinksPerWeek"/>
                                                            </td>
                                                            <td>
                                                                <input type="text" name="t_substance3MoAlcoholNumDrinks"
                                                                       size="10" maxlength="150"
                                                                       value="${carlos:forHtmlAttribute(page.values['t_substance3MoAlcoholNumDrinks'])}"/>
                                                            </td>
                                                            <td>
                                                                <input type="text"
                                                                       name="t_substancePregAlcoholNumDrinks" size="10"
                                                                       maxlength="150"
                                                                       value="${carlos:forHtmlAttribute(page.values['t_substancePregAlcoholNumDrinks'])}"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td>
                                                                <fmt:message key="form.formBCAR2020pg1.label.fourPlusDrinks"/>
                                                            </td>
                                                            <td>
                                                                <input type="checkbox"
                                                                       name="c_substance3MoAlcohol4DrinksNo" ${page.checked('c_substance3MoAlcohol4DrinksNo')} />
                                                                <fmt:message key="global.no"/>
                                                                <input type="checkbox"
                                                                       name="c_substance3MoAlcohol4DrinksYes" ${page.checked('c_substance3MoAlcohol4DrinksYes')} />
                                                                <fmt:message key="global.yes"/>:
                                                            </td>
                                                            <td>
                                                                <input type="checkbox"
                                                                       name="c_substancePregAlcohol4DrinksNo" ${page.checked('c_substancePregAlcohol4DrinksNo')} />
                                                                <fmt:message key="global.no"/>
                                                                <input type="checkbox"
                                                                       name="c_substancePregAlcohol4DrinksYes" ${page.checked('c_substancePregAlcohol4DrinksYes')} />
                                                                <fmt:message key="global.yes"/>:
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td colspan="3">
                                                                <fmt:message key="form.formBCAR2020pg1.label.quitAlcohol"/>
                                                                <input type="checkbox"
                                                                       name="c_substanceQuitAlcoholNo" ${page.checked('c_substanceQuitAlcoholNo')} />
                                                                <fmt:message key="global.no"/>
                                                                <input type="checkbox"
                                                                       name="c_substanceQuitAlcoholYes" ${page.checked('c_substanceQuitAlcoholYes')} />
                                                                <fmt:message key="global.yes"/>:
                                                                <span class="sub-text">(dd/mm/yyyy)</span>
                                                                <input type="text" id="d_substanceQuitAlcoholDate"
                                                                       name="d_substanceQuitAlcoholDate"
                                                                       title="Substance Use - Quit Alchohol - Date"
                                                                       size="10" maxlength="150"
                                                                       value="${carlos:forHtmlAttribute(page.values['d_substanceQuitAlcoholDate'])}"/>
                                                                <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                     id="d_substanceQuitAlcoholDate_cal">
                                                            </td>
                                                        </tr>
                                                    </table>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td>
                                                    <!-- Tobacco -->
                                                    <table border="0" style="border-bottom:whitesmoke thin solid;"
                                                           style="border-bottom:whitesmoke thin solid;">
                                                        <tr>
                                                            <td width="38%">
                                                                <span class="sub-title"><fmt:message key="form.formBCAR2020pg1.label.tobacco"/></span>
                                                            </td>
                                                            <td width="33%">
                                                                <input type="checkbox"
                                                                       name="c_substance3MoTobaccoNo" ${page.checked('c_substance3MoTobaccoNo')} />
                                                                <fmt:message key="global.no"/>
                                                                <input type="checkbox"
                                                                       name="c_substance3MoTobaccoYes" ${page.checked('c_substance3MoTobaccoYes')} />
                                                                <fmt:message key="global.yes"/>:
                                                            </td>
                                                            <td width="29%">
                                                                <input type="checkbox"
                                                                       name="c_substancePregTobaccoNo" ${page.checked('c_substancePregTobaccoNo')} />
                                                                <fmt:message key="global.no"/>
                                                                <input type="checkbox"
                                                                       name="c_substancePregTobaccoYes" ${page.checked('c_substancePregTobaccoYes')} />
                                                                <fmt:message key="global.yes"/>:
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td>
                                                                # Cigarette per week
                                                            </td>
                                                            <td>
                                                                <input type="text" name="t_substance3MoTobaccoNumCig"
                                                                       size="10" maxlength="150"
                                                                       value="${carlos:forHtmlAttribute(page.values['t_substance3MoTobaccoNumCig'])}"/>
                                                            </td>
                                                            <td>
                                                                <input type="text" name="t_substancePregTobaccoNumCig"
                                                                       size="10" maxlength="150"
                                                                       value="${carlos:forHtmlAttribute(page.values['t_substancePregTobaccoNumCig'])}"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td>
                                                                Exposed to 2nd-hand smoke
                                                            </td>
                                                            <td>
                                                                <input type="checkbox"
                                                                       name="c_substance3MoTobaccoSecHndSmkNo" ${page.checked('c_substance3MoTobaccoSecHndSmkNo')} />
                                                                <fmt:message key="global.no"/>
                                                                <input type="checkbox"
                                                                       name="c_substance3MoTobaccoSecHndSmkYes" ${page.checked('c_substance3MoTobaccoSecHndSmkYes')} />
                                                                <fmt:message key="global.yes"/>:
                                                            </td>
                                                            <td>
                                                                <input type="checkbox"
                                                                       name="c_substancePregTobaccoSecHndSmkNo" ${page.checked('c_substancePregTobaccoSecHndSmkNo')} />
                                                                <fmt:message key="global.no"/>
                                                                <input type="checkbox"
                                                                       name="c_substancePregTobaccoSecHndSmkYes" ${page.checked('c_substancePregTobaccoSecHndSmkYes')} />
                                                                <fmt:message key="global.yes"/>:
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td colspan="3">
                                                                <fmt:message key="form.formBCAR2020pg1.label.quitTobacco"/>
                                                                <input type="checkbox"
                                                                       name="c_substanceQuitTobaccoNo" ${page.checked('c_substanceQuitTobaccoNo')} />
                                                                <fmt:message key="global.no"/>
                                                                <input type="checkbox"
                                                                       name="c_substanceQuitTobaccoYes" ${page.checked('c_substanceQuitTobaccoYes')} />
                                                                <fmt:message key="global.yes"/>:
                                                                <span class="sub-text">(dd/mm/yyyy)</span>
                                                                <input type="text" id="d_substanceQuitTobaccoDate"
                                                                       name="d_substanceQuitTobaccoDate"
                                                                       title="<fmt:message key='form.formBCAR2020pg1.title.substanceUseQuitTobaccoDate'/>"
                                                                       size="9" maxlength="150"
                                                                       value="${carlos:forHtmlAttribute(page.values['d_substanceQuitTobaccoDate'])}"/>
                                                                <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                     id="d_substanceQuitTobaccoDate_cal">
                                                            </td>
                                                        </tr>
                                                    </table>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td>
                                                    <!-- Cannabis -->
                                                    <table border="0" style="border-bottom:whitesmoke thin solid;">
                                                        <tr>
                                                            <td width="38%">
                                                                <span class="sub-title"><fmt:message key="form.formBCAR2020pg1.label.cannabis"/></span>
                                                            </td>
                                                            <td width="33%">
                                                                <input type="checkbox"
                                                                       name="c_substance3MoCannabisNo" ${page.checked('c_substance3MoCannabisNo')} />
                                                                <fmt:message key="global.no"/>
                                                                <input type="checkbox"
                                                                       name="c_substance3MoCannabisYes" ${page.checked('c_substance3MoCannabisYes')} />
                                                                <fmt:message key="global.yes"/>:
                                                            </td>
                                                            <td width="29%">
                                                                <input type="checkbox"
                                                                       name="c_substancePregCannabisNo" ${page.checked('c_substancePregCannabisNo')} />
                                                                <fmt:message key="global.no"/>
                                                                <input type="checkbox"
                                                                       name="c_substancePregCannabisYes" ${page.checked('c_substancePregCannabisYes')} />
                                                                <fmt:message key="global.yes"/>:
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td width="38%">
                                                                <fmt:message key="form.formBCAR2020pg1.label.cbdProductsOnly"/>
                                                            </td>
                                                            <td width="33%">
                                                                <input type="checkbox"
                                                                       name="c_substance3MoCannabisCBDOnlyNo" ${page.checked('c_substance3MoCannabisCBDOnlyNo')} />
                                                                <fmt:message key="global.no"/>
                                                                <input type="checkbox"
                                                                       name="c_substance3MoCannabisCBDOnlyYes" ${page.checked('c_substance3MoCannabisCBDOnlyYes')} />
                                                                <fmt:message key="global.yes"/>:
                                                            </td>
                                                            <td width="29%">
                                                                <input type="checkbox"
                                                                       name="c_substancePregCannabisCBDOnlyNo" ${page.checked('c_substancePregCannabisCBDOnlyNo')} />
                                                                <fmt:message key="global.no"/>
                                                                <input type="checkbox"
                                                                       name="c_substancePregCannabisCBDOnlyYes" ${page.checked('c_substancePregCannabisCBDOnlyYes')} />
                                                                <fmt:message key="global.yes"/>:
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td>
                                                                <fmt:message key="form.formBCAR2020pg1.label.usesPerDay"/>
                                                            </td>
                                                            <td>
                                                                <input type="text" name="t_substance3MoCannabisNumUsed"
                                                                       size="10" maxlength="150"
                                                                       value="${carlos:forHtmlAttribute(page.values['t_substance3MoCannabisNumUsed'])}"/>
                                                            </td>
                                                            <td>
                                                                <input type="text" name="t_substancePregCannabisNumUsed"
                                                                       size="10" maxlength="150"
                                                                       value="${carlos:forHtmlAttribute(page.values['t_substancePregCannabisNumUsed'])}"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td>
                                                                <fmt:message key="form.formBCAR2020pg1.label.primaryRoute"/><br/>
                                                                <span class="sub-text">(<fmt:message key="form.formBCAR2020pg1.label.selectOneOnly"/>)</span>
                                                            </td>
                                                            <td>
                                                                <input type="checkbox"
                                                                       name="c_substance3MoCannabisSmoke" ${page.checked('c_substance3MoCannabisSmoke')} />
                                                                Smoke
                                                                <br/>
                                                                <input type="checkbox"
                                                                       name="c_substance3MoCannabisVapo" ${page.checked('c_substance3MoCannabisVapo')} />
                                                                Vaporize
                                                                <br/>
                                                                <input type="checkbox"
                                                                       name="c_substance3MoCannabisEdi" ${page.checked('c_substance3MoCannabisEdi')} />
                                                                Edible/oral
                                                                <br/>
                                                                <input type="checkbox"
                                                                       name="c_substance3MoCannabisOther" ${page.checked('c_substance3MoCannabisOther')} />
                                                                <fmt:message key="form.formBCAR2020pg1.option.other"/>
                                                            </td>
                                                            <td>
                                                                <input type="checkbox"
                                                                       name="c_substancePregCannabisSmoke" ${page.checked('c_substancePregCannabisSmoke')} />
                                                                Smoke
                                                                <br/>
                                                                <input type="checkbox"
                                                                       name="c_substancePregCannabisVapo" ${page.checked('c_substancePregCannabisVapo')} />
                                                                Vaporize
                                                                <br/>
                                                                <input type="checkbox"
                                                                       name="c_substancePregCannabisEdi" ${page.checked('c_substancePregCannabisEdi')} />
                                                                Edible/oral
                                                                <br/>
                                                                <input type="checkbox"
                                                                       name="c_substancePregCannabisOther" ${page.checked('c_substancePregCannabisOther')} />
                                                                <fmt:message key="form.formBCAR2020pg1.option.other"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td colspan="3">
                                                                <fmt:message key="form.formBCAR2020pg1.label.quitCannabis"/>
                                                                <input type="checkbox"
                                                                       name="c_substanceQuitCannabisNo" ${page.checked('c_substanceQuitCannabisNo')} />
                                                                <fmt:message key="global.no"/>
                                                                <input type="checkbox"
                                                                       name="c_substanceQuitCannabisYes" ${page.checked('c_substanceQuitCannabisYes')} />
                                                                <fmt:message key="global.yes"/>:
                                                                <span class="sub-text">(dd/mm/yyyy)</span>
                                                                <input type="text" id="d_substanceQuitCannabisDate"
                                                                       name="d_substanceQuitCannabisDate"
                                                                       title="<fmt:message key='form.formBCAR2020pg1.title.substanceUseQuitCannabisDate'/>"
                                                                       size="8" maxlength="150"
                                                                       value="${carlos:forHtmlAttribute(page.values['d_substanceQuitCannabisDate'])}"/>
                                                                <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                     id="d_substanceQuitCannabisDate_cal">
                                                            </td>
                                                        </tr>
                                                    </table>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td>
                                                    <!-- Others During Preg -->
                                                    <table border="0">
                                                        <tr>
                                                            <td>
                                                                <span class="sub-title"><fmt:message key="form.formBCAR2020pg1.label.otherDuringPreg"/></span>
                                                            </td>
                                                            <td>
                                                                <input type="checkbox"
                                                                       name="c_substanceOthersNo" ${page.checked('c_substanceOthersNo')} />
                                                                <fmt:message key="global.no"/>
                                                                <input type="checkbox"
                                                                       name="c_substanceOthersYes" ${page.checked('c_substanceOthersYes')} />
                                                                <fmt:message key="global.yes"/>:
                                                                <span class="sub-text">(check all that apply)</span>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td>
                                                                <input type="checkbox"
                                                                       name="c_substanceOthersCocaine" ${page.checked('c_substanceOthersCocaine')} />
                                                                <fmt:message key="form.formBCAR2020pg1.label.cocaine"/>
                                                                <input type="checkbox"
                                                                       name="c_substanceOthersOpioids" ${page.checked('c_substanceOthersOpioids')} />
                                                                <fmt:message key="form.formBCAR2020pg1.label.opioids"/>
                                                            </td>
                                                            <td>
                                                                <input type="checkbox"
                                                                       name="c_substanceOthersMeth" ${page.checked('c_substanceOthersMeth')} />
                                                                <fmt:message key="form.formBCAR2020pg1.label.methamphetamines"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td colspan="2">
                                                                <input type="checkbox"
                                                                       name="c_substanceOthersIVDrugs" ${page.checked('c_substanceOthersIVDrugs')} />
                                                                <fmt:message key="form.formBCAR2020pg1.label.ivDrugs"/>
                                                                <input type="checkbox"
                                                                       name="c_substanceOthersPrescDrugs" ${page.checked('c_substanceOthersPrescDrugs')} />
                                                                <fmt:message key="form.formBCAR2020pg1.label.prescriptionDrugs"/>
                                                                <div class="divFlex">
                                                                    <input type="checkbox"
                                                                           name="c_substanceOthersOther" ${page.checked('c_substanceOthersOther')} />
                                                                    <fmt:message key="form.formBCAR2020pg1.label.otherPlural"/>
                                                                    <input type="text"
                                                                           name="t_substanceOthersOtherDetails"
                                                                           size="10" maxlength="150"
                                                                           value="${carlos:forHtmlAttribute(page.values['t_substanceOthersOtherDetails'])}"/>
                                                                </div>
                                                            </td>
                                                        </tr>
                                                    </table>
                                                </td>
                                            </tr>
                                        </table>
                                    </td>
                                </tr>
                                <tr>
                                    <td>
                                        <!-- Family History -->
                                        <span class="title"><fmt:message key="form.formBCAR2020pg1.section.familyHistory"/></span><br/>
                                        <table border="0" class="noColumn">
                                            <tr>
                                                <th width="8%"><span class="title"><a href="#" id="familyHistoryNo"
                                                                                      class="noLink"
                                                                                      title="<fmt:message key='form.formBCAR2020pg1.title.setAllFamilyHistoryToNo'/>"><fmt:message key="global.no"/></a></span>
                                                </th>
                                                <th width="8%"><span class="title"><fmt:message key="global.yes"/></span></th>
                                                <th width="84%"><span class="sub-text">(specify)</span></th>
                                            </tr>
                                            <tr><td>
<input type="checkbox" name="c_familyHistoryAnestheticCompNo" ${page.checked('c_familyHistoryAnestheticCompNo')}/>
</td><td>
<input type="checkbox" name="c_familyHistoryAnestheticCompYes" ${page.checked('c_familyHistoryAnestheticCompYes')}/>
</td><td>
<div class="divFlex">
<fmt:message key="form.formBCAR2020pg1.toggle.anestheticComplications"/>
<input type="text" name="t_familyHistoryAnestheticCompDetails" size="10" maxlength="150" value="${carlos:forHtmlAttribute(page.values['t_familyHistoryAnestheticCompDetails'])}"/>
</div></td></tr>
                                            <tr><td>
<input type="checkbox" name="c_familyHistoryHypertensionNo" ${page.checked('c_familyHistoryHypertensionNo')}/>
</td><td>
<input type="checkbox" name="c_familyHistoryHypertensionYes" ${page.checked('c_familyHistoryHypertensionYes')}/>
</td><td>
<div class="divFlex">
<fmt:message key="form.formBCAR2020pg1.toggle.hypertension"/>
<input type="text" name="t_familyHistoryHypertensionDetails" size="10" maxlength="150" value="${carlos:forHtmlAttribute(page.values['t_familyHistoryHypertensionDetails'])}"/>
</div></td></tr>
                                            <tr><td>
<input type="checkbox" name="c_familyHistoryThromboembolicNo" ${page.checked('c_familyHistoryThromboembolicNo')}/>
</td><td>
<input type="checkbox" name="c_familyHistoryThromboembolicYes" ${page.checked('c_familyHistoryThromboembolicYes')}/>
</td><td>
<div class="divFlex">
<fmt:message key="form.formBCAR2020pg1.toggle.thromboembolic"/>
<input type="text" name="t_familyHistoryThromboembolicDetails" size="10" maxlength="150" value="${carlos:forHtmlAttribute(page.values['t_familyHistoryThromboembolicDetails'])}"/>
</div></td></tr>
                                            <tr><td>
<input type="checkbox" name="c_familyHistoryDiabetesNo" ${page.checked('c_familyHistoryDiabetesNo')}/>
</td><td>
<input type="checkbox" name="c_familyHistoryDiabetesYes" ${page.checked('c_familyHistoryDiabetesYes')}/>
</td><td>
<div class="divFlex">
<fmt:message key="form.formBCAR2020pg1.toggle.diabetes"/>
<input type="text" name="t_familyHistoryDiabetesDetails" size="10" maxlength="150" value="${carlos:forHtmlAttribute(page.values['t_familyHistoryDiabetesDetails'])}"/>
</div></td></tr>
                                            <tr><td>
<input type="checkbox" name="c_familyHistoryMentalHealthNo" ${page.checked('c_familyHistoryMentalHealthNo')}/>
</td><td>
<input type="checkbox" name="c_familyHistoryMentalHealthYes" ${page.checked('c_familyHistoryMentalHealthYes')}/>
</td><td>
<div class="divFlex">
<fmt:message key="form.formBCAR2020pg1.toggle.mentalHealth"/>
<input type="text" name="t_familyHistoryMentalHealthDetails" size="10" maxlength="150" value="${carlos:forHtmlAttribute(page.values['t_familyHistoryMentalHealthDetails'])}"/>
</div></td></tr>
                                            <tr><td>
<input type="checkbox" name="c_familyHistorySubstanceUseNo" ${page.checked('c_familyHistorySubstanceUseNo')}/>
</td><td>
<input type="checkbox" name="c_familyHistorySubstanceUseYes" ${page.checked('c_familyHistorySubstanceUseYes')}/>
</td><td>
<div class="divFlex">
<fmt:message key="form.formBCAR2020pg1.toggle.substanceUseDisorder"/>
<input type="text" name="t_familyHistorySubstanceUseDetails" size="10" maxlength="150" value="${carlos:forHtmlAttribute(page.values['t_familyHistorySubstanceUseDetails'])}"/>
</div></td></tr>
                                            <tr>
                                                <td>
                                                    <input type="checkbox"
                                                           name="c_familyHistoryInheritedConditionsNo" ${page.checked('c_familyHistoryInheritedConditionsNo')} />
                                                </td>
                                                <td>
                                                    <input type="checkbox"
                                                           name="c_familyHistoryInheritedConditionsYes" ${page.checked('c_familyHistoryInheritedConditionsYes')} />
                                                </td>
                                                <td>
                                                    <fmt:message key="form.formBCAR2020pg1.toggle.inheritedConditions"/><br/>
                                                    (eg. Tay-Sachs, Sickle Cell, Congenital Heart Defect, Cystic
                                                    Fibrosis)
                                                </td>
                                            </tr>
                                            <tr>
                                                <td></td>
                                                <td></td>
                                                <td>
                                                    <div class="divFlex">
                                                        <span class="sub-text"><fmt:message key="form.formBCAR2020pg1.label.mother"/></span>
                                                        <input type="text"
                                                               name="t_familyHistoryInheritedConditionsMother" size="10"
                                                               maxlength="150"
                                                               value="${carlos:forHtmlAttribute(page.values['t_familyHistoryInheritedConditionsMother'])}"/>
                                                    </div>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td></td>
                                                <td></td>
                                                <td>
                                                    <div class="divFlex">
                                                        <span class="sub-text"><fmt:message key="form.formBCAR2020pg1.label.biologicalFatherDonor"/></span>
                                                        <input type="text"
                                                               name="t_familyHistoryInheritedConditionsFather" size="10"
                                                               maxlength="150"
                                                               value="${carlos:forHtmlAttribute(page.values['t_familyHistoryInheritedConditionsFather'])}"/>
                                                    </div>
                                                </td>
                                            </tr>
                                            <tr><td>
<input type="checkbox" name="c_familyHistoryOtherNo" ${page.checked('c_familyHistoryOtherNo')}/>
</td><td>
<input type="checkbox" name="c_familyHistoryOtherYes" ${page.checked('c_familyHistoryOtherYes')}/>
</td><td>
<div class="divFlex">
<fmt:message key="form.formBCAR2020pg1.option.other"/>
<input type="text" name="t_familyHistoryOtherDetails" size="10" maxlength="150" value="${carlos:forHtmlAttribute(page.values['t_familyHistoryOtherDetails'])}"/>
</div></td></tr>
                                        </table>
                                    </td>

                                </tr>
                                <tr>
                                    <td colspan="2">

                                        <!-- Initial Physical Examination -->
                                        <span class="title"><fmt:message key="form.formBCAR2020pg1.section.initialExam"/></span>
                                        <fmt:message key="form.formBCAR2020pg1.label.date"/>
                                        <span class="sub-text">(dd/mm/yyyy)</span>
                                        <input type="text" id="d_initialExamDate" name="d_initialExamDate"
                                               title="Initial Physical Examination - Date" size="10" maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['d_initialExamDate'])}"/>
                                        <img src="${pageContext.request.contextPath}/images/cal.gif" id="d_initialExamDate_cal">
                                        <fmt:message key="form.formBCAR2020pg1.label.completedBy"/>
                                        <span class="sub-text">(name)</span>
                                        <input type="text" name="t_initialExamCompletedBy" size="18" maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_initialExamCompletedBy'])}"/>
                                        <table style="border:whitesmoke thin solid;">
                                            <tr>
                                                <td width="10%">
                                                    <div class="divFlex">
                                                        BP
                                                        <input type="text" id="t_initialExamBP" name="t_initialExamBP"
                                                               size="6" maxlength="150" class="calcField"
                                                               data-on-dblclick="bcar2020.measurement-modal" data-target-id="t_initialExamBP" data-measurement-type="BP" data-demographic-no="${carlos:forHtmlAttribute(page.demographicNo)}" data-dob="${carlos:forHtmlAttribute(page.values['t_patientDOB'])}" data-appointment-no=""
                                                               value="${carlos:forHtmlAttribute(page.values.getOrDefault('t_initialExamBP', '0'))}"/>
                                                    </div>
                                                </td>
                                                <td width="20%">
                                                    <div class="divFlex">
                                                        HR
                                                        <span class="sub-text">(per min)</span>
                                                        <input type="text" id="t_initialExamHR" name="t_initialExamHR"
                                                               size="6" maxlength="150" class="calcField"
                                                               data-on-dblclick="bcar2020.measurement-modal" data-target-id="t_initialExamHR" data-measurement-type="HR" data-demographic-no="${carlos:forHtmlAttribute(page.demographicNo)}" data-dob="${carlos:forHtmlAttribute(page.values['t_patientDOB'])}" data-appointment-no=""
                                                               value="${carlos:forHtmlAttribute(page.values.getOrDefault('t_initialExamHR', '0'))}"/>
                                                    </div>
                                                </td>
                                                <td width="10%">
                                                    <div class="divFlex">
                                                        Ht
                                                        <span class="sub-text">(cm)</span>
                                                        <input type="text" id="t_initialExamHT" name="t_initialExamHT"
                                                               size="6" maxlength="150" class="calcField"
                                                               data-on-dblclick="bcar2020.measurement-modal" data-target-id="t_initialExamHT" data-measurement-type="HT" data-demographic-no="${carlos:forHtmlAttribute(page.demographicNo)}" data-dob="${carlos:forHtmlAttribute(page.values['t_patientDOB'])}" data-appointment-no=""
                                                               value="${carlos:forHtmlAttribute(page.values.getOrDefault('t_initialExamHT', '0'))}"/>
                                                    </div>
                                                </td>
                                                <td width="30%">
                                                    <div class="divFlex">
                                                        Pre-preg. Wt*
                                                        <span class="sub-text">(kg)</span>
                                                        <input type="text" id="t_initialExamWT" name="t_initialExamWT"
                                                               size="6" maxlength="150" class="calcField"
                                                               data-on-dblclick="bcar2020.measurement-modal" data-target-id="t_initialExamWT" data-measurement-type="WT" data-demographic-no="${carlos:forHtmlAttribute(page.demographicNo)}" data-dob="${carlos:forHtmlAttribute(page.values['t_patientDOB'])}" data-appointment-no=""
                                                               value="${carlos:forHtmlAttribute(page.values.getOrDefault('t_initialExamWT', '0'))}"/>
                                                    </div>
                                                </td>
                                                <td width="30%">
                                                    <div class="divFlex">
                                                        <fmt:message key="form.formBCAR2020pg1.label.prePregBmi"/>
                                                        <input type="text" name="t_initialExamBMI" size="6"
                                                               maxlength="150" class="calcField"
                                                               data-on-dblclick="bcar2020.calc-bmi"
                                                               value="${carlos:forHtmlAttribute(page.values['t_initialExamBMI'])}"/>
                                                    </div>
                                                </td>
                                            </tr>
                                        </table>
                                        <table border="0">
                                            <tr>
                                                <td width="50%">
                                                    <table border="0" class="noColumn">
                                                        <tr>
                                                            <th width="8%"><span class="title"><a href="#"
                                                                                                  id="initialExam1Norm"
                                                                                                  class="noLink"
                                                                                                  title="<fmt:message key='form.formBCAR2020pg1.title.setAllInitialExamToNormal'/>"><fmt:message key="form.formBCAR2020pg1.option.normal"/></a></span>
                                                            </th>
                                                            <th width="8%" colspan="2"><span class="title"><fmt:message key="form.formBCAR2020pg1.option.abnormal"/></span>
                                                            </th>
                                                            <th width="84%"><span class="sub-text">(specify)</span></th>
                                                        </tr>
                                                        <tr>
                                                            <td>
                                                                <input type="checkbox"
                                                                       name="c_initialExamHeadNorm" ${page.checked('c_initialExamHeadNorm')} />
                                                            </td>
                                                            <td width="30px">
                                                                <input type="checkbox"
                                                                       name="c_initialExamHeadAbNorm" ${page.checked('c_initialExamHeadAbNorm')} />
                                                            </td>
                                                            <td colspan="2">
                                                                <div class="divFlex">
                                                                    <fmt:message key="form.formBCAR2020pg1.label.headNeck"/>
                                                                    <input type="text" name="t_initialExamHeadDetails"
                                                                           size="10" maxlength="150"
                                                                           value="${carlos:forHtmlAttribute(page.values['t_initialExamHeadDetails'])}"/>
                                                                </div>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td>
                                                                <input type="checkbox"
                                                                       name="c_initialExamBreastsNorm" ${page.checked('c_initialExamBreastsNorm')} />
                                                            </td>
                                                            <td width="30px">
                                                                <input type="checkbox"
                                                                       name="c_initialExamBreastsAbNorm" ${page.checked('c_initialExamBreastsAbNorm')} />
                                                            </td>
                                                            <td colspan="2">
                                                                <div class="divFlex">
                                                                    <fmt:message key="form.formBCAR2020pg1.label.breastsNipples"/>
                                                                    <input type="text"
                                                                           name="t_initialExamBreastsDetails" size="10"
                                                                           maxlength="150"
                                                                           value="${carlos:forHtmlAttribute(page.values['t_initialExamBreastsDetails'])}"/>
                                                                </div>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td>
                                                                <input type="checkbox"
                                                                       name="c_initialExamHeartNorm" ${page.checked('c_initialExamHeartNorm')} />
                                                            </td>
                                                            <td width="30px">
                                                                <input type="checkbox"
                                                                       name="c_initialExamHeartAbNorm" ${page.checked('c_initialExamHeartAbNorm')} />
                                                            </td>
                                                            <td colspan="2">
                                                                <div class="divFlex">
                                                                    <fmt:message key="form.formBCAR2020pg1.label.heartLungs"/>
                                                                    <input type="text" name="t_initialExamHeartDetails"
                                                                           size="10" maxlength="150"
                                                                           value="${carlos:forHtmlAttribute(page.values['t_initialExamHeartDetails'])}"/>
                                                                </div>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td>
                                                                <input type="checkbox"
                                                                       name="c_initialExamAbdomenNorm" ${page.checked('c_initialExamAbdomenNorm')} />
                                                            </td>
                                                            <td width="30px">
                                                                <input type="checkbox"
                                                                       name="c_initialExamAbdomenAbNorm" ${page.checked('c_initialExamAbdomenAbNorm')} />
                                                            </td>
                                                            <td colspan="2">
                                                                <div class="divFlex">
                                                                    <fmt:message key="form.formBCAR2020pg1.label.abdomen"/>
                                                                    <input type="text"
                                                                           name="t_initialExamAbdomenDetails" size="10"
                                                                           maxlength="150"
                                                                           value="${carlos:forHtmlAttribute(page.values['t_initialExamAbdomenDetails'])}"/>
                                                                </div>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td>
                                                                <input type="checkbox"
                                                                       name="c_initialExamMusculoNorm" ${page.checked('c_initialExamMusculoNorm')} />
                                                            </td>
                                                            <td width="30px">
                                                                <input type="checkbox"
                                                                       name="c_initialExamMusculoAbNorm" ${page.checked('c_initialExamMusculoAbNorm')} />
                                                            </td>
                                                            <td colspan="2">
                                                                <div class="divFlex">
                                                                    <fmt:message key="form.formBCAR2020pg1.label.musculoskeletal"/>
                                                                    <input type="text"
                                                                           name="t_initialExamMusculoDetails" size="10"
                                                                           maxlength="150"
                                                                           value="${carlos:forHtmlAttribute(page.values['t_initialExamMusculoDetails'])}"/>
                                                                </div>
                                                            </td>
                                                        </tr>
                                                    </table>
                                                </td>
                                                <td width="50%">
                                                    <table border="0" class="noColumn">
                                                        <tr>
                                                            <th width="8%"><span class="title"><a href="#"
                                                                                                  id="initialExam2Norm"
                                                                                                  class="noLink"
                                                                                                  title="<fmt:message key='form.formBCAR2020pg1.title.setAllInitialExamToNorm'/>"><fmt:message key="form.formBCAR2020pg1.option.normal"/></a></span>
                                                            </th>
                                                            <th width="8%" colspan="2"><span class="title"><fmt:message key="form.formBCAR2020pg1.option.abnormal"/></span>
                                                            </th>
                                                            <th width="84%"><span class="sub-text">(specify)</span></th>
                                                        </tr>
                                                        <tr>
                                                            <td>
                                                                <input type="checkbox"
                                                                       name="c_initialExamSkinNorm" ${page.checked('c_initialExamSkinNorm')} />
                                                            </td>
                                                            <td width="30px">
                                                                <input type="checkbox"
                                                                       name="c_initialExamSkinAbNorm" ${page.checked('c_initialExamSkinAbNorm')} />
                                                            </td>
                                                            <td colspan="2">
                                                                <div class="flex-container">
                                                                    <div class="flex-row">
                                                                        <div class="flex-column-title"
                                                                             style="min-width: 20px">
                                                                            <fmt:message key="form.formBCAR2020pg1.label.skin"/>
                                                                        </div>
                                                                        <div class="flex-quad-column">
                                                                            <input type="checkbox"
                                                                                   name="c_initialExamSkinVaricosities" ${page.checked('c_initialExamSkinVaricosities')} />
                                                                            <fmt:message key="form.formBCAR2020pg1.label.varicosities"/>
                                                                        </div>
                                                                    </div>
                                                                    <div class="flex-row">
                                                                        <div class="flex-column-title"
                                                                             style="min-width: 20px">
                                                                        </div>
                                                                        <div class="flex-quad-column">
                                                                            <div class="divFlex">
                                                                                <input type="checkbox"
                                                                                       name="c_initialExamSkinOther" ${page.checked('c_initialExamSkinOther')} />
                                                                                <fmt:message key="form.formBCAR2020pg1.option.other"/>
                                                                                <input type="text"
                                                                                       name="t_initialExamSkinOtherDetails"
                                                                                       size="10" maxlength="150"
                                                                                       value="${carlos:forHtmlAttribute(page.values['t_initialExamSkinOtherDetails'])}"/>
                                                                            </div>
                                                                        </div>
                                                                    </div>
                                                                </div>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td>
                                                                <input type="checkbox"
                                                                       name="c_initialExamPelvicNorm" ${page.checked('c_initialExamPelvicNorm')} />
                                                            </td>
                                                            <td width="30px">
                                                                <input type="checkbox"
                                                                       name="c_initialExamPelvicAbNorm" ${page.checked('c_initialExamPelvicAbNorm')} />
                                                            </td>
                                                            <td colspan="2">
                                                                <div class="divFlex">
                                                                    <fmt:message key="form.formBCAR2020pg1.label.pelvic"/>
                                                                    <input type="text" name="t_initialExamPelvicDetails"
                                                                           size="10" maxlength="150"
                                                                           value="${carlos:forHtmlAttribute(page.values['t_initialExamPelvicDetails'])}"/>
                                                                </div>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td>
                                                            </td>
                                                            <td>
                                                            </td>
                                                            <td colspan="2">
                                                                <fmt:message key="form.formBCAR2020pg1.label.stiTest"/>
                                                                <span class="sub-text">(dd/mm/yyyy)</span>
                                                                <input type="text" id="d_initialExamPelvicSTITest"
                                                                       name="d_initialExamPelvicSTITest"
                                                                       title="Initial Physical Examination - Pelvic STI test - Date"
                                                                       size="11" maxlength="150"
                                                                       value="${carlos:forHtmlAttribute(page.values['d_initialExamPelvicSTITest'])}"/>
                                                                <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                     id="d_initialExamPelvicSTITest_cal">
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td>
                                                            </td>
                                                            <td>
                                                            </td>
                                                            <td colspan="2">
                                                                <fmt:message key="form.formBCAR2020pg1.label.papTest"/>
                                                                <span class="sub-text">(dd/mm/yyyy)</span>
                                                                <input type="text" id="d_initialExamPelvicPapTest"
                                                                       name="d_initialExamPelvicPapTest"
                                                                       title="Initial Physical Examination - Pelvic PAP test - Date"
                                                                       size="11" maxlength="150"
                                                                       value="${carlos:forHtmlAttribute(page.values['d_initialExamPelvicPapTest'])}"/>
                                                                <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                     id="d_initialExamPelvicPapTest_cal">
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td>
                                                                <input type="checkbox"
                                                                       name="c_initialExamOtherNorm" ${page.checked('c_initialExamOtherNorm')} />
                                                            </td>
                                                            <td width="30px">
                                                                <input type="checkbox"
                                                                       name="c_initialExamOtherAbNorm" ${page.checked('c_initialExamOtherAbNorm')} />
                                                            </td>
                                                            <td colspan="2">
                                                                <div class="divFlex">
                                                                    <fmt:message key="form.formBCAR2020pg1.option.other"/>
                                                                    <input type="text" name="t_initialExamOtherDetails"
                                                                           size="10" maxlength="150"
                                                                           value="${carlos:forHtmlAttribute(page.values['t_initialExamOtherDetails'])}"/>
                                                                </div>
                                                            </td>
                                                        </tr>
                                                    </table>
                                                </td>
                                            </tr>
                                        </table>

                                    </td>
                                    <td width="34%">
                                        <!-- Comments -->
                                        <span class="title"><fmt:message key="form.formBCAR2020pg1.section.commentsFollowup"/></span><span class="sub-text"><fmt:message key="form.formBCAR2020pg1.section.commentsFollowupDetails"/></span>
                                        <textarea name="t_comments" style="width: 100%; height:180px;" size="30"
                                                  maxlength="200"
                                                  title="${carlos:forHtmlAttribute(page.values['t_comments'])}">${carlos:forHtmlContent(page.values['t_comments'])}</textarea>
                                        <div class="divFlex">
                                            <fmt:message key="form.formBCAR2020pg1.label.careProvider"/>
                                            <span class="sub-text"><fmt:message key="form.formBCAR2020pg1.label.signatureHint"/></span>
                                            <input type="text" name="t_commentsCareProvider" size="10" maxlength="150"
                                                   value="${carlos:forHtmlAttribute(page.values['t_commentsCareProvider'])}"/>
                                            <input type="checkbox"
                                                   name="c_commentsMD" ${page.checked('c_commentsMD')} />
                                            <fmt:message key="form.formBCAR2020pg1.label.md"/>
                                            <input type="checkbox"
                                                   name="c_commentsRM" ${page.checked('c_commentsRM')} />
                                            <fmt:message key="form.formBCAR2020pg1.label.rm"/>
                                            <input type="checkbox"
                                                   name="c_commentsNP" ${page.checked('c_commentsNP')} />
                                            <fmt:message key="form.formBCAR2020pg1.label.np"/>
                                        </div>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                </table>

            </form>
        </div>
    </div>
    <div id="print-dialog" title="<fmt:message key='form.formBCAR2020pg3.title.print'/>">
        <p class="validateTips"></p>
        <p><fmt:message key="form.formBCAR2020pg3.msg.saveBeforePrint"/></p>
        <div>
            <input type="checkbox" data-on-click="bcar2020.print-select-all" id="print_all"
                   class="text ui-widget-content ui-corner-all"/>
            <label for="print_all" class="small10"><fmt:message key="form.formBCAR2020pg3.label.selectAll"/></label>
        </div>
        <form>
            <fieldset>
                <input type="checkbox" name="print_pr1" id="print_pr1" checked="checked"
                       class="text ui-widget-content ui-corner-all"/>
                <label for="print_pr1"><fmt:message key="form.formBCAR2020pg3.link.part1"/></label>
                <br/>
                <input type="checkbox" name="print_pr2" id="print_pr2" class="text ui-widget-content ui-corner-all"/>
                <label for="print_pr2"><fmt:message key="form.formBCAR2020pg3.link.part2page1"/></label>
                <br/>
                <input type="checkbox" name="print_pr3" id="print_pr3" class="text ui-widget-content ui-corner-all"/>
                <label for="print_pr3"><fmt:message key="form.formBCAR2020pg3.link.part2page2"/></label>
                <br/>
                <input type="checkbox" name="print_att" id="print_att" class="text ui-widget-content ui-corner-all"/>
                <label for="print_att"><fmt:message key="form.formBCAR2020pg3.label.attachmentsAdditionalInfo"/></label>
                <br/>
                <input type="checkbox" name="print_pr4" id="print_pr4" class="text ui-widget-content ui-corner-all"/>
                <label for="print_pr4"><fmt:message key="form.formBCAR2020pg3.link.referencePage1"/></label>
                <br/>
                <input type="checkbox" name="print_pr5" id="print_pr5" class="text ui-widget-content ui-corner-all"/>
                <label for="print_pr5"><fmt:message key="form.formBCAR2020pg3.link.referencePage2"/></label>
                <br/>
            </fieldset>
        </form>
    </div>
    </body>


</html>
