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


package io.github.carlos_emr.carlos.prescript.pageUtil;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.utility.MiscUtils;


@PageController
@RequiresPrivilege("_rx")
public final class RxRxPageSizeInfoController extends PageSupport {
    private static Logger logger = MiscUtils.getLogger();
    private final UserPropertyDAO userPropertyDAO;

    public RxRxPageSizeInfoController(UserPropertyDAO userPropertyDAO) {
        this.userPropertyDAO = userPropertyDAO;
    }

    @GetOrPostMapping("/carlosrx/GetRxPageSizeInfo")
    @Outcome(view = "/WEB-INF/jsp/carlosrx/ViewScript2.jsp")
    public String getRxPageSizeInfo(HttpServletRequest request) {
        return execute(request);
    }

    @GetOrPostMapping("/rx/GetRxPageSizeInfo")
    @Outcome(view = "/WEB-INF/jsp/rx/ViewScript2.jsp")
    public String rxGetRxPageSizeInfo(HttpServletRequest request) {
        return execute(request);
    }

    public String execute(HttpServletRequest request) {
        return view(request);
    }

    public String view(HttpServletRequest request) {
        long start = System.currentTimeMillis();
        String provider = (String) request.getSession().getAttribute("user");

        UserProperty prop = userPropertyDAO.getProp(provider, UserProperty.RX_PAGE_SIZE);
        String rxPageSize = null;
        if (prop != null) {
            rxPageSize = prop.getValue();
        }

        // nosemgrep: tainted-session-from-http-request -- rxPageSize is DAO-sourced from UserProperty, not raw user input
        request.getSession().setAttribute("rxPageSize", rxPageSize);
        logger.debug("Processing time " + (System.currentTimeMillis() - start));
        return SUCCESS;
    }
}
