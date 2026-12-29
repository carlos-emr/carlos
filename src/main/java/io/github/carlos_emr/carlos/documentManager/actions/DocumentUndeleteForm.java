/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.documentManager.actions;

/**
 * The fields of a request to {@link DocumentUndeleteController}.
 *
 * @since 2026-12-29
 */
public class DocumentUndeleteForm {

    private String undelDocumentNo;
    private String function;
    private String doctype;
    private String functionid;
    private String curUser;
    private String view;
    private String viewstatus;
    private String categorykey;
    private String source;

    public String getUndelDocumentNo() { return undelDocumentNo; }

    public void setUndelDocumentNo(String v) { this.undelDocumentNo = v; }

    public String getFunction() { return function; }

    public void setFunction(String v) { this.function = v; }

    public String getDoctype() { return doctype; }

    public void setDoctype(String v) { this.doctype = v; }

    public String getFunctionid() { return functionid; }

    public void setFunctionid(String v) { this.functionid = v; }

    public String getCurUser() { return curUser; }

    public void setCurUser(String v) { this.curUser = v; }

    public String getView() { return view; }

    public void setView(String v) { this.view = v; }

    public String getViewstatus() { return viewstatus; }

    public void setViewstatus(String v) { this.viewstatus = v; }

    public String getCategorykey() { return categorykey; }

    public void setCategorykey(String v) { this.categorykey = v; }

    public String getSource() { return source; }

    public void setSource(String v) { this.source = v; }
}
