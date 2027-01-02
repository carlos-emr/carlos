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
        <title><fmt:message key='form.bcnewborn.title2008Page3'/></title>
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

        <input type="hidden" name="c_lastVisited" value="pg3"/>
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
                <td align="right"><b><fmt:message key="global.btnEdit"/>:</b>
                    <a href="form/formBCNewBorn2008pg1?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.providerNo)}"><fmt:message key="form.bcnewborn.part1"/><font size=-2></font></a> |
                    <a href="form/formBCNewBorn2008pg2?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.providerNo)}"><fmt:message key="form.bcnewborn.part2"/> <span class="small8">(pg.1)</span></a> |
                    <fmt:message key="form.bcnewborn.part2"/> <font size=-2>(pg.2)</font> |
                </td>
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
                                <input type="text" name="Section9DatePg3" id="Section9DatePg3" size="8" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['Section9DatePg3'])}" @oscar.formDB
                                       dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="Section9DatePg3_cal" data-calendar-field="Section9DatePg3" alt=""> <br>

                            </td>
                            <td><b><fmt:message key='form.bcnewborn.hearingScreening'/></b><br>
                                <input type="checkbox"
                                       name="Section9YesPg3" ${page.checked('Section9YesPg3')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.yes'/>
                                <input type="checkbox"
                                       name="Section9PassedPg3" ${page.checked('Section9PassedPg3')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.passed'/><br>
                                &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;
                                <input type="checkbox"
                                       name="Section9PassedWithRiskFactorPg3" ${page.checked('Section9PassedWithRiskFactorPg3')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.passedWithRiskFactorsForDelayedOnset'/>
                                <br>
                                <input type="checkbox"
                                       name="Section9NoPg3" ${page.checked('Section9NoPg3')} @oscar.formDB
                                       dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.no'/>
                                &nbsp;&nbsp;<input type="checkbox"
                                                   name="Section9DeclinedPg3" ${page.checked('Section9DeclinedPg3')}
                                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.declined'/>
                                <input type="checkbox"
                                       name="Section9NAPg3" ${page.checked('Section9NAPg3')} @oscar.formDB
                                       dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.na'/><br>
                                <fmt:message key='form.bcnewborn.comments'/> <input type="text" name="Section9CommentPg3"
                                                value="${carlos:forHtmlAttribute(page.values['Section9CommentPg3'])}"
                                                @oscar.formDB/>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <fmt:message key='form.bcnewborn.needsFollowUp'/><br>
                                <input type="checkbox"
                                       name="Section9AdditionalScreeningPg3" ${page.checked('Section9AdditionalScreeningPg3')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.additionalScreening'/>
                                <input type="checkbox"
                                       name="Section9DiagnosticAssessmentPg3" ${page.checked('Section9DiagnosticAssessmentPg3')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.diagnosticAssessment'/>
                                <input type="checkbox"
                                       name="Section9OtherPg3" ${page.checked('Section9OtherPg3')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.other'/>
                                <input type="text" name="Section9OtherCommentPg3"
                                       value="${carlos:forHtmlAttribute(page.values['Section9OtherCommentPg3'])}" @oscar.formDB/>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <fmt:message key='form.bcnewborn.printName'/> <input type="text" name="Section9PrintNamePg3"
                                                   value="${carlos:forHtmlAttribute(page.values['Section9PrintNamePg3'])}"
                                                   @oscar.formDB/>
                                <fmt:message key='form.bcnewborn.signature'/>: <input type="text" name="Section9SignaturePg3"
                                                  value="${carlos:forHtmlAttribute(page.values['Section9SignaturePg3'])}"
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
                            <td><fmt:message key='form.bcnewborn.date'/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_formDate_cal" data-calendar-field="pg1_formDate" alt="">
                                <c:if test="${page.syncRequired}"><b><a href="#" data-on-click="bcNewborn.syncDemo"><font color="red"><fmt:message key='form.bcnewborn.synchronize'/></font></a></b></c:if>
                                <br>
                                <input type="text" name="pg1_formDate" id="pg1_formDate" size="10"
                                       maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_formDate'])}" @oscar.formDB
                                /></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.surname'/><br>
                                <input type="text" name="c_surname" style="width: 100%" size="30"
                                       maxlength="30" value="${carlos:forHtmlAttribute(page.values['c_surname'])}"
                                       @oscar.formDB/></td>
                            <td><fmt:message key='form.bcnewborn.givenName'/><br>
                                <input type="text" name="c_givenName" style="width: 100%" size="30"
                                       maxlength="30" value="${carlos:forHtmlAttribute(page.values['c_givenName'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.address'/><br>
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
                            <td valign="top"><fmt:message key='form.bcnewborn.phoneNumber'/><br>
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

                                <input type="text" name="Section10DatePg3" id="Section10DatePg3" size="8" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['Section10DatePg3'])}" @oscar.formDB
                                       dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="Section10DatePg3_cal" data-calendar-field="Section10DatePg3" alt=""> <br>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <b><fmt:message key='form.bcnewborn.metabolicScreening'/></b><br>
                                <fmt:message key='form.bcnewborn.bloodDotCardCollected'/>: <fmt:message key='form.bcnewborn.ageHours'/>
                                <input type="text" size="4" name="Section10MetabolicScreeningAgePg3"
                                       value="${carlos:forHtmlAttribute(page.values['Section10MetabolicScreeningAgePg3'])}"
                                       @oscar.formDB/>
                                <input type="checkbox"
                                       name="Section10MetabolicScreeningYesPg3" ${page.checked('Section10MetabolicScreeningYesPg3')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.yes'/>
                                <input type="checkbox"
                                       name="Section10MetabolicScreeningNoPg3" ${page.checked('Section10MetabolicScreeningNoPg3')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.no'/>
                                <fmt:message key='form.bcnewborn.comments'/> <input type="text" size="4" name="Section10MetabolicScreeningCommentPg3"
                                                value="${carlos:forHtmlAttribute(page.values['Section10MetabolicScreeningCommentPg3'])}"
                                                @oscar.formDB/><br>
                                <fmt:message key='form.bcnewborn.bilirubinScreening'/>: <fmt:message key='form.bcnewborn.ageHours'/>
                                <input type="text" size="4" name="Section10MetabolicScreeningBilirubinScreeningAgePg3"
                                       value="${carlos:forHtmlAttribute(page.values['Section10MetabolicScreeningBilirubinScreeningAgePg3'])}"
                                       @oscar.formDB/>
                                <input type="checkbox"
                                       name="Section10MetabolicScreeningBilirubinScreeningYesPg3" ${page.checked('Section10MetabolicScreeningBilirubinScreeningYesPg3')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.yes'/>
                                <input type="checkbox"
                                       name="Section10MetabolicScreeningBilirubinScreeningNoPg3" ${page.checked('Section10MetabolicScreeningBilirubinScreeningNoPg3')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.no'/>
                                <fmt:message key='form.bcnewborn.comments'/> <input type="text" size="4"
                                                name="Section10MetabolicScreeningBilirubinScreeningCommentPg3"
                                                value="${carlos:forHtmlAttribute(page.values['Section10MetabolicScreeningBilirubinScreeningCommentPg3'])}"
                                                @oscar.formDB/><br>
                                <fmt:message key='form.bcnewborn.nomogramOnReverse'/>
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
                    <input type="text" name="Section11DatePg3" id="Section11DatePg3" size="8" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['Section11DatePg3'])}" @oscar.formDB dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="Section11DatePg3_cal" data-calendar-field="Section11DatePg3" alt=""> <br>
                </td>
                <td>
                    <b><fmt:message key='form.bcnewborn.prophylaxis'/></b><br>
                    <fmt:message key='form.bcnewborn.hbsagProphylaxisIndicated'/>:
                    <input type="checkbox"
                           name="Section11HBsAgYesPg3" ${page.checked('Section11HBsAgYesPg3')}
                           @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.yes'/>
                    <input type="checkbox"
                           name="Section11HBsAgNoPg3" ${page.checked('Section11HBsAgNoPg3')} @oscar.formDB
                           dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.no'/>
                    <input type="checkbox"
                           name="Section11HBsAgVaccinePg3" ${page.checked('Section11HBsAgVaccinePg3')}
                           @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.hbigGiven'/>
                    <input type="checkbox"
                           name="Section11HepatitisBPg3" ${page.checked('Section11HepatitisBPg3')}
                           @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.hepatitisBVaccineGiven'/> <br>
                    <fmt:message key='form.bcnewborn.hivProphylaxisIndicated'/>:
                    <input type="checkbox" name="Section11HIVYesPg3" ${page.checked('Section11HIVYesPg3')}
                           @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.yes'/>
                    <input type="checkbox" name="Section11HIVNoPg3" ${page.checked('Section11HIVNoPg3')}
                           @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.no'/>
                    <input type="checkbox"
                           name="Section11HIVInitiatedPg3" ${page.checked('Section11HIVInitiatedPg3')}
                           @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.hivProphylaxisInitiated'/><br>
                    <fmt:message key='form.bcnewborn.groupBStrepIntrapartumProphylaxis'/>:
                    <input type="checkbox"
                           name="Section11StrepYesPg3" ${page.checked('Section11StrepYesPg3')}
                           @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.yes'/>
                    <input type="checkbox"
                           name="Section11StrepNoPg3" ${page.checked('Section11StrepNoPg3')} @oscar.formDB
                           dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.no'/>
                    <fmt:message key='form.bcnewborn.comments'/> <input type="text" name="Section11CommentPg3"
                                    value="${carlos:forHtmlAttribute(page.values['Section11CommentPg3'])}" @oscar.formDB/><br>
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
                <input type="text" name="Section12DatePg3" id="Section12DatePg3" size="8" maxlength="10"
                       value="${carlos:forHtmlAttribute(page.values['Section12DatePg3'])}" @oscar.formDB dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="Section12DatePg3_cal" data-calendar-field="Section12DatePg3" alt=""> <br>
            </td>
            <td>
                <b><fmt:message key='form.bcnewborn.newbornNutrition'/></b><br>
                <fmt:message key='form.bcnewborn.breastfeedingInitiated'/>:
                <input type="checkbox" name="Section121hPg3" ${page.checked('Section121hPg3')}
                       @oscar.formDB dbType="tinyint(1)"/> &#8804;1 h
                <input type="checkbox" name="Section12_1_2hPg3" ${page.checked('Section12_1_2hPg3')}
                       @oscar.formDB dbType="tinyint(1)"/> >1-2 h
                <input type="checkbox" name="Section12_2_24hPg3" ${page.checked('Section12_2_24hPg3')}
                       @oscar.formDB dbType="tinyint(1)"/> >2-24 h
                <input type="checkbox" name="Section12_g24hPg3" ${page.checked('Section12_g24hPg3')}
                       @oscar.formDB dbType="tinyint(1)"/> > 24 h
                <input type="checkbox" name="Section12NAPg3" ${page.checked('Section12NAPg3')}
                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.na'/>
                <fmt:message key='form.bcnewborn.comments'/> <input type="text" name="Section12CommentPg3"
                                value="${carlos:forHtmlAttribute(page.values['Section12CommentPg3'])}" @oscar.formDB/><br>
                <input type="checkbox"
                       name="Section12ExclusiveBreastmilkPg3" ${page.checked('Section12ExclusiveBreastmilkPg3')}
                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.exclusiveBreastmilk'/>
                <input type="checkbox"
                       name="Section12PartialBreastmilkPg3" ${page.checked('Section12PartialBreastmilkPg3')}
                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.partialBreastmilk'/>
                <input type="checkbox"
                       name="Section12BreasmilkSubstitutePg3" ${page.checked('Section12BreasmilkSubstitutePg3')}
                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.breastmilkSubstitute'/>
                <fmt:message key='form.bcnewborn.supplementationIndication'/> <input type="text" name="Section12SupplementationPg3"
                                                   value="${carlos:forHtmlAttribute(page.values['Section12SupplementationPg3'])}"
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
                            <input type="text" name="Section13Note1DatePg3" id="Section13Note1DatePg3" size="8"
                                   maxlength="10" value="${carlos:forHtmlAttribute(page.values['Section13Note1DatePg3'])}"
                                   @oscar.formDB dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                      id="Section13Note1DatePg3_cal" data-calendar-field="Section13Note1DatePg3" alt=""> <br>
                            <input type="text" name="Section13Note2DatePg3" id="Section13Note2DatePg3" size="8"
                                   maxlength="10" value="${carlos:forHtmlAttribute(page.values['Section13Note2DatePg3'])}"
                                   @oscar.formDB dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                      id="Section13Note2DatePg3_cal" data-calendar-field="Section13Note2DatePg3" alt=""><br>
                            <input type="text" name="Section13Note3DatePg3" id="Section13Note3DatePg3" size="8"
                                   maxlength="10" value="${carlos:forHtmlAttribute(page.values['Section13Note3DatePg3'])}"
                                   @oscar.formDB dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                      id="Section13Note3DatePg3_cal" data-calendar-field="Section13Note3DatePg3" alt=""><br>
                        </td>

                        <td><b><fmt:message key='form.bcnewborn.problemList'/></b><br>
                            <fmt:message key='form.bcnewborn.acornSequencesInitiated'/>:
                            <input type="checkbox"
                                   name="ProblemListYesPg3" ${page.checked('ProblemListYesPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.yes'/>
                            <input type="checkbox"
                                   name="ProblemListNoPg3" ${page.checked('ProblemListNoPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.no'/>
                            <input type="checkbox"
                                   name="ProblemListSeeNotesPg3" ${page.checked('ProblemListSeeNotesPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <fmt:message key='form.bcnewborn.seeNarrativeNotes'/><br>
                            <input type="text" name="Section13NotePg3" size="100"
                                   value="${carlos:forHtmlAttribute(page.values['Section13NotePg3'])}" @oscar.formDB/><br>
                            <input type="text" name="Section13Note2Pg3" size="100"
                                   value="${carlos:forHtmlAttribute(page.values['Section13Note2Pg3'])}" @oscar.formDB/><br>
                            <input type="text" name="Section13Note3Pg3" size="100"
                                   value="${carlos:forHtmlAttribute(page.values['Section13Note3Pg3'])}" @oscar.formDB/><br>

                        </td>
                        <td rowspan="2"><b><fmt:message key='form.bcnewborn.dateResolved'/> <br><fmt:message key='ddmmyyyy'/></b><br>
                            <input type="text" name="Section13Note1DateResolvedPg3" id="Section13Note1DateResolvedPg3"
                                   size="8" value="${carlos:forHtmlAttribute(page.values['Section13Note1DateResolvedPg3'])}"
                                   @oscar.formDB dbType="date"/><img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                     id="Section13Note1DateResolvedPg3_cal" data-calendar-field="Section13Note1DateResolvedPg3" alt=""><br>
                            <input type="text" name="Section13Note2DateResolvedPg3" id="Section13Note2DateResolvedPg3"
                                   size="8" value="${carlos:forHtmlAttribute(page.values['Section13Note2DateResolvedPg3'])}"
                                   @oscar.formDB dbType="date"/><img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                     id="Section13Note2DateResolvedPg3_cal" data-calendar-field="Section13Note2DateResolvedPg3" alt=""><br>
                            <input type="text" name="Section13Note3DateResolvedPg3" id="Section13Note3DateResolvedPg3"
                                   size="8" value="${carlos:forHtmlAttribute(page.values['Section13Note3DateResolvedPg3'])}"
                                   @oscar.formDB dbType="date"/><img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                     id="Section13Note3DateResolvedPg3_cal" data-calendar-field="Section13Note3DateResolvedPg3" alt="">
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
                            <input type="text" name="Section14Date1Pg3" id="Section14Date1Pg3" size="8" maxlength="10"
                                   value="${carlos:forHtmlAttribute(page.values['Section14Date1Pg3'])}" @oscar.formDB
                                   dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="Section14Date1Pg3_cal" data-calendar-field="Section14Date1Pg3" alt=""> <br>
                            <input type="text" name="Section14Date2Pg3" id="Section14Date2Pg3" size="8" maxlength="10"
                                   value="${carlos:forHtmlAttribute(page.values['Section14Date2Pg3'])}" @oscar.formDB
                                   dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="Section14Date2Pg3_cal" data-calendar-field="Section14Date2Pg3" alt=""> <br>
                            <input type="text" name="Section14Date3Pg3" id="Section14Date3Pg3" size="8" maxlength="10"
                                   value="${carlos:forHtmlAttribute(page.values['Section14Date3Pg3'])}" @oscar.formDB
                                   dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="Section14Date3Pg3_cal" data-calendar-field="Section14Date3Pg3" alt=""> <br>
                            <input type="text" name="Section14Date4Pg3" id="Section14Date4Pg3" size="8" maxlength="10"
                                   value="${carlos:forHtmlAttribute(page.values['Section14Date4Pg3'])}" @oscar.formDB
                                   dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="Section14Date4Pg3_cal" data-calendar-field="Section14Date4Pg3" alt=""> <br>
                            <input type="text" name="Section14Date5Pg3" id="Section14Date5Pg3" size="8" maxlength="10"
                                   value="${carlos:forHtmlAttribute(page.values['Section14Date5Pg3'])}" @oscar.formDB
                                   dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="Section14Date5Pg3_cal" data-calendar-field="Section14Date5Pg3" alt=""> <br>
                            <input type="text" name="Section14Date6Pg3" id="Section14Date6Pg3" size="8" maxlength="10"
                                   value="${carlos:forHtmlAttribute(page.values['Section14Date6Pg3'])}" @oscar.formDB
                                   dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="Section14Date6Pg3_cal" data-calendar-field="Section14Date6Pg3" alt=""> <br>
                            <input type="text" name="Section14Date7Pg3" id="Section14Date7Pg3" size="8" maxlength="10"
                                   value="${carlos:forHtmlAttribute(page.values['Section14Date7Pg3'])}" @oscar.formDB
                                   dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="Section14Date7Pg3_cal" data-calendar-field="Section14Date7Pg3" alt=""> <br>
                            <input type="text" name="Section14Date8Pg3" id="Section14Date8Pg3" size="8" maxlength="10"
                                   value="${carlos:forHtmlAttribute(page.values['Section14Date8Pg3'])}" @oscar.formDB
                                   dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="Section14Date8Pg3_cal" data-calendar-field="Section14Date8Pg3" alt=""> <br>

                        </td>
                        <td><b><fmt:message key='form.bcnewborn.progressNotes'/></b><br>
                            <input type="text" name="Section14ProgressNotes1Pg3" size="100"
                                   value="${carlos:forHtmlAttribute(page.values['Section14ProgressNotes1Pg3'])}"
                                   @oscar.formDB/><br>
                            <input type="text" name="Section14ProgressNotes2Pg3" size="100"
                                   value="${carlos:forHtmlAttribute(page.values['Section14ProgressNotes2Pg3'])}"
                                   @oscar.formDB/><br>
                            <input type="text" name="Section14ProgressNotes3Pg3" size="100"
                                   value="${carlos:forHtmlAttribute(page.values['Section14ProgressNotes3Pg3'])}"
                                   @oscar.formDB/><br>
                            <input type="text" name="Section14ProgressNotes4Pg3" size="100"
                                   value="${carlos:forHtmlAttribute(page.values['Section14ProgressNotes4Pg3'])}"
                                   @oscar.formDB/><br>
                            <input type="text" name="Section14ProgressNotes5Pg3" size="100"
                                   value="${carlos:forHtmlAttribute(page.values['Section14ProgressNotes5Pg3'])}"
                                   @oscar.formDB/><br>
                            <input type="text" name="Section14ProgressNotes6Pg3" size="100"
                                   value="${carlos:forHtmlAttribute(page.values['Section14ProgressNotes6Pg3'])}"
                                   @oscar.formDB/><br>
                            <input type="text" name="Section14ProgressNotes7Pg3" size="100"
                                   value="${carlos:forHtmlAttribute(page.values['Section14ProgressNotes7Pg3'])}"
                                   @oscar.formDB/><br>
                            <input type="text" name="Section14ProgressNotes8Pg3" size="100"
                                   value="${carlos:forHtmlAttribute(page.values['Section14ProgressNotes8Pg3'])}"
                                   @oscar.formDB/><br>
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
                            <fmt:message key='form.bcnewborn.newbornAge'/>
                            <input type="checkbox"
                                   name="Section1512hPg3" ${page.checked('Section1512hPg3')} @oscar.formDB
                                   dbType="tinyint(1)"/> &#8804;12h
                            <input type="checkbox"
                                   name="Section151314hPg3" ${page.checked('Section151314hPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/> 13-24 h
                            <input type="checkbox"
                                   name="Section152548hPg3" ${page.checked('Section152548hPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/> 25-48 h
                            <input type="checkbox"
                                   name="Section154972hPg3" ${page.checked('Section154972hPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/> 49-72 h
                            <input type="checkbox"
                                   name="Section15GT72Pg3" ${page.checked('Section15GT72Pg3')}
                                   @oscar.formDB dbType="tinyint(1)"/> >72 h <br>
                            <fmt:message key='form.bcnewborn.headCircumference'/>
                            <input type="text" size="4" name="Section15HCPg3"
                                   value="${carlos:forHtmlAttribute(page.values['Section15HCPg3'])}" @oscar.formDB/> cm
                            <fmt:message key='form.bcnewborn.weight'/>
                            <input type="text" size="4" name="Section15WeightPg3"
                                   value="${carlos:forHtmlAttribute(page.values['Section15WeightPg3'])}" @oscar.formDB/> g
                            <fmt:message key='form.bcnewborn.weightLoss'/>
                            <input type="text" size="4" name="Section15WeightLossPg3"
                                   value="${carlos:forHtmlAttribute(page.values['Section15WeightLossPg3'])}" @oscar.formDB/>% <br>

                            <fmt:message key='form.bcnewborn.normalAbnormalComment'/> <br>
                            <fmt:message key='form.bcnewborn.generalAppearance'/>
                            <input type="checkbox"
                                   name="Section15GeneralNormalPg3" ${page.checked('Section15GeneralNormalPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="checkbox"
                                   name="Section15GeneralAbnormalPg3" ${page.checked('Section15GeneralAbnormalPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="text" name="Section15GeneralCommentPg3"
                                   value="${carlos:forHtmlAttribute(page.values['Section15GeneralCommentPg3'])}"
                                   @oscar.formDB/><br>
                            <fmt:message key='form.bcnewborn.skin'/>
                            <input type="checkbox"
                                   name="Section15SkinNormalPg3" ${page.checked('Section15SkinNormalPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="checkbox"
                                   name="Section15SkinAbnormalPg3" ${page.checked('Section15SkinAbnormalPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="text" name="Section15SkinCommentPg3"
                                   value="${carlos:forHtmlAttribute(page.values['Section15SkinCommentPg3'])}" @oscar.formDB/><br>
                            <fmt:message key='form.bcnewborn.head'/>
                            <input type="checkbox"
                                   name="Section15HeadNormalPg3" ${page.checked('Section15HeadNormalPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="checkbox"
                                   name="Section15HeadAbnormalPg3" ${page.checked('Section15HeadAbnormalPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="text" name="Section15HeadCommentPg3"
                                   value="${carlos:forHtmlAttribute(page.values['Section15HeadCommentPg3'])}" @oscar.formDB/><br>
                            <fmt:message key='form.bcnewborn.eent'/>
                            <input type="checkbox"
                                   name="Section15EENTNormalPg3" ${page.checked('Section15EENTNormalPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="checkbox"
                                   name="Section15EENTAbnormalPg3" ${page.checked('Section15EENTAbnormalPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="text" name="Section15EENTCommentPg3"
                                   value="${carlos:forHtmlAttribute(page.values['Section15EENTCommentPg3'])}" @oscar.formDB/><br>
                            <fmt:message key='form.bcnewborn.respiratory'/>
                            <input type="checkbox"
                                   name="Section15RespiratoryNormalPg3" ${page.checked('Section15RespiratoryNormalPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="checkbox"
                                   name="Section15RespiratoryAbnormalPg3" ${page.checked('Section15RespiratoryAbnormalPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="text" name="Section15RespiratoryCommentPg3"
                                   value="${carlos:forHtmlAttribute(page.values['Section15RespiratoryCommentPg3'])}"
                                   @oscar.formDB/><br>
                            <fmt:message key='form.bcnewborn.cvs'/>
                            <input type="checkbox"
                                   name="Section15CVSNormalPg3" ${page.checked('Section15CVSNormalPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="checkbox"
                                   name="Section15CVSAbnormalPg3" ${page.checked('Section15CVSAbnormalPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="text" name="Section15CVSCommentPg3"
                                   value="${carlos:forHtmlAttribute(page.values['Section15CVSCommentPg3'])}" @oscar.formDB/><br>
                            <fmt:message key='form.bcnewborn.abdomen'/>
                            <input type="checkbox"
                                   name="Section15AbdomenNormalPg3" ${page.checked('Section15AbdomenNormalPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="checkbox"
                                   name="Section15AbdomenAbnormalPg3" ${page.checked('Section15AbdomenAbnormalPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="text" name="Section15AbdomenCommentPg3"
                                   value="${carlos:forHtmlAttribute(page.values['Section15AbdomenCommentPg3'])}"
                                   @oscar.formDB/><br>
                            <fmt:message key='form.bcnewborn.umbilicalCord'/>
                            <input type="checkbox"
                                   name="Section15UnbilicalCordNormalPg3" ${page.checked('Section15UnbilicalCordNormalPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="checkbox"
                                   name="Section15UnbilicalCordAbnormalPg3" ${page.checked('Section15UnbilicalCordAbnormalPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="text" name="Section15UnbilicalCordCommentPg3"
                                   value="${carlos:forHtmlAttribute(page.values['Section15UnbilicalCordCommentPg3'])}"
                                   @oscar.formDB/><br>
                            <fmt:message key='form.bcnewborn.genitorectal'/>
                            <input type="checkbox"
                                   name="Section15GenitorectalNormalPg3" ${page.checked('Section15GenitorectalNormalPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="checkbox"
                                   name="Section15GenitorectalAbnormalPg3" ${page.checked('Section15GenitorectalAbnormalPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="text" name="Section15GenitorectalCommentPg3"
                                   value="${carlos:forHtmlAttribute(page.values['Section15GenitorectalCommentPg3'])}"
                                   @oscar.formDB/><br>
                            <fmt:message key='form.bcnewborn.musculoskeletal'/>
                            <input type="checkbox"
                                   name="Section15MusculoskeletalNormalPg3" ${page.checked('Section15MusculoskeletalNormalPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="checkbox"
                                   name="Section15MusculoskeletalAbnormalPg3" ${page.checked('Section15MusculoskeletalAbnormalPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="text" name="Section15MusculoskeletalCommentPg3"
                                   value="${carlos:forHtmlAttribute(page.values['Section15MusculoskeletalCommentPg3'])}"
                                   @oscar.formDB/><br>
                            <fmt:message key='form.bcnewborn.neurological'/>
                            <input type="checkbox"
                                   name="Section15NeurologicalNormalPg3" ${page.checked('Section15NeurologicalNormalPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="checkbox"
                                   name="Section15NeurologicalAbnormalPg3" ${page.checked('Section15NeurologicalAbnormalPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="text" name="Section15NeurologicalCommentPg3"
                                   value="${carlos:forHtmlAttribute(page.values['Section15NeurologicalCommentPg3'])}"
                                   @oscar.formDB/><br>
                            <fmt:message key='form.bcnewborn.examOther'/>
                            <input type="checkbox"
                                   name="Section15OtherNormalPg3" ${page.checked('Section15OtherNormalPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="checkbox"
                                   name="Section15OtherAbnormalPg3" ${page.checked('Section15OtherAbnormalPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/>
                            <input type="text" name="Section15OtherCommentPg3"
                                   value="${carlos:forHtmlAttribute(page.values['Section15OtherCommentPg3'])}" @oscar.formDB/><br>
                        </td>
                    </tr>
                </table>

                <table width="100%" cellpadding="0" cellspacing="0" border="0" summary="Date Sig">
                    <tr>
                        <td><fmt:message key='form.bcnewborn.date'/><br>
                            <input type="text" name="DatePg3" id="DatePg3"
                                   value="${carlos:forHtmlAttribute(page.values['DatePg3'])}" @oscar.formDB dbType="date"/><img src="${pageContext.request.contextPath}/images/cal.gif" id="DatePg3_cal" data-calendar-field="DatePg3" alt=""><br><fmt:message key='ddmmyyyy'/>
                        </td>
                        <td><fmt:message key='form.bcnewborn.signature'/><br><input type="text" name="SIGNATUREPg3" id="SIGNATUREPg3"
                                                value="${carlos:forHtmlAttribute(page.values['SIGNATUREPg3'])}" @oscar.formDB/><br>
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
                            <textarea name="Section16TextPg3" @oscar.formDB
                                      dbType="text"/><carlos:encode value="${page.values['Section16TextPg3']}"/></textarea>
                            <br>
                            <input type="checkbox"
                                   name="Section16ExclusivePg3" ${page.checked('Section16ExclusivePg3')}
                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.exclusiveBreastmilk'/>
                            <input type="checkbox"
                                   name="Section16PartialPg3" ${page.checked('Section16PartialPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.partialBreastmilk'/>
                            <input type="checkbox"
                                   name="Section16SubstitutePg3" ${page.checked('Section16SubstitutePg3')}
                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.breastmilkSubstitute'/> <br>
                            <fmt:message key='form.bcnewborn.comment'/> <input type="text" name="Section16CommentPg3"
                                            value="${carlos:forHtmlAttribute(page.values['Section16CommentPg3'])}" @oscar.formDB/>
                        </td>
                    </tr>
                </table>


                <table width="100%" cellpadding="0" cellspacing="0" border="0" summary="Problems Requiring Follow-up">
                    <tr>
                        <td>
                            <fmt:message key='form.bcnewborn.problemsRequiringFollowup'/>:<br>
                            <textarea name="ProblemsrequiringFollowupPg3"
                                      @oscar.formDB/><carlos:encode value="${page.values['ProblemsrequiringFollowupPg3']}"/></textarea>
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
                            <input type="checkbox"
                                   name="Section17HomePg3" ${page.checked('Section17HomePg3')}
                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.home'/>
                            <input type="checkbox"
                                   name="Section17AdoptionPg3" ${page.checked('Section17AdoptionPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.adoption'/>
                            <input type="checkbox"
                                   name="Section17FosterPg3" ${page.checked('Section17FosterPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.fosterHome'/><br>
                            <input type="checkbox"
                                   name="Section17OtherHospitalPg3" ${page.checked('Section17OtherHospitalPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.otherHospital'/>
                            <input type="text" name="Section17OtherHospitalSpecifyPg3"
                                   value="${carlos:forHtmlAttribute(page.values['Section17OtherHospitalSpecifyPg3'])}"
                                   @oscar.formDB/> &nbsp;<fmt:message key='form.bcnewborn.specify'/>

                        </td>
                    </tr>

                    <tr>
                        <td>
                            <input type="checkbox"
                                   name="Section17OtherPg3" ${page.checked('Section17OtherPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.other'/>
                        </td>
                    </tr>

                </table>


                <table width="100%" cellpadding="0" cellspacing="0" border="0" style="font-size: 12; "
                       summary="Follow-up">
                    <tr>
                        <td>
                            <b>18. <fmt:message key='form.bcnewborn.followUpBy'/></b> <fmt:message key='form.bcnewborn.date'/><br>
                            <input type="checkbox"
                                   name="Section18FamilyPhsicianPg3" ${page.checked('Section18FamilyPhsicianPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.familyPhysician'/><br>
                            <input type="checkbox"
                                   name="Section18MidwifePg3" ${page.checked('Section18MidwifePg3')}
                                   @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.midwife'/><br>
                            <input type="checkbox"
                                   name="Section18PediatricianPg3" ${page.checked('Section18PediatricianPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.pediatrician'/><br>
                            <input type="checkbox"
                                   name="Section18OtherConsultantPg3" ${page.checked('Section18OtherConsultantPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.otherConsultant'/><br>
                            <input type="checkbox"
                                   name="Section18PublicHealthNursePg3" ${page.checked('Section18PublicHealthNursePg3')}
                                   @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.publicHealthNurse'/><br>
                            <input type="checkbox"
                                   name="Section18MinistryforChildernPg3" ${page.checked('Section18MinistryforChildernPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.ministryForChildrenAndFamilyDevelopment'/>
                        </td>
                        <td>
                            <fmt:message key='ddmmyyyy'/><br>
                            <input type="text" name="Section18FamilyPhsicianDatePg3" size="8"
                                   value="${carlos:forHtmlAttribute(page.values['Section18FamilyPhsicianDatePg3'])}"
                                   @oscar.formDB/><br>
                            <input type="text" name="Section18MidwifeDatePg3" size="8"
                                   value="${carlos:forHtmlAttribute(page.values['Section18MidwifeDatePg3'])}" @oscar.formDB/><br>
                            <input type="text" name="Section18PediatricianDatePg3" size="8"
                                   value="${carlos:forHtmlAttribute(page.values['Section18PediatricianDatePg3'])}"
                                   @oscar.formDB/><br>
                            <input type="text" name="Section18OtherConsultantDatePg3" size="8"
                                   value="${carlos:forHtmlAttribute(page.values['Section18OtherConsultantDatePg3'])}"
                                   @oscar.formDB/><br>
                            <input type="text" name="Section18PublicHealthNurseDatePg3" size="8"
                                   value="${carlos:forHtmlAttribute(page.values['Section18PublicHealthNurseDatePg3'])}"
                                   @oscar.formDB/><br>
                            <input type="text" name="Section18MinistryforChildernDatePg3" size="8"
                                   value="${carlos:forHtmlAttribute(page.values['Section18MinistryforChildernDatePg3'])}"
                                   @oscar.formDB/><br>
                        </td>
                    </tr>
                </table>

                <table width="100%" cellpadding="0" cellspacing="0" border="0" style="font-size: 12; " summary="other">
                    <tr>
                        <td>
                            <input type="checkbox"
                                   name="NeonatalDeathPg3" ${page.checked('NeonatalDeathPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.neonatalDeath'/><br>
                            <input type="checkbox"
                                   name="AutopsyConsentedPg3" ${page.checked('AutopsyConsentedPg3')}
                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.autopsyConsented'/>
                        </td>
                    </tr>
                </table>

            </td>
        </tr>

        </table>


    </form>
    
    </body>
</html>
