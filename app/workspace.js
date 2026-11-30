'use strict';
(function(){
const path=location.pathname;
if(!/^\/tools\/[a-z0-9-]+\.html$/.test(path))return;
const back=document.querySelector('[data-tg-back]');
if(back){back.addEventListener('click',e=>{e.preventDefault();let target='/#view=all';try{const s=sessionStorage.getItem('tg-return');if(s&&/^\/(?:#[^<>\s]*)?$/.test(s))target=s;}catch{}try{const ref=new URL(document.referrer);if(ref.origin===location.origin&&ref.pathname==='/'){history.back();return;}}catch{}location.assign(target);});}
try{const t=JSON.parse(localStorage.getItem('tg-theme')||'"dark"');if(t==='light')document.body.classList.add('tg-light');}catch{}
const top=document.querySelector('.tg-topbar');
if(top){for(const el of Array.from(document.body.children)){if(el===top||el.matches('script,style,link,main,form,section'))continue;
 // Remove redundant website breadcrumb only when it consists solely of navigation, never tool inputs.
 if(el.matches('nav,header,div')&&!el.querySelector('input,button,select,textarea,canvas')&&el.textContent.trim().length<180&&el.querySelector('a[href="/"]')&&/\bHome\b/i.test(el.textContent)){el.hidden=true;break;}}}
document.querySelectorAll('button').forEach(b=>{if(!b.textContent.trim()&&!b.getAttribute('aria-label')&&b.title)b.setAttribute('aria-label',b.title);});
})();