/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.actions;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.form.JSONUtil;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.commons.lang3.StringUtils;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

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
public class LetterAddresseeSearch2Action extends ActionSupport {
    private static final int SHORTEST_KEYWORD = 2;

    // transient: ActionSupport is Serializable, these collaborators are not, and an action serves one request.
    private final transient SecurityInfoManager securityInfoManager;
    private final transient ProfessionalSpecialistDao professionalSpecialistDao;
    private final transient ObjectMapper objectMapper = new ObjectMapper();

    public LetterAddresseeSearch2Action(SecurityInfoManager securityInfoManager,
            ProfessionalSpecialistDao professionalSpecialistDao) {
        this.securityInfoManager = securityInfoManager;
        this.professionalSpecialistDao = professionalSpecialistDao;
    }

    @Override
    public String execute() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(ServletActionContext.getRequest());
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_con)");
        }

        String keyword = StringUtils.trimToEmpty(ServletActionContext.getRequest().getParameter("keyword"));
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
        JSONUtil.jsonResponse(ServletActionContext.getResponse(), found.toString());
        return NONE;
    }
}
