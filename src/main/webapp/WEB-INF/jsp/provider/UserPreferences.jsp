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

<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ include file="/taglibs.jsp" %>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ page import="java.util.Map" %>
<%@ page import="io.github.carlos_emr.carlos.provider.web.UserPreferenceFieldComposer" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.UserProperty" %>
<c:set var="ctx" value="${pageContext.request.contextPath}" scope="request"/>
<%
    @SuppressWarnings("unchecked")
    Map<String, String> prefs = (Map<String, String>) request.getAttribute("prefs");
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    UserPreferenceFieldComposer preferenceFields = SpringUtils.getBean(UserPreferenceFieldComposer.class);
%>

<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <title><fmt:message key="provider.pref.title"/></title>
    <script src="${carlos:forHtmlAttribute(ctx)}/js/checkPassword.js.jsp"></script>
    <script src="${carlos:forHtmlAttribute(ctx)}/library/jquery/jquery-3.7.1.min.js"></script>
    <script type="text/javascript" src="<%= request.getContextPath() %>/share/javascript/carlos-colour-picker.js"></script>
    <script>
        jQuery(document).ready(function () {
            //jQuery("#general").hide();
            jQuery("#scheduling").hide();
            jQuery("#encounter").hide();
            jQuery("#rx").hide();
            jQuery("#consultation").hide();
            jQuery("#caisi").hide();
            jQuery("#billing").hide();

            jQuery('.head').click(function (e) {
                e.preventDefault();
                jQuery(".pref_pane").each(function () {
                    jQuery(this).hide();
                })
                jQuery("#" + jQuery(this).attr('pane')).show();
            });

            CarlosColourPicker.bind({
                swatch: document.getElementById('colourSwatch'),
                field: document.forms[0].elements['pref.colour'],
                preview: document.getElementById('cdisp'),
                fallbackSwatch: '#ffffff',
                fallbackPreview: ''
            });
        });
    </script>

    <script type="text/javascript">
        var remote = null;
        var awnd = null;

        function rs(n, u, w, h, x) {
            args = "width=" + w + ",height=" + h + ",resizable=yes,scrollbars=yes,status=0,top=60,left=30";
            remote = window.open(u, n, args);
        }

        function dxScriptAttach(name2) {
            var ff = eval("document.forms[0].elements['pref.<%=UserProperty.DEFAULT_DX_CODE%>']");
            var f0 = ff.value;
            var f1 = escape("document.forms[0].elements[\'pref.<%=UserProperty.DEFAULT_DX_CODE%>\'].value");
            awnd = rs('att', '<%= request.getContextPath() %>/billing/CA/ON/ViewBillingDigSearch?name=' + f0 + '&search=&name2=' + f1, 600, 600, 1);
            awnd.focus();
        }
    </script>

    <script>
        function validateForm() {
            var form = document.getElementById("preferenceForm");

            if (jQuery("input[name='current_password']").val().length > 0) {
                if (jQuery("input[name='new_password']").val().length == 0) {
                    alert('Please enter a new password');
                    jQuery("input[name='new_password']").focus();
                    return false;
                }
                //validate password to policy
                if (!validatePassword(jQuery("input[name='new_password']").val())) {
                    jQuery("input[name='new_password']").focus();
                    return false;
                }
                //check that new_password and confirm_password match
                if (!(jQuery("input[name='new_password']").val() == jQuery("input[name='confirm_password']").val())) {
                    alert('Passwords do not match')
                    jQuery("input[name='confirm_password']").focus();
                    return false;
                }
            }
            return true;
        }
    </script>

    <style type="text/css">
        .preferenceTable td {
            border: solid white 2px;
        }

        .preferenceLabel {
            text-align: right;
            width: 25%;
            padding-right: 8px;
            font-size: 13px;
            font-weight: bold;
            vertical-align: top;
        }

        .preferenceUnits {
            font-size: 9px;
            font-weight: normal;
        }

        .preferenceValue {
            font-size: 12px;
        }

        .head {
            font-weight: bold;
        }
    </style>
</head>

<body style="font-family:sans-serif;margin:0px 5px 0px 5px">
    <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>
<c:if test="${not empty preferenceValidationError}">
    <div role="alert" class="error">${carlos:forHtmlContent(preferenceValidationError)}</div>
</c:if>
<form id="preferenceForm" action="<%=request.getContextPath()%>/provider/UserPreference" method="post"
      onSubmit="return validateForm();">
    <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
    <input type="hidden" name="method" value="saveGeneral"/>
    <div style="background-color:#CCCCFF;text-align:center;font-weight:bold;">
        <fmt:message key="provider.pref.title"/>
        <span style="float:right;clear:right;text-align:right;font-weight:normal;font-size:10pt;margin-right:4px">
			<%=io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlContent(loggedInInfo.getLoggedInProvider().getFormattedName())%>
			</span>
    </div>
    <br/>

    <!-- TOC -->
    <div style="float:left;clear:left;width:20%;border:3px solid #EEEEFF;height:inherit;text-align:left;font-weight:normal;overflow:auto">
        <div id="accordion">
            <h3 class="head" pane="general"><a href="#"><fmt:message key="provider.pref.section.general"/></a></h3>
            <h3 class="head" pane="scheduling"><a href="#"><fmt:message key="provider.pref.section.scheduling"/></a>
            </h3>
            <h3 class="head" pane="billing"><a href="#"><fmt:message key="provider.pref.section.billing"/></a></h3>
            <h3 class="head" pane="encounter"><a href="#"><fmt:message key="provider.pref.section.encounter"/></a></h3>
            <h3 class="head" pane="rx"><a href="#"><fmt:message key="provider.pref.section.rx"/></a></h3>
            <h3 class="head" pane="consultation"><a href="#"><fmt:message key="provider.pref.section.consultation"/></a></h3>
            <h3 class="head" pane="caisi"><a href="#"><fmt:message key="provider.pref.section.caisi"/></a></h3>
        </div>
    </div>


    <div style="float:right;clear:right;width:78%;border:3px solid #EEEEEE;background-color:#EEEEFF">


        <div id="general" class="pref_pane">
            <h3 style="text-align:center"><fmt:message key="provider.pref.section.general"/></h3>
            <!-- change password -->
            <br/><br/>
            <div style="float:left;clear:left;width:48%">
                <table border="0">
                    <tr>
                        <td colspan="2"><b><fmt:message key="provider.pref.changepw.title"/></b></td>
                    </tr>
                    <tr>
                        <td nowrap="nowrap"><fmt:message key="provider.pref.changepw.current"/>:</td>
                        <td><input type="password" name="current_password" size="12"/></td>
                    </tr>
                    <tr>
                        <td nowrap="nowrap"><fmt:message key="provider.pref.changepw.new"/>:</td>
                        <td><input name="new_password" type="password" size="12"/></td>
                    </tr>
                    <tr>
                        <td nowrap="nowrap"><fmt:message key="provider.pref.changepw.confirm"/>:</td>
                        <td><input name="confirm_password" type="password" size="12"/></td>
                    </tr>
                    <tr style="height:20px">
                        <td colspan="2"></td>
                    </tr>
                    <tr>
                        <td><label for="providerPreferenceFax"><fmt:message key="provider.pref.general.fax"/></label>:</td>
                        <td><input data-carlos-phone="fax" type="text" id="providerPreferenceFax"
                                   size="25" <%=UserPreferenceFieldComposer.getTextData(prefs, "pref." + UserProperty.FAX)%>/>
                        </td>
                    </tr>
                    <tr style="height:20px">
                        <td colspan="2"></td>
                    </tr>
                    <tr>
                        <td><fmt:message key="provider.pref.general.signature"/>:</td>
                        <td><input type="text"
                                   size="45" <%=UserPreferenceFieldComposer.getTextData(prefs, "pref." + UserProperty.SIGNATURE)%>/>
                        </td>
                    </tr>
                </table>
                <br/><br/>
                <input type="submit" value="<fmt:message key="provider.pref.btnSave"/>"/>
            </div>
            <div style="float:right;clear:right;width:48%">
                <table border="0" cellspacing="2" cellpadding="2">

                    <tr>
                        <td><label for="colourSwatch"><fmt:message key="provider.pref.general.colour"/></label>:</td>
                        <td>
                            <input type="hidden" <%=UserPreferenceFieldComposer.getTextData(prefs, "pref." + UserProperty.COLOUR)%> />
                            <span id='cdisp' style='display: inline-block; width: 3em; border: 1px solid #999;'>&nbsp;</span>
                            <input type="color" id="colourSwatch" aria-label="<fmt:message key="provider.pref.general.colour"/>"/>
                        </td>
                    </tr>
                    <tr>
                        <td><fmt:message key="provider.pref.general.sex"/>:</td>
                        <td>
                            <%=preferenceFields.getSelect(prefs, "pref." + UserProperty.SEX) %>
                        </td>
                    </tr>
                    <tr>
                        <td><fmt:message key="provider.pref.general.hc_type"/>:</td>
                        <td>
                            <%=preferenceFields.getSelect(prefs, "pref." + UserProperty.HC_TYPE) %>
                        </td>
                    </tr>
                    <tr>
                        <td><fmt:message key="provider.pref.general.workload"/>:</td>
                        <td>
                            <%=preferenceFields.getSelect(prefs, "pref." + UserProperty.WORKLOAD_MANAGEMENT) %>
                        </td>
                    </tr>
                </table>
            </div>    <!-- right general -->
        </div>    <!-- general -->


        <div id="scheduling" class="pref_pane">
            <h3 style="text-align:center"><fmt:message key="provider.pref.scheduling.title"/></h3>
            <!-- change password -->
            <br/><br/>
            <table border="0">
                <tr>
                    <td nowrap="nowrap"><fmt:message key="provider.pref.scheduling.start_hour"/>:</td>
                    <td><%=preferenceFields.getSelect(prefs, "pref." + UserProperty.SCHEDULE_START_HOUR) %>
                    </td>
                </tr>
                <tr>
                    <td nowrap="nowrap"><fmt:message key="provider.pref.scheduling.end_hour"/>:</td>
                    <td><%=preferenceFields.getSelect(prefs, "pref." + UserProperty.SCHEDULE_END_HOUR) %>
                    </td>
                </tr>
                <tr>
                    <td nowrap="nowrap"><fmt:message key="provider.pref.scheduling.period"/>:</td>
                    <td><%=preferenceFields.getSelect(prefs, "pref." + UserProperty.SCHEDULE_PERIOD) %>
                    </td>
                </tr>
                <tr style="height:20px">
                    <td colspan="2"></td>
                </tr>
                <tr>
                    <td><fmt:message key="provider.pref.scheduling.group_no"/>:</td>
                    <td>
                        <%=preferenceFields.getSelect(prefs, "pref." + UserProperty.MYGROUP_NO) %>&nbsp;
                        <input type="button" value="<fmt:message key="provider.pref.scheduling.group_no.btn"/>"/>
                    </td>
                </tr>
            </table>
            <br/><br/>
            <input type="submit" value="<fmt:message key="provider.pref.btnSave"/>"/>
        </div>    <!-- scheduling -->

        <div id="billing" class="pref_pane">
            <h3 style="text-align:center"><fmt:message key="provider.pref.billing.title"/></h3>
            <br/><br/>
            <table border="0">
                <tr>
                    <td><fmt:message key="provider.pref.billing.diag_code"/>:</td>
                    <td>
                        <input type="text" size="5" maxlength="5" name="pref.<%=UserProperty.DEFAULT_DX_CODE%>"
                               ondblClick="dxScriptAttach('dxCode')" value=""/>
                        <a href=# onclick="dxScriptAttach('dxCode');"><fmt:message key="provider.pref.billing.search"/></a>
                    </td>
                </tr>

                <oscar:oscarPropertiesCheck property="billregion" value="BC">
                    <tr>
                        <td nowrap="nowrap"><fmt:message key="provider.pref.billing.bc.referral_type"/>:</td>
                        <td>
                            <%=preferenceFields.getSelect(prefs, "pref." + UserProperty.DEFAULT_REFERRAL_TYPE) %>
                        </td>
                    </tr>
                    <tr>
                        <td nowrap="nowrap"><fmt:message key="provider.pref.billing.bc.payee"/>:</td>
                        <td>
                            <%=preferenceFields.getSelect(prefs, "pref." + UserProperty.DEFAULT_PAYEE) %>
                        </td>
                    </tr>
                </oscar:oscarPropertiesCheck>
                <oscar:oscarPropertiesCheck property="billregion" value="ON">
                    <tr>
                        <td nowrap="nowrap"><fmt:message key="provider.pref.billing.on.form"/>:</td>
                        <td>
                            <%=preferenceFields.getSelect(prefs, "pref." + UserProperty.DEFAULT_BILLING_FORM) %>
                        </td>
                    </tr>
                </oscar:oscarPropertiesCheck>
            </table>
            <br/><br/>
            <input type="submit" value="<fmt:message key="provider.pref.btnSave"/>"/>
        </div>    <!-- billing -->


        <div id="encounter" class="pref_pane">
            <h3 style="text-align:center"><fmt:message key="provider.pref.encounter.title"/></h3>
            <br/><br/>
            <table border="0">
                <tr>
                    <td nowrap="nowrap"><fmt:message key="provider.pref.encounter.cme_ui"/>:</td>
                    <td>
                        <%=preferenceFields.getSelect(prefs, "pref." + UserProperty.NEW_CME) %>
                    </td>
                </tr>
                <tr>
                    <td nowrap="nowrap"><fmt:message key="provider.pref.encounter.stale_date"/>:</td>
                    <td>
                        <%=preferenceFields.getSelect(prefs, "pref." + UserProperty.STALE_NOTEDATE) %> (months)
                    </td>
                </tr>
                <tr>
                    <td>F<fmt:message key="provider.pref.encounter.eform_group"/>:</td>
                    <td>
                        <%=preferenceFields.getSelect(prefs, "pref." + UserProperty.EFORM_FAVOURITE_GROUP) %>
                    </td>
                </tr>

                <tr>
                    <td><fmt:message key="provider.pref.encounter.form_length"/>:</td>
                    <td>
                        <input type="text"
                               size="5" <%=UserPreferenceFieldComposer.getTextData(prefs, "pref." + UserProperty.ENCOUNTER_FORM_LENGTH)%> />
                    </td>
                </tr>

                <tr style="height:20px">
                    <td colspan="2"></td>
                </tr>

                <tr>
                    <td valign="top"><fmt:message key="provider.pref.encounter.forms"/></td>
                    <td>

                        <div style="height: 10em; border: 1px solid grey; overflow: auto; width: 25em;">
                            <%=preferenceFields.getEncounterFormHTML(prefs, "pref." + UserProperty.ENCOUNTER_FORM_NAME)%>
                        </div>


                    </td>
                </tr>

                <tr>
                    <td><fmt:message key="provider.pref.encounter.eforms"/></td>
                    <td>

                        <div style="height: 10em; border: 1px solid grey; overflow: auto; width: 25em;">
                            <%=preferenceFields.getEformHTML(prefs, "pref." + UserProperty.EFORM_NAME)%>
                        </div>


                    </td>
                </tr>
            </table>
            <br/><br/>
            <input type="submit" value="<fmt:message key="provider.pref.btnSave"/>"/>

        </div>    <!-- encounter -->


        <div id="rx" class="pref_pane">
            <h3 style="text-align:center"><fmt:message key="provider.pref.rx.title"/></h3>
            <br/><br/>
            <table border="0">
                <tr>
                    <td nowrap="nowrap"><fmt:message key="provider.pref.rx.qr"/>:</td>
                    <td><%=preferenceFields.getSelect(prefs, "pref." + UserProperty.RX_SHOW_QR_CODE) %>
                    </td>
                </tr>
                <tr>
                    <td nowrap="nowrap"><fmt:message key="provider.pref.rx.page_size"/>:</td>
                    <td><%=preferenceFields.getSelect(prefs, "pref." + UserProperty.RX_PAGE_SIZE) %>
                    </td>
                </tr>
                <tr>
                    <td nowrap="nowrap"><fmt:message key="provider.pref.rx.dob"/>:</td>
                    <td><%=preferenceFields.getSelect(prefs, "pref." + UserProperty.RX_SHOW_PATIENT_DOB) %>
                    </td>
                </tr>
                <tr>
                    <td nowrap="nowrap"><fmt:message key="provider.pref.rx.quantity"/>:</td>
                    <td><input type="text"
                               size="20" <%=UserPreferenceFieldComposer.getTextData(prefs, "pref." + UserProperty.RX_DEFAULT_QUANTITY)%>/>
                    </td>
                </tr>
                <tr style="height:20px">
                    <td colspan="2"></td>
                </tr>
            </table>
            <br/><br/>
            <input type="submit" value="<fmt:message key="provider.pref.btnSave"/>"/>
        </div>    <!-- prescript -->


        <div id="consultation" class="pref_pane">
            <h3 style="text-align:center"><fmt:message key="provider.pref.consult.title"/></h3>
            <br/><br/>
            <table border="0">
                <tr>
                    <td nowrap="nowrap"><fmt:message key="provider.pref.consult.cutoff"/>:</td>
                    <td><input type="text"
                               size="20" <%=UserPreferenceFieldComposer.getTextData(prefs, "pref." + UserProperty.CONSULTATION_TIME_PERIOD_WARNING)%>/>
                    </td>
                </tr>
                <tr>
                    <td nowrap="nowrap"><fmt:message key="provider.pref.consult.team"/>:</td>
                    <td><%=preferenceFields.getSelect(prefs, "pref." + UserProperty.CONSULTATION_TEAM_WARNING)%>
                    </td>
                </tr>
                <tr>
                    <td nowrap="nowrap"><fmt:message key="provider.pref.consult.paste"/>:</td>
                    <td><%=preferenceFields.getSelect(prefs, "pref." + UserProperty.CONSULTATION_REQ_PASTE_FMT)%>
                    </td>
                </tr>
                <tr style="height:20px">
                    <td colspan="2"></td>
                </tr>
            </table>
            <br/><br/>
            <input type="submit" value="<fmt:message key="provider.pref.btnSave"/>"/>
        </div>    <!-- consultations -->



        <div id="caisi" class="pref_pane">
            <h3 style="text-align:center"><fmt:message key="provider.pref.caisi.title"/></h3>
            <br/><br/>
            <table border="0">
                <tr>
                    <td nowrap="nowrap"><fmt:message key="provider.pref.caisi.tickler_warning"/>:</td>
                    <td><%=preferenceFields.getSelect(prefs, "pref." + UserProperty.NEW_TICKLER_WARNING_WINDOW)%>
                    </td>
                </tr>
                <tr>
                    <td nowrap="nowrap"><fmt:message key="provider.pref.caisi.pmm"/>:</td>
                    <td><%=preferenceFields.getSelect(prefs, "pref." + UserProperty.CAISI_DEFAULT_PMM)%>
                    </td>
                </tr>
                <tr>
                    <td nowrap="nowrap"><fmt:message key="provider.pref.caisi.prev_billing"/>:</td>
                    <td><%=preferenceFields.getSelect(prefs, "pref." + UserProperty.CAISI_PREV_BILLING)%>
                    </td>
                </tr>
                <tr style="height:20px">
                    <td colspan="2"></td>
                </tr>
            </table>
            <br/><br/>
            <input type="submit" value="<fmt:message key="provider.pref.btnSave"/>"/>
        </div>    <!-- caisi -->


    </div> <!-- right of TOC -->


</form>
</body>

</html>
