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
 */


package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Properties;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.Map.Entry;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.util.StringUtils;

public class SpokenLangProperties extends Properties {
    private static SpokenLangProperties spokenLangProperties = new SpokenLangProperties();
    private static SortedSet<String> langSorted = new TreeSet<String>();
    private static HashMap<String, String> langToCode = new HashMap<String, String>();
    /** Patients kept this name while the list was read in the wrong character set: its spelling then, and now. */
    private static final String MISREAD_BOKMAL = "Bokm\u00c3\u00a5l, Norwegian";
    private static final String BOKMAL = "Bokm\u00e5l, Norwegian";

    private static Logger logger = MiscUtils.getLogger();

    static {
        String propFile = "/spoken_languages_codes.properties";
        InputStream is = SpokenLangProperties.class.getResourceAsStream(propFile);
        if (is == null) try {
            is = new FileInputStream(propFile);
        } catch (FileNotFoundException e) {
            logger.error("Spoken Languages file not found!", e);
        }

        try {
            spokenLangProperties.load(is);
        } catch (IOException e) {
            logger.error("Error loading Spoken Lanugages!", e);
        }

        if (langSorted.isEmpty()) {
            Set<Entry<Object, Object>> eset = spokenLangProperties.entrySet();

            String lang;
            boolean preferred;
            for (Entry e : eset) {
                lang = StringUtils.noNull((String) e.getValue());
                preferred = lang.startsWith("^");

                if (preferred) {
                    lang = lang.substring(1);
                } else if (langToCode.get(lang) != null) {
                    continue;
                }

                langToCode.put(lang, (String) e.getKey());
            }
            langSorted.addAll(langToCode.keySet());
        }
    }

    public static SpokenLangProperties getInstance() {
        return spokenLangProperties;
    }

    public String getCodeByLang(String lang) {
        return langToCode.get(correctSpelling(lang));
    }

    /**
     * The list's spelling of a stored language, so that a name stored in its misread form is still found.
     *
     * @param lang String the stored language (may be null)
     * @return String the corrected name, or {@code lang} itself for every other value
     */
    public String correctSpelling(String lang) {
        return MISREAD_BOKMAL.equals(lang) ? BOKMAL : lang;
    }

    public String getLangByCode(String code) {
        if (StringUtils.empty(code)) return null;

        String lang = StringUtils.noNull(spokenLangProperties.getProperty(code));
        if (lang.startsWith("^")) lang = lang.substring(1);

        return lang;
    }

    public SortedSet<String> getLangSorted() {
        return langSorted;
    }
}
