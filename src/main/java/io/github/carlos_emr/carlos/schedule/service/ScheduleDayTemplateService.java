/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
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
package io.github.carlos_emr.carlos.schedule.service;

import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplatePrimaryKey;
import java.util.Optional;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores and removes day templates.
 *
 * <p>A public template is stored under {@code P:} and its name. The key of the table does not tell capitals from
 * small letters.</p>
 */
@Service
public class ScheduleDayTemplateService {
    /** The owner of the templates that every provider can use. */
    public static final String PUBLIC = "Public";
    private static final String PUBLIC_PREFIX = "P:";
    private static final int NAME_LENGTH = 20;

    /** Why a template cannot have the name that was typed. */
    public enum NameProblem { MISSING, TOO_LONG }

    private final ScheduleTemplateDao templates;

    public ScheduleDayTemplateService(ScheduleTemplateDao templates) {
        this.templates = templates;
    }

    /**
     * Stores the template in the place of the one with this name.
     *
     * @return nothing if it is stored; otherwise what is wrong with the name, and then nothing has changed
     */
    @Transactional
    public Optional<NameProblem> save(String owner, String name, String summary, String timecode) {
        if (StringUtils.isBlank(name)) {
            return Optional.of(NameProblem.MISSING);
        }
        String storedName = storedName(owner, name);
        if (PUBLIC.equals(owner) && StringUtils.isBlank(storedName.substring(PUBLIC_PREFIX.length()))) {
            return Optional.of(NameProblem.MISSING);
        }
        if (PUBLIC.equals(owner) && storedName.length() > NAME_LENGTH) {
            return Optional.of(NameProblem.TOO_LONG);
        }
        templates.remove(new ScheduleTemplatePrimaryKey(owner, name));
        if (!storedName.equals(name)) {
            templates.remove(new ScheduleTemplatePrimaryKey(owner, storedName));
        }
        // Without this, the new row is written first, and its key is still taken if only the capitals differ.
        templates.flush();
        ScheduleTemplate template = new ScheduleTemplate();
        template.setId(new ScheduleTemplatePrimaryKey(owner, storedName));
        template.setSummary(summary);
        template.setTimecode(timecode);
        templates.persist(template);
        return Optional.empty();
    }

    /** Removes the template. A public one from elsewhere may be stored without the prefix: it goes by the name it has. */
    @Transactional
    public void delete(String owner, String name) {
        boolean removed = templates.remove(new ScheduleTemplatePrimaryKey(owner, name));
        if (!removed) {
            templates.remove(new ScheduleTemplatePrimaryKey(owner, storedName(owner, name)));
        }
    }

    private static String storedName(String owner, String name) {
        if (!PUBLIC.equals(owner)) {
            return name;
        }
        boolean hasPrefix = name.regionMatches(true, 0, PUBLIC_PREFIX, 0, PUBLIC_PREFIX.length());
        return PUBLIC_PREFIX + (hasPrefix ? name.substring(PUBLIC_PREFIX.length()) : name);
    }
}
