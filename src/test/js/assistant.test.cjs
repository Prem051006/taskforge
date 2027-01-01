const test = require('node:test');
const assert = require('node:assert/strict');
const forge = require('../../main/resources/static/assistant.js');
const jobs = [
  {id:1,name:'Study',status:'PENDING',runAt:'2027-01-02T06:00'},
  {id:2,name:'Report',status:'FAILED',attempts:3,lastResult:'HTTP 503'},
  {id:3,name:'Welcome',status:'SUCCEEDED'}
];
const ask = text => forge.answer(text,jobs,['WEBHOOK','EMAIL','TELEGRAM'],new Date(2027,0,1,15,30));
test('queue answers use recorded outcomes',()=>{
  assert.match(ask('What went wrong?').text,/Report/);
  assert.match(ask('Why did job #2 fail?').text,/HTTP 503/);
  assert.match(ask('What is due tomorrow?').text,/Study/);
  assert.match(ask('success rate').text,/50%/);
  assert.match(ask('Show "Welcome"').text,/Welcome/);
});
test('local times and channels',()=>{
  assert.deepEqual(ask('Remind me tomorrow at 6 am to study via Telegram').draft,
    {name:'study',runAt:'2027-01-02T06:00',channel:'TELEGRAM',cadence:'ONCE'});
  assert.equal(ask('Remind me to stretch in 15 minutes').draft.runAt,'2027-01-01T15:45');
  assert.equal(ask('Schedule a reminder to read every day at 9 pm via email').draft.cadence,'DAILY');
});
test('invalid dates, missing channels and mutations do not create drafts',()=>{
  for (const q of ['Cancel #2','Remind me to read at 27:00','Remind me to read today at 9 am','Remind me to study']) {
    assert.equal(ask(q).draft,undefined);
  }
  assert.equal(forge.answer('Remind me to eat at 9 am via email',[],[]).draft,undefined);
});
