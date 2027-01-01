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

<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.lookupLists.msgNotSaved" var="notSaved"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Look-Up List Manager</title>

    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/admin/lookupLists.js" defer="defer"/>
    <style type="text/css">
        html {
            font-size: small;
            font-family: Verdana, Tahoma, Arial, sans-serif;
        }

        body {
            margin: 0px;
            padding: 0px;
            top: 0;
            left: 0;
        }

        header {
            background-color: black;
            margin-bottom: 10px !important;
            padding: 5px;
        }

        header h1 {
            color: white;
            margin: 0px;
            padding: 0px;
        }

        h3 {
            margin: 0px;
            padding: 0px;
        }

        div#lookUpListWrapper {
            margin: auto 20px;
        }

        div.lookupListItemsWrapper {

            border: red thin solid;
            padding: 10px;
            -moz-border-radius: 4px;
            -webkit-border-radius: 4px;
            background-color: #eaeaea;
            background-image: -webkit-gradient(linear, left top, left bottom, from(#ffffff), to(#eaeaea));
            background-image: -webkit-linear-gradient(top, #ffffff, #eaeaea);
            background-image: -moz-linear-gradient(top, #ffffff, #eaeaea);
            background-image: -ms-linear-gradient(top, #ffffff, #eaeaea);
            background-image: -o-linear-gradient(top, #ffffff, #eaeaea);
            background-image: linear-gradient(top, #ffffff, #eaeaea);
            border: 1px solid #ccc;
            border-bottom-color: #aaa;
            border-radius: 4px;
            clear: both;
            filter: progid:DXImageTransform.Microsoft.gradient(startColorstr=#ffffff, endColorstr=#eaeaea);
            margin-top: 15px;
            padding: 10px;

        }

        div.lookupListTitle {
            padding: 5px;
        }

        ul {
            list-style: none;
            list-style-type: none;
            list-style-position: outside;
            padding-left: 1px;
            margin-left: 1px;
            margin-top: 0px;
            padding-top: 1px;
            margin-bottom: 0px;
            padding-bottom: 0px;
        }

        li.lookupListItem {
            list-style-type: none;
            padding: 5px;
            margin: 1px;
            background-color: white;
            border: 2px double #CCCCCC;
        }


        li.lookupListItem a {
            display: inline-block;
            text-decoration: none;
            color: red;
            font-weight: bold;
            float: right;
            border: red thin solid;
            padding: 0 2px;
        }

        li.lookupListItem a:hover {
            border-color: #555;
            color: #555;
        }

        div.addLookupListItemTools {
            padding: 5px;
            float: left;
            width: 100%;
        }

        div.addLookupListItemTools div.addInput {
            width: 89%;
            float: left;
            overflow: hidden;
            border: #555 thin solid;
            border-radius: 3px;
        }

        div.addLookupListItemTools div.addInputButton {
            width: 10%;
            padding: 0xp;
            vertical-align: center;
            text-align: left;
            float: left;
        }

        div.addLookupListItemTools input[type="text"] {
            width: 100%;
            border: none;
        }


        footer {
            height: 25px;
            width: 100%;
        }

    </style>
</head>
<body id="lookUpListManager">
<header>
    <h1 class="pageTitle">
        <fmt:message key="admin.admin.lookuplists.title"/>
    </h1>
</header>

    <div id="lookUpListWrapper"
         data-start="admin.lookupLists"
         data-add-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/lookupListManagerAddItem"
         data-remove-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/lookupListManagerRemoveItem"
         data-not-saved="${carlos:forHtmlAttribute(notSaved)}">
        <input type="hidden" id="lookupListSubmission" value="${carlos:forHtmlAttribute(submissionToken)}"/>
        <c:import url="/WEB-INF/jsp/admin/lookUpLists/manageLookUpLists.jsp"/>
    </div>

<footer></footer>

</body>
</html>
