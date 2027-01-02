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
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.consultation.dto.ConsultationMrpOptionDto;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.stereotype.Service;

/**
 * Decides which Consultant and Provider (MRP) filters of the Consultations list are used (issue #3976).
 *
 * <ul>
 *   <li>an unknown or malformed {@code consultantId} is dropped rather than applied;</li>
 *   <li>a {@code filterProviderNo} outside the user's site/team access privacy scope (see
 *       {@link ConsultationListProviderScopeResolver}), or not among the dropdown options at all, is
 *       dropped, and the dropdown only lists in-scope providers.</li>
 * </ul>
 * <p>Callers must have checked {@code _con} read access first.</p>
 *
 * @since 2026-09-30
 */
@Service
public class ConsultationListFilterResolver {

    /**
     * What the page shows and applies.
     *
     * @param consultantId    the applied consultant specId, or null
     * @param consultantLabel "Last, First" of the applied consultant, for re-filling the search box, or null
     * @param providerNo      the applied, in-scope MRP provider number, or null
     * @param providers       the options of the Provider dropdown
     */
    public record Filters(Integer consultantId, String consultantLabel, String providerNo,
                          List<ConsultationMrpOptionDto> providers) {
    }

    private final ConsultationRequestDao consultationRequestDao;
    private final ProfessionalSpecialistDao professionalSpecialistDao;
    private final ConsultationListProviderScopeResolver providerScopeResolver;

    /**
     * @param consultationRequestDao    ConsultationRequestDao for the MRP dropdown options
     * @param professionalSpecialistDao ProfessionalSpecialistDao for the selected consultant's label
     * @param providerScopeResolver     ConsultationListProviderScopeResolver for access privacy
     */
    public ConsultationListFilterResolver(ConsultationRequestDao consultationRequestDao,
                                          ProfessionalSpecialistDao professionalSpecialistDao,
                                          ConsultationListProviderScopeResolver providerScopeResolver) {
        this.consultationRequestDao = consultationRequestDao;
        this.professionalSpecialistDao = professionalSpecialistDao;
        this.providerScopeResolver = providerScopeResolver;
    }

    /**
     * @param loggedInInfo        LoggedInInfo the current user (already authorized for {@code _con r})
     * @param rawConsultantId     String the submitted {@code consultantId}; may be null or malformed
     * @param rawFilterProviderNo String the submitted {@code filterProviderNo}; may be null or out of scope
     */
    public Filters resolve(LoggedInInfo loggedInInfo, String rawConsultantId, String rawFilterProviderNo) {
        Integer consultantId = parsePositiveInt(rawConsultantId);
        ProfessionalSpecialist consultant = consultantId == null ? null : professionalSpecialistDao.find(consultantId);
        String consultantLabel = consultant == null ? null
                : EctViewConsultationRequestsUtil.formatSpecialistName(consultant.getLastName(), consultant.getFirstName());

        Optional<Set<String>> allowed = providerScopeResolver.resolveAllowedProviderNos(loggedInInfo);
        List<ConsultationMrpOptionDto> options = ConsultationListProviderScopeResolver.restrictOptions(
                consultationRequestDao.findDistinctConsultMrps(), allowed);
        // Apply only a provider the dropdown itself offers: in scope for this user AND the MRP of at
        // least one patient with a consult. An unknown or out-of-scope value is ignored rather than
        // silently turning the list into an empty (or badge-labelled but meaningless) result.
        String provider = ConsultationListProviderScopeResolver.sanitizeFilterProviderNo(rawFilterProviderNo, allowed);
        boolean offered = provider != null && options.stream().anyMatch(option -> provider.equals(option.providerNo()));

        return new Filters(consultant == null ? null : consultantId, consultantLabel, offered ? provider : null, options);
    }

    private static Integer parsePositiveInt(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            int parsed = Integer.parseInt(value.trim());
            return parsed > 0 ? parsed : null;
        } catch (NumberFormatException _) {
            return null;
        }
    }
}
