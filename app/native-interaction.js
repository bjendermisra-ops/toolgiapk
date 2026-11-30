'use strict';
(function(){
  const root=document.documentElement;
  root.classList.add('tg-app-interaction');
  if(/^\/tools\/[a-z0-9-]+\.html$/.test(location.pathname))root.classList.add('tg-tool-screen');
  const editable=e=>e instanceof Element&&!!e.closest('input:not([type=file]):not([type=button]):not([type=submit]):not([type=range]):not([type=checkbox]):not([type=radio]),textarea,[contenteditable="true"]');
  document.addEventListener('contextmenu',e=>e.preventDefault(),true);
  document.addEventListener('dragstart',e=>{if(e.target instanceof Element&&e.target.closest('img,a')&&!e.target.closest('[draggable="true"]'))e.preventDefault();},true);
  // Do not block typing, caret movement, keyboard shortcuts or explicit copy buttons.
  function normalize(){
    if(!document.body)return;
    const tool=/^\/tools\/[a-z0-9-]+\.html$/.test(location.pathname);
    if(tool){
      const bar=document.querySelector('.tg-topbar,.appbar');
      if(bar){
        for(const el of document.querySelectorAll('nav,header,.breadcrumb,.breadcrumbs,.back-button,[aria-label="breadcrumb"]')){
          if(el===bar||bar.contains(el)||el.contains(bar)||el.querySelector('input,textarea,select,canvas,button[data-action]'))continue;
          const text=(el.textContent||'').trim();
          if(text.length<180&&/\b(?:back|home|all tools|toolgi|imgflow|tinywow|toolverse)\b/i.test(text)&& (el.matches('a[href="/"],.breadcrumb,.breadcrumbs,[aria-label="breadcrumb"]')||el.querySelector('a[href="/"]')))el.hidden=true;
        }
      }
      // Only hide informational website chrome, not any functional footer.
      for(const el of document.querySelectorAll('footer')){
        if(el.querySelector('button,input,select,textarea,canvas,[contenteditable],a[download]'))continue;
        const t=el.textContent||'';
        if(/\b(?:copyright|all rights reserved|privacy policy|terms of service|client.side|in your browser|toolgi|imgflow|tinywow|toolverse)\b/i.test(t))el.hidden=true;
      }
      // Remove standalone website breadcrumbs without hiding related tool controls.
      for(const el of document.querySelectorAll('a[href="/"]')){
        if(bar?.contains(el)||el.hasAttribute('download'))continue;
        if(/^\s*(?:[‹←«]\s*)?(?:back(?: to (?:home|all tools|tools))?|home|all tools)\s*$/i.test(el.textContent||''))el.hidden=true;
      }
      for(const el of document.querySelectorAll('img:not([draggable="true"])'))el.draggable=false;
      // Change static help text only, not code, values, generated output, or tool logic.
      const walker=document.createTreeWalker(document.body,NodeFilter.SHOW_TEXT);
      let n;
      while((n=walker.nextNode())){
        const p=n.parentElement;
        if(!p||p.closest('script,style,pre,code,textarea,input,select,option,output,[contenteditable],svg,[id*="result" i],[id*="output" i],[id*="preview" i]'))continue;
        if(!p.closest('p,small,footer,label,span,li,h1,h2,h3,h4'))continue;
        let v=n.nodeValue;
        v=v.replace(/\b(?:directly |entirely |locally )?in (?:your|the|this) browser\b/gi,'on your device')
          .replace(/\b100%\s*client[- ]side\b/gi,'On-device processing')
          .replace(/\bclient[- ]side processing\b/gi,'On-device processing')
          .replace(/\bthis website\b/gi,'ToolGi')
          .replace(/\bweb[- ]based tool\b/gi,'tool');
        if(v!==n.nodeValue)n.nodeValue=v;
      }
    }
    // Same-origin navigation stays in the app; new windows are never spawned.
    for(const a of document.querySelectorAll('a[target="_blank"]')){
      a.removeAttribute('target');
      a.setAttribute('rel','noopener noreferrer');
    }
    root.dataset.tgInteraction='ready';
  }
  if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',normalize,{once:true});
  else normalize();
})();