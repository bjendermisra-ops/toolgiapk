const CACHE='toolgi-app-__VERSION__';
const CORE=['/appearance.js','/guide.css','/privacy.html','/terms.html','/support.html','/about.html','/export-actions.css','/export-actions.js','/native-interaction.css','/native-interaction.js','/','/app.css','/app.js','/catalog.json','/guard.js','/legacy.css','/workspace.js','/workspace.css','/offline.html','/offline.js','/offline-pack.json','/compressor.js','/resizer.js','/interest.js','/pdf.js','/assets/vendor/pdf-lib-1.17.1.js','/assets/fontawesome/css/all.min.css','/assets/fontawesome/webfonts/fa-solid-900.woff2','/assets/fontawesome/webfonts/fa-regular-400.woff2','/tools/image-compressor.html','/tools/image-resizer.html','/tools/simple-interest-calculator.html','/tools/jpg-to-pdf.html','/tools/merge-pdf.html','/tools/split-pdf.html','/tools/rotate-pdf.html','/tools/remove-pages-from-pdf.html'];
const valid=p=>typeof p==='string'&&p.startsWith('/')&&!p.startsWith('//')&&!p.includes('..')&&!/[?#\\]/.test(p);
async function net(r,ms=6500){const c=new AbortController(),t=setTimeout(()=>c.abort(),ms);try{return await fetch(r,{signal:c.signal,cache:'no-cache'});}finally{clearTimeout(t);}}
async function get(c,p,ms=18000){const hit=await c.match(p);if(hit)return hit;const res=await net(p,ms);if(!res.ok||res.type!=='basic')throw Error('Resource unavailable: '+p);await c.put(p,res.clone());return res;}
async function installRelease(){
  const cache=await caches.open(CACHE);
  await cache.addAll([...CORE,'/cosmic.svg']);
  const {hashes}=await (await cache.match('/offline-pack.json')).json();
  const names=(await caches.keys()).filter(name=>name.startsWith('toolgi-app-') && name!==CACHE);
  for(const name of names){
    const previous=await caches.open(name);
    const manifest=await previous.match('/offline-pack.json');
    const oldHashes=manifest ? (await manifest.json()).hashes : null;
    for(const request of await previous.keys()){
      const path=new URL(request.url).pathname;
      if(!hashes[path] || await cache.match(path))continue;
      const response=await previous.match(request);
      if(!response)continue;
      let digest=oldHashes?.[path];
      if(!digest){
        const bytes=await response.clone().arrayBuffer();
        const hash=await crypto.subtle.digest('SHA-256',bytes);
        digest=Array.from(new Uint8Array(hash),byte=>byte.toString(16).padStart(2,'0')).join('');
      }
      if(digest===hashes[path])await cache.put(path,response);
      else await get(cache,path);
    }
  }
}
self.addEventListener('install',event=>event.waitUntil(installRelease()));
self.addEventListener('activate',e=>e.waitUntil((async()=>{await Promise.all((await caches.keys()).filter(k=>k.startsWith('toolgi-app-')&&k!==CACHE).map(k=>caches.delete(k)));await self.clients.claim();})()));
self.addEventListener('fetch',e=>{const r=e.request,u=new URL(r.url);if(r.method!=='GET'||u.origin!==self.location.origin||(u.search && r.mode!=='navigate')||(!CORE.includes(u.pathname)&&!/^\/(?:tools\/|assets\/)/.test(u.pathname)&&!['/pdf-render.js','/documents.js','/extras.js','/cosmic.svg','/privacy.html'].includes(u.pathname)))return;
e.respondWith((async()=>{const c=await caches.open(CACHE);const key=u.search?u.pathname:r;const hit=await c.match(key);if(hit)return hit;try{const res=await net(r);if(res.ok&&res.type==='basic'){try{await c.put(key,res.clone());}catch{}}return res;}catch{if(r.mode==='navigate')return await c.match('/offline.html')||new Response('Open ToolGi when connected to download this tool.',{status:503});return new Response('Resource unavailable offline.',{status:503});}})());});
self.addEventListener('message',e=>{if(!e.data||!['pack-status','pack-download'].includes(e.data.type)||!e.ports[0])return;const port=e.ports[0];e.waitUntil((async()=>{try{const c=await caches.open(CACHE),manifest=await (await get(c,'/offline-pack.json')).json();const group=manifest.groups[e.data.group];if(!group||!Array.isArray(group.files)||group.files.some(p=>!valid(p)))throw Error('Unknown offline pack');const files=group.files;let done=0;for(const p of files){if(await c.match(p)){done++;continue;}if(e.data.type==='pack-download'){await get(c,p);done++;port.postMessage({type:'progress',done,total:files.length});}}port.postMessage({type:'done',done,total:files.length});}catch(err){port.postMessage({type:'error',message:String(err.message||err).slice(0,160)});}})());});