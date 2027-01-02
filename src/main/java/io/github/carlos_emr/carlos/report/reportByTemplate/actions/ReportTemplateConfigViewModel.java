/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
package io.github.carlos_emr.carlos.report.reportByTemplate.actions;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import io.github.carlos_emr.carlos.report.reportByTemplate.Choice;
import io.github.carlos_emr.carlos.report.reportByTemplate.Parameter;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportObject;

/**
 * View model for {@code reportConfiguration.jsp}, carrying template metadata and typed
 * parameter inputs without requiring JSP scriptlets.
 *
 * @param templateId String template identifier
 * @param title String template title
 * @param description String template description
 * @param templateType String stored reporter type
 * @param parameters List&lt;ParameterItem&gt; ordered report parameters
 * @param runStepNumber int final step number for the Run Query button
 * @since 2027-01-01
 */
public record ReportTemplateConfigViewModel(
        String templateId,
        String title,
        String description,
        String templateType,
        List<ParameterItem> parameters,
        int runStepNumber) {

    /**
     * One rendered parameter row in the configuration form.
     *
     * @param index int zero-based parameter index
     * @param stepNumber int one-based step label number
     * @param paramId String parameter identifier
     * @param paramType String parameter type ({@code list}, {@code text}, {@code date}, {@code check}, {@code textlist})
     * @param paramDescription String parameter prompt shown to the user
     * @param dateFieldId String input element id for date pickers
     * @param calendarButtonId String trigger element id for date pickers
     * @param checkGroupClass String CSS class grouping checkboxes under one master toggle
     * @param choices List&lt;ChoiceItem&gt; selectable options for {@code list} or {@code check} parameters
     */
    public record ParameterItem(
            int index,
            int stepNumber,
            String paramId,
            String paramType,
            String paramDescription,
            String dateFieldId,
            String calendarButtonId,
            String checkGroupClass,
            List<ChoiceItem> choices) { }

    /**
     * One option for a {@code list} or {@code check} parameter.
     *
     * @param choiceId String submitted option value
     * @param choiceText String visible label text
     * @param inputId String DOM id for checkbox inputs
     */
    public record ChoiceItem(String choiceId, String choiceText, String inputId) { }

    /**
     * Converts a {@link ReportObject} into a safe configuration view model.
     *
     * @param report ReportObject loaded template definition, may be {@code null}
     * @return ReportTemplateConfigViewModel view model for {@code reportConfiguration.jsp}
     */
    public static ReportTemplateConfigViewModel from(ReportObject report) {
        if (report == null) {
            return new ReportTemplateConfigViewModel("", "", "", "", List.of(), 1);
        }
        List<?> rawParams = report.getParameters();
        List<ParameterItem> items = new ArrayList<>();
        if (rawParams != null) {
            for (int i = 0; i < rawParams.size(); i++) {
                if (!(rawParams.get(i) instanceof Parameter param)) {
                    continue;
                }
                String paramId = Objects.toString(param.getParamId(), "");
                String paramType = Objects.toString(param.getParamType(), "");
                String paramDescription = Objects.toString(param.getParamDescription(), "");
                List<ChoiceItem> choices = buildChoices(paramId, param.getParamChoices());
                items.add(new ParameterItem(
                        i,
                        items.size() + 1,
                        paramId,
                        paramType,
                        paramDescription,
                        "datefield" + i,
                        "obsdate" + i,
                        "checkclass" + i,
                        choices));
            }
        }
        return new ReportTemplateConfigViewModel(
                Objects.toString(report.getTemplateId(), ""),
                Objects.toString(report.getTitle(), ""),
                Objects.toString(report.getDescription(), ""),
                Objects.toString(report.getType(), ""),
                List.copyOf(items),
                items.size() + 1);
    }

    private static List<ChoiceItem> buildChoices(String paramId, List<?> rawChoices) {
        if (rawChoices == null || rawChoices.isEmpty()) {
            return List.of();
        }
        List<ChoiceItem> choices = new ArrayList<>(rawChoices.size());
        for (Object entry : rawChoices) {
            if (!(entry instanceof Choice choice)) {
                continue;
            }
            String choiceId = Objects.toString(choice.getChoiceId(), "");
            String choiceText = Objects.toString(choice.getChoiceText(), "");
            choices.add(new ChoiceItem(choiceId, choiceText, paramId + choiceId));
        }
        return List.copyOf(choices);
    }
}
