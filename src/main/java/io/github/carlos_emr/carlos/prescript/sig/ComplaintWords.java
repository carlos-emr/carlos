/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.sig;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * The words with which a direction says why the drug is taken: {@code 1 tab BID left ear infection x 7 days}.
 *
 * <p>After {@code for} any word may be the reason. These are the words that are known to be one wherever they stand, so
 * that they do not withhold a quantity. None of them says how much or how often.
 *
 * @since 2026-12-22
 */
final class ComplaintWords {

    /** Complaints, diagnoses and their usual abbreviations. */
    private static final Set<String> COMPLAINTS = words("pain pains painful sore soreness sores ache aches aching"
            + " discomfort spasm spasms cramp cramps cramping swelling swollen inflammation inflamed infection"
            + " infections infected cellulitis abscess cyst cysts wound wounds burn burns bite bites sting stings"
            + " laceration ulcer ulcers lesion lesions lump lumps boil boils rash rashes hives itch itching itchy"
            + " irritation redness discharge bleeding bleed bruise bruising blisters numb tingling twitching tremor"
            + " tremors seizure seizures injury injuries trauma fracture fractures broken sprain strain dislocation"
            + " surgery procedure cancer tumor tumour tumors tumours malignancy metastases stone stones blockage"
            + " obstruction clot clots stroke tia failure disease diseases disorder disorders syndrome deficiency"
            + " insufficiency flare flares exacerbation exacerbations relapse recurrence symptoms attack attacks"
            + " reaction reactions cold colds flu influenza covid cough coughing sneezing congestion mucus phlegm"
            + " sputum wheeze wheezing asthma copd aecopd pna strep croup tb ltbi throat fever fevers chills sweats"
            + " sweating nausea nauseated nauseous vomiting vomit diarrhea diarrhoea constipation gas bloating"
            + " indigestion heartburn"
            + " reflux gerd ibs ibd crohn's crohns uc pud pylori diff cdiff hemorrhoid hemorrhoids fissure fissures"
            + " anxiety anxious panic depression depressed mood bipolar agitation ptsd ocd adhd add mdd gad insomnia"
            + " sleep sleeplessness restless agitated nightmares craving cravings withdrawal dependence addiction"
            + " diabetes diabetic dm"
            + " dm1 dm2 t1dm t2dm niddm iddm htn hypertension hypotension cholesterol lipids lipid cad chf hf hfref"
            + " hfpef afib fib fibrillation flutter angina mi ihd pad pvd dvt dvts pe vte cva svt pvcs palpitations"
            + " thyroid hypothyroid hyperthyroid graves goiter goitre gout ra oa pmr sle lupus fms sciatica uti utis"
            + " bv std sti hiv aids hsv hpv vzv cmv ebv herpes shingles zoster chickenpox lyme malaria scabies lice"
            + " pinworm pinworms worms yeast candida thrush fungal fungus ringworm tinea athlete's jock acne rosacea"
            + " eczema wart warts balding bph prostate ed erectile dysfunction oab incontinence urgency nocturia"
            + " retention pms pmdd pcos menses menstrual menstruation flashes flushes contraception contraceptive"
            + " birth pregnancy lactation breastfeeding infertility fertility fibroids autism alzheimer's alzheimers"
            + " parkinson's parkinsons migraine migraines headache headaches vertigo dizziness ms als neuropathic rls"
            + " restless legs iron smoking cessation prophylaxis prevention kidney renal ckd aki transplant pink stye"
            + " styes macular degeneration amd aom ome earache earaches appetite weight loss obesity edema oedema"
            + " fluid lymphedema apnea hiccups drooling allergy allergies allergic resistance arthritic rheumatoid"
            + " mrsa pid prep pep toothache toothaches diaper blood pressure hair growth bunion bunions fasciitis"
            + " tunnel carpal whiplash concussion herniation herniated disc pinched ingrown bowel irritable bacterial"
            + " viral latent resistant severe moderate mild operative operation frozen tennis golfer's externa media"
            + " interna phn bee wasp insect dog cat alcohol colonoscopy prenatal type stage grade respiratory urinary"
            + " genital oral dental seasonal environmental sinusitis post cardiac gastric stasis varicose plantar"
            + " cluster tension brain fog screening dose-related support health control relief relieve management red"
            + " watery puffy burning stuffy runny blocked plugged crusty flaky scaly peeling cracked chapped");

    /** Endings of medical terms, which no dosing word has: {@code -itis}, {@code -osis}, {@code -emia}. */
    private static final String[] ENDINGS = {"itis", "osis", "oses", "emia", "aemia", "algia",
            "pathy", "pathies", "uria",
            "rrhea", "rrhoea", "rrhage", "oma", "omas", "ism", "tension", "phylaxis", "ectomy", "otomy", "ostomy",
            "penia", "lepsy", "pause", "megaly", "iasis", "ness", "plasia", "phagia", "pnea", "phobia", "plegia"};
    private static final int SHORTEST_TERM = 6;

    /** Parts of the body, for a place that is where it hurts and not where the dose goes. */
    private static final Set<String> BODY = words("eye eyes eyelid eyelids lid lids margins ear ears nostril"
            + " nostrils nose sinus"
            + " sinuses throat mouth gum gums tooth teeth tongue lip lips jaw cheek cheeks face head scalp neck chest"
            + " breast breasts nipple nipples back spine tailbone shoulder shoulders arm arms forearm forearms elbow"
            + " elbows wrist wrists hand hands finger fingers thumb thumbs nail nails toenail toenails side sides"
            + " flank flanks rib ribs hip hips groin buttock buttocks thigh thighs knee knees calf calves shin shins"
            + " leg legs ankle ankles heel heels foot feet toe toes armpit armpits axilla skin stomach abdomen belly"
            + " bowel bowels bladder kidney kidneys liver lung lungs heart prostate vagina rectum penis scrotum"
            + " testicle testicles muscle muscles joint joints bone bones nerve nerves vein veins canal");
    private static final Set<String> SIDES = words("left right both bilateral l r lt rt bil bilat");
    private static final Set<String> BEFORE_A_BODY_PART = words("big great little upper lower middle inner outer index"
            + " ring front");
    /** Before a number these words name one disease: {@code HSV 2}, {@code CKD stage 3}, {@code type 2}. */
    private static final Set<String> NUMBERED = words("covid hsv hpv hiv dm diabetes type stage grade class category"
            + " ckd"
            + " nyha herpes");

    private ComplaintWords() {
    }

    private static Set<String> words(String spaced) {
        return Set.copyOf(new HashSet<>(Arrays.asList(spaced.split(" "))));
    }

    /** A diagnosis can precede a site. Body parts and the ambiguous brand suffix in Dacudoses are insufficient. */
    static boolean isComplaintInName(String word) {
        return COMPLAINTS.contains(word) || !BODY.contains(word) && !word.endsWith("oses") && contains(word);
    }

    /**
     * Whether a word is known to name a complaint, a diagnosis or a part of the body.
     *
     * @param word String agreed lower-case spelling
     * @return boolean {@code true} for {@code cellulitis}, {@code OAB} and {@code hip}
     */
    static boolean contains(String word) {
        int dash = word.lastIndexOf('-');
        boolean numbered = dash > 0 && isNumbered(word.substring(0, dash));        // "hsv-1"
        if (numbered || COMPLAINTS.contains(word) || BODY.contains(word)) {
            return true;
        }
        for (String ending : ENDINGS) {
            if (word.length() >= SHORTEST_TERM && word.endsWith(ending)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether a word gives a number after it a meaning as a part of the diagnosis.
     *
     * @param word String agreed lower-case spelling
     * @return boolean {@code true} for {@code stage}
     */
    static boolean isNumbered(String word) {
        return NUMBERED.contains(word);
    }

    /**
     * Reads a part of the body with its side: {@code the left big toe}, {@code R ear canal}, {@code both knees}.
     *
     * @param tokens SigTokens the direction
     * @param i      int position
     * @return int the position after it, or -1
     */
    static int partOfBody(SigTokens tokens, int i) {
        int at = tokens.skip(i, "the", "your", "his", "her");
        while (tokens.in(at, SIDES) || tokens.in(at, BEFORE_A_BODY_PART)) {
            at++;
        }
        if (!tokens.in(at, BODY)) {
            return -1;
        }
        while (tokens.in(at, BODY)) {
            at++;
        }
        return at;
    }
}
