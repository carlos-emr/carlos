/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.LabRequestReportLinkDao;
import io.github.carlos_emr.carlos.commn.model.LabRequestReportLink;
import io.github.carlos_emr.carlos.lab.service.RequisitionLinkService;
import io.github.carlos_emr.carlos.lab.service.RequisitionLinkService.Requisition;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/** The small window in which a provider chooses the requisition that ordered a laboratory report. */
@Controller
@RequiresPrivilege(value = "_lab", level = SecurityInfoManager.WRITE)
public class RequisitionLinkController {

    private final LabRequestReportLinkDao links;
    private final RequisitionLinkService requisitions;

    public RequisitionLinkController(LabRequestReportLinkDao links, RequisitionLinkService requisitions) {
        this.links = links;
        this.requisitions = requisitions;
    }

    @GetMapping("/lab/ViewLinkReq")
    public String show(@RequestParam(required = false) String table, @RequestParam(required = false) Integer rptid,
            @RequestParam(required = false) Integer reqid, @RequestParam(required = false) String demographicNo,
            Model model) {
        LabRequestReportLink link = reqid == null ? null : links.find(reqid);
        List<Requisition> found = requisitions.findRequisitionsFor(table, rptid, demographicNo);
        String requestDate = (link == null || link.getRequestDate() == null) ? ""
                : new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(link.getRequestDate());
        List<LinkReqViewModel.Option> options = found.stream()
                .map(req -> new LinkReqViewModel.Option(
                        req.reference(),
                        req.form() + " : " + req.created() + " : " + req.patient(),
                        link != null && Objects.equals(req.table(), link.getRequestTable())
                                && Objects.equals(req.number(), link.getRequestId())))
                .toList();
        model.addAttribute("page", new LinkReqViewModel(
                Objects.toString(table, ""),
                rptid == null ? "" : rptid.toString(),
                requestDate,
                false,
                options));
        return "lab/LinkReq";
    }

    /** The empty entry of the list, {@code -1}, takes the link away. */
    @PostMapping("/lab/SaveRequisitionLink")
    public String save(@RequestParam String table, @RequestParam Integer rptid, @RequestParam String linkReqId,
            Model model) {
        boolean saved = "-1".equals(linkReqId) ? requisitions.unlink(table, rptid)
                : requisitions.link(table, rptid, linkReqId);
        if (!saved) {
            model.addAttribute("page", new LinkReqViewModel(table, rptid.toString(), "", true, List.of()));
            return "lab/LinkReq";
        }
        return "oscarMDS/Close";
    }
}
