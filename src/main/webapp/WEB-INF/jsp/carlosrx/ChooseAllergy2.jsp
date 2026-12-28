<%@ page import="io.github.carlos_emr.carlos.carlosrx.CarlosRxAllergyStatus" %>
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
    Displays catalogue and custom allergen choices for the authorised patient. The search action
    supplies the search results. Choosing a match sends its ID, name and type to the reaction form.

    @since 2026-12-26
--%>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName2$ = session.getAttribute("userrole") + "," + session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName2$%>" objectName="_allergy" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_allergy");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver" %><%@ page import="io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.AllergyAtcClass" %>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <script type="text/javascript" src="<%= request.getContextPath() %>/carlosrx/js/rx.js"></script>

        <title><fmt:message key="ChooseAllergy.title"/></title>
        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">

<%-- Rx state is per patient (#3875): expose this request's bean where the page's EL expects it. --%>
<%-- No bean for the request's patient (none named and none open, a patient whose Rx is not open,
     or a malformed/conflicting demographicNo): redirect and stop here, before any scriptlet below
     dereferences the bean (#3908). --%>
<% { RxSessionBean rxResolvedBean = RxRequestedPatientAccess.resolveAuthorised(request, "_allergy", "r"); if (rxResolvedBean != null) { pageContext.setAttribute("RxSessionBean", rxResolvedBean); } else { response.sendRedirect("error.html"); return; } } %>
        <c:if test="${empty pageScope.RxSessionBean}">
            <c:redirect url="error.html"/>
        </c:if>

        <c:if test="${not empty pageScope.RxSessionBean}">
            <c:set var="bean" value="${pageScope.RxSessionBean}" scope="page"/>

            <c:if test="${!bean.valid}">
                <c:redirect url="error.html"/>
            </c:if>
        </c:if>


        <%
            RxSessionBean bean = (RxSessionBean) pageContext.findAttribute("bean");
        %>
        <%-- Tags every Rx request from this page with its patient (per-patient Rx state, #3875). --%>
        <script type="text/javascript" src="<%= request.getContextPath() %>/carlosrx/js/rx-patient-context.js" data-demographic-no="<%= bean == null ? "" : String.valueOf(bean.getDemographicNo()) %>"
                data-chart-context="<carlos:encode value='<%= io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.token(request) %>' context="htmlAttribute"/>"></script>

        <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/carlosrx/styles.css">


        <script type="text/javascript">
            function isEmpty() {
                if (document.RxSearchAllergyForm.searchString.value.length == 0) {
                    alert("Search Field is Empty");
                    document.RxSearchAllergyForm.searchString.focus();
                    return false;
                }
                return true;
            }

            /**
             * Submits an allergy reaction via the hidden #addReactionForm with a dynamic action URL.
             * atc is the ATC class of a class allergen (the shortcuts below, #4576); the search
             * results do not pass it.
             */
            function submitAddReaction(actionUrl, id, type, name, atc) {
                var form = document.getElementById('addReactionForm');
                form.action = actionUrl;
                form.elements['ID'].value = id;
                form.elements['type'].value = type;
                form.elements['name'].value = name;
                form.elements['atc'].value = atc || '';
                form.submit();
            }

            function addCustomAllergy() {
                var name = document.getElementById('searchString').value;
                if (isEmpty() == true) {
                    name = name.toUpperCase();
                    alert(name);
                    submitAddReaction('<%= request.getContextPath() %>/carlosrx/addReaction2', '0', '0', name);
                }
            }

            <%-- The class shortcuts record an ATC class allergen (#4576): type 8 (ATC Class), no DrugRef
                 id and the class code. They used to post fixed DrugRef ids, which name other products
                 in current DrugRef data. --%>
            function addPenicillinAllergy() {
                submitAddReaction('<%= request.getContextPath() %>/carlosrx/addReaction2', '', '8',
                    '<carlos:encode value='<%= AllergyAtcClass.Shortcut.PENICILLINS.allergen() %>' context="javaScript"/>',
                    '<carlos:encode value='<%= AllergyAtcClass.Shortcut.PENICILLINS.atcClass() %>' context="javaScript"/>');
            }

            function addSulfonamideAllergy() {
                submitAddReaction('<%= request.getContextPath() %>/carlosrx/addReaction2', '', '8',
                    '<carlos:encode value='<%= AllergyAtcClass.Shortcut.SULFONAMIDES.allergen() %>' context="javaScript"/>',
                    '<carlos:encode value='<%= AllergyAtcClass.Shortcut.SULFONAMIDES.atcClass() %>' context="javaScript"/>');
            }

            function addCustomNKDA() {
                submitAddReaction('<%= request.getContextPath() %>/carlosrx/addReaction2', '0', '0', 'No Known Drug Allergies');
            }

            function toggleSection(typecode) {
                var imgsrc = document.getElementById(typecode + "_img").src;
                var content = document.getElementById(typecode + "_content");
                if (imgsrc.indexOf('expander') != -1) {
                    document.getElementById(typecode + "_img").src = '<%= request.getContextPath() %>/images/collapser.png';
                    content.style.display = 'block';
                } else {
                    document.getElementById(typecode + "_img").src = '<%= request.getContextPath() %>/images/expander.png';
                    content.style.display = 'none';
                }

            }
        </script>
    </head>
    <body>
    <form id="addReactionForm" method="post" action="<%= request.getContextPath() %>/carlosrx/addReaction" style="display:none">
        <input type="hidden" name="ID" value=""/>
        <input type="hidden" name="type" value=""/>
        <input type="hidden" name="name" value=""/>
        <input type="hidden" name="atc" value=""/>
        <%-- form.submit() skips the submit listener, so the patient is carried explicitly (#3875). --%>
        <input type="hidden" name="demographicNo" value="<%= bean == null ? "" : String.valueOf(bean.getDemographicNo()) %>"/>
    </form>

    <table role="presentation"
           style="height: 100%; border-collapse: collapse"
           id="AutoNumber1" class="rx-layout">
        <%@ include file="TopLinks.jsp"%><!-- Row One included here-->
        <tr>
            <%@ include file="SideLinksNoEditFavorites2.jsp"%>
            <td style="width: 100%; height: 100%; border-left: 2px solid #A9A9A9;">
                <table role="presentation"
                       style="height: 100%; border-collapse: collapse" class="rx-layout">
                    <tr>
                        <td style="width: 0%">
                            <div class="DivCCBreadCrumbs"><a href="<%= request.getContextPath() %>/carlosrx/searchDrug?demographicNo=${bean.demographicNo}"> <fmt:message key="SearchDrug.title"/></a>&nbsp;&gt;&nbsp; <a
                                    href="<%= request.getContextPath() %>/carlosrx/allergies?demographicNo=<carlos:encode value='<%= String.valueOf(bean.getDemographicNo()) %>' context="uriComponent"/>"> <fmt:message key="EditAllergies.title"/></a>&nbsp;&gt;&nbsp; <b><fmt:message key="ChooseAllergy.title"/></b></div>
                        </td>
                    </tr>
                    <!----Start new rows here-->
                    <tr>
                        <td>
                            <div class="DivContentTitle"><fmt:message key="ChooseAllergy.title"/></div>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <div class="DivContentSectionHead"><fmt:message key="ChooseAllergy.section1Title"/></div>
                        </td>
                    </tr>
                    <tr>
                        <td><form id="RxSearchAllergyForm" name="RxSearchAllergyForm" action="${pageContext.request.contextPath}/carlosrx/searchAllergy2" method="post"
                                       focus="searchString" onsubmit="return isEmpty()">
                            <table role="presentation">
                                <tr>
                                    <td><label for="searchString">Search:</label></td>
                                    <td><input type="text" name="searchString" size="16" id="searchString"
                                                   maxlength="16"/></td>
                                </tr>
                                <tr>
                                    <td><input type="submit" name="submit" value="Search" class="ControlPushButton"/></td>
                                    <td><input type=button class="ControlPushButton"
                                               onclick="javascript:document.forms.RxSearchAllergyForm.searchString.value='';document.forms.RxSearchAllergyForm.searchString.focus();"
                                               value="Reset"/>
                                        <input type=button class="ControlPushButton"
                                               onclick="javascript:addCustomAllergy();" value="Custom Allergy"/>
                                        <input type=button class="ControlPushButton"
                                               onclick="javascript:addCustomNKDA();" value="NKDA"
                                               <%= rxSidebarComplete && CarlosRxAllergyStatus.from(allergies).canRecordNkda(null) ? "" : "disabled" %>/>
                                        <input type=button class="ControlPushButton"
                                               onclick="javascript:addPenicillinAllergy();" value="Penicillin"/>
                                        <input type=button class="ControlPushButton"
                                               onclick="javascript:addSulfonamideAllergy();" value="Sulfa"/>
                                    </td>
                                </tr>
                            </table>
                            &nbsp;
                            <table role="presentation" class="rx-padded" style="background-color: #F5F5F5">
                                <tr>
                                    <td colspan=4>Search the following categories: <i>(Listed
                                        general to specific)</i></td>
                                </tr>
                                <tr>
                                    <td><label><input type="checkbox" name="type4"/> Drug Classes</label></td>
                                    <td><label><input type="checkbox" name="type3"/> Ingredients</label></td>
                                    <td><label><input type="checkbox" name="type2"/> Generic Names</label></td>
                                    <td><label><input type="checkbox" name="type1"/> Brand Names</label></td>
                                </tr>
                                <tr>
                                    <td colspan=4>
                                        <script language=javascript>
                                            function typeSelect() {
                                                var frm = document.forms.RxSearchAllergyForm;

                                                frm.type1.checked = true;
                                                frm.type2.checked = true;
                                                frm.type3.checked = true;
                                                frm.type4.checked = true;

                                            }

                                            function typeClear() {
                                                var frm = document.forms.RxSearchAllergyForm;

                                                frm.type1.checked = false;
                                                frm.type2.checked = false;
                                                frm.type3.checked = false;
                                                frm.type4.checked = false;

                                            }
                                        </script>
                                        <input type=button
                                               class="ControlPushButton" onclick="javascript:typeSelect();"
                                               value="Select All"/> <input type=button
                                                                           class="ControlPushButton"
                                                                           onclick="javascript:typeClear();"
                                                                           value="Clear All"/></td>
                                </tr>
                            </table>
                        </form></td>
                    </tr>
                    <tr>
                        <td id="searchResultsContainer">
                            <table role="presentation">
                                <tr>
                                    <td>
                                        <div class="DivContentSectionHead"><fmt:message key="ChooseAllergy.section2Title"/></div>
                                    </td>
                                </tr>
                                <tr>
                                    <td>
                                        <%
                                            int newSection = 0;
                                        %>
                                        <%-- The class links beside a brand name read the classes the search action publishes as
                                             the request attribute drugClasses. They were read from a scriptlet variable, which EL
                                             cannot see, so no class link ever appeared (#6915). --%>
                                        <div class="LeftMargin">
                                            <c:choose>
                                                <c:when test="${requestScope.allergySearchUnavailable}">
                                                    <div role="alert"><fmt:message key="rx.allergyDialog.msgSearchUnavailable"/></div>
                                                </c:when>
                                                <c:when test="${empty allergies}">
                                                    Search returned no results. Revise your search and try again.
                                                </c:when>
                                                <c:otherwise>
                                                    <c:if test="${requestScope.allergyClassesUnavailable}">
                                                        <div role="alert"><fmt:message key="ChooseAllergy.classesUnavailable"/></div>
                                                    </c:if>
                                                    <c:set var="flatResults" value="${oscarProperties.getProperty('allergies.flat_results', 'false') == 'true'}" />

                                                    <!-- 判断是否为平铺结果显示 -->
                                                    <c:if test="${flatResults}">
                                                        <c:forEach var="allergy" items="${flatMap}">
                                                            <button type="button" class="rx-link" data-id="${carlos:forHtmlAttribute(allergy.value.drugrefId)}" data-type="${carlos:forHtmlAttribute(allergy.value.typeCode)}" data-desc="${carlos:forHtmlAttribute(allergy.value.description)}" onclick="submitAddReaction('<%= request.getContextPath() %>/carlosrx/addReaction', this.dataset.id, this.dataset.type, this.dataset.desc)">
                                                                    ${carlos:forHtmlContent(allergy.value.description)}
                                                            </button>

                                                            <!-- 显示药物分类 -->
                                                            <c:forEach var="drugClass" items="${drugClasses[allergy.value.drugrefId]}">
                                                                &nbsp;&nbsp;&nbsp;
                                                                <button type="button" class="rx-link" style="color: orange" data-id="${carlos:forHtmlAttribute(drugClass[0])}" data-type="10" data-desc="${carlos:forHtmlAttribute(drugClass[1])}" onclick="submitAddReaction('<%= request.getContextPath() %>/carlosrx/addReaction', this.dataset.id, this.dataset.type, this.dataset.desc)">
                                                                        <carlos:encode value="${drugClass[1]}" context="html"/>
                                                                </button>
                                                            </c:forEach>
                                                            <br/>
                                                        </c:forEach>
                                                    </c:if>

                                                    <!-- 分层显示不同类型过敏分类 -->
                                                    <c:if test="${!flatResults}">
                                                        <c:forEach var="type" items="${['8', '10', '13', '11', '12', '14']}">
                                                            <c:if test="${not empty allergyResults[type]}">
                                                                <div class="DivContentSectionHead">
                                                                    <button type="button" class="rx-link" onclick="toggleSection('${type}');return false;">
                                                                        <img border="0" alt="Toggle section" id="${type}_img" src="<%= request.getContextPath() %>/images/${type == 8 || type == 10 || type == 13 || type == 14 ? 'collapser' : 'expander'}.png"/>
                                                                    </button>
                                                                        ${type == 8 ? 'ATC Class' : type == 10 ? 'AHFS Class' : type == 13 ? 'Brand Name' : type == 11 ? 'Generic Name' : type == 12 ? 'Compound' : 'Ingredient'}
                                                                </div>

                                                                <div id="${type}_content" style="display: ${type == 11 || type == 12 ? 'none' : 'block'}">
                                                                    <c:forEach var="allergy" items="${allergyResults[type]}">
                                                                        <button type="button" class="rx-link" data-id="${carlos:forHtmlAttribute(allergy.drugrefId)}" data-type="${carlos:forHtmlAttribute(allergy.typeCode)}" data-desc="${carlos:forHtmlAttribute(allergy.description)}" onclick="submitAddReaction('<%= request.getContextPath() %>/carlosrx/addReaction', this.dataset.id, this.dataset.type, this.dataset.desc)">
                                                                                ${carlos:forHtmlContent(allergy.description)}
                                                                        </button>

                                                                        <!-- 显示药物分类 -->
                                                                        <c:forEach var="drugClass" items="${drugClasses[allergy.drugrefId]}">
                                                                            &nbsp;&nbsp;&nbsp;
                                                                            <button type="button" class="rx-link" style="color: orange" data-id="${carlos:forHtmlAttribute(drugClass[0])}" data-type="10" data-desc="${carlos:forHtmlAttribute(drugClass[1])}" onclick="submitAddReaction('<%= request.getContextPath() %>/carlosrx/addReaction', this.dataset.id, this.dataset.type, this.dataset.desc)">
                                                                                    <carlos:encode value="${drugClass[1]}" context="html"/>
                                                                            </button>
                                                                        </c:forEach>
                                                                        <br/>
                                                                    </c:forEach>
                                                                </div>
                                                            </c:if>
                                                        </c:forEach>
                                                    </c:if>
                                                </c:otherwise>
                                            </c:choose>
                                        </div>

                                        <a class="ControlPushButton"
                                           href="${pageContext.request.contextPath}/carlosrx/allergies?demographicNo=${bean.demographicNo}">Back to View Allergies</a></td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                    <!----End new rows here-->
                    <tr style="height: 100%">
                        <td></td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td
                style="height: 0%; border-bottom: 2px solid #A9A9A9; border-top: 2px solid #A9A9A9;"></td>
            <td
                style="height: 0%; border-bottom: 2px solid #A9A9A9; border-top: 2px solid #A9A9A9;"></td>
        </tr>
        <tr>
            <td colspan="2" style="width: 100%; height: 0%">&nbsp;</td>
        </tr>
        <tr>
            <td style="width: 100%; height: 0%; background-color: #DCDCDC; padding: 5px"
                colspan="2"></td>
        </tr>
    </table>

    </body>


<%--							if(allergyResults.get(11).size()>0) {--%>
<%--								%><div class="DivContentSectionHead"><a href="javascript:void(0)" onclick="toggleSection('11');return false;"><img border="0" id="11_img" src="../images/expander.png"/></a>Generic Name</div><%--%>
<%--								%><div id="11_content"><%--%>
<%--								for(Allergy allergy:allergyResults.get(11)) {--%>
<%--									%>--%>
<%--									<a href="addReaction?ID=<%= allergy.getDrugrefId() %>&name=<%=java.net.URLEncoder.encode(allergy.getDescription())%>&type=<%=allergy.getTypeCode()%>"><%=allergy.getDescription() %></a>--%>
<%--									<br/>--%>
<%--									<%--%>
<%--								}--%>
<%--								%></div><%--%>
<%--							}--%>

<%--							if(allergyResults.get(12).size()>0) {--%>
<%--								%><div class="DivContentSectionHead"><a href="javascript:void(0)" onclick="toggleSection('12');return false;"><img border="0" id="12_img" src="../images/expander.png"/></a>Compound</div><%--%>
<%--								%><div id="12_content" style="display:none"><%--%>
<%--								for(Allergy allergy:allergyResults.get(12)) {--%>
<%--									%>--%>
<%--									<a href="addReaction?ID=<%= allergy.getDrugrefId() %>&name=<%=java.net.URLEncoder.encode(allergy.getDescription())%>&type=<%=allergy.getTypeCode()%>"><%=allergy.getDescription() %></a>--%>
<%--									<br/>--%>
<%--									<%--%>
<%--								}--%>
<%--								%></div><%--%>
<%--							}--%>


<%--							if(allergyResults.get(14).size()>0) {--%>
<%--								%><div class="DivContentSectionHead"><a href="javascript:void(0)" onclick="toggleSection('14');return false;"><img border="0" id="14_img" src="../images/collapser.png"/></a>Ingredient</div><%--%>
<%--								%><div id="14_content"><%--%>
<%--								for(Allergy allergy:allergyResults.get(14)) {--%>
<%--									%>--%>
<%--									<a href="addReaction?ID=<%= allergy.getDrugrefId() %>&name=<%=java.net.URLEncoder.encode(allergy.getDescription())%>&type=<%=allergy.getTypeCode()%>"><%=allergy.getDescription() %></a>--%>
<%--									<br/>--%>
<%--									<%--%>
<%--								}--%>
<%--								%></div><%--%>
<%--							}--%>
<%--						%>--%>

<%--						<% } %>--%>
<%--					</logic:present>--%>
<%--				</div>--%>

<%--				<%--%>
<%--                        String sBack="/carlosrx/allergies";--%>
<%--                      %> <input type=button class="ControlPushButton"--%>
<%--					onclick="javascript:window.location.href='<%=sBack%>';"--%>
<%--					value="Back to View Allergies" /></td>--%>
<%--			</tr>--%>
<%--			</table>--%>
<%--			</td>--%>
<%--			</tr>--%>
<%--			<!----End new rows here-->--%>
<%--			<tr height="100%">--%>
<%--				<td></td>--%>
<%--			</tr>--%>
<%--		</table>--%>
<%--		</td>--%>
<%--	</tr>--%>
<%--	<tr>--%>
<%--		<td height="0%"--%>
<%--			style="border-bottom: 2px solid #A9A9A9; border-top: 2px solid #A9A9A9;"></td>--%>
<%--		<td height="0%"--%>
<%--			style="border-bottom: 2px solid #A9A9A9; border-top: 2px solid #A9A9A9;"></td>--%>
<%--	</tr>--%>
<%--	<tr>--%>
<%--		<td width="100%" height="0%" colspan="2">&nbsp;</td>--%>
<%--	</tr>--%>
<%--	<tr>--%>
<%--		<td width="100%" height="0%" style="padding: 5" bgcolor="#DCDCDC"--%>
<%--			colspan="2"></td>--%>
<%--	</tr>--%>
<%--</table>--%>

<%--</body>--%>

<%--</html:html>--%>

</html>
