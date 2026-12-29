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

package io.github.carlos_emr.carlos.lab.tld;

import jakarta.servlet.jsp.JspException;
import jakarta.servlet.jsp.JspWriter;
import jakarta.servlet.jsp.tagext.TagSupport;

import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * @author Jay Gallagher
 */
public class LabTag extends TagSupport {

    private String providerNo;
    private int numNewLabs;

    public LabTag() {
        numNewLabs = 0;
    }

    public int doStartTag() throws JspException {
        ProviderLabRoutingDao dao = SpringUtils.getBean(ProviderLabRoutingDao.class);

        numNewLabs = Math.toIntExact(dao.countByProviderNoAndStatus(providerNo, "N"));
        try {
            JspWriter out = super.pageContext.getOut();
            if (numNewLabs > 0) {
                out.print("<span class='tabalert'>  ");
            } else out.print("<span>  ");
        } catch (Exception p) {
            MiscUtils.getLogger().error("Error", p);
        }
        return (EVAL_BODY_INCLUDE);
    }

    public void setProviderNo(String providerNo1) {
        providerNo = providerNo1;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public int doEndTag() throws JspException {
        try {
            JspWriter out = super.pageContext.getOut();
            //ronnie 2007-5-4
            if (numNewLabs > 0) {
                out.print("<sup>" + numNewLabs + "</sup></span>");
            } else out.print("</span>");
        } catch (Exception p) {
            MiscUtils.getLogger().error("Error", p);
        }
        return EVAL_PAGE;
    }
}
