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


package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Shows the list of consultation requests, one request, and the packet of a request for printing.
 *
 * <p>The list can be limited to a consultant and to the provider who is responsible for the patient (#3976).
 * {@link ConsultationListFilterResolver} decides which of the values that were sent are used, and the page takes
 * them from here, never from the request.</p>
 */
@Controller
public class ConsultationController {

    private static final String LIST = "encounter/oscarConsultationRequest/ViewConsultationRequests";
    private static final String LIST_TEXTS = "encounter.oscarConsultationRequest.ViewConsultationRequests.";

    private final ConsultationListFilterResolver listFilters;
    private final ConsultationPacketAssemblerService packets;
    private final CarlosConsultationListViewModelAssembler consultationList;
    private final CarlosConsultationFormRequestViewModelAssembler formAssembler;

    public ConsultationController(ConsultationListFilterResolver listFilters,
                                  ConsultationPacketAssemblerService packets,
                                  CarlosConsultationListViewModelAssembler consultationList,
                                  CarlosConsultationFormRequestViewModelAssembler formAssembler) {
        this.listFilters = listFilters;
        this.packets = packets;
        this.consultationList = consultationList;
        this.formAssembler = formAssembler;
    }

    /** The list as the schedule opens it, without a limit. */
    @GetOrPostMapping("/encounter/IncomingConsultation")
    @RequiresPrivilege(value = "_con", level = SecurityInfoManager.WRITE)
    public String showIncoming(HttpServletRequest request, Model model, LoggedInInfo user) {
        ConsultationListFilterResolver.Filters filters = listFilters.resolve(user, null, null);
        addFilters(model, filters);
        model.addAttribute("page", consultationList.assemble(
                request, user, "", false, null, null, null, null, "0", filters));
        return LIST;
    }

    @GetOrPostMapping("/encounter/ViewConsultation")
    @RequiresPrivilege("_con")
    public String showList(@ModelAttribute ConsultationListForm form, HttpServletRequest request, Model model,
                           LoggedInInfo user, PageMessages messages) {
        Date startDate = readDate(form.startDate(), "msgStart", messages);
        Date endDate = readDate(form.endDate(), "msgEnd", messages);
        model.addAttribute("startDate", startDate);
        model.addAttribute("endDate", endDate);
        // Retained so callers see the list route marker while the assembler reads the checkbox parameter.
        model.addAttribute("includeCompleted", Boolean.FALSE);
        model.addAttribute("teamVar", form.sendTo());
        model.addAttribute("orderby", form.orderby());
        model.addAttribute("desc", form.desc());
        model.addAttribute("searchDate", form.searchDate());
        ConsultationListFilterResolver.Filters filters = listFilters.resolve(
                user, form.consultantId(), form.filterProviderNo());
        addFilters(model, filters);
        model.addAttribute("page", consultationList.assemble(
                request, user, form.sendTo(), true, startDate, endDate,
                form.orderby(), form.desc(), form.searchDate(), filters));
        return LIST;
    }

    @GetOrPostMapping("/encounter/ViewRequest")
    @RequiresPrivilege("_con")
    public String show(@RequestParam(defaultValue = "") String requestId, HttpServletRequest request,
                       LoggedInInfo user, Model model) {
        model.addAttribute("id", requestId);
        model.addAttribute("page", formAssembler.assemble(request, user, requestId));
        return "encounter/oscarConsultationRequest/ConsultationFormRequest";
    }

    /** The letter and the attachments in one PDF. The service checks {@code _con} for the patient of the request. */
    @GetOrPostMapping("/encounter/oscarConsultationRequest/printPdf2")
    @RequiresPrivilege("_con")
    public String printPacket(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user) {
        return packets.assembleAndStream(user, request, response) ? null : "forward:/encounter/ViewRequest?error=true";
    }

    private static Date readDate(String text, String label, PageMessages messages) {
        if (StringUtils.isEmpty(text)) {
            return null;
        }
        try {
            return new SimpleDateFormat("yyyy-MM-dd").parse(text);
        } catch (ParseException _) {
            messages.addError("encounter.oscarConsultationRequest.ViewConsultationRequests.msgDateNotRead",
                    messages.text(LIST_TEXTS + label));
            return null;
        }
    }

    private static void addFilters(Model model, ConsultationListFilterResolver.Filters filters) {
        model.addAttribute("consultListConsultantId", filters.consultantId());
        model.addAttribute("consultListConsultantLabel", filters.consultantLabel());
        model.addAttribute("consultListFilterProviderNo", filters.providerNo());
        model.addAttribute("consultListMrpOptions", filters.providers());
    }
}
