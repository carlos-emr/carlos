// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// #7277. Compare visible results on isolated Ontario demos. No claim submission.
'use strict';
const {test,before,after}=require('node:test');
const assert=require('node:assert/strict');
const h=require('../lib/playwright-harness');
const legacy=process.env.QA_7277_OSCAR19==='yes';
const demo=legacy?null:require('./demo-session');
let browser,context,base,patient;
if (legacy) {
  before(async()=>{
    assert.equal(process.env.QA_7277_DISPOSABLE,'yes');
    base='http://127.0.0.1:19083/oscar';
    patient='727719';
    const {O19_USER,O19_PASSWORD,O19_PIN}=process.env;
    assert.ok(O19_USER && O19_PASSWORD && O19_PIN,'Set the local OSCAR demo login after first-time setup');
    browser=await h.launchBrowser(h.readConfig());
    context=await browser.newContext({timezoneId:'America/Toronto'});
    const page=await context.newPage();
    await page.goto(base+'/');
    await page.locator('#username').fill(O19_USER);
    await page.locator('#password2').fill(O19_PASSWORD);
    await page.locator('#pin2').pressSequentially(O19_PIN);
    await follow(page,page.locator('button[name=submit]'));
    assert.match(await page.title(),/Appointment Access/);
  });
  after(async()=>browser?.close());
} else {
  demo.prepare(()=>{
    const s=demo();
    ({patient,context}=s);
    base=s.config.baseUrl;
    s.cleanups.push(()=>s.sql.execute('DELETE FROM measurements WHERE demographicNo=?',[patient]));
    // The same 12 observations and ordering on both apps.
    const fixture=require('node:fs').readFileSync(require.resolve('./oscar19-control.sql'),'utf8');
    const insert=fixture.slice(fixture.indexOf('INSERT INTO measurements'),fixture.indexOf('SELECT @fixture AS'));
    s.sql.execute(insert.replaceAll('@fixture','?').trim().replace(/;$/,''),[patient,patient]);
    assert.equal(s.sql.value('SELECT COUNT(*) FROM measurements WHERE demographicNo=?',[patient]),'12');
  });
}

async function follow(p,link) {
  await Promise.all([p.waitForNavigation({waitUntil:'load'}),link.click()]);
}
async function open(t,path) {
  const p=await context.newPage();
  t.after(()=>p.close());
  p.setDefaultTimeout(10000);
  const response=await p.goto(base+path);
  assert.equal(response.status(),200);
  assert.ok((await p.locator('body').innerText()).includes(legacy?'FAKE-PW7277':demo().marker));
  return p;
}
const field=(p,n)=>p.locator('[name="'+n+'"]').first();
const sheet=(t,name)=>open(t,(legacy?'/oscarEncounter/oscarMeasurements/TemplateFlowSheet.jsp':
  '/encounter/oscarMeasurements/ViewTemplateFlowSheet')+'?demographic_no='+patient+'&template='+name);
const values=async p=>(await p.locator('.preventionProcedure:visible p').allInnerTexts())
  .map(s=>s.split('\n')[0].trim().split(': ').at(-1));
const go=p=>follow(p,p.locator('input[value=go]'));
async function expanded(t) {
  const p=await sheet(t,'hyptension');
  await p.locator('#numEle').fill('8');
  await go(p);
  assert.deepEqual(await values(p),['4.6','115/77','139/80','120/79','135/80','152/81','152/95']);
  return p;
}

for(const [name,value] of [['both components','152/95'],['one component','152/81']]) {
  test('Hypertension highlights '+name+' in expanded history',async t=>{
    const p=await expanded(t);
    const card=p.locator('.preventionProcedure p').filter({hasText:value});
    assert.equal(await card.evaluate(e=>e.style.backgroundColor),'orange');
  });
}
test('Only out of Range retains an older double elevation after expanding',async t=>{
  const p=await expanded(t);
  await follow(p,p.locator('a[href*="show=outOfRange"]').first());
  const seen=await values(p);
  assert.ok(seen.includes('152/95'),'Visible filtered values '+JSON.stringify(seen));
});
test('Last Only keeps just the latest asthma plan comment',async t=>{
  const p=await sheet(t,'ASTH');
  await follow(p,p.locator('a[href*="show=lastOnly"]').first());
  assert.deepEqual(await values(p),['Reviewed']);
  const body=await p.locator('body').innerText();
  assert.ok(body.includes('plan-late'));
  assert.doesNotMatch(body,/plan-midnight|plan-noon/);
});
for (const [label,end] of [['same date','2024-02-29'],['next date','2024-03-01']]) {
  test('Asthma interval ending on '+label+' includes all three readings',async t=>{
    const p=await sheet(t,'ASTH');
    await p.locator('#flowsheetStartDate').fill('2024-02-29');
    await p.locator('#flowsheetEndDate').fill(end);
    await go(p);
    assert.deepEqual(await values(p),['Reviewed','Revised','Provided']);
  });
}
for (const enabled of [true,false]) {
  test('One BP result on paper with comments '+(enabled?'on':'off'),async t=>{
    const p=await sheet(t,'hyptension');
    await follow(p,p.getByText('Custom Print',{exact:true}).first());
    await p.locator('label[for=printHPBP]').click();
    await field(p,'printStyleBP').selectOption('num');
    await field(p,'numEleBP').fill('1');
    assert.equal(await p.locator('#printHPFBS').isChecked(),false);
    if (enabled) await p.locator('label[for=print-comments-chk]').click();
    assert.equal(await p.locator('#print-comments-chk').isChecked(),enabled);
    await follow(p,p.locator('button.preview'));
    await p.emulateMedia({media:'print'});
    assert.deepEqual(await values(p),['115/77']);
    const comments=(await p.locator('#comments-list:visible li').allInnerTexts()).map(v=>v.trim());
    assert.deepEqual(comments,enabled?['pressure-normal4']:[]);
  });
}

// Original OSCAR endpoints for comparison with ohip-invoice.js. No Save.
if (legacy) for (const [checked,location] of [[true,'HOP'],[false,'OTN']]) {
  test('OSCAR review and edit with '+location+' and referral default '+checked,async t=>{
    const args=new URLSearchParams({billRegion:'ON',billForm:'MFP',hotclick:'',appointment_no:'0',
      demographic_name:'FAKE-PW7277,Control',demographic_no:patient,providerview:'999998',
      user_no:'999998',apptProvider_no:'none',appointment_date:'2026-12-14',start_time:'00:00:00',
      bNewForm:'1',status:'t'});
    const p=await open(t,'/billing.do?xml_visittype=00&'+args);
    assert.equal(await field(p,'xml_provider').inputValue(),'999998|960727');
    await field(p,'rfcheck').setChecked(checked);
    await field(p,'xml_slicode').selectOption(location);
    for (const [key,value] of Object.entries({serviceCode0:'A005A',serviceUnit0:'1',dxCode:'250',
      referralCode:'234567',referralDocName:'FAKE-EDIT'})) await field(p,key).fill(value);
    await p.keyboard.press('Escape');
    await follow(p,p.locator('input[type=submit][value=Next]').first());
    const label=(await p.locator('tr').filter({hasText:'SLI Code'}).last().innerText()).trim();
    assert.ok(label.endsWith(location));
    assert.match(await p.locator('body').innerText(),/234567/);
    await follow(p,p.locator('[value="Back to Edit"]'));
    const returned=await Promise.all(['referralCode','referralDocName','xml_slicode'].map(n=>field(p,n).inputValue()));
    console.log('OSCAR visible location and returned fields',{label,returned});
    assert.deepEqual(returned,['234567','FAKE-EDIT',location]);
  });
}

if (legacy) {
  for (const [day,code,label,expected] of [
    [2,'A007A','control','pass'],[4,'A005A','missing referral','flag'],
    [6,'C002A','missing master clinic visit','flag'],[8,'C002A','missing master hospital visit','flag'],
    [10,'A007A','missing diagnosis','flag'],[12,'A007A','indivisible fee','flag'],
    [14,'A007A','fee over limit','flag'],[16,'A007A','zero units','flag'],
  ]) test('OSCAR simulation '+code+' '+label,async t=>{
    const p=await context.newPage();
    t.after(()=>p.close());
    await p.goto(base+'/billing/CA/ON/billingOHIPsimulation.jsp');
    await field(p,'provider').selectOption('999998');
    // OSCAR stable uses > start and <= end. Both controls assert one actual item.
    for (const [name,d] of [['xml_vdate',day-1],['xml_appointment_date',day]]) {
      await field(p,name).fill('2026-10-'+String(d).padStart(2,'0'));
      await p.locator('body').click({position:{x:2,y:2}});
    }
    await follow(p,p.locator('[type=submit]').first());
    const body=(await p.locator('body').innerText()).replace(/\s+/g,' ');
    assert.match(body,/\b1 RECORDS? PROCESSED/);
    assert.ok(body.includes(code) && body.includes('FAKE-PW7277'));
    const verdict=/\bPass\b/.test(body) && /0 ERROR/.test(body)?'pass':
      /FAIL/.test(body)?'flag':'unknown';
    assert.equal(verdict,expected);
  });

  // The comparison price fixtures have November 2026 effective dates.
  async function hospital(t,days,code) {
    const args=new URLSearchParams({billRegion:'ON',billForm:'MFP',hotclick:'',appointment_no:'0',
      demographic_name:'FAKE-PW7277,Control',demographic_no:patient,providerview:'999998',
      user_no:'999998',apptProvider_no:'none',appointment_date:'2026-12-14',start_time:'00:00:00',
      bNewForm:'1',status:'t'});
    const p=await open(t,'/billing/CA/ON/billingShortcutPg1.jsp?'+args);
    await p.locator('#trigger').click();
    const cal=p.locator('.calendar:visible');
    for(let step=0;step<60;step++) {
      const title=(await cal.locator('td.title').innerText()).trim();
      if (title==='November, 2026') break;
      const current=Date.parse(title.replace(',',' 1,')+' 12:00');
      assert.ok(Number.isFinite(current));
      await cal.locator('td.nav').filter({hasText:current>Date.UTC(2026,10,1,12)?'‹':'›'}).click();
    }
    assert.equal((await cal.locator('td.title').innerText()).trim(),'November, 2026');
    for (const day of days) await cal.locator('tbody td.day:not(.wn):not(.othermonth)').getByText(String(day),{exact:true}).first().click();
    await cal.getByText('×',{exact:true}).first().click();
    const dates=days.map(day=>'2026-11-'+String(day).padStart(2,'0'));
    assert.deepEqual((await field(p,'billDate').inputValue()).trim().split(/\s+/),dates);
    for (const [key,value] of Object.entries({serviceDate0:code,serviceUnit0:'2',dxCode:'250',xml_vdate:'2026-11-01'}))
      await field(p,key).fill(value);
    await p.keyboard.press('Escape');
    await follow(p,field(p,'submit'));
    const review=await p.locator('body').innerText();
    assert.ok(dates.every(date=>review.includes(date)));
    return {p,review,dates};
  }
  test('OSCAR Toronto hospital calendar keeps selected days after Back',async t=>{
    const {p,dates}=await hospital(t,[2,8],'X729A');
    p.once('dialog',d=>d.accept());
    await follow(p,p.locator('[value="Back to Edit"]'));
    const selected=async()=>(await field(p,'billDate').inputValue()).trim().split(/\s+/);
    assert.deepEqual(await selected(),dates);
    await p.locator('#trigger').click();
    await p.locator('.calendar:visible').getByText('×',{exact:true}).first().click();
    assert.deepEqual(await selected(),dates);
  });
  test('OSCAR hospital review discloses both prices',async t=>{
    const {review}=await hospital(t,[2,8],'X729A');
    assert.ok(review.includes('24.68'));
    assert.ok(review.includes('46.90'),'Missing second price');
  });
  test('OSCAR hospital review blocks missing price',async t=>{
    const {p,review}=await hospital(t,[4,10],'X730A');
    const save=p.locator('input[value=Save]');
    assert.ok(!await save.isVisible() || !await save.isEnabled() || /missing price|not available/i.test(review),
      'Review offers Save without missing price notice');
  });
}

if (legacy) test('OSCAR preserves Bokmål, Norwegian through chart number edit',async t=>{
  const path='/demographic/demographiceditdemographic.jsp?demographic_no='+patient;
  const p=await open(t,path);
  await p.locator('#editBtn').click();
  assert.equal(await p.locator('#spoken').inputValue(),'Bokmål, Norwegian');
  const number=field(p,'chart_no');
  const target=await number.inputValue()==='FAKE7277'?'QA7277-2':'FAKE7277';
  await number.fill(target);
  p.on('dialog',d=>d.accept());
  await follow(p,p.locator('#updaterecord2'));
  await p.goto(base+path);
  assert.equal(await field(p,'chart_no').inputValue(),target);
  assert.equal(await p.locator('#spoken').inputValue(),'Bokmål, Norwegian');
});

// Opt in separately. Like the manual run, this leaves synthetic lab archives
// in the disposable OSCAR stack. The database container must be named o19db.
if (legacy && process.env.QA_7277_OSCAR19_LABS==='yes') {
  const {execFileSync}=require('node:child_process');
  const {boundStatement}=require('../lib/playwright-harness');
  const {randomBytes}=require('node:crypto');
  for(const format of ['CML','GDML','MDS']) {
    for(const [label,note] of [['plain','Before and after'],['ampersand','Before & after'],
      ['two lines','First line\nSecond line']]) {
      test('OSCAR '+format+' manual lab round trip, '+label,async t=>{
        const accession='QA'+randomBytes(6).toString('hex').toUpperCase();
        const ids=()=>execFileSync('docker',['exec','-i','o19db','mysql','-NB','oscar'],{
          input:boundStatement('SELECT lab_id FROM hl7TextMessage WHERE LOCATE(?,FROM_BASE64(message))>0',[accession])+';\n',
          encoding:'utf8',timeout:30000,
        }).trim();
        assert.equal(ids(),'');
        const p=await context.newPage();
        t.after(()=>p.close());
        await p.goto(base+'/oscarMDS/CreateLab.jsp');
        await p.locator('#labname').selectOption(format);
        for(const [key,value] of Object.entries({accession,lab_req_date:'2026-07-11 08:35',
          lastname:'FAKE-'+accession,firstname:'Workflow',dob:'1980-01-02'})) {
          await p.locator('#'+key).fill(value);
          await p.keyboard.press('Escape');
        }
        await p.getByText('[ADD]',{exact:true}).click();
        for(const [key,value] of Object.entries({valDate:'2026-07-11 09:00',code:'7941',
          lab_test_name:'QA longitudinal',codeVal:'4.20',codeUnit:'mg/L',flag:'A',
          refRangeLow:'1',refRangeHigh:'4',labnotes:note})) {
          const el=p.locator('[id="test_1.'+key+'"]');
          if(key==='flag') await el.selectOption(value);
          else await el.fill(value);
          await p.keyboard.press('Escape');
        }
        p.once('dialog',d=>d.accept());
        await follow(p,p.locator('input[type=submit]'));
        const id=ids();
        if(!id) {
          const draft=p.locator('[id="test_1.labnotes"]');
          const retained=await draft.count() && await draft.inputValue()===note;
          const message=await p.locator('body').innerText();
          assert.fail('No matching stored lab. Draft retained '+Boolean(retained)+
            ', feedback '+JSON.stringify(message.match(/.{0,25}(error|fail|success|invalid).{0,90}/ig)));
        }
        assert.match(id,/^\d+$/);
        const result=await p.goto(base+'/lab/CA/ALL/labDisplay.jsp?segmentID='+id+'&providerNo=999998');
        assert.equal(result.status(),200,'Saved lab must open');
        const text=(await p.locator('body').innerText()).replace(/\s+/g,' ');
        assert.ok(text.includes(accession) && text.includes('4.20'),'Wrong lab or missing value');
        assert.ok(text.includes(note.replace(/\s+/g,' ')),'Viewer omitted part of the note');
      });
    }
  }
}
