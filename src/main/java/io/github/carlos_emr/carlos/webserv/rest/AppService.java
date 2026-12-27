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
package io.github.carlos_emr.carlos.webserv.rest;

import java.util.List;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.managers.AppManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.webserv.rest.to.model.AppDefinitionTo1;
import io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * REST access to the clinic's registered third-party app definitions.
 *
 * <p><b>Authorization (#2798).</b> Authentication alone does not admit a caller: listing app
 * definitions requires {@code _appDefinition} read, the same security object
 * {@code AppManager.getAppDefinition} enforces for reading a single definition. Denied callers get
 * HTTP 403 before the app registry is queried.</p>
 */
@RequestMapping(value = "/app", consumes = MediaType.APPLICATION_JSON_VALUE)
public class AppService extends AbstractServiceImpl {

    /** Security object guarding the app-definition registry, shared with {@code AppManager}. */
    static final String SECURITY_OBJECT = "_appDefinition";

    protected Logger logger = MiscUtils.getLogger();

    @Autowired
    AppManager appManager;

    @Autowired
    private SecurityInfoManager securityInfoManager;


    /**
     * Lists every registered app definition, flagged with whether the caller has authenticated to it.
     *
     * @return the app definitions visible to an authorized caller
     * @throws RestForbiddenException if the caller lacks {@code _appDefinition} read
     */
    @GetMapping(value = "/getApps", produces = MediaType.APPLICATION_JSON_VALUE)
    public List<AppDefinitionTo1> getApps() {
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        if (!securityInfoManager.hasPrivilege(loggedInInfo, SECURITY_OBJECT, SecurityInfoManager.READ, null)) {
            throw new RestForbiddenException("missing required sec object (" + SECURITY_OBJECT + ")");
        }
        return appManager.getAppDefinitions(loggedInInfo);
    }

}
