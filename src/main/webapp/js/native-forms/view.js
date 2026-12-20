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
const element = (tag,css,text) => {
  const node=document.createElement(tag);
  if (css) node.className=css;
  if (text!==undefined) node.textContent=text;
  return node;
};
const makeButton=(text,icon,action,css='btn btn-sm btn-outline-secondary')=>{
  const b=element('button',css);
  b.type='button';
  if(icon){
    const i=element('i','fa-solid fa-'+icon);
    i.setAttribute('aria-hidden','true');
    b.append(i, ' ');
  }
  b.append(text);
  b.addEventListener('click',action);
  return b;
};
const makeDialog = (id, title) => {
  const box = element('dialog', 'native-dialog rounded shadow');
  box.id = id;
  box.setAttribute('aria-label', title);
  box.append(element('h2', 'h5', title));
  box.addEventListener('close', () => box.remove(), {once: true});
  document.body.append(box);
  return box;
};
// Historical text can exceed the original box. Use native selection and scrolling
// for clipped, unnamed display fields. Never enable a successful form control.
const NativeAnswerText = {
  clipped(node) {
    return node.value && node.offsetWidth &&
      (node.scrollWidth>node.clientWidth || node.scrollHeight>node.clientHeight);
  },
  watchHistory(root) {
    // A field on a different panel cannot be measured until the panel opens.
    const observer=new ResizeObserver(entries=>{
      for(const {target} of entries) {
        if(!target.disabled || target.name || !this.clipped(target))continue;
        observer.unobserve(target);
        target.readOnly=true;
        target.disabled=false;
      }
    });
    for(const node of root.querySelectorAll('input[type=text]:disabled, textarea:disabled')) {
      if(!node.name && node.value)observer.observe(node);
    }
    return observer;
  },
  beforePrint(root) {
    this.afterPrint(root);
    for(const node of root.querySelectorAll('input[type=text], textarea')) {
      if(!this.clipped(node))continue;
      const full=element('span','print-answer',node.value);
      full.style.width=node.offsetWidth+'px';
      node.after(full);
      node.classList.add('print-overflow');
    }
  },
  afterPrint(root) {
    for(const node of root.querySelectorAll('.print-overflow'))node.classList.remove('print-overflow');
    for(const copy of root.querySelectorAll('.print-answer'))copy.remove();
  }
};
class FormView {
  model;
  events;
  inputs=new Map();
  mirrors=new Map();
  resets=new Map();
  tabs=[];
  staticText=new Map();
  panels=[];

  constructor(model,events) {
    this.model=model;
    this.events=events;
  }
  // The host owns all CSS, units and font stacks. Packages supply only bounded numbers and named options.
  presentation(sheet) {
    const families={
      arial:'Arial,sans-serif',
      helvetica:'Helvetica,Arial,Verdana,Tahoma,sans-serif',
      verdana:'Verdana,helvetica,sans-serif'
    };
    const metrics={
      sheetWidth:[240,2400,'--native-sheet-width','px'],
      minWidth:[240,2400,'--native-min-width','px'],
      fontSizePt:[8,24,'--native-font-size','pt'],
      actionWidth:[48,320,'--native-action-width','px'],
      actionGap:[0,3200,'--native-action-gap','px',100],
      subjectHeight:[10,120,'--subject-height','px'],
      answerHeight:[3000,10000,'--answer-height','vh',100],
      nestedHeight:[16,640,'--nested-height','px'],
      studyOffset:[-4,4,'--study-offset','px'],
      fluidWidth:[1,1],
      staticText:[1,1],
      sequential:[1,1],
      directSave:[1,1],
      stepTable:[1,1],
      sheetHeight:[100,1200,'--sheet-height','px'],
      inset:[1,1]
    };
    const layout=this.model.context?.layout??{};
    if(typeof layout!=='object' || Array.isArray(layout))throw new Error('Invalid layout');
    for(const [, ,css] of Object.values(metrics))if(css)sheet.style.removeProperty(css);
    sheet.style.removeProperty('--native-font');
    const applyMetric = (name, value) => {
      if(name==='fontFamily') {
        if(typeof value!=='string' || !Object.hasOwn(families,value))throw new Error('Invalid font family');
        sheet.style.setProperty('--native-font',families[value]);
        return;
      }
      if(name==='actionPosition') {
        if(!['top','bottom','both'].includes(value) || (layout.stepTable===1 && value!=='bottom'))
          throw new Error('Invalid action position');
        return;
      }
      if(name==='actionWidth' && value==='auto') {
        sheet.style.setProperty('--native-action-width','auto');
        return;
      }
      if(!Object.hasOwn(metrics,name))throw new Error('Unknown layout parameter');
      const [min,max,css,unit,scale=1]=metrics[name];
      if(!Number.isSafeInteger(value) || value<min || value>max)throw new Error('Invalid layout size');
      if(css)sheet.style.setProperty(css,(value/scale)+unit);
    };
    for(const [name,value] of Object.entries(layout)) applyMetric(name,value);
    sheet.classList.toggle('questionnaire',layout.answerHeight!==undefined);
    sheet.classList.toggle('fluid',layout.fluidWidth===1);
    sheet.classList.toggle('inset',layout.inset===1);
    sheet.classList.toggle('paged',this.model.context?.pageNumber!==undefined &&
      !['pager','links','variant','routed'].includes(this.model.context.geometry?.navigation.mode));
  }
  // The canonical input is the single successful control for this field. Repeated views
  // share its value and access policy without adding duplicate request parameters.
  control(key,mirror=null,page=0) {
    const f=this.model.fields.get(key);
    const entries=this.model.context?.choiceLists?.[key];
    if(entries && (!this.geometry || !Array.isArray(entries) || !entries.length || f.type!=='text' ||
      this.geometry.layout.navigation.actionField!==key))throw new Error('Unbound host choices');
    let tag;
    if(entries) tag='select';
    else tag=['select','textarea'].includes(f.type)?f.type:'input';
    const node=element(tag);
    if(node.tagName==='INPUT')node.type=f.type;
    this.#bindControl(key, node, mirror, page);
    this.#describeControl(key, node, mirror, f);
    if(entries) this.#addChoices(node, entries);
    this.#controlEvents(key, node, f);
    if(this.model.context?.layout?.staticText===1 && !mirror && f.readOnly && f.type==='text') {
      if(this.model.definition.profile!=='simple' || f.valueType==='date')throw new Error('Invalid static field');
      node.type='hidden';
      const label=element('span','static-text');
      const text=document.createTextNode('');
      label.append(node,text);
      this.staticText.set(key,text);
      return label;
    }
    return node;
  }
  #bindControl(key, node, mirror, page) {
    if(mirror) {
      node.id='mirror-'+page+'-'+key;
      if(!this.mirrors.has(key))this.mirrors.set(key,[]);
      this.mirrors.get(key).push(node);
    } else {
      // Sparse adapters send a single patch. In full-post history, text boxes
      // may receive focus for scrolling but must never join a submission.
      const historyText=this.readOnly && (node.type==='text' || node.type==='textarea');
      if(this.model.context?.sparse || historyText)node.dataset.binding=key;
      else node.name=key;
      node.id='item-'+key;
      this.inputs.set(key,node);
    }
  }
  #describeControl(key, node, mirror, f) {
    const names=this.model.context?.accessibleNames;
    const name=names && Object.hasOwn(names,key) ? names[key] : undefined;
    if(name!==undefined && (typeof name!=='string' || !name.trim()))throw new Error('Invalid accessible name');
    node.setAttribute('aria-label',name??key.replaceAll('_',' ').replace(/([a-z])([A-Z])/g,'$1 $2'));
    for(const k of ['maxlength','size','rows','cols']) {
      const dimension=mirror?.[k]??f[k];
      if(dimension!==undefined)node.setAttribute(k,dimension);
    }
    node.disabled=this.readOnly;
    if (f.readOnly)node.readOnly=true;
    if(f.options)for(const [code,label] of f.options)node.add(new Option(label,code));
  }
  #addChoices(node, entries) {
    const choices=new Map();
    for(const entry of entries) {
      if(typeof entry.code!=='string' || !entry.code || choices.has(entry.code) || typeof entry.label!=='string')
        throw new Error('Invalid host selection');
      choices.set(entry.code,entry.details);
      node.add(new Option(entry.label,entry.code));
    }
    node.addEventListener('input',()=>{
      if(!this.readOnly && !node.disabled) this.geometry.updateDetails(choices.get(node.value));
    });
  }
  #controlEvents(key, node, f) {
    // Activating a checked suggestion does not fire input. An explicit choice still matters.
    node.addEventListener(f.type==='radio'?'click':'input',()=>{
      const source=this.inputs.get(key);
      if(this.readOnly || node.disabled || source.disabled || node.readOnly || f.readOnly)return;
      if(this.mirrors.has(key))this.setText(key,node.value);
      else this.sizeRows(node);
      this.events.change(key);
    });
    if(f.enter==='shift-newline') node.addEventListener('keydown',event=>{
      if(event.key==='Enter' && !event.shiftKey && !event.isComposing) event.preventDefault();
    });
    if(f.doubleClick) node.addEventListener('dblclick',()=>{
      this.events.date(key,f.doubleClick==='set-today'?'today':'toggle');
    });
  }
  controls(key) {
    return [this.inputs.get(key),...(this.mirrors.get(key)??[])];
  }
  setText(key,value) {
    if(this.staticText.has(key))this.staticText.get(key).data=value;
    for(const field of this.controls(key)) {
      if(field.value!==value)field.value=value;
      this.sizeRows(field);
    }
  }
  sizeRows(field) {
    if(field.dataset.rowSizing!=='line-count')return;
    // Match the historical estimate. Its newline scan begins after the first character.
    let lines=2;
    for(let index=1;index<field.value.length;index++)if(field.value[index]==='\n')lines++;
    const wrapped=Math.round(field.value.length/Math.max(1,field.cols-1));
    const rows=1+Math.max(lines,wrapped);
    if(rows!==field.rows)field.rows=rows;
  }
  image(source,alt,css) {
    if(typeof source!=='string' || !/^data:image\/png;base64,iVBORw0KGgo[A-Za-z0-9+/]*={0,2}$/.test(source)) {
      throw new Error('Approved form image unavailable');
    }
    const el=element('img',css);
    el.alt=alt;
    el.addEventListener('error',()=>{
      // A late error from a previously displayed form must not lock its replacement.
      if(!el.isConnected)return;
      const sheet=document.getElementById('sheet');
      const host=sheet.closest('form')??sheet;
      host.inert=true;
      // An in-flight report can still finish. Keep the blocking error outside the
      // inert editor and separate from its status and PDF download link.
      const notice=document.getElementById('form-image-error')??element('div','alert alert-danger');
      notice.id='form-image-error';
      host.before(notice);
      notice.setAttribute('role','alert');
      notice.textContent='Could not display an approved form image. Saving is blocked. Reopen the form or contact support.';
    });
    el.src=source;
    return el;
  }
  layout(n,page) {
    if(typeof n==='string')return document.createTextNode(n);
    const el=this.#layoutNode(n, page);
    for(const token of n.styles||[]) el.classList.add('cf-'+token);
    if(n.align)el.style.textAlign=n.align;
    if(n.ruled)el.classList.add('ruled');
    if(['cell','heading'].includes(n.kind) && n.items?.some(item=>typeof item==='string' && item.trim()))el.classList.add('has-text');
    if(n.percent)el.style.width=n.percent+'%';
    if(n.height)el.style.height=n.height+'px';
    if(n.spacing!==undefined)el.style.borderSpacing=n.spacing+'px';
    if(n.padding!==undefined)this.#padCells(el,n.padding);
    if(n.colspan)el.colSpan=n.colspan;
    if(n.rowspan)el.rowSpan=n.rowspan;
    return el;
  }
  #padCells(el, padding) {
    for(const row of el.rows)for(const cell of row.cells)cell.style.padding=padding+'px';
  }
  #layoutNode(n, page) {
    switch(n.kind) {
      case 'field': return this.control(n.key);
      case 'mirror': return this.control(n.key,n,page);
      case 'calculate': return this.#calculateButton(n);
      case 'reset': return this.#resetButton(n);
      case 'image': {
        const images=this.model.images;
        const source=images && Object.hasOwn(images,n.asset) ? images[n.asset] : null;
        return this.image(source,n.alt,'form-asset');
      }
      case 'display': return this.#display(n);
      case 'icon': return this.#icon(n);
      default: return this.#container(n, page);
    }
  }
  #calculateButton(n) {
    const el=makeButton(this.scoring.label,null,()=>this.events.calculate(n.target),'native-button calculate');
    el.dataset.target=n.target;
    el.disabled=this.readOnly;
    el.setAttribute('aria-controls','item-'+n.target);
    return el;
  }
  #resetButton(n) {
    if(!this.readOnly && !this.events.reset)throw new Error('Group reset unavailable');
    const el=makeButton(n.value,null,()=>{
      if(!this.readOnly && !el.disabled && n.keys.every(key=>!this.inputs.get(key).disabled)) {
        this.events.reset(n.keys);
      }
    },'group-reset');
    el.disabled=this.readOnly;
    this.resets.set(el,n.keys);
    return el;
  }
  #display(n) {
    let el;
    if(n.value==='age' && this.events.age) {
      el=makeButton(this.model.context.age??'—',null,event=>{
        if(event.detail===0)this.events.age();
      },'mirror age-unit');
      el.addEventListener('dblclick',this.events.age);
      el.title='Change age units';
    } else el=element('span',n.value==='sex'?'context-label':'mirror',this.model.context?.[n.value] ?? '—');
    return el;
  }
  #icon(n) {
    let el;
    if(n.icon==='check')el=element('span','tick','✓');
    else {
      el=makeButton('',n.icon==='clear'?'circle-xmark':'calendar-days',()=>this.events.date(n.target,n.icon),'date-tool');
      el.disabled=this.readOnly;
      el.dataset.target=n.target;
      el.title=(n.icon==='clear'?'Clear ':'Set ')+n.target;
      el.setAttribute('aria-label',el.title);
    }
    return el;
  }
  #container(n, page) {
    let el=element(Definition.tags[n.kind]);
    // Preserve semantic header cells in clinical grids. Decorative layout
    // grids should not be announced as separate tables by assistive tools.
    if(n.kind==='grid' && !n.items?.some(row=>row.items?.some(cell=>cell.kind==='heading')))
      el.setAttribute('role','presentation');
    if(n.kind==='heading')el.scope='col';
    if(n.kind==='label')el.htmlFor='item-'+n.target;
    if(n.kind==='caption' && (n.notes||n.target)) {
      el=makeButton('',null,()=>this.events.help(n),'ref-link');
      if(n.target)el.dataset.measurement=n.target;
      if(n.notes)el.dataset.reference='notes';
    }
    if(n.hint)el.title=n.hint;

    if(n.items)this.#appendItems(el,n.items,page);
    return el;
  }
  #appendItems(el, items, page) {
    // Adjacent translated and fixed text form a single run for spacing and kerning.
    for(const child of items) {
      if(typeof child==='string' && el.lastChild?.nodeType===Node.TEXT_NODE)el.lastChild.appendData(child);
      else el.append(this.layout(child,page));
    }
  }
  #stepTable(assessment) {
    const [header,body,attribution]=assessment.children;
    if(assessment.children.length>3 || header?.tagName!=='TABLE' || body?.tagName!=='TABLE'
        || (attribution && !attribution.matches('span.cf-compact'))) {
      throw new Error('Invalid step table');
    }
    const table=element('table','step-sheet');
    table.setAttribute('role','presentation');
    const row=(name,node)=>{
      const tr=element('tr');
      const td=element('td',name);
      if(node)td.append(node);
      tr.append(td);
      table.append(tr);
    };
    row('step-header',header);
    row('step-body',body);
    row('step-footer');
    const nav=element('tr');
    const cell=element('td','step-actions');
    cell.colSpan=2;
    nav.append(cell);
    body.append(nav);
    assessment.prepend(table);
    if(attribution)attribution.classList.add('step-attribution');
  }
  // The original questionnaire measures the heading, answer area, navigation and footer
  // together. Move the single action bar between sheets without cloning any controls.
  stepLayout(index) {
    if(this.model.context?.layout?.stepTable!==1)return;
    const page=this.panels[index];
    const assessment=page.querySelector(':scope > .cf-assessment');
    if(!assessment)throw new Error('Missing questionnaire');
    if(!assessment.querySelector(':scope > .step-sheet'))this.#stepTable(assessment);
    if(assessment.querySelector('.native-steps'))return;
    const sheet=document.getElementById('sheet');
    assessment.querySelector('.step-actions').append(sheet.querySelector('.native-steps'));
    // Move the single set of actions and the study ID together when the
    // questionnaire also displays a per-page attribution below the buttons.
    const footer=assessment.querySelector('.step-footer');
    const actions=sheet.querySelector('.native-actions');
    const study=sheet.querySelector('.study-id');
    const attribution=assessment.querySelector('.step-attribution');
    if(attribution) {
      const box=footer.querySelector('.attribution-grid')??element('div','attribution-grid');
      box.append(actions);
      if(study)box.append(study);
      box.append(attribution);
      footer.append(box);
    } else {
      footer.append(actions);
      if(study && !actions.contains(study))actions.append(study);
    }
  }
  select(index) {
    this.stepLayout(index);
    this.index=index;
    if(this.previous) {
      this.previous.hidden=index===0;
      this.next.hidden=index===this.panels.length-1;
      const context=this.model.context;
      const labels=context?.rehab?.stepLabels?.[index];
      this.previous.textContent=labels?.previous??context?.labels?.previous??'Previous';
      this.next.textContent=labels?.next??context?.labels?.next??'Next';
      this.guide?.selected(index);
    }
    const sheet=document.getElementById('sheet');
    sheet.classList.toggle('all-visits',index===-1 && this.model.definition.profile==='visit-grid');
    this.panels.forEach((p,i)=>{p.hidden=index!==i && index!==-1;});
    sheet.scrollLeft=0;
    this.tabs.forEach((t,i)=>{
      const active=index===i || (index===-1 && i===this.panels.length);
      t.classList.toggle('active',active);
      t.setAttribute('aria-pressed',String(active));
    });
    if(this.geometry) {
      NativeNavigation.select(this,index);
      if(this.geometry.layout.navigation.mode!=='spread')NativeRowHeights.align(this);
    }
  }
  #appendActions(footer, actions, labels) {
    for(const action of actions) {
      if(action==='browserPrint' && this.model.context?.growth)continue;
      if(this.readOnly && ['save','saveExit'].includes(action)) continue;
      const tone={save:'primary',exit:'danger'}[action]??'secondary';
      const css=this.model.context?.pageNumber && !['pager','links','variant','routed'].includes(this.model.context.geometry?.navigation.mode)
        ?'btn btn-'+tone:'native-button';
      const button=makeButton(labels[action],null,()=>this.events.action(action),css);
      button.dataset.action=action;
      footer.append(button);
    }
  }
  footer(actions) {
    const labels={save:'Save',saveExit:'Save and Exit',exit:'Exit',browserPrint:'Print',studyId:'Study ID',
      ...this.model.context?.labels};
    const footer=element('footer','native-actions');
    footer.setAttribute('role','group');
    footer.setAttribute('aria-label','Form actions');
    this.#appendActions(footer, actions, labels);
    const context=this.model.context??{};
    if(context.geometry?.navigation.mode==='spread')return footer;
    if(context.aboutUrl)footer.append(makeButton(labels.about??'About',null,this.events.about,'about'));
    if(context.geometry?.navigation.mode==='links')return footer;
    const reports=element('div','reports');
    for(const {label,urlKey} of context.graphs??[]) {
      if(context[urlKey])reports.append(makeButton(label,null,()=>this.events.report(urlKey),'report'));
    }
    if(reports.childElementCount)footer.append(reports);
    if(!context.sparse && Object.hasOwn(context,'studyID')) {
      const id=this.model.context.studyID;
      if(typeof id!=='string' || id.length>20)throw new Error('Invalid study identifier');
      footer.append(element('span','study-id',labels.studyId+': '+id));
    }
    return footer;
  }
  // A text input prints only its visible portion. Expand overflowing answers for print
  // without changing the source value, focus, screen layout or keyboard handling.
  printScreen() {
    const prompt=this.geometry?.layout.navigation.reviewPrompt;
    window.print();
    if(!prompt || this.readOnly)return;
    const edit=window.confirm(prompt);
    this.review?.remove();
    this.review=null;
    const panel=this.panels[0];
    panel.classList.remove('reviewing');
    if(edit)return;
    const body=panel.querySelector('textarea.gl-ruled');
    if(!body)return;
    const review=element('div','print-review');
    const returnToEditor=makeButton('Edit',null,()=>{
      review.remove();
      this.review=null;
      panel.classList.remove('reviewing');
      body.focus();
    },'native-button');
    review.append(element('div',null,body.value),returnToEditor);
    body.after(review);
    panel.classList.add('reviewing');
    this.review=review;
    returnToEditor.focus();
  }
  beforePrint() {
    NativeAnswerText.beforePrint(document.getElementById('sheet'));
  }
  afterPrint() {
    NativeAnswerText.afterPrint(document.getElementById('sheet'));
  }
  build(readOnly=false) {
    this.historyText?.disconnect();
    const doc=this.model.definition;
    this.scoring=Definition.scoring(this.model,this.model.context?.scoring);
    this.readOnly=readOnly || this.model.historicalOnly ||
      (!!doc.actions && !doc.actions.some(a=>a==='save' || a==='saveExit'));
    this.tabs=[];
    this.inputs.clear();
    this.staticText.clear();
    this.mirrors.clear();
    this.resets.clear();
    const tabs=document.getElementById('pages');
    const panels=document.getElementById('sheet');
    const {pageNumber}=this.model.context??{};
    const paged=pageNumber!==undefined;
    const sequential=this.model.context?.layout?.sequential===1;
    if(paged && sequential)throw new Error('Conflicting navigation');
    if(this.model.context?.layout?.stepTable===1 && (!sequential || !doc.actions))throw new Error('Invalid step layout');
    this.geometry=this.model.context?.geometry ? new NativeGeometry(this,this.model.context.geometry) : null;
    this.previous=null;
    const nodes=this.#buildPanels(doc,paged,tabs,sequential);
    this.#mountPanels(doc,panels,nodes,paged);
    if(this.geometry) {
      this.geometry.verify(panels);
      NativeNavigation.build(this,panels,tabs,this.model.context.geometry.navigation);
      this.select(this.geometry.layout.navigation.mode==='spread'?-1:(pageNumber??1)-1);
      return;
    }
    this.#buildActions(doc,panels,tabs,paged,sequential);
    document.body.classList.toggle('printable',doc.actions?.includes('browserPrint')===true);
    this.select((pageNumber??1)-1);
    this.#banner(doc);
  }
  #buildPanels(doc,paged,tabs,sequential) {
    const nodes=[];
    const {pageUrls,pageLabels}=this.model.context??{};
    doc.pages.forEach((page,index)=>{
      this.tabs.push(makeButton(pageLabels?.[index]??page.label,null,()=>{
        if(paged)this.events.navigate(index+1);
        else this.select(index);
      },'nav-link'));
      const section=element('section',this.geometry?'form-grid':'legacy');
      section.id='native-page-'+(index+1);
      this.tabs.at(-1).setAttribute('aria-controls',section.id);
      section.setAttribute('aria-label',page.label);
      if(this.geometry)this.geometry.page(index,section);
      else section.append(...page.items.map(n=>this.layout(n,index+1)));
      nodes.push(section);
    });
    if(paged && this.geometry?.layout.navigation.mode!=='variant') {
      for(let index=nodes.length;index<pageUrls.length;index++) {
        this.tabs.push(makeButton(pageLabels?.[index]??'Attachments',null,()=>this.events.navigate(index+1),'nav-link'));
      }
    } else if(!paged && nodes.length>1)this.tabs.push(makeButton('All',null,()=>this.select(-1),'nav-link'));
    this.panels=nodes;
    if(!tabs && nodes.length>1)throw new Error('Page navigation unavailable');
    if(tabs) {
      tabs.replaceChildren(...this.tabs);
      tabs.hidden=sequential || this.tabs.length===1;
    }
    return nodes;
  }
  #mountPanels(doc,panels,nodes,paged) {
    this.presentation(panels);
    panels.dataset.form=doc.id;
    if(this.model.context?.growth)panels.dataset.reference=this.model.context.growth.sex;
    panels.classList.toggle('simple',doc.profile==='simple');
    panels.classList.toggle('with-workflow',!!this.model.context?.rehab);
    panels.replaceChildren(...nodes);
    // A translated visible label takes priority over a generated storage-key fallback.
    for(const [key,input] of this.inputs) {
      if(Object.hasOwn(this.model.context?.accessibleNames??{},key))continue;
      const label=this.labelText(input);
      if(label)for(const control of this.controls(key))control.setAttribute('aria-label',label);
    }
    const single=['single','pager','variant','routed'].includes(this.geometry?.layout.navigation?.mode);
    panels.classList.toggle('single-page',single);
    const linked=['links','spread'].includes(this.geometry?.layout.navigation?.mode);
    panels.classList.toggle('guide-links',linked);
    panels.classList.toggle('visit-grid',!!this.geometry && (!paged || linked) && !single);
    panels.classList.toggle('composed',!!this.geometry);
  }
  #buildActions(doc,panels,tabs,paged,sequential) {
    if(sequential) {
      const controls=element('nav','native-steps');
      controls.setAttribute('aria-label','Form pages');
      const labels=this.model.context.labels??{};
      this.previous=makeButton(labels.previous??'Previous',null,()=>this.events.step(-1),'native-button');
      this.next=makeButton(labels.next??'Next',null,()=>this.events.step(1),'native-button');
      this.previous.dataset.step='previous';
      this.next.dataset.step='next';
      controls.append(this.previous,this.next);
      panels.append(controls);
    }
    if(this.scoring) {
      this.scoreWarning=element('span','text-danger score-warning');
      this.scoreWarning.setAttribute('role','status');
      this.inputs.get(this.scoring.output).after(this.scoreWarning);
    }
    if(doc.actions)this.#placeActions(doc,panels,tabs,paged);
  }
  #placeActions(doc,panels,tabs,paged) {
    const position=this.model.context?.layout?.actionPosition??this.#actionPosition(doc.profile,paged);
    if(position!=='bottom') {
      const header=this.footer(doc.actions);
      if(paged)header.append(tabs);
      panels.prepend(header);
    }
    if(position!=='top') {
      const footer=this.footer(doc.actions);
      if(paged && position==='bottom')footer.append(tabs);
      panels.append(footer);
    }
  }
  #actionPosition(profile,paged) {
    if(paged)return 'top';
    return profile==='visit-grid'?'both':'bottom';
  }
  #banner(doc) {
    const brand=document.getElementById('brand');
    if(brand)brand.hidden=!this.model.banner;
    if(this.model.banner) {
      if(!brand)throw new Error('Form banner unavailable');
      brand.replaceChildren(this.image(this.model.banner,doc.title,'banner'));
    } else brand?.replaceChildren();
  }
  read(key) {
    const node=this.inputs.get(key);
    if(node.selectedOptions?.[0]?.dataset.retained==='null')return null;
    return ['checkbox','radio'].includes(node.type)?node.checked:node.value;
  }
  focus(key) {
    const panel=this.model.fields.get(key).page-1;
    if(this.panels[panel].hidden)this.select(panel);
    this.inputs.get(key).focus();
  }
  refresh(values) {
    for(const [key,node] of this.inputs) {
      const f=this.model.fields.get(key);
      const flag=['radio','checkbox'].includes(f.type);
      if(flag) node.checked=values[key]===true;
      else if(node instanceof HTMLSelectElement)this.#refreshSelection(key,node,f,values);
      else this.setText(key,values[key]??'');
    }
    for(const group of this.model.groups.keys())this.decorate(group,values);
    if(this.readOnly) {
      this.historyText?.disconnect();
      this.historyText=NativeAnswerText.watchHistory(document.getElementById('sheet'));
    }
  }
  #refreshSelection(key,node,f,values) {
    const options=f.options??this.model.context.choiceLists[key].map(({code})=>[code]);
    node.querySelector('[data-retained]')?.remove();
    const value=Object.hasOwn(values,key) ? values[key] : options[0][0];
    if(!options.some(([code])=>code===value)) {
      const retained=new Option(value===null?'No stored value':'Stored code: '+value,value??'');
      retained.disabled=true;
      retained.dataset.retained=value===null?'null':'raw';
      node.add(retained);
      node.selectedIndex=node.options.length-1;
    } else node.value=value;
  }
  labelText(input) {
    return Array.from(input.labels??[]).filter(label=>!label.hidden)
      .map(label=>label.textContent.trim()).filter(Boolean).join(' ');
  }
  longPrefill(key, value) {
    const field=this.model.fields.get(key);
    return this.model.context?.preservePrefilledText===true && this.model.context.sparse===true &&
      field?.type==='text' && !field.valueType && !field.required && field.maxlength && value?.length>field.maxlength;
  }
  warnings(issues,unlocked) {
    const notes=this.model.context?.launchWarnings??[];
    if(!Array.isArray(notes) || notes.some(text=>typeof text!=='string' || !text.trim()))
      throw new Error('Invalid form warnings');
    const summary=document.getElementById('warnings');
    if(!summary) {
      if(issues.length || notes.length)throw new Error('Historical warnings unavailable');
      return;
    }
    const longText=this.model.context?.preservePrefilledText===true &&
      [...this.inputs.keys()].some(key=>this.longPrefill(key,this.read(key)));
    const missingReferral=this.model.context?.referralUnavailable===true;
    const missingBirthDate=this.model.context?.birthDateUnavailable===true;
    const identityMismatch=this.model.context?.identityMismatch===true;
    summary.hidden=issues.length===0 && !notes.length && !missingBirthDate && !missingReferral && !identityMismatch && !longText;
    summary.replaceChildren(...notes.map(text=>element('p',null,text)));
    if(longText)summary.append(element('p',null,
      'Some chart entries exceed the original input length. Review the full text before signing. Unedited entries are preserved.'));
    if(identityMismatch)summary.append(element('p',null,
      'The saved name or birth date differs from the current chart. Verify the patient before continuing. The saved identity is retained.'));
    if(missingReferral)summary.append(element('p',null,
      'The chart referral could not be filled. Review the recipient before saving.'));
    if(missingBirthDate)summary.append(element('p',null,
      'The chart birth date is missing or invalid. Correct the date in the chart and reopen this form to include it.'));
    const locked=this.#storedWarnings(summary, issues, unlocked);
    this.#updateLocks(locked,issues);
  }
  #storedWarnings(summary, issues, unlocked) {
    const locked=new Set();
    if(issues.length) {
      const details=element('details');
      details.open=issues.length<=4;
      details.append(element('summary',null,'Check stored answers ('+issues.length+'). Original values are retained.'));
      const list=element('ul');
      for(const issue of issues) {
        const entry=element('li');
        const [first]=issue.keys;
        entry.id='warning-'+first;
        const fields=issue.keys.map(k=>{
          const node=this.inputs.get(k);
          return node.getAttribute('aria-label')||this.labelText(node)||k;
        }).join(', ');
        entry.append(document.createTextNode(fields+' — '+issue.reason+'. '));
        if(!unlocked.has(first)) {
          issue.keys.forEach(k=>locked.add(k));
          if(!this.readOnly && issue.editable) {
            const enable=makeButton('Review and edit',null,()=>this.events.unlock(issue),'warning-edit');
            enable.dataset.key=first;
            entry.append(enable);
          }
        } else entry.append('Review enabled. Only an explicit change replaces the stored answer.');
        list.append(entry);
      }
      details.append(list);
      summary.append(details);
    }
    return locked;
  }
  #updateLocks(locked, issues) {
    for(const key of this.inputs.keys())for(const node of this.controls(key)) {
      node.disabled=this.readOnly || locked.has(key) ||
        (key===this.geometry?.referral?.key && !this.model.context.referralUrl);
      if(node.selectedOptions?.[0] && !node.selectedOptions[0].dataset.retained)
        node.querySelector('[data-retained]')?.remove();
      node.classList.remove('historical');
      node.removeAttribute('aria-describedby');
    }
    this.#markHistorical(issues);
    for(const button of document.querySelectorAll('#sheet .date-tool')) {
      button.disabled=this.readOnly || locked.has(button.dataset.target);
    }
    for(const [button,keys] of this.resets) {
      button.disabled=this.readOnly || keys.some(key=>locked.has(key));
    }
  }
  #markHistorical(issues) {
    for(const issue of issues)for(const key of issue.keys)for(const node of this.controls(key)) {
      node.classList.add('historical');
      node.setAttribute('aria-describedby','warning-'+issue.keys[0]);
    }
  }
  #emptyChoice(key,absent) {
    const input=this.inputs.get(key);
    if(absent)input.checked=true;
    // A saved visit can contain no rows for this question. Keep the familiar
    // visual default distinct from a recorded answer, including on read-only charts.
    const explanation='Form default. No answer was recorded for this question.';
    const saved=Number(input.form?.elements.namedItem('formId')?.value)>0;
    for(const attribute of ['title','aria-description']) {
      if(absent && saved) {
        if(!input.hasAttribute(attribute))input.setAttribute(attribute,explanation);
      } else if(input.getAttribute(attribute)===explanation)input.removeAttribute(attribute);
    }
  }
  decorate(group,values) {
    const keys=this.model.groups.get(group);
    const members=keys.map(k=>this.inputs.get(k));
    const hint=keys.find(k=>this.model.fields.get(k).emptyHint);
    if(hint)this.#emptyChoice(hint,keys.every(k=>!Object.hasOwn(values,k)));
    const selected=keys.filter(k=>this.inputs.get(k).checked);
    if(this.model.fields.get(keys[0]).type!=='radio')return;
    const cell=members.at(-1).closest('td')?.nextElementSibling;
    if(!cell || cell.querySelector('input,textarea,select'))return;
    cell.classList.remove('amber','red');
    const tone=selected.length===1 ? this.model.fields.get(selected[0]).shade : null;
    if(tone)cell.classList.add(tone);
  }
}
