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

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.encounter.display.EchartPatientDoctorResolver;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * The ChartSpace Family Doctor box (#4349): one row with the patient's family doctor, as the legacy
 * box shows it ({@code EctDisplayFamilyDoctorController}): a professional contact in the family doctor
 * role, else the master record's family doctor. The row opens the master record. Read access to the
 * patient's demographic record is required, as on the legacy box.
 *
 * @since 2026-12-03
 */
@Service
public class FamilyDoctorBlockLoader implements ChartSpaceBlockLoader {

    /** The block's id in the layout, the page and {@code encounter/chartspace/block?id=}. */
    public static final String BLOCK_ID = "familyDoctor";

    private final SecurityInfoManager securityInfoManager;
    private final DemographicManager demographicManager;
    private final EchartPatientDoctorResolver doctors;

    @Autowired
    public FamilyDoctorBlockLoader(SecurityInfoManager securityInfoManager, DemographicManager demographicManager,
                                   EchartPatientDoctorResolver doctors) {
        this.securityInfoManager = securityInfoManager;
        this.demographicManager = demographicManager;
        this.doctors = doctors;
    }

    @Override
    public String blockId() {
        return BLOCK_ID;
    }

    @Override
    public RowBlockDto load(LoggedInInfo info, int demographicNo) {
        String patient = String.valueOf(demographicNo);
        if (!securityInfoManager.hasPrivilege(info, "_demographic", "r", patient)) {
            return new RowBlockDto(BlockStatus.NO_ACCESS, List.of());
        }
        Demographic demographic = demographicManager.getDemographic(info, patient);
        String name = doctors.familyDoctorName(info, demographic);
        if (name == null || name.isBlank()) {
            return RowBlockDto.of(List.of());
        }
        return RowBlockDto.of(List.of(new RowBlockDto.Row(name.strip(), "", "", "",
                "/demographic/DemographicEdit?demographic_no=" + demographicNo, List.of())));
    }
}
