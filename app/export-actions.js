'use strict';
(function(){
const slug=location.pathname.split('/').pop()?.replace(/\.html$/,'');
const $=s=>document.querySelector(s);
const visible=e=>!!e&&e.getClientRects().length>0&&getComputedStyle(e).visibility!=='hidden';
const value=e=>e?('value'in e&&['INPUT','TEXTAREA','SELECT'].includes(e.tagName)?e.value:e.innerText||e.textContent||'').trim():'';
const clean=s=>String(s||'').trim();
const title=()=>document.title.split(' · ')[0]||'ToolGi';
async function saveBlob(blob,name){
 if(!(blob instanceof Blob)||!blob.size||blob.size>50*1024*1024)throw Error('Empty output or file exceeds 50 MB.');
 if(typeof window.ToolGiSave==='function'){await window.ToolGiSave(blob,name);return;}
 const url=URL.createObjectURL(blob),a=document.createElement('a');a.href=url;a.download=name;document.body.appendChild(a);a.click();a.remove();setTimeout(()=>URL.revokeObjectURL(url),30000);
}
function button(text,anchor,fn,{inside=false,hidden=false}={}){
 if(!anchor)return null;
 const b=document.createElement('button');b.type='button';b.className='tg-export-extra';b.dataset.tgDownload='true';b.textContent=text;b.hidden=hidden;
 const status=document.createElement('p');status.className='tg-export-status';status.setAttribute('role','status');status.hidden=true;
 if(inside)anchor.append(b,status);else anchor.after(b,status);
 b.addEventListener('click',async()=>{if(b.disabled)return;b.disabled=true;status.hidden=true;try{await fn();status.textContent='File ready. Complete saving on your device.';status.hidden=false;}catch(e){status.textContent=String(e.message||'Unable to save.');status.hidden=false;}finally{b.disabled=false;}});
 return b;
}
function mark(node){
 if(!(node instanceof Element))return;
 const elements=node.matches('button,a')?[node]:[];
 elements.push(...node.querySelectorAll('button,a'));
 for(const e of elements){const id=e.id||'',text=(e.textContent||'').trim();
 if(e.hasAttribute('download')||/^(?:download|export)/i.test(id)||/^(?:download|export|save (?:result|report|pdf|image|compressed|resized|file))\b/i.test(text)||id==='save'){e.dataset.tgDownload='true';}
 }
}
const textConfig={
 'case-converter':['#text-output','text-output.txt'],
 'small-text-generator':['#output-container > div','small-text.txt'],
 'text-to-slug-converter':['#slugOutput','slug.txt'],
 'md5-generator':['#output-md5','md5.txt'],
 'utm-builder':['#utmOutput','utm-link.txt'],
 'meta-tag-generator':['#metaTagsOutput','meta-tags.txt'],
 'canonical-tag-generator':['#canonical-output','canonical-tag.txt'],
 'robots-txt-generator':['#robots-output','robots.txt'],
 'schema-markup-generator':['#json-output','schema-markup.txt'],
 'open-graph-tags-generator':['#og-output','open-graph-tags.txt'],
 'twitter-card-generator':['#metaTagsOutput','twitter-card-tags.txt'],
 'xml-sitemap-generator':['#sitemap-content','sitemap-links.txt']
};
const reports={
 'simple-interest-calculator':['#results',[['Principal','#principalResult'],['Interest','#interestResult'],['Total','#totalResult']]],
 'cagr-calculator':['#cagr-result',[['CAGR','#cagr-result'],['Initial value','#initial-display'],['Final value','#final-display'],['Growth','#growth-display'],['Period','#period-display']]],
 'emergency-fund-calculator':['#results-content',[['Recommended fund','#recommended-fund'],['Current savings','#current-savings'],['Coverage','#coverage-months'],['Additional needed','#additional-needed'],['Monthly saving','#monthly-saving'],['Yearly saving','#yearly-saving']]],
 'cash-flow-calculator':['#results',[['Income','#totalIncome'],['Expenses','#totalExpenses'],['Net cash flow','#netCashFlow']]],
 'credit-utilization-calculator':['#results',[['Balance','#totalBalance'],['Limit','#totalLimit'],['Utilization','#overallUtilization'],['Advice','#adviceText']]],
 'credit-limit-calculator':['#result-container',[['Eligibility','#eligibility-status'],['Estimated limit','#estimated-limit'],['Debt-to-income','#dti-ratio'],['Utilization','#cur-ratio']]],
 'debt-to-income-ratio-calculator':['#resultSection',[['DTI','#dtiValue'],['Status','#dtiStatus'],['Income','#resIncome'],['Debt','#resDebt'],['Max EMI','#maxEMI'],['Estimated loan','#estLoan']]],
 'net-worth-calculator':['#resultSection',[['Assets','#totalAssets'],['Liabilities','#totalLiab'],['Net worth','#netWorth']]],
 'late-payment-fee-calculator':['#totalAmountResult',[['Original amount','#originalAmountResult'],['Late fee','#lateFeeResult'],['Total','#totalAmountResult']]],
 'mean-median-mode-range-calculator':['#result-section',[['Mean','#mean-result'],['Median','#median-result'],['Mode','#mode-result'],['Range','#range-result'],['Geometric mean','#geometric-mean-result'],['Largest','#largest-result'],['Smallest','#smallest-result'],['Sum','#sum-result'],['Count','#count-result'],['Sorted data','#sorted-data-result']]],
 'word-counter':['#text-input',[['Words','#word-count'],['Characters','#character-count'],['Characters excluding spaces','#character-no-spaces'],['Paragraphs','#paragraph-count']]],
 'expense-tracker':['#expenses-list',[['Total expenses','#total-expenses'],['Month expenses','#month-expenses'],['Today expenses','#today-expenses'],['Visible transactions','#expenses-list']]],
 'monthly-budget-planner':['#budget-items-list',[['Month','#current-month'],['Income','#total-income'],['Expenses','#total-expenses'],['Remaining','#remaining-budget'],['Visible budget entries','#budget-items-list']]],
 'retirement-calculator':['#needsContent',[['Years to retirement','#yearsToRetirement'],['Required savings','#requiredSavings'],['Projected savings','#projectedSavings'],['Monthly income','#monthlyIncome'],['Shortfall','#shortfall']]],
 'yearly-expense-forecaster':['#resultSection',[['Monthly average','#monthlyAvg'],['Yearly total','#yearlyTotal'],['Savings rate','#savingsRate'],['Budget score','#budgetScore'],['Year 1','#y1'],['Year 2','#y2'],['Year 3','#y3'],['Year 4','#y4'],['Year 5','#y5']]]
};
const unavailable=s=>!s||/^(?:[-–—]+|(?:your|generated|converted|result|output|enter|no results|loading).*(?:here|appear|first|…|\.\.\.)|https:\/\/)$/i.test(s);
function textFrom(selector){const e=$(selector);if(!visible(e))return '';if(e.classList.contains('text-gray-500')&&slug==='text-to-slug-converter')return '';const s=value(e);return unavailable(s)?'':s;}
function reportText(fields){const lines=fields.map(([label,sel])=>{const el=$(sel);const s=visible(el)?value(el):'';return unavailable(s)?'':label+': '+s;}).filter(Boolean);if(!lines.length)throw Error('Calculate a result first.');return title()+'\n\n'+lines.join('\n')+'\n';}
function textFile(text,name){if(!clean(text))throw Error('Generate a result first.');return saveBlob(new Blob([text+'\n'],{type:'text/plain'}),name);}
function mountText(){
 const c=textConfig[slug];if(!c)return;
 const out=$(c[0]);const anchor=out|| (slug==='small-text-generator'?$('#output-container'):null);if(!anchor)return;
 button('Download result (.txt)',anchor,()=>{const s=textFrom(c[0]);if(!s)throw Error('Generate a result first.');return textFile(s,c[1]);});
}
function mountReport(){
 const cfg=reports[slug];if(!cfg)return;
 const anchor=$(cfg[0]);if(!anchor)return;
 button('Download report (.txt)',anchor,()=>{if(slug==='word-counter'&&!value($('#text-input')))throw Error('Enter text first.');return textFile(reportText(cfg[1]),slug+'-report.txt');},{inside:!['INPUT','TEXTAREA','SELECT','SPAN','P','H1','H2','H3','TD','TBODY','TABLE'].includes(anchor.tagName)});
}
function readyPdf(){
 const anchor=$('#convertBtn');if(!anchor)return;
 let output=null;
 const b=button('Download PDF',anchor,()=>{if(!output)throw Error('Convert your file first.');return saveBlob(output,slug+'-toolgi.pdf');},{hidden:true});
 window.ToolGiPreparedPDF=blob=>{output=blob;b.hidden=false;};
 const reset=()=>{output=null;b.hidden=true;};document.addEventListener('change',e=>{if(e.target.matches('input[type=file]'))reset();},true);anchor.addEventListener('click',reset,true);
}

async function yearlyPDF(){
 const b=$('#exportPDF');if(b.disabled)return;b.disabled=true;
 let status=$('#tg-yearly-export-status');if(!status){status=document.createElement('p');status.id='tg-yearly-export-status';status.setAttribute('role','status');status.className='tg-export-status';b.after(status);}
 try{
 const cfg=reports[slug];if(!visible($(cfg[0])))throw Error('Calculate a forecast first.');
 const text=reportText(cfg[1]),doc=await PDFLib.PDFDocument.create();
 const canvas=document.createElement('canvas');canvas.width=1000;canvas.height=1414;const ctx=canvas.getContext('2d',{alpha:false});
 ctx.fillStyle='#fff';ctx.fillRect(0,0,1000,1414);ctx.fillStyle='#171717';ctx.font='bold 34px sans-serif';ctx.fillText('ToolGi · Expense forecast',55,75);
 ctx.font='25px sans-serif';let y=145;for(const line of text.split('\n').slice(2)){let current='';for(const ch of Array.from(line)){if(ctx.measureText(current+ch).width>880&&current){ctx.fillText(current,55,y);y+=42;current='';}current+=ch;}ctx.fillText(current,55,y);y+=42;if(y>1340)throw Error('Forecast report is too long.');}
 const jpg=await new Promise(r=>canvas.toBlob(r,'image/jpeg',.94));canvas.width=canvas.height=0;if(!jpg)throw Error('PDF generation failed.');
 const image=await doc.embedJpg(await jpg.arrayBuffer());doc.addPage([595.28,841.89]).drawImage(image,{x:0,y:0,width:595.28,height:841.89});
 await saveBlob(new Blob([await doc.save()],{type:'application/pdf'}),'expense-forecast.pdf');status.textContent='PDF ready. Complete saving on your device.';
 }catch(e){status.textContent=String(e.message||'Unable to save PDF.');}finally{b.disabled=false;}
}


function expandActionContainers(){
 for(const action of document.querySelectorAll('button,input:not([type=hidden]),select,textarea,a[download]')){
   for(let el=action.parentElement;el&&el!==document.body;el=el.parentElement){
     if(!el.matches('div,section,main,article,form')||el.matches('[role="dialog"],[aria-modal="true"],.fixed,.absolute')||el.closest('[role="dialog"],[aria-modal="true"],.fixed'))continue;
     const cls=typeof el.className==='string'?el.className:'';
     const fixed=/(?:^|\s)(?:(?:sm|md|lg|xl):)?(?:h|max-h)-(?:\[[^\]]+\]|screen|full|\d+)(?:\s|$)/.test(cls)||!!el.style.height||!!el.style.maxHeight;
     if(!fixed)continue;
     const controls=el.querySelectorAll('button,input:not([type=hidden]),select,textarea,a[download]');
     const hasAction=[...controls].some(x=>x.matches('button,[data-tg-download],a[download]'));
     const style=getComputedStyle(el);
     if(hasAction&&controls.length>=2&&['hidden','clip'].includes(style.overflowY)&&!el.matches('[id*="canvas" i],[id*="chart" i],[id*="crop" i],[id*="preview" i]'))el.classList.add('tg-expand-workspace');
   }
 }
}

function init(){
 mark(document.body);expandActionContainers();let queued=false;new MutationObserver(records=>{for(const r of records)for(const n of r.addedNodes)mark(n);if(!queued){queued=true;requestAnimationFrame(()=>{queued=false;expandActionContainers();});}}).observe(document.body,{childList:true,subtree:true});
 mountText();mountReport();
 if(slug==='yearly-expense-forecaster')window.ToolGiYearlyPDF=yearlyPDF;
 if(slug==='hreflang-tag-tool'){for(const key of ['html','sitemap']){const a=$('#'+key+'-details');button('Download test report (.txt)',a,()=>{const result=value(a);if(!result)throw Error('Run a test first.');return textFile(value($('#'+key+'-status'))+'\n'+result,'hreflang-'+key+'-report.txt');});}}
 if(['text-to-pdf','csv-to-pdf','json-to-pdf','xml-to-pdf'].includes(slug))readyPdf();
 if(slug==='meta-description-tool'){const a=$('#descriptions-container');button('Download descriptions (.txt)',a,()=>textFile([...a.querySelectorAll('.preview-snippet')].map(e=>value(e)).filter(Boolean).join('\n\n'),'meta-descriptions.txt'));}
 if(slug==='savings-goal-calculator'){const a=$('#goal-display')?.parentElement?.parentElement;button('Download savings plan (.txt)',a,()=>{const goal=value($('#goal-display'));const cards=[...a.querySelectorAll('.grid > div')].map(e=>value(e)).filter(Boolean);if(!goal||!cards.length)throw Error('Calculate a savings plan first.');return textFile(title()+'\n'+goal+'\n\n'+cards.join('\n\n'),'savings-plan.txt');});}
 if(slug==='retirement-calculator'){for(const [id,fields] of [['savingsContent',[['Years','#yearsUntilRetirement'],['Monthly savings','#requiredMonthly'],['Annual savings','#requiredAnnual'],['Required percentage','#requiredPercentage']]],['withdrawalsContent',[['Annual withdrawal','#annualWithdrawal'],['Monthly withdrawal','#monthlyWithdrawal'],['Retirement years','#retirementYears'],['Funds last until','#fundsLastUntil']]],['longevityContent',[['Withdrawal rate','#withdrawalRateResult'],['Years until depletion','#yearsUntilDepletion'],['Depletion age','#depletionAge'],['Total withdrawn','#totalWithdrawn']]]])button('Download report (.txt)',$('#'+id),()=>textFile(reportText(fields),'retirement-'+id+'-report.txt'),{inside:true});}
}
if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',init,{once:true});else init();
})();