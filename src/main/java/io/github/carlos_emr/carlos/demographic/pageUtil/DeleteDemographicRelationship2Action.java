/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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


package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.demographic.data.DemographicRelationship;

/**
 * @author jay
 */
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class DeleteDemographicRelationship2Action extends ActionSupport {
    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();


    private final transient SecurityInfoManager securityInfoManager;
    /**
     * Creates a new instance of DeleteDemographicRelationship2Action
     */
    public DeleteDemographicRelationship2Action(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    public DeleteDemographicRelationship2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    public String execute() {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.requireLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }

        String origDemo = request.getParameter("origDemo");
        String id = request.getParameter("id");
        String idRel = getRelationID(id);

        DemographicRelationship demo = new DemographicRelationship();
        demo.deleteDemographicRelationship(id);
        demo.deleteDemographicRelationship(idRel);

        String ip = request.getRemoteAddr();
        LogAction.addLog(loggedInInfo.getLoggedInProviderNo(), LogConst.DELETE, LogConst.CON_DEMOGRAPHIC_RELATION, id, ip);
        request.setAttribute("demo", origDemo);
        return SUCCESS;
    }

    String getRelationID(String id) {
        String relationID = "";
        DemographicRelationship demo = new DemographicRelationship();
        List<Map<String, String>> dr = demo.getDemographicRelationshipsByID(id);
        for (int i = 0; i < dr.size(); i++) {
            Map<String, String> h = dr.get(i);
            String demo_no = h.get("demographic_no");
            String demo_r = h.get("relation_demographic_no");
            String rel = h.get("relation");
            String[] relOf = getRelationOf(rel);

            relationID = getRelationshipID(demo_r, demo_no, relOf);
        }
        return relationID;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    String getRelationshipID(String demo_no, String demo_r, String[] rel_of) {
        String relationshipID = "";
        DemographicRelationship demo = new DemographicRelationship();
        List<Map<String, String>> dr = demo.getDemographicRelationships(demo_no);
        for (int i = 0; i < dr.size(); i++) {
            Map<String, String> h = dr.get(i);
            String demoRel = h.get("demographic_no");
            if (demo_r.trim().equalsIgnoreCase(demoRel.trim())) {
                String rel = h.get("relation");
                boolean matched = false;
                if (rel_of != null) {
                    for (int j = 0; j < rel_of.length; j++) {
                        if (rel.trim().equalsIgnoreCase(rel_of[j])) matched = true;
                    }
                }
                if (matched) {
                    relationshipID = h.get("id");
                    i = dr.size();
                }
            }
        }
        return relationshipID;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    String[] getRelationOf(String relation) {
        relation = relation.trim().toLowerCase();
        String[] relationOf = new String[3];

        if (relation.equals("child") || relation.equals("son") || relation.equals("daughter")) {
            relationOf[0] = "father";
            relationOf[1] = "mother";
            relationOf[2] = "parent";
        } else if (relation.equals("spouse") || relation.equals("husband") || relation.equals("wife")) {
            relationOf[0] = "husband";
            relationOf[1] = "wife";
            relationOf[2] = "spouse";
        } else if (relation.equals("sibling") || relation.equals("brother") || relation.equals("sister")) {
            relationOf[0] = "brother";
            relationOf[1] = "sister";
            relationOf[2] = "sibling";
        } else if (relation.equals("parent") || relation.equals("father") || relation.equals("mother")) {
            relationOf[0] = "son";
            relationOf[1] = "daughter";
            relationOf[2] = "child";
        } else if (relation.equals("partner")) {
            relationOf[0] = "partner";
            relationOf[1] = "partner";
            relationOf[2] = "partner";
        } else {
            relationOf = null;
        }
        return relationOf;
    }
}
