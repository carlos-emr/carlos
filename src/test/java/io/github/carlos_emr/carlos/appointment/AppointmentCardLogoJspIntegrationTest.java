/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.appointment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.appointment.web.AppointmentCardController;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspAccountRights;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.sql.Date;
import java.sql.Time;
import javax.imageio.ImageIO;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.context.WebApplicationContext;

@Tag("integration")
@Tag("appointment")
class AppointmentCardLogoJspIntegrationTest {
    private static final String CARD = "/WEB-INF/jsp/appointment/appointmentviewrecordcard.jsp";
    private static final String LOGO = "CLINIC_LOGO_FILE";

    @Test
    void shouldPrintContactDetailsAcrossTheCard_unlessTheClinicSuppliesALogo(@TempDir Path directory) throws Exception {
        Appointment visit = new Appointment();
        visit.setProviderNo(JspAccountRights.PROVIDER_NO);
        visit.setName("FAKE-VISIT");
        visit.setAppointmentDate(Date.valueOf("2027-03-15"));
        visit.setStartTime(Time.valueOf("10:00:00"));
        OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
        when(appointments.find(1)).thenReturn(visit);
        Clinic clinic = mock(Clinic.class);
        when(clinic.getClinicAddress()).thenReturn("1 Example Lane");
        when(clinic.getClinicPhone()).thenReturn("613-555-0144");
        ClinicDAO clinics = mock(ClinicDAO.class);
        when(clinics.getClinic()).thenReturn(clinic);
        JspAccountRights account = new JspAccountRights();
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_appointment"), eq("r"), nullable(String.class))).thenReturn(true);
        CarlosProperties settings = CarlosProperties.getInstance();
        Object previous = settings.remove(LOGO);
        try (var server = JspRenderServer.builder(directory).jsp(CARD).grantRole("doctor", "r", rights)
                .controller(AppointmentCardController.class, () -> new AppointmentCardController(appointments))
                .bean(ClinicDAO.class, clinics)
                .bean(ProviderDao.class, mock(ProviderDao.class))
                .bean(UserPropertyDAO.class, mock(UserPropertyDAO.class))
                .start()) {
            Element plain = contactRow(server, account);
            assertThat(plain.select("img")).isEmpty();
            assertThat(plain.children()).hasSize(1);
            assertThat(plain.child(0).attr("colspan")).isEqualTo("2");

            Path image = directory.resolve("clinic.png");
            ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", image.toFile());
            settings.setProperty(LOGO, image.toString());
            Element branded = contactRow(server, account);
            assertThat(branded.children()).hasSize(2);
            assertThat(branded.child(0).select("img").eachAttr("src"))
                    .containsExactly(JspRenderServer.CONTEXT_PATH + "/imageRenderingServlet?source=clinic_logo");
        } finally {
            if (previous == null) settings.remove(LOGO);
            else settings.put(LOGO, previous);
        }
    }

    private static Element contactRow(JspRenderServer server, JspAccountRights account) throws Exception {
        var card = server.open("/appointment/appointmentviewrecordcard").parameter("appointment_no", "1").render(request -> {
            account.signIn(request);
            request.getServletContext().setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE,
                    mock(WebApplicationContext.class));
        }).assertOk().document();
        Element row = card.expectFirst("table table tr");
        assertThat(row.text()).contains("1 Example Lane", "613-555-0144");
        return row;
    }
}
