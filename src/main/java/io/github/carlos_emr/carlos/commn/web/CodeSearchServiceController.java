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
package io.github.carlos_emr.carlos.commn.web;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.AbstractCodeSystemDao;
import io.github.carlos_emr.carlos.commn.dao.CodeSystemDaoResolver;
import io.github.carlos_emr.carlos.commn.model.AbstractCodeSystemModel;

/**
 * @author marc
 */
import io.github.carlos_emr.carlos.util.LabelValueBean;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class CodeSearchServiceController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;
    private final CodeSystemDaoResolver codeSystemDaos;

    public CodeSearchServiceController(SecurityInfoManager securityInfoManager, CodeSystemDaoResolver codeSystemDaos) {
        this.securityInfoManager = securityInfoManager;
        this.codeSystemDaos = codeSystemDaos;
    }

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private static final ObjectMapper objectMapper = new ObjectMapper();

    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @RequestMapping(path = "/CodeSearch", method = {RequestMethod.GET, RequestMethod.POST})
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    public String execute() throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        // The Episode form calls this while a code is typed: the right is the one that opens the form.
        // The code tables hold no patient data.
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }

        List<LabelValueBean> results = new ArrayList<LabelValueBean>();
        AbstractCodeSystemDao<?> dao = codeTable(request.getParameter("codingSystem"));
        if (dao == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        if (request.getParameter("term") != null && request.getParameter("term").length() > 0) {
            for (AbstractCodeSystemModel<?> result : dao.searchCode(request.getParameter("term"))) {
                results.add(new LabelValueBean(result.getDescription(), result.getCode()));
            }
        }
        response.setContentType("application/json");
        ArrayNode jsonArray = objectMapper.valueToTree(results);
        response.getWriter().write(jsonArray.toString()); // nosemgrep: java.servlets.security.servletresponse-writer-xss.servletresponse-writer-xss, java.servlets.security.servletresponse-writer-xss-deepsemgrep.servletresponse-writer-xss-deepsemgrep -- JSON API response with application/json content-type

        return NONE;
    }

    /** The table of a coding system that CARLOS knows, or {@code null}. */
    private AbstractCodeSystemDao<?> codeTable(String codingSystem) {
        if (codingSystem == null) {
            return null;
        }
        try {
            // The configured list of systems (dxResearch_coding_sys) may hold a space after a comma.
            return codeSystemDaos.resolve(codingSystem.trim());
        } catch (IllegalArgumentException unknownSystem) {
            return null;
        }
    }
}
