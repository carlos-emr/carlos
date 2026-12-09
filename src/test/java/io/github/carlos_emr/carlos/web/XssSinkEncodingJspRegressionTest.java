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
package io.github.carlos_emr.carlos.web;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks the output context of each migrated JSP sink.
 *
 * @since 2026-12-04
 */
@Tag("unit")
@Tag("security")
class XssSinkEncodingJspRegressionTest {
    private static final Path JSP_ROOT = Path.of(System.getProperty("basedir", "."),
            "src/main/webapp/WEB-INF/jsp");

    @ParameterizedTest(name = "{0}: {1}")
    @MethodSource("sinks")
    void shouldEncodeSink_inItsOutputContext(String jsp, String rawForm, String encodedForm) throws IOException {
        String source = Files.readString(JSP_ROOT.resolve(jsp));
        assertThat(source).contains(encodedForm);
        assertThat(source.replace(encodedForm, "")).doesNotContain(rawForm);
    }

    static Stream<Arguments> sinks() {
        return Stream.of(
                Arguments.of("form/formselect.jsp",
                        "${param.savedAddSelection}\"",
                        "${carlos:forHtmlAttribute(param.savedAddSelection)}\""),
                Arguments.of("form/formselect.jsp",
                        "${param.savedDeleteSelection}\"",
                        "${carlos:forHtmlAttribute(param.savedDeleteSelection)}\""),
                Arguments.of("oscarMDS/Page.jsp",
                        "submitForward('${ searchProviderNo }', '${ param.status }')",
                        "submitForward('${carlos:forJavaScriptAttribute(searchProviderNo)}', '${carlos:forJavaScriptAttribute(param.status)}')"),
                Arguments.of("oscarMDS/Page.jsp",
                        "submitFile('${ searchProviderNo }', '${ param.status }')",
                        "submitFile('${carlos:forJavaScriptAttribute(searchProviderNo)}', '${carlos:forJavaScriptAttribute(param.status)}')"),
                Arguments.of("demographic/manageHealthCareTeam.jsp",
                        "${ param.view }View",
                        "${carlos:forHtmlAttribute(param.view)}View"),
                Arguments.of("demographic/displayHealthCareTeam.jsp",
                        "${ param.view }View",
                        "${carlos:forHtmlAttribute(param.view)}View"),
                Arguments.of("casemgmt/noteIssueList.jsp",
                        "summary${param.newNoteIdx}",
                        "summary${carlos:forHtmlAttribute(param.newNoteIdx)}"),
                Arguments.of("casemgmt/noteIssueList.jsp",
                        "observation${param.newNoteIdx}",
                        "observation${carlos:forHtmlAttribute(param.newNoteIdx)}"),
                Arguments.of("casemgmt/noteIssueList.jsp",
                        "id=\"encType${noteIndex}\"",
                        "id=\"encType${carlos:forHtmlAttribute(noteIndex)}\""),
                Arguments.of("casemgmt/noteIssueList.jsp",
                        "<select id=\"${encSelect}\"",
                        "<select id=\"${carlos:forHtmlAttribute(encSelect)}\""),
                Arguments.of("casemgmt/viewNotes.jsp",
                        "showEdit(event,'<fmt:message key=\"<%= paramTitle %>\" />'",
                        "showEdit(event,'${carlos:forJavaScriptAttribute(cppTitle)}'"),
                Arguments.of("casemgmt/viewNotes.jsp",
                        "showEdit(event,'<fmt:message key=\"${param.title}\" />'",
                        "showEdit(event,'${carlos:forJavaScriptAttribute(cppTitle)}'"),
                Arguments.of("casemgmt/viewNotes.jsp",
                        "<fmt:message key=\"<%= paramTitle %>\" /></a>",
                        "<carlos:encode value=\"${cppTitle}\"/></a>"),
                Arguments.of("casemgmt/search.jsp",
                        "note_view.value='${param.note_view}'",
                        "note_view.value='${carlos:forJavaScriptAttribute(param.note_view)}'"),
                Arguments.of("rx/TopLinks.jsp",
                        "${ param.sex }",
                        "<carlos:encode value=\"${param.sex}\"/>"),
                Arguments.of("rx/TopLinks.jsp",
                        "${ param.age }",
                        "<carlos:encode value=\"${param.age}\"/>"),
                Arguments.of("rx/TopLinks.jsp",
                        "${ param.phone }",
                        "<carlos:encode value=\"${param.phone}\"/>"),
                Arguments.of("tickler/ticklerAddWidget.jsp",
                        "value=\"${ param.demographicNo }\"",
                        "value=\"${carlos:forHtmlAttribute(param.demographicNo)}\""),
                Arguments.of("common/closenreload.jsp",
                        "<carlos:encode value='${parentAjaxId}' context=\"forHtml\"/>",
                        "<carlos:encode value='${parentAjaxId}' context=\"javaScriptBlock\"/>"),
                Arguments.of("admin/providerRole.jsp",
                        "data-org=\"<%= item.getProperty(\"role_name\", \"\") %>",
                        "data-org=\"<carlos:encode value='<%= item.getProperty(\"role_name\", \"\") %>' context=\"htmlAttribute\"/>"),
                Arguments.of("admin/providerRole.jsp",
                        "<%= item.getProperty(\"role_id\", \"\")%>",
                        "<carlos:encode value='<%= item.getProperty(\"role_id\", \"\") %>' context=\"htmlAttribute\"/>"),
                Arguments.of("admin/manageFaxes.jsp",
                        "<%=providerData.getLastName() + \", \" + providerData.getFirstName()%>",
                        "<carlos:encode value='<%= providerData.getLastName() + \", \" + providerData.getFirstName() %>'/>"),
                Arguments.of("admin/groupnoacl.jsp",
                        "<%=group%>",
                        "<carlos:encode value='<%= group %>' context=\"htmlAttribute\"/>"),
                Arguments.of("admin/groupnoacl.jsp",
                        "<%=group %>",
                        "<carlos:encode value='<%= group %>'/>"),
                Arguments.of("admin/groupnoacl.jsp",
                        "<%=provider.getFormattedName() %>",
                        "<carlos:encode value='<%= provider.getFormattedName() %>'/>"),
                Arguments.of("admin/groupnoacl.jsp",
                        "<%=provider.getLastName()%>",
                        "<carlos:encode value='<%= provider.getLastName() %>'/>"),
                Arguments.of("admin/groupnoacl.jsp",
                        "<%=provider.getFirstName()%>",
                        "<carlos:encode value='<%= provider.getFirstName() %>'/>"),
                Arguments.of("admin/groupnoacl.jsp",
                        "<%=provider.getProviderNo()%>",
                        "<carlos:encode value='<%= provider.getProviderNo() %>' context=\"htmlAttribute\"/>"),
                Arguments.of("admin/provideraddarecordhtm.jsp",
                        "<%=sites.get(i).getName()%>",
                        "<carlos:encode value='<%= sites.get(i).getName() %>'/>"),
                Arguments.of("admin/provideraddarecordhtm.jsp",
                        "value=\"<%=p.getId()%>\"",
                        "value=\"<carlos:encode value='<%= p.getId() %>' context=\"htmlAttribute\"/>\""),
                Arguments.of("admin/provideraddarecordhtm.jsp",
                        "<%=p.getLastName() + \", \" + p.getFirstName()%>",
                        "<carlos:encode value='<%= p.getLastName() + \", \" + p.getFirstName() %>'/>"),
                Arguments.of("admin/fixRolesOnNotes.jsp",
                        "<%=role.getName() %>",
                        "<carlos:encode value='<%= role.getName() %>'/>"),
                Arguments.of("PMmodule/Admin/ProgramEdit/vacancies.jsp",
                        "<%=v.getName() %>",
                        "<carlos:encode value='<%= v.getName() %>'/>"),
                Arguments.of("PMmodule/Admin/ProgramEdit/vacancies.jsp",
                        "<%=(vt == null ? \"No Template for This Vacancy\" : vt.getName()) %>",
                        "<carlos:encode value='<%= vt == null ? \"No Template for This Vacancy\" : vt.getName() %>'/>"),
                Arguments.of("PMmodule/Admin/ProgramEdit/vacancies.jsp",
                        "<%= v.getStatus() %>",
                        "<carlos:encode value='<%= v.getStatus() %>'/>"),
                Arguments.of("PMmodule/Admin/ProgramEdit/vacancy_add.jsp",
                        "<%=vt.getName() %>",
                        "<carlos:encode value='<%= vt.getName() %>'/>"),
                Arguments.of("PMmodule/Admin/ProgramEdit/vacancy_add.jsp",
                        "<%= vacancyName %>",
                        "<carlos:encode value='<%= vacancyName %>' context=\"htmlAttribute\"/>"),
                Arguments.of("PMmodule/Admin/ProgramEdit/vacancy_add.jsp",
                        "<%= dateClosed %>",
                        "<carlos:encode value='<%= dateClosed %>' context=\"htmlAttribute\"/>"),
                Arguments.of("PMmodule/Admin/ProgramEdit/vacancy_add.jsp",
                        "<%= reasonClosed %>",
                        "<carlos:encode value='<%= reasonClosed %>' context=\"htmlAttribute\"/>"),
                Arguments.of("mcedt/mailbox/autoUpload.jsp",
                        "<%=uploadResults.get(i).getDescription()%>",
                        "<carlos:encode value='<%= uploadResults.get(i).getDescription() %>' context=\"javaScriptBlock\"/>"),
                Arguments.of("mcedt/mailbox/autoUpload.jsp",
                        "<%=uploadResults.get(i).getResult().getMsg()%>",
                        "<carlos:encode value='<%= uploadResults.get(i).getResult().getMsg() %>' context=\"javaScriptBlock\"/>"),
                Arguments.of("mcedt/mailbox/autoUpload.jsp",
                        "<%=uploadResults.get(i).getResult().getCode()%>",
                        "<carlos:encode value='<%= uploadResults.get(i).getResult().getCode() %>' context=\"javaScriptBlock\"/>"),
                Arguments.of("mcedt/mailbox/autoUpload.jsp",
                        "<%=submitResults.get(i).getDescription()%>",
                        "<carlos:encode value='<%= submitResults.get(i).getDescription() %>' context=\"javaScriptBlock\"/>"),
                Arguments.of("mcedt/mailbox/autoUpload.jsp",
                        "<%=submitResults.get(i).getResult().getMsg()%>",
                        "<carlos:encode value='<%= submitResults.get(i).getResult().getMsg() %>' context=\"javaScriptBlock\"/>"),
                Arguments.of("mcedt/mailbox/autoUpload.jsp",
                        "<%=submitResults.get(i).getResult().getCode()%>",
                        "<carlos:encode value='<%= submitResults.get(i).getResult().getCode() %>' context=\"javaScriptBlock\"/>"),
                Arguments.of("mcedt/mailbox/autoUpload.jsp",
                        "<%=fileUpload%>",
                        "<carlos:encode value='<%= fileUpload %>' context=\"javaScriptBlock\"/>"),
                Arguments.of("mcedt/mailbox/autoUpload.jsp",
                        "value='<%=fileUpload %>'",
                        "value=\"<carlos:encode value='<%= fileUpload %>' context=\"htmlAttribute\"/>\""),
                Arguments.of("mcedt/mailbox/autoUpload.jsp",
                        "<%=file.getName() %>",
                        "<carlos:encode value='<%= file.getName() %>' context=\"htmlAttribute\"/>"),
                Arguments.of("oscarResearch/oscarDxResearch/quickCodeList.jsp",
                        "<%=qlBean.getQuickListName()%>",
                        "<carlos:encode value='<%= qlBean.getQuickListName() %>'/>"),
                Arguments.of("oscarResearch/oscarDxResearch/quickCodeList.jsp",
                        "<%=code.getDescription()%>",
                        "<carlos:encode value='<%= code.getDescription() %>'/>"),
                Arguments.of("oscarResearch/oscarDxResearch/quickCodeList.jsp",
                        "<%=code.getType()%>",
                        "<carlos:encode value='<%= code.getType() %>' context=\"htmlAttribute\"/>"),
                Arguments.of("oscarResearch/oscarDxResearch/quickCodeList.jsp",
                        "<%=code.getDxSearchCode()%>",
                        "<carlos:encode value='<%= code.getDxSearchCode() %>' context=\"htmlAttribute\"/>"),
                Arguments.of("billing/CA/BC/billingBC.jsp",
                        "value=\"<%=billlist1[i].getServiceCode()%>\"",
                        "value=\"<carlos:encode value='<%= billlist1[i].getServiceCode() %>' context=\"htmlAttribute\"/>\""),
                Arguments.of("billing/CA/BC/billingBC.jsp",
                        "\n                                                        <%=billlist1[i].getServiceCode()%>",
                        "\n                                                        <carlos:encode value='<%= billlist1[i].getServiceCode() %>'/>"),
                Arguments.of("billing/CA/BC/billingBC.jsp",
                        "<%=billlist1[i].getDescription()%>",
                        "<carlos:encode value='<%= billlist1[i].getDescription() %>'/>"),
                Arguments.of("billing/CA/BC/billingBC.jsp",
                        "value=\"<%=billlist2[i].getServiceCode()%>\"",
                        "value=\"<carlos:encode value='<%= billlist2[i].getServiceCode() %>' context=\"htmlAttribute\"/>\""),
                Arguments.of("billing/CA/BC/billingBC.jsp",
                        "\n                                                        <%=billlist2[i].getServiceCode()%>",
                        "\n                                                        <carlos:encode value='<%= billlist2[i].getServiceCode() %>'/>"),
                Arguments.of("billing/CA/BC/billingBC.jsp",
                        "<%=billlist2[i].getDescription()%>",
                        "<carlos:encode value='<%= billlist2[i].getDescription() %>'/>"),
                Arguments.of("billing/CA/BC/billingBC.jsp",
                        "value=\"<%=billlist3[i].getServiceCode()%>\"",
                        "value=\"<carlos:encode value='<%= billlist3[i].getServiceCode() %>' context=\"htmlAttribute\"/>\""),
                Arguments.of("billing/CA/BC/billingBC.jsp",
                        "\n                                                        <%=billlist3[i].getServiceCode()%>",
                        "\n                                                        <carlos:encode value='<%= billlist3[i].getServiceCode() %>'/>"),
                Arguments.of("billing/CA/BC/billingBC.jsp",
                        "<%=billlist3[i].getDescription()%>",
                        "<carlos:encode value='<%= billlist3[i].getDescription() %>'/>"),
                Arguments.of("billing/CA/BC/billingView.jsp",
                        "<%=((BillingBillingManager.BillingItem) billItem.get(i)).getServiceCode()%>",
                        "<carlos:encode value='<%= ((BillingBillingManager.BillingItem) billItem.get(i)).getServiceCode() %>'/>"),
                Arguments.of("billing/CA/BC/billingView.jsp",
                        "<%=((BillingBillingManager.BillingItem) billItem.get(i)).getDescription()%>",
                        "<carlos:encode value='<%= ((BillingBillingManager.BillingItem) billItem.get(i)).getDescription() %>'/>"),
                Arguments.of("billing/CA/BC/billingCreated.jsp",
                        "name=\"dispPrice+<%=bi.getServiceCode()%>\"",
                        "name=\"dispPrice+<carlos:encode value='<%= bi.getServiceCode() %>' context=\"htmlAttribute\"/>\""),
                Arguments.of("billing/CA/BC/billingCreated.jsp",
                        "<td><%=bi.getServiceCode()%>",
                        "<td><carlos:encode value='<%= bi.getServiceCode() %>'/>"),
                Arguments.of("billing/CA/BC/billingCreated.jsp",
                        "<%=bi.getDescription()%>",
                        "<carlos:encode value='<%= bi.getDescription() %>'/>"),
                Arguments.of("schedule/scheduleedittemplate.jsp",
                        "<%=String.valueOf(stc.getCode())+\" - \"+stc.getDescription()%>",
                        "<carlos:encode value='<%= String.valueOf(stc.getCode()) + \" - \" + stc.getDescription() %>' context=\"htmlAttribute\"/>"),
                Arguments.of("schedule/scheduleedittemplate.jsp",
                        "<%=bEdit?(\"value='\"+myTempBean.getName()+\"'\"):\"value=''\"%>",
                        "value=\"<carlos:encode value='<%= bEdit ? myTempBean.getName() : \"\" %>' context=\"htmlAttribute\"/>\""),
                Arguments.of("schedule/scheduleedittemplate.jsp",
                        "<%=bEdit?(\"value='\"+myTempBean.getSummary()+\"'\"):\"value=''\"%>",
                        "value=\"<carlos:encode value='<%= bEdit ? myTempBean.getSummary() : \"\" %>' context=\"htmlAttribute\"/>\""),
                Arguments.of("schedule/scheduleedittemplate.jsp",
                        "<%=bEdit?(\"value='\"+myTempBean.getTimecodeCharAt(i*(cols*icols)+j*icols+k)+\"'\"):\"value=''\"%>",
                        "value=\"<carlos:encode value='<%= bEdit ? String.valueOf(myTempBean.getTimecodeCharAt(i * (cols * icols) + j * icols + k)) : \"\" %>' context=\"htmlAttribute\"/>\""),
                Arguments.of("oscarReport/editCodeDesc.jsp",
                        "objectName=\"_report,_admin.reporting\" rights=\"r\"",
                        "objectName=\"_admin\" rights=\"w\"")
        );
    }
}
