<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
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


<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <%@ include file="record-policy.jspf" %>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:script src="/js/global.js"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js"/>
    <carlos:script src="/library/jquery/jquery-compat.js"/>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <title>PATIENT DETAIL INFO</title>
    <carlos:stylesheet href="/web.css"/>
    <carlos:script src="/js/demographic/card-validate.js"/>
</head>
<body background="${pageContext.request.contextPath}/images/gray_bg.jpg" bgproperties="fixed" data-record-load="setfocus" topmargin="0" leftmargin="0"
      rightmargin="0">

<table border="0" cellspacing="0" cellpadding="0" width="100%">
    <tr bgcolor="#486ebd">
        <th align=CENTER NOWRAP>
            <font face="Helvetica" color="#FFFFFF">PATIENT'S DETAIL RECORD</font>
        </th>
    </tr>
</table>

<form method="post" action="${pageContext.request.contextPath}/demographic/ValidateSwipeCard" data-record-submit="verify-input">
    <div class="container">

        <p class="row">
        <p class="span">
            <label for="magneticStripe">Swipe card</label>
        </p>
        <p class="span">
            <input type="text" name="magneticStripe" id="magneticStripe" autocomplete="off" size="79" class="form-control" />
        </p>
        </p>

        <p class="row">
        <p class="col-md-2">
            <input type="submit" value="Validate" />
        </p>
        </p>
    </div>

</form>
<br>
<br>
<form>
    <input type="button" name="Button" value="Cancel" data-record-click="close">
</form>
</body>
</html>
