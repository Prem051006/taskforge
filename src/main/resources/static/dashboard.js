const $ = id => document.getElementById(id);
const demo = location.protocol === 'file:';
const main = document.querySelector('main');
main.hidden = !demo;
let token, account, registering = false;
async function request(path, options = {}) {
  const response = await fetch(path, {...options, headers:{...options.headers,'X-CSRF-TOKEN':token}});
  if (response.status === 401 || response.status === 403) location.reload();
  return response;
}
const states = {
  '': ['Total jobs','▤','#534bd5','#eeecff'],
  PENDING: ['Pending','◷','#975806','#fff3d9'],
  RUNNING: ['Running','▷','#2366c8','#e6f1ff'],
  SUCCEEDED: ['Succeeded','✓','#08775c','#dcf8ee'],
  FAILED: ['Failed','×','#bd3451','#ffe7ee'],
  CANCELLED: ['Cancelled','–','#526179','#edf1f6']
};
function tint(el, state) {
  el.style.setProperty('--ink',states[state][2]);
  el.style.setProperty('--bg',states[state][3]);
}
function add(parent,tag,text) {
  const el = document.createElement(tag);
  el.textContent = text;
  parent.append(el);
  return el;
}
let jobs = [], version = 0;
const filter = $('filter'), editor = $('editor');
for (const [state,[label,icon]] of Object.entries(states)) {
  if (state) filter.add(new Option(label,state));
  if (state === 'CANCELLED') continue;
  const card = add($('stats'),'button',label);
  tint(add(card,'i',icon),state);
  add(card,'b','—');
  card.dataset.state = state;
  card.onclick = () => { filter.value = state; render(); };
}
const date = value => new Date(value).toLocaleString(undefined,{month:'short',day:'numeric',year:'numeric',hour:'2-digit',minute:'2-digit'});
function render() {
  for (const card of $('stats').children) {
    const state = card.dataset.state;
    card.querySelector('b').textContent = jobs.filter(j => !state || j.status === state).length;
    card.setAttribute('aria-pressed', String(filter.value === state));
  }
  const q = $('search').value.trim().toLowerCase();
  const matches = jobs.filter(j => (!filter.value || filter.value === j.status)
    && (j.name.toLowerCase().includes(q) || ('#'+j.id).includes(q)));
  $('rows').replaceChildren();
  for (const j of matches) {
    const row = $('rows').insertRow();
    const cell = text => add(row,'td',text);
    add(cell(j.name),'span','#'+j.id+(j.dependsOnId ? ' · Depends on #'+j.dependsOnId : ''));
    tint(add(cell(''),'em','●  '+states[j.status][0]),j.status);
    const priority = cell(j.priority[0]+j.priority.slice(1).toLowerCase());
    if (j.priority === 'HIGH') priority.style.color = '#ba3851';
    const schedule = cell(j.runAt ? date(j.runAt) : 'Immediate');
    if (j.cadence && j.cadence !== 'ONCE') add(schedule,'span','↻ '+j.cadence.toLowerCase());
    if (j.channel && j.channel !== 'WEBHOOK') add(schedule,'span',j.channel);
    const result = cell(j.lastResult || '—');
    if (j.lastAttemptAt) {
      add(result,'span',date(j.lastAttemptAt));
      add(result,'button','History').onclick = () => showRuns(j);
    }
    cell(j.attempts);
    if (j.status === 'PENDING') {
      add(cell(''),'button','Cancel').onclick = async () => {
        if (!confirm('Cancel job #'+j.id+'?')) return;
        if (demo) { j.status = 'CANCELLED'; render(); return; }
        try {
          const res = await request('/jobs/'+j.id+'/cancel',{method:'POST'});
          if (!res.ok) throw Error();
        } catch { alert('Could not cancel. The job may already have started.'); }
        refresh();
      };
    } else cell('—');
  }
  if (!matches.length) add($('rows').insertRow(),'td',jobs.length ? 'No matching jobs.' : 'No jobs yet. Create your first job above.').colSpan = 7;
  const done = jobs.filter(j=>['FAILED','SUCCEEDED'].includes(j.status));
  const percent = done.length ? Math.round(done.filter(j=>j.status==='SUCCEEDED').length*100/done.length)+'% of finished jobs succeeded' : 'No finished jobs';
  $('summary').textContent = 'Showing '+matches.length+' of '+jobs.length+' jobs · Latest 50 · Local time · '+percent;
}
$('hideRuns').onclick = () => $('historyPanel').close();
async function showRuns(job) {
  $('runTitle').textContent = 'Job #'+job.id+' · Run history';
  $('entries').replaceChildren();
  $('rate').textContent = 'Loading…';
  $('historyPanel').showModal();
  try {
    let runs;
    if (demo) runs = [{finished:job.lastAttemptAt,result:job.lastResult,success:job.status==='SUCCEEDED'}];
    else {
      const response = await request('/jobs/'+job.id+'/runs');
      if (!response.ok) throw Error();
      runs = await response.json();
    }
    $('rate').textContent = runs.length ? runs.filter(r=>r.success).length+' successful out of '+runs.length+' recent attempts' : 'No recorded attempts yet.';
    for (const run of runs) {
      const item = add($('entries'),'p',date(run.finished)+' · ');
      tint(add(item,'em',run.result),run.success?'SUCCEEDED':'FAILED');
    }
  } catch { $('rate').textContent = 'History unavailable. Try again shortly.'; }
}
async function refresh() {
  const refreshId = ++version;
  try {
    const res = await request('/jobs',{cache:'no-store'});
    if (!res.ok) throw Error();
    const data = await res.json();
    if (refreshId !== version) return;
    if (JSON.stringify(jobs)!==JSON.stringify(data) || !$('rows').children.length) {
      jobs = data;
      render();
    }
    $('mode').textContent = '●  '+account;
    $('notice').textContent = '';
  } catch {
    if (refreshId !== version) return;
    $('mode').textContent = 'Offline';
    $('notice').textContent = 'Jobs unavailable. Displayed results may be outdated. Retrying…';
  }
}
$('search').oninput = filter.onchange = render;
$('create').onclick = () => { $('error').textContent = ''; editor.showModal(); };
$('close').onclick = () => editor.close();
$('hint').textContent = demo ? 'Preview only. No requests will be sent.' : 'Use an approved HTTPS host. Without a URL this is a test job.';
const defaultHint = $('hint').textContent;
$('channel').onchange = () => {
  const notification = $('channel').value !== 'WEBHOOK';
  $('destination').hidden = $('url').disabled = notification;
  $('hint').textContent = notification ? 'The job name is sent as a message to your configured recipient.' : defaultHint;
};
$('form').onsubmit = async event => {
  event.preventDefault();
  const payload = {
    name:$('name').value.trim(), priority:$('priority').value,
    runAt:$('runAt').value ? new Date($('runAt').value).toISOString() : null,
    cadence:$('cadence').value, channel:$('channel').value,
    dependsOnId:Number($('dependsOnId').value) || null, url:$('url').disabled ? null : $('url').value.trim() || null
  };
  $('save').disabled = true;
  try {
    if (!payload.name) throw Error();
    if (demo) {
      if (payload.dependsOnId && !jobs.some(j => j.id === payload.dependsOnId)) throw Error();
      jobs.unshift({...payload,id:jobs[0].id+1,status:'PENDING',attempts:0});
      jobs = jobs.slice(0,50);
    } else {
      const res = await request('/jobs',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(payload)});
      if (res.status === 429) {
        $('error').textContent = res.headers.has('Retry-After') ? 'Request limit reached. Try again in a minute.' : '100 active jobs reached. Wait for a job to finish or cancel one.';
        return;
      }
      if (!res.ok) throw Error();
    }
    $('form').reset();
    $('channel').onchange();
    editor.close();
    filter.value = $('search').value = '';
    render();
    if (!demo) refresh();
  } catch { $('error').textContent = 'Could not create job. Check the name, dependency, webhook host and connection.'; }
  finally { $('save').disabled = false; }
};
if (demo) {
  $('mode').textContent = '◉  Demo workspace';
  $('notice').textContent = 'Sample jobs only. Changes reset on reload. ';
  add($('notice'),'a','Open live dashboard ↗').href = 'http://localhost:8080/';
  const minutes = n => new Date(Date.now()+n*60000).toISOString();
  jobs = [
    ['Daily revenue report','PENDING','HIGH',45],
    ['Sync product inventory','RUNNING','NORMAL',-1],
    ['Welcome email delivery','SUCCEEDED','NORMAL',-9],
    ['Billing notification','FAILED','HIGH',-18],
    ['Weekly database export','PENDING','LOW',125],
    ['Refresh analytics cache','SUCCEEDED','NORMAL',-48],
    ['Send event reminders','SUCCEEDED','HIGH',-72],
    ['Archive audit logs','CANCELLED','LOW',-90]
  ].map(([name,status,priority,time],i) => ({
    id:1048-i,name,status,priority,runAt:minutes(time),attempts:status==='FAILED'?3:0,
    lastResult:status==='FAILED'?'HTTP 503':status==='SUCCEEDED'?'HTTP 200':null,
    lastAttemptAt:['FAILED','SUCCEEDED'].includes(status)?minutes(time):null
  }));
  render();
} else {
  async function poll() { await refresh(); setTimeout(poll,3000); }
  $('switch').onclick = () => {
    registering = !registering;
    $('authTitle').textContent = $('enter').textContent = registering ? 'Create account' : 'Sign in';
    $('switch').textContent = registering ? 'Sign in instead' : 'Create account';
    $('rules').hidden = !registering;
    $('credentials').elements.password.autocomplete = registering ? 'new-password' : 'current-password';
    $('authError').textContent = '';
  };
  $('credentials').onsubmit = async event => {
    event.preventDefault();
    $('enter').disabled = true;
    try {
      const body = new URLSearchParams(new FormData(event.target));
      const options = {method:'POST',body,headers:{'X-CSRF-TOKEN':token}};
      if (registering) {
        const created = await fetch('/register',options);
        if (!created.ok) {
          $('authError').textContent = created.status === 409 ? 'Username already taken.' : 'Check your details or reload the page.';
          return;
        }
      }
      const login = await fetch('/login',options);
      if (login.ok) location.reload();
      else $('authError').textContent = login.status === 429 ? 'Too many attempts. Wait a minute.' : login.status === 401 ? 'Invalid username or password.' : 'Session expired. Reload the page.';
    } catch { $('authError').textContent = 'Connection failed. Please try again.'; }
    finally { $('enter').disabled = false; }
  };
  $('logout').onclick = async () => {
    try {
      const response = await request('/logout',{method:'POST'});
      if (!response.ok) throw Error();
      location.reload();
    } catch { alert('Sign out failed. Please retry.'); }
  };
  fetch('/session',{cache:'no-store'}).then(res=>res.json()).then(session => {
    account = session.username;
    token = session.csrf;
    $('access').hidden = !!account;
    $('manage').hidden = $('logout').hidden = main.hidden = !account;
    $('mode').textContent = account || 'Signed out';
    if (account) {
      poll();
      request('/jobs/channels').then(r=>r.json()).then(channels=>{
        for (const channel of channels) if (channel !== 'WEBHOOK') $('channel').add(new Option(channel,channel));
      }).catch(()=>{ $('notice').textContent='Notification settings unavailable.'; });
    }
  }).catch(() => { $('mode').textContent = 'Connection failed · Reload to retry'; });
}

$('manage').onclick = () => $('keys').showModal();
$('dismiss').onclick = () => $('keys').close();
function clearKey() {
  $('secret').value = $('keyStatus').textContent = '';
  $('secret').hidden = true;
}
$('keys').onclose = clearKey;
$('secret').onclick = () => $('secret').select();
async function changeKey(issue) {
  if (!confirm(issue ? 'Replace any existing key immediately?' : 'Revoke the current key?')) return;
  clearKey();
  $('generate').disabled = $('revoke').disabled = true;
  try {
    const res = await request('/account/key',{method:issue?'POST':'DELETE'});
    if (!res.ok) throw Error();
    const value = issue ? (await res.json()).key : '';
    if (!$('keys').open) return;
    $('secret').value = value;
    $('secret').hidden = !issue;
    $('keyStatus').textContent = issue ? 'Shown once. Select the key to copy it.' : 'Key revoked.';
  } catch { $('keyStatus').textContent = 'Could not confirm the change. Please retry.'; }
  finally { $('generate').disabled = $('revoke').disabled = false; }
}
$('generate').onclick = () => changeKey(true);
$('revoke').onclick = () => changeKey(false);
