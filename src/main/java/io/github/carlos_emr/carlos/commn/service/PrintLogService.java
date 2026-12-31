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
 * Modifications by CARLOS Contributors, 2026: rewritten from Pregnancy2Action.java.
 */
package io.github.carlos_emr.carlos.commn.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.PrintResourceLogDao;
import io.github.carlos_emr.carlos.commn.model.PrintResourceLog;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps who printed a page of the antenatal forms, and where.
 *
 * <p>No address leads here, on purpose, as with {@link PregnancyFormService}: {@code recordPrint} asks for no right, so
 * it needs an authorization review before a page may call it.</p>
 *
 * @since 2026-12-31
 */
@Service
public class PrintLogService {

    private final SecurityInfoManager securityInfoManager;
    private final PrintResourceLogDao printResourceLogDao;
    private final ProviderDao providerDao;

    public PrintLogService(SecurityInfoManager securityInfoManager, PrintResourceLogDao printResourceLogDao,
            ProviderDao providerDao) {
        this.securityInfoManager = securityInfoManager;
        this.printResourceLogDao = printResourceLogDao;
        this.providerDao = providerDao;
    }

    @Transactional
    public void recordPrint(HttpServletRequest request) {
        PrintResourceLog print = new PrintResourceLog();
        print.setDateTime(Date.from(Instant.now()));
        print.setExternalLocation(request.getParameter("printLocation"));
        print.setExternalMethod(request.getParameter("printMethod"));
        print.setProviderNo(LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo());
        print.setResourceId(request.getParameter("resourceId"));
        print.setResourceName(request.getParameter("resourceName"));
        printResourceLogDao.persist(print);
    }

    public void getPrintData(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_form",
                SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_form)");
        }
        List<PrintResourceLog> prints = printResourceLogDao.findByResource(request.getParameter("resourceName"),
                request.getParameter("resourceId"));
        for (PrintResourceLog print : prints) {
            print.setProviderName(providerDao.getProviderName(print.getProviderNo()));
        }
        JsonResponseWriter.write(response, prints);
    }
}
