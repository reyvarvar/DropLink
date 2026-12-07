'use strict';
const el = id => document.getElementById(id);
const note = message => { el('notice').textContent = message; };
const clientId = (() => {
  try {
    let id = sessionStorage.getItem('droplink-device');
    if (!id) {id = Array.from(crypto.getRandomValues(new Uint32Array(3))).join('-'); sessionStorage.setItem('droplink-device',id);}
    return id;
  } catch {return 'browser';}
})();
let clipboardEpoch='', clipboardRevision='', clipEntries=[], pollDelay=2500, refreshTask=null;
function clearClipHistory() {
  clipEntries=[];el('clipHistory').replaceChildren();el('recall').disabled=true;
}
function remember(text) {
  if (clipEntries[0]?.text===text) return;
  clipEntries.unshift({text,time:new Date().toLocaleTimeString()});
  clipEntries=clipEntries.slice(0,20);
  el('clipHistory').replaceChildren(...clipEntries.map(entry => new Option(entry.time+' · '+entry.text.slice(0,48))));
  el('recall').disabled=false;
}
let previousFiles = '';
let previousIds = new Set();
const size = n => n < 1024 ? n+' B' : n < 1048576 ? (n/1024).toFixed(1)+' KiB' : (n/1048576).toFixed(1)+' MiB';
let tab = 'receive', queue = [], xhr = null, sending = false, cancelled = false;
async function request(path, options) {
  const response = await fetch(path, options);
  if (!response.ok) throw new Error(await response.text());
  return response;
}
function showTab(id) {
  tab = id;
  el('fileActions').hidden=id==='clip';
  el('fileTab').setAttribute('aria-pressed',id!=='clip');
  if(id==='receive') el('arrival').hidden=true;
  for (const button of document.querySelectorAll('[data-tab]')) {
    const selected = button.dataset.tab === tab;
    el(button.dataset.tab).hidden = !selected;
    button.setAttribute('aria-pressed', selected);
  }
}
function fileRow(file) {
  const row = document.createElement('div'), label = document.createElement('span');
  row.className = 'row';
  label.textContent = file.name;
  const info = document.createElement('small');
  info.textContent = size(file.size);
  const link = document.createElement('a');
  link.href = '/download?id='+encodeURIComponent(file.id);
  link.textContent = 'Unduh';
  link.download = file.name;
  link.onclick = () => note('Unduhan '+file.name+' diminta. Lihat progres di unduhan browser.');
  label.append(info); row.append(label,link);
  return row;
}
function refresh() {
  if(!refreshTask) refreshTask=refreshSession().finally(()=>{refreshTask=null;});
  return refreshTask;
}
async function refreshSession() {
  try {
    const s = await (await request('/api/status',{headers:{'X-DropLink-Browser':'1','X-DropLink-Client':clientId}})).json();
    el('device').textContent = s.device;
    el('connection').textContent = s.authenticated ? '● Terhubung' : 'Menunggu kode';
    el('login').hidden = s.authenticated;
    el('workspace').hidden = !s.authenticated;
    if (!s.authenticated) { el('shared').value = ''; el('files').replaceChildren(); previousFiles=''; previousIds.clear();clearClipHistory();clipboardEpoch='';clipboardRevision='';el('arrival').hidden=true;return; }
    document.querySelector('[data-tab=clip]').hidden = !s.clipboard;
    el('logout').hidden = !s.clipboard;
    if (!s.clipboard && tab==='clip') showTab('receive');
    el('pick').disabled = el('gallery').disabled = !s.uploads || sending;
    el('upload').disabled = !s.uploads || sending || !queue.length;
    el('sendhelp').textContent = s.uploads ? 'Pilih dokumen atau media yang ingin dikirim.' : 'Di laptop, buka Terima lalu klik Terima kiriman dari HP.';
    {
      const files = s.downloads ? await (await request('/api/files')).json() : [];
      const signature=JSON.stringify(files);
      if(signature!==previousFiles) {
        const added=files.filter(file => !previousIds.has(file.id));
        if(added.length && tab!=='receive') {
          el('arrivalText').textContent=added.length===1 ? added[0].name+' siap diunduh.' : added.length+' file baru siap diunduh.';
          el('arrival').hidden=false;
        }
        if(!files.length) el('arrival').hidden=true;
        previousIds=new Set(files.map(file => file.id));
        el('files').replaceChildren(...files.map(fileRow));
        document.querySelector('[data-tab=receive]').textContent=files.length ? 'Terima ('+files.length+')' : 'Terima';
        previousFiles=signature;
      }
      if (!files.length) el('files').textContent = s.downloads ? 'Belum ada file yang dibagikan.' : 'Unduhan dinonaktifkan di desktop.';
      el('zip').hidden = files.length < 2;
    }
    el('clipwrite').hidden=s.mode==='BROADCAST';
    el('broadcastHelp').hidden=s.mode!=='BROADCAST';
    pollDelay=s.mode==='BROADCAST' ? 1000 : 2500;
    if (s.mode==='BROADCAST') {
      const headers={'X-DropLink-Poll':'1','X-DropLink-Epoch':clipboardEpoch,'X-DropLink-Revision':clipboardRevision};
      const r=await request('/api/desktop/clipboard',{headers});
      if(r.status!==204) {
        clipboardEpoch=r.headers.get('X-DropLink-Epoch');clipboardRevision=r.headers.get('X-DropLink-Revision');
        const value=await r.text();
        el('shared').value=value;
        if(clipboardRevision!=='0' && r.headers.get('X-DropLink-Mode')==='BROADCAST') remember(value);
        if(r.headers.has('X-DropLink-More')) pollDelay=40;
      }
    } else if (tab === 'clip') {
      const value = await (await request('/api/clipboard')).text();
      if (el('shared').value !== value) el('shared').value = value;
      clipboardEpoch='';clipboardRevision='';
    }
  } catch (error) {
    pollDelay=Math.min(8000,Math.max(pollDelay*2,2000));clearClipHistory();clipboardEpoch='';clipboardRevision='';
    el('connection').textContent = 'Koneksi terputus';
    el('workspace').hidden = true;
    el('shared').value = '';
    note(error.message);
  }
}
el('fileTab').onclick=()=>{showTab('receive');refresh();};
el('clearClips').onclick=clearClipHistory;
el('recall').onclick=()=>{const e=clipEntries[el('clipHistory').selectedIndex];if(e) copyText(e.text);};
for (const b of document.querySelectorAll('[data-tab]')) b.onclick = () => { showTab(b.dataset.tab); refresh(); };
el('viewFiles').onclick=() => {showTab('receive');refresh();};
document.querySelector('form').onsubmit = async e => {
  e.preventDefault();
  try { await request('/api/auth',{method:'POST',body:el('code').value}); el('code').value=''; note(''); await refresh(); }
  catch (error) { note(error.message); }
};
el('logout').onclick = async () => {
  try { await request('/api/logout',{method:'POST'}); queue=[]; renderQueue(); el('draft').value=''; await refresh(); }
  catch (error) { note(error.message); }
};
function renderQueue() {
  el('queue').replaceChildren(...queue.map(file => {
    const li=document.createElement('li'); li.textContent=file.name+' · '+size(file.size); return li;
  }));
  el('upload').disabled = sending || !queue.length;
}
for (const [button,input] of [['pick','allfiles'],['gallery','media']]) {
  el(button).onclick = () => el(input).click();
  el(input).onchange = () => { queue.push(...el(input).files); el(input).value=''; renderQueue(); };
}
function upload(file) {
  return new Promise((resolve,reject) => {
    xhr = new XMLHttpRequest();
    xhr.open('POST','/upload');
    xhr.setRequestHeader('X-File-Name',encodeURIComponent(file.name));
    const start = performance.now();
    xhr.upload.onprogress = e => {
      el('progress').value = file.size ? 100*e.loaded/file.size : 0;
      el('bytes').textContent = file.name+' · '+size(e.loaded)+' · '+size(e.loaded*1000/Math.max(1,performance.now()-start))+'/s';
    };
    xhr.onload = () => xhr.status===201 ? resolve(xhr.responseText) : reject(new Error(xhr.responseText || 'Gagal mengirim'));
    xhr.onerror = () => reject(new Error('Koneksi terputus'));
    xhr.onabort = () => reject(new Error('Pengiriman dibatalkan'));
    xhr.send(file);
  });
}
el('upload').onclick = async () => {
  if (sending) return;
  sending=true; cancelled=false;
  el('pick').disabled=el('gallery').disabled=el('upload').disabled=true;
  el('abort').hidden=el('progress').hidden=false;
  try {
    while (queue.length && !cancelled) {
      el('progress').value=0;
      const saved=await upload(queue[0]); queue.shift(); renderQueue(); note('Tersimpan di desktop: '+saved);
    }
  } catch (error) { note(error.message); }
  finally { xhr=null; sending=false; el('abort').hidden=el('progress').hidden=true; await refresh(); }
};
el('abort').onclick = () => { cancelled=true; xhr?.abort(); };
el('publish').onclick = async () => {
  try { await request('/api/clipboard/send',{method:'POST',body:el('draft').value}); note('Teks dibagikan ke sesi ini.'); await refresh(); }
  catch (error) { note(error.message); }
};
el('paste').onclick = async () => {
  try { el('draft').value=await navigator.clipboard.readText(); }
  catch { el('draft').focus(); note('Tekan lama di kolom teks, lalu pilih Tempel.'); }
};
async function copyText(text) {
  try {await navigator.clipboard.writeText(text);note('Teks disalin.');}
  catch {
    const input=document.createElement('textarea');
    input.value=text;input.readOnly=true;
    el('clip').append(input);input.select();
    if(document.execCommand('copy')) {input.remove();note('Teks disalin.');}
    else {note('Pilih Salin pada teks yang disorot.');input.onblur=()=>input.remove();}
  }
}
el('copy').onclick=()=>copyText(el('shared').value);
showTab(tab);
(async function poll() { await refresh(); setTimeout(poll,pollDelay+Math.random()*150); })();
