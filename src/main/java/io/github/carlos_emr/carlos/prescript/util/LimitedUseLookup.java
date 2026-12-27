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

package io.github.carlos_emr.carlos.prescript.util;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Hashtable;
import java.util.List;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlDocument;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlTreeParser;
import io.github.carlos_emr.carlos.commn.dao.ResourceStorageDao;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;


/**
 * Parses the ODB formulary XML, caching the limited use notes by DIN. The formulary comes from the same
 * source as the drug prices: see {@link DrugPriceLookup#resolveOdbInputStream}.
 *
 * @author jay
 */
public class LimitedUseLookup {

    private static Logger log = MiscUtils.getLogger();

    static Hashtable<String, ArrayList<LimitedUseCode>> luLookup = new Hashtable<String, ArrayList<LimitedUseCode>>();
    /** Volatile: a reader that sees it set, without taking the lock, also sees the filled {@link #luLookup}. */
    static volatile boolean loaded = false;
    private static final Object LOAD_LOCK = new Object();

    /**
     * Creates a new instance of RenalDosingFactory
     */
    protected LimitedUseLookup() {
    }

    static public ArrayList<LimitedUseCode> getLUInfoForDin(String din) {
        loadLULookupInformation();
        if (din == null) {
            return null;
        }
        return luLookup.get(din);
    }

    static public LimitedUseCode makeLUNote(XmlElement e) {
        LimitedUseCode lu = new LimitedUseCode();
        lu.setSeq(getVal(e, "seq"));
        lu.setUseId(getVal(e, "reasonForUseId"));
        lu.setType(getVal(e, "type"));
        lu.setTxt(e.getText());
        return lu;
    }

    static public String getVal(XmlElement e, String name) {
        if (e.getAttribute(name) != null) {
            return e.getAttribute(name).getValue();
        }
        return "";
    }

    static public void reLoadLookupInformation() {
        synchronized (LOAD_LOCK) {
            loaded = false;
            luLookup.clear();
            loadLULookupInformation();
        }
    }

    static private void loadLULookupInformation() {
        if (loaded) {
            return;
        }
        synchronized (LOAD_LOCK) {
            if (loaded) {
                return;
            }
            try (InputStream is = DrugPriceLookup.resolveOdbInputStream(SpringUtils.getBean(ResourceStorageDao.class))) {
                if (is == null) {
                    log.error("Limited use formulary resource could not be resolved; limited use codes are unavailable");
                    return;
                }
                XmlTreeParser parser = XmlUtils.createSecureXmlTreeParser();
                XmlDocument doc = parser.parse(is);
                XmlElement formulary = doc.getRootElement().getChild("formulary");
                if (formulary == null) {
                    log.error("Limited use XML is missing <formulary>; limited use codes are unavailable");
                    return;
                }

                for (XmlElement pcgGroup : formulary.getDescendants("pcgGroup")) {
                    List<XmlElement> lccNoteList = pcgGroup.getChildren("lccNote");
                    if (lccNoteList.isEmpty()) {
                        continue;
                    }
                    ArrayList<LimitedUseCode> luList = new ArrayList<LimitedUseCode>();
                    for (XmlElement lccNo : lccNoteList) {
                        luList.add(makeLUNote(lccNo));
                    }
                    for (XmlElement drug : pcgGroup.getDescendants("drug")) {
                        if (drug.getAttribute("id") != null) {
                            luLookup.put(drug.getAttribute("id").getValue(), luList);
                        }
                    }
                }

                loaded = true;
            } catch (Exception e) {
                log.error("Limited use codes could not be loaded", e);
            }
        }
    }
}
