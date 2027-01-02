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

import io.github.carlos_emr.carlos.managers.ConsultationSignatureService;
import io.github.carlos_emr.carlos.managers.SignatureReference;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.commons.lang3.StringUtils;

/**
 * The signature that the form of a consultation request names.
 *
 * @param reference whether it is a stored one, one that the user has just drawn, or the stamp of a provider
 * @param submitted the text that the form sent for it
 * @param drawing the token of the drawing on the signature pad
 * @param providerNo who signs
 * @since 2026-12-31
 */
record ConsultationSubmittedSignature(SignatureReference reference, String submitted, String drawing, String providerNo) {

    static ConsultationSubmittedSignature of(ConsultationRequestForm form, LoggedInInfo user,
                                             ConsultationSignatureService signatures) {
        String submitted = StringUtils.trimToEmpty(form.signatureImg());
        String drawn = StringUtils.trimToEmpty(form.newSignatureImg());
        return new ConsultationSubmittedSignature(SignatureReference.parse(form.newSignature(), submitted, drawn), submitted,
                signatures.resolveManualSignatureRequestId(submitted, drawn),
                signatures.resolveSignatureProviderNo(form.signatureProviderNo(), form.providerNo(), user.getLoggedInProviderNo()));
    }

    /** Whether the user has just drawn it. */
    boolean isDrawn() {
        return reference.isManual();
    }
}
