'use strict';
const $=s=>document.querySelector(s),money=new Intl.NumberFormat('en-IN',{style:'currency',currency:'INR'});
$('#interest-form').addEventListener('submit',e=>{e.preventDefault();const p=Number($('#principal').value),r=Number($('#rate').value),t=Number($('#time').value),u=$('#timeUnit').value;
const y=t/({years:1,months:12,days:365}[u]),i=p*r*y/100,total=p+i;
if(![p,r,t,i,total].every(Number.isFinite)||p<=0||r<0||t<0||total>Number.MAX_SAFE_INTEGER){$('#interest-status').textContent='Enter valid amounts within the supported range.';$('#results').hidden=true;return;}
$('#principalResult').textContent=money.format(p);$('#interestResult').textContent=money.format(i);$('#totalResult').textContent=money.format(total);$('#results').hidden=false;$('#interest-status').textContent='Calculation complete.';});
$('#interest-form').addEventListener('input',()=>{$('#results').hidden=true;$('#interest-status').textContent='';});