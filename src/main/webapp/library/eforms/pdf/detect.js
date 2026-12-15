// Label vocabulary and owner cues adapted from jw098/eform-generator (MIT, LICENSE-generator.txt).
const TAG_FOR = {
    any: {
        today: 'today',
        history: 'medical_history',
        meds: 'druglist_line',
        clinic: 'clinic_name',
        allergies: 'allergies_des',
    },
    patient: {
        name: 'patient_name',
        firstLastName: 'first_last_name',
        lastName: 'patient_nameL',
        firstName: 'patient_nameF',
        phone: 'phone',
        cell: 'cell',
        workPhone: 'phone2',
        email: 'email',
        address: 'addressline',
        city: 'city',
        province: 'province',
        postal: 'postal',
        hin: 'hin',
        hinVersion: 'hinversion',
        dob: 'dobc2',
        sex: 'sex',
        age: 'age',
        number: 'hin',
        sin: 'sin',
        fullAddress: 'address',
    }, // (the patient's MSP or OHIP number is their health number)
    clinician: {
        name: 'current_user',
        firstLastName: 'current_user_fname_lname',
        phone: 'clinic_phone',
        workPhone: 'clinic_phone',
        fax: 'clinic_fax',
        address: 'clinic_addressLine',
        city: 'clinic_city',
        province: 'clinic_province',
        postal: 'clinic_postal',
        number: 'current_user_ohip_no',
        college: 'current_user_cpsid',
    }, // (OSCAR 12 has no tag for their email)
    family: { name: 'doctor', firstLastName: 'doctor', number: 'doctor_ohip_no', college: 'doctor_cpsid' }, // (their phone isn't suggested, and OSCAR 12 has no tag for their fax or address)
    guardian: {}, // (OSCAR 12 has no tags for their details)
    office: {}, // ("FOR OFFICE USE ONLY": the receiving office fills these in)
    copy: {}, // ("Copy to", "cc": someone sent a copy; OSCAR 12 has no tags for them)
    consultant: {}, // ("Referred to", "Sleep disorder physician / facility": whom the patient is sent to)
};
const CARD_DATE = /\b(date|exp|expiry|expiration|expires?|issued?|renewal|validity|valid (until|through|to)|mm|yyyy|(?:dd|mm|yyyy|yy){2,3})\d*\b/;

// What a field asks for, from the whole words of its normalized label.
// A date is today's only when it is the form's ( "Date signed", "Date of referral", "Date sent":
// the day the clinician fills in, signs and sends it);
// any other is the date of something else ("Date of loss", "LMP (date)", "Date seen"), and an
// age is the patient's only when it is just "Age" ("Age at diagnosis", "Menopause (age)").
function askedFor(phrase) {
    let words = phrase.replaceAll(' ', '_');
    // (an abbreviation spelled with dots is one word: "D.O.B" -> "dob", "G.P" -> "gp")
    words = words.replace(
        /(^|_)((?:[a-z]_)+[a-z])(?=_|$)/g,
        (m, start, letters) => start + letters.replace(/_/g, '')
    );
    // ("to date" is so far, not a date: "include diagnosis & treatment to date", "Investigations to date")
    words = words.replace(/(^|_)to_date(?=_|$)/g, '$1so_far');
    // (whether one of the words matches `re`, a whole word or words)
    const hasWord = (re) => new RegExp('(^|_)(' + re + ')(_|$)').test(words);
    // (not in the chart, or not the patient's own: an appointment, a maiden name, a doctor or
    // date the patient was seen by before, the facility, who initials, signs or witnesses: "Name of
    // witness (print)", the patient's employer: "EMPLOYER ADDRESS", a choice the writer names:
    // "☐ Specialty Clinic (specify): ____")
    if (
        hasWord(
            'appointment|appt|maiden|seen|requisition|facility|initials|recorder|signature|sig|witness|employer|employers|time|hours|specify'
        )
    )
        return '';
    // (a name the patient goes by, or went by, isn't the one in the chart: "Preferred Name",
    // "Nickname", "Last name at birth (if different from above)")
    if (
        hasWord('preferred_name|nickname|alias|birth_name') ||
        (hasWord('at_birth') && hasWord('name|names|surname'))
    )
        return '';
    // (a second number or contact isn't the chart's: "Alternate telephone number", "Alternative
    // contact", "Other contact number"; not "Other names")
    if (hasWord('alternate|alternative|other_contact|other_phone|other_telephone|other_number')) return '';
    // (one field for all of someone's ways to be reached holds no one detail: "Referring Agency
    // Contact Information")
    if (hasWord('contact_information|contact_info|contact_details')) return '';
    if (hasWord('email|e_mail')) return 'email';
    // (one field for two details holds neither alone: "Phone & Fax: ____", "Address and telephone number")
    if (hasWord('fax|address') && hasWord('phone|telephone|tel')) return '';
    if (hasWord('fax')) return 'fax';
    const healthNumber = hasWord('phn|hin|personal_health_number|health_number|health_card|care_card|carecard');
    // A card's validity dates must not receive the identifier or its version code.
    if ((healthNumber || hasWord('msp|ohip|version_code')) && CARD_DATE.test(phrase)) return '';
    if (healthNumber) return hasWord('version') ? 'hinVersion' : 'hin';
    if (hasWord('version_code')) return 'hinVersion';
    if (hasWord('billing')) return 'billing';
    // (a clinician's MSP number by its name in BC: "Medical Practitioner Number", "Provider No.")
    if (hasWord('msp|ohip|practitioner_number|practitioner_no|provider_number|provider_no')) return 'number';
    if (hasWord('sin|social_insurance_number|social_insurance_no|social_insurance')) return 'sin';
    // (a clinician's licence with their college: "College ID #", "CPSID"; not a word in a name, "Name of college")
    if (
        hasWord('college_id|college_no|college_number|college_registration|cpsid|cpso|cpsbc') ||
        /^college$/.test(words)
    )
        return 'college';
    // ("born ____" is the birth date too, but not "Place born" or "Country born")
    if (
        hasWord('dob|date_of_birth|birth_date|birthdate|birth_year|year_of_birth') ||
        (hasWord('born') && !hasWord('place|country|city|town|province|where'))
    )
        return 'dob';
    // (a phone's kind in a letter: "Phone (c)", "Tel (W)")
    if (hasWord('cell|mobile') || (hasWord('phone|telephone|tel') && hasWord('c'))) return 'cell';
    if (hasWord('work_phone|business_phone') || (hasWord('phone|telephone|tel') && hasWord('w')))
        return 'workPhone';
    // (a number to reach someone at is their phone: "Contact Number", "Contact No.", "Ph#"; the second
    // of two is OSCAR's second phone, phone2: "Primary Contact Number", "Secondary Contact Number")
    if (hasWord('phone|telephone|tel|ph|contact_number|contact_no|contact_num'))
        return hasWord('secondary') ? 'workPhone' : 'phone';
    // (an address that names its city or postal code with it is the whole address: "Mailing address
    // (No., Street, Apt.), City/Town, Province/Territory, Postal code")
    if (hasWord('address') && hasWord('city|town|province|postal|postal_code|zip')) return 'fullAddress';
    if (hasWord('postal|postal_code|zip')) return 'postal';
    if (hasWord('city|town')) return 'city';
    if (hasWord('province')) return 'province';
    if (hasWord('address|street')) return 'address';
    // ("M/F"; not a gender the patient identifies as, which isn't OSCAR's sex: "Identifying Gender",
    // "Gender identity", "My identified gender is"; nor pronouns, "Preferred gender pronoun(s)")
    if (hasWord('sex|gender|m_f|f_m|mf|fm'))
        return hasWord('identity|identifying|identifies|identified|affirmed|pronoun|pronouns') ? '' : 'sex';
    // (an agency or organization isn't a person, nor a detail OSCAR holds: "Referring Agency")
    if (hasWord('agency|organization|organisation')) return '';
    // (a clinic's date or time is when, not the clinic: "BCW Clinic Date")
    if (hasWord('clinic') && !hasWord('date|time')) return 'clinic';
    if (
        /^(today|todays?_date|current_date|form_date)$/.test(words) ||
        /^(date_(of_)?(referral|request)|date_(signed|referred|requested|sent|faxed|completed))$/.test(words)
    )
        return 'today';
    if (/^(patient_)?age$/.test(words)) return 'age';
    if (hasWord('date|age')) return '';
    if (/medical_history/.test(words)) return 'history';
    // (medications asked for with another detail in one field are neither alone: "Allergies &
    // Medications", "Reason for Referral/Diagnoses/Current Medications", "Presenting symptoms &
    // current medications")
    if (hasWord('medications|meds|medication_list'))
        return /allerg|diagnos|symptom|reason/.test(words) ? '' : 'meds';
    if (hasWord('allergies|allergy|drug_allergies')) return 'allergies'; // ("Allergies: ____"; with medications, neither)
    // (both names in one field, first name first: "Legal First & Last Name", "Given name and surname")
    if (hasWord('first|given') && hasWord('last|surname'))
        return /(^|_)(first|given)_.*(last|surname)/.test(words) ? 'firstLastName' : 'name';
    if (hasWord('last|surname')) return 'lastName';
    // (a first name by name, or the word alone beside a surname: "Given name(s)", "Surname ____ Given
    // ____"; not another first or given thing: "First pregnancy", "No. of children given birth to")
    if (hasWord('first|given') && (hasWord('name|names') || /^(first|given)$/.test(words)))
        return 'firstName';
    if (hasWord('middle')) return '';
    // a name, or the person themselves ("Referring Physician: ____", "Family Doctor: ____")
    if (
        hasWord(
            'name|physician|doctor|md|dr|provider|practitioner|prescriber|prescribing|gp|mrp|referring|referred_by'
        )
    )
        return 'name';
    return '';
}
const MANUAL_OWNERS = new Set(['guardian', 'office', 'copy', 'consultant']);
const OWNER_CUES = [
    ['copy', /\b(cop(y|ies)\b( \w+){0,2} to|cc)\b/],
    [
        'office',
        /\b(office use|for office|for( [\w-]+){1,2} use only|x-?ray use|completed by (the )?clerk|completed by( the)?( [\w-]+){0,3} staff)\b/,
    ],
    // (whom the patient is sent to, a physician too, unless it is the sender's: "Referred to", "Name of
    // Polysomnography Facility / Sleep Disorder Physician", not "Referring facility". Not "specialist":
    // the word is as often in a question, "Any other services/specialists involved?")
    [
        'consultant',
        /^(?!.*\b(referring|referred by|referral source)\b).*\b(referred to|refer to|facility|facilities)\b/,
    ],
    // A dependent or an insurance plan member may be someone other than the patient.
    // Match numbered names as well as qualified PDF paths such as Dependant2.PHN.
    ['guardian', /\b(depend[ae]nts?|policy ?holders?|subscribers?|insureds?|beneficiar(?:y|ies))\d*\b/],
    [
        'family',
        /\b(family|primary care) (doctor|physician|md|dr|practitioner|provider)\b|\b(gp|mrp|pcp)\b|\bg\.?\s?p\b/,
    ],
    [
        'guardian',
        /\b(partners?|spouses?|wives|wife|husbands?|moms?|mums?|dads?|siblings?|brothers?|sisters?|aunts?|uncles?|cousins?|nieces?|nephews?|relatives?|(grand|step)?(parents?|mothers?|fathers?|sons?|daughters?|child|children))\d*\b/,
    ],
    // Re-tagging lowercases PDF paths, so EmergencyContact1 may become emergencycontact1.
    [
        'guardian',
        /\b(guardians?|caregivers?|next ?of ?kin|(legal ?)?representatives?|directors?|emergency ?contact|in ?case ?of ?emergency|substitute ?decision ?maker|witness(es)?|support ?(persons?|people|contacts?)|names? ?of ?supports?|personal ?supports?|pharmac(y|ies)|friends?|family ?members?)\d*\b/,
    ],
    [
        'clinician',
        /\b(referring|referred by|referral source|physicians?|practitioner|provider|prescriber|prescribing|md|np|mw|dr|doctor|signature|clinic|(?<!post )office)\b/,
    ], // (not an address's "Post Office Box")
    [
        'patient',
        /\b(patients?|participants?|clients?|phn|personal health|care ?card|carecard|date of birth|birth ?date|dob|born|sex|gender|maiden|home|cell|mobile)\b/,
    ],
];
// Whose details a text names ("Referring physician" -> clinician), from OWNER_CUES, or ''
const ownerCue = (text) => {
    const t = String(text || '').toLowerCase();
    for (const [o, re] of OWNER_CUES) if (re.test(t)) return o;
    return '';
};

export function phraseFor(label) {
    return label
        .replace(/([A-Z])([A-Z][a-z])/g, '$1 $2')
        .replace(/([a-z])([A-Z])/g, '$1 $2')
        .replace(/(\d)([a-zA-Z])/g, '$1 $2') // Child1DOB, Dependent2PHN
        .replace(/['’]s\b/gi, '')
        .replace(/['’]/g, '')
        .toLowerCase()
        .replace(/[^a-z0-9]+/g, ' ')
        .replace(/\bd o b\b/g, 'dob')
        .replace(/\bdob(year|month|day|(?:yyyy|yy|mm|dd){1,3})(?=\d*\b)/g, 'dob $1')
        .trim();
}

// Return null for a full date, a component tag for a single part or an empty
// string when neither a tag nor the full-date picker can supply the format.
function partialDob(phrase) {
    // A repeated widget can have an index immediately after its component, e.g. DOBYear2.
    phrase = phrase.replace(/([a-z])\d+\b/g, '$1');
    // The full-date tags insert slashes. Compact multi-part masks need manual formatting.
    if (/\b(?!yyyy\b)(?:dd|mm|yyyy|yy){2,3}\b/.test(phrase)) return '';
    const parts = [];
    if (/\b(year|yyyy|yy)\b/.test(phrase)) parts.push('dob_year');
    if (/\b(month|mm?)\b/.test(phrase)) parts.push('dob_month');
    if (/\b(day|dd?)\b/.test(phrase)) parts.push('dob_day');
    if (!parts.length || parts.length === 3) return null;
    // dob_year supplies four digits and cannot fill a two-digit year.
    return parts.length === 1 && !/\byy\b/.test(phrase) ? parts[0] : '';
}

function dateControlType(label) {
    const phrase = phraseFor(label);
    return partialDob(phrase) !== null && askedFor(phrase) === 'dob' ? 'text' : 'date';
}

// Return a suggestion only. The reviewer explicitly applies the selected tags.
export function suggest(label, tags, type = 'text') {
    if (!['date', 'text', 'textarea'].includes(type) || !label || label.includes('?')) return '';
    const phrase = phraseFor(label);
    const owner = ownerCue(phrase);
    if (MANUAL_OWNERS.has(owner)) return '';
    const kind = askedFor(phrase);
    if (!kind || ['sin', 'billing', 'history', 'meds', 'allergies'].includes(kind)) return '';
    if (!owner && !['today', 'sex', 'age', 'dob', 'hin', 'hinVersion'].includes(kind)) return '';
    if (owner === 'clinician' && !/\b(clinic|current user|office)\b/.test(phrase)) return '';
    if (owner === 'family' && kind === 'clinic') return '';
    const target = TAG_FOR[owner || 'patient'];
    let tag = TAG_FOR.any[kind] || target[kind];
    if (tag === 'dobc2') {
        const component = partialDob(phrase);
        if (component !== null) return tags.has(component) ? component : '';
        if (/\bmm? dd? yy/.test(phrase)) tag = 'dobc3';
        if (/\bdd? mm? yy/.test(phrase)) tag = 'dobc';
    }
    return tags.has(tag) ? tag : '';
}

// PDF tooltips often repeat the same generic prompt for several different boxes.
// Keep meaningful qualifiers in both the review label and the name used for re-tagging.
function widgetLabel({ fieldName, alternativeText }) {
    const path = (fieldName || '').split('.');
    const label = alternativeText || path.at(-1);
    if (!fieldName || fieldName === label) return label;
    const phrase = phraseFor(label);
    const kind = askedFor(phrase);
    const owner = ownerCue(phrase);
    const component = partialDob(phrase);
    // A shared full-date prompt (even one with MM/DD/YYYY) must not turn a
    // specific DOBYear or Patient.DOB.Month back into a complete date.
    const fullDob = kind === 'dob' && owner === 'patient' && component === null;
    if ((fullDob && !label.includes('?')) || (!alternativeText && component !== null)) {
        const name = phraseFor(fieldName);
        if (partialDob(name) !== null && askedFor(name) === 'dob') return fieldName;
    }
    const context = path.filter((part) => {
        const text = phraseFor(part);
        if (!text || text === phrase) return false;
        if (MANUAL_OWNERS.has(ownerCue(text)) && !MANUAL_OWNERS.has(owner)) return true;
        if (kind === 'dob') {
            const partTag = partialDob(text);
            return partTag !== null && partTag !== component;
        }
        // A shared card tooltip can label both the number and the separate version box.
        if (kind === 'hin' && /\bversion\b/.test(text)) return true;
        return ['hin', 'hinVersion', 'number'].includes(kind) && CARD_DATE.test(text);
    });
    return [...context, label].join(' ');
}

// Convert the PDF rectangle through the same rotated/cropped viewport as the raster.
export function widgets(annotations, viewport) {
    const fields = [];
    for (const a of annotations) {
        if (a.subtype !== 'Widget' || a.hidden || a.noView || a.pushButton) continue;
        const label = widgetLabel(a);
        const field = { label, type: 'text' };
        switch (a.fieldType) {
            case 'Tx':
                if (a.multiLine) field.type = 'textarea';
                else if (/\bdate\b/i.test(label) || /AFDate_Format/.test(String(a.actions?.Format)))
                    field.type = dateControlType(label);
                break;
            case 'Btn':
                if (!a.checkBox && !a.radioButton) continue;
                field.type = a.radioButton && a.fieldName ? 'radio' : 'checkbox';
                field.group = a.fieldName;
                if (a.radioButton && a.buttonValue) field.label += ' ' + a.buttonValue;
                break;
            case 'Ch':
                if (a.multiSelect || !a.options?.length || a.options.length > 200) {
                    field.unsupported = true;
                    break;
                }
                field.type = 'select';
                field.options = a.options;
                break;
            case 'Sig':
                field.type = 'signature';
                break;
            default:
                continue;
        }
        const [x1, y1] = viewport.convertToViewportPoint(a.rect[0], a.rect[1]);
        const [x2, y2] = viewport.convertToViewportPoint(a.rect[2], a.rect[3]);
        const x = Math.max(0, Math.min(x1, x2)),
            y = Math.max(0, Math.min(y1, y2));
        const w = Math.min(viewport.width, Math.max(x1, x2)) - x;
        const h = Math.min(viewport.height, Math.max(y1, y2)) - y;
        if (w > 1 && h > 1) fields.push({ ...field, x, y, w, h });
    }
    return fields;
}

// Find horizontal strokes independently of OCR. Paired edges with matching sides
// delimit boxes. A single long stroke is a writing line, unless it underlines text.
export function visual({ data, width, height }) {
    const unit = Math.max(width, height) / 1600;
    function ink(x, y) {
        const i = (y * width + x) * 4;
        return data[i] + data[i + 1] + data[i + 2] < 570;
    }
    const lines = [];
    const recent = new Map();
    for (let y = 0; y < height; y++) {
        let start = 0;
        for (let x = 0; x <= width; x++) {
            if (x < width && ink(x, y)) continue;
            if (x - start >= 12 * unit) {
                const previous = recent.get(start);
                if (previous && previous.bottom === y - 1 && Math.abs(previous.w - (x - start)) <= 2) {
                    previous.bottom = y;
                } else {
                    const line = { x: start, y, w: x - start, bottom: y };
                    recent.set(start, line);
                    lines.push(line);
                    if (lines.length > 12000) throw new RangeError('Too many lines');
                }
            }
            start = x + 1;
        }
    }
    function vertical(x, a, b) {
        let hits = 0;
        for (let y = a; y < b; y++) if (ink(x, y) || ink(x + 1, y) || ink(x - 1, y)) hits++;
        return hits >= 0.8 * (b - a);
    }
    const fields = [];
    const used = new Set();
    for (let i = 0; i < lines.length; i++) {
        const line = lines[i];
        const { x, y, w } = line;
        if (used.has(line) || line.bottom - y > 6 * unit || w > width * 0.95) continue;
        let box;
        for (let j = i + 1; j < lines.length && lines[j].y - y <= 260 * unit; j++) {
            const other = lines[j];
            const h = other.y - y;
            if (h < 10 * unit || Math.abs(other.x - x) > 2 || Math.abs(other.w - w) > 3) continue;
            if (!vertical(x, y, other.y) || !vertical(x + w - 1, y, other.y)) continue;
            used.add(other);
            const tick = w <= 46 * unit && Math.abs(w - h) < w * 0.3;
            box = { x, y, w, h, type: tick ? 'checkbox' : h > 48 * unit ? 'textarea' : 'text' };
            break;
        }
        if (!box && (w < 62 * unit || y < 24 * unit)) continue;
        const rect = box || { x, y: y - 24 * unit, w, h: 24 * unit, type: 'text' };
        let dark = 0;
        for (let row = Math.ceil(rect.y) + 3; row < y + (box ? box.h : 0) - 2; row++) {
            for (let col = x + 3; col < x + w - 3; col++) if (ink(col, row)) dark++;
        }
        if (dark <= rect.w * rect.h * 0.025) fields.push(rect);
    }
    return fields;
}

// Prefer existing controls and embedded widgets to overlapping drawn boxes or lines.
export function uncovered(drawn, existing) {
    return drawn.filter(
        (field) =>
            !existing.some((other) => {
                const overlapX = Math.min(field.x + field.w, other.x + other.w) - Math.max(field.x, other.x);
                const overlapY = Math.min(field.y + field.h, other.y + other.h) - Math.max(field.y, other.y);
                return overlapX > 0 && overlapY > 0;
            })
    );
}

export function labelFields(fields, words, width) {
    const distance = width / 10;
    for (const field of fields) {
        if (field.label && !/^(text|field|input|checkbox|untitled)[ _-]*\d+$/i.test(field.label)) continue;
        const { x, y, w, h } = field;
        const left = words.filter(
            (t) =>
                t.x + t.w <= x + 3 &&
                t.x + t.w >= x - distance * 3 &&
                t.y + t.h / 2 >= y - 3 &&
                t.y + t.h / 2 <= y + Math.min(h, distance / 2) + 5
        );
        const above = words.filter(
            (t) => t.y + t.h <= y + 4 && t.y + t.h >= y - distance / 3 && t.x >= x - 6 && t.x < x + w
        );
        const row = left.length ? left : above;
        row.sort((a, b) => a.x - b.x);
        field.label = row
            .map((t) => t.text)
            .join(' ')
            .trim()
            .slice(0, 120);
        if (field.type === 'text' && /^(?:today.?s )?date\b/i.test(field.label))
            field.type = dateControlType(field.label);
    }
    return fields;
}
