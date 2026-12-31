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

import java.util.Objects;

import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Component;

/**
 * Finds the stored consultation request that a form is about, for a user who may change it.
 *
 * @since 2026-12-31
 */
@Component
public class ConsultationWriteTargetResolver {

    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;
    private final ConsultationRequestDao consultationRequestDao;

    /**
     * @param refusal why nothing may be written, as a text for the user; {@code null} if the request was found
     */
    record Target(int requestId, int demographicId, String refusal) {

        static final String INVALID_DEMOGRAPHIC = "Invalid demographic number";
        static final String INVALID_REQUEST = "Invalid consultation request id";
        static final String UNAVAILABLE = "Consultation request unavailable";

        private static Target refused(String refusal) {
            return new Target(0, 0, refusal);
        }
    }

    public ConsultationWriteTargetResolver(SecurityInfoManager securityInfoManager,
                                           ConsultationRequestDao consultationRequestDao) {
        this.securityInfoManager = securityInfoManager;
        this.consultationRequestDao = consultationRequestDao;
    }

    /** @throws SecurityException if the user may not write consultations of this patient; nothing is looked up then */
    void requireWrite(LoggedInInfo user, int demographicId) {
        if (!securityInfoManager.hasPrivilege(user, "_con", SecurityInfoManager.WRITE, String.valueOf(demographicId))) {
            throw new SecurityException("missing required sec object (_con)");
        }
    }

    /**
     * A request of another patient is answered like one that does not exist.
     *
     * @throws SecurityException if the user may not write consultations of the patient that the form names
     */
    Target resolve(LoggedInInfo user, ConsultationRequestForm form) {
        Integer demographicId = number(form.demographicNo());
        if (demographicId == null) {
            return Target.refused(Target.INVALID_DEMOGRAPHIC);
        }
        requireWrite(user, demographicId);
        Integer number = number(form.requestId());
        if (number == null) {
            return Target.refused(Target.INVALID_REQUEST);
        }
        int requestId = number;
        ConsultationRequest stored = consultationRequestDao.find(requestId);
        if (stored == null || !Objects.equals(stored.getDemographicId(), demographicId)) {
            logger.error("Consultation request unavailable for update: {}", requestId);
            return Target.refused(Target.UNAVAILABLE);
        }
        return new Target(requestId, demographicId, null);
    }

    static Integer number(String text) {
        try {
            return Integer.valueOf(text);
        } catch (NumberFormatException _) {
            logger.error("Invalid number in the form of a consultation request: {}", LogSafe.sanitize(text));
            return null;
        }
    }
}
