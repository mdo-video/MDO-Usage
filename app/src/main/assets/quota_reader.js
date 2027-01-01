// Reads only the two quota cards on the official Usage route.
// No account details, message text, cookies, tokens, storage or network calls.
function normalized(s) {
  return String(s || '').normalize('NFKD').replace(/[\u0300-\u036f]/g, '').replace(/\u00a0/g, ' ').toLowerCase().replace(/\s+/g,' ').trim();
}
function periods(s) {
  s=normalized(s);
  const a=/(?:\b5[ -]?(?:hours?|h|ore)\b|\bfive[ -]hours?\b)/.test(s.replace(/\b(?:resets?|renew(?:s|al)?|si reimposta|rinnovo|ripristino)\b\s*(?:in|tra|fra|after)\s*\d+\s*(?:days?|giorni|gg|d|hours?|ore|h|minutes?|minuti|min|m)(?:\s*(?:and|e)?\s*\d+\s*(?:hours?|ore|h|minutes?|minuti|min|m))?/g,''));
  const b=/\b(?:weekly|settimanale|7[ -]days?|7 giorni)\b/.test(s);
  return (a?1:0)+(b?2:0);
}
function anchor(s) {
  s=normalized(s);
  if(s.length>100 || !s) return 0;
  if(/^(?:(?:limite di utilizzo|limite|quota|usage|limit|allowance)(?: of| di| for)? )?(?:5[ -]?(?:hours?|h|ore)|five[ -]hours?)(?:[ -](?:usage limit|usage|limit|allowance|di utilizzo))?$/.test(s)) return 1;
  if(/^(?:(?:limite di utilizzo|limite|quota|usage|limit|allowance) )?(?:weekly|settimanale|7[ -]days?|7 giorni)(?:[ -](?:usage limit|usage|limit|allowance|di utilizzo))?$/.test(s)) return 2;
  return 0;
}
function parseQuotaCard(raw, kind) {
  const s=normalized(raw);
  if(s.length>500 || periods(s)!==kind) return null;
  const percents=[...s.matchAll(/(?:^|[^\d.,])(100|[1-9]?\d)([.,]\d+)?\s*%/g)];
  const distinct=[...new Set(percents.map(m=>Number(m[1]+(m[2]||'').replace(',','.'))))];
  if(distinct.length!==1||distinct[0]>100) return null;
  const left=/\b(?:left|remaining|available|rimanent[ei]|residu[oaie]|disponibil[ei]|rimast[oaie])\b/.test(s);
  const used=/\b(?:used|consumed|utilizzat[oaie]|consumat[oaie])\b/.test(s);
  if(left===used) return null;
  // Pass only a bounded renewal label with explicit time/date, not raw card text.
  const match=s.match(/\b(?:resets?|renew(?:s|al)?|si reimposta|reimposta|reimpostazione|rinnovo|rinnova|ripristino|ripristina|azzera)\b[^%]{0,105}/);
  let reset='';
  if(match){
    const t=match[0].trim();
    // Reject a suffix containing unrelated labels; only date and time characters/words.
    if(t.length<=110 && /\d/.test(t) && !/\b(?:credits?|crediti|account|email|plan|piano|weekly|settimanale|usage limit|limite di utilizzo)\b/.test(t)) reset=t;
  }
  return {period:kind===1?'SHORT':'WEEKLY',left:Math.round(left?distinct[0]:100-distinct[0]),reset};
}
function readQuotaDashboard(doc) {
  const found={};
  if(!doc || !doc.body) return [];
  const nodes=doc.querySelectorAll('h1,h2,h3,h4,h5,p,span,div,label,[aria-label]');
  for(let i=0;i<Math.min(nodes.length,4000);i++){
    const el=nodes[i];
    const kind=anchor(el.innerText)||anchor(el.getAttribute('aria-label'));
    if(!kind) continue;
    let card=el;
    let best=null;
    for(let n=0;card && card!==doc.body && n<7;n++,card=card.parentElement){
      const raw=card.innerText || '';
      if(raw.length>650) break;
      const parsed=parseQuotaCard(raw,kind);
      if(parsed){
        best=parsed;
        if(parsed.reset)break;
      }
    }
    if(!best)continue;
    if(found[kind] && (found[kind].left!==best.left || (found[kind].reset && best.reset && found[kind].reset!==best.reset))) return [];
    if(!found[kind]||best.reset)found[kind]=best;
  }
  return Object.values(found);
}
if(typeof module!=='undefined') module.exports={anchor,parseQuotaCard,readQuotaDashboard};
