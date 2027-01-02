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
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8"/>
        <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
        <title><fmt:message key="form.PositionHazard.title"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/form/print.css" media="print"/>
        <carlos:stylesheet href="/share/css/extractedFromPages.css" media="all"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/formTicks.js" defer="defer"/>
        <carlos:script src="/js/form/carlosPositionHazardForm.js" defer="defer"/>
    </head>
    <body style="page: doublepage; page-break-after: right">
    <fmt:message key="global.msgSaveExit" var="msgSaveExit"/>
    <fmt:message key="global.msgNotSave" var="msgNotSave"/>
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post"
          data-msg-save-exit="${carlos:forHtmlAttribute(msgSaveExit)}"
          data-msg-not-save="${carlos:forHtmlAttribute(msgNotSave)}">
        <input type="hidden" name="demographic_no"
               value="${carlos:forHtmlAttribute(page.values.getOrDefault('demographic_no', '0'))}"/>
        <input type="hidden" name="form_class" value="PositionHazard"/>
        <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
        <input type="hidden" name="formCreated"
               value="${carlos:forHtmlAttribute(page.values['formCreated'])}"/>
        <input type="hidden" name="ID"
               value="${carlos:forHtmlAttribute(page.values.getOrDefault('ID', '0'))}"/>
        <input type="hidden" name="submit" value="exit"/>

        <table class="Head" class="hidePrint">
            <tr>
                <td nowrap="true">
                    <c:if test="${not page.viewOnly}"> <input type="submit" value="<fmt:message key='global.save'/>"
                                                  data-on-click="positionHazard.save"/> <input type="submit"
                                                                                                 value="<fmt:message key='global.saveExit'/>"
                                                                                                 data-on-click="positionHazard.saveExit"/> </c:if>
                    <input type="submit" value="<fmt:message key='global.btnExit'/>"
                           data-on-click="positionHazard.exit"/> <input type="button" value="Print Pdf" data-on-click="positionHazard.printPdf"/>
                </td>
            </tr>
        </table>

        <table style="font-size:12px; width:700px">
            <tr>
                <td class="title" colspan="3" nowrap="true" style="text-align:center">POSITION HAZARD COMMUNICATION FORM
                    - Academic and Administrative Staff<br/>
                    <hr/>
                    <div style="font-family: sans-serif; text-align: center;  font-weight: bold; font-size: 8pt;width:680px">
                        Workplace Health Services - Room 25, UCC Lower Level - London, ON, N6A 3K7 - Tel: 519-661-2047 -
                        Fax: 519-661-2016
                    </div>
                    <br/>
                </td>
            </tr>
            <tr>
                <td class="outerTable" colspan="3"><b><i>TO BE COMPLETED BY THE CHAIR/IMMEDIATE
                    SUPERVISOR</i></b><br/><br/></td>
            </tr>
        </table>
        <table style="font-size:12px; width:700px;">
            <tr>
                <td style="width:350px;padding:10px">
                    <label for="staffName">Name:</label>
                    <input type="text" style="width:300px; font-family:courier;" name="staffName"
                           value="${carlos:forHtmlAttribute(page.values['staffName'])}"/>
                </td>
            </tr>
            <tr>
                <td style="width:350px;padding:10px">
                    <label for="staffPosition">Position:</label>
                    <input type="text" style="width:300px; font-family:courier" name="staffPosition"
                           value="${carlos:forHtmlAttribute(page.values['staffPosition'])}"/>
                </td>
                <td style="width:350px;padding:10px">
                    <label for="staffDept">Department:</label>
                    <input type="text" style="width:300px; font-family:courier" name="staffDept"
                           value="${carlos:forHtmlAttribute(page.values['staffDept'])}"/>
                </td>
            </tr>
            <tr>
                <td style="width:350px;padding:10px">
                    <label for="staffFaculty">Faculty/School:</label>
                    <input type="text" style="width:300px;font-family:courier" name="staffFaculty"
                           value="${carlos:forHtmlAttribute(page.values['staffFaculty'])}"/>
                </td>
                <td style="width:350px;padding:10px">
                    <label for="staffJobSite">Job site/Location:</label>
                    <input type="text" style="width:300px;font-family:courier" name="staffJobSite"
                           value="${carlos:forHtmlAttribute(page.values['staffJobSite'])}"/>
                </td>
            </tr>
            <tr>
                <td style="width:350px;padding:10px">
                    <label for="staffPhone">Phone:</label>
                    <input type="text" style="width:300px; font-family:courier" name="staffPhone"
                           value="${carlos:forHtmlAttribute(page.values['staffPhone'])}"/>
                </td>
                <td style="width:350px;padding:10px">
                    <label for="staffEmail">Email:</label>
                    <input type="text" style="width:300px; font-family:courier" name="staffEmail"
                           value="${carlos:forHtmlAttribute(page.values['staffEmail'])}"/>
                </td>
            </tr>
        </table>
        <br/>
        <br/>
        <table style="font-size:12px; width:700px">
            <tr>
                <td colspan="3">
                    <p><b><i>(Please update whenever hiring, reclassifying, or hazards change):</i></b><br/></p>
                </td>
            </tr>
            <tr>
                <td style="width:233px;padding:10px">
                    <label for="NewHire">New Hire:</label>
                    <input type="checkbox" name="NewHire" ${page.checked('NewHire')}/>
                </td>
                <td style="width:233px;padding:10px">
                    <label for="JobReclassify">Job Reclassification:</label>
                    <input type="checkbox" name="JobReclassify" ${page.checked('JobReclassify')}/>
                </td>
                <td style="width:233px;padding:10px">
                    <label for="ProcedureChange">Change in procedures:</label>
                    <input type="checkbox" name="ProcedureChange" ${page.checked('ProcedureChange')}/>
                </td>
            </tr>
        </table>
        <br/>
        <br/>
        <table style="font-size:12px; width:700px">

            <tr>
                <td style="width:350px;padding:10px">
                    <label for="supervisorName">Chair/Supervisor:</label><br/>
                    <input type="text" style="width:300px;font-family:courier" name="supervisorName"
                           value="${carlos:forHtmlAttribute(page.values['supervisorName'])}"/>
                </td>

                <td style="width:350px;padding:10px">
                    <label for="supervisorCampusAddress">Campus Address:</label><br/>
                    <input type="text" style="width:300px;font-family:courier" name="supervisorCampusAddress"
                           value="${carlos:forHtmlAttribute(page.values['supervisorCampusAddress'])}"/>
                </td>
            </tr>
            <tr>
                <td style="width:350px;padding:10px">
                    <label for="supervisorEmail">Email Address:</label><br/>
                    <input type="text" style="width:300px;font-family:courier" name="supervisorEmail"
                           value="${carlos:forHtmlAttribute(page.values['supervisorEmail'])}"/>
                </td>

                <td style="width:350px;padding:10px">
                    <label for="supervisorPhone">Phone:</label><br/>
                    <input type="text" style="width:300px;font-family:courier" name="supervisorPhone"
                           value="${carlos:forHtmlAttribute(page.values['supervisorPhone'])}"/>
                </td>
            </tr>
        </table>

        <br/>
        <br/>

        <table style="border-style:solid;text-align:center; border-color:black; border-width:3px; font-size:12px; width:700px">

            <tr>
                <td colspan="3"><b>INDICATE FREQUENCY OF USE/EXPOSURE USING THE FOLLOWING CODES</b></td>
            </tr>
            <tr>
                <td>
                    <br/>
                </td>
            </tr>

            <tr>
                <td colspan="3"><b>H</b>=Hourly <b>D</b>=Daily <b>W</b>=Weekly <b>O</b>=Other(<input type="text"
                                                                                                     style="width: 200px; font-family:courier; font-size:12px"
                                                                                                     name="OtherCode"
                                                                                                     value="${carlos:forHtmlAttribute(page.values['OtherCode'])}"/>)
                    <b>X</b>=Not Selected
                </td>
            </tr>
            <tr>
                <td>
                    <br/>
                </td>
            </tr>
        </table>
        <br/><br/>

        <table style="font-size:12px; width:700px">
            <tr>
                <td style="font-size:16px;padding:14px"><b><u>EXPOSURE:</u></b></td>
            </tr>

            <tr>
                <td style="font-size:14px;padding:14px"><b>Chemical</b></td>
            </tr>
            <tr>
                <table style="font-size:12px;text-align:right;width:700px">
                    <tr>
                        <td style="width:140px;padding:5px">
                            <label for="Acrylonitrile">Acrylonitrile:</label>
                            <input type="text" maxlength="1" name="Acrylonitrile"
                                   style="width:16px;font-family:courier;font-size:12px;"
                                   value="${carlos:forHtmlAttribute(page.values['Acrylonitrile'])}"/>
                        </td>
                        <td style="width:140px;padding:5px">
                            <label for="Asbestos">Asbestos:</label>
                            <input type="text" maxlength="1" name="Asbestos"
                                   style="width:16px;font-family:courier;font-size:12px;"
                                   value="${carlos:forHtmlAttribute(page.values['Asbestos'])}"/>
                        </td>
                        <td style="width:140px;padding:5px">
                            <label for="EthyleneOxide">Ethylene Oxide:</label>
                            <input type="text" maxlength="1" name="EthyleneOxide"
                                   style="width:16px;font-family:courier;font-size:12px;"
                                   value="${carlos:forHtmlAttribute(page.values['EthyleneOxide'])}"/>
                        </td>
                        <td style="width:140px;padding:5px">
                            <label for="Lead">Lead:</label>
                            <input type="text" maxlength="1" name="Lead"
                                   style="width:16px;font-family:courier;font-size:12px;"
                                   value="${carlos:forHtmlAttribute(page.values['Lead'])}"/>
                        </td>
                        <td style="width:140px;padding:5px">
                            <label for="Silica">Silica:</label>
                            <input type="text" maxlength="1" name="Silica"
                                   style="width:16px;font-family:courier;font-size:12px;"
                                   value="${carlos:forHtmlAttribute(page.values['Silica'])}"/>
                        </td>
                    </tr>
                    <tr>
                        <td style="width:140px;padding:5px">
                            <label for="">Arsenic:</label>
                            <input type="text" maxlength="1" name="Arsenic"
                                   style="width:16px;font-family:courier;font-size:12px;"
                                   value="${carlos:forHtmlAttribute(page.values['Arsenic'])}"/>
                        </td>
                        <td style="width:140px;padding:5px">
                            <label for="Benzene">Benzene:</label>
                            <input type="text" maxlength="1" name="Benzene"
                                   style="width:16px;font-family:courier;font-size:12px;"
                                   value="${carlos:forHtmlAttribute(page.values['Benzene'])}"/>
                        </td>
                        <td style="width:140px;padding:5px">
                            <label for="Isocyanates">Isocyanates:</label>
                            <input type="text" maxlength="1" name="Isocyanates"
                                   style="width:16px;font-family:courier;font-size:12px;"
                                   value="${carlos:forHtmlAttribute(page.values['Isocyanates'])}"/>
                        </td>
                        <td style="width:140px;padding:5px">
                            <label for="Mercury">Mercury:</label>
                            <input type="text" maxlength="1" name="Mercury"
                                   style="width:16px;font-family:courier;font-size:12px;"
                                   value="${carlos:forHtmlAttribute(page.values['Mercury'])}"/>
                        </td>
                        <td style="width:140px;padding:5px">
                            <label for="VinylChloride">Vinyl Chloride:</label>
                            <input type="text" maxlength="1" name="VinylChloride"
                                   style="width:16px;font-family:courier;font-size:12px;"
                                   value="${carlos:forHtmlAttribute(page.values['VinylChloride'])}"/>
                        </td>
                    </tr>
                </table>
            </tr>
        </table>
        <br/>
        <table style="font-size:12px; width:700px">
            <tr>
                <td colspan="3">
                    <p style="font-weight:bold;font-size:12px">Specify the name of the procedure and the form the
                        designated substance is in:</p>
                </td>
            </tr>
            <tr>
                <td style="width:600px;padding:10px">
                    <label for="ProcedureName">Procedure Name:</label>
                    <input type="text" name="ProcedureName" style="font-family:courier;font-size:12px;width:600px"
                           value="${carlos:forHtmlAttribute(page.values['ProcedureName'])}"/>
                </td>
            </tr>
            <tr>
                <td style="width:600px;padding:10px">
                    <label for="SubstanceForm">Designated Form of Substance:</label>
                    <input type="text" name="SubstanceForm" style="font-family:courier;font-size:12px;width:600px"
                           value="${carlos:forHtmlAttribute(page.values['SubstanceForm'])}"/>
                </td>
            </tr>
        </table>
        <br/>
        <br/>

        <table style="font-size:12px; width:700px; text-align:right">
            <tr>
                <td style="width:200px;padding:5px">
                    <label for="CompressedGases">Compressed Gases:</label>
                    <input type="text" maxlength="1" name="CompressedGases"
                           style="width:16px;font-family:courier;font-size:14px;"
                           value="${carlos:forHtmlAttribute(page.values['CompressedGases'])}"/>
                </td>
                <td style="width:400px;padding:5px">
                    <label for="MaterialsSeriousEffects">Materials Causing Immediate and Serious Toxic Effects:</label>
                    <input type="text" maxlength="1" name="MaterialsSeriousEffects"
                           style="width:16px;font-family:courier;font-size:14px;"
                           value="${carlos:forHtmlAttribute(page.values['MaterialsSeriousEffects'])}"/>
                </td>
            </tr>
            <tr>
                <td style="width:200px;padding:5px">
                    <label for="ReactiveMaterials">Reactive Materials:</label>
                    <input type="text" maxlength="1" name="ReactiveMaterials"
                           style="width:16px;font-family:courier;font-size:14px;"
                           value="${carlos:forHtmlAttribute(page.values['ReactiveMaterials'])}"/>
                </td>
                <td style="width:400px;padding:5px">
                    <label for="FlammableCombustible">Flammable and Combustible Materials:</label>
                    <input type="text" maxlength="1" name="FlammableCombustible"
                           style="width:16px;font-family:courier;font-size:14px;"
                           value="${carlos:forHtmlAttribute(page.values['FlammableCombustible'])}"/>
                </td>
            </tr>
            <tr>
                <td style="width:200px;padding:5px">
                    <label for="CorrosiveMaterials">Corrosive Material:</label>
                    <input type="text" maxlength="1" name="CorrosiveMaterials"
                           style="width:16px;font-family:courier;font-size:14px;"
                           value="${carlos:forHtmlAttribute(page.values['CorrosiveMaterials'])}"/>
                </td>
                <td style="width:400px;padding:5px">
                    <label for="MaterialsOtherToxicEffects">Other Toxic Effects:</label>
                    <input type="text" maxlength="1" name="MaterialsOtherToxicEffects"
                           style="width:16px;font-family:courier;font-size:14px;"
                           value="${carlos:forHtmlAttribute(page.values['MaterialsOtherToxicEffects'])}"/>
                </td>
            </tr>
            <tr>
                <td style="width:200px;padding:5px">
                    <label for="OxidizingMaterials">Oxidizing Material:</label>
                    <input type="text" maxlength="1" name="OxidizingMaterials"
                           style="width:16px;font-family:courier;font-size:14px;"
                           value="${carlos:forHtmlAttribute(page.values['OxidizingMaterials'])}"/>
                </td>
                <td style="width:400px;padding:5px">
                    <label for="AgricultureChemicals">Agricultural Chemicals:</label>
                    <input type="text" maxlength="1" name="AgricultureChemicals"
                           style="width:16px;font-family:courier;font-size:14px;"
                           value="${carlos:forHtmlAttribute(page.values['AgricultureChemicals'])}"/>
                </td>
            </tr>
        </table>

        <br/>
        <table style="font-size:12px; width:700px;">
            <tr>
                <td style="width:600px;padding:10px">
                    <label for="ChemicalNames">Name of chemicals:</label>
                    <input type="text" name="ChemicalNames" style="font-family:courier;font-size:12px;width:600px"
                           value="${carlos:forHtmlAttribute(page.values['ChemicalNames'])}"/>
                </td>
            </tr>
            <tr>
                <td style="width:600px;padding:10px">
                    <label for="ChemicalHowItsUsed">How chemical is used:</label>
                    <input type="text" name="ChemicalHowItsUsed" style="font-family:courier;font-size:12px;width:600px"
                           value="${carlos:forHtmlAttribute(page.values['ChemicalHowItsUsed'])}"/>
                </td>
            </tr>
        </table>

        <br/>
        <br/>
        <table style="font-size:12px; width:700px;">
            <tr>
                <td style="font-size:14px;padding:14px"><b>Biological</b></td>
            </tr>

            <tr>
                <td style="width:650px"><b>Agents at Containment Level (check entries &amp; specify where
                    appropriate)</b></td>
            </tr>
        </table>

        <table style="font-size:12px; width:700px;text-align:right">
            <tr>
                <td style="padding:10px;width:225px">
                    <label for="ContainmentLevel1">Containment Level 1:</label>
                    <input type="text" maxlength="1" name="ContainmentLevel1"
                           style="width:16px;font-family:courier;font-size:14px;"
                           value="${carlos:forHtmlAttribute(page.values['ContainmentLevel1'])}"/>
                </td>
                <td style="padding:10px;width:225px">
                    <label for="ContainmentLevel2">Containment Level 2:</label>
                    <input type="text" maxlength="1" name="ContainmentLevel2"
                           style="width:16px;font-family:courier;font-size:14px;"
                           value="${carlos:forHtmlAttribute(page.values['ContainmentLevel2'])}"/>
                </td>
                <td style="padding:10px;width:225px">
                    <label for="ContainmentLevel3">Containment Level 3:</label>
                    <input type="text" maxlength="1" name="ContainmentLevel3"
                           style="width:16px;font-family:courier;font-size:14px;"
                           value="${carlos:forHtmlAttribute(page.values['ContainmentLevel3'])}"/>
                </td>
            </tr>
        </table>
        <br/>
        <table style="font-size:12px; width:700px;text-align:right">
            <tr>
                <td style="width:700px;text-align:left;font-weight:bold"><p>May be required to enter:</p></td>
            </tr>
        </table>
        <br/>
        <table style="font-size:12px; width:700px;text-align:right">
            <tr>
                <td style="padding:0px;width:200px">
                    <label for="AnimalCareFacility">Animal Care Facility:</label>
                    <input type="text" maxlength="1" name="AnimalCareFacility"
                           style="width:16px;font-family:courier;font-size:14px; "
                           value="${carlos:forHtmlAttribute(page.values['AnimalCareFacility'])}"/>
                </td>
                <td style="width:220px">
                    <label for="SheepContainmentUnit">Sheep Containment Unit:</label>
                    <input type="text" maxlength="1" name="SheepContainmentUnit"
                           style="width:16px;font-family:courier;font-size:14px;"
                           value="${carlos:forHtmlAttribute(page.values['SheepContainmentUnit'])}"/>
                </td>

                <td style="width:230px">
                    <label for="NonHumanPrimate">Non-human Primate Unit:</label>
                    <input type="text" maxlength="1" name="NonHumanPrimate"
                           style="width:16px;font-family:courier;font-size:14px;"
                           value="${carlos:forHtmlAttribute(page.values['NonHumanPrimate'])}"/>
                </td>
                <td style="width:190px">
                    <label for="ContainmentLevel3Area">Containment Area 3:</label>
                    <input type="text" maxlength="1" name="ContainmentLevel3Area"
                           style="width:16px;font-family:courier;font-size:14px;"
                           value="${carlos:forHtmlAttribute(page.values['ContainmentLevel3Area'])}"/>
                </td>
            </tr>
        </table>
        <br/>
        <br/>
        <table style="font-size:12px; width:700px;text-align:right">
            <tr>
                <td style="padding:10px;width:300px"><b>Human</b><br/></td>
                <td style="padding:10px;width:300px"><b>Animal</b><br/>(live/unpreserved carcass)</td>
            </tr>
            <tr>
                <td style="padding:10px;width:300px">
                    <label for="PrimaryCulture">Primary Culture:</label>
                    <input type="text" maxlength="1" name="PrimaryCulture"
                           style="width:16px;font-family:courier;font-size:14px;"
                           value="${carlos:forHtmlAttribute(page.values['PrimaryCulture'])}"/>
                </td>
                <td style="padding:10px;width:300px">
                    <label for="Primates">Primates:</label>
                    <input type="text" maxlength="1" name="Primates"
                           style="width:16px;font-family:courier;font-size:14px;"
                           value="${carlos:forHtmlAttribute(page.values['Primates'])}"/>
                </td>
            </tr>
            <tr>
                <td style="padding:10px;width:300px">
                    <label for="Cadavers">Cadavers (unfixed):</label>
                    <input type="text" maxlength="1" name="Cadavers"
                           style="width:16px;font-family:courier;font-size:14px;"
                           value="${carlos:forHtmlAttribute(page.values['Cadavers'])}"/>
                </td>
                <td style="padding:10px;width:300px">
                    <label for="DogsCats">Dogs or Cats:</label>
                    <input type="text" maxlength="1" name="DogsCats"
                           style="width:16px;font-family:courier;font-size:14px;"
                           value="${carlos:forHtmlAttribute(page.values['DogsCats'])}"/>
                </td>
            </tr>
            <tr>
                <td style="padding:10px;width:300px">
                    <label for="BloodProducts">Blood or Blood Products:</label>
                    <input type="text" maxlength="1" name="BloodProducts"
                           style="width:16px;font-family:courier;font-size:14px;"
                           value="${carlos:forHtmlAttribute(page.values['BloodProducts'])}"/>
                </td>
                <td style="padding:10px;width:300px">
                    <label for="Sheep">Sheep:</label>
                    <input type="text" maxlength="1" name="Sheep" style="width:16px;font-family:courier;font-size:14px;"
                           value="${carlos:forHtmlAttribute(page.values['Sheep'])}"/>
                </td>
            </tr>
            <tr>
                <td style="padding:10px;width:300px">
                    <label for="PrimaryPatientCare">Primary Patient Care:</label>
                    <input type="text" maxlength="1" name="PrimaryPatientCare"
                           style="width:16px;font-family:courier;font-size:14px;"
                           value="${carlos:forHtmlAttribute(page.values['PrimaryPatientCare'])}"/>
                </td>
                <td style="padding:10px;width:300px">
                    <label for="WildMammals">Wild Mammals:</label>
                    <input type="text" maxlength="1" name="WildMammals"
                           style="width:16px;font-family:courier;font-size:14px;"
                           value="${carlos:forHtmlAttribute(page.values['WildMammals'])}"/>
                </td>
            </tr>
            <tr>
                <td style="padding:10px;width:300px">
                    <label for="OtherHumanBiohazard">Other Human Biohazard:</label><br/>
                    <input type="text" name="OtherHumanBiohazard"
                           style="width:300px;font-family:courier;font-size:12px;"
                           value="${carlos:forHtmlAttribute(page.values['OtherHumanBiohazard'])}"/>
                </td>
                <td style="padding:10px;width:300px">
                    <label for="Rodents">Rodents:</label>
                    <input type="text" maxlength="1" name="Rodents"
                           style="width:16px;font-family:courier;font-size:14px;"
                           value="${carlos:forHtmlAttribute(page.values['Rodents'])}"/>
                </td>
            </tr>

            <tr>
                <td style="padding:10px;width:300px"></td>
                <td style="padding:10px;width:300px">
                    <label for="OtherAnimalBiohazard">Other Animal Biohazard:</label><br/>
                    <input type="text" name="OtherAnimalBiohazard"
                           style="width:300px;font-family:courier;font-size:12px;"
                           value="${carlos:forHtmlAttribute(page.values['OtherAnimalBiohazard'])}"/>
                </td>
            </tr>

        </table>

        <table style="font-size:12px; width:700px;">
            <tr>
                <td style="width:600px;padding:10px">
                    <label for="OtherBiohazard">Other Biohazard:</label>
                    <input type="text" name="OtherBiohazard" style="width:600px;font-family:courier;font-size:12px"
                           value="${carlos:forHtmlAttribute(page.values['OtherBiohazard'])}"/>
                </td>
            </tr>
            <tr>
                <td style="width:600px;padding:10px">
                    <label for="PathogenicParisites">Name of pathogenic parasites, bacteria or viruses:</label>
                    <input type="text" name="PathogenicParasites" style="width:600px;font-family:courier;font-size:12px"
                           value="${carlos:forHtmlAttribute(page.values['PathogenicParasites'])}"/>
                </td>
            </tr>
        </table>
        <table style="font-size:12px; width:700px;">
            <tr>
                <td style="font-size:14px;padding:14px"><b>Physical Agents</b></td>
            </tr>
        </table>
        <table style="font-size:12px; width:700px;text-align:right">
            <tr>
                <td style="width:225px;padding:5px">
                    <label for="UltravioletEmitter">Ultraviolet Emitter:</label>
                    <input type="text" maxlength="1" name="UltravioletEmitter"
                           style="width:16px;font-family:courier;font-size:14px"
                           value="${carlos:forHtmlAttribute(page.values['UltravioletEmitter'])}"/>
                </td>
                <td style="width:225px;padding:5px">
                    <label for="RadioactiveSubstance">Radioactive Substance:</label>
                    <input type="text" maxlength="1" name="RadioactiveSubstance"
                           style="width:16px;font-family:courier;font-size:14px"
                           value="${carlos:forHtmlAttribute(page.values['RadioactiveSubstance'])}"/>
                </td>
                <td style="width:225px;padding:5px">
                    <label for="Ultrasound">Ultrasound:</label>
                    <input type="text" maxlength="1" name="Ultrasound"
                           style="width:16px;font-family:courier;font-size:14px"
                           value="${carlos:forHtmlAttribute(page.values['Ultrasound'])}"/>
                </td>
            </tr>
            <tr>
                <td style="width:225px;padding:5px">
                    <label for="InfraredEmitter">Infrared Emitter:</label>
                    <input type="text" maxlength="1" name="InfraredEmitter"
                           style="width:16px;font-family:courier;font-size:14px"
                           value="${carlos:forHtmlAttribute(page.values['InfraredEmitter'])}"/>
                </td>
                <td style="width:225px;padding:5px">
                    <label for="MicrowaveEmittingDevice">Microwave Emitting Devices:</label>
                    <input type="text" maxlength="1" name="MicrowaveEmittingDevice"
                           style="width:16px;font-family:courier;font-size:14px"
                           value="${carlos:forHtmlAttribute(page.values['MicrowaveEmittingDevice'])}"/>
                </td>
                <td style="width:225px;padding:5px">
                    <label for="Infrasound">Infrasound:</label>
                    <input type="text" maxlength="1" name="Infrasound"
                           style="width:16px;font-family:courier;font-size:14px"
                           value="${carlos:forHtmlAttribute(page.values['Infrasound'])}"/>
                </td>
            </tr>
            <tr>
                <td style="width:225px;padding:5px">
                    <label for="Irradiators">Irradiators:</label>
                    <input type="text" maxlength="1" name="Irradiators"
                           style="width:16px;font-family:courier;font-size:14px"
                           value="${carlos:forHtmlAttribute(page.values['Irradiators'])}"/>
                </td>
                <td style="width:225px;padding:5px">
                    <label for="XrayEmittingDevice">X-ray Emitting Devices:</label>
                    <input type="text" maxlength="1" name="XrayEmittingDevice"
                           style="width:16px;font-family:courier;font-size:14px"
                           value="${carlos:forHtmlAttribute(page.values['XrayEmittingDevice'])}"/>
                </td>
                <td style="width:225px;padding:5px">
                    <label for="Gamma">Gamma:</label>
                    <input type="text" maxlength="1" name="Gamma" style="width:16px;font-family:courier;font-size:14px"
                           value="${carlos:forHtmlAttribute(page.values['Gamma'])}"/>
                </td>
            </tr>
            <tr>
                <td style="width:225px;padding:5px">
                    <label for="Laser3B">Laser 3B:</label>
                    <input type="text" maxlength="1" name="Laser3B"
                           style="width:16px;font-family:courier;font-size:14px"
                           value="${carlos:forHtmlAttribute(page.values['Laser3B'])}"/>
                </td>
                <td style="width:225px;padding:5px">
                    <label for="Laser4">Laser 4:</label>
                    <input type="text" maxlength="1" name="Laser4" style="width:16px;font-family:courier;font-size:14px"
                           value="${carlos:forHtmlAttribute(page.values['Laser4'])}"/>
                </td>
                <td style="width:225px;padding:5px">
                    <label for="MagneticField">Magnetic Field:</label>
                    <input type="text" maxlength="1" name="MagneticField"
                           style="width:16px;font-family:courier;font-size:14px"
                           value="${carlos:forHtmlAttribute(page.values['MagneticField'])}"/>
                </td>
            </tr>
            <tr>
                <td style="width:225px;padding:5px">
                    <label for="Vibration">Vibration:</label>
                    <input type="text" maxlength="1" name="Vibration"
                           style="width:16px;font-family:courier;font-size:14px"
                           value="${carlos:forHtmlAttribute(page.values['Vibration'])}"/>
                </td>
                <td style="width:225px;padding:5px">
                    <label for="RadioFrequency">Radiofrequency:</label>
                    <input type="text" maxlength="1" name="RadioFrequency"
                           style="width:16px;font-family:courier;font-size:14px"
                           value="${carlos:forHtmlAttribute(page.values['RadioFrequency'])}"/>
                </td>
                <td style="width:225px;padding:5px">
                    <label for="HighNoiseLevels">High Noise Levels (>85dB):</label>
                    <input type="text" maxlength="1" name="HighNoiseLevels"
                           style="width:16px;font-family:courier;font-size:14px"
                           value="${carlos:forHtmlAttribute(page.values['HighNoiseLevels'])}"/>
                </td>
            </tr>
            <tr>
                <td style="width:225px;padding:5px">
                    <label for="ExtremeHeat">Extreme Heat:</label>
                    <input type="text" maxlength="1" name="ExtremeHeat"
                           style="width:16px;font-family:courier;font-size:14px"
                           value="${carlos:forHtmlAttribute(page.values['ExtremeHeat'])}"/>
                </td>
                <td style="width:225px;padding:5px">
                    <label for="ExtremeCold">Extreme Cold:</label>
                    <input type="text" maxlength="1" name="ExtremeCold"
                           style="width:16px;font-family:courier;font-size:14px"
                           value="${carlos:forHtmlAttribute(page.values['ExtremeCold'])}"/>
                </td>
            </tr>

        </table>

        <table style="font-size:14px; width:700px;">
            <tr>
                <td style="padding:10px"><b>Nanotechnology:</b></td>
            </tr>
        </table>
        <table style="font-size:12px; width:700px;">
            <tr>
                <td style="width:600px; padding:10px">
                    <label for="Nanotechnology">Type/materials used:</label><br/>
                    <textarea style="width:600px;font-size:12px" name="Nanotechnology" cols="85"
                              rows="3">${carlos:forHtmlContent(page.values['Nanotechnology'])}</textarea>
                </td>
            </tr>
        </table>
        <table style="font-size:16px; width:700px;">
            <tr>
                <td style="padding:10px"><b><u>SAFETY:</u></b></td>
            </tr>
        </table>
        <table style="font-size:12px; width:700px;">
            <tr>
                <td style="padding:15px; width:100px">
                    <label for="Driving">Driving:</label>
                    <input type="text" maxlength="1" name="Driving"
                           style="width:16px;font-family:courier;font-size:14px"
                           value="${carlos:forHtmlAttribute(page.values['Driving'])}"/>
                </td>
                <td style="padding:5px; width:210px">
                    <label for="HighVoltage">High Voltage Equipment:</label>
                    <input type="text" maxlength="1" name="HighVoltage"
                           style="width:16px;font-family:courier;font-size:14px"
                           value="${carlos:forHtmlAttribute(page.values['HighVoltage'])}"/>
                </td>
                <td style="padding:5px; width:210px">
                    <label for="ConfinedSpaceEntry">Confined Space Entry:</label>
                    <input type="text" maxlength="1" name="ConfinedSpaceEntry"
                           style="width:16px;font-family:courier;font-size:14px"
                           value="${carlos:forHtmlAttribute(page.values['ConfinedSpaceEntry'])}"/>
                </td>
                <td style="padding:5px; width:190px">
                    <label for="Heights">Heights:</label>
                    <input type="text" maxlength="1" name="Heights"
                           style="width:16px;font-family:courier;font-size:14px"
                           value="${carlos:forHtmlAttribute(page.values['Heights'])}"/>
                </td>
            </tr>
        </table>
        <table style="font-size:16px; width:700px;">
            <tr>
                <td style="padding:10px"><b><u>MUSCULOSKELETAL:</u></b></td>
            </tr>
        </table>
        <table style="font-size:12px; width:700px;text-align:right">
            <tr>
                <td style="width:100px; padding:10px">
                    <label for="ComputerWork">Computer Work:</label>
                    <input type="text" maxlength="1" name="ComputerWork"
                           style="width:16px;font-family:courier;font-size:14px"
                           value="${carlos:forHtmlAttribute(page.values['ComputerWork'])}"/>
                </td>
                <td style="width:100px; padding:10px">
                    <label for="RepetitiveWork">Repetitive Work:</label>
                    <input type="text" maxlength="1" name="RepetitiveWork"
                           style="width:16px;font-family:courier;font-size:14px"
                           value="${carlos:forHtmlAttribute(page.values['RepetitiveWork'])}"/>
                </td>
                <td style="width:100px; padding:10px">
                    <label for="AwkwardPositions">Awkward Positions:</label>
                    <input type="text" maxlength="1" name="AwkwardPositions"
                           style="width:16px;font-family:courier;font-size:14px"
                           value="${carlos:forHtmlAttribute(page.values['AwkwardPositions'])}"/>
                </td>
            </tr>
        </table>
        <br/>
        <br/>
        <table style="font-size:12px; width:700px">
            <tr>
                <td style="width:600px;padding:10px">
                    <label style="font-weight:bold" for="AdditionalNotes">Additional Notes or other hazards not
                        included:</label><br/>
                    <textarea name="AdditionalNotes" style="font-family:courier; font-size:12px;width:600px" cols="85"
                              rows="3">${carlos:forHtmlContent(page.values['AdditionalNotes'])}</textarea>
                </td>
            </tr>
        </table>
        <table style="font-size:12px; width:700px">
            <tr>
                <td style="font-weight:bold;width:600px;padding:15px">Person requires:<br/></td>
            </tr>

        </table>
        <table style="text-align:right;font-size:12px; width:700px">
            <tr>
                <td style="width:250px;padding:5px">
                    <label for="WHIMS">W.H.I.M.S:</label>
                    <input type="checkbox" name="WHIMS" ${page.checked('WHIMS')}/>
                </td>
                <td style="width:250px;padding:5px">
                    <label for="RadiationSafety">Radiation Safety Training:</label>
                    <input type="checkbox" name="RadiationSafety" ${page.checked('RadiationSafety')}/>
                </td>
                <td style="width:250px;padding:5px">
                    <label for="XrayTraining">X-ray Training:</label>
                    <input type="checkbox" name="XrayTraining" ${page.checked('XrayTraining')}/>
                </td>
            </tr>
            <tr>
                <td style="width:250px;padding:5px">
                    <label for="BiosafetyTraining">Biosafety Training:</label>
                    <input type="checkbox" name="BiosafetyTraining" ${page.checked('BiosafetyTraining')}/>
                </td>
                <td style="width:250px;padding:5px">
                    <label for="EmployeeSafety">Employee Safety Orientation:</label>
                    <input type="checkbox" name="EmployeeSafety" ${page.checked('EmployeeSafety')}/>
                </td>
                <td style="width:250px;padding:5px">
                    <label for="AnimalHandling">Animal Handling Workshop:</label>
                    <input type="checkbox" name="AnimalHandling" ${page.checked('AnimalHandling')}/>
                </td>
            </tr>
            <tr>
                <td colspan="3" style="padding:5px">
                    <label for="WasteManagement">Laboratory & Environment/Waste Management Safety Workshop:</label>
                    <input type="checkbox" name="WasteManagement" ${page.checked('WasteManagement')}/>
                </td>
            </tr>
        </table>


        <br/><br/>
        <table style="font-size:12px; width:700px">
            <tr>
                <td style="width:600px;padding:10px">
                    <label style="font-weight:bold" for="FormCompleted">Form Completed By:</label>
                    <input type="text" name="FormCompletedBy" style="width:600px;font-family:courier;font-size:12px"
                           value="${carlos:forHtmlAttribute(page.values['FormCompletedBy'])}"/>
                </td>
            </tr>
        </table>

        <table class="Head" class="hidePrint">
            <tr>
                <td nowrap="true">
                    <c:if test="${not page.viewOnly}">
                    <input type="submit" value="<fmt:message key="global.save"/>" data-on-click="positionHazard.save"/>
                    <input type="submit" value="<fmt:message key="global.saveExit"/>" data-on-click="positionHazard.saveExit"/>
                    </c:if>
                    <input type="submit" value="<fmt:message key="global.btnExit"/>" data-on-click="positionHazard.exit"/>
                    <input type="button" value="Print Pdf" data-on-click="positionHazard.printPdf"/>
                </td>
            </tr>
        </table>
    </form>
    </body>
</html>
