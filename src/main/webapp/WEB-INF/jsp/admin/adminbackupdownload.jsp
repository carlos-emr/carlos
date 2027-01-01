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
<%--
    Lists the files in the directory "backup_path" with a link to download each, or says why there are none.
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
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.adminbackupdownload.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
  </head>
  <body>
    <h3>
      <fmt:message key="admin.admin.btnAdminBackupDownload"/>
    </h3>
    <c:choose>
      <c:when test="${backups.problem() eq null}">
        <div class="card card-body bg-body-tertiary">
          <table class="table table-striped table-sm">
            <thead>
              <tr><th><fmt:message key="admin.adminbackupdownload.header.fileName"/></th><th><fmt:message key="admin.adminbackupdownload.header.size"/></th></tr>
            </thead>
            <tbody>
              <c:forEach var="file" items="${backups.files()}">
                <tr>
                  <td><a href="${pageContext.request.contextPath}/servlet/BackupDownload?filename=${carlos:forUriComponent(file.name())}"><carlos:encode value="${file.name()}"/></a></td>
                  <td align="right" title="${carlos:forHtmlAttribute(file.bytes())} bytes"><carlos:encode value="${file.size()}"/></td>
                </tr>
              </c:forEach>
            </tbody>
          </table>
        </div>
      </c:when>
      <c:otherwise>
        <div class="alert alert-danger">
          <strong><fmt:message key="admin.adminbackupdownload.msgWarning"/></strong>
          <c:choose>
            <c:when test="${backups.problem() eq 'NOT_CONFIGURED'}"><fmt:message key="admin.adminbackupdownload.msgMissingPath"/></c:when>
            <c:when test="${backups.problem() eq 'NO_DIRECTORY'}"><fmt:message key="admin.adminbackupdownload.msgNoBackupDir"/></c:when>
            <c:otherwise><fmt:message key="admin.adminbackupdownload.msgNoFilesPrefix"/> <carlos:encode value="${backups.directory()}"/><fmt:message key="admin.adminbackupdownload.msgNoFilesSuffix"/></c:otherwise>
          </c:choose>
        </div>
      </c:otherwise>
    </c:choose>
  </body>
</html>
