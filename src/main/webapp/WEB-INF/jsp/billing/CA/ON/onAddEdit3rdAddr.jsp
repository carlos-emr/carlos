<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.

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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  Purpose: Supports onAddEdit3rdAddr in the Ontario billing workflow.
  Expected request model data includes: addrModel.
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/billing/CA/ON/onAddEdit3rdAddr.js" defer="defer"/>
        <title>Add/Edit Service Code</title>
        <carlos:stylesheet href="/billing/CA/ON/billingON.css"/>
        <carlos:stylesheet href="/web.css"/>
        <fmt:message key="billing.billingOnFavourite.msgConfirmSave" var="confirmSaveMessage"/>
    </head>
    <body bgcolor="ivory" topmargin="0" leftmargin="0"
          rightmargin="0">
        <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>
    <center>
        <table BORDER="1" CELLPADDING="0" CELLSPACING="0" WIDTH="100%">
            <tr class="myDarkGreen">
                <th><font color="white"><carlos:encode value="${addrModel.message}" context="html"/></font></th>
            </tr>
        </table>
    </center>

    <table BORDER="0" CELLPADDING="0" CELLSPACING="0" WIDTH="100%"
           class="myYellow">
        <form method="post" name="baseur0" action="${pageContext.request.contextPath}/billing/CA/ON/OnAddEdit3rdAddrSearch">

            <tr>
                <td align="right" width="50%"><select name="company_name"
                                                      id="company_name">
                    <option selected="selected" value="">- choose one -</option>
                    <c:forEach var="propT" items="${addrModel.companyOptions}">
                        <option value="<carlos:encode value='${propT["company_name"]}' context='htmlAttribute'/>"><carlos:encode value='${propT["company_name"]}' context='html'/></option>
                    </c:forEach>
                </select></td>
                <td><input type="submit" value=" Edit "></td>
            </tr>
        </form>
    </table>
    <table width="100%" border="0" cellspacing="2" cellpadding="2">
        <%-- Save changes the address that the search has found, or adds one under a name that it has not found. --%>
        <form method="post" name="baseurl"
              action="${pageContext.request.contextPath}${empty addrModel.id ? '/billing/CA/ON/OnAddEdit3rdAddrAdd' : '/billing/CA/ON/OnAddEdit3rdAddrSave'}">
            <tr class="myGreen">
                <td align="right"><b>Company Name</b></td>
                <td><input type="text" name="company_name" data-start="focus-and-select"
                           value="<carlos:encode value='${addrModel.companyName}' context='htmlAttribute'/>" size='40'
                           maxlength='50'/> <input type="submit" data-carlos-phone-skip value="Search"
                                                   formaction="${pageContext.request.contextPath}/billing/CA/ON/OnAddEdit3rdAddrSearch"></td>
            </tr>
            <tr class="myIvory">
                <td align="right"><b>Attention</b></td>
                <td><input type="text" name="attention"
                           value="<carlos:encode value='${addrModel.attention}' context='htmlAttribute'/>" size='40'
                           maxlength='50'/></td>
            </tr>
            <tr class="myGreen">
                <td align="right"><b>Address</b></td>
                <td><input type="text" name="address"
                           value="<carlos:encode value='${addrModel.address}' context='htmlAttribute'/>" size='40' maxlength='50'/>
                </td>
            </tr>
            <tr class="myIvory">
                <td align="right"><b>City</b></td>
                <td><input type="text" name="city"
                           value="<carlos:encode value='${addrModel.city}' context='htmlAttribute'/>" size='40' maxlength='50'/>
                </td>
            </tr>
            <tr class="myGreen">
                <td align="right"><b>Province</b></td>
                <td><input type="text" name="province"
                           value="<carlos:encode value='${addrModel.province}' context='htmlAttribute'/>" size='20'
                           maxlength='20'/></td>
            </tr>
            <tr class="myIvory">
                <td align="right"><b>postcode</b></td>
                <td><input type="text" name="postcode"
                           value="<carlos:encode value='${addrModel.postcode}' context='htmlAttribute'/>" size='10'
                           maxlength='10'/></td>
            </tr>
            <tr class="myGreen">
                <td align="right"><b><label for="telephone">Tel.</label></b></td>
                <td><input data-carlos-phone="phone" type="text" name="telephone" id="telephone"
                           value="<carlos:encode value='${addrModel.telephone}' context='htmlAttribute'/>" size='40'
                           maxlength='50'/><c:if test="${not empty phoneMessagesByInput.telephone}"><span role="alert"><carlos:encode value="${phoneMessagesByInput.telephone}"/></span></c:if></td>
            </tr>
            <tr class="myIvory">
                <td align="right"><b><label for="fax">Fax</label></b></td>
                <td><input data-carlos-phone="fax" type="text" name="fax" id="fax"
                           value="<carlos:encode value='${addrModel.fax}' context='htmlAttribute'/>" size='40' maxlength='50'/>
                <c:if test="${not empty phoneMessagesByInput.fax}"><span role="alert"><carlos:encode value="${phoneMessagesByInput.fax}"/></span></c:if></td>
            </tr>
            <tr>
                <td align="center" class="myGreen" colspan="2"><c:if test="${addrModel.searchedName != null}"><input
                        type="hidden" name="searchedName" value="<carlos:encode value='${addrModel.searchedName}' context='htmlAttribute'/>"></c:if> <button
                        type="submit"
                        data-on-click="billing.thirdPartyEdit.confirmSave"
                        data-confirm-message="${carlos:forHtmlAttribute(confirmSaveMessage)}"><fmt:message key="admin.resourcebaseurl.btnSave"/></button> <input type="button"
                                                                      name="Cancel"
                                                                      value="<fmt:message key="admin.resourcebaseurl.btnExit"/>"
                                                                      data-on-click="close-window"> <input type="hidden"
                                                                                                       name="id"
                                                                                                       value="<carlos:encode value='${addrModel.id}' context='htmlAttribute'/>"/>
                </td>
            </tr>
        </form>
    </table>
    </body>
</html>
