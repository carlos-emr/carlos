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
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%--
    Addition of a floating global toolbar specifically for activation of the
    Fax and eDocument functions.
    This page intentionally emits the clinic's installed eForm HTML unencoded under
    EFormContentSecurityPolicy.RENDERED_FORM (exempt via PageSourcePolicyUnitTest.SHOWS_AN_EFORM).
--%>
<c:if test="${not empty requestScope.page_errors}">
    <carlos:stylesheet href="/css/eform/eformAddData.css"/>
    <carlos:script src="/js/eform/eformAddDataErrors.js" defer="defer"/>
    <div id="hideshow" class="eform-add-data-errors">
        <button type="button" data-action="hide-eform-errors">Hide Errors</button>
        <span class="eform-add-data-error-text"> <c:if test="${not empty actionErrors}">
            <div class="action-errors">
                <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
            </div>
        </c:if> </span>
    </div>
</c:if>
<%
    response.setHeader("Content-Security-Policy", io.github.carlos_emr.carlos.eform.EFormContentSecurityPolicy.RENDERED_FORM);
    response.setHeader("X-Content-Type-Options", "nosniff");
    out.print(new io.github.carlos_emr.carlos.eform.web.EFormRenderedPageAssembler(
            io.github.carlos_emr.carlos.utility.SpringUtils.getBean(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class),
            null,
            io.github.carlos_emr.carlos.utility.SpringUtils.getBean(io.github.carlos_emr.carlos.managers.EmailComposeManager.class))
            .buildNewFormHtml(request)); // CodeQL[java/xss] eform HTML is intentionally unencoded
%>
