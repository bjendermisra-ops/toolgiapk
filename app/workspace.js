'use strict';
(function(){
// A result's explicit Copy action stays available without the browser long-press menu.
document.addEventListener('contextmenu', event => event.preventDefault(), true);
try{const t=JSON.parse(localStorage.getItem('tg-theme')||'"light"');if(t==='light')document.body.classList.add('tg-light');}catch{}
const path=location.pathname;
if(!/^\/tools\/[a-z0-9-]+\.html$/.test(path))return;
const back=document.querySelector('[data-tg-back]');
if(back){back.addEventListener('click',e=>{e.preventDefault();let target='/#view=all';try{const s=sessionStorage.getItem('tg-return');if(s&&/^\/(?:#[^<>\s]*)?$/.test(s))target=s;}catch{}try{const ref=new URL(document.referrer);if(ref.origin===location.origin&&ref.pathname==='/'){history.back();return;}}catch{}location.assign(target);});}

const top=document.querySelector('.tg-topbar');
if(top){
  // The original page may set body flex alignment/padding for a desktop navigation bar.
  document.body.classList.add('tg-clean');
  for(const el of document.querySelectorAll('nav,header,.breadcrumb,.breadcrumbs,.back-button')){
    if(el===top||top.contains(el)||el.contains(top)||el.querySelector('input,select,textarea,canvas'))continue;
    const label=(el.textContent||'').trim();
    const hasHome=el.matches('a[href="/"]')||!!el.querySelector('a[href="/"]');
    if(hasHome&&label.length<240&&/\b(?:back|home|all tools|toolgi)\b/i.test(label)){el.hidden=true;}
  }
}
if(top){for(const el of Array.from(document.body.children)){if(el===top||el.matches('script,style,link,main,form,section'))continue;
 // Remove redundant website breadcrumb only when it consists solely of navigation, never tool inputs.
 if(el.matches('nav,header,div')&&!el.querySelector('input,button,select,textarea,canvas')&&el.textContent.trim().length<180&&el.querySelector('a[href="/"]')&&/\b(?:Home|Back|All tools|ToolGi)\b/i.test(el.textContent)){el.hidden=true;}}}
document.querySelectorAll('button').forEach(b=>{if(!b.textContent.trim()&&!b.getAttribute('aria-label')&&b.title)b.setAttribute('aria-label',b.title);});
})();