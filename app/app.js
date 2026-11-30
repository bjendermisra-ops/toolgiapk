'use strict';
const $=s=>document.querySelector(s);
const cats={all:'All',image:'Image',pdf:'PDF',finance:'Finance',calculator:'Calculators',text:'Text',developer:'Developer'};
const symbols={image:'IMG',pdf:'PDF',finance:'₹',calculator:'∑',text:'Aa',developer:'</>'};
function read(key,fallback){try{return JSON.parse(localStorage.getItem(key))??fallback;}catch{return fallback;}}
function write(key,value){try{localStorage.setItem(key,JSON.stringify(value));}catch{}}
let saved=new Set(read('tg-saved',[])), recent=read('tg-recent',[]),tools=[],category='all',view='home';
if(read('tg-theme','dark')==='light')document.body.classList.add('light');
$('#theme').addEventListener('click',()=>{document.body.classList.toggle('light');write('tg-theme',document.body.classList.contains('light')?'light':'dark');});
function node(tag,cls,txt){const n=document.createElement(tag);if(cls)n.className=cls;if(txt!==undefined)n.textContent=txt;return n;}
function norm(s){return String(s).normalize('NFKD').toLowerCase().replace(/[^\p{L}\p{N}]+/gu,' ').trim();}
function render(){
 const tab=$('#tabs');tab.replaceChildren();for(const [k,v] of Object.entries(cats)){const b=node('button',category===k?'active':'',v);b.addEventListener('click',()=>{category=k;view='all';updateNav();render();});tab.append(b);}
 const q=norm($('#search').value).split(' ').filter(Boolean);let list=tools.filter(t=>(category==='all'||t.category===category)&&q.every(w=>norm(t.name+' '+t.aliases+' '+t.category).includes(w)));
 if(view==='saved')list=list.filter(t=>saved.has(t.slug));
 if(view==='recent')list=recent.map(id=>list.find(t=>t.slug===id)).filter(Boolean);
 const section=$('#listing');section.replaceChildren();const heading=node('div','section-title');heading.append(node('h2','',view==='saved'?'Saved tools':view==='recent'?'Recently used':q.length?'Search results':category==='all'?'All tools':cats[category]+' tools'),node('small','',list.length+' tools'));section.append(heading);
 if(!list.length){section.append(node('div','empty',view==='saved'?'Tap the heart on a tool to save it.':view==='recent'?'Your recently opened tools will appear here.':'No matching tools. Try a different keyword.'));return;}
 const grid=node('div','grid');
 for(const t of list){const box=node('article','tool'),a=node('a');a.href=t.url;a.append(node('span','symbol',symbols[t.category]||'T'),node('strong','',t.name),node('small','',cats[t.category]||'Tool'));a.addEventListener('click',()=>{recent=[t.slug,...recent.filter(x=>x!==t.slug)].slice(0,30);write('tg-recent',recent);});const f=node('button','favorite'+(saved.has(t.slug)?' on':''),saved.has(t.slug)?'♥':'♡');f.setAttribute('aria-label','Save '+t.name);f.addEventListener('click',()=>{saved.has(t.slug)?saved.delete(t.slug):saved.add(t.slug);write('tg-saved',[...saved]);render();});box.append(a,f);grid.append(box);}
 section.append(grid);
}
function updateNav(){document.querySelectorAll('[data-view]').forEach(b=>b.classList.toggle('selected',b.dataset.view===view));}
document.querySelectorAll('[data-view]').forEach(b=>b.addEventListener('click',()=>{view=b.dataset.view;category='all';$('#search').value='';updateNav();render();window.scrollTo({top:0,behavior:'smooth'});}));
$('#search').addEventListener('input',()=>{view='all';category='all';updateNav();render();});
(async()=>{try{const r=await fetch('/catalog.json',{cache:'no-cache'});if(!r.ok)throw Error();const j=await r.json();tools=j.tools.filter(t=>typeof t.url==='string'&&/^\/tools\/[a-z0-9-]+\.html$/.test(t.url));$('#status').textContent=tools.length+' tools available · Android test release';render();}catch{$('#status').textContent='Tool catalog unavailable. Reconnect and reopen.';}if('serviceWorker'in navigator)navigator.serviceWorker.register('/sw.js').catch(()=>{});})();
