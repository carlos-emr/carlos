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
package io.github.carlos_emr.carlos.chartspace;

import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayEForm2Action;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Data logic of the ChartSpace eForms block (#4349).
 *
 * <p>Lists what the legacy eChart's eForms box lists ({@link EctDisplayEForm2Action}): the patient's
 * current eForms (the newest 100, as the legacy box caps them), without the ones whose role type
 * the user's roles may not see ({@link EctDisplayEForm2Action#filterRoles}, the same check with the
 * same provider number and live active roles) and without superseded copies of "show latest only"
 * forms. Each row is "Form: subject", dated by the form date, opening the saved eForm.</p>
 *
 * <p>A login without a provider number fails closed: no role-restricted eForm is listed.
 * {@link ChartSpaceAddActions} links eligible users to the legacy eForm picker.</p>
 *
 * @since 2026-11-30
 */
@Service
public class EFormBlockLoader implements ChartSpaceBlockLoader {

    /** The block's id in the layout, the page and {@code encounter/chartspace/block?id=}. */
    public static final String BLOCK_ID = "eforms";

    /** The legacy box's cap: some clinics keep one eForm per call, so a patient can have thousands. */
    static final int MAX_ROWS = 100;

    private final SecurityInfoManager securityInfoManager;
    private final EFormReads reads;

    @Autowired
    public EFormBlockLoader(SecurityInfoManager securityInfoManager) {
        this(securityInfoManager, new LegacyEFormReads(securityInfoManager));
    }

    /** Test seam: {@code reads} replaces the eForm reads. */
    EFormBlockLoader(SecurityInfoManager securityInfoManager, EFormReads reads) {
        this.securityInfoManager = securityInfoManager;
        this.reads = reads;
    }

    @Override
    public String blockId() {
        return BLOCK_ID;
    }

    @Override
    public RowBlockDto load(LoggedInInfo info, int demographicNo) {
        if (!securityInfoManager.hasPrivilege(info, "_eform", "r", String.valueOf(demographicNo))) {
            return new RowBlockDto(BlockStatus.NO_ACCESS, List.of());
        }
        List<EFormData> visible = reads.allowedFor(reads.currentEForms(demographicNo), info);
        List<RowBlockDto.Row> rows = new ArrayList<>();
        for (EFormData form : visible) {
            if (form.isShowLatestFormOnly() && !reads.isLatestOfShowLatestOnly(form.getId())) {
                continue;
            }
            String subject = form.getSubject() == null ? "" : form.getSubject();
            rows.add(new RowBlockDto.Row(form.getFormName() + ": " + subject, "",
                    RowBlockDto.isoDay(form.getFormDate()), "",
                    form.getId() == null ? "" : "/eform/efmshowform_data?fdid=" + form.getId(), List.of(),
                    List.of(new RowBlockDto.Detail("form", form.getFormName()), new RowBlockDto.Detail("subject", subject))));
        }
        return RowBlockDto.of(rows);
    }

    /** The reads the block makes, so a unit test can supply them. */
    interface EFormReads {

        List<EFormData> currentEForms(int demographicNo);

        /** The forms whose role type {@code login} may see, as the legacy box filters them. */
        List<EFormData> allowedFor(List<EFormData> forms, LoggedInInfo login);

        boolean isLatestOfShowLatestOnly(Integer fdid);
    }

    /** The legacy box's reads. */
    static final class LegacyEFormReads implements EFormReads {

        @Override
        public List<EFormData> currentEForms(int demographicNo) {
            return EFormUtil.listPatientEformsCurrent(demographicNo, true, 0, MAX_ROWS);
        }

        private final SecurityInfoManager securityInfoManager;

        LegacyEFormReads(SecurityInfoManager securityInfoManager) {
            this.securityInfoManager = securityInfoManager;
        }

        /**
         * As the legacy box (#6958): the login's provider number and live active roles. A login
         * without a provider number sees no role-restricted eForm.
         */
        @Override
        public List<EFormData> allowedFor(List<EFormData> forms, LoggedInInfo login) {
            String providerNo = login == null ? null : login.getLoggedInProviderNo();
            if (providerNo == null || providerNo.isBlank()) {
                return forms.stream().filter(form -> form.getRoleType() == null || form.getRoleType().isEmpty())
                        .toList();
            }
            return EctDisplayEForm2Action.filterRoles(forms,
                    OscarRoleObjectPrivilege.providerGroup(securityInfoManager, providerNo),
                    OscarRoleObjectPrivilege.resolveActiveRoleNames(securityInfoManager, login));
        }

        @Override
        public boolean isLatestOfShowLatestOnly(Integer fdid) {
            return EFormUtil.isLatestShowLatestFormOnlyPatientForm(fdid);
        }
    }
}
