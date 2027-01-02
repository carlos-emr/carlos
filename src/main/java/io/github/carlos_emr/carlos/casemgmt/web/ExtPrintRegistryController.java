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

package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.casemgmt.util.ExtPrintLoader;
import io.github.carlos_emr.carlos.casemgmt.util.ExtPrintRegistry;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * Registers a section that a clinic adds to the printed chart. Only a section that is configured as a bean can be
 * registered: the printing looks it up by its name, and any other name would take a place of the shared registry.
 *
 * @since 2019-10-11
 */
@Controller
public class ExtPrintRegistryController {
    private static final Logger LOG = MiscUtils.getLogger();
    private static final int MAX_NAME_LENGTH = 256;

    private final ExtPrintLoader sections;

    public ExtPrintRegistryController(ExtPrintLoader sections) {
        this.sections = sections;
    }

    /**
     * @param name what the page and the printed chart call the section
     * @param bean {@code extPrint} and the name
     */
    @PostMapping("/casemgmt/ExtPrintRegistry")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public void register(@RequestParam(required = false) String name, @RequestParam(required = false) String bean,
            HttpServletResponse response) {
        if (name == null || name.isBlank() || name.length() > MAX_NAME_LENGTH || !("extPrint" + name).equals(bean)
                || !sections.knows(bean)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        try {
            ExtPrintRegistry.addEntry(name, bean);
        } catch (IllegalArgumentException _) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        } catch (IllegalStateException _) {
            // The registry is full.
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        LOG.info("ext print registry added {}:{}", LogSafe.sanitize(name), LogSafe.sanitize(bean)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
        response.setStatus(HttpServletResponse.SC_OK);
    }
}
