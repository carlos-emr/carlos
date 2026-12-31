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
package io.github.carlos_emr.carlos.schedule.web;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.service.ScheduleDayTemplateService.NameProblem;
import io.github.carlos_emr.carlos.schedule.service.ScheduleDayTemplateService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The window in which the day templates of a provider, or those for everybody, are written.
 *
 * <p>The right is asked before the site: who works at one site only cannot open the templates of a provider of another
 * one.</p>
 *
 * @since 2026-04-05
 */
@Controller
@RequiresPrivilege(value = "_admin.schedule", level = SecurityInfoManager.WRITE)
public class ScheduleEditTemplateController {
    private static final int DEFAULT_STEP = 15;
    private static final int MINUTES_OF_AN_HOUR = 60;
    private static final int HOURS = 24;

    private final ScheduleTemplateDao templates;
    private final ScheduleTemplateCodeDao codes;
    private final ScheduleDayTemplateService dayTemplates;
    private final SecurityInfoManager rights;
    private final SiteDao sites;

    public ScheduleEditTemplateController(ScheduleTemplateDao templates, ScheduleTemplateCodeDao codes,
                                          ScheduleDayTemplateService dayTemplates, SecurityInfoManager rights,
                                          SiteDao sites) {
        this.templates = templates;
        this.codes = codes;
        this.dayTemplates = dayTemplates;
        this.rights = rights;
        this.sites = sites;
    }

    /** @param step the minutes between two fields of the day */
    @GetOrPostMapping(value = "/schedule/EditTemplate", params = "!dboperation")
    public String show(@ModelAttribute("form") ScheduleTemplateForm form,
                       @RequestParam(name = "step", required = false) Integer step, LoggedInInfo user, Model model) {
        requireSite(form, user);
        return emptyPage(form, step == null ? defaultStep() : step, model);
    }

    /** Shows the chosen template in the form. */
    @GetOrPostMapping("/schedule/EditTemplateOpen")
    public String open(@ModelAttribute("form") ScheduleTemplateForm form, LoggedInInfo user, Model model) {
        requireSite(form, user);
        List<ScheduleTemplate> chosen = templates.findByProviderNoAndName(form.providerid(), form.name());
        if (chosen.isEmpty()) {
            return emptyPage(form, defaultStep(), model);
        }
        ScheduleTemplate template = chosen.getLast();
        return page(form, template.getId().getName(), template.getSummary(), template.getTimecode(), model);
    }

    /** Stores the template under its name, in the place of an earlier one. */
    @PostMapping("/schedule/EditTemplateSave")
    public String save(@ModelAttribute("form") ScheduleTemplateForm form, HttpServletRequest request, LoggedInInfo user,
                       Model model) {
        requireSite(form, user);
        String timecode = timecode(request);
        Optional<NameProblem> refused = dayTemplates.save(form.providerid(), form.name(), form.summary(), timecode);
        if (refused.isPresent()) {
            // The form keeps what was typed, so that only the name has to be changed.
            model.addAttribute("nameProblem", refused.get().name());
            return page(form, form.name(), form.summary(), timecode, model);
        }
        return emptyPage(form, defaultStep(), model);
    }

    @PostMapping("/schedule/EditTemplateDelete")
    public String delete(@ModelAttribute("form") ScheduleTemplateForm form, LoggedInInfo user, Model model) {
        requireSite(form, user);
        if (form.name() != null) {
            dayTemplates.delete(form.providerid(), form.name());
        }
        return emptyPage(form, defaultStep(), model);
    }

    private void requireSite(ScheduleTemplateForm form, LoggedInInfo user) {
        ScheduleSiteAccessValidator.requireProviderAccess(rights, sites, user, form.providerid(), true);
    }

    private static int defaultStep() {
        String configured = CarlosProperties.getInstance().getProperty("template_time", "");
        return configured.isEmpty() ? DEFAULT_STEP : Integer.parseInt(configured);
    }

    /** One letter for each field of the day; {@code _} stands for an empty one. */
    private static String timecode(HttpServletRequest request) {
        StringBuilder timecode = new StringBuilder();
        for (String letter = request.getParameter("timecode0"); letter != null;
                letter = request.getParameter("timecode" + timecode.length())) {
            timecode.append(StringUtils.isBlank(letter) ? '_' : letter.charAt(0));
        }
        return timecode.toString();
    }

    private String emptyPage(ScheduleTemplateForm form, int step, Model model) {
        return page(form, "", "", step, "", model);
    }

    private String page(ScheduleTemplateForm form, String name, String summary, String timecode, Model model) {
        int step = StringUtils.isEmpty(timecode) ? defaultStep() : HOURS * MINUTES_OF_AN_HOUR / timecode.length();
        return page(form, name, summary, step, timecode, model);
    }

    private String page(ScheduleTemplateForm form, String name, String summary, int step, String timecode, Model model) {
        int fieldsOfAnHour = MINUTES_OF_AN_HOUR / Math.clamp(step, 1, MINUTES_OF_AN_HOUR);
        List<String> letters = new ArrayList<>();
        for (int i = 0; i < HOURS * fieldsOfAnHour; i++) {
            letters.add(timecode != null && i < timecode.length() ? timecode.substring(i, i + 1) : "");
        }
        model.addAttribute("name", name);
        model.addAttribute("summary", summary);
        model.addAttribute("step", step);
        model.addAttribute("letters", letters);
        model.addAttribute("fieldsOfAnHour", fieldsOfAnHour);
        model.addAttribute("isPublic", ScheduleDayTemplateService.PUBLIC.equals(form.providerid()));
        model.addAttribute("templates", templates.findByProviderNo(form.providerid()));
        model.addAttribute("codes", codes.findAll().stream().sorted(ScheduleTemplateCode.CodeComparator).toList());
        return "schedule/scheduleedittemplate";
    }
}
