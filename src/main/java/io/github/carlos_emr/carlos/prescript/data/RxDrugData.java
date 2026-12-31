/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Originally written for the Department of Family Medicine, McMaster University.
 * Now maintained by the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 *
 * Modifications by CARLOS Contributors, 2026.
 */


package io.github.carlos_emr.carlos.prescript.data;

import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.medication.AllergyAlerts;
import io.github.carlos_emr.carlos.prescript.util.RxDrugRef;
import io.github.carlos_emr.carlos.utility.DoseText;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.StringJoiner;
import java.util.Vector;

public class RxDrugData {
    private static final String STRENGTH = "strength";

    /**
     * Suggest Alias description here.
     *
     * @param alias
     * @param aliasComment
     * @param id
     * @param name
     * @param provider
     * @throws Exception
     */
    public void suggestAlias(String alias, String aliasComment, String id, String name, String provider) throws Exception {
        RxDrugRef d = new RxDrugRef();
        d.suggestAlias(alias, aliasComment, id, name, provider);
    }


    /**
     * The strength of an ingredient as DrugRef sent it, written without a trailing zero.
     *
     * <p>DrugRef holds the strength as a float and sends that float's text, so a 250 mg capsule
     * arrives as "250.0"; an older service sent an XML-RPC double. The Rx pages copy this text
     * into the staged generic name and dosage, which are stored with the prescription, so it is
     * written here once as a plain decimal (#6185). Text that is not a single number is kept as
     * sent.
     *
     * @param sent the value of the component's {@code strength} member
     * @return the strength text
     * @throws NullPointerException if DrugRef sent no strength member. Such a component was always
     *     refused (the line this replaces called {@code toString()} on it); it still is, so that
     *     no page stages a product whose strength is unknown as if it had none
     */
    static String strengthText(Object sent) {
        Objects.requireNonNull(sent, "DrugRef sent a component with no strength");
        if (sent instanceof Float number) {
            return DoseText.of(number.floatValue());
        }
        if (sent instanceof Number number) {
            return DoseText.of(number.doubleValue());
        }
        return DoseText.ofNumericText(sent.toString());
    }

    /**
     * Full Drug Monograph.
     */
    public class DrugMonograph {

        public String name;        // : string. International nonproprietary name (INPN) of this drug (=generic)
        public String atc;         //: string. ATC code
        public String regionalIdentifier;
        //     generics : struct. Lists all generic components (usually just one). Key (string) is the generic name, value (integer) is the repective primary key
        public boolean essential;  //: True if this drug is on the WHO essential drug list
        public String product;     //: string. If this drug is not a generic, the product brand name is listed under this key, else this key is not available
        public String action;      //: string. Description of mode of action.
        public Vector indications; //: array of Indications. Each struct has indication as key, and a struct as value containing the following keys:
        public Vector components = new Vector();
        public Vector contraindications; //: array of contraindications. Each struct has contraindication as key, and a struct as value containing the following keys:
        public String[] practice_points; //: array of strings
        public String paediatric_use; //:  string. Describing special considerations in paediatric use
        public String[] common_adverse_effects; //: array of strings
        public String[] rare_adverse_effects;   //: array of strings
        public Vector dosage; //array of Dosage
        public String drugForm; //drug form
        public Vector route = new Vector(); //route for taking drug

        public ArrayList<DrugComponent> drugComponentList = new ArrayList<DrugComponent>();
        public PregnancyUse pregnancyUse;
        public LactationUse lactationUse;
        public RenalImpairment renalImpairment;
        public HepaticImpairment hepaticImpairment;

		public Integer drugId;

        public DrugMonograph() {
            //default
        }

        public DrugMonograph(Hashtable hash) {
            MiscUtils.getLogger().debug(hash);
            // A null hash is DrugRef reporting "no record for that key", not a
            // programming error: RxDrugRef.getDrug2 and getDrugByDIN both return
            // null for an empty XML-RPC result, and both feed this constructor
            // directly. Dereferencing it threw NullPointerException out of
            // RxWriteScriptController.createNewRx, which reaches the browser as a 500
            // on the staging XHR — so the drug the clinician picked silently
            // failed to stage, with nothing on screen to say why.
            //
            // Degrade to the same empty monograph the no-arg constructor builds.
            // Every collection a caller reads (components, route,
            // drugComponentList) is initialised at its declaration, and the
            // prescribing path already guards for an empty component list, so the
            // prescription still stages under the name the clinician chose — just
            // without the DrugRef enrichment that does not exist for it anyway.
            if (hash == null) {
                return;
            }
            name = (String) hash.get("name");
            atc = (String) hash.get("atc");
            product = (String) hash.get("product");
			regionalIdentifier = (String) hash.get("regional_identifier");
            drugForm = (String) hash.get("drugForm");
            String drugIdString = (String) hash.get("drugId");
			if (StringUtils.isNumeric(drugIdString)) {
                try {
				    drugId = Integer.parseInt(drugIdString);
                } catch (NumberFormatException e) {
                    MiscUtils.getLogger().warn("Unable to parse drugId: " + drugIdString, e);
                    drugId = null;
                }
            }

            Vector drugRoute = (Vector) hash.get("drugRoute");
            if (drugRoute != null) {
                for (int i = 0; i < drugRoute.size(); i++) {
                    String r = (String) drugRoute.get(i);

                    route.add(r);
                }
            }

            // DrugRef records for some products (and partially-populated drugref2
            // databases) omit the "components" key entirely; guard it the same way
            // as "drugRoute" above so a monograph without components still constructs
            // instead of NPEing and silently blanking the Rx staging pane.
            Vector comps = (Vector) hash.get("components");
            if (comps != null) {
                for (int i = 0; i < comps.size(); i++) {

                    Hashtable h = (Hashtable) comps.get(i);
                    DrugComponent comp = new DrugComponent(h);
                    components.add(comp);
                    drugComponentList.add(comp);
                }
            }

//			gcnCode = (String) hash.get("gcnCode");

        }

        class Contraindications {
            int code;          // integer. Drugref condition code primary key.
            int severity;      // : integer (1-3, 3 being absolute contraindication)
            String comment;    // : string
        }

        class Indications {
            int code;         // : integer. Drugref condition code primary key
            boolean firstline; // : boolean. True if for this indication this drug is considered a first line treatment.
            String comment;   // : string
        }

        class PregnancyUse {    //: struct with following keys:
            char code;    // : character. ADEC category
            String comment; // : string
        }

        class LactationUse {  //: struct with following keys:
            int code;          // : integer. 1=compatible, 2=restricted, 3=dangerous
            String comment;    // : string
        }

        class RenalImpairment { //: struct with following keys:
            int code;            // : integer. 1=compatible, 2=restricted, 3=dangerous
            String comment;      // : string
        }

        class HepaticImpairment { //: struct with following keys:
            int code;              //: integer. 1=compatible, 2=restricted, 3=dangerous
            String comment;        // : string
        }

        class Dosage {
            String text; //: string. If this key is available, only free text dosage information is available, as described in this string.
            int indication; // : integer. Drugref condition code primary key. 0 is wild card, indicating general dosage recommendation.
            String units;   //: string. SI unit for this dosage
            int calculation_base_units; //: integer. 0=not applicable, 1=age in months, 2=age in years, 3=kg body weight, 4=cm2 body surface
            double calculation_base; // : real. Meaning depends on calculation_base_units
            double starting_range;  // : real. Usual mimimal recommended dosage
            double upper_range; // : real. Usual maximal recommended dosage
            int frequency_units; //: integer. 0=not applicable, 1=seconds, 2=minutes, 3=hours, 4=days, 5=weeks, 6=months, 7=years
            int frequency;       //: integer. How often this drug should be administered
            int duration_units; //: integer. Same as frequency_units, additional value 8='times'
            int duration_minimum; //; integer. How long a usual course of this drug should be given. -1 is permanent, -2=p.r.n.
            int duration_maximum; // : integer. -1 is permanent, -2=p.r.n.
            boolean constrained;  //: boolean. If true, no automazied dosage suggestion must be generated, prescriber must read comment. (e.g. dosage per body surface etc.)
            String comment;
        }


        public class DrugComponent {

            public String name;
            public String strength;
            public String unit;

            public DrugComponent() {
                // default
            }

            public DrugComponent(Hashtable h) {
                name = (String) h.get("name");
                strength = strengthText(h.get(STRENGTH));
                unit = (String) h.get("unit");
            }

            public String getName() {
                return name;
            }

            public String getStrength() {
                return strength;
            }

            public String getUnit() {
                return unit;
            }

            @Override
            public String toString() {
                return getClass().getSimpleName() + "[protected]";
            }

        }

        public String getName() {
            return name;
        }

        public String getAtc() {
            return atc;
        }

        public String getRegionalIdentifier() {
            return regionalIdentifier;
        }

        public boolean isEssential() {
            return essential;
        }

        public String getProduct() {
            return product;
        }

        public String getAction() {
            return action;
        }

        public Vector getIndications() {
            return indications;
        }

        public ArrayList<DrugComponent> getDrugComponentList() {
            return drugComponentList;
        }

        public Vector getComponents() {
            return components;
        }

        public Vector getContraindications() {
            return contraindications;
        }

        public String[] getPractice_points() {
            return practice_points;
        }

        public String getPaediatric_use() {
            return paediatric_use;
        }

        public String[] getCommon_adverse_effects() {
            return common_adverse_effects;
        }

        public String[] getRare_adverse_effects() {
            return rare_adverse_effects;
        }

        public Vector getDosage() {
            return dosage;
        }

        public String getDrugForm() {
            return drugForm;
        }

        public Vector getRoute() {
            return route;
        }

        public PregnancyUse getPregnancyUse() {
            return pregnancyUse;
        }

        public LactationUse getLactationUse() {
            return lactationUse;
        }

        public RenalImpairment getRenalImpairment() {
            return renalImpairment;
        }

        public HepaticImpairment getHepaticImpairment() {
            return hepaticImpairment;
        }

        @Override
        public String toString() {
            return getClass().getSimpleName() + "[protected]";
        }

    }

    /**
     * Minimum Drug Data
     */
    public class MinDrug {

        public String pKey;
        public String name;
        public String type;
        public Tag tag;

        MinDrug() {
            // default
        }

        MinDrug(Hashtable h) {
			// Fix ClassCastException: Hashtable values may be non-String types (e.g., Integer)
			// Use String.valueOf() with null checks instead of unsafe direct casting
			Object idVal = h.get("id");
			this.pKey = (idVal != null) ? String.valueOf(idVal) : null;
			Object nameVal = h.get("name");
			this.name = (nameVal != null) ? String.valueOf(nameVal) : null;
			Object categoryVal = h.get("category");
			this.type = (categoryVal != null) ? String.valueOf(categoryVal) : null;
            MiscUtils.getLogger().debug("pkey " + pKey + " name " + name + " type " + type);
        }

        public String getpKey() {
            return pKey;
        }

        public String getName() {
            return name;
        }

        public String getType() {
            return type;
        }

        public Tag getTag() {
            return tag;
        }

        @Override
        public String toString() {
            return getClass().getSimpleName() + "[protected]";
        }
    }

    /**
     * Assign DrugSearch data.
     */
    public class DrugSearch {

        ArrayList brand = null;
        ArrayList gen = null;
        ArrayList afhcClass = null;
        int totalSearch;
        boolean empty = false;
        public boolean failed = false;
        public String errorMessage = null;

        DrugSearch() {
            brand = new ArrayList();
            gen = new ArrayList();
            afhcClass = new ArrayList();
        }

        public void processResult(Vector vec) {
            for (int i = 0; i < vec.size(); i++) {
                Hashtable h = (Hashtable) vec.get(i);
                if (!h.get("name").equals("None found")) {
                    MinDrug d = new MinDrug(h);

                    if (d.type.equals("13")) {
                        brand.add(d);
                    } else if (d.type.equals("11") || d.type.equals("12")) {
                        gen.add(d);
                    } else if (d.type.equals("8") || d.type.equals("10")) {
                        afhcClass.add(d);
                    }
                } else {
                    this.setEmpty(true);
                }
            }
        }

        public boolean isEmpty() {
            return empty;
        }

        public void setEmpty(boolean b) {
            empty = b;
        }

        public java.util.ArrayList getBrand() {
            return brand;
        }

        public void setBrand(java.util.ArrayList brand) {
            this.brand = brand;
        }

        public java.util.ArrayList getGen() {
            return gen;
        }

        public void setGen(java.util.ArrayList gen) {
            this.gen = gen;
        }

        public java.util.ArrayList getAfhcClass() {
            return afhcClass;
        }

        public void setAfhcClass(java.util.ArrayList afhcClass) {
            this.afhcClass = afhcClass;
        }

        @Override
        public String toString() {
            return getClass().getSimpleName() + "[protected]";
        }
    }

    public class Tag {

        public int source;
        public int sources;
        public String language;
        public int languages;
        public String country;
        public int countries;
        public int author;
        public int authors;
        public String modified_after;
        boolean return_tags;
		/*
        hashtable.put("classes", new Boolean(true));
        hashtable.put("generics", new Boolean(true));
        hashtable.put("branded", new Boolean(true));
        hashtable.put("composites", new Boolean(true));
        hashtable.put("return_tags", new Boolean(false));
		 */

        public Tag() {
            // default
        }

        public Tag(Hashtable h) {
            source = getInt(h.get("source")); //, new Integer(0));
            sources = getInt(h.get("sources")); //, new Integer(sources));
            language = (String) h.get("language"); //, "");
            languages = getInt(h.get("languages")); //, new Integer(languages));
            country = (String) h.get("country"); //,"");
            countries = getInt(h.get("countries")); //;, new Integer(countries));
            author = getInt(h.get("author")); //, new Integer(0));
            authors = getInt(h.get("authors")); //, new Integer(authors));
            modified_after = (String) h.get("modified_after"); //, new SimpleDateFormat("yyyy-MM-dd").parse(modified_after));
            //return_tags      =h.get("return_tags"); //, Boolean.toString(return_tags));

        }

        int getInt(Object obj) {
            try {
                return Integer.parseInt(obj.toString());
            } catch (Exception e) {
                return -1;
            }
        }

        public int getSource() {
            return source;
        }

        public int getSources() {
            return sources;
        }

        public String getLanguage() {
            return language;
        }

        public int getLanguages() {
            return languages;
        }

        public String getCountry() {
            return country;
        }

        public int getCountries() {
            return countries;
        }

        public int getAuthor() {
            return author;
        }

        public int getAuthors() {
            return authors;
        }

        public String getModified_after() {
            return modified_after;
        }

        public boolean isReturn_tags() {
            return return_tags;
        }

        @Override
        public String toString() {
            return getClass().getSimpleName() + "[protected]";
        }

    }

    /**
     * Get drug list by partial search string.
     * All drugs, All classes, All activity
     *
     * @param searchStr
     * @return
     */
    public DrugSearch listDrug(String searchStr) {
        DrugSearch drugSearch = new DrugSearch();
        RxDrugRef drugRef = new RxDrugRef();
        Vector vec = new Vector();
        //Vector vec = drugRef.list_drugs(searchStr, hashtable);
        try {
            vec = drugRef.list_drug_element(searchStr);
        } catch (Exception connEx) {
            drugSearch.failed = true;
            drugSearch.errorMessage = connEx.getMessage();
        }
        if (!drugSearch.failed) {
            drugSearch.processResult(vec);
        }
        return drugSearch;
    }

    /**
     * Get drug list by partial search string Version 2.
     * All drugs, All classes, All activity
     *
     * @param searchStr
     * @return
     */
    public DrugSearch listDrug2(String searchStr) {
        DrugSearch drugSearch = new DrugSearch();
        RxDrugRef drugRef = new RxDrugRef();
        Vector vec = new Vector();
        //Vector vec = drugRef.list_drugs(searchStr, hashtable);
        try {
            vec = drugRef.list_drug_element2(searchStr);
        } catch (Exception connEx) {
            drugSearch.failed = true;
            drugSearch.errorMessage = connEx.getMessage();
        }
        if (!drugSearch.failed) {
            drugSearch.processResult(vec);
        }
        return drugSearch;
    }

    /**
     * Get all drugs by search string and specific route.
     *
     * @param searchStr
     * @param searchRoute
     * @return
     */
    public DrugSearch listDrugByRoute(String searchStr, String searchRoute) {
        DrugSearch drugSearch = new DrugSearch();
        RxDrugRef drugRef = new RxDrugRef();
        Vector vec = new Vector();
        //Vector vec = drugRef.list_drugs(searchStr, hashtable);
        try {
            vec = drugRef.list_drug_element_route(searchStr, searchRoute);
        } catch (Exception connEx) {
            drugSearch.failed = true;
            drugSearch.errorMessage = connEx.getMessage();
        }
        if (!drugSearch.failed) {
            drugSearch.processResult(vec);
        }
        return drugSearch;
    }

    /**
     * Get all drugs that contain specific Element (partial)
     *
     * @param searchStr
     * @return
     */
    public DrugSearch listDrugFromElement(String searchStr) {
        DrugSearch drugSearch = new DrugSearch();
        RxDrugRef drugRef = new RxDrugRef();
        Vector vec = new Vector();
        try {
            vec = drugRef.list_brands_from_element(searchStr);
        } catch (Exception connEx) {
            drugSearch.failed = true;
            drugSearch.errorMessage = connEx.getMessage();
        }
        if (!drugSearch.failed) {
            drugSearch.processResult(vec);
        }
        return drugSearch;
    }

    /**
     * Get drug with DrugRef ID key
     *
     * @param pKey
     * @return
     * @throws Exception
     */
    public DrugMonograph getDrug(String pKey) throws Exception {
        RxDrugRef d = new RxDrugRef();
        Hashtable h = d.getDrug(pKey, Boolean.TRUE);
        if (h == null) {
            // Deliberately a throw, not an empty monograph. Both callers built their control flow
            // on "not found" leaving the try block: RxAddAllergyController keeps its fallback
            // regionalIdentifier (losing it silently disables drug-allergy interaction checks for
            // that allergy), and RxChooseDrugController stages nothing rather than a nameless
            // prescription item. When the constructor became null-tolerant for the display-only
            // paths, an empty monograph started flowing THROUGH those catches and overwrote the
            // fallbacks with nulls — this restores the old outcome as an intentional signal
            // instead of the accidental NPE it used to be.
            throw new java.util.NoSuchElementException("DrugRef has no record for drug id " + pKey);
        }
        return new DrugMonograph(h);
    }


    /**
     * Get drug with DrugRef ID key. Version 2
     *
     * @param pKey
     * @return
     * @throws Exception
     */
    public DrugMonograph getDrug2(String pKey) throws Exception {
        RxDrugRef d = new RxDrugRef();
		return new DrugMonograph(d.getDrug2(pKey, Boolean.TRUE));
    }

    /**
     * Get the drug package data by a Regional DIN number.
     *
     * @param DIN
     * @return
     * @throws Exception
     */
    public DrugMonograph getDrugByDIN(String DIN) throws Exception {
        RxDrugRef drugRef = new RxDrugRef();
        Hashtable<String, Object> returnVal = drugRef.getDrugByDIN(DIN, Boolean.TRUE);
        return new DrugMonograph(returnVal);
    }


    /**
     * Get the drug form (packaging) with DrugRef ID.
     *
     * @param pKey
     * @return
     * @throws Exception
     */
    public String getDrugForm(String pKey) throws Exception {
        RxDrugRef d = new RxDrugRef();
        Hashtable h = d.getDrugForm(pKey);
        // Same contract as getDrug2 above: null means "not found", not "crash".
        return h == null ? null : (String) h.get("pharmaceutical_cd_form");
    }

    /**
     * Get drug Generic Name with DrugRef ID.
     * Be careful. A Generic Drug will not have a accurate
     * Generic Name.
     *
     * @param pKey
     * @return
     * @throws Exception
     */
    public String getGenericName(String pKey) throws Exception {
        RxDrugRef d = new RxDrugRef();
        Hashtable h = d.getGenericName(pKey);
        // Same contract as getDrug2 above: null means "not found", not "crash".
		return h == null ? null : (String) h.get("name");
    }


    /**
     * Get drug Generic Name with DrugRef ID.
     * Overload method.
     *
     * @param pKey
     * @return
     * @throws Exception
     */
    public String getGenericName(int pKey) throws Exception {
        return getGenericName(pKey + "");
    }

    /**
     * Get the drug form (packaging) with Drug Code??.
     *
     * @param drugCode
     * @return
     */
    @Deprecated
    public ArrayList getFormFromDrugCode(String drugCode) {
        ArrayList lst = new ArrayList();
        Vector v = new Vector();
        RxDrugRef d = new RxDrugRef();
        v = d.getFormFromDrugCode(drugCode);
        for (int i = 0; i < v.size(); i++) {
            Hashtable h = (Hashtable) v.get(i);
            lst.add(h.get("form"));
        }
        return lst;
    }

    /**
     * Get ??
     *
     * @return ArrayList
     */
    @Deprecated
    public ArrayList getDistinctForms() {
        ArrayList lst = new ArrayList();
        Vector v = new Vector();
        RxDrugRef d = new RxDrugRef();
        v = d.getDistinctForms();
        for (int i = 0; i < v.size(); i++) {
            Hashtable h = (Hashtable) v.get(i);
            lst.add(h.get("form"));
        }
        return lst;
    }

    /**
     * Get a list of available Routes from official drug code.
     *
     * @param drugCode
     * @return ArrayList
     */
    @Deprecated
    public ArrayList getRouteFromDrugCode(String drugCode) {
        ArrayList lst = new ArrayList();
        Vector v = new Vector();
        RxDrugRef d = new RxDrugRef();
        v = d.getRouteFromDrugCode(drugCode);
        for (int i = 0; i < v.size(); i++) {
            Hashtable h = (Hashtable) v.get(i);
            lst.add(h.get("route"));
        }
        return lst;
    }

    /**
     * Get a list of drug strengths from official drug code.
     *
     * @param drugCode
     * @return Hashtable
     */
    @Deprecated
    public Hashtable getStrengths(String drugCode) {
        StringJoiner dosages = new StringJoiner("/");
        StringJoiner ingredients = new StringJoiner("/");
        for (Object entry : new RxDrugRef().getStrengths(drugCode)) {
            Hashtable<?, ?> row = (Hashtable<?, ?>) entry;
            String amount = (String) row.get(STRENGTH);
            String unit = (String) row.get("strength_unit");
            dosages.add(amount + " " + unit);
            ingredients.add((String) row.get("ingredient"));
        }
        Hashtable<String, String> result = new Hashtable<>();
        result.put("dosage", dosages.toString());
        result.put("dosageDef", ingredients.toString());
        return result;
    }


    /**
     * Get a list of drug Strengths with the Official Drug code.
     *
     * @param drugCode
     * @return Hashtable
     */
    @Deprecated
    public Hashtable getStrengthsLists(String drugCode) {
        Hashtable retHash = new Hashtable();

        ArrayList lst = new ArrayList();
        Vector v = new Vector();
        RxDrugRef d = new RxDrugRef();
        v = d.getStrengths(drugCode);
        ArrayList dosage = new ArrayList();
        ArrayList dosageDef = new ArrayList();
        for (int i = 0; i < v.size(); i++) {
            Hashtable h = (Hashtable) v.get(i);
            dosage.add(((String) h.get(STRENGTH)) + " " + ((String) h.get("strength_unit")));
            dosageDef.add((h.get("ingredient")));

        }

        //select ingredient, strength, strength_unit
        retHash.put("dosage", dosage);
        retHash.put("dosageDef", dosageDef);

        return retHash;

    }

    /**
     * Get Allergy Warnings by drug ATC code and a list of the patients
     * Allergy codes.
     *
     * @param atcCode
     * @param allerg
     * @return Allergy[]
     * @throws Exception
     */
    public Allergy[] getAllergyWarnings(String atcCode, Allergy[] allerg) throws Exception {
        return getAllergyWarnings(atcCode, allerg, null);
    }

    /**
     * Returns allergy warnings for the given drug ATC code against the patient's allergy list.
     * Calls the DrugRef XML-RPC service to identify which of the provided allergies are
     * triggered by the specified drug. Optionally collects allergies that could not be
     * matched by the service into the {@code missing} list.
     *
     * <p>ATC class allergens ({@link AllergyAtcClass}, the Penicillin and Sulfa shortcuts) are also
     * checked here from their class code: a drug whose ATC code is under the class is a warning.
     * For a shortcut outside that prefix, the DIN overload also compares active ingredients;
     * without ingredient data the shortcut stays unchecked. DrugRef cannot be relied on alone, because it resolves a
     * class by its name, which a DPD extract may not carry. A warning DrugRef returns is kept, and
     * for a shortcut allergy DrugRef is asked under both of the class's names (AHFS, as the old
     * shortcut recorded it, and ATC), so a product the DPD files outside the ATC class but under
     * the AHFS one still warns.</p>
     *
     * @param atcCode  String the ATC code of the drug to check for allergy warnings
     * @param allergies Allergy[] array of patient allergies to check against; must not be null
     *                 or contain null
     * @param missing  List&lt;Allergy&gt; optional list to collect allergies that could not be
     *                 matched by the DrugRef service; pass null to discard missing results
     * @return Allergy[] array of allergies that triggered warnings for the specified drug, in
     *         the order of {@code allergies}; empty array if no warnings are found
     * @throws Exception if the drug reference service call fails
     * @since 2026-02-26
     */
    public Allergy[] getAllergyWarnings(String atcCode, Allergy[] allergies, List<Allergy> missing) throws Exception {
        return getAllergyWarnings(atcCode, allergies, missing, null);
    }

    /**
     * Also checks the exact DIN's active ingredients for shortcut allergens outside J01C/J01E.
     * Missing ingredient data leaves an out-of-class shortcut unchecked, rather than falsely clear.
     * Legacy callers without a DIN retain confirmed warnings but cannot assert an ingredient all-clear.
     */
    public Allergy[] getAllergyWarnings(String atcCode, Allergy[] allergies, List<Allergy> missing, String din) throws Exception {
        if (allergies.length == 0) return new Allergy[0];
        // DrugRef cannot compare an unidentified product. Both prescription views display
        // unchecked drug allergies separately from a completed negative check.
        if (missingIdentifier(atcCode) && missingIdentifier(din)) {
            for (Allergy allergy : allergies) {
                if (AllergyAlerts.needsDrugReview(Objects.requireNonNull(allergy))) {
                    if (missing == null) throw new IllegalStateException("Product has no allergy check identifier");
                    missing.add(allergy);
                }
            }
            return new Allergy[0];
        }
        Vector<Map<String, String>> allergyData = new Vector<>();
        for (int i = 0; i < allergies.length; i++) {
            // Callers pass the patient's allergy list; a null entry is a caller bug, refused here
            // before DrugRef is asked rather than surfacing later as an unexplained NPE.
            Allergy allergy = Objects.requireNonNull(allergies[i], "allergies must not contain null");
            AllergyAtcClass.Shortcut shortcut = AllergyAtcClass.shortcutOf(allergy);
            if (shortcut != null) {
                // A shortcut allergy is asked under both names DrugRef may hold the class under, as
                // the AHFS class the old shortcut recorded and as the ATC class (#4576). The AHFS
                // class also covers products the DPD files outside the ATC class, such as an
                // H. pylori pack containing amoxicillin. Both entries carry this allergy's index.
                allergyData.add(allergyItem(i, shortcut.allergen(), String.valueOf(AllergyAtcClass.AHFS_TYPE_CODE), shortcut.atcClass(), null));
                allergyData.add(allergyItem(i, shortcut.allergen(), String.valueOf(AllergyAtcClass.TYPE_CODE), shortcut.atcClass(), null));
                continue;
            }
            allergyData.add(allergyItem(i, allergy.getDescription() == null ? "" : allergy.getDescription(),
                    String.valueOf(allergy.getTypeCode()), allergy.getAtc() == null ? "" : allergy.getAtc(),
                    allergy.getRegionalIdentifier()));
        }
        List<?> response = new RxDrugRef().getAlergyWarnings(atcCode, allergyData);
        if (response == null || response.isEmpty() || !(response.getFirst() instanceof Map<?, ?> result)
                || !(result.get("warnings") instanceof List<?> warnings)
                || !(result.get("missing") instanceof List<?> unchecked)) {
            throw new IllegalStateException("DrugRef returned an incomplete allergy-check response");
        }
        // Flags by position, not lists of allergies: an unsaved Allergy has no id, and
        // Allergy.equals compares ids.
        boolean[] warned = resolveAllergyIndices(warnings, allergies.length);
        boolean[] notChecked = resolveAllergyIndices(unchecked, allergies.length);
        DrugMonograph ingredientSource = null;
        boolean ingredientsRequested = false;
        // Prefix matches provide confirmed class warnings. Shortcut products outside those
        // prefixes also need their exact ingredients; absence from a class is not proof that a
        // combination product contains none of its members (#4680).
        for (int i = 0; i < allergies.length; i++) {
            String classCode = AllergyAtcClass.classCodeOf(allergies[i]);
            if (classCode == null) continue;
            if (AllergyAtcClass.covers(classCode, atcCode)) {
                warned[i] = true;
                notChecked[i] = false;
                continue;
            }
            AllergyAtcClass.Shortcut shortcut = AllergyAtcClass.shortcutOf(allergies[i]);
            if (shortcut == null) {
                if (AllergyAtcClass.decides(classCode, atcCode)) notChecked[i] = false;
                continue;
            }
            if (warned[i]) continue;
            if (!ingredientsRequested) {
                ingredientsRequested = true;
                if (StringUtils.isNotBlank(din)) {
                    try {
                        ingredientSource = getDrugByDIN(din);
                    } catch (Exception failure) {
                        // Keep confirmed ATC/DrugRef warnings; only the ingredient comparison failed.
                        MiscUtils.getLogger().warn("Allergy ingredient lookup failed; failureType={}", failure.getClass().getSimpleName());
                    }
                }
            }
            // An empty/partial monograph cannot prove the absence of a class ingredient.
            boolean complete = ingredientSource != null && !ingredientSource.getDrugComponentList().isEmpty()
                    && ingredientSource.getDrugComponentList().stream().allMatch(component -> component != null
                    && StringUtils.isNotBlank(component.getName()));
            notChecked[i] = !complete;
            if (ingredientSource != null && ingredientSource.getDrugComponentList().stream()
                    .anyMatch(component -> component != null && shortcut.coversIngredient(component.getName()))) {
                warned[i] = true;
                notChecked[i] = false;
            }
        }
        List<Allergy> found = new ArrayList<>();
        for (int i = 0; i < allergies.length; i++) {
            if (warned[i]) found.add(allergies[i]);
            else if (notChecked[i] && missing != null && AllergyAlerts.needsDrugReview(allergies[i])) {
                missing.add(allergies[i]);
            }
        }
        return found.toArray(new Allergy[0]);
    }

    private static boolean missingIdentifier(String code) {
        return code == null || code.isBlank() || "null".equalsIgnoreCase(code.strip());
    }

    /** One allergy as DrugRef's get_allergy_warnings takes it; {@code index} is its position in the caller's array. */
    private static Map<String, String> allergyItem(int index, String description, String type, String atc, String regionalIdentifier) {
        Map<String, String> item = new Hashtable<>();
        item.put("id", String.valueOf(index));
        item.put("description", description);
        item.put("type", type);
        item.put("ATC", atc);
        if (regionalIdentifier != null) item.put("uuid", regionalIdentifier);
        return item;
    }

    private static boolean[] resolveAllergyIndices(List<?> indices, int allergyCount) {
        boolean[] result = new boolean[allergyCount];
        for (Object value : indices) {
            if (!(value instanceof String text)) {
                throw new IllegalStateException("DrugRef returned a non-string allergy index");
            }
            int index = Integer.parseInt(text);
            if (index < 0 || index >= allergyCount) {
                throw new IllegalStateException("DrugRef returned an out-of-range allergy index");
            }
            result[index] = true;
        }
        return result;
    }


    /**
     * Get a list of Interactions from a list of ATC Codes.
     *
     * @param atcCodes
     * @return
     * @throws Exception
     */
    public Interaction[] getInteractions(Vector atcCodes) throws Exception {
        Interaction[] arr = {};
        ArrayList lst = new ArrayList();
        Vector v = new Vector();
        RxDrugRef d = new RxDrugRef();
        v = d.getInteractions(atcCodes);
        for (int i = 0; i < v.size(); i++) {
            Hashtable h = (Hashtable) v.get(i);
            Interaction inact = new Interaction();
            inact.affectedatc = (String) h.get("affectedatc");
            inact.affecteddrug = (String) h.get("affecteddrug");
            inact.affectingatc = (String) h.get("affectingatc");
            inact.affectingdrug = (String) h.get("affectingdrug");
            inact.effect = (String) h.get("effect");
            inact.evidence = (String) h.get("evidence");
            inact.significance = (String) h.get("significance");
            inact.comment = (String) h.get("comment");
            lst.add(inact);

        }
        MiscUtils.getLogger().debug(lst.size());
        arr = (Interaction[]) lst.toArray(arr);
        MiscUtils.getLogger().debug(arr.length);
        return arr;
    }


    public class Interaction implements Comparable<Interaction> {
        Interaction copy() {
            Interaction result = new Interaction();
            result.significance = significance;
            result.affectingatc = affectingatc;
            result.affectingdrug = affectingdrug;
            result.evidence = evidence;
            result.effect = effect;
            result.affecteddrug = affecteddrug;
            result.affectedatc = affectedatc;
            result.comment = comment;
            return result;
        }

        /** Show major, moderate and minor interactions first. All ungraded warnings tie for last. */
        @Override
        public int compareTo(Interaction other) {
            return Integer.compare(other.significanceRank(), significanceRank());
        }

        private int significanceRank() {
            return switch (significance) {
                case "3" -> 3;
                case "2" -> 2;
                case "1" -> 1;
                case null, default -> 0;
            };
        }

        public String significance = null;
        public String affectingatc = null;
        public String affectingdrug = null;
        public String evidence = null;
        public String effect = null;
        public String affecteddrug = null;
        public String affectedatc = null;
        public String comment = null;
    }

}
