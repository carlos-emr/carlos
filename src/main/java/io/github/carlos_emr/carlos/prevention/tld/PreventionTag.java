/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.prevention.tld;

import java.util.ArrayList;

import jakarta.servlet.jsp.JspException;
import jakarta.servlet.jsp.JspWriter;
import jakarta.servlet.jsp.tagext.TagSupport;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.prevention.Prevention;
import io.github.carlos_emr.carlos.prevention.PreventionDS;
import io.github.carlos_emr.carlos.prevention.PreventionData;


/**
 * @author Jay Gallagher
 */
public class PreventionTag extends TagSupport {


    public PreventionTag() {
        numWarnings = 0;
    }

    public int doStartTag() throws JspException {
        numWarnings = 0;
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(pageContext.getSession());
        Prevention p = PreventionData.getPrevention(user, Integer.valueOf(demographicNo));
        boolean unavailable = false;
        try {
            PreventionDS pf = SpringUtils.getBean(PreventionDS.class);
            pf.getMessages(p);
        } catch (Exception e) {
            unavailable = true;
            MiscUtils.getLogger().error("Prevention rules failed", e);
        }
        ArrayList<String> warnings = p != null ? p.getWarnings() : null;

        StringBuilder sb = new StringBuilder();
        if (warnings != null) {
            numWarnings = warnings.size();
            for (int i = 0; i < warnings.size(); i++) {
                sb.append(warnings.get(i));
                sb.append("\n");
            }

        }
        String title = sb.toString();
        try {
            JspWriter out = super.pageContext.getOut();
            if (unavailable)
                out.print("<span class=\"text-danger\"><strong role=\"alert\">"
                        + SafeEncode.forHtml(PreventionDS.unavailableMessage(user)) + "</strong> ");
            else if (numWarnings > 0)
                out.print("<span style=\"color:red;\" title=\"" + SafeEncode.forHtmlAttribute(title) + "\">  ");
            else
                out.print("<span>  ");
        } catch (Exception eWriter) {
            MiscUtils.getLogger().error("Error", eWriter);
        }
        return (EVAL_BODY_INCLUDE);
    }


    public void setDemographicNo(String demographicNo) {
        this.demographicNo = demographicNo;
    }

    public String getDemographicNo() {
        return demographicNo;
    }


    public int doEndTag() throws JspException {
        try {
            JspWriter out = super.pageContext.getOut();
            out.print("</span>");
        } catch (Exception p) {
            MiscUtils.getLogger().error("Error", p);
        }
        return EVAL_PAGE;
    }

    private String demographicNo;
    private int numWarnings;
    private int numReminders;
}
