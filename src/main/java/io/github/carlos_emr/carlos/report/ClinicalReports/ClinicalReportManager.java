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


package io.github.carlos_emr.carlos.report.ClinicalReports;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Hashtable;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlDocument;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlTreeParser;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;

import io.github.carlos_emr.CarlosProperties;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * @author jay
 */
public class ClinicalReportManager {

    static ClinicalReportManager clinicalReportManager = new ClinicalReportManager();

    List<Numerator> numeratorList = null; //new ArrayList();
    List<Denominator> denominatorList = null; // new ArrayList();

    Hashtable<String, Object> numeratorHash = null; // new Hashtable();
    Hashtable<String, Object> denominatorHash = null; //new Hashtable();

    volatile boolean loaded = false;

    /**
     * Creates a new instance of ClinicalReportManager
     */
    private ClinicalReportManager() {

    }

    static public ClinicalReportManager getInstance() {
        if (!clinicalReportManager.loaded) {
            synchronized (clinicalReportManager) {
                if (!clinicalReportManager.loaded) {
                    clinicalReportManager.loadReportsFromFile();
                }
            }
        }
        return clinicalReportManager;
    }

    public void addNumerator(Numerator n) {

        if (!numeratorList.contains(n)) {
            numeratorList.add(n);
        }
        //if (!numeratorHash.contains(n)){
        //    numeratorHash.put(n.getId(), n);
        //}
    }

    public void addNumerator(Hashtable n, String id) {

        //if (!numeratorList.contains(n)){
        //    numeratorList.add(n);
        //}
        if (!numeratorHash.contains(n)) {
            numeratorHash.put(id, n);
        }
    }

    public void addDenominator(Denominator d) {
        if (!denominatorList.contains(d)) {
            denominatorList.add(d);
        }
        if (!denominatorHash.contains(d)) {
            denominatorHash.put(d.getId(), d);
        }
    }


    public List<Denominator> getDenominatorList() {
        return denominatorList;
    }

    public List<Numerator> getNumeratorList() {
        return numeratorList;
    }

    public Numerator getNumeratorById(String id) {
        if (StringUtils.isEmpty(id)) {
            return null;
        }
        //return (Numerator) numeratorHash.get(id);
        Hashtable numerHash = (Hashtable) numeratorHash.get(id);
        if (numerHash == null) {
            // Not in ClinicalReports.xml: a stale page, or a report removed from the file.
            return null;
        }
        String type = (String) numerHash.get("type");
        if (type != null && type.equals("SQL")) {
            SQLNumerator sqlN = new SQLNumerator();

            sqlN.setNumeratorName((String) numerHash.get("numeratorName"));
            sqlN.setId((String) numerHash.get("id"));
            sqlN.setSQL((String) numerHash.get("sql"));
            sqlN.parseOutputFields((String) numerHash.get("outputfields"));
            MiscUtils.getLogger().debug("output fields " + (String) numerHash.get("outputfields"));
            MiscUtils.getLogger().debug("create new sqlNumerator object");
            return sqlN;
        }
        if (type != null && type.equals("DROOLS")) {
            DroolsNumerator droolsN = new DroolsNumerator();
            droolsN.setNumeratorName((String) numerHash.get("numeratorName"));
            droolsN.setId((String) numerHash.get("id"));
            droolsN.setFile((String) numerHash.get("file"));
            MiscUtils.getLogger().debug("create new DroolsNumerator object");
            return droolsN;
        }
        if (type != null && type.equals("DROOLS2")) {
            DroolsNumerator2 droolsN = new DroolsNumerator2();
            droolsN.setNumeratorName((String) numerHash.get("numeratorName"));
            droolsN.setId((String) numerHash.get("id"));
            droolsN.parseReplaceValues((String) numerHash.get("replaceKeys"));
            MiscUtils.getLogger().debug("create new DroolsNumerator2 object");
            return droolsN;
        }

        if (type != null && type.equals("DROOLS3")) {
            DroolsNumerator3 droolsN = new DroolsNumerator3();
            droolsN.setNumeratorName((String) numerHash.get("numeratorName"));
            droolsN.setId((String) numerHash.get("id"));
            droolsN.parseReplaceValues((String) numerHash.get("replaceKeys"));
            MiscUtils.getLogger().debug("create new DroolsNumerator3 object");
            return droolsN;
        }

        if (type != null && type.equals("DROOLS4")) {
            DroolsNumerator4 droolsN = new DroolsNumerator4();
            droolsN.setNumeratorName((String) numerHash.get("numeratorName"));
            droolsN.setId((String) numerHash.get("id"));
            droolsN.parseReplaceValues((String) numerHash.get("replaceKeys"));
            MiscUtils.getLogger().debug("create new DroolsNumerator4 object");
            return droolsN;
        }

        if (type != null && type.equals("DROOLS5")) {
            DroolsNumerator5 droolsN = new DroolsNumerator5();
            droolsN.setNumeratorName((String) numerHash.get("numeratorName"));
            droolsN.setId((String) numerHash.get("id"));
            droolsN.parseReplaceValues((String) numerHash.get("replaceKeys"));
            MiscUtils.getLogger().debug("create new DroolsNumerator5 object");
            return droolsN;
        }


        return null;
    }

    public Denominator getDenominatorById(String id) {
        if (StringUtils.isEmpty(id)) {
            // A request without a denominator: Hashtable.get(null) would throw.
            return null;
        }
        Denominator prototype = (Denominator) denominatorHash.get(id);
        if (prototype instanceof SQLDenominator sqlDenominator) {
            return sqlDenominator.copy();
        }
        if (prototype instanceof PatientSetDenominator patientSetDenominator) {
            return patientSetDenominator.copy();
        }
        return prototype;
    }

    @SuppressWarnings("unchecked")
    // FindSecBugs PATH_TRAVERSAL_IN: path derived from trusted configuration/constant/DB value, not user-controllable input
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path derived from trusted configuration/constant/DB value, not user-controllable input")
    private void loadReportsFromFile() {

        if (!loaded) {

            numeratorList = new ArrayList<Numerator>();
            denominatorList = new ArrayList<Denominator>();
            numeratorHash = new Hashtable<String, Object>();
            denominatorHash = new Hashtable<String, Object>();


            String[] flowsheetsArray = {"oscar/oscarReport/ClinicalReports/ClinicalReports.xml"
            };

            CarlosProperties properties = CarlosProperties.getInstance();
            String userConfigFilePath = (String) properties.get("CLINICAL_REPORT_CONFIG_FILE");
            boolean userConfigLoaded = false;

            for (int i = 0; i < flowsheetsArray.length; i++) {
                InputStream is = null;

                if (userConfigFilePath != null && !userConfigLoaded) {
                    try {
                        is = new FileInputStream(PathValidationUtils.resolveTrustedPath(new File(userConfigFilePath)));
                        userConfigLoaded = true;
                    } catch (FileNotFoundException ex) {
                        MiscUtils.getLogger().error("Error", ex);
                        is = null;
                    }
                }

                if (is == null) {
                    is = this.getClass().getClassLoader().getResourceAsStream(flowsheetsArray[i]);
                }

                try {
                    XmlTreeParser parser = XmlUtils.createSecureXmlTreeParser();
                    XmlDocument doc = parser.parse(is);
                    XmlElement root = doc.getRootElement();


                    List<XmlElement> meas = root.getChildren("Numerator");
                    for (int j = 0; j < meas.size(); j++) {
                        XmlElement e = meas.get(j);
                        String type = e.getAttributeValue("type");
                        if (type != null && type.equals("SQL")) {
                            SQLNumerator sqlN = new SQLNumerator();
                            //TODO: What if one of the values is null;
                            Hashtable<String, String> h = new Hashtable<String, String>();
                            h.put("type", type);
                            h.put("numeratorName", e.getAttributeValue("name"));
                            h.put("id", e.getAttributeValue("id"));
                            h.put("sql", e.getText());
                            if (e.getAttributeValue("outputfields") != null) {
                                h.put("outputfields", e.getAttributeValue("outputfields"));
                            }
                            addNumerator(h, e.getAttributeValue("id"));


                            sqlN.setNumeratorName(e.getAttributeValue("name"));
                            sqlN.setId(e.getAttributeValue("id"));
                            sqlN.setSQL(e.getText());
                            sqlN.parseOutputFields(e.getAttributeValue("outputfields"));
                            addNumerator(sqlN);
                        }
                        if (type != null && type.equals("DROOLS")) {
                            DroolsNumerator droolsN = new DroolsNumerator();
                            droolsN.setNumeratorName(e.getAttributeValue("name"));
                            droolsN.setId(e.getAttributeValue("id"));
                            droolsN.setFile(e.getAttributeValue("file"));

                            Hashtable<String, String> h = new Hashtable<String, String>();
                            h.put("type", type);
                            h.put("numeratorName", e.getAttributeValue("name"));
                            h.put("id", e.getAttributeValue("id"));
                            h.put("file", e.getAttributeValue("file"));
                            addNumerator(h, e.getAttributeValue("id"));

                            addNumerator(droolsN);
                        }
                        if (type != null && type.equals("DROOLS2")) {
                            DroolsNumerator2 droolsN = new DroolsNumerator2();
                            droolsN.setNumeratorName(e.getAttributeValue("name"));
                            droolsN.setId(e.getAttributeValue("id"));
                            droolsN.setFile(e.getAttributeValue("file"));
                            droolsN.parseReplaceValues(e.getAttributeValue("replaceKeys"));
                            Hashtable<String, String> h = new Hashtable<String, String>();
                            h.put("type", type);
                            h.put("numeratorName", e.getAttributeValue("name"));
                            h.put("id", e.getAttributeValue("id"));
                            h.put("replaceKeys", e.getAttributeValue("replaceKeys"));
                            //h.put("file", e.getAttributeValue("file"));
                            addNumerator(h, e.getAttributeValue("id"));

                            addNumerator(droolsN);
                        }

                        if (type != null && type.equals("DROOLS3")) {
                            DroolsNumerator3 droolsN = new DroolsNumerator3();
                            droolsN.setNumeratorName(e.getAttributeValue("name"));
                            droolsN.setId(e.getAttributeValue("id"));
                            droolsN.setFile(e.getAttributeValue("file"));
                            droolsN.parseReplaceValues(e.getAttributeValue("replaceKeys"));
                            Hashtable<String, String> h = new Hashtable<String, String>();
                            h.put("type", type);
                            h.put("numeratorName", e.getAttributeValue("name"));
                            h.put("id", e.getAttributeValue("id"));
                            h.put("replaceKeys", e.getAttributeValue("replaceKeys"));
                            //h.put("file", e.getAttributeValue("file"));
                            addNumerator(h, e.getAttributeValue("id"));

                            addNumerator(droolsN);
                        }

                        if (type != null && type.equals("DROOLS4")) {
                            DroolsNumerator4 droolsN = new DroolsNumerator4();
                            droolsN.setNumeratorName(e.getAttributeValue("name"));
                            droolsN.setId(e.getAttributeValue("id"));
                            droolsN.setFile(e.getAttributeValue("file"));
                            droolsN.parseReplaceValues(e.getAttributeValue("replaceKeys"));
                            Hashtable<String, String> h = new Hashtable<String, String>();
                            h.put("type", type);
                            h.put("numeratorName", e.getAttributeValue("name"));
                            h.put("id", e.getAttributeValue("id"));
                            h.put("replaceKeys", e.getAttributeValue("replaceKeys"));
                            //h.put("file", e.getAttributeValue("file"));
                            addNumerator(h, e.getAttributeValue("id"));

                            addNumerator(droolsN);
                        }

                        if (type != null && type.equals("DROOLS5")) {
                            DroolsNumerator5 droolsN = new DroolsNumerator5();
                            droolsN.setNumeratorName(e.getAttributeValue("name"));
                            droolsN.setId(e.getAttributeValue("id"));
                            droolsN.setFile(e.getAttributeValue("file"));
                            droolsN.parseReplaceValues(e.getAttributeValue("replaceKeys"));
                            Hashtable<String, String> h = new Hashtable<String, String>();
                            h.put("type", type);
                            h.put("numeratorName", e.getAttributeValue("name"));
                            h.put("id", e.getAttributeValue("id"));
                            h.put("replaceKeys", e.getAttributeValue("replaceKeys"));
                            //h.put("file", e.getAttributeValue("file"));
                            addNumerator(h, e.getAttributeValue("id"));

                            addNumerator(droolsN);
                        }

                    }


                    meas = root.getChildren("Denominator");
                    for (int j = 0; j < meas.size(); j++) {
                        XmlElement e = meas.get(j);
                        String type = e.getAttributeValue("type");
                        if (type != null && type.equals("SQL")) {
                            SQLDenominator sqlD = new SQLDenominator();
                            sqlD.setDenominatorName(e.getAttributeValue("name"));
                            sqlD.setId(e.getAttributeValue("id"));
                            sqlD.setSQL(e.getText());
                            sqlD.parseReplaceValues(e.getAttributeValue("replaceKeys"));
                            addDenominator(sqlD);
                        } else if (type != null && type.equals("PatientSetDenominator")) {
                            PatientSetDenominator psD = new PatientSetDenominator();
                            psD.setDenominatorName(e.getAttributeValue("name"));
                            psD.setId(e.getAttributeValue("id"));
                            addDenominator(psD);
                        }
                    }
                } catch (Exception e) {
                    MiscUtils.getLogger().error("Error", e);
                } finally {
                    if (is != null) {
                        try {
                            is.close();
                        } catch (IOException ignored) {
                        }
                    }
                }
                loaded = true;
            }
        }
    }


}
