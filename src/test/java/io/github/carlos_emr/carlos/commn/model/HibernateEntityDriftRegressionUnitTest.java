/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.commn.model;

import io.github.carlos_emr.carlos.PMmodule.model.ClientReferral;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramFunctionalUser;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramQueue;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Wcb;
import io.github.carlos_emr.carlos.commn.model.converter.LegacyCharZeroOneBooleanConverter;
import io.github.carlos_emr.carlos.form.model.FormBooleanValue;
import io.github.carlos_emr.carlos.form.model.FormValuePK;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Transient;
import org.hibernate.annotations.NotFound;
import org.hibernate.annotations.NotFoundAction;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit regression tests for Hibernate 7 entity mapping and schema drift fixes (#6912).
 *
 * @since 2026-12-13
 */
@DisplayName("Hibernate 7 entity drift regressions (#6912)")
@Tag("unit")
@Tag("fast")
class HibernateEntityDriftRegressionUnitTest {

    @Test
    @DisplayName("FormValuePK should implement value-based equals and hashCode for FormBooleanValue")
    void shouldCompareByValue_whenFormValuePkUsedAsCompositeKey() {
        FormValuePK pk1 = new FormValuePK("formA", 42, "fieldX");
        FormValuePK pk2 = new FormValuePK("formA", 42, "fieldX");
        FormValuePK pkDifferent = new FormValuePK("formA", 43, "fieldX");

        assertThat(pk1).isEqualTo(pk2).hasSameHashCodeAs(pk2);
        assertThat(pk1).isNotEqualTo(pkDifferent);

        FormBooleanValue val1 = new FormBooleanValue();
        val1.setId(pk1);
        val1.setValue(true);

        FormBooleanValue val2 = new FormBooleanValue();
        val2.setId(pk2);
        val2.setValue(false);

        Set<FormBooleanValue> set = new HashSet<>();
        set.add(val1);
        assertThat(set).contains(val2);
    }

    @Test
    @DisplayName("LegacyCharZeroOneBooleanConverter should map booleans to char '1'/'0' and tolerate nulls")
    void shouldMapBetweenBooleanAndCharZeroOne_forLegacyCharZeroOneBooleanConverter() {
        LegacyCharZeroOneBooleanConverter converter = new LegacyCharZeroOneBooleanConverter();

        assertThat(converter.convertToDatabaseColumn(Boolean.TRUE)).isEqualTo("1");
        assertThat(converter.convertToDatabaseColumn(Boolean.FALSE)).isEqualTo("0");
        assertThat(converter.convertToDatabaseColumn(null)).isEqualTo("0");

        assertThat(converter.convertToEntityAttribute("1")).isTrue();
        assertThat(converter.convertToEntityAttribute("true")).isTrue();
        assertThat(converter.convertToEntityAttribute("0")).isFalse();
        assertThat(converter.convertToEntityAttribute("false")).isFalse();
        assertThat(converter.convertToEntityAttribute("")).isFalse();
        assertThat(converter.convertToEntityAttribute(null)).isFalse();
    }

    @Test
    @DisplayName("DemographicExt, DemographicExtArchive, and Relationships should safely hydrate NULL char(1) flags")
    void shouldDefaultFalseAndUseConverter_whenCharZeroOneFlagsAreNull() throws Exception {
        DemographicExt ext = new DemographicExt();
        Field extHidden = DemographicExt.class.getDeclaredField("hidden");
        extHidden.setAccessible(true);
        extHidden.set(ext, null);
        assertThat(ext.isHidden()).isFalse();
        assertThat(extHidden.getAnnotation(Convert.class).converter())
                .isEqualTo(LegacyCharZeroOneBooleanConverter.class);

        DemographicExtArchive extArchive = new DemographicExtArchive();
        Field archiveHidden = DemographicExtArchive.class.getDeclaredField("hidden");
        archiveHidden.setAccessible(true);
        archiveHidden.set(extArchive, null);
        assertThat(extArchive.isHidden()).isFalse();
        assertThat(archiveHidden.getAnnotation(Convert.class).converter())
                .isEqualTo(LegacyCharZeroOneBooleanConverter.class);

        Relationships rel = new Relationships();
        Field relDeleted = Relationships.class.getDeclaredField("deleted");
        relDeleted.setAccessible(true);
        relDeleted.set(rel, null);
        assertThat(rel.getDeleted()).isFalse();
        assertThat(relDeleted.getAnnotation(Convert.class).converter())
                .isEqualTo(LegacyCharZeroOneBooleanConverter.class);
    }

    @Test
    @DisplayName("Nullable legacy primitive columns should hydrate NULL safely without throwing")
    void shouldHydrateNullColumnsSafely_whenLegacyRowsContainNulls() throws Exception {
        Appointment appt = new Appointment();
        Field apptDemo = Appointment.class.getDeclaredField("demographicNo");
        apptDemo.setAccessible(true);
        apptDemo.set(appt, null);
        assertThat(appt.getDemographicNo()).isZero();

        AppointmentArchive apptArchive = new AppointmentArchive();
        Field archiveDemo = AppointmentArchive.class.getDeclaredField("demographicNo");
        archiveDemo.setAccessible(true);
        archiveDemo.set(apptArchive, null);
        assertThat(apptArchive.getDemographicNo()).isZero();

        ConsultationRequestArchive consultArchive = new ConsultationRequestArchive();
        Field willBook = ConsultationRequestArchive.class.getDeclaredField("patientWillBook");
        willBook.setAccessible(true);
        willBook.set(consultArchive, null);
        assertThat(consultArchive.isPatientWillBook()).isFalse();

        ClientReferral referral = new ClientReferral();
        Field refTemp = ClientReferral.class.getDeclaredField("temporaryAdmission");
        refTemp.setAccessible(true);
        refTemp.set(referral, null);
        assertThat(referral.isTemporaryAdmission()).isFalse();

        ProgramQueue queue = new ProgramQueue();
        Field queueTemp = ProgramQueue.class.getDeclaredField("temporaryAdmission");
        queueTemp.setAccessible(true);
        queueTemp.set(queue, null);
        assertThat(queue.isTemporaryAdmission()).isFalse();

        ProgramFunctionalUser pfu = new ProgramFunctionalUser();
        pfu.setUserTypeId(null);
        assertThat(pfu.getUserTypeId()).isNull();
    }

    @Test
    @DisplayName("ConsultationRequest and ConsultationRequestArchive should not join non-unique LookupListItem.value or cascade delete specialists")
    void shouldKeepLookupListItemTransientAndSafeCascade_onConsultationEntities() throws Exception {
        Field reqLookup = ConsultationRequest.class.getDeclaredField("lookupListItem");
        assertThat(reqLookup.getAnnotation(Transient.class)).isNotNull();
        assertThat(reqLookup.getAnnotation(ManyToOne.class)).isNull();

        Field archiveLookup = ConsultationRequestArchive.class.getDeclaredField("lookupListItem");
        assertThat(archiveLookup.getAnnotation(Transient.class)).isNotNull();
        assertThat(archiveLookup.getAnnotation(ManyToOne.class)).isNull();

        Field archiveSpecialist = ConsultationRequestArchive.class.getDeclaredField("professionalSpecialist");
        ManyToOne specialistMapping = archiveSpecialist.getAnnotation(ManyToOne.class);
        assertThat(specialistMapping).isNotNull();
        assertThat(specialistMapping.cascade()).containsExactly(CascadeType.MERGE);
    }

    @Test
    @DisplayName("Site.providers should not cascade ALL or REMOVE onto Provider")
    void shouldNotCascadeRemoveProviders_onSiteManyToManyMapping() throws Exception {
        Field providersField = Site.class.getDeclaredField("providers");
        ManyToMany mapping = providersField.getAnnotation(ManyToMany.class);
        assertThat(mapping).isNotNull();
        assertThat(mapping.cascade()).doesNotContain(CascadeType.ALL, CascadeType.REMOVE);
    }

    @Test
    @DisplayName("Encounter should map encounterattachment column and Admission should ignore missing team/status")
    void shouldMatchPhysicalColumnAndNotFoundAnnotations_onEncounterAndAdmission() throws Exception {
        Field encAttachment = Encounter.class.getDeclaredField("encounterAttachment");
        Column col = encAttachment.getAnnotation(Column.class);
        assertThat(col).isNotNull();
        assertThat(col.name()).isEqualTo("encounterattachment");

        Field admTeam = Admission.class.getDeclaredField("team");
        Field admStatus = Admission.class.getDeclaredField("clientStatus");
        assertThat(admTeam.getAnnotation(NotFound.class).action()).isEqualTo(NotFoundAction.IGNORE);
        assertThat(admStatus.getAnnotation(NotFound.class).action()).isEqualTo(NotFoundAction.IGNORE);
    }

    @Test
    @DisplayName("Wcb should preserve alphanumeric and zero-padded providerNo strings")
    void shouldPreserveAlphanumericAndZeroPaddedProviderNo_onWcbEntity() {
        Wcb wcb = new Wcb();
        assertThat(wcb.getProviderNo()).isEmpty();

        wcb.setProviderNo("DR01");
        assertThat(wcb.getProviderNo()).isEqualTo("DR01");

        wcb.setProviderNo("00047");
        assertThat(wcb.getProviderNo()).isEqualTo("00047");

        wcb.setProviderNo(null);
        assertThat(wcb.getProviderNo()).isEmpty();
    }
}
