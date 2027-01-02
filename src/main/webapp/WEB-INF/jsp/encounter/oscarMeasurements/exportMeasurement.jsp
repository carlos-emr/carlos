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

--%><%@ page contentType="text/xml; charset=UTF-8" pageEncoding="UTF-8" trimDirectiveWhitespaces="true" %><%@ taglib uri="jakarta.tags.core" prefix="c" %><%@ taglib uri="carlos" prefix="carlos" %><c:choose><c:when test="${page.found}"><measurement type="${carlos:forXmlAttribute(page.typeCode)}" typeDesc="${carlos:forXmlAttribute(page.typeDesc)}" typeDisplayName="${carlos:forXmlAttribute(page.typeDisplayName)}" measuringInstrc="${carlos:forXmlAttribute(page.measuringInstrc)}">
  <validationRule<c:if test="${page.validationName ne null}"> name="${carlos:forXmlAttribute(page.validationName)}"</c:if><c:if test="${page.maxValue ne null}"> maxValue="${carlos:forXmlAttribute(page.maxValue)}"</c:if><c:if test="${page.minValue ne null}"> minValue="${carlos:forXmlAttribute(page.minValue)}"</c:if><c:if test="${page.dateRule ne null}"> isDate="${carlos:forXmlAttribute(page.dateRule)}"</c:if><c:if test="${page.numericRule ne null}"> isNumeric="${carlos:forXmlAttribute(page.numericRule)}"</c:if><c:if test="${page.regularExp ne null}"> regularExp="${carlos:forXmlAttribute(page.regularExp)}"</c:if><c:if test="${page.maxLength ne null}"> maxLength="${carlos:forXmlAttribute(page.maxLength)}"</c:if><c:if test="${page.minLength ne null}"> minLength="${carlos:forXmlAttribute(page.minLength)}"</c:if>/>
</measurement></c:when><c:when test="${not empty page.requestedType}"><ERROR type="${carlos:forXmlAttribute(page.requestedType)}"/></c:when><c:otherwise><ERROR/></c:otherwise></c:choose>
