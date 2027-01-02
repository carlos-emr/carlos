// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;
import java.util.NoSuchElementException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/** Takes one hospital report off a consultation request while the request is open, without saving its form. */
@Controller
public class ConsultationHrmDetachController {

    private final ConsultationHrmAttachmentPersister persister;

    public ConsultationHrmDetachController(ConsultationHrmAttachmentPersister persister) {
        this.persister = persister;
    }

    /** Answers with the new version of the request, so that the open form can still be saved. */
    @PostMapping("/encounter/DetachConsultationHrm")
    @RequiresPrivilege("_con")
    public void detach(@RequestParam int requestId, @RequestParam int associationId,
                       @RequestParam(name = ConsultationEditVersion.PARAMETER, required = false) String version,
                       LoggedInInfo user, HttpServletResponse response) {
        if (requestId <= 0 || associationId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        try {
            String updated = persister.detach(user, requestId, associationId, version);
            if (updated != null) {
                response.setHeader("X-Consultation-Version", updated);
            }
        } catch (SecurityException | NoSuchElementException _) {
            // The answer does not tell whether the request or the attachment exists.
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        } catch (IllegalArgumentException _) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }
}
