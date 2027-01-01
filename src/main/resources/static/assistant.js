// A small local nearest-neighbour classifier. Only fixed examples are indexed.
const Forge = (() => {
  const examples = {
    FAILED: ['failed failures unsuccessful errors','which jobs failed','what went wrong','why did it fail'],
    SUCCEEDED: ['successful succeeded completed done','which jobs succeeded','what finished successfully'],
    PENDING: ['pending waiting queued upcoming','what is next','show pending jobs','scheduled reminders'],
    RUNNING: ['running active executing','what is running now'],
    CANCELLED: ['cancelled canceled stopped'],
    TODAY: ['due today','scheduled today','today reminders'],
    TOMORROW: ['due tomorrow','scheduled tomorrow','tomorrow reminders'],
    SUMMARY: ['summary overview stats analytics','how many jobs','show all jobs','my jobs','success rate'],
    DRAFT: ['remind reminder','schedule create set draft','notify me','send me a message']
  };
  const words = text => [...new Set(text.toLowerCase().match(/[a-z]+/g) || [])];
  const samples = Object.entries(examples).flatMap(([label,phrases]) =>
    phrases.map(phrase => ({label,terms:words(phrase)})));
  const weights = new Map(samples.flatMap(s=>s.terms).map(term =>
    [term,Math.log(1+samples.length/samples.filter(s=>s.terms.includes(term)).length)]));
  function vector(text) {
    const terms = words(text).filter(t=>weights.has(t));
    const length = Math.hypot(...terms.map(t=>weights.get(t)));
    return new Map(terms.map(t=>[t,weights.get(t)/length]));
  }
  const training = samples.map(s=>[s.label, vector(s.terms.join(' '))]);
  function classify(input) {
    const query = vector(input);
    let best = 0.36, intent = 'HELP';
    for (const [label,sample] of training) {
      let score = 0;
      for (const [word,value] of query) score += value*(sample.get(word)||0);
      if (score > best) { best = score; intent = label; }
    }
    return intent;
  }
  const local = d => [d.getFullYear(),String(d.getMonth()+1).padStart(2,'0'),String(d.getDate()).padStart(2,'0')].join('-')
    +'T'+String(d.getHours()).padStart(2,'0')+':'+String(d.getMinutes()).padStart(2,'0');
  const hint = 'Try “Remind me to study tomorrow at 6 am” or “Remind me to stretch in 15 minutes”. Add “via Telegram” or “via email” for delivery.';
  function draft(text,channels,now) {
    let name = text.replace(/^(?:please\s+)?(?:remind me(?: to)?|notify me(?: to)?|(?:schedule|create|set|draft)(?: a)?(?: reminder)?(?: to| for)?|send me(?: a)? reminder(?: to)?)\s+/i,'');
    const medium = name.match(/\b(?:via|on|by)\s+(telegram|email)\b/i);
    const channel = medium?.[1].toUpperCase() || 'WEBHOOK';
    if (medium && !channels.includes(channel)) return {text:channel+' is unavailable for this account. No job created.'};
    if (medium) name = name.replace(medium[0],'');
    const repeat = name.match(/\b(daily|weekly|monthly|every day|every week|every month)\b/i);
    const cadence = repeat ? ({'every day':'DAILY','every week':'WEEKLY','every month':'MONTHLY'}[repeat[0].toLowerCase()] || repeat[0].toUpperCase()) : 'ONCE';
    if (repeat) name = name.replace(repeat[0],'');
    const after = name.match(/\bin (\d{1,5}) (minutes?|mins?|hours?|days?)\b/i);
    const at = name.match(/\bat (\d{1,2})(?::(\d{2}))?\s*(am|pm)?\b/i);
    const day = name.match(/\b(today|tomorrow)\b/i);
    const when = new Date(now);
    if (after && !at && !day && +after[1]>0) {
      const scale = {m:1,h:60,d:1440}[after[2][0].toLowerCase()];
      when.setTime(Math.ceil(now.getTime()/60000)*60000 + Number(after[1])*scale*60000);
      name = name.replace(after[0],'');
    } else if (at && !after) {
      let hour = +at[1], minute = Number(at[2]||0);
      if (minute>59 || (at[3] ? hour<1 || hour>12 : hour>23)) return {text:hint};
      if (at[3]) hour = hour%12 + (/pm/i.test(at[3]) ? 12 : 0);
      if (day?.[0].toLowerCase()==='tomorrow') when.setDate(when.getDate()+1);
      when.setHours(hour,minute,0,0);
      if (!day && when<=now) when.setDate(when.getDate()+1);
      if (when<=now || when.getHours()!==hour) return {text:'Choose a valid future local time.'};
      name = name.replace(at[0],'');
      if (day) name = name.replace(day[0],'');
    } else return {text:hint};
    name = name.replace(/^[\s,:-]+|[\s,.]+$/g,'').replace(/\s+/g,' ').replace(/^to\s+/i,'');
    if (!name || name.length>255 || /\b(today|tomorrow|every|next|daily|weekly|monthly|monday|tuesday|wednesday|thursday|friday|saturday|sunday|telegram|email|utc|ist|gmt)\b|\bat\s+\d|\d{4}-\d\d-/i.test(name)) return {text:hint};
    const delivery = channel==='WEBHOOK' ? 'Test only — no message will be sent. Choose delivery during review.' : channel;
    return {text:name+'\n'+when.toLocaleString()+' · '+cadence.toLowerCase()+'\n'+delivery,
      draft:{name,channel,cadence,runAt:local(when)}};
  }
  function answer(input,jobs,channels,now=new Date()) {
    const text = input.trim().replace(/\s+/g,' ');
    if (/^(please )?(remind|notify|schedule|create|draft|set|send me)\b/i.test(text) && !/^schedule(d)? (today|tomorrow)\??$/i.test(text))
      return draft(text,channels,now);
    if (/^(please )?(delete|cancel|stop|retry|run|change|edit)\b/i.test(text))
      return {text:'I can only look up jobs and prepare drafts. Use the dashboard to make changes.'};
    const id = text.match(/(?:#|job\s+)(\d+)/i);
    const describe = j => '#'+j.id+' '+j.name+' · '+j.status.toLowerCase()+
      (j.runAt ? ' · '+new Date(j.runAt).toLocaleString() : '')+
      (j.lastResult ? ' · '+j.lastResult : '')+(j.dependsOnId ? ' · Depends on #'+j.dependsOnId : '');
    if (id) {
      const job = jobs.find(j=>String(j.id)===id[1]);
      return {text:job ? describe(job)+'\nFailures: '+job.attempts : 'That ID is outside the loaded jobs.'};
    }
    const intent = classify(text);
    if (intent==='DRAFT') return {text:hint};
    const tomorrow = new Date(now);
    tomorrow.setDate(now.getDate()+1);
    const day = /\btomorrow\b/i.test(text) ? tomorrow : /\btoday\b/i.test(text) ? now : null;
    const status = text.match(/\b(failed|pending|running|succeeded|cancelled)\b/i)?.[1].toUpperCase();
    const named = text.match(/"([^"]+)"/)?.[1].toLowerCase();
    if (intent==='HELP' && !status && !day && !named)
      return {text:'Ask about pending or failed jobs, type a job ID like #3, or search by name in double quotes. '+hint};
    if ((intent==='SUMMARY' || /\bsuccess rate\b/i.test(text)) && !named && !day && !status) {
      const count = s => jobs.filter(j=>j.status===s).length;
      const finished = count('SUCCEEDED')+count('FAILED');
      return {text:jobs.length+' recent jobs\n'+['PENDING','RUNNING','SUCCEEDED','FAILED','CANCELLED']
        .map(s=>count(s)+' '+s.toLowerCase()).join(' · ')+(finished ? '\nSuccess rate among finished jobs: '+Math.round(count('SUCCEEDED')*100/finished)+'%' : '')};
    }
    const state = status || (day ? 'PENDING' : named || ['SUMMARY','HELP'].includes(intent) ? null : intent);
    const matches = jobs.filter(j=>(!state || j.status===state) && (!named || j.name.toLowerCase().includes(named))
      && (!day || (j.runAt && new Date(j.runAt).toDateString()===day.toDateString())));
    if (state==='PENDING') matches.sort((a,b)=>Date.parse(a.runAt||'1970-01-01')-Date.parse(b.runAt||'1970-01-01'));
    return {text:matches.length ? matches.length+' matching jobs'+(matches.length>5?' · showing 5':'')+'\n'+matches.slice(0,5).map(describe).join('\n') : 'No matching jobs in the loaded queue.'};
  }
  return {answer};
})();

if (typeof module !== 'undefined') module.exports = Forge;
else {
  const panel = $('forge'), chat = $('chat'), promptBox = $('prompt');
  $('ask').onclick = () => { panel.showModal(); promptBox.focus(); };
  $('exitForge').onclick = () => panel.close();
  add(chat,'div','I can check your queue or draft a reminder. Nothing is scheduled until you click Create job.');
  function ask(text) {
    if (!text.trim()) return;
    add(chat,'div',text).className = 'mine';
    const reply = Forge.answer(text,jobs,Array.from($('channel').options,o=>o.value));
    const bubble = add(chat,'div',reply.text);
    if (reply.draft) add(bubble,'button','Review draft').onclick = () => {
      if (new Date(reply.draft.runAt)<=new Date()) {
        add(chat,'div','That time has passed. Please draft a new reminder.');
        chat.scrollTop = chat.scrollHeight;
        return;
      }
      if ($('name').value && !confirm('Replace your unsaved job form?')) return;
      $('form').reset();
      for (const [key,value] of Object.entries(reply.draft)) $(key).value = value;
      $('channel').onchange();
      panel.close();
      $('create').click();
    };
    chat.scrollTop = chat.scrollHeight;
    promptBox.value = '';
    promptBox.focus();
  }
  $('question').onsubmit = event => { event.preventDefault(); ask(promptBox.value); };
  for (const chip of $('prompts').children) chip.onclick = () => ask(chip.textContent);
}
