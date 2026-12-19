/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
'use strict';
// Parsed input must first pass the duplicate-key and size checks in the packager.
const Definition = (() => {
  const tags = Object.freeze({grid:'table', row:'tr', cell:'td', heading:'th', small:'small', block:'div',
    paragraph:'p', caption:'span', italic:'i', bold:'b', break:'br', label:'label', span:'span',
    underline:'u', sup:'sup', bullet:'li'});
  const styles = new Set('nowrap aligned option wide limit bottom gap mark heading measurement visit compact title choice pad tiny fixed division data delete assessment subject question section-title paper top red amber'.split(' '));
  const literal = v => typeof v === 'string' && v.length > 0 && v.length <= 8192;
  const text = v => literal(v) && v.trim().length > 0;
  const validId = v => text(v) && /^[A-Za-z0-9][A-Za-z0-9_.-]{0,127}$/.test(v) && !Object.hasOwn(Object.prototype,v);
  const positive = (v, max) => Number.isSafeInteger(v) && v > 0 && v <= max;
  function requireTrue(ok, message) { if (!ok) throw new Error(message); }
  function keys(obj, allowed) {
    requireTrue(obj && typeof obj === 'object' && !Array.isArray(obj), 'Expected an object');
    for (const k of Object.keys(obj)) requireTrue(allowed.includes(k), 'Unsupported property ' + k);
  }
  function checkHeader(d, current) {
    const attributes=['schema','id','edition','locale','profile','title','license','fields','pages','visits'];
    if(current) attributes.push('actions','completion');
    keys(d, attributes);
    requireTrue((current || d.schema === 1) && validId(d.id) && validId(d.edition) && validId(d.locale) &&
      ['visit-grid','simple'].includes(d.profile) && text(d.title) && text(d.license),'Unsupported definition');
    requireTrue(Array.isArray(d.pages) && positive(d.pages.length, 64), 'Invalid page count');
    requireTrue(d.fields && typeof d.fields === 'object' && !Array.isArray(d.fields) &&
      positive(Object.keys(d.fields).length,10000), 'Invalid fields');
  }
  function load(d) {
    const current=d?.schema===2;
    checkHeader(d, current);
    const groups = new Map();
    const fields = new Map(Object.entries(d.fields));
    const seen = new Set();
    const fieldAttributes=['type','page','measurement','readOnly','emptyHint','options','size','rows','maxlength','cols','group','shade'];
    if(current) fieldAttributes.push('valueType','dateFormat','minYear','maxYear','scale','integerDigits','required','enter','doubleClick','invalidMessage');
    const dateKeys=new Set();
    let checkCount=0, textCount=0;
    function checkDimensions(k, f) {
      for (const n of ['size','rows','cols','maxlength']) if(n in f)
        requireTrue(positive(f[n],n === 'maxlength' ? 65535 : 300),'Invalid dimensions for ' + k);
      if ('readOnly' in f) requireTrue(typeof f.readOnly==='boolean' && ['text','textarea'].includes(f.type),'Read policy');
      if ('cols' in f || 'rows' in f) requireTrue(f.type==='textarea','Unexpected rows or columns');
      if ('size' in f) requireTrue(['text','select'].includes(f.type),'Unexpected size');
      if ('maxlength' in f) requireTrue(['text','textarea'].includes(f.type),'Unexpected text limit');
    }
    function checkValueType(f) {
      if ('measurement' in f) requireTrue(f.type==='text' && !f.readOnly &&
        ['WT','HT','HEAD'].includes(f.measurement),'Invalid observation');
      if ('valueType' in f) requireTrue(f.type==='text' && ['date','decimal'].includes(f.valueType),'Invalid field semantics');
      if ('dateFormat' in f) requireTrue(f.valueType==='date' && f.dateFormat==='yyyy/mm/dd','Invalid date format');
      if ('minYear' in f || 'maxYear' in f) requireTrue(f.valueType==='date' && positive(f.minYear,9999) &&
        positive(f.maxYear,9999) && f.minYear<=f.maxYear,'Invalid date bounds');
      if ('scale' in f || 'integerDigits' in f) requireTrue(f.valueType==='decimal' &&
        positive(f.scale,18) && positive(f.integerDigits,18),'Invalid decimal format');
    }
    function checkInputPolicy(f) {
      if ('required' in f) requireTrue(f.type==='text' && typeof f.required==='boolean','Invalid required flag');
      if ('invalidMessage' in f) requireTrue('valueType' in f && text(f.invalidMessage) &&
        f.invalidMessage.length<=512,'Invalid validation message');
      if ('enter' in f) requireTrue(f.type==='textarea' && f.enter==='shift-newline','Invalid keyboard rule');
      if ('doubleClick' in f) requireTrue(f.valueType==='date' &&
        ['toggle-today','set-today'].includes(f.doubleClick),'Invalid shortcut');
    }
    function collectField(k, f) {
      if (f.valueType==='date') dateKeys.add(k);
      if (f.type==='textarea' || f.type==='text') textCount++;
      if (f.type==='checkbox' && !('group' in f)) checkCount++;
      if(f.type === 'radio' || (current && f.type==='checkbox' && 'group' in f)) {
        requireTrue(validId(f.group),'Invalid group ' + k);
        if(f.type==='checkbox') requireTrue(!('emptyHint' in f || 'shade' in f),'Invalid checkbox rules');
        if('emptyHint' in f) requireTrue(typeof f.emptyHint === 'boolean','Invalid empty hint');
        if('shade' in f) requireTrue(['red','amber'].includes(f.shade),'Invalid tone');
        if (!groups.has(f.group)) groups.set(f.group,[]);
        groups.get(f.group).push(k);
      } else requireTrue(!('group' in f || 'shade' in f || 'emptyHint' in f),'Invalid group semantics');
    }
    function checkOptions(f) {
      if(f.type === 'select') {
        requireTrue(Array.isArray(f.options) && positive(f.options.length,512) &&
          f.options.every((x,i)=>Array.isArray(x) && x.length===2 &&
            (x.every(text) || (current && i===0 && x[0]==='' && x[1]===''))) &&
          new Set(f.options.map(x=>x[0])).size===f.options.length,'Invalid select options');
      } else requireTrue(!('options' in f),'Unexpected options');
    }
    function checkFields() {
      for (const [k, f] of fields) {
        requireTrue(validId(k), 'Invalid field key');
        keys(f,fieldAttributes);
        requireTrue(['text','textarea','checkbox','radio','select'].includes(f.type) &&
          positive(f.page,d.pages.length),'Unknown control or page for ' + k);
        checkDimensions(k, f);
        checkValueType(f);
        checkInputPolicy(f);
        collectField(k, f);
        checkOptions(f);
      }
      for(const members of groups.values()) requireTrue(members.length>1 &&
        new Set(members.map(k=>fields.get(k).page)).size===1 &&
        new Set(members.map(k=>fields.get(k).type)).size===1 &&
        members.filter(k=>fields.get(k).emptyHint).length<=1,'Ambiguous choices');
      if ('actions' in d) {
        requireTrue(Array.isArray(d.actions) && positive(d.actions.length,4) &&
          new Set(d.actions).size===d.actions.length &&
          d.actions.every(k=>['save','saveExit','exit','browserPrint'].includes(k)), 'Invalid form actions');
      }
    }
    checkFields();
    function completion(rule,page) {
      keys(rule,['minimumChecks','minimumTexts','expectedTextKeys']);
      let checks=checkCount+groups.size, texts=textCount;
      if(page!==undefined) {
        const local=[...fields.values()].filter(field=>field.page===page);
        texts=local.filter(f=>['text','textarea'].includes(f.type)).length;
        checks=local.filter(f=>f.type==='checkbox' && !f.group).length+
          new Set(local.filter(f=>f.group).map(f=>f.group)).size;
      }
      if('expectedTextKeys' in rule) {
        const expected=rule.expectedTextKeys;
        requireTrue(Array.isArray(expected) && positive(expected.length,texts) &&
          new Set(expected).size===expected.length &&
          expected.every(key=>['text','textarea'].includes(fields.get(key)?.type) &&
            (page===undefined || fields.get(key).page===page)), 'Invalid expected text fields');
      }
      const {minimumChecks,minimumTexts}=rule;
      requireTrue(Number.isSafeInteger(minimumChecks) && minimumChecks>=0 && minimumChecks<=checks &&
        Number.isSafeInteger(minimumTexts) && minimumTexts>=0 && minimumTexts<=texts &&
        (minimumChecks+minimumTexts>0 || 'expectedTextKeys' in rule), 'Invalid completion rule');
    }
    if('completion' in d)completion(d.completion);
    const visitDates=new Set();
    const visitMeasurements=new Set();
    const calendars=new Set();
    function checkVisits() {
      if(!('visits' in d))return;
      requireTrue(Array.isArray(d.visits) && positive(d.visits.length,fields.size),'Invalid visits');
      for(const visit of d.visits) {
        keys(visit,['date','measurements']);
        const date=fields.get(visit.date);
        requireTrue(date?.type==='text' && (!current || date.valueType==='date') &&
          !date.measurement && !visitDates.has(visit.date) &&
          !visitMeasurements.has(visit.date),'Invalid or duplicate visit date');
        visitDates.add(visit.date);
        requireTrue(Array.isArray(visit.measurements) &&
          positive(visit.measurements.length,fields.size),'Missing measurements');
        for(const key of visit.measurements) {
          const field=fields.get(key);
          requireTrue(field?.type==='text' && (!current || field.valueType==='decimal') &&
            !field.readOnly && field.page===date.page &&
            !visitDates.has(key) && !visitMeasurements.has(key),'Invalid or duplicate visit measurement');
          visitMeasurements.add(key);
        }
      }
    }
    checkVisits();
    // Layout copies and buttons can refer to existing fields. They cannot add storage bindings.
    const mirrors=new Set(), resets=new Set(), images=new Set(), calculations=new Set();
    let count=0;
    function checkComponent(n) {
      keys(n,['kind','items','key','keys','asset','alt','rows','cols','size','target','value','icon','hint','notes','align','percent','styles','ruled','rowspan','colspan','height','spacing','padding']);
      requireTrue(typeof n.kind==='string' && (Object.hasOwn(tags,n.kind) ||
        ['field','display','icon'].includes(n.kind) || (current && ['mirror','reset','image','calculate'].includes(n.kind))),
        'Unsupported layout item');
      if('styles' in n) requireTrue(Array.isArray(n.styles) && n.styles.every(v=>styles.has(v)),'Unsupported style');
    }
    function checkGrid(n) {
      for (const k of ['colspan','rowspan','percent']) if(k in n) requireTrue(positive(n[k],100),'Invalid grid');
      if ('height' in n) requireTrue(n.kind==='grid' && positive(n.height,1200),'Invalid grid height');
      for(const key of ['spacing','padding'])if(key in n)requireTrue(n.kind==='grid' &&
          Number.isSafeInteger(n[key]) && n[key]>=0 && n[key]<=10,'Invalid grid spacing');
      if ('align' in n) requireTrue(['left','center','right'].includes(n.align),'Invalid alignment');
      if ('hint' in n) requireTrue(text(n.hint) && Object.hasOwn(tags,n.kind) && n.kind!=='break','Invalid hint');
    }
    function checkPlacement(n) {
      for (const k of ['ruled','notes']) if(k in n) requireTrue(typeof n[k] === 'boolean','Invalid flag');
      if('colspan' in n || 'rowspan' in n) requireTrue(['cell','heading'].includes(n.kind),'Misplaced span');
      if('key' in n) requireTrue(['field','mirror'].includes(n.kind),'Misplaced field key');
      for(const k of ['rows','cols','size'])if(k in n)requireTrue(n.kind==='mirror' && positive(n[k],300) &&
        fields.get(n.key)?.type===(k==='size'?'text':'textarea'),'Invalid mirror dimensions');
    }
    function checkActionAttributes(n) {
      if('keys' in n) requireTrue(n.kind==='reset','Misplaced group reset');
      if('asset' in n || 'alt' in n) requireTrue(n.kind==='image','Misplaced image source');
      if('notes' in n) requireTrue(n.kind==='caption','Misplaced notes action');
      if('icon' in n) requireTrue(n.kind==='icon','Misplaced icon');
      if('value' in n) requireTrue(['display','reset'].includes(n.kind),'Misplaced display value');
    }
    function checkTarget(n, page) {
      const target=fields.get(n.target);
      if('target' in n) {
        requireTrue(['label','caption','icon','calculate'].includes(n.kind) && target?.page===page,'Unresolved or misplaced target');
        if(n.kind==='caption') requireTrue(target.measurement && !n.notes,'Invalid measurement caption');
      }
      if(n.kind==='calculate') {
        requireTrue(target?.type==='text' && !target.readOnly && !calculations.size,'Invalid score target');
        calculations.add(n.target);
      }
      if(n.kind==='label')requireTrue(target,'Missing label target');
      return target;
    }
    function bindField(n, page) {
      if(n.kind==='field') {
        requireTrue(fields.get(n.key)?.page===page && !seen.has(n.key),'Duplicate, missing or misplaced field '+n.key);
        seen.add(n.key);
      }
      if(n.kind==='mirror') {
        const source=fields.get(n.key), slot=page+':'+n.key;
        requireTrue(['text','textarea'].includes(source?.type) && source.page<page && seen.has(n.key) &&
          !mirrors.has(slot),'Invalid or duplicate field mirror');
        mirrors.add(slot);
      }
    }
    function bindReset(n, page) {
      if(n.kind==='reset') {
        requireTrue(text(n.value) && n.value.length<=128 &&
          Array.isArray(n.keys) && positive(n.keys.length,fields.size),'Invalid reset');
        const all=new Set(n.keys), targets=new Set();
        requireTrue(all.size===n.keys.length,'Duplicate reset member');
        for(const key of all) {
          const field=fields.get(key);
          requireTrue(field?.type==='radio' && field.page===page,'Invalid reset target');
          targets.add(field.group);
        }
        for(const group of targets) requireTrue(groups.get(group).every(key=>all.has(key)),'Partial group reset');
        resets.add(n.keys);
      }
    }
    function checkDisplay(n) {
      if(n.kind==='image') {
        requireTrue(text(n.asset) && /^assets\/[A-Za-z0-9][A-Za-z0-9_.-]{0,110}\.png$/.test(n.asset) &&
          text(n.alt) && n.alt.length<=512,'Invalid image reference');
        images.add(n.asset);
      }
      if(n.kind==='display') requireTrue(['age','name','sex','birthDate'].includes(n.value),'Unknown context');
    }
    function checkIcon(n, target) {
      if(n.kind==='icon') {
        if(n.icon==='check') requireTrue(!('target' in n),'Unexpected check target');
        else {
          requireTrue(['calendar','clear'].includes(n.icon) && target?.type==='text' &&
            (!current || dateKeys.has(n.target)) &&
            !target.measurement && !visitMeasurements.has(n.target),'Invalid date action');
          if(target.readOnly) requireTrue((n.icon==='calendar' &&
            (current || !('visits' in d) || visitDates.has(n.target))) ||
            (current && target.doubleClick==='toggle-today'),'Protected date action');
          if(n.icon==='calendar') calendars.add(n.target);
        }
      }
    }
    function visit(items,page,depth) {
      requireTrue(Array.isArray(items) && depth<=40,'Invalid layout tree');
      for(const n of items) {
        requireTrue(++count<=100000,'Oversized layout');
        if(literal(n)) continue;
        checkComponent(n);
        checkGrid(n);
        checkPlacement(n);
        checkActionAttributes(n);
        const target=checkTarget(n, page);
        bindField(n, page);
        bindReset(n, page);
        checkDisplay(n);
        checkIcon(n, target);
        if('items' in n) {
          requireTrue(Object.hasOwn(tags,n.kind) && n.kind!=='break','Unexpected children');
          visit(n.items,page,depth+1);
        }
      }
    }
    d.pages.forEach((p,i)=> {
      keys(p,current ? ['label','items','completion'] : ['label','items']);
      requireTrue(text(p.label) && p.items?.length>0,'Empty page');
      if('completion' in p)completion(p.completion,i+1);
      visit(p.items,i+1,0);
    });
    requireTrue(seen.size===fields.size,'Unrendered fields');
    for(const key of current ? dateKeys : visitDates) {
      const field=fields.get(key);
      requireTrue(!field.readOnly || calendars.has(key) || field.doubleClick==='toggle-today',
        'Missing input method for protected date');
    }
    // Earlier definitions can be viewed, but cannot authorize edits by inferring types from UI elements.
    return {definition:d,fields,groups,visitDates,dateKeys,calendars,mirrors,resets,calculations,imageKeys:images,historicalOnly:!current};
  }
  // A mirrored control is never a second answer. A complete exclusive group counts once.
  // Scope 0 checks only form-wide rules, 1..N checks a single page.
  function complete(model,values,scope) {
    function groupChecks(page) {
      let checks=0;
      for(const group of model.groups.values()) {
        if(page!==undefined && model.fields.get(group[0]).page!==page)continue;
        if(group.filter(k=>values[k]===true).length===1)checks++;
      }
      return checks;
    }
    function enough(rule,page) {
      if(!rule)return true;
      if(rule.expectedTextKeys?.some(key=>!values[key]?.trim()))return false;
      let checks=0, texts=0;
      for(const [key,field] of model.fields) {
        if(page!==undefined && field.page!==page)continue;
        if(['text','textarea'].includes(field.type) && values[key]?.trim())texts++;
        else if(!field.group && field.type==='checkbox' && values[key]===true)checks++;
      }
      checks+=groupChecks(page);
      return checks>=rule.minimumChecks && texts>=rule.minimumTexts;
    }
    if(scope===0)return enough(model.definition.completion);
    if(scope!==undefined) {
      requireTrue(positive(scope,model.definition.pages.length),'Unknown completion page');
      return enough(model.definition.pages[scope-1].completion,scope);
    }
    return enough(model.definition.completion) &&
      model.definition.pages.every((page,index)=>enough(page.completion,index+1));
  }
  // Accept historical chart dates without rewriting their stored spelling.
  function calendarDate(value,field={}) {
    const yearFirst=field.dateFormat==='yyyy/mm/dd';
    const legacy=!yearFirst && /^(\d{1,2})\/(\d{1,2})\/(\d{4})$/.exec(value);
    const iso=yearFirst ? /^(\d{4})\/(\d{1,2})\/(\d{1,2})$/.exec(value) : /^(\d{4})-(\d{2})-(\d{2})$/.exec(value);
    if(!legacy && !iso)return '';
    const [year,month,day]=legacy?[legacy[3],legacy[2],legacy[1]]:iso.slice(1);
    const canonical=year+'-'+month.padStart(2,'0')+'-'+day.padStart(2,'0');
    const candidate=new Date(canonical+'T00:00:00Z');
    return Number(year)>=(field.minYear??1) && Number(year)<=(field.maxYear??9999) &&
      Number.isFinite(candidate.valueOf()) &&
      candidate.toISOString().slice(0,10)===canonical ? canonical : '';
  }
  function formatDate(iso,field={}) {
    const parts=iso.split('-');
    return (field.dateFormat==='yyyy/mm/dd'?parts:parts.reverse()).join('/');
  }
  // The calculation is declarative and has an explicit output. Never compute
  // or overwrite historical results on load. The server verifies submitted scores.
  function scoring(model,config) {
    if(config===undefined && !model.calculations.size)return null;
    keys(config,['format','operation','output','inputs','weights','label']);
    const {inputs,weights,output,label}=config;
    requireTrue(config.format===1 && config.operation==='weightedSum' &&
      text(label) && label.length<=100 && !/[\u0000-\u001f\u007f-\u009f]/.test(label) && model.calculations.has(output) &&
      Array.isArray(inputs) && positive(inputs.length,512) && new Set(inputs).size===inputs.length &&
      Array.isArray(weights) && inputs.length===weights.length &&
      weights.every(n=>Number.isSafeInteger(n) && n>=0 && n<=1000),'Invalid scoring definition');
    const field=model.fields.get(output);
    requireTrue(field.valueType==='decimal' && field.integerDigits===undefined && !field.required,
      'Invalid scoring output');
    const factors=new Map(inputs.map((key,i)=>[key,weights[i]]));
    const groups=new Set();
    for(const key of inputs) {
      const field=model.fields.get(key);
      requireTrue(field?.type==='checkbox' && field.group,'Invalid scoring input');
      groups.add(model.groups.get(field.group));
    }
    let upperBound=0;
    for(const group of groups) {
      requireTrue(group.every(key=>factors.has(key)),'Partial scoring group');
      upperBound+=Math.max(...group.map(key=>factors.get(key)));
    }
    requireTrue(!field.maxlength || String(upperBound).length<=field.maxlength,'Score exceeds field capacity');
    return {output,label,factors,groups};
  }
  return {load,tags,complete,calendarDate,formatDate,scoring};
})();
if (typeof module !== 'undefined') module.exports=Definition;
