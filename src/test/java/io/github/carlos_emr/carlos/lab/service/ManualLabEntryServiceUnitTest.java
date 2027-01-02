/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 * <p>
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.service;

import java.sql.Timestamp;
import java.util.Date;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.model.Lab;
import io.github.carlos_emr.carlos.commn.model.LabTest;
import io.github.carlos_emr.carlos.lab.ca.all.util.CMLLabHL7Generator;
import io.github.carlos_emr.carlos.lab.ca.all.util.Utilities;
import io.github.carlos_emr.carlos.lab.service.ManualLabEntryService.Result;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

/** A report that was typed in is stored only if its message says the same as the form. */
@Tag("unit")
@Tag("lab")
@DisplayName("Storing a laboratory report that was typed in")
class ManualLabEntryServiceUnitTest extends CarlosUnitTestBase {

    private static final String NOT_READ_BACK = "oscarMDS.createLab.validation.notReadBack";
    private static final String NOT_STORED = "oscarMDS.createLab.submitError";

    /** The same moment as in the messages below: 3 April 2026, 10:00. */
    private static final Date MOMENT = Timestamp.valueOf("2026-04-03 10:00:00");

    private final ManualLabEntryService labs = new ManualLabEntryService(
            mock(io.github.carlos_emr.carlos.commn.dao.FileUploadCheckDao.class),
            mock(io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao.class),
            mock(org.springframework.transaction.PlatformTransactionManager.class),
            mock(io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader.class),
            mock(io.github.carlos_emr.carlos.lab.ca.all.upload.RepeatedLabReport.class),
            mock(io.github.carlos_emr.carlos.integration.hl7.handlers.PhsStarHandlerFactory.class));
    private Lab lab;

    @BeforeEach
    void typeReport() {
        lab = new Lab();
        lab.setLabName("CML");
        lab.setAccession("ACC001");
        lab.setLabReqDate(MOMENT);
        lab.setLastName("Test");
        lab.setFirstName("Patient");
        lab.setHin("1234567890");
        lab.setSex("M");
        lab.setDob(Timestamp.valueOf("1990-01-01 00:00:00"));
        lab.setPhone("555-0100");
        lab.setBillingNo("B001");
        lab.setProviderLastName("Doc");
        lab.setProviderFirstName("Test");
        lab.setCc("");
        addTest(1);
    }

    private LabTest addTest(int number) {
        LabTest test = new LabTest();
        test.setDate(MOMENT);
        test.setName("Test " + number);
        test.setCodeValue("value " + number);
        test.setCodeUnit("unit " + number);
        test.setFlag(number % 2 == 0 ? "A" : "N");
        lab.getTests().add(test);
        return test;
    }

    private Result submit() {
        LoggedInInfo user = mock(LoggedInInfo.class);
        return labs.submit(lab, user, "192.0.2.1");
    }

    private Result submitAs(String message) {
        try (MockedStatic<CMLLabHL7Generator> generator = mockStatic(CMLLabHL7Generator.class);
             MockedStatic<Utilities> storage = mockStatic(Utilities.class)) {
            generator.when(() -> CMLLabHL7Generator.generate(any())).thenReturn(message);

            Result result = submit();

            storage.verifyNoInteractions();
            return result;
        }
    }

    @Test
    void shouldStoreNothing_withoutAMessage() {
        assertThat(submitAs(null)).isEqualTo(new Result(null, NOT_READ_BACK));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            // A note line that is not a segment: the CML parser refuses the whole message.
            "OBX|1|ST|7941^Test 1^|GENERAL|value 1|unit 1||N|||F||||20260403100000\nNTE|1|L|NOTE: first\nsecond line\n",
            // The value is cut at a separator.
            "OBX|1|ST|7941^Test 1^|GENERAL|value^ 1|unit 1||N|||F||||20260403100000\n",
            // The abnormal flag is lost.
            "OBX|1|ST|7941^Test 1^|GENERAL|value 1|unit 1|||||F||||20260403100000\n",
            // The result is lost.
            ""})
    void shouldStoreNothing_whenTheMessageCannotBeReadBack(String results) {
        assertThat(submitAs("MSH|^~\\&|CML|CML|OSCAR|OSCAR|20260403100000||ORU^R01|BAR1|P|2.3|||ER|AL\n"
                + "PID||||1234567890|Test^Patient||19900101|M|||||555-0100||||||X1234567890\n"
                + "ORC|RE|ACC001|||F|||||||B001^Doc^Test|||20260403100000\n"
                + "OBR|1|||UR^General Lab^L1^GENERAL LAB||20260403100000|20260403100000|||||||||"
                + "B001^Doc^Test||||||||LAB|F\n"
                + results)).isEqualTo(new Result(null, NOT_READ_BACK));
    }

    @ParameterizedTest
    @ValueSource(strings = {"CML", "GDML", "MDS"})
    void shouldStoreTheReport_whenEveryResultIsReadBack(String laboratory) {
        createAndRegisterMock(Hl7TextInfoDao.class);
        lab.setLabName(laboratory);
        LabTest first = lab.getTests().getFirst();
        first.setCodeValue(" 10^5  CFU. ");
        first.setFlag("");
        first.setNotes("first\r\nsecond | line");
        addTest(2).setCodeValue("");

        try (MockedStatic<Utilities> storage = mockStatic(Utilities.class)) {
            // Without a path the file was not written, which ends the work here.
            assertThat(submit()).isEqualTo(new Result(null, NOT_STORED));

            storage.verify(() -> Utilities.saveFile(any(), any()));
        }
    }

    @Test
    void shouldKeepThePatientOutOfTheLog_forEachEnd() {
        createAndRegisterMock(Hl7TextInfoDao.class);

        try (LogCapture logs = LogCapture.forLogger(ManualLabEntryService.class);
             LogCapture checks = LogCapture.forLogger(ManualLabMessageValidator.class)) {
            try (MockedStatic<Utilities> storage = mockStatic(Utilities.class)) {
                submit();
            }
            submitAs("MSH|^~\\&|private-sender|CML|OSCAR|OSCAR|20260403100000||ORU^R01|BAR1|P|2.3|||ER|AL\n"
                    + "PID||||1234567890|");

            assertThat(logs.messages()).hasSize(2);
            assertThat(String.join("\n", logs.messages()) + String.join("\n", checks.messages()))
                    .doesNotContain("private-sender", "BAR1", "Test^Patient", "Patient", "1234567890", "19900101",
                            "1990", "555-0100", "ACC001", "B001");
        }
    }
}
