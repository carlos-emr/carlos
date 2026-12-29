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
package io.github.carlos_emr.carlos.admin.web;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.PreventionsLotNrsDao;
import io.github.carlos_emr.carlos.commn.model.PreventionsLotNrs;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import org.springframework.web.bind.annotation.PostMapping;

/**
 * Admin action for soft-deleting a prevention lot number record.
 *
 * <p>Requires {@code _admin w} privilege and POST method. Performs a logical
 * delete by setting the {@code deleted} flag on the {@link PreventionsLotNrs} record
 * and merging the change.</p>
 *
 * @since 2026-04-05
 */
@PageController
public class LotNrDeleteRecordController extends PageSupport {

    private final transient PreventionsLotNrsDao preventionsLotNrsDao;

    public LotNrDeleteRecordController(PreventionsLotNrsDao preventionsLotNrsDao) {
        this.preventionsLotNrsDao = preventionsLotNrsDao;
    }

    @PostMapping("/admin/LotNrDeleteRecord")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/admin/lotnrdeleterecord.jsp")
    public String execute(HttpServletRequest request) throws Exception {
        String prevention = request.getParameter("prevention");
        String lotnr = request.getParameter("lotnr");

        request.setAttribute("prevention", prevention);

        if (prevention != null && lotnr != null) {
            try {
                PreventionsLotNrs record = preventionsLotNrsDao.findByName(prevention, lotnr, false);
                if (record != null) {
                    record.setDeleted(true);
                    preventionsLotNrsDao.merge(record);
                    request.setAttribute("resultMsg", "Lot number record deleted successfully.");
                } else {
                    request.setAttribute("resultMsg", "Lot number record not found.");
                }
            } catch (RuntimeException e) {
                MiscUtils.getLogger().error("Failed to delete lot number record", e);
                request.setAttribute("resultMsg", "Failed to delete lot number record.");
            }
        } else {
            request.setAttribute("resultMsg", "Both prevention type and lot number are required.");
        }

        return SUCCESS;
    }
}
