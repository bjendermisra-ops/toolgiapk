import fs from 'node:fs/promises';
import assert from 'node:assert/strict';
import {PDFDocument,degrees,StandardFonts} from 'pdf-lib';
import JSZip from 'jszip';
import {execFileSync} from 'node:child_process';
const j=JSON.parse(await fs.readFile('dist/catalog.json','utf8'));
assert(j.tools.length>=80,'Unexpected loss of active tools');
const slugs=new Set(),urls=new Set();
for(const t of j.tools){assert(/^[a-z0-9-]+$/.test(t.slug));assert(!slugs.has(t.slug));slugs.add(t.slug);assert(t.url==='/tools/'+t.slug+'.html');assert(!urls.has(t.url));urls.add(t.url);const html=await fs.readFile('dist'+t.url,'utf8');assert(/<title>/i.test(html));assert(html.includes('href="/workspace.css"'),'Missing shared theme: '+t.slug);assert(html.includes('data-tg-back'),'Missing tool back: '+t.slug);assert(html.includes('src="/native-interaction.js"'),'Missing native interaction: '+t.slug);assert(html.includes('href="/native-interaction.css"'));assert(html.includes('src="/export-actions.js"'),'Missing export controls: '+t.slug);for(const m of html.matchAll(/<script\b[^>]*\bsrc=["']([^"']+)["']/gi)){assert(m[1].startsWith('/'),'Remote script: '+t.slug);await fs.access('dist'+m[1]);}}
for(const p of ['app.js','guard.js','pdf.js','pdf-render.js','documents.js','extras.js','compressor.js','resizer.js','workspace.js','interest.js','offline.js','native-interaction.js','export-actions.js','sw.js'])execFileSync(process.execPath,['--check','dist/'+p]);
const original=await PDFDocument.create();original.addPage([400,500]);original.addPage([500,600]);const font=await original.embedFont(StandardFonts.Helvetica);original.getPage(0).drawText('ToolGi QA',{x:10,y:20,font,size:12});const data=await original.save();const loaded=await PDFDocument.load(data);assert.equal(loaded.getPageCount(),2);const dest=await PDFDocument.create();for(const p of await dest.copyPages(loaded,[1,0]))dest.addPage(p);dest.getPage(0).setRotation(degrees(90));const round=await PDFDocument.load(await dest.save());assert.equal(round.getPageCount(),2);assert.equal(round.getPage(0).getRotation().angle,90);assert.equal(round.getPage(0).getWidth(),500);
const zip=new JSZip();zip.file('document.pdf',data);const zipped=await zip.generateAsync({type:'uint8array'});const opened=await JSZip.loadAsync(zipped);assert.deepEqual(await opened.file('document.pdf').async('uint8array'),data);
console.log('RELEASE CHECKS PASSED: '+j.tools.length+' catalog files, local script paths, 14 JS syntax checks, PDF create/copy/rotate and ZIP round trip. Browser and Android interaction tests still required.');
