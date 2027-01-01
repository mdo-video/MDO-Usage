const assert=require('node:assert/strict');
const {anchor,parseQuotaCard,parseGroupedCard,readQuotaDashboard}=require('../app/src/main/assets/quota_reader');
assert.equal(anchor('Limite di utilizzo di 5 ore'),1);
assert.equal(anchor('Weekly usage limit'),2);
assert.deepEqual(parseQuotaCard('Limite di utilizzo di 5 ore\n74% rimanente\nSi reimposta Tra 4 h',1),{period:'SHORT',left:74,reset:'si reimposta tra 4 h'});
assert.deepEqual(parseQuotaCard('Weekly usage limit\n4% used\nResets Jan 7, 10:30 AM',2),{period:'WEEKLY',left:96,reset:'resets jan 7, 10:30 am'});
assert.equal(parseQuotaCard('5-hour limit 74%',1),null);
assert.equal(parseQuotaCard('5-hour limit 74% remaining weekly usage limit 96% remaining',1),null);
assert.equal(parseQuotaCard('5-hour limit 74% remaining 60% remaining',1),null);
assert.equal(parseQuotaCard('Weekly usage limit 100.1% remaining',2),null);
const node=(innerText,parentElement)=>({innerText,parentElement,getAttribute:()=>null});
const body=node(''), a=node('5-hour limit\n74% remaining\nResets in 4 hours',body), b=node('Weekly limit\n96% left\nResets in 7 days',body);
const doc={body,querySelectorAll:()=>[node('5-hour limit',a),node('Weekly limit',b)]};
assert.deepEqual(readQuotaDashboard(doc).map(x=>x.left),[74,96]);
// Exact strings shown by the user's authenticated Italian web screen.
const short='Limite di utilizzo ogni 5 ore\nRipristino tra 4 h e 11 min\t16% di disponibilità residua';
const week='Limite settimanale\nRipristino tra 6 giorni e 15 h\t80% di disponibilità residua';
assert.equal(anchor('Limite di utilizzo ogni 5 ore'),1);
assert.deepEqual(parseQuotaCard(short,1),{period:'SHORT',left:16,reset:'ripristino tra 4 h e 11 min'});
assert.deepEqual(parseQuotaCard(week,2),{period:'WEEKLY',left:80,reset:'ripristino tra 6 giorni e 15 h'});
const group=node(short+'\n'+week,body);
const actual={body,querySelectorAll:()=>[node('Limite di utilizzo ogni 5 ore',group),node('Limite settimanale',group)]};
assert.deepEqual(readQuotaDashboard(actual),[
  {period:'SHORT',left:16,reset:'ripristino tra 4 h e 11 min'},
  {period:'WEEKLY',left:80,reset:'ripristino tra 6 giorni e 15 h'}
]);
assert.equal(parseGroupedCard(short+'\n'+short,1),null);
console.log('Web quota parser passed, including authenticated Italian screenshot labels and shared card structure.');
