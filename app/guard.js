'use strict';
(function(){
 const MAX=100*1024*1024;
 document.addEventListener('change',e=>{const input=e.target;if(!(input instanceof HTMLInputElement)||input.type!=='file'||!input.files)return;let n=0;for(const f of input.files)n+=f.size;if(input.files.length>10||n>MAX){e.stopImmediatePropagation();input.value='';alert('Select up to 10 files and 100 MB total.');}},true);
 document.addEventListener('click',e=>{const a=e.target.closest?.('a[href]');if(!a||a.hasAttribute('download'))return;try{const u=new URL(a.href,location.href);if(u.protocol==='https:'&&u.origin!==location.origin||['http:','javascript:','file:','intent:'].includes(u.protocol)){e.preventDefault();e.stopImmediatePropagation();}}catch{e.preventDefault();}},true);
 if('serviceWorker'in navigator)navigator.serviceWorker.register('/sw.js').catch(()=>{});
})();