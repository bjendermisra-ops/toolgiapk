import {chromium} from 'playwright';
import {PDFDocument,StandardFonts} from 'pdf-lib';
import JSZip from 'jszip';
import fs from 'node:fs/promises';
import path from 'node:path';
import http from 'node:http';
import assert from 'node:assert/strict';
const root=path.resolve('dist'), v=JSON.parse(await fs.readFile('vercel.json','utf8'));
const mime={'.html':'text/html; charset=utf-8','.js':'text/javascript','.mjs':'text/javascript','.css':'text/css','.json':'application/json','.wasm':'application/wasm','.png':'image/png','.svg':'image/svg+xml','.woff2':'font/woff2','.gz':'application/gzip'};
const server=http.createServer(async(req,res)=>{try{const u=new URL(req.url,'http://localhost');let p=path.resolve(root,'.'+decodeURIComponent(u.pathname));if(p===root)p=path.join(root,'index.html');if(!p.startsWith(root+path.sep)){res.writeHead(403).end();return;}let data=await fs.readFile(p);for(const x of v.headers[0].headers)res.setHeader(x.key,x.value);res.setHeader('Content-Type',mime[path.extname(p)]||'application/octet-stream');res.writeHead(200).end(data);}catch{res.writeHead(404).end();}});
await new Promise(r=>server.listen(0,'127.0.0.1',r));const base='http://127.0.0.1:'+server.address().port;
let browser;const errors=[];try{browser=await chromium.launch({headless:true,args:['--no-sandbox']});const context=await browser.newContext({acceptDownloads:true,viewport:{width:390,height:844}});const p=await context.newPage();p.on('pageerror',e=>errors.push(e.message));
const doc=await PDFDocument.create(),font=await doc.embedFont(StandardFonts.Helvetica);doc.addPage([400,500]).drawText('TOOLGI TEST DOCUMENT',{x:40,y:400,font,size:24});doc.addPage([400,500]).drawText('SECOND PAGE',{x:40,y:400,font,size:24});const fixture=Buffer.from(await doc.save());
const input=(name,buffer=fixture,mimeType='application/pdf')=>({name,mimeType,buffer});
await p.goto(base+'/');await p.locator('#status').waitFor();await p.waitForFunction(()=>/tools available/.test(document.querySelector('#status').textContent));await p.locator('#search').fill('pdf to word');assert(await p.locator('a[href="/tools/pdf-to-word.html"]').count()>0);await p.locator('#search').fill('');await p.locator('.favorite').first().click();await p.locator('[data-view="home"]').click();await p.locator('[data-view="saved"]').click();assert.equal(await p.locator('.tool').count(),1);console.log('PASS catalog, search and favorites');
async function save(page,selector){await page.locator(selector).waitFor({state:'visible',timeout:120000});const [d]=await Promise.all([page.waitForEvent('download'),page.locator(selector).click()]);return {name:d.suggestedFilename(),bytes:await fs.readFile(await d.path())};}
await p.goto(base+'/tools/merge-pdf.html');await p.locator('#files').setInputFiles([input('first.pdf'),input('second.pdf')]);await p.locator('#run').click();let o=await save(p,'#save');assert.equal((await PDFDocument.load(o.bytes)).getPageCount(),4);console.log('PASS PDF merge and browser download');
await p.goto(base+'/tools/pdf-to-text.html');await p.locator('#input').setInputFiles(input('text.pdf'));await p.locator('#run').click();o=await save(p,'#save');assert(o.bytes.toString().includes('TOOLGI TEST DOCUMENT'));console.log('PASS PDF text extraction');
await p.goto(base+'/tools/pdf-to-jpg.html');await p.locator('#input').setInputFiles(input('render.pdf'));await p.locator('#run').click();o=await save(p,'#save');let z=await JSZip.loadAsync(o.bytes);assert(z.file('page-001.jpg'));const img=await z.file('page-001.jpg').async('uint8array');assert.equal(img[0],255);assert.equal(img[1],216);console.log('PASS PDF rendering and multi-page ZIP');
await p.goto(base+'/tools/pdf-to-word.html');await p.locator('#input').setInputFiles(input('word.pdf'));await p.locator('#run').click();o=await save(p,'#save');z=await JSZip.loadAsync(o.bytes);assert((await z.file('word/document.xml').async('string')).includes('TOOLGI TEST DOCUMENT'));console.log('PASS editable DOCX output');
await p.goto(base+'/tools/word-to-pdf.html');await p.locator('#input').setInputFiles(input('test.docx',o.bytes,'application/vnd.openxmlformats-officedocument.wordprocessingml.document'));await p.locator('#run').click();o=await save(p,'#save');assert((await PDFDocument.load(o.bytes)).getPageCount()>=1);console.log('PASS DOCX text-to-PDF round trip');
await p.goto(base+'/tools/pdf-to-excel.html');await p.locator('#input').setInputFiles(input('rows.pdf'));await p.locator('#run').click();o=await save(p,'#save');z=await JSZip.loadAsync(o.bytes);assert((await z.file('xl/worksheets/sheet1.xml').async('string')).includes('TOOLGI TEST DOCUMENT'));console.log('PASS XLSX output');
await p.goto(base+'/tools/merge-pdf.html');await p.locator('#files').setInputFiles([input('fake.pdf',Buffer.from('not a PDF')),input('valid.pdf')]);await p.locator('#run').click();await p.waitForFunction(()=>document.querySelector('#status').textContent.includes('Invalid PDF'));assert(await p.locator('#save').isHidden());console.log('PASS malformed PDF rejected');
await p.goto(base+'/tools/svg-to-png.html');await p.locator('#input').setInputFiles(input('bad.svg',Buffer.from('<svg xmlns="http://www.w3.org/2000/svg" width="100" height="100"><script>alert(1)</script></svg>'),'image/svg+xml'));await p.locator('#run').click();await p.waitForFunction(()=>document.querySelector('#status').textContent.includes('Unsupported SVG'));assert(await p.locator('#save').isHidden());console.log('PASS active SVG rejected');
await p.goto(base+'/tools/image-to-text.html');const png=await p.evaluate(()=>{const c=document.createElement('canvas');c.width=1000;c.height=250;const x=c.getContext('2d');x.fillStyle='white';x.fillRect(0,0,1000,250);x.fillStyle='black';x.font='bold 90px sans-serif';x.fillText('TOOLGI 123',40,150);return c.toDataURL('image/png').split(',')[1];});await p.locator('#input').setInputFiles(input('ocr.png',Buffer.from(png,'base64'),'image/png'));await p.locator('#run').click();o=await save(p,'#save');assert(/123/.test(o.bytes.toString()),'OCR must recognize 123');console.log('PASS English OCR fixture');
await p.goto(base+'/tools/image-compressor.html');await p.locator('#sample').click();await p.waitForFunction(()=>document.querySelector('#status').textContent.includes('Ready to compress'));await p.locator('[data-size="50"]').click();await p.locator('#run').click();o=await save(p,'#save');assert(o.name.endsWith('_compressed.jpg'));assert(o.bytes.length<=51200);assert.equal(o.bytes[0],255);assert(await p.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1));console.log('PASS offline sample, target compression, filename and mobile viewport'); 
await p.goto(base+'/tools/image-resizer.html');await p.locator('#sample').click();await p.waitForFunction(()=>!document.querySelector('#run').disabled);await p.locator('[data-preset="600,600"]').click();await p.locator('#run').click();o=await save(p,'#save');assert(o.name.includes('_resized_600x600.jpg'));const actual=await p.evaluate(async b=>{const image=await createImageBitmap(new Blob([new Uint8Array(b)],{type:'image/jpeg'}));const d=[image.width,image.height];image.close();return d;},Array.from(o.bytes));assert.deepEqual(actual,[600,600]);for(const width of [320,360,390,412]){await p.setViewportSize({width,height:800});assert(await p.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1));const box=await p.locator('#run').boundingBox();assert(box.width>250);}console.log('PASS resizer pixel dimensions, filename and four mobile widths');
await p.goto(base+'/');await p.waitForFunction(()=>/tools available/.test(document.querySelector('#status').textContent));await p.locator('[data-view="all"]').click();await p.locator('#tabs button').filter({hasText:/^PDF$/}).click();await p.locator('a[href="/tools/merge-pdf.html"]').click();await p.locator('[data-tg-back]').click();await p.waitForURL(/category=pdf/);await p.waitForFunction(()=>document.querySelector('#tabs button.active')?.textContent==='PDF');assert.equal(await p.locator('.bottom svg').count(),5);console.log('PASS back restores PDF category and inline bottom icons');
await p.goto(base+'/tools/simple-interest-calculator.html');await p.locator('#principal').fill('10000');await p.locator('#rate').fill('8');await p.locator('#time').fill('2');await p.locator('#calculateBtn').click();assert((await p.locator('#interestResult').textContent()).includes('1,600'));assert((await p.locator('#totalResult').textContent()).includes('11,600'));assert.equal(await p.locator('[data-tg-back]:visible').count(),1);const toolbar=await p.locator('.appbar').boundingBox();assert(Math.abs(toolbar.width-412)<2);console.log('PASS interest calculation and full-width single toolbar');
await p.goto(base+'/');await p.evaluate(()=>navigator.serviceWorker.ready);await p.waitForFunction(()=>!!navigator.serviceWorker.controller);await context.setOffline(true);await p.goto(base+'/');await p.waitForFunction(()=>/tools available/.test(document.querySelector('#status').textContent));await p.goto(base+'/tools/simple-interest-calculator.html');await p.locator('#principal').fill('10000');await p.locator('#rate').fill('8');await p.locator('#time').fill('2');await p.locator('#calculateBtn').click();assert((await p.locator('#totalResult').textContent()).includes('11,600'));await p.goto(base+'/tools/image-compressor.html');await p.locator('#sample').click();await p.waitForFunction(()=>document.querySelector('#status').textContent.includes('Ready to compress'));await p.locator('[data-size="50"]').click();await p.locator('#run').click();o=await save(p,'#save');assert(o.bytes.length<=51200);await context.setOffline(false);console.log('PASS offline catalog, calculator and image compression after initial cache');
// Seed an older release before the new worker installs. One file is unchanged,
// and a second simulates a tool updated in the new release.
const upgrade=await browser.newContext();
const page=await upgrade.newPage();
await page.goto(base+'/assets/tailwind-input-does-not-exist');
await page.evaluate(async()=>{
  const old=await caches.open('toolgi-app-previous');
  await old.add('/tools/word-counter.html');
  await old.put('/tools/case-converter.html',new Response('outdated'));
  await navigator.serviceWorker.register('/sw.js');
  await navigator.serviceWorker.ready;
});
await page.waitForFunction(()=>!!navigator.serviceWorker.controller);
await upgrade.setOffline(true);
for(const slug of ['word-counter','case-converter']){
  await page.goto(base+'/tools/'+slug+'.html?from=history');
  assert.equal(await page.locator('[data-tg-back]').count(),1);
}
assert(!(await page.evaluate(()=>caches.keys())).includes('toolgi-app-previous'));
await upgrade.close();
console.log('PASS offline migration, updated tool content and query navigation');

const auditContext=await browser.newContext({viewport:{width:360,height:800},isMobile:true,hasTouch:true,serviceWorkers:'block'});
// Start a finger gesture inside the same text fields as the reported Android issue.
const swipePage=await auditContext.newPage();
const touch=await auditContext.newCDPSession(swipePage);
for(const slug of ['text-to-slug-converter','word-counter']){
  await swipePage.goto(base+'/');
  await swipePage.locator('#search').fill(slug.replaceAll('-',' '));
  await swipePage.locator('a[href="/tools/'+slug+'.html"]').first().click();
  await swipePage.waitForFunction(()=>document.documentElement.dataset.tgInteraction==='ready');
  const field=await swipePage.locator('textarea').first().boundingBox();
  assert(field,slug+' text field missing');
  const x=Math.round(field.x+field.width/2);
  const start=Math.min(740,Math.round(field.y+field.height/2));
  await touch.send('Input.dispatchTouchEvent',{type:'touchStart',touchPoints:[{x,y:start}]});
  for(let y=start-20;y>=Math.max(65,start-200);y-=20){
    await touch.send('Input.dispatchTouchEvent',{type:'touchMove',touchPoints:[{x,y}]});
  }
  await touch.send('Input.dispatchTouchEvent',{type:'touchEnd',touchPoints:[]});
  await swipePage.waitForFunction(()=>document.body.scrollTop>10,null,{timeout:3000});
  assert.equal(await swipePage.evaluate(()=>window.scrollY),0,'Tool should scroll inside the fixed viewport');
}
await swipePage.close();
console.log('PASS upward touch swipes from inside Slug Converter and Word Counter text fields');
const catalog=JSON.parse(await fs.readFile('dist/catalog.json','utf8'));
const issues=[],observations=[];
let auditCursor=0;
async function inspectTool(){
 const tab=await auditContext.newPage();
 try{
  while(auditCursor<catalog.tools.length){
   const t=catalog.tools[auditCursor++];
   try{
    const resp=await tab.goto(base+t.url,{waitUntil:'domcontentloaded',timeout:15000});
    assert(resp?.ok(),'HTTP failure');
    await tab.waitForFunction(()=>document.documentElement.dataset.tgInteraction==='ready',{timeout:10000});
    const findings=await tab.evaluate(()=>{
      const bar=document.querySelector('[data-tg-back]');
      const visible=el=>!!el&&el.getClientRects().length>0&&getComputedStyle(el).visibility!=='hidden';
      const ev=new MouseEvent('contextmenu',{bubbles:true,cancelable:true,button:2});document.body.dispatchEvent(ev);
      const toolBar=bar?.closest('.tg-topbar,.appbar');
      const oldBack=[...document.querySelectorAll('a[href="/"]')].filter(e=>visible(e)&&!toolBar?.contains(e)&&/^\s*(?:[‹←«]\s*)?(?:back(?: to (?:home|all tools|tools))?|home|all tools)\s*$/i.test(e.textContent||'')).length;
      return {exportControls:document.querySelectorAll('[data-tg-download]').length,contextBlocked:ev.defaultPrevented,selection:getComputedStyle(document.body).userSelect,toolbar:visible(bar),oldBack,overflow:document.documentElement.scrollWidth>innerWidth+1};
    });
    if(!findings.contextBlocked||findings.selection!=='none'||!findings.toolbar||findings.oldBack)issues.push({slug:t.slug,...findings});
    if(findings.overflow)observations.push(t.slug);
    if(['image','pdf'].includes(t.category)&&!['ico-to-jpg','ico-to-webp'].includes(t.slug)&&!findings.exportControls)issues.push({slug:t.slug,error:'Missing file output action'});
   }catch(e){issues.push({slug:t.slug,error:String(e.message).slice(0,300)});}
  }
 }finally{await tab.close();}
}
await Promise.all(Array.from({length:3},inspectTool));await auditContext.close();
console.log('ALL-PAGE INTERACTION AUDIT: '+catalog.tools.length+' tool pages checked; overflow observations: '+JSON.stringify(observations));
assert.deepEqual(issues,[],'Tool page native interaction audit failures');
console.log('PASS all tool pages: context menu suppression, non-editable text selection, visible back control and redundant home links');


await p.goto(base+'/tools/resize-and-reduce-image.html');
const fixturePng=await p.evaluate(()=>{const c=document.createElement('canvas');c.width=320;c.height=240;const x=c.getContext('2d');x.fillStyle='#ddaa44';x.fillRect(0,0,320,240);return c.toDataURL('image/png').split(',')[1];});
await p.locator('#fileInput').setInputFiles({name:'sample.png',mimeType:'image/png',buffer:Buffer.from(fixturePng,'base64')});
await p.locator('#downloadBtn').waitFor({state:'visible'});
await p.waitForFunction(()=>!!document.querySelector('.tg-export-extra:not([hidden])'));
assert.equal(await p.locator('#downloadBtn').evaluate(e=>getComputedStyle(e).backgroundColor),'rgb(0, 221, 164)');
o=await save(p,'.tg-export-extra:not([hidden])');assert.equal(o.bytes[0],255);assert(o.name==='sample_optimized.jpg');
console.log('PASS Resize & Reduce actual JPEG download and visible action next to Apply');
await p.goto(base+'/tools/case-converter.html');
await p.locator('#text-input').fill('toolgi output test');await p.locator('button[onclick="selectCase(\'upper\')"]').click();await p.locator('button[onclick="convertCase() "]').count().then(async n=>{if(n)await p.locator('button[onclick="convertCase() "]').click();else await p.locator('button[onclick="convertCase()"]').click();});
o=await save(p,'.tg-export-extra');assert(o.bytes.toString().includes('TOOLGI OUTPUT TEST'));console.log('PASS text output download');
await p.goto(base+'/tools/simple-interest-calculator.html');await p.locator('#principal').fill('10000');await p.locator('#rate').fill('8');await p.locator('#time').fill('2');await p.locator('#calculateBtn').click();o=await save(p,'.tg-export-extra');assert(o.bytes.toString().includes('11,600'));console.log('PASS calculator report download');


const rasterFixtures=await p.evaluate(async()=>{const c=document.createElement('canvas');c.width=160;c.height=120;const x=c.getContext('2d');x.fillStyle='#ddaa44';x.fillRect(0,0,160,120);return Object.fromEntries(['jpeg','png','webp'].map(t=>[t,c.toDataURL('image/'+t).split(',')[1]]));});
const converterCases=[
 ['jpg-to-webp','jpeg','#file-input','#convert-btn','#download-btn','webp'],
 ['jpg-to-png','jpeg','#file-upload','#convert-btn','#download-btn','png'],
 ['png-to-jpg','png','#fileInput',null,'#downloadBtn','jpg'],
 ['png-to-webp','png','#file-input','#convert-btn','#download-btn','webp'],
 ['webp-to-jpg','webp','#fileInput',null,'#downloadBtn','jpg'],
 ['webp-to-png','webp','#fileInput',null,'#downloadBtn','png'],
 ['gif-to-jpg','gif','#file-input',null,'#download-btn','jpg']
];
const fixtureGIF=Buffer.from('R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7','base64');
for(const [slug,type,inputId,convertId,downloadId,ext] of converterCases){
 await p.setViewportSize({width:360,height:640});await p.goto(base+'/tools/'+slug+'.html');
 const bytes=type==='gif'?fixtureGIF:Buffer.from(rasterFixtures[type],'base64');
 await p.locator(inputId).setInputFiles({name:'fixture.'+(type==='jpeg'?'jpg':type),mimeType:'image/'+type,buffer:bytes});
 if(convertId){const btn=p.locator(convertId);await btn.waitFor({state:'visible'});await btn.click({timeout:15000});}
 const saveBtn=p.locator(downloadId);await saveBtn.waitFor({state:'visible',timeout:15000});await saveBtn.scrollIntoViewIfNeeded();
 assert(await saveBtn.evaluate(e=>{const r=e.getBoundingClientRect(),x=r.x+r.width/2,y=r.y+r.height/2;return r.width>0&&r.height>0&&x>=0&&x<innerWidth&&y>=0&&y<innerHeight&&e.contains(document.elementFromPoint(x,y));}),slug+' download is clipped or covered');
 o=await save(p,downloadId);assert(o.name.toLowerCase().endsWith('.'+ext),slug+' extension');
 if(ext==='jpg')assert(o.bytes[0]===255&&o.bytes[1]===216,slug+' JPEG signature');
 if(ext==='png')assert(o.bytes.subarray(0,8).equals(Buffer.from([137,80,78,71,13,10,26,10])),slug+' PNG signature');
 if(ext==='webp')assert(o.bytes.toString('ascii',0,4)==='RIFF'&&o.bytes.toString('ascii',8,12)==='WEBP',slug+' WebP signature');
 const dim=await p.evaluate(async b=>{const im=await createImageBitmap(new Blob([new Uint8Array(b)]));const r=[im.width,im.height];im.close();return r;},Array.from(o.bytes));assert.deepEqual(dim,type==='gif'?[1,1]:[160,120],slug+' output dimensions');
 console.log('PASS '+slug+' mobile conversion, reachable download, actual file signature and dimensions');
}

assert.deepEqual(errors,[],'Unexpected browser errors');console.log('BROWSER QA PASSED');
}finally{if(browser)await browser.close();await new Promise(r=>server.close(r));}
