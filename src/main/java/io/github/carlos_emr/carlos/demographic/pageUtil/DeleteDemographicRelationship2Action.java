/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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


package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.List;
import java.util.HashSet;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.commn.dao.RelationshipsDao;
import io.github.carlos_emr.carlos.commn.dao.CtlRelationshipsDao;
import io.github.carlos_emr.carlos.commn.model.Relationships;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;

/**
 * @author jay
 */
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public class DeleteDemographicRelationship2Action extends ActionSupport {
    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();


    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    /**
     * Creates a new instance of DeleteDemographicRelationship2Action
     */
    public DeleteDemographicRelationship2Action() {
    }

    public String execute() {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (login == null || !securityInfoManager.hasPrivilege(login, "_demographic", "w", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }

        Integer owner;
        Integer id;
        try {
            owner = Integer.valueOf(request.getParameter("origDemo"));
            id = Integer.valueOf(request.getParameter("id"));
            if (owner <= 0 || id <= 0) throw new NumberFormatException();
        } catch (NumberFormatException invalid) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        PatientRecordAccess.require(securityInfoManager, login, owner.toString(), "_demographic", "w");
        return new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class))
                .execute(status -> deleteRelationship(login, owner, id));
    }

    private String deleteRelationship(LoggedInInfo login, Integer owner, Integer id) {
        RelationshipsDao dao = SpringUtils.getBean(RelationshipsDao.class);
        Relationships stored = dao.findActive(id);
        if (stored == null || stored.getDemographicNo() != owner) {
            throw new SecurityException("Relationship does not belong to the requested patient");
        }
        int related = stored.getRelationDemographicNo();
        if (related <= 0) throw new SecurityException("Relationship has no valid related patient");
        PatientRecordAccess.require(securityInfoManager, login, Integer.toString(related), "_demographic", "w");

        Set<String> inverseRoles = inverseRoles(stored.getRelation());
        List<Relationships> inverses = inverseRoles.isEmpty() ? List.of() : dao.findByDemographicNumber(related).stream()
                .filter(candidate -> !id.equals(candidate.getId()) && candidate.getDemographicNo() == related
                        && candidate.getRelationDemographicNo() == owner
                        && Objects.equals(stored.getFacilityId(), candidate.getFacilityId())
                        && inverseRoles.contains(normalizeRelation(candidate.getRelation())))
                .toList();
        if (inverses.size() > 1) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        stored.setDeleted(true);
        dao.merge(stored);
        for (Relationships inverse : inverses) {
            inverse.setDeleted(true);
            dao.merge(inverse);
        }
        LogAction.addLogStrict(login, LogConst.DELETE, LogConst.CON_DEMOGRAPHIC_RELATION, id.toString(), owner.toString(), null);
        request.setAttribute("demo", owner.toString());
        return SUCCESS;
    }

    private static Set<String> inverseRoles(String relation) {
        var roles = new HashSet<>(switch (normalizeRelation(relation)) {
            case "child", "son", "daughter" -> List.of("father", "mother", "parent");
            case "spouse", "husband", "wife" -> List.of("husband", "wife", "spouse");
            case "sibling", "brother", "sister" -> List.of("brother", "sister", "sibling");
            case "parent", "father", "mother" -> List.of("son", "daughter", "child");
            case "partner" -> List.of("partner");
            default -> List.<String>of();
        });
        if (relation != null) {
            var configured = SpringUtils.getBean(CtlRelationshipsDao.class).findByValue(relation);
            if (configured != null) {
                roles.add(normalizeRelation(configured.getMaleInverse()));
                roles.add(normalizeRelation(configured.getFemaleInverse()));
                roles.remove("");
            }
        }
        return roles;
    }

    private static String normalizeRelation(String relation) {
        return relation == null ? "" : relation.trim().toLowerCase(Locale.ROOT);
    }
}
