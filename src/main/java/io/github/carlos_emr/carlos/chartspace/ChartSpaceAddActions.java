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

import com.fasterxml.jackson.annotation.JsonInclude;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.form.engine.history.ChartForms;
import io.github.carlos_emr.carlos.integration.launch.service.ContextualLaunchService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.util.plugin.IsPropertiesOn;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * The legacy chart's add commands for successfully read ChartSpace blocks. The links only open
 * existing editors. Each editor still enforces its own access and save rules.
 */
@Component
public class ChartSpaceAddActions {

    // Alongside the legacy navbar's optional command override, require the destination's write
    // privilege. Forms have individual rights, checked by the form engine when building its offers.
    private static final Map<String, String> RIGHTS = Map.ofEntries(
            Map.entry(AllergyBlockLoader.BLOCK_ID, "_allergy"),
            Map.entry(MedicationBlockLoader.BLOCK_ID, "_rx"),
            Map.entry(PreventionBlockLoader.BLOCK_ID, "_prevention"),
            Map.entry(TicklerBlockLoader.BLOCK_ID, "_tickler"),
            Map.entry(ConsultationBlockLoader.BLOCK_ID, "_con"),
            Map.entry(EconsultBlockLoader.BLOCK_ID, "_con"),
            Map.entry(DocumentBlockLoader.BLOCK_ID, "_edoc"),
            Map.entry(EFormBlockLoader.BLOCK_ID, "_eform"),
            Map.entry(MeasurementBlockLoader.BLOCK_ID, "_measurement"),
            Map.entry(FamilyDoctorBlockLoader.BLOCK_ID, "_demographic"),
            Map.entry(HealthCareTeamBlockLoader.BLOCK_ID, "_demographic"),
            Map.entry(DiseaseRegistryBlockLoader.BLOCK_ID, "_dxresearch"),
            Map.entry(MessengerBlockLoader.BLOCK_ID, "_msg"),
            Map.entry(DecisionSupportBlockLoader.BLOCK_ID, "_newCasemgmt.decisionSupportAlerts"));

    private final SecurityInfoManager security;
    private final OscarAppointmentDao appointments;
    private final MeasurementGroupStyleDao groups;
    private final ObjectProvider<ContextualLaunchService> launchService;

    public ChartSpaceAddActions(SecurityInfoManager security, OscarAppointmentDao appointments,
                                MeasurementGroupStyleDao groups, ObjectProvider<ContextualLaunchService> launchService) {
        this.security = security;
        this.appointments = appointments;
        this.groups = groups;
        this.launchService = launchService;
    }

    /** A direct link, a labelled menu option, or an editor already hosted by this chart. */
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    record Choice(String path, String label, String editor) { }

    List<Choice> forBlock(ChartSpaceBlockLoader loader, ChartSpaceBlockContext context, ChartSpaceBlockData data) {
        var login = context.loggedInInfo();
        String patient = String.valueOf(context.demographicNo());
        if (loader instanceof CppNoteBlockLoader cpp) {
            return security.hasPrivilegeReadOnly(login, "_eChart", SecurityInfoManager.WRITE, patient)
                    && OscarRoleObjectPrivilege.mayOfferWrite(security, login, "_casemgmt.notes", "_" + cpp.issueCode(), patient)
                    ? List.of(new Choice(null, null, "cpp")) : List.of();
        }
        String id = loader.blockId();
        String right = RIGHTS.get(id);
        if (right == null && !(data instanceof FormBlockLoader.Loaded)) {
            return List.of();
        }
        String module = LegacyNavbarCommands.gateObject(id).orElseThrow();
        if (!OscarRoleObjectPrivilege.mayOfferWrite(security, login, "_eChart", module, patient)
                || (right != null && !security.hasPrivilegeReadOnly(login, right, SecurityInfoManager.WRITE, patient))) {
            return List.of();
        }

        String provider = encode(login.getLoggedInProviderNo());
        return switch (id) {
            // Reuse the page's chosen Rx editor, including its chart context and paste integration.
            case MedicationBlockLoader.BLOCK_ID, AllergyBlockLoader.BLOCK_ID -> List.of(new Choice(null, null, "rx"));
            case PreventionBlockLoader.BLOCK_ID -> link("/prevention/ViewPreventionIndex?demographic_no=" + patient);
            case TicklerBlockLoader.BLOCK_ID -> link("/tickler/ViewAddTickler?bFirstDisp=false&demographic_no="
                    + patient + "&parentAjaxId=tickler");
            case ConsultationBlockLoader.BLOCK_ID -> link("/encounter/oscarConsultationRequest/ViewConsultationFormRequest?de="
                    + patient + "&teamVar=" + context.visitParameter(appointments, "appNo"));
            case EconsultBlockLoader.BLOCK_ID -> launchService.getObject().isEnabled()
                    ? link("/econsult?demographicNo=" + patient) : List.of();
            case EFormBlockLoader.BLOCK_ID -> link("/eform/efmformslistadd?demographic_no=" + patient
                    + context.visitParameter(appointments, "appointment") + "&parentAjaxId=eforms");
            case DocumentBlockLoader.BLOCK_ID -> link(IsPropertiesOn.propertiesOn("inboxmnger")
                    ? "/mod/docmgmtComp/FileUpload?method=newupload&demographic_no=" + patient
                    : "/documentManager/ViewDocumentReport?function=demographic&doctype=lab&functionid="
                    + patient + "&mode=add&parentAjaxId=docs");
            case MessengerBlockLoader.BLOCK_ID -> link("/messenger/SendDemoMessage?demographic_no=" + patient);
            case DiseaseRegistryBlockLoader.BLOCK_ID -> link("/oscarResearch/dxresearch/setupDxResearch?demographicNo="
                    + patient + "&providerNo=" + provider + "&quickList=");
            case FamilyDoctorBlockLoader.BLOCK_ID -> link("/demographic/DemographicEdit?demographic_no=" + patient);
            case HealthCareTeamBlockLoader.BLOCK_ID -> link(HealthCareTeamBlockLoader.usesCareTeamEditor()
                    ? "/demographic/ViewManageHealthCareTeam?view=detached&demographicNo=" + patient
                    : "/demographic/Contact?method=manage&demographic_no=" + patient);
            case DecisionSupportBlockLoader.BLOCK_ID -> link("/encounter/decisionSupport/guidelineAction?method=list&provider_no="
                    + provider + "&demographic_no=" + patient + "&parentAjaxId=Guidelines");
            case MeasurementBlockLoader.BLOCK_ID -> groups.findAll().stream().map(group -> group.getGroupName())
                    .filter(name -> name != null && !name.isBlank())
                    .map(name -> new Choice("/encounter/oscarMeasurements/SetupMeasurements?demographicNo="
                            + patient + "&groupName=" + encode(name), name, null)).toList();
            case FormBlockLoader.BLOCK_ID -> forms((FormBlockLoader.Loaded) data,
                    "&provNo=" + provider + "&parentAjaxId=forms" + context.visitParameter(appointments, "appointmentNo"));
            default -> List.of();
        };
    }

    private static List<Choice> forms(FormBlockLoader.Loaded forms, String suffix) {
        return forms.offers().stream().filter(ChartForms.Offer::writable)
                .filter(offer -> offer.url().startsWith("/") && !offer.url().startsWith("//") && !offer.url().contains("\\"))
                .sorted(Comparator.comparing(ChartForms.Offer::label, EctFormData.CHART_ORDER))
                .map(offer -> new Choice(offer.url() + suffix, offer.label(), null)).toList();
    }

    private static List<Choice> link(String path) {
        return List.of(new Choice(path, null, null));
    }

    private static String encode(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }
}
