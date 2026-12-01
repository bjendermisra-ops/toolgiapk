import fs from 'node:fs/promises';
import path from 'node:path';
import crypto from 'node:crypto';
import {execFileSync} from 'node:child_process';
const cfg=JSON.parse(await fs.readFile('catalog.json','utf8'));
const out='dist';
await fs.rm(out,{recursive:true,force:true});
await fs.mkdir(out+'/tools',{recursive:true});
await fs.mkdir(out+'/assets/vendor',{recursive:true});
await fs.cp('app',out,{recursive:true});
await fs.cp('node_modules/@fortawesome/fontawesome-free/css',out+'/assets/fontawesome/css',{recursive:true});
await fs.cp('node_modules/@fortawesome/fontawesome-free/webfonts',out+'/assets/fontawesome/webfonts',{recursive:true});
await fs.copyFile('node_modules/pdf-lib/dist/pdf-lib.min.js',out+'/assets/vendor/pdf-lib-1.17.1.js');
await fs.copyFile('node_modules/chart.js/dist/chart.umd.js',out+'/assets/vendor/chart-4.4.8.js');
await fs.copyFile('node_modules/jspdf/dist/jspdf.umd.min.js',out+'/assets/vendor/jspdf-4.2.1.js');
await fs.copyFile('node_modules/html2canvas/dist/html2canvas.min.js',out+'/assets/vendor/html2canvas-1.4.1.js');
await fs.mkdir(out+'/assets/pdfjs',{recursive:true});
await fs.copyFile('node_modules/pdfjs-dist/legacy/build/pdf.mjs',out+'/assets/pdfjs/pdf.mjs');
await fs.copyFile('node_modules/pdfjs-dist/legacy/build/pdf.worker.mjs',out+'/assets/pdfjs/pdf.worker.mjs');
for(const dir of ['cmaps','standard_fonts','wasm','iccs']){try{await fs.cp('node_modules/pdfjs-dist/'+dir,out+'/assets/pdfjs/'+dir,{recursive:true});}catch(e){if(e.code!=='ENOENT')throw e;}}
await fs.copyFile('node_modules/jszip/dist/jszip.min.js',out+'/assets/vendor/jszip-3.10.1.js');
await fs.mkdir(out+'/assets/ocr/lang',{recursive:true});
await fs.mkdir(out+'/assets/ocr/core',{recursive:true});
await fs.copyFile('node_modules/tesseract.js/dist/tesseract.min.js',out+'/assets/ocr/tesseract.min.js');
await fs.copyFile('node_modules/tesseract.js/dist/worker.min.js',out+'/assets/ocr/worker.min.js');
for(const f of await fs.readdir('node_modules/tesseract.js-core')){if(/\.wasm(?:\.js)?$/.test(f))await fs.copyFile('node_modules/tesseract.js-core/'+f,out+'/assets/ocr/core/'+f);}
for(const lang of ['eng','hin','mar'])await fs.copyFile('node_modules/@tesseract.js-data/'+lang+'/4.0.0/'+lang+'.traineddata.gz',out+'/assets/ocr/lang/'+lang+'.traineddata.gz');
await fs.writeFile(out+'/assets/tailwind-shim.js','window.tailwind={config:{}};');
const fallback=['jpg-to-pdf','png-to-pdf','webp-to-pdf','merge-pdf','split-pdf','rotate-pdf','remove-pages-from-pdf','add-page-numbers-to-pdf','organize-pdf'];
const bySource=new Map(cfg.tools.map(t=>[t.source.toLowerCase(),t.slug]));
const pending=new Map();
function cleanError(e){return String(e?.message||e).slice(0,180);}
async function getSource(t){
 if(!/^[a-z0-9_.&-]+\.html$/i.test(t.source))throw Error('Invalid source filename');
 const s=await fs.readFile('source/'+t.source,'utf8');
 if(s.length>500000)throw Error('Source exceeds size budget');return s;
}
async function vendor(raw){
 let u=new URL(raw.startsWith('//')?'https:'+raw:raw);
 if(u.protocol!=='https:'||u.username||u.password||u.search||u.hash)throw Error('Unapproved script URL');
 const v=u.href.toLowerCase();
 if(u.hostname==='cdn.tailwindcss.com')return '/assets/tailwind-shim.js';
 if(u.hostname==='html2canvas.hertzen.com'&&u.pathname==='/dist/html2canvas.min.js')return '/assets/vendor/html2canvas-1.4.1.js';
 if(/pdf-lib/.test(v))return '/assets/vendor/pdf-lib-1.17.1.js';
 if(/chart\.js|chartjs/.test(v)&&!v.includes('plugin'))return '/assets/vendor/chart-4.4.8.js';
 if(/jspdf/.test(v)&&!v.includes('autotable'))return '/assets/vendor/jspdf-4.2.1.js';
 if(/pdf\.js|pdfjs|pdf\.worker/.test(v))throw Error('Legacy PDF renderer requires upgrade');
 if(!['cdnjs.cloudflare.com','cdn.jsdelivr.net','unpkg.com','code.jquery.com'].includes(u.hostname))throw Error('Unapproved dependency host');
 if(!/\d+\.\d+\.\d+/.test(u.pathname)||!/\.(js|mjs)$/i.test(u.pathname))throw Error('Dependency version not pinned');
 if(pending.has(u.href))return pending.get(u.href);
 const p=(async()=>{const r=await fetch(u.href,{signal:AbortSignal.timeout(18000),redirect:'error'});if(!r.ok)throw Error('Dependency download failed: '+r.status);
 const bytes=new Uint8Array(await r.arrayBuffer());if(!bytes.length||bytes.length>8*1024*1024)throw Error('Dependency exceeds size budget');
 const name=crypto.createHash('sha256').update(bytes).digest('hex').slice(0,24)+'.js';
 await fs.writeFile(out+'/assets/vendor/'+name,bytes);return '/assets/vendor/'+name;})();
 pending.set(u.href,p);return p;
}
function esc(s){return String(s).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));}
function corePdf(t){
 const photo=['jpg-to-pdf','png-to-pdf','webp-to-pdf'].includes(t.slug);
 const merge=t.slug==='merge-pdf';
 const numbers=t.slug==='add-page-numbers-to-pdf';
 const rotate=t.slug==='rotate-pdf';
 let hint=photo?'Select JPG, PNG or WebP images. Images become pages in selection order.':merge?'Select two or more PDF files. They will be merged in selection order.':numbers?'Page numbers are added at the bottom center.':rotate?'Rotate every page by the selected angle.':'Enter page numbers or ranges, such as 1-3,5. For Organize PDF, enter the desired page order.';
 return '<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover"><title>'+esc(t.name)+' · ToolGi</title><link rel="stylesheet" href="/app.css"><script defer src="/assets/vendor/pdf-lib-1.17.1.js"></script><script defer src="/pdf.js"></script></head><body data-pdf-kind="'+t.slug+'"><header class="appbar"><a href="/" aria-label="Back to tools">‹ ToolGi</a><strong>'+esc(t.name)+'</strong></header><main class="tool-workspace"><h1>'+esc(t.name)+'</h1><p class="muted">'+esc(hint)+'</p><label class="file-box">Select '+(photo?'images':'PDF files')+'<input id="files" type="file" '+(photo?'accept="image/jpeg,image/png,image/webp" multiple':('accept="application/pdf,.pdf" '+(merge?'multiple':'')))+'></label><div id="selection" class="muted"></div>'+(!photo&&!merge&&!numbers&&!rotate?'<label>Pages<input id="pages" placeholder="1-3,5" autocomplete="off" maxlength="400"></label>':'')+(rotate?'<label>Rotation<select id="angle"><option value="90">90°</option><option value="180">180°</option><option value="270">270°</option></select></label>':'')+'<button id="run" class="primary">Create PDF</button><button id="save" class="secondary" hidden>Download PDF</button><p id="status" role="status" class="muted"></p><small>Local processing. File limits: 30 MB total, 10 files, 300 pages. Encrypted or unsupported PDFs are rejected. This is not a PDF malware scanner.</small></main></body></html>';
}
const renderTools=new Set(['pdf-to-jpg','pdf-to-png','pdf-to-webp','pdf-to-text','pdf-compressor','sign-pdf','pdf-to-zip']);
function renderPdf(t){
 const k=t.slug,sign=k==='sign-pdf',compress=k==='pdf-compressor',text=k==='pdf-to-text',zip=k==='pdf-to-zip';
 const description=sign?'Draw your signature and add it to the selected page. This is a visible signature, not a certified digital signature.':compress?'Create a smaller image-based PDF. Searchable text, links and interactive forms will be lost. Only use this on a copy.':text?'Extract existing selectable text. Scanned documents require OCR.':zip?'Package the original PDF in a ZIP archive.': 'Render pages as images. Multiple pages are saved in one ZIP file.';
 return '<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>'+esc(t.name)+' · ToolGi</title><link rel="stylesheet" href="/app.css"><script defer src="/assets/vendor/pdf-lib-1.17.1.js"></script><script defer src="/assets/vendor/jszip-3.10.1.js"></script><script type="module" src="/pdf-render.js"></script></head><body data-kind="'+k+'"><header class="appbar"><a href="/">‹ ToolGi</a><strong>'+esc(t.name)+'</strong></header><main class="tool-workspace"><h1>'+esc(t.name)+'</h1><p class="muted">'+esc(description)+'</p><label class="file-box">Select PDF<input id="input" type="file" accept="application/pdf,.pdf"></label>'+ (sign?'<label>Page number<input id="page" type="number" min="1" value="1"></label><label>Draw signature</label><canvas id="signature" width="600" height="240" style="width:100%;height:140px;background:white;border:1px solid #8999ac;border-radius:8px;touch-action:none"></canvas><button id="clear" class="secondary">Clear signature</button>':!text&&!zip?'<label>Quality<select id="quality"><option value="0.7">Standard</option><option value="0.5">Small file</option><option value="0.9">High quality</option></select></label>':'')+'<button class="primary" id="run">Process PDF</button><button class="secondary" id="save" hidden>Download result</button><p role="status" id="status" class="muted"></p><small>On-device processing. Maximum 25 MB, 30 rendered pages, 50 MB output. Password-protected PDFs are not supported.</small></main></body></html>';
}

const documentTools=new Set(['image-to-text','ocr-pdf','pdf-to-word','pdf-to-excel','pdf-to-csv','pdf-to-json','pdf-to-xml','pdf-to-html','word-to-pdf','excel-to-pdf']);
function documentPage(t){
 const k=t.slug,ocr=k==='image-to-text'||k==='ocr-pdf',office=k==='word-to-pdf'||k==='excel-to-pdf';
 const accept=k==='image-to-text'?'image/jpeg,image/png,image/webp':k==='word-to-pdf'?'.docx,application/vnd.openxmlformats-officedocument.wordprocessingml.document':k==='excel-to-pdf'?'.xlsx,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet':'application/pdf,.pdf';
 const hint=ocr?'On-device OCR. Choose the document language. Accuracy depends on image quality. Scanned PDF OCR exports text, not a searchable PDF.':office?'Extract document or spreadsheet text and create a readable PDF. Original fonts, images, charts and exact layout are not preserved. DOCX/XLSX only.':'Extract selectable text from the PDF. Original layout and tables are not reconstructed; scanned pages require OCR.';
 return '<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>'+esc(t.name)+' · ToolGi</title><link rel="stylesheet" href="/app.css"><script defer src="/assets/vendor/pdf-lib-1.17.1.js"></script><script defer src="/assets/vendor/jszip-3.10.1.js"></script>'+(ocr?'<script defer src="/assets/ocr/tesseract.min.js"></script>':'')+'<script type="module" src="/documents.js"></script></head><body data-kind="'+k+'"><header class="appbar"><a href="/">‹ ToolGi</a><strong>'+esc(t.name)+'</strong></header><main class="tool-workspace"><h1>'+esc(t.name)+'</h1><p class="muted">'+esc(hint)+'</p><label class="file-box">Select file<input type="file" id="input" accept="'+accept+'"></label>'+(ocr?'<label>Language<select id="lang"><option value="eng">English</option><option value="hin">Hindi</option><option value="mar">Marathi</option></select></label>':'')+'<button class="primary" id="run">Convert</button><button id="save" class="secondary" hidden>Download result</button><p id="status" role="status" class="muted"></p><small>Processing stays on your device. Maximum 15 MB input, 10 OCR pages or 30 text pages. First OCR use requires downloading its local model files.</small></main></body></html>';
}

const safeImageTools=new Set(['remove-solid-background','image-upscaler','png-metadata-viewer','svg-to-png','add-watermark-to-pdf','resave-pdf']);
function safeImagePage(t){
 const k=t.slug,svg=k==='svg-to-png',meta=k==='png-metadata-viewer',pdf=k==='add-watermark-to-pdf'||k==='resave-pdf',bg=k==='remove-solid-background',water=k==='add-watermark-to-pdf';
 const desc=svg?'Convert a static, self-contained SVG. Embedded scripts, external resources, animation, stylesheets and unsupported complex features are rejected.':meta?'Inspect PNG dimensions, bit depth, color type and chunk types. Metadata is not executed or expanded.':bg?'Tap a background color to remove connected areas. Best for solid-color backgrounds; not AI portrait segmentation.':water?'Add visible text watermark to every page. English/Latin text only.':pdf?'Re-save a readable PDF. Severely corrupted or encrypted files cannot be recovered.':'Enlarge a photo using high-quality interpolation. This is not AI enhancement and cannot recover lost detail.';
 return '<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>'+esc(t.name)+' · ToolGi</title><link rel="stylesheet" href="/app.css"><script defer src="/assets/vendor/pdf-lib-1.17.1.js"></script><script defer src="/extras.js"></script></head><body data-kind="'+k+'"><header class="appbar"><a href="/">‹ ToolGi</a><strong>'+esc(t.name)+'</strong></header><main class="tool-workspace"><h1>'+esc(t.name)+'</h1><p class="muted">'+esc(desc)+'</p><label class="file-box">Select file<input id="input" type="file" accept="'+(pdf?'application/pdf,.pdf':svg?'image/svg+xml,.svg':meta?'image/png':'image/jpeg,image/png,image/webp')+'"></label>'+(bg?'<canvas id="preview" style="display:block;max-width:100%;max-height:280px;touch-action:manipulation;border:1px solid #52637e"></canvas><label>Tolerance<input id="tolerance" type="range" min="0" max="150" value="45"></label>':k==='image-upscaler'?'<label>Scale<select id="scale"><option value="2">2×</option><option value="1.5">1.5×</option><option value="3">3×</option></select></label>':water?'<label>Watermark text<input id="watermark" maxlength="80" placeholder="CONFIDENTIAL"></label>':'')+'<button id="run" class="primary">Process</button><button id="save" class="secondary" hidden>Download result</button><p id="status" role="status" class="muted"></p><pre id="report" style="white-space:pre-wrap;overflow-wrap:anywhere"></pre></main></body></html>';
}

function applyWorkspace(t,html){
 const legacy=html.includes('href="/legacy.css"');
 html=html.replace(/<body\b([^>]*)>/i,(all,attrs)=>{const classes='tg-tool '+(legacy?'tg-legacy':'tg-modern');if(/\bclass\s*=\s*["']/i.test(attrs))attrs=attrs.replace(/(\bclass\s*=\s*["'])([^"']*)/i,'$1$2 '+classes);else attrs+=' class="'+classes+'"';return '<body'+attrs+'>';});
 html=html.replace(/(<(?:header|div)\b[^>]*class=["'](?:appbar|tg-topbar)["'][^>]*>\s*)<a\b[^>]*>[\s\S]*?<\/a>/i,'$1<a data-tg-back href="/#view=all" aria-label="Back to previous tool list"><svg aria-hidden="true" width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m15 18-6-6 6-6"/></svg>Back</a>');
 return html.replace(/<\/head\s*>/i,'<link rel="stylesheet" href="/workspace.css"><script defer src="/workspace.js"></script></head>');
}

function stripTags(html){
 return html.replace(/<meta\b[^>]*(?:http-equiv\s*=\s*["']?refresh|name\s*=\s*["']?robots)[^>]*>/gi,'')
 .replace(/<link\b[^>]*rel\s*=\s*["']?canonical[^>]*>/gi,'')
 .replace(/<script\b[^>]*\bsrc\s*=\s*["'][^"']*(?:googletagmanager|googlesyndication|ezoic|ezojs|gatekeeperconsent)[^"']*["'][^>]*>\s*<\/script>/gi,'')
 .replace(/<iframe\b[\s\S]*?<\/iframe\s*>/gi,'')
 .replace(/<base\b[^>]*>/gi,'');
}
async function convert(t,html){
 // Several original static pages have a PHP include and a closing body but no opening body.
 if(['view.html','svg-to-png.html'].includes(t.source))throw Error('Untrusted metadata or SVG rendering needs review');
 html=html.replace(/<\?php\s+include\s+['"]includes\/(?:navbar|footer)\.html['"]\s*;\s*\?>/gi,'');
 if(/<\?php/i.test(html))throw Error('Unreviewed PHP source');
 if(!/<body[\s>]/i.test(html)&&/<\/head\s*>/i.test(html)&&/<\/body\s*>/i.test(html))html=html.replace(/<\/head\s*>/i,'</head><body>');
 if(!/<html[\s>]/i.test(html)||!/<body[\s>]/i.test(html))throw Error('Not a complete HTML document');
 if(/(?:api[_-]?key|authorization)\s*[:=]\s*["'][^"']{12,}|AIza[0-9A-Za-z_-]{35}|sk_live_[0-9a-z]+|BEGIN PRIVATE KEY/i.test(html))throw Error('Potential embedded credentials');
 if(/(?:googlesyndication|gatekeeperconsent|ezoicanalytics|googletagmanager|ezojs|adsbygoogle)/i.test(html))throw Error('Legacy tracking code requires review');
 if(/(?:https?:\/\/[^"' \t\n]*(?:pdf\.js|pdfjs|pdf\.worker))/i.test(html))throw Error('Legacy PDF renderer requires upgrade');
 html=stripTags(html);
 if(['text-to-pdf','csv-to-pdf','json-to-pdf','xml-to-pdf'].includes(t.slug)){
   const old=/function download\(data, filename, type\)\s*\{[\s\S]*?window\.URL\.revokeObjectURL\(url\);\s*\}/;
   if(!old.test(html))throw Error('PDF export adapter missing');
   html=html.replace(old,'function download(data, filename, type) { if(typeof window.ToolGiPreparedPDF!=="function")throw Error("Export controls unavailable"); window.ToolGiPreparedPDF(new Blob([data],{type:type})); }').replace('Conversion complete! PDF downloaded.','Conversion complete! Tap Download PDF.');
 }

 // Discard old website credits. Keep functional footers such as the NPV interpretation.
 html=html.replace(/<footer\b[^>]*>[\s\S]*?<\/footer>/gi,footer=>
   /(?:©|&copy;)\s*20\d{2}/i.test(footer) && !/<(?:button|input|select|textarea|a)\b/i.test(footer) ? '' : footer);

 html=html.replace(/<nav\b[^>]*>[\s\S]*?<\/nav\s*>/gi,m=>/Back\s+to\s+(?:Home|All\s+Tools)|ImgFlow/i.test(m)&&!/<(?:input|select|textarea|canvas)\b/i.test(m)?'':m);
 html=html.replace(/>\s*(?:ImgFlow|TinyWow|Toolverse)\s*</gi,'>ToolGi<');

 const tags=[...html.matchAll(/<script\b[^>]*\bsrc\s*=\s*(["'])(.*?)\1[^>]*>\s*<\/script>/gis)];
 for(const m of tags){const raw=m[2];if(!/^https?:\/\/|^\/\//i.test(raw))throw Error('Unreviewed local script reference');const local=await vendor(raw);html=html.replace(m[0],'<script src="'+local+'"></script>');}
 // Keep legacy inline styling; all externally hosted styles are replaced with local assets.
 html=html.replace(/<link\b[^>]*\bhref\s*=\s*["'](?:https?:\/\/|\/\/)[^"']+["'][^>]*>/gi,'');
 html=html.replace(/<title\b[^>]*>[\s\S]*?<\/title>/i,'<title>'+esc(t.name)+' · ToolGi</title>');
 html=html.replace(/<a\b([^>]*?)\bhref\s*=\s*(["'])(.*?)\2([^>]*?)>/gis,(all,a,q,url,b)=>{
 if(url.startsWith('#')||url.startsWith('blob:')||url.startsWith('data:'))return all;
 let next='/';let base=url.replace(/[?#].*$/,'').split('/').pop()?.toLowerCase();
 if(base&&bySource.has(base))next='/tools/'+bySource.get(base)+'.html';
 return '<a'+a+'href="'+next+'"'+b+'>';
 });
 const head='<link rel="stylesheet" href="/assets/tailwind.css"><link rel="stylesheet" href="/assets/fontawesome/css/all.min.css"><link rel="stylesheet" href="/legacy.css"><script src="/guard.js"></script>';
 html=html.replace(/<\/head\s*>/i,head+'</head>');
 html=html.replace(/<body\b[^>]*>/i,m=>m+'<div class="tg-topbar"><a href="/">‹ All tools</a><span>'+esc(t.name)+'</span></div>');
 if(/<script\b[^>]*\bsrc\s*=\s*["'](?:https?:\/\/|\/\/)/i.test(html))throw Error('External script remained');
 return html;
}
const active=[],unavailable=[...cfg.withheld];
let cursor=0;
async function worker(){
 while(cursor<cfg.tools.length){const t=cfg.tools[cursor++];try{
 let html;
 if(t.slug==='simple-interest-calculator'){html=await fs.readFile('app/interest.html','utf8');} else if(t.slug==='image-resizer'){html=await fs.readFile('app/resizer.html','utf8');} else if(t.slug==='image-compressor'){html=await fs.readFile('app/compressor.html','utf8');} else if(safeImageTools.has(t.slug)){html=safeImagePage(t);} else if(documentTools.has(t.slug)){html=documentPage(t);} else if(renderTools.has(t.slug)){html=renderPdf(t);} else if(fallback.includes(t.slug)){html=corePdf(t);}
 else{html=await convert(t,await getSource(t));}
 if(t.slug==='yearly-expense-forecaster')html=html.replace(/<\/head\s*>/i,'<script defer src="/assets/vendor/pdf-lib-1.17.1.js"></script></head>');
 html=applyWorkspace(t,html).replace(/<\/head\s*>/i,'<link rel="stylesheet" href="/native-interaction.css"><script defer src="/native-interaction.js"></script></head>');
 html=html.replace(/<\/head\s*>/i,'<link rel="stylesheet" href="/export-actions.css"><script defer src="/export-actions.js"></script></head>');
 await fs.writeFile(out+'/tools/'+t.slug+'.html',html);
 active.push({...t,url:'/tools/'+t.slug+'.html',implementation:['image-compressor','image-resizer'].includes(t.slug)?'local-image-engine':safeImageTools.has(t.slug)?'local-safe-utility':documentTools.has(t.slug)?'local-document-engine':renderTools.has(t.slug)?'local-pdf-renderer':fallback.includes(t.slug)?'local-pdf-engine':'adapted-source'});
 }catch(e){unavailable.push({source:t.source,name:t.name,reason:cleanError(e)});}
 }
}
await Promise.all(Array.from({length:5},worker));
active.sort((a,b)=>cfg.tools.findIndex(x=>x.slug===a.slug)-cfg.tools.findIndex(x=>x.slug===b.slug));
if(active.length<8)throw Error('Too few available tools; refusing to deploy an empty catalog');
await fs.writeFile(out+'/catalog.json',JSON.stringify({release:'test',sourceCommit:cfg.sourceCommit,tools:active,unavailable},null,2));
await fs.writeFile(out+'/assets/tailwind-input.css','@tailwind base;\n@tailwind components;\n@tailwind utilities;\n');
execFileSync(process.execPath,['node_modules/tailwindcss/lib/cli.js','-i',out+'/assets/tailwind-input.css','-o',out+'/assets/tailwind.css','--content',out+'/tools/*.html','--minify'],{stdio:'inherit'});
await fs.rm(out+'/assets/tailwind-input.css');

for(const name of ['index.html','offline.html','privacy.html']){const p=out+'/'+name;const s=await fs.readFile(p,'utf8');await fs.writeFile(p,s.replace(/<\/head\s*>/i,'<link rel="stylesheet" href="/native-interaction.css"><script defer src="/native-interaction.js"></script></head>'));}
// Resolve appearance before first paint on catalog, tools and information pages.
for(const dir of [out,out+'/tools']){
 for(const file of await fs.readdir(dir)){
  if(!file.endsWith('.html'))continue;
  const path=dir+'/'+file;
  const html=await fs.readFile(path,'utf8');
  await fs.writeFile(path,html.replace(/<head(\s[^>]*)?>/i,'$&<script src="/appearance.js"></script>'));
 }
}
const groups={};const quick=['image-compressor','image-resizer','simple-interest-calculator','jpg-to-pdf','merge-pdf','split-pdf','rotate-pdf','remove-pages-from-pdf'];
const listFiles=async dir=>{const results=[];for(const ent of await fs.readdir(out+dir,{withFileTypes:true})){const p=dir+'/'+ent.name;if(ent.isDirectory())results.push(...await listFiles(p));else results.push(p);}return results;};
async function pack(id,name,description,files){files=[...new Set(files)];let bytes=0;for(const p of files)bytes+=(await fs.stat(out+p)).size;groups[id]={name,description,files,bytes};}
const common=['/appearance.js','/export-actions.css','/export-actions.js','/native-interaction.css','/native-interaction.js','/app.css','/workspace.css','/workspace.js','/legacy.css','/guard.js','/assets/tailwind.css','/assets/fontawesome/css/all.min.css','/assets/fontawesome/webfonts/fa-solid-900.woff2','/assets/fontawesome/webfonts/fa-regular-400.woff2'];
const localImage=active.filter(t=>t.category==='image'&&t.implementation!=='local-document-engine');
const localPdf=active.filter(t=>t.category==='pdf'&&t.implementation!=='local-document-engine');
const other=active.filter(t=>!['image','pdf'].includes(t.category));
async function resources(ts){const files=[...common];for(const t of ts){files.push(t.url);const s=await fs.readFile(out+t.url,'utf8');for(const m of s.matchAll(/<(?:script|link)\b[^>]*(?:src|href)=["'](\/[^"']+)["']/gi)){if(!m[1].startsWith('//'))files.push(m[1]);}}return files;}
await pack('image','Image tools','Image utilities and their shared libraries. Some legacy tools may require assets not included in this pack.',await resources(localImage));
await pack('pdf','PDF tools','PDF tools, renderer and local document assets. Does not include OCR.',[...await resources(localPdf),...await listFiles('/assets/pdfjs')]);
await pack('calculators','Finance, text and developer tools','Calculators and text utilities. No account needed.',await resources(other));
const docs=active.filter(t=>t.implementation==='local-document-engine');
for(const [lang,label] of [['eng','English'],['hin','Hindi'],['mar','Marathi']])await pack('ocr-'+lang,'OCR & documents · '+label,'Local OCR and document conversion. Download on Wi-Fi if possible.',[...await resources(docs),...await listFiles('/assets/pdfjs'),...await listFiles('/assets/ocr/core'),'/assets/ocr/worker.min.js','/assets/ocr/tesseract.min.js','/assets/ocr/lang/'+lang+'.traineddata.gz']);
// Fingerprint generated files so installed packs can survive a release update.
const hashes={};
for(const file of (await listFiles('')).sort()){
  if(file==='/sw.js')continue;
  hashes[file]=crypto.createHash('sha256').update(await fs.readFile(out+file)).digest('hex');
}
hashes['/']=hashes['/index.html'];
const manifest=JSON.stringify({groups,hashes});
await fs.writeFile(out+'/offline-pack.json',manifest);
const version=crypto.createHash('sha256').update(manifest).update(await fs.readFile('app/sw.js')).digest('hex').slice(0,16);
const sw=await fs.readFile(out+'/sw.js','utf8');await fs.writeFile(out+'/sw.js',sw.replace('__VERSION__',version));
console.log('ToolGi test catalog:',active.length,'available,',unavailable.length,'withheld. Source snapshot:',cfg.sourceCommit);
