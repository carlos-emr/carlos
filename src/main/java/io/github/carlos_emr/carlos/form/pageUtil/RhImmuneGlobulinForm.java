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
 * Modifications by CARLOS Contributors, 2026: from FrmFormRHPreventionController and FrmFormAddRHWorkFlowController.
 */
package io.github.carlos_emr.carlos.form.pageUtil;

import java.lang.reflect.RecordComponent;
import java.util.Properties;

/**
 * The RH form as its page sends it. Each field has the name of its column in {@code formRhImmuneGlobulin}. A box that is
 * not ticked is not sent.
 *
 * @param workflowId the pregnancy, or nothing for the one that is open
 * @param state      the new state of the pregnancy, or nothing to leave it as it is
 */
public record RhImmuneGlobulinForm(
        String demographic_no, String formCreated, String workflowId, String state, String dateOfReferral, String edd,
        String motherSurname, String motherFirstname, String dob, String motherHIN, String motherVC,
        String motherAddress, String motherCity, String motherProvince, String motherPostalCode, String motherABO,
        String motherRHtype, String hospitalForDelivery, String refPhySurname, String refPhyFirstname,
        String refPhyAddress, String refPhyCity, String refPhyProvince, String refPhyPostalCode, String refPhyPhone,
        String refPhyFax, String comments, String obsHisG, String obsHisP, String obsHisT, String obsHisA,
        String obsHisL, String obsHisTubMolPregYes, String obsHisTubMolPregNo, String obsHisMisAbortionYes,
        String obsHisMisAbortionNo, String obsHisReceiveAntiDYes, String obsHisReceiveAntiDNo,
        String motherAntibodies, String fatherABO, String fatherRHtype, String pmHisBlClDisordersYes,
        String pmHisBlClDisordersNo, String pmHisBlClDisordersComment, String pmHisBlPlTransfusYes,
        String pmHisBlPlTransfusNo, String pmHisBlPlTransfusComment, String allReactionsYes, String allReactionsNo,
        String allReactionsComment, String curPregDueDateChangeYes, String curPregDueDateChangeNo,
        String curPregProceduresYes, String curPregProceduresNo, String curPregProceduresComment,
        String curPregBleedingYes, String curPregBleedingNo, String curPregBleedingComment,
        String curPregBleedingContYes, String curPregBleedingContNo, String curPregTraumaYes, String curPregTraumaNo,
        String curPregAntiDYes, String curPregAntiDNo, String curPregAntiDComment, String curPregAntiDReactionYes,
        String curPregAntiDReactionNo, String curPregBloodDrawnYes, String curPregBloodDrawnNo,
        String curPregDueDateChangeComment, String famPhySurname, String famPhyFirstname, String famPhyAddress,
        String famPhyCity, String famPhyProvince, String famPhyPostalCode, String famPhyPhone, String famPhyFax) {

    /** @return what was sent, by the names of the columns */
    public Properties columns() {
        Properties columns = new Properties();
        for (RecordComponent column : RhImmuneGlobulinForm.class.getRecordComponents()) {
            try {
                if (column.getAccessor().invoke(this) instanceof String value) {
                    columns.setProperty(column.getName(), value);
                }
            } catch (ReflectiveOperationException impossible) {
                throw new IllegalStateException(impossible);
            }
        }
        return columns;
    }
}
