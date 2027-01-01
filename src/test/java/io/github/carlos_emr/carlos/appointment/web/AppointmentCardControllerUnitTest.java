/*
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
package io.github.carlos_emr.carlos.appointment.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.appointment.service.AppointmentCardSaveService;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@Tag("unit")
@Tag("appointment")
@DisplayName("Card and receipt of an appointment")
class AppointmentCardControllerUnitTest {
    private static final String CARD = "/appointment/appointmentviewrecordcard";
    private static final String CARD_PAGE = "/WEB-INF/jsp/appointment/appointmentviewrecordcard.jsp";
    private static final String PRINT = "/appointment/appointmentaddrecordprint";
    private static final String PRINT_PAGE = "/WEB-INF/jsp/appointment/appointmentaddrecordprint.jsp";

    private final OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
    private final AppointmentCardViewModelAssembler cardAssembler = mock(AppointmentCardViewModelAssembler.class);
    private final AppointmentCardSaveService cardSaveService = mock(AppointmentCardSaveService.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final Appointment appointment = new Appointment();
    private final AppointmentCardViewModel cardPage = new AppointmentCardViewModel(
            false, "Dr. FAKE Name", "Family", "1 Example St", "Toronto", "ON", "M5V 1A1",
            "416-555-0100", "416-555-0101", "FAKE Patient", "Mon, 15 Mar 2027", "10:00 AM");
    private final AppointmentReceiptViewModel receiptPage = new AppointmentReceiptViewModel("FAKE Printer", true, "11");
    private final AppointmentAddPrintViewModel printPage = new AppointmentAddPrintViewModel(true, "999998", "2027-03-15");
    private PageServletFixture pages;

    @BeforeEach
    void startServlet() {
        when(rights.hasPrivilege(any(), eq("_appointment"), any(), isNull())).thenReturn(true);
        when(appointments.find(11)).thenReturn(appointment);
        when(cardAssembler.assemble(appointment)).thenReturn(cardPage);
        when(cardAssembler.assembleReceipt("999998", "11")).thenReturn(receiptPage);
        when(cardSaveService.addAndPrint(any(), any())).thenReturn(printPage);
        pages = PageServletFixture.with(rights, AppointmentCardController.class,
                () -> new AppointmentCardController(appointments, cardAssembler, cardSaveService));
    }

    @AfterEach
    void stopServlet() {
        pages.close();
    }

    private MockHttpServletResponse open(String method, String address, String name, String value) throws Exception {
        MockHttpServletRequest request = pages.signedIn(method, address);
        if (value != null) {
            request.setParameter(name, value);
        }
        return pages.send(request);
    }

    @Test
    void shouldGiveTheCardViewModelToThePage_ofTheCard() throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", CARD);
        request.setParameter("appointment_no", "11");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(CARD_PAGE);

        assertThat(request.getAttribute("page")).isSameAs(cardPage);
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL, 400", "'', 400", "abc, 400", "12, 404"}, nullValues = "NULL")
    void shouldPrintNoCard_withoutAnAppointment(String number, int status) throws Exception {
        MockHttpServletResponse response = open("GET", CARD, "appointment_no", number);

        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getForwardedUrl()).isNotEqualTo(CARD_PAGE);
    }

    @Test
    void shouldShowTheReceipt_inItsWindow() throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", "/appointment/printappointment");
        request.setParameter("appointment_no", "11");

        assertThat(pages.send(request).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/appointment/printappointment.jsp");
        assertThat(request.getAttribute("page")).isSameAs(receiptPage);
    }

    @Test
    void shouldBookAndPrint_onlyByPost() throws Exception {
        assertThat(open("POST", PRINT, "demographic_no", "").getForwardedUrl()).isEqualTo(PRINT_PAGE);
        assertThat(open("GET", PRINT, "demographic_no", "").getStatus()).isEqualTo(405);
    }

    /** The right for appointments holds for every patient. */
    @ParameterizedTest
    @CsvSource(value = {"NULL", "''", "0", "42", "042"}, nullValues = "NULL")
    void shouldBookAndPrint_forAnyPatientOrNone(String patient) throws Exception {
        assertThat(open("POST", PRINT, "demographic_no", patient).getForwardedUrl()).isEqualTo(PRINT_PAGE);
    }

    /** The page books and prints: a refusal must come before it. */
    @ParameterizedTest
    @ValueSource(strings = {" ", " 42", "+42", "-42", "42a", "\u0664\u0662", "99999999999"})
    void shouldBookNothing_whenThePatientIsNoPlainNumber(String patient) throws Exception {
        MockHttpServletResponse response = open("POST", PRINT, "demographic_no", patient);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getForwardedUrl()).isNotEqualTo(PRINT_PAGE);
    }

    @ParameterizedTest
    @CsvSource({"GET, " + CARD + ", r", "GET, /appointment/printappointment, r", "POST, " + PRINT + ", w"})
    void shouldRefuse_withoutTheRightForAppointments(String method, String address, String right) throws Exception {
        when(rights.hasPrivilege(any(), eq("_appointment"), eq(right), isNull())).thenReturn(false);

        assertThat(open(method, address, "appointment_no", "11").getStatus()).isEqualTo(403);
    }

    private MockHttpServletResponse logo(String configured) throws Exception {
        CarlosProperties settings = CarlosProperties.getInstance();
        Object before = settings.setProperty("CLINIC_LOGO_FILE", configured);
        try {
            return pages.send(pages.signedIn("GET", "/appointment/ClinicLogo"));
        } finally {
            if (before == null) {
                settings.remove("CLINIC_LOGO_FILE");
            } else {
                settings.put("CLINIC_LOGO_FILE", before);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"png", "jpeg", "gif"})
    void shouldSendTheLogoOfTheClinic_withItsType(String format, @TempDir Path directory) throws Exception {
        Path file = directory.resolve("logo.bin");
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), format, file.toFile());

        MockHttpServletResponse response = logo(file.toString());

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("image/" + format);
        assertThat(response.getContentAsByteArray()).containsExactly(Files.readAllBytes(file));
    }

    @Test
    void shouldSendNoPage_whenTheLogoIsNoPicture(@TempDir Path directory) throws Exception {
        Path file = Files.writeString(directory.resolve("logo.png"), "<html><body>FAKE</body></html>");

        assertThat(logo(file.toString()).getContentType()).startsWith("image/jpeg");
    }

    @Test
    void shouldAnswerNotFound_withoutALogo(@TempDir Path directory) throws Exception {
        assertThat(logo("  ").getStatus()).isEqualTo(404);
        assertThat(logo(directory.resolve("FAKE-missing.png").toString()).getStatus()).isEqualTo(404);
    }
}
