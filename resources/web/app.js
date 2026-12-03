'use strict';
const el = id => document.getElementById(id);
const note = message => { el('notice').textContent = message; };
const size = n => n < 1024 ? n+' B' : n < 1048576 ? (n/1024).toFixed(1)+' KiB' : (n/1048576).toFixed(1)+' MiB';
let tab = 'receive', queue = [], xhr = null, sending = false, cancelled = false;
async function request(path, options) {
  const response = await fetch(path, options);
  if (!response.ok) throw new Error(await response.text());
  return response;
}
function showTab(id) {
  tab = id;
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
  label.append(info); row.append(label,link);
  return row;
}
async function refresh() {
  try {
    const s = await (await request('/api/status')).json();
    el('device').textContent = s.device;
    el('connection').textContent = s.authenticated ? '● Terhubung' : 'Menunggu kode';
    el('login').hidden = s.authenticated;
    el('workspace').hidden = !s.authenticated;
    if (!s.authenticated) { el('shared').value = ''; el('files').replaceChildren(); return; }
    document.querySelector('[data-tab=clip]').hidden = !s.clipboard;
    el('logout').hidden = !s.clipboard;
    if (!s.clipboard && tab==='clip') showTab('receive');
    el('pick').disabled = el('gallery').disabled = !s.uploads || sending;
    el('upload').disabled = !s.uploads || sending || !queue.length;
    el('sendhelp').textContent = s.uploads ? 'Pilih dokumen atau media yang ingin dikirim.' : 'Aktifkan izin unggah di desktop untuk menerima file.';
    if (tab === 'receive') {
      const files = s.downloads ? await (await request('/api/files')).json() : [];
      el('files').replaceChildren(...files.map(fileRow));
      if (!files.length) el('files').textContent = s.downloads ? 'Belum ada file yang dibagikan.' : 'Unduhan dinonaktifkan di desktop.';
      el('zip').hidden = !files.length;
    }
    if (tab === 'clip') {
      const value = await (await request('/api/clipboard')).text();
      if (el('shared').value !== value) el('shared').value = value;
    }
  } catch (error) {
    el('connection').textContent = 'Koneksi terputus';
    el('workspace').hidden = true;
    el('shared').value = '';
    note(error.message);
  }
}
for (const b of document.querySelectorAll('[data-tab]')) b.onclick = () => { showTab(b.dataset.tab); refresh(); };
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
el('copy').onclick = async () => {
  try { await navigator.clipboard.writeText(el('shared').value); note('Teks disalin.'); }
  catch { el('shared').focus(); el('shared').select(); note(document.execCommand('copy') ? 'Teks disalin.' : 'Pilih Salin pada teks yang disorot.'); }
};
showTab(tab);
(async function poll() { await refresh(); setTimeout(poll,2500); })();
