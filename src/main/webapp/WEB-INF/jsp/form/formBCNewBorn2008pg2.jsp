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
<fmt:message key="global.javascript.calendar" var="calendarTexts"/>
<fmt:message key="global.msgWannaSave" var="msgWannaSave"/>
<fmt:message key="global.msgSaveExit" var="msgSaveExit"/>
<fmt:message key="global.msgInvalidDatePrefix" var="msgInvalidDatePrefix"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8"/>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key='form.bcnewborn.title2008Page2'/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
    <carlos:stylesheet href="/form/bcArStyle.css"/>
        <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <carlos:script src="/share/calendar/lang/${calendarTexts}" defer="defer"/>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/formTicks.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosBcNewborn.js" defer="defer"/>
    </head>
    <body>
        <%--
        @oscar.formDB Table="formBCNewBorn2008"
        @oscar.formDB Field="ID" Type="int(10)" Null="NOT NULL" Key="PRI" Default="" Extra="auto_increment"
        @oscar.formDB Field="demographic_no" Type="int(10)" Null="NOT NULL" Default="'0'"
        @oscar.formDB Field="provider_no" Type="int(10)" Null="" Default="NULL"
        @oscar.formDB Field="formCreated" Type="date" Null="" Default="NULL"
        @oscar.formDB Field="formEdited" Type="timestamp"
        @oscar.formDB Field="c_lastVisited" Type="char(3)"
        --%>

        <form action="${pageContext.request.contextPath}/form/SaveForm" method="post"
              data-start="bcNewborn"
              data-settings="${carlos:forJsonAttribute(page.settings)}"
              data-msg-wanna-save="${carlos:forHtmlAttribute(msgWannaSave)}"
              data-msg-save-exit="${carlos:forHtmlAttribute(msgSaveExit)}"
              data-msg-invalid-date-prefix="${carlos:forHtmlAttribute(msgInvalidDatePrefix)}">

        <input type="hidden" name="c_lastVisited" value="pg2"/>
        <input type="hidden" name="demographic_no"
               value="${carlos:forHtmlAttribute(page.values.getOrDefault('demographic_no', '0'))}"/>
        <input type="hidden" name="formCreated"
               value="${carlos:forHtmlAttribute(page.values['formCreated'])}"/>
        <input type="hidden" name="form_class" value="BCNewBorn2008"/>
        <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
        <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
        <input type="hidden" name="provider_no" value="${carlos:forHtmlAttribute(page.providerNo)}"/>
        
        <input type="hidden" name="submit" value="exit"/>

        <table class="Head" class="hidePrint">
            <tr>
                <td align="left">
                    <c:if test="${not page.viewOnly}"> <input type="submit" value="<fmt:message key='global.save'/>"
                              data-on-click="bcNewborn.save"/> <input type="submit"
                                                                             value="<fmt:message key='global.saveExit'/>"
                                                                             data-on-click="bcNewborn.saveExit"/> </c:if> <input type="submit" value="<fmt:message key='global.btnExit'/>"
                          data-on-click="bcNewborn.exit"/> <input type="submit"
                                                                         value="<fmt:message key='global.btnPrint'/>"
                                                                         data-on-click="bcNewborn.print"/></td>
                <c:if test="${not page.viewOnly}">

                <td align="right"></td>
                <td align="right"><b><fmt:message key="form.bcnewborn.edit"/>:</b>
                    <a href="form/formBCNewBorn2008pg1?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.providerNo)}">
                        <fmt:message key="form.bcnewborn.part1"/><font size=-2></font></a> |
                    <fmt:message key="form.bcnewborn.part2"/> <span class="small8">(pg.1)</span> | <a
                            href="form/formBCNewBorn2008pg3?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.providerNo)}"><fmt:message key="form.bcnewborn.part2"/>
                        <font size=-2>(pg.2)</font></a></td>
                </c:if>
            </tr>
        </table>


        <table width="800" border="1" cellspacing="1" height="500">
            <tr>
                <td align="top" width="60%">
                    <table cellpadding="0" cellspacing="0" border="0" style="font-size: 12; "
                           summary="9hearingScreening">
                        <tr>
                            <td rowspan="3" width="15%"><b>9. <fmt:message key="form.bcnewborn.date"/></b><br>
                                <input type="text" name="Section9Date" id="Section9Date" size="8" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['Section9Date'])}" @oscar.formDB
                                       dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="Section9Date_cal" data-calendar-field="Section9Date" alt=""> <br>

                            </td>
                            <td><b><fmt:message key="form.bcnewborn.hearingScreening"/></b><br>
                                <input type="checkbox" name="Section9Yes" ${page.checked('Section9Yes')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="global.yes"/>
                                <input type="checkbox"
                                       name="Section9Passed" ${page.checked('Section9Passed')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="form.bcnewborn.passed"/><br>
                                &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;
                                <input type="checkbox"
                                       name="Section9PassedWithRiskFactor" ${page.checked('Section9PassedWithRiskFactor')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="form.bcnewborn.passedWithRiskFactors"/>
                                <br>
                                <input type="checkbox" name="Section9No" ${page.checked('Section9No')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="global.no"/>
                                &nbsp;&nbsp;<input type="checkbox"
                                                   name="Section9Declined" ${page.checked('Section9Declined')}
                                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="form.bcnewborn.declined"/>
                                <input type="checkbox" name="Section9NA" ${page.checked('Section9NA')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="global.na"/><br>
                                <fmt:message key="form.bcnewborn.comment"/> <input type="text" name="Section9Comment"
                                                value="${carlos:forHtmlAttribute(page.values['Section9Comment'])}" @oscar.formDB/>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <fmt:message key="form.bcnewborn.needsFollowUp"/>:<br>
                                <input type="checkbox"
                                       name="Section9AdditionalScreening" ${page.checked('Section9AdditionalScreening')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="form.bcnewborn.additionalScreening"/>
                                <input type="checkbox"
                                       name="Section9DiagnosticAssessment" ${page.checked('Section9DiagnosticAssessment')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="form.bcnewborn.diagnosticAssessment"/>
                                <input type="checkbox"
                                       name="Section9Other" ${page.checked('Section9Other')} @oscar.formDB
                                       dbType="tinyint(1)"/> <fmt:message key="form.bcnewborn.other"/>
                                <input type="text" name="Section9OtherComment"
                                       value="${carlos:forHtmlAttribute(page.values['Section9OtherComment'])}" @oscar.formDB/>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <fmt:message key="form.bcnewborn.printName"/> <input type="text" name="Section9PrintName"
                                                   value="${carlos:forHtmlAttribute(page.values['Section9PrintName'])}"
                                                   @oscar.formDB/>
                                <fmt:message key='form.bcnewborn.signature'/>: <input type="text" name="Section9Signature"
                                                  value="${carlos:forHtmlAttribute(page.values['Section9Signature'])}"
                                                  @oscar.formDB/>
                            </td>
                        </tr>
                    </table>


                </td>

                <td rowspan="2">

                    <table cellpadding="0" cellspacing="0" border="0" width="100%">
                        <tr>
                            <td><fmt:message key='form.bcnewborn.hospitalName'/><br>
                                <c:choose>
                                    <c:when test="${page.bcarHospital != null}">
                                        <input type="text" name="c_hospitalName" class="spe"
                                               data-on-dblclick="bcNewborn.showDef"
                                               data-default-value="${carlos:forHtmlAttribute(page.bcarHospital)}"
                                               style="width: 100%" size="30" maxlength="80"
                                               value="${carlos:forHtmlAttribute(page.values['c_hospitalName'])}"
                                               @oscar.formDB/>
                                    </c:when>
                                    <c:otherwise>
                                        <input type="text" name="c_hospitalName"
                                               style="width: 100%" size="30" maxlength="80"
                                               value="${carlos:forHtmlAttribute(page.values['c_hospitalName'])}"
                                               @oscar.formDB/>
                                    </c:otherwise>
                                </c:choose></td>
                            <td><fmt:message key="form.bcnewborn.date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_formDate_cal" data-calendar-field="pg1_formDate" alt="">
                                <c:if test="${page.syncRequired}"><b><a href="#" data-on-click="bcNewborn.syncDemo"><font color="red"><fmt:message key='global.synchronize'/></font></a></b></c:if>
                                <br>
                                <input type="text" name="pg1_formDate" id="pg1_formDate" size="10"
                                       maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_formDate'])}" @oscar.formDB
                                /></td>
                        </tr>
                        <tr>
                            <td><fmt:message key="form.bcnewborn.surname"/><br>
                                <input type="text" name="c_surname" style="width: 100%" size="30"
                                       maxlength="30" value="${carlos:forHtmlAttribute(page.values['c_surname'])}"
                                       @oscar.formDB/></td>
                            <td><fmt:message key="form.bcnewborn.givenName"/><br>
                                <input type="text" name="c_givenName" style="width: 100%" size="30"
                                       maxlength="30" value="${carlos:forHtmlAttribute(page.values['c_givenName'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key="form.bcnewborn.address"/><br>
                                <input type="text" name="c_address" style="width: 100%" size="50"
                                       maxlength="60" value="${carlos:forHtmlAttribute(page.values['c_address'])}"
                                       @oscar.formDB/> <input type="text" name="c_city"
                                                              style="width: 100%" size="50" maxlength="60"
                                                              value="${carlos:forHtmlAttribute(page.values['c_city'])}"
                                                              @oscar.formDB/> <input
                                        type="text" name="c_province" size="18" maxlength="50"
                                        value="${carlos:forHtmlAttribute(page.values['c_province'])}" @oscar.formDB/>
                                <input type="text" name="c_postal" size="7" maxlength="8"
                                       value="${carlos:forHtmlAttribute(page.values['c_postal'])}" @oscar.formDB/>
                            </td>
                            <td valign="top"><fmt:message key="form.bcnewborn.phoneNumber"/><br>
                                <input type="text" name="c_phone" style="width: 100%" size="60"
                                       maxlength="60" value="${carlos:forHtmlAttribute(page.values['c_phone'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td colspan="2"><span class="small9">
                
               
<fmt:message key='form.bcnewborn.physicianMidwifeName'/></span><br>
                                <input type="text" name="c_phyMid" style="width: 100%" size="30"
                                       maxlength="60" value="${carlos:forHtmlAttribute(page.values['c_phyMid'])}" @oscar.formDB/>
                            </td>
                        </tr>
                    </table>

                </td>
            </tr>


            <tr>
                <td>

                    <table cellpadding="0" cellspacing="0" border="0" style="font-size: 12; "
                           summary="Metaboilic Screening">
                        <tr>
                            <td colspan="2" rowspan="2" width="15%"><b>10. <fmt:message key="form.bcnewborn.date"/></b><br>

                                <input type="text" name="Section10Date" id="Section10Date" size="8" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['Section10Date'])}" @oscar.formDB
                                       dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="Section10Date_cal" data-calendar-field="Section10Date" alt=""> <br>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <b><fmt:message key="form.bcnewborn.metabolicScreening"/></b><br>
                                <fmt:message key="form.bcnewborn.bloodDotCardCollectedAge"/> (h)
                                <input type="text" size="4" name="Section10MetabolicScreeningAge"
                                       value="${carlos:forHtmlAttribute(page.values['Section10MetabolicScreeningAge'])}"
                                       @oscar.formDB/>
                                <input type="checkbox"
                                       name="Section10MetabolicScreeningYes" ${page.checked('Section10MetabolicScreeningYes')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="global.yes"/>
                                <input type="checkbox"
                                       name="Section10MetabolicScreeningNo" ${page.checked('Section10MetabolicScreeningNo')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="global.no"/>
                                <fmt:message key="form.bcnewborn.comment"/> <input type="text" size="4" name="Section10MetabolicScreeningComment"
                                                value="${carlos:forHtmlAttribute(page.values['Section10MetabolicScreeningComment'])}"
                                                @oscar.formDB/><br>
                                <fmt:message key="form.bcnewborn.bilirubinScreeningAge"/> (h)
                                <input type="text" size="4" name="Section10MetabolicScreeningBilirubinScreeningAge"
                                       value="${carlos:forHtmlAttribute(page.values['Section10MetabolicScreeningBilirubinScreeningAge'])}"
                                       @oscar.formDB/>
                                <input type="checkbox"
                                       name="Section10MetabolicScreeningBilirubinScreeningYes" ${page.checked('Section10MetabolicScreeningBilirubinScreeningYes')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="global.yes"/>
                                <input type="checkbox"
                                       name="Section10MetabolicScreeningBilirubinScreeningNo" ${page.checked('Section10MetabolicScreeningBilirubinScreeningNo')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="global.no"/>
                                <fmt:message key="form.bcnewborn.comment"/> <input type="text" size="4"
                                                name="Section10MetabolicScreeningBilirubinScreeningComment"
                                                value="${carlos:forHtmlAttribute(page.values['Section10MetabolicScreeningBilirubinScreeningComment'])}"
                                                @oscar.formDB/><br>
                                (nomogram on reverse)
                        </tr>
                    </table>


                </td>
                <td></td>
            </tr>


            <tr>
                <td colspan="2">

                    <table width="100% cellpadding=" 0
                    " cellspacing="0" border="0" style="font-size: 12; " summary="Prophylaxis">
            <tr>
                <td valign="top" width="15%">
                    <b>11. <fmt:message key="form.bcnewborn.date"/></b><br>
                    <input type="text" name="Section11Date" id="Section11Date" size="8" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['Section11Date'])}" @oscar.formDB dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="Section11Date_cal" data-calendar-field="Section11Date" alt=""> <br>
                </td>
                <td>
                    <b><fmt:message key="form.bcnewborn.prophylaxis"/></b><br>
                    <fmt:message key="form.bcnewborn.hbsAgProphylaxisIndicated"/>:
                    <input type="checkbox" name="Section11HBsAgYes" ${page.checked('Section11HBsAgYes')}
                           @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="global.yes"/>
                    <input type="checkbox" name="Section11HBsAgNo" ${page.checked('Section11HBsAgNo')}
                           @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="global.no"/>
                    <input type="checkbox"
                           name="Section11HBsAgVaccine" ${page.checked('Section11HBsAgVaccine')}
                           @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="form.bcnewborn.hbigGiven"/>
                    <input type="checkbox"
                           name="Section11HepatitisB" ${page.checked('Section11HepatitisB')} @oscar.formDB
                           dbType="tinyint(1)"/> <fmt:message key="form.bcnewborn.hepatitisBVaccineGiven"/> <br>
                    <fmt:message key="form.bcnewborn.hivProphylaxisIndicated"/>:
                    <input type="checkbox" name="Section11HIVYes" ${page.checked('Section11HIVYes')}
                           @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="global.yes"/>
                    <input type="checkbox" name="Section11HIVNo" ${page.checked('Section11HIVNo')}
                           @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="global.no"/>
                    <input type="checkbox"
                           name="Section11HIVInitiated" ${page.checked('Section11HIVInitiated')}
                           @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="form.bcnewborn.hivProphylaxisInitiated"/><br>
                    <fmt:message key="form.bcnewborn.groupBStrepIntrapartumProphylaxis"/>:
                    <input type="checkbox" name="Section11StrepYes" ${page.checked('Section11StrepYes')}
                           @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="global.yes"/>
                    <input type="checkbox" name="Section11StrepNo" ${page.checked('Section11StrepNo')}
                           @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="global.no"/>
                    <fmt:message key="form.bcnewborn.comment"/> <input type="text" name="Section11Comment"
                                    value="${carlos:forHtmlAttribute(page.values['Section11Comment'])}" @oscar.formDB/><br>
                </td>
            </tr>
        </table>


        </td></tr>


        <tr>
            <td colspan="2">
                <table width="100% cellpadding=" 0
                " cellspacing="0" border="0" style="font-size: 12; " summary="Newborn Nutrition">
        <tr>
            <td rowspan="2" valign="top" width="15%"><b>12. <fmt:message key="form.bcnewborn.date"/></b><br>
                <input type="text" name="Section12Date" id="Section12Date" size="8" maxlength="10"
                       value="${carlos:forHtmlAttribute(page.values['Section12Date'])}" @oscar.formDB dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="Section12Date_cal" data-calendar-field="Section12Date" alt=""> <br>
            </td>
            <td>
                <b><fmt:message key="form.bcnewborn.newbornNutrition"/></b><br>
                <fmt:message key="form.bcnewborn.breastfeedingInitiated"/>:
                <input type="checkbox" name="Section121h" ${page.checked('Section121h')} @oscar.formDB
                       dbType="tinyint(1)"/> &#8804;1 h
                <input type="checkbox" name="Section12_1_2h" ${page.checked('Section12_1_2h')}
                       @oscar.formDB dbType="tinyint(1)"/> >1-2 h
                <input type="checkbox" name="Section12_2_24h" ${page.checked('Section12_2_24h')}
                       @oscar.formDB dbType="tinyint(1)"/> >2-24 h
                <input type="checkbox" name="Section12_g24h" ${page.checked('Section12_g24h')}
                       @oscar.formDB dbType="tinyint(1)"/> > 24 h
                <input type="checkbox" name="Section12NA" ${page.checked('Section12NA')} @oscar.formDB
                       dbType="tinyint(1)"/> <fmt:message key="global.na"/>
                <fmt:message key="form.bcnewborn.comment"/> <input type="text" name="Section12Comment"
                                value="${carlos:forHtmlAttribute(page.values['Section12Comment'])}" @oscar.formDB/><br>
                <input type="checkbox"
                       name="Section12ExclusiveBreastmilk" ${page.checked('Section12ExclusiveBreastmilk')}
                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="form.bcnewborn.exclusiveBreastmilk"/>
                <input type="checkbox"
                       name="Section12PartialBreastmilk" ${page.checked('Section12PartialBreastmilk')}
                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="form.bcnewborn.partialBreastmilk"/>
                <input type="checkbox"
                       name="Section12BreasmilkSubstitute" ${page.checked('Section12BreasmilkSubstitute')}
                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="form.bcnewborn.breastmilkSubstitute"/>
                <fmt:message key="form.bcnewborn.supplementationIndication"/> <input type="text" name="Section12Supplementation"
                                                   value="${carlos:forHtmlAttribute(page.values['Section12Supplementation'])}"
                                                   @oscar.formDB/>
            </td>
        </tr>
        </table>


        </td><td></td></tr>


        <tr>
            <td colspan="2">

                <table width="100%" cellpadding="0" cellspacing="0" border="0" style="font-size: 12; "
                       summary="<fmt:message key='form.bcnewborn.problemList'/>">
                    <tr>
                        <td rowspan="2" width="15%"><b>13. <fmt:message key="form.bcnewborn.date"/></b><br><br>
                            <input type="text" name="Section13Note1Date" id="Section13Note1Date" size="8" maxlength="10"
                                   value="${carlos:forHtmlAttribute(page.values['Section13Note1Date'])}" @oscar.formDB
                                   dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="Section13Note1Date_cal" data-calendar-field="Section13Note1Date" alt=""> <br>
                            <input type="text" name="Section13Note2Date" id="Section13Note2Date" size="8" maxlength="10"
                                   value="${carlos:forHtmlAttribute(page.values['Section13Note2Date'])}" @oscar.formDB
                                   dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="Section13Note2Date_cal" data-calendar-field="Section13Note2Date" alt=""><br>
                            <input type="text" name="Section13Note3Date" id="Section13Note3Date" size="8" maxlength="10"
                                   value="${carlos:forHtmlAttribute(page.values['Section13Note3Date'])}" @oscar.formDB
                                   dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="Section13Note3Date_cal" data-calendar-field="Section13Note3Date" alt=""><br>
                        </td>

                        <td><b><fmt:message key='form.bcnewborn.problemList'/></b><br>
                            <fmt:message key="form.bcnewborn.acornSequencesInitiated"/>:
                            <input type="checkbox" name="ProblemListYes" ${page.checked('ProblemListYes')}
                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="global.yes"/>
                            <input type="checkbox" name="ProblemListNo" ${page.checked('ProblemListNo')}
                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="global.no"/>
                            <input type="checkbox"
                                   name="ProblemListSeeNotes" ${page.checked('ProblemListSeeNotes')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <fmt:message key="form.bcnewborn.seeNarrativeNotes"/><br>
                            <input type="text" name="Section13Note" size="100"
                                   value="${carlos:forHtmlAttribute(page.values['Section13Note'])}" @oscar.formDB/><br>
                            <input type="text" name="Section13Note2" size="100"
                                   value="${carlos:forHtmlAttribute(page.values['Section13Note2'])}" @oscar.formDB/><br>
                            <input type="text" name="Section13Note3" size="100"
                                   value="${carlos:forHtmlAttribute(page.values['Section13Note3'])}" @oscar.formDB/><br>

                        </td>
                        <td rowspan="2"><b><fmt:message key="form.bcnewborn.dateResolved"/> <br>dd/mm/yyyy</b><br>
                            <input type="text" name="Section13Note1DateResolved" id="Section13Note1DateResolved"
                                   size="8" value="${carlos:forHtmlAttribute(page.values['Section13Note1DateResolved'])}"
                                   @oscar.formDB dbType="date"/><img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                     id="Section13Note1DateResolved_cal" data-calendar-field="Section13Note1DateResolved" alt=""><br>
                            <input type="text" name="Section13Note2DateResolved" id="Section13Note2DateResolved"
                                   size="8" value="${carlos:forHtmlAttribute(page.values['Section13Note2DateResolved'])}"
                                   @oscar.formDB dbType="date"/><img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                     id="Section13Note2DateResolved_cal" data-calendar-field="Section13Note2DateResolved" alt=""><br>
                            <input type="text" name="Section13Note3DateResolved" id="Section13Note3DateResolved"
                                   size="8" value="${carlos:forHtmlAttribute(page.values['Section13Note3DateResolved'])}"
                                   @oscar.formDB dbType="date"/><img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                     id="Section13Note3DateResolved_cal" data-calendar-field="Section13Note3DateResolved" alt="">
                        </td>
                </table>


            </td>
            <td></td>
        </tr>


        <tr>
            <td colspan="2">
                <table width="100%" cellpadding="0" cellspacing="0" border="0" style="font-size: 12; "
                       summary="<fmt:message key='form.bcnewborn.progressNotes'/>">
                    <tr>
                        <td rowspan="2" width="15%"><b>14. <fmt:message key="form.bcnewborn.date"/><br></b>
                            <input type="text" name="Section14Date1" id="Section14Date1" size="8" maxlength="10"
                                   value="${carlos:forHtmlAttribute(page.values['Section14Date1'])}" @oscar.formDB dbType="date"/>
                            <img src="${pageContext.request.contextPath}/images/cal.gif" id="Section14Date1_cal" data-calendar-field="Section14Date1" alt=""> <br>
                            <input type="text" name="Section14Date2" id="Section14Date2" size="8" maxlength="10"
                                   value="${carlos:forHtmlAttribute(page.values['Section14Date2'])}" @oscar.formDB dbType="date"/>
                            <img src="${pageContext.request.contextPath}/images/cal.gif" id="Section14Date2_cal" data-calendar-field="Section14Date2" alt=""> <br>
                            <input type="text" name="Section14Date3" id="Section14Date3" size="8" maxlength="10"
                                   value="${carlos:forHtmlAttribute(page.values['Section14Date3'])}" @oscar.formDB dbType="date"/>
                            <img src="${pageContext.request.contextPath}/images/cal.gif" id="Section14Date3_cal" data-calendar-field="Section14Date3" alt=""> <br>
                            <input type="text" name="Section14Date4" id="Section14Date4" size="8" maxlength="10"
                                   value="${carlos:forHtmlAttribute(page.values['Section14Date4'])}" @oscar.formDB dbType="date"/>
                            <img src="${pageContext.request.contextPath}/images/cal.gif" id="Section14Date4_cal" data-calendar-field="Section14Date4" alt=""> <br>
                            <input type="text" name="Section14Date5" id="Section14Date5" size="8" maxlength="10"
                                   value="${carlos:forHtmlAttribute(page.values['Section14Date5'])}" @oscar.formDB dbType="date"/>
                            <img src="${pageContext.request.contextPath}/images/cal.gif" id="Section14Date5_cal" data-calendar-field="Section14Date5" alt=""> <br>
                            <input type="text" name="Section14Date6" id="Section14Date6" size="8" maxlength="10"
                                   value="${carlos:forHtmlAttribute(page.values['Section14Date6'])}" @oscar.formDB dbType="date"/>
                            <img src="${pageContext.request.contextPath}/images/cal.gif" id="Section14Date6_cal" data-calendar-field="Section14Date6" alt=""> <br>
                            <input type="text" name="Section14Date7" id="Section14Date7" size="8" maxlength="10"
                                   value="${carlos:forHtmlAttribute(page.values['Section14Date7'])}" @oscar.formDB dbType="date"/>
                            <img src="${pageContext.request.contextPath}/images/cal.gif" id="Section14Date7_cal" data-calendar-field="Section14Date7" alt=""> <br>
                            <input type="text" name="Section14Date8" id="Section14Date8" size="8" maxlength="10"
                                   value="${carlos:forHtmlAttribute(page.values['Section14Date8'])}" @oscar.formDB dbType="date"/>
                            <img src="${pageContext.request.contextPath}/images/cal.gif" id="Section14Date8_cal" data-calendar-field="Section14Date8" alt=""> <br>

                        </td>
                        <td><b><fmt:message key='form.bcnewborn.progressNotes'/></b><br>
                            <input type="text" name="Section14ProgressNotes1" size="100"
                                   value="${carlos:forHtmlAttribute(page.values['Section14ProgressNotes1'])}" @oscar.formDB/><br>
                            <input type="text" name="Section14ProgressNotes2" size="100"
                                   value="${carlos:forHtmlAttribute(page.values['Section14ProgressNotes2'])}" @oscar.formDB/><br>
                            <input type="text" name="Section14ProgressNotes3" size="100"
                                   value="${carlos:forHtmlAttribute(page.values['Section14ProgressNotes3'])}" @oscar.formDB/><br>
                            <input type="text" name="Section14ProgressNotes4" size="100"
                                   value="${carlos:forHtmlAttribute(page.values['Section14ProgressNotes4'])}" @oscar.formDB/><br>
                            <input type="text" name="Section14ProgressNotes5" size="100"
                                   value="${carlos:forHtmlAttribute(page.values['Section14ProgressNotes5'])}" @oscar.formDB/><br>
                            <input type="text" name="Section14ProgressNotes6" size="100"
                                   value="${carlos:forHtmlAttribute(page.values['Section14ProgressNotes6'])}" @oscar.formDB/><br>
                            <input type="text" name="Section14ProgressNotes7" size="100"
                                   value="${carlos:forHtmlAttribute(page.values['Section14ProgressNotes7'])}" @oscar.formDB/><br>
                            <input type="text" name="Section14ProgressNotes8" size="100"
                                   value="${carlos:forHtmlAttribute(page.values['Section14ProgressNotes8'])}" @oscar.formDB/><br>
                        </td>
                    </tr>
                </table>


            </td>
            <td></td>
        </tr>


        <tr>
            <td valign="top">

                <table width="100%" cellpadding="0" cellspacing="0" border="0" style="font-size: 12; "
                       summary="<fmt:message key='form.bcnewborn.dischargeExamination'/>">
                    <tr>
                        <td>
                            <b>15. <fmt:message key='form.bcnewborn.dischargeExamination'/></b><br>
                            <fmt:message key="form.bcnewborn.newbornAge"/>
                            <input type="checkbox" name="Section1512h" ${page.checked('Section1512h')}
                                   @oscar.formDB dbType="tinyint(1)"/> &#8804;12h
                            <input type="checkbox" name="Section151314h" ${page.checked('Section151314h')}
                                   @oscar.formDB dbType="tinyint(1)"/> 13-24 h
                            <input type="checkbox" name="Section152548h" ${page.checked('Section152548h')}
                                   @oscar.formDB dbType="tinyint(1)"/> 25-48 h
                            <input type="checkbox" name="Section154972h" ${page.checked('Section154972h')}
                                   @oscar.formDB dbType="tinyint(1)"/> 49-72 h
                            <input type="checkbox" name="Section15GT72" ${page.checked('Section15GT72')}
                                   @oscar.formDB dbType="tinyint(1)"/> >72 h <br>
                            <fmt:message key="form.bcnewborn.headCircumference"/>
                            <input type="text" size="4" name="Section15HC"
                                   value="${carlos:forHtmlAttribute(page.values['Section15HC'])}" @oscar.formDB/> cm
                            <fmt:message key="form.bcnewborn.weight"/>
                            <input type="text" size="4" name="Section15Weight"
                                   value="${carlos:forHtmlAttribute(page.values['Section15Weight'])}" @oscar.formDB/> g
                            <fmt:message key="form.bcnewborn.weightLoss"/>
                            <input type="text" size="4" name="Section15WeightLoss"
                                   value="${carlos:forHtmlAttribute(page.values['Section15WeightLoss'])}" @oscar.formDB/>% <br>

                            <fmt:message key="form.bcnewborn.normalAbnormalComment"/> <br>
                            <fmt:message key="form.bcnewborn.generalAppearance"/>
                            <input type="checkbox"
                                   name="Section15GeneralNormal" ${page.checked('Section15GeneralNormal')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="checkbox"
                                   name="Section15GeneralAbnormal" ${page.checked('Section15GeneralAbnormal')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="text" name="Section15GeneralComment"
                                   value="${carlos:forHtmlAttribute(page.values['Section15GeneralComment'])}" @oscar.formDB/><br>
                            <fmt:message key="form.bcnewborn.skin"/>
                            <input type="checkbox"
                                   name="Section15SkinNormal" ${page.checked('Section15SkinNormal')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="checkbox"
                                   name="Section15SkinAbnormal" ${page.checked('Section15SkinAbnormal')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="text" name="Section15SkinComment"
                                   value="${carlos:forHtmlAttribute(page.values['Section15SkinComment'])}" @oscar.formDB/><br>
                            <fmt:message key="form.bcnewborn.head"/>
                            <input type="checkbox"
                                   name="Section15HeadNormal" ${page.checked('Section15HeadNormal')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="checkbox"
                                   name="Section15HeadAbnormal" ${page.checked('Section15HeadAbnormal')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="text" name="Section15HeadComment"
                                   value="${carlos:forHtmlAttribute(page.values['Section15HeadComment'])}" @oscar.formDB/><br>
                            <fmt:message key="form.bcnewborn.eent"/>
                            <input type="checkbox"
                                   name="Section15EENTNormal" ${page.checked('Section15EENTNormal')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="checkbox"
                                   name="Section15EENTAbnormal" ${page.checked('Section15EENTAbnormal')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="text" name="Section15EENTComment"
                                   value="${carlos:forHtmlAttribute(page.values['Section15EENTComment'])}" @oscar.formDB/><br>
                            <fmt:message key="form.bcnewborn.respiratory"/>
                            <input type="checkbox"
                                   name="Section15RespiratoryNormal" ${page.checked('Section15RespiratoryNormal')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="checkbox"
                                   name="Section15RespiratoryAbnormal" ${page.checked('Section15RespiratoryAbnormal')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="text" name="Section15RespiratoryComment"
                                   value="${carlos:forHtmlAttribute(page.values['Section15RespiratoryComment'])}"
                                   @oscar.formDB/><br>
                            <fmt:message key="form.bcnewborn.cvs"/>
                            <input type="checkbox"
                                   name="Section15CVSNormal" ${page.checked('Section15CVSNormal')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="checkbox"
                                   name="Section15CVSAbnormal" ${page.checked('Section15CVSAbnormal')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="text" name="Section15CVSComment"
                                   value="${carlos:forHtmlAttribute(page.values['Section15CVSComment'])}" @oscar.formDB/><br>
                            <fmt:message key="form.bcnewborn.abdomen"/>
                            <input type="checkbox"
                                   name="Section15AbdomenNormal" ${page.checked('Section15AbdomenNormal')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="checkbox"
                                   name="Section15AbdomenAbnormal" ${page.checked('Section15AbdomenAbnormal')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="text" name="Section15AbdomenComment"
                                   value="${carlos:forHtmlAttribute(page.values['Section15AbdomenComment'])}" @oscar.formDB/><br>
                            <fmt:message key="form.bcnewborn.umbilicalCord"/>
                            <input type="checkbox"
                                   name="Section15UnbilicalCordNormal" ${page.checked('Section15UnbilicalCordNormal')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="checkbox"
                                   name="Section15UnbilicalCordAbnormal" ${page.checked('Section15UnbilicalCordAbnormal')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="text" name="Section15UnbilicalCordComment"
                                   value="${carlos:forHtmlAttribute(page.values['Section15UnbilicalCordComment'])}" @oscar.formDB/><br>
                            <fmt:message key="form.bcnewborn.genitorectal"/>
                            <input type="checkbox"
                                   name="Section15GenitorectalNormal" ${page.checked('Section15GenitorectalNormal')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="checkbox"
                                   name="Section15GenitorectalAbnormal" ${page.checked('Section15GenitorectalAbnormal')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="text" name="Section15GenitorectalComment"
                                   value="${carlos:forHtmlAttribute(page.values['Section15GenitorectalComment'])}"
                                   @oscar.formDB/><br>
                            <fmt:message key="form.bcnewborn.musculoskeletal"/>
                            <input type="checkbox"
                                   name="Section15MusculoskeletalNormal" ${page.checked('Section15MusculoskeletalNormal')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="checkbox"
                                   name="Section15MusculoskeletalAbnormal" ${page.checked('Section15MusculoskeletalAbnormal')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="text" name="Section15MusculoskeletalComment"
                                   value="${carlos:forHtmlAttribute(page.values['Section15MusculoskeletalComment'])}"
                                   @oscar.formDB/><br>
                            <fmt:message key="form.bcnewborn.neurological"/>
                            <input type="checkbox"
                                   name="Section15NeurologicalNormal" ${page.checked('Section15NeurologicalNormal')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="checkbox"
                                   name="Section15NeurologicalAbnormal" ${page.checked('Section15NeurologicalAbnormal')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="text" name="Section15NeurologicalComment"
                                   value="${carlos:forHtmlAttribute(page.values['Section15NeurologicalComment'])}"
                                   @oscar.formDB/><br>
                            <fmt:message key="form.bcnewborn.examOther"/>
                            <input type="checkbox"
                                   name="Section15OtherNormal" ${page.checked('Section15OtherNormal')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="checkbox"
                                   name="Section15OtherAbnormal" ${page.checked('Section15OtherAbnormal')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="text" name="Section15OtherComment"
                                   value="${carlos:forHtmlAttribute(page.values['Section15OtherComment'])}" @oscar.formDB/><br>
                        </td>
                    </tr>
                </table>

                <table width="100%" cellpadding="0" cellspacing="0" border="0" summary="Date Sig">
                    <tr>
                        <td><fmt:message key="form.bcnewborn.date"/><br>
                            <input type="text" name="Date" id="Date" value="${carlos:forHtmlAttribute(page.values['Date'])}"
                                   @oscar.formDB dbType="date"/><img src="${pageContext.request.contextPath}/images/cal.gif" id="Date_cal" data-calendar-field="Date" alt=""><br>dd/mm/yyyy
                        </td>
                        <td><fmt:message key='form.bcnewborn.signature'/><br><input type="text" name="SIGNATURE"
                                                value="${carlos:forHtmlAttribute(page.values['SIGNATURE'])}" @oscar.formDB/><br>
                            <fmt:message key='form.bcnewborn.mdRm'/>
                        </td>
                    </tr>
                </table>

            </td>


            <td valign="top">

                <table width="100%" cellpadding="0" cellspacing="0" border="0" style="font-size: 12; "
                       summary="<fmt:message key='form.bcnewborn.statusAtDischarge'/>">
                    <tr>
                        <td>
                            <b>16. <fmt:message key='form.bcnewborn.statusAtDischarge'/></b><br>
                            <textarea name="Section16Text" @oscar.formDB
                                      dbType="text"/><carlos:encode value="${page.values['Section16Text']}"/></textarea>
                            <br>
                            <input type="checkbox"
                                   name="Section16Exclusive" ${page.checked('Section16Exclusive')}
                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="form.bcnewborn.exclusiveBreastmilk"/>
                            <input type="checkbox"
                                   name="Section16Partial" ${page.checked('Section16Partial')}
                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="form.bcnewborn.partialBreastmilk"/>
                            <input type="checkbox"
                                   name="Section16Substitute" ${page.checked('Section16Substitute')}
                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="form.bcnewborn.breastmilkSubstitute"/> <br>
                            <fmt:message key="form.bcnewborn.comment"/> <input type="text" name="Section16Comment"
                                            value="${carlos:forHtmlAttribute(page.values['Section16Comment'])}" @oscar.formDB/>
                        </td>
                    </tr>
                </table>


                <table width="100%" cellpadding="0" cellspacing="0" border="0" summary="Problems Requiring Follow-up">
                    <tr>
                        <td>
                            <fmt:message key='form.bcnewborn.problemsRequiringFollowup'/>:<br>
                            <textarea name="ProblemsrequiringFollowup"
                                      @oscar.formDB/><carlos:encode value="${page.values['ProblemsrequiringFollowup']}"/></textarea>
                        </td>
                    </tr>
                </table>

                <table width="100%" cellpadding="0" cellspacing="0" border="0" style="font-size: 12; "
                       summary="<fmt:message key='form.bcnewborn.discharged'/>">
                    <tr>
                        <td><b>17. <fmt:message key='form.bcnewborn.discharged'/></b><br>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <input type="checkbox" name="Section17Home" ${page.checked('Section17Home')}
                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="form.bcnewborn.home"/>
                            <input type="checkbox"
                                   name="Section17Adoption" ${page.checked('Section17Adoption')}
                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="form.bcnewborn.adoption"/>
                            <input type="checkbox"
                                   name="Section17Foster" ${page.checked('Section17Foster')} @oscar.formDB
                                   dbType="tinyint(1)"/> <fmt:message key="form.bcnewborn.fosterHome"/><br>
                            <input type="checkbox"
                                   name="Section17OtherHospital" ${page.checked('Section17OtherHospital')}
                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="form.bcnewborn.otherHospital"/>
                            <input type="text" name="Section17OtherHospitalSpecify"
                                   value="${carlos:forHtmlAttribute(page.values['Section17OtherHospitalSpecify'])}" @oscar.formDB/>
                            &nbsp;<fmt:message key="global.specify"/>
                        </td>
                    </tr>

                    <tr>
                        <td>
                            <input type="checkbox" name="Section17Other" ${page.checked('Section17Other')}
                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="form.bcnewborn.other"/>
                        </td>
                    </tr>
                </table>


                <table width="100%" cellpadding="0" cellspacing="0" border="0" style="font-size: 12; "
                       summary="Follow-up">
                    <tr>
                        <td>
                            <b>18. <fmt:message key="form.bcnewborn.followUpBy"/></b><br>
                            <input type="checkbox"
                                   name="Section18FamilyPhsician" ${page.checked('Section18FamilyPhsician')}
                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="form.bcnewborn.familyPhysician"/><br>
                            <input type="checkbox"
                                   name="Section18Midwife" ${page.checked('Section18Midwife')}
                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="form.bcnewborn.midwife"/><br>
                            <input type="checkbox"
                                   name="Section18Pediatrician" ${page.checked('Section18Pediatrician')}
                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="form.bcnewborn.pediatrician"/><br>
                            <input type="checkbox"
                                   name="Section18OtherConsultant" ${page.checked('Section18OtherConsultant')}
                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="form.bcnewborn.otherConsultant"/><br>
                            <input type="checkbox"
                                   name="Section18PublicHealthNurse" ${page.checked('Section18PublicHealthNurse')}
                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="form.bcnewborn.publicHealthNurse"/><br>
                            <input type="checkbox"
                                   name="Section18MinistryforChildern" ${page.checked('Section18MinistryforChildern')}
                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key="form.bcnewborn.ministryFor"/> <br>
                            <fmt:message key="form.bcnewborn.childrenAndFamilyDevelopment"/>
                        </td>
                        <td>
                            dd/mm/yyyy<br>
                            <input type="text" name="Section18FamilyPhsicianDate" size="8"
                                   value="${carlos:forHtmlAttribute(page.values['Section18FamilyPhsicianDate'])}"
                                   @oscar.formDB/><br>
                            <input type="text" name="Section18MidwifeDate" size="8"
                                   value="${carlos:forHtmlAttribute(page.values['Section18MidwifeDate'])}" @oscar.formDB/><br>
                            <input type="text" name="Section18PediatricianDate" size="8"
                                   value="${carlos:forHtmlAttribute(page.values['Section18PediatricianDate'])}" @oscar.formDB/><br>
                            <input type="text" name="Section18OtherConsultantDate" size="8"
                                   value="${carlos:forHtmlAttribute(page.values['Section18OtherConsultantDate'])}"
                                   @oscar.formDB/><br>
                            <input type="text" name="Section18PublicHealthNurseDate" size="8"
                                   value="${carlos:forHtmlAttribute(page.values['Section18PublicHealthNurseDate'])}"
                                   @oscar.formDB/><br>
                            <input type="text" name="Section18MinistryforChildernDate" size="8"
                                   value="${carlos:forHtmlAttribute(page.values['Section18MinistryforChildernDate'])}"
                                   @oscar.formDB/><br>
                        </td>
                    </tr>
                </table>

                <table width="100%" cellpadding="0" cellspacing="0" border="0" style="font-size: 12; " summary="other">
                    <tr>
                        <td>
                            <input type="checkbox" name="NeonatalDeath" ${page.checked('NeonatalDeath')}
                                   @oscar.formDB dbType="tinyint(1)"/> Neonatal Death<br>
                            <input type="checkbox"
                                   name="AutopsyConsented" ${page.checked('AutopsyConsented')}
                                   @oscar.formDB dbType="tinyint(1)"/> Autopsy Consented
                        </td>
                    </tr>
                </table>

            </td>
        </tr>

        </table>


    </form>
    
    </body>
</html>
