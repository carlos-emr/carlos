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


/*
 * ForwardingRulesController.java
 *
 * Created on July 16, 2007, 10:48 AM
 *
 * To change this template, choose Tools | Template Manager
 * and open the template in the editor.
 */

package io.github.carlos_emr.carlos.lab.pageUtil;

import java.io.IOException;
import java.util.ArrayList;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.commn.dao.IncomingLabRulesDao;
import io.github.carlos_emr.carlos.commn.model.IncomingLabRules;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.lab.ForwardingRules;

/**
 * @author wrighd
 */
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@PageController
public class ForwardingRulesController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    Logger logger = MiscUtils.getLogger();
    private final IncomingLabRulesDao dao;


    public ForwardingRulesController(SecurityInfoManager securityInfoManager, IncomingLabRulesDao dao) {
        this.securityInfoManager = securityInfoManager;
        this.dao = dao;
    }

    @RequestMapping(path = "/oscarMDS/ForwardingRules", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "failure", view = "/WEB-INF/jsp/error/errorpage.jsp")
    @Outcome(view = "/WEB-INF/jsp/oscarMDS/ForwardingRules.jsp")
    public String forwardingRules(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        return execute(request, response);
    }

    @RequestMapping(path = "/admin/ForwardingRules", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "failure", view = "/WEB-INF/jsp/error/errorpage.jsp")
    @Outcome(view = "/WEB-INF/jsp/admin/labforwardingrules.jsp")
    public String adminForwardingRules(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        return execute(request, response);
    }

    public String execute(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "w", null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }

        String operation = request.getParameter("operation");
        if (operation != null && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        String providerNo = request.getParameter("providerNo");
        if ((providerNo == null || !providerNo.equals(loggedInInfo.getLoggedInProviderNo()))
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.misc", "w", null)) {
            throw new SecurityException("missing required sec object (_admin or _admin.misc)");
        }
        if (operation == null) {
            operation = "";
        }

        logger.info("Forwarding rule operation: {}", LogSafe.sanitize(operationForLog(operation)));
        if (operation.equals("update")) {
            String[] providerNums = request.getParameterValues("providerNums");
            if (providerNums == null) {
                providerNums = new String[0];
            }
            String status = request.getParameter("status");

            logger.info("Updating forwarding rules: recipientCount={}, status={}", LogSafe.sanitizeObject(providerNums.length), LogSafe.sanitize(statusForLog(status)));
            try {
                // insert forwarding rules
                if (providerNums != null && providerNums.length > 0) {
                    for (IncomingLabRules result : dao.findCurrentByProviderNoAndFrwdProvider(providerNo, "0")) {
                        result.setArchive("1");
                        dao.merge(result);
                        logger.info("Archived forwarding rule id={}", LogSafe.sanitizeObject(result.getId()));
                    }

                    for (int i = 0; i < providerNums.length; i++) {
                        IncomingLabRules r = new IncomingLabRules();
                        r.setProviderNo(providerNo);
                        r.setFrwdProviderNo(providerNums[i]);
                        dao.persist(r);

                        logger.info("Added forwarding rule id={}", LogSafe.sanitizeObject(r.getId()));
                    }
                }

                ForwardingRules fr = new ForwardingRules();
                ArrayList<ArrayList<String>> temp = fr.getProviders(providerNo);
                logger.info("Found {} forwarding recipients", LogSafe.sanitizeObject(temp == null ? 0 : temp.size()));

                // check if there rules are set to forward the labs
                if (temp == null || temp.size() <= 0) {
                    // insert a new rule setting the status to final without forwarding
                    if (status.equals("F")) {
                        IncomingLabRules r = new IncomingLabRules();
                        r.setProviderNo(providerNo);
                        r.setStatus(status);
                        r.setFrwdProviderNo("0");
                        dao.persist(r);

                        logger.info("Inserted forwarding rule id={}", LogSafe.sanitizeObject(r.getId()));

                        // clear the rules if there is no forwarding and the user sets the
                        // status to New... since this is the default
                    } else if (!clearRules(providerNo)) {

                        logger.info("Unable to clear rules...");
                        return "failure";
                    }
                    // if the rules are set to forward the labs update the status of those rules
                } else {
                    for (IncomingLabRules result : dao.findCurrentByProviderNo(providerNo)) {
                        result.setStatus(status);
                        dao.merge(result);

                        logger.info("Updated forwarding rule id={}, status={}", LogSafe.sanitizeObject(result.getId()), LogSafe.sanitize(statusForLog(status)));
                    }
                }
            } catch (Exception e) {
                logger.error("Could not update forwarding rules{}", LogSafe.exceptionTrace(e));
                return "failure";
            }

        } else if (operation.equals("clear")) {
            if (!clearRules(providerNo))
                return "failure";
        } else if (operation.equals("remove")) {
            String remProviderNum = request.getParameter("remProviderNum");
            if (!removeRule(providerNo, remProviderNum))
                return "failure";
        }

        return SUCCESS;
    }

    /** Log labels are constants; unknown request prose never becomes an operator diagnostic. */
    private static String operationForLog(String operation) {
        return switch (operation) {
            case "update" -> "update";
            case "clear" -> "clear";
            case "remove" -> "remove";
            default -> "unrecognized";
        };
    }

    private static String statusForLog(String status) {
        if ("F".equals(status)) return "final";
        if ("N".equals(status)) return "new";
        return "unrecognized";
    }

    private boolean clearRules(String providerNo) {
        for (IncomingLabRules result : dao.findByProviderNo(providerNo)) {
            result.setArchive("1");
            dao.merge(result);
        }
        return true;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private boolean removeRule(String providerNo, String remProviderNum) {
        try {
            CarlosProperties props = CarlosProperties.getInstance();
            String autoFileLabs = props.getProperty("AUTO_FILE_LABS");

            ForwardingRules fr = new ForwardingRules();
            String status = fr.getStatus(providerNo);


            if (autoFileLabs != null && autoFileLabs.equalsIgnoreCase("yes") && status.equals("F")) {
                for (IncomingLabRules result : dao.findByProviderNoAndFrwdProvider(providerNo, remProviderNum)) {
                    result.setArchive("1");
                    dao.merge(result);
                }
                IncomingLabRules r = new IncomingLabRules();
                r.setProviderNo(providerNo);
                r.setStatus("F");
                dao.persist(r);
            } else {
                for (IncomingLabRules result : dao.findByProviderNoAndFrwdProvider(providerNo, remProviderNum)) {
                    result.setArchive("1");
                    dao.merge(result);
                }
            }
        } catch (Exception e) {
            logger.error("Could not remove a provider from forwarding rules{}", LogSafe.exceptionTrace(e));
            return false;
        }
        return true;
    }
}
