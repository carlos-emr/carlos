/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.actions;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.form.JSONUtil;
import org.apache.commons.lang3.StringUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Finds consultants for the addressee box of a Rich Text Letter.
 *
 * <p>Read only. Requires {@code _con} read: whoever may write a referral may look up its reader. The
 * answer is a JSON array holding what the letter prints ({@code firstName}, {@code lastName},
 * {@code streetAddress}, {@code fax}, empty text when not recorded) and the {@code id}. Private and
 * cell phone numbers, e-mail address and referral instructions are not part of it.</p>
 *
 * <p>{@code keyword} is the start of a last name, or {@code last, first}. Fewer than two characters
 * find nothing, so that the box never asks for the whole directory. Deleted specialists and those
 * hidden from view are left out.</p>
 *
 * @since 2026-12-24
 */
@PageController
public class LetterAddresseeSearchController extends PageSupport {
    private static final int SHORTEST_KEYWORD = 2;

    private final transient ProfessionalSpecialistDao professionalSpecialistDao;
    private final transient ObjectMapper objectMapper = new ObjectMapper();

    public LetterAddresseeSearchController(ProfessionalSpecialistDao professionalSpecialistDao) {
        this.professionalSpecialistDao = professionalSpecialistDao;
    }

    // The address must not end in .json: such addresses are files.
    @GetOrPostMapping("/eform/searchLetterAddressee")
    @RequiresPrivilege("_con")
    public String execute(HttpServletRequest request, HttpServletResponse response) {
        String keyword = StringUtils.trimToEmpty(request.getParameter("keyword"));
        ArrayNode found = objectMapper.createArrayNode();
        if (keyword.length() >= SHORTEST_KEYWORD) {
            for (ProfessionalSpecialist specialist : professionalSpecialistDao.search(keyword)) {
                if (specialist.getHideFromView()) {
                    continue;
                }
                found.addObject()
                        .put("id", specialist.getId())
                        .put("firstName", StringUtils.trimToEmpty(specialist.getFirstName()))
                        .put("lastName", StringUtils.trimToEmpty(specialist.getLastName()))
                        .put("streetAddress", StringUtils.trimToEmpty(specialist.getStreetAddress()))
                        .put("fax", StringUtils.trimToEmpty(specialist.getFaxNumber()));
            }
        }
        JSONUtil.jsonResponse(response, found.toString());
        return NONE;
    }
}
