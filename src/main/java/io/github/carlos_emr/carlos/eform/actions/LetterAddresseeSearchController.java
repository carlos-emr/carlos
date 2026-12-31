/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.actions;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestParam;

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
@Controller
public class LetterAddresseeSearchController {

    private static final int SHORTEST_KEYWORD = 2;

    private final ProfessionalSpecialistDao specialists;

    public LetterAddresseeSearchController(ProfessionalSpecialistDao specialists) {
        this.specialists = specialists;
    }

    /** What the editor of a letter puts into the letter. The clinic's own notes about a specialist are not part of it. */
    private record Addressee(Integer id, String firstName, String lastName, String streetAddress, String fax) {

        static Addressee of(ProfessionalSpecialist specialist) {
            return new Addressee(specialist.getId(), StringUtils.trimToEmpty(specialist.getFirstName()),
                    StringUtils.trimToEmpty(specialist.getLastName()),
                    StringUtils.trimToEmpty(specialist.getStreetAddress()),
                    StringUtils.trimToEmpty(specialist.getFaxNumber()));
        }
    }

    // The address must not end in .json: such addresses are files.
    @GetOrPostMapping("/eform/searchLetterAddressee")
    @RequiresPrivilege("_con")
    public void search(@RequestParam(defaultValue = "") String keyword, HttpServletResponse response) throws IOException {
        String wanted = keyword.trim();
        List<Addressee> found = wanted.length() < SHORTEST_KEYWORD ? List.of()
                : specialists.search(wanted).stream().filter(specialist -> !specialist.getHideFromView())
                        .map(Addressee::of).toList();
        JsonResponseWriter.write(response, found);
    }
}
