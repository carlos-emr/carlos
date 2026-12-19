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
class FormView {
  constructor(model,events) {
    this.model=model;
    this.events=events;
    this.inputs=new Map();
    this.mirrors=new Map();
    this.resets=new Map();
    this.tabs=[];
    this.panels=[];
  }
  // The canonical input is the single successful control for this field. Repeated views
  // share its value and access policy without adding duplicate request parameters.
  control(key,mirror=null,page=0) {
    const f=this.model.fields.get(key);
    const node=element(['select','textarea'].includes(f.type)?f.type:'input');
    if(node.tagName==='INPUT')node.type=f.type;
    if(mirror) {
      node.id='mirror-'+page+'-'+key;
      if(!this.mirrors.has(key))this.mirrors.set(key,[]);
      this.mirrors.get(key).push(node);
    } else {
      node.name=key;
      node.id='item-'+key;
      this.inputs.set(key,node);
    }
    node.setAttribute('aria-label',key.replaceAll('_',' ').replace(/([a-z])([A-Z])/g,'$1 $2'));
    for(const k of ['maxlength','size','rows','cols']) {
      const dimension=mirror?.[k]??f[k];
      if(dimension!==undefined)node.setAttribute(k,dimension);
    }
    node.disabled=this.readOnly;
    if (f.readOnly)node.readOnly=true;
    if(f.options)for(const [code,label] of f.options)node.add(new Option(label,code));
    // Activating a checked suggestion does not fire input. An explicit choice still matters.
    node.addEventListener(f.type==='radio'?'click':'input',()=>{
      const source=this.inputs.get(key);
      if(this.readOnly || node.disabled || source.disabled || f.readOnly)return;
      if(this.mirrors.has(key))this.setText(key,node.value);
      this.events.change(key);
    });
    if(f.enter==='shift-newline') node.addEventListener('keydown',event=>{
      if(event.key==='Enter' && !event.shiftKey && !event.isComposing) event.preventDefault();
    });
    if(f.doubleClick==='toggle-today') node.addEventListener('dblclick',()=>this.events.date(key,'toggle'));
    return node;
  }
  controls(key) {
    return [this.inputs.get(key),...(this.mirrors.get(key)??[])];
  }
  setText(key,value) {
    for(const field of this.controls(key))if(field.value!==value)field.value=value;
  }
  layout(n,page) {
    if(typeof n==='string')return document.createTextNode(n);
    let el;
    if(n.kind==='field') el=this.control(n.key);
    else if(n.kind==='mirror')el=this.control(n.key,n,page);
    else if(n.kind==='reset') {
      if(!this.readOnly && !this.events.reset)throw new Error('Group reset unavailable');
      el=makeButton(n.value,null,()=>{
        if(!this.readOnly && !el.disabled && n.keys.every(key=>!this.inputs.get(key).disabled)) {
          this.events.reset(n.keys);
        }
      },'group-reset');
      el.disabled=this.readOnly;
      this.resets.set(el,n.keys);
    } else if(n.kind==='image') {
      const images=this.model.images;
      const source=images && Object.hasOwn(images,n.asset) ? images[n.asset] : null;
      if(typeof source!=='string' || !/^data:image\/png;base64,iVBORw0KGgo[A-Za-z0-9+/]*={0,2}$/.test(source)) {
        throw new Error('Approved form image unavailable');
      }
      el=element('img','form-asset');
      el.alt=n.alt;
      el.addEventListener('error',()=>{
        // A late error from a previously displayed form must not lock its replacement.
        if(!el.isConnected)return;
        const sheet=document.getElementById('sheet');
        const host=sheet.closest('form')??sheet;
        host.inert=true;
        let notice=document.getElementById('status');
        if(!notice || host.contains(notice)) {
          notice=document.getElementById('form-image-error')??element('div','text-danger');
          notice.id='form-image-error';
          host.before(notice);
        }
        notice.setAttribute('role','alert');
        notice.classList.add('text-danger');
        notice.hidden=false;
        notice.textContent='Could not display an approved form image. Saving is blocked. Reopen the form or contact support.';
      });
      el.src=source;
    }
    else if(n.kind==='display') {
      el=element('span',n.value==='sex'?'context-label':'mirror',this.model.context?.[n.value] ?? '—');
    } else if(n.kind==='icon') {
      if(n.icon==='check')el=element('span','tick','✓');
      else {
        el=makeButton('',n.icon==='clear'?'circle-xmark':'calendar-days',()=>this.events.date(n.target,n.icon),'date-tool');
        el.disabled=this.readOnly;
        el.dataset.target=n.target;
        el.title=(n.icon==='clear'?'Clear ':'Set ')+n.target;
        el.setAttribute('aria-label',el.title);
      }
    } else {
      el=element(Definition.tags[n.kind]);
      if(n.kind==='label')el.htmlFor='item-'+n.target;
      if(n.kind==='caption' && (n.notes||n.target)) {
        el=makeButton('',null,()=>this.events.help(n),'ref-link');
      }
      if(n.hint)el.title=n.hint;
      if(n.items)el.append(...n.items.map(child=>this.layout(child,page)));
    }
    for(const token of n.styles||[]) el.classList.add('cf-'+token);
    if(n.align)el.style.textAlign=n.align;
    if(n.ruled)el.classList.add('ruled');
    if(n.percent)el.style.width=n.percent+'%';
    if(n.colspan)el.colSpan=n.colspan;
    if(n.rowspan)el.rowSpan=n.rowspan;
    return el;
  }
  select(index) {
    const sheet=document.getElementById('sheet');
    sheet.classList.toggle('all-visits',index===-1 && this.model.definition.profile==='visit-grid');
    this.panels.forEach((p,i)=>{p.hidden=index!==i && index!==-1;});
    sheet.scrollLeft=0;
    this.tabs.forEach((t,i)=>{
      const active=index===i || (index===-1 && i===this.panels.length);
      t.classList.toggle('active',active);
      t.setAttribute('aria-pressed',String(active));
    });
  }
  footer(actions) {
    const labels={save:'Save',saveExit:'Save and Exit',exit:'Exit',browserPrint:'Print',studyId:'Study ID',
      ...this.model.context?.labels};
    const footer=element('footer','native-actions');
    for(const action of actions) {
      if(this.readOnly && ['save','saveExit'].includes(action)) continue;
      const button=makeButton(labels[action],null,()=>this.events.action(action),'native-button');
      button.dataset.action=action;
      footer.append(button);
    }
    if(Object.hasOwn(this.model.context??{},'studyID')) {
      const id=this.model.context.studyID;
      if(typeof id!=='string' || id.length>20)throw new Error('Invalid study identifier');
      footer.append(element('span','study-id',labels.studyId+': '+id));
    }
    return footer;
  }
  // A text input prints only its visible portion. Expand overflowing answers for print
  // without changing the source value, focus, screen layout or keyboard handling.
  beforePrint() {
    if(!this.model.definition.actions?.includes('browserPrint'))return;
    this.afterPrint();
    for(const key of this.inputs.keys())for(const node of this.controls(key)) {
      if(!['text','textarea'].includes(node.type) || !node.value || !node.offsetWidth)continue;
      if(node.scrollWidth<=node.clientWidth && node.scrollHeight<=node.clientHeight)continue;
      const full=element('span','print-answer',node.value);
      full.style.width=node.offsetWidth+'px';
      node.after(full);
      node.classList.add('print-overflow');
    }
  }
  afterPrint() {
    for(const node of document.querySelectorAll('#sheet .print-overflow'))node.classList.remove('print-overflow');
    for(const copy of document.querySelectorAll('#sheet .print-answer'))copy.remove();
  }
  build(readOnly=false) {
    const doc=this.model.definition;
    this.readOnly=readOnly || this.model.historicalOnly ||
      (!!doc.actions && !doc.actions.some(a=>a==='save' || a==='saveExit'));
    this.tabs=[];
    this.inputs.clear();
    this.mirrors.clear();
    this.resets.clear();
    const tabs=document.getElementById('pages');
    const panels=document.getElementById('sheet');
    const nodes=[];
    doc.pages.forEach((page,index)=>{
      this.tabs.push(makeButton(page.label,null,()=>this.select(index),'nav-link'));
      const section=element('section','legacy');
      section.setAttribute('aria-label',page.label);
      section.append(...page.items.map(n=>this.layout(n,index+1)));
      nodes.push(section);
    });
    if(nodes.length>1)this.tabs.push(makeButton('All',null,()=>this.select(-1),'nav-link'));
    this.panels=nodes;
    if(!tabs && nodes.length>1)throw new Error('Page navigation unavailable');
    if(tabs) {
      tabs.replaceChildren(...this.tabs);
      tabs.hidden=nodes.length===1;
    }
    panels.dataset.form=doc.id;
    panels.classList.toggle('simple',doc.profile==='simple');
    panels.replaceChildren(...nodes);
    if(doc.actions)panels.append(this.footer(doc.actions));
    document.body.classList.toggle('printable',doc.actions?.includes('browserPrint')===true);
    this.select(0);
    const brand=document.getElementById('brand');
    if(brand)brand.hidden=!this.model.banner;
    if(this.model.banner) {
      if(!brand)throw new Error('Form banner unavailable');
      const img=element('img','banner');
      img.alt=doc.title;
      img.src=this.model.banner;
      brand.replaceChildren(img);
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
      else if(f.options) {
        node.querySelector('[data-retained]')?.remove();
        const value=Object.hasOwn(values,key) ? values[key] : f.options[0][0];
        if(!f.options.some(([code])=>code===value)) {
          const retained=new Option(value===null?'No stored value':'Stored code: '+value,value??'');
          retained.disabled=true;
          retained.dataset.retained=value===null?'null':'raw';
          node.add(retained);
          node.selectedIndex=node.options.length-1;
        } else node.value=value;
      } else this.setText(key,values[key]??'');
    }
    for(const group of this.model.groups.keys())this.decorate(group,values);
  }
  warnings(issues,unlocked) {
    const summary=document.getElementById('warnings');
    if(!summary) {
      if(issues.length)throw new Error('Historical warnings unavailable');
      return;
    }
    summary.hidden=issues.length===0;
    summary.replaceChildren();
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
        const fields=issue.keys.map(k=>this.inputs.get(k).getAttribute('aria-label')).join(', ');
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
    for(const key of this.inputs.keys())for(const node of this.controls(key)) {
      node.disabled=this.readOnly || locked.has(key);
      if(node.selectedOptions?.[0] && !node.selectedOptions[0].dataset.retained)
        node.querySelector('[data-retained]')?.remove();
      node.classList.remove('historical');
      node.removeAttribute('aria-describedby');
    }
    for(const issue of issues)for(const key of issue.keys)for(const node of this.controls(key)) {
      node.classList.add('historical');
      node.setAttribute('aria-describedby','warning-'+issue.keys[0]);
    }
    for(const button of document.querySelectorAll('#sheet .date-tool')) {
      button.disabled=this.readOnly || locked.has(button.dataset.target);
    }
    for(const [button,keys] of this.resets) {
      button.disabled=this.readOnly || keys.some(key=>locked.has(key));
    }
  }
  decorate(group,values) {
    const keys=this.model.groups.get(group);
    const members=keys.map(k=>this.inputs.get(k));
    const hint=keys.find(k=>this.model.fields.get(k).emptyHint);
    if(hint && keys.every(k=>!Object.hasOwn(values,k)))this.inputs.get(hint).checked=true;
    const selected=keys.filter(k=>this.inputs.get(k).checked);
    if(this.model.fields.get(keys[0]).type!=='radio')return;
    const cell=members.at(-1).closest('td')?.nextElementSibling;
    if(!cell || cell.querySelector('input,textarea,select'))return;
    cell.classList.remove('amber','red');
    const tone=selected.length===1 ? this.model.fields.get(selected[0]).shade : null;
    if(tone)cell.classList.add(tone);
  }
}
