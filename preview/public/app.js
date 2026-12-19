import {MediaPreloader} from './preload.js';
import {groupThreads,threadKey} from './groups.js';
import {createLibrary} from './library.js';
import {parseBoards, addBoard, removeBoard, moveBoard} from './boards.js';
import {pinWatch, unseen, applyPulse, markSeen} from './watches.js';
const preloader=new MediaPreloader();
const $ = selector => document.querySelector(selector);
const icons = {
  list:'<path d="M9 5h12M9 12h12M9 19h12M3 5h1M3 12h1M3 19h1"/>',
  close:'<path d="M5 5l14 14M5 19L19 5"/>',
  grid:'<rect x="3" y="3" width="7" height="7" rx="1"/><rect x="14" y="3" width="7" height="7" rx="1"/><rect x="3" y="14" width="7" height="7" rx="1"/><rect x="14" y="14" width="7" height="7" rx="1"/>',
  bookmark:'<path d="M6 4h12v17l-6-4-6 4z"/>',plus:'<path d="M12 5v14M5 12h14"/>',
  arrow:'<path d="m14 5-7 7 7 7"/>',down:'<path d="m5 9 7 7 7-7"/>',up:'<path d="m5 15 7-7 7 7"/>',
  download:'<path d="M12 3v12m-5-5 5 5 5-5M4 16v5h16v-5"/>',
  volume:'<path d="m11 4-6 5H2v6h3l6 5zM15 8c3 2 3 6 0 8m3-11c5 4 5 10 0 14"/>',
  mute:'<path d="m11 4-6 5H2v6h3l6 5zM16 9l6 6m0-6-6 6"/>',
  expand:'<path d="M8 3H3v5m13-5h5v5M3 16v5h5m13-5v5h-5"/>',
  chat:'<path d="M21 11a8 8 0 0 1-8 8H8l-5 3v-7a8 8 0 0 1 8-12h2a8 8 0 0 1 8 8Z"/>',
  play:'<path d="m8 4 13 8-13 8z"/>',pause:'<path d="M8 4v16M16 4v16"/>',
  refresh:'<path d="M20 8a9 9 0 1 0 0 8M20 3v5h-5"/>',image:'<rect x="3" y="3" width="18" height="18" rx="2"/><circle cx="8" cy="8" r="2"/><path d="m21 15-6-6-9 12"/>',
  trash:'<path d="M3 6h18M9 6V3h6v3M5 6l1 15h12l1-15M10 10v7m4-7v7"/>',more:'<circle cx="5" cy="12" r="1"/><circle cx="12" cy="12" r="1"/><circle cx="19" cy="12" r="1"/>',
  check:'<path d="m4 12 5 5L20 6"/>',search:'<circle cx="10" cy="10" r="6"/><path d="m15 15 6 6"/>',
  settings:'<circle cx="12" cy="12" r="3"/><path d="M12 3v2M12 19v2M3 12h2M19 12h2M5.6 5.6l1.4 1.4M17 17l1.4 1.4M18.4 5.6 17 7M7 17l-1.4 1.4"/>'
};
const icon = name => `<svg viewBox="0 0 24 24" aria-hidden="true">${icons[name]||icons.grid}</svg>`;
const escape = value => String(value??'').replace(/[&<>"']/g, c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const plain = html => { const d = new DOMParser().parseFromString(html||'','text/html'); return d.body.textContent.trim(); };
const mediaUrl = post => `/media/${post.board}/${post.tim}${post.ext}`;
const thumbnail = post => `/media/${post.board}/${post.tim}s.jpg`;
const key = post => `${post.board}_${post.no}`;
const bytes = n => n>=1048576?`${(n/1048576).toFixed(1)} MB`:`${Math.round(n/1024)} KB`;
const main = $('#main'), app = $('#app');
const state = {tab:'browse',board:localStorage.getItem('board')||'wsg',chosen:parseBoards(localStorage.getItem('chosenBoards')),boards:[],threads:[],limit:24,feed:null,index:0,saved:[],history:[],libraryThread:'',libraryMode:'saved',watchedFilter:'all',selecting:false,selected:new Set(),muted:true,fill:false,loading:false,threadLoading:false,queue:[],job:null,failed:[],allowAdult:localStorage.getItem('adult')==='true',theme:localStorage.getItem('theme')||'dark',autoplay:localStorage.getItem('autoplay')==='true',autoplayThreads:localStorage.getItem('autoplayThreads')==='true',watches:JSON.parse(localStorage.getItem('watchedThreads')||'[]'),archive:false,archiveIds:[],holdAutoplay:false,grid:false,gridPick:false,gridSelected:new Set(),chrome:true};
let listView = localStorage.getItem('catalogView') === 'list';
const scrollMemory=new Map(),boardSnapshots=new Map(),threadPositions=new Map();
let lastThreadMove=-Infinity;
function routeKey(){return `${app.classList.contains('phone')?'phone':'desktop'}:${state.tab==='browse'?'board:'+state.board+':'+listView:state.libraryMode==='history'?'history':'saved:'+(state.libraryThread||'threads')}`;}
function rememberScroll(){if(state.feed)return;scrollMemory.set(routeKey(),{windowY:window.scrollY,mainY:main.scrollTop});if(state.tab==='browse'&&!state.loading&&state.threads.length)boardSnapshots.set(state.board,{threads:state.threads,limit:state.limit,filter:$('#thread-search')?.value||''});}
function restoreScroll(){const route=routeKey(),position=scrollMemory.get(route)||{windowY:0,mainY:0};const apply=()=>{if(!state.feed&&routeKey()===route){window.scrollTo(0,position.windowY);main.scrollTop=position.mainY;}};apply();requestAnimationFrame(apply);}
function resumeIndex(files){const wanted=threadPositions.get(threadKey(files[0]));return Math.max(0,files.findIndex(p=>key(p)===wanted));}
let requestGeneration=0, mediaGeneration=0, blobUrl=null, toastTimer, lastMove=-Infinity, wheelDelta=0, wheelX=0, wheelTimer,viewTimer,activePost=null;
const database = new Promise((resolve,reject)=>{
  const req=indexedDB.open('chanflow-vault',3);
  req.onupgradeneeded=()=>{if(!req.result.objectStoreNames.contains('excluded'))req.result.createObjectStore('excluded');if(!req.result.objectStoreNames.contains('media'))req.result.createObjectStore('media',{keyPath:'key'});if(!req.result.objectStoreNames.contains('history'))req.result.createObjectStore('history',{keyPath:'key'});};
  req.onsuccess=()=>resolve(req.result); req.onerror=()=>reject(req.error);
});
async function stored(operation, value, table='media') {
  const db=await database;
  return new Promise((resolve,reject)=>{
    const tx=db.transaction(table,operation==='getAll'?'readonly':'readwrite');
    const store=tx.objectStore(table); const req=operation==='getAll'||operation==='clear'?store[operation]():store[operation](value);
    tx.oncomplete=()=>resolve(req.result); tx.onerror=()=>reject(tx.error); tx.onabort=()=>reject(tx.error||new Error('Storage unavailable'));
  });
}
async function refreshSaved(){state.saved=(await stored('getAll')).sort((a,b)=>b.savedAt-a.savedAt);$('.saved-count').textContent=state.saved.length;}
async function refreshHistory(){state.history=(await stored('getAll',null,'history')).sort((a,b)=>b.watchedAt-a.watchedAt);}
async function recordWatch(post,position=0,duration=0){
  const {blob,thumb,...metadata}=post;
  const row={...metadata,key:key(post),watchedAt:Date.now(),position,duration};
  const old=state.history.findIndex(p=>p.key===row.key);if(old>=0)state.history.splice(old,1);state.history.unshift(row);
  const removed=state.history.splice(200);try{await stored('put',row,'history');for(const p of removed)await stored('delete',p.key,'history');}catch{}
}
async function deleteSavedKeys(keys){const db=await database;return new Promise((resolve,reject)=>{const tx=db.transaction(['media','excluded'],'readwrite');for(const k of keys){tx.objectStore('media').delete(k);tx.objectStore('excluded').put(k,k)};tx.oncomplete=resolve;tx.onerror=()=>reject(tx.error);});}
function toast(text){$('#toast').textContent=text;$('#toast').classList.add('visible');clearTimeout(toastTimer);toastTimer=setTimeout(()=>$('#toast').classList.remove('visible'),3500);}
function svgAll(){document.querySelectorAll('[data-icon]').forEach(e=>e.innerHTML=icon(e.dataset.icon));}
function dialog(html){$('#dialog-content').innerHTML=html;$('#dialog').showModal();}
$('#dialog-close').onclick=()=>$('#dialog').close();
$('#dialog').addEventListener('click',event=>{if(event.target===$('#dialog')){const r=$('#dialog').getBoundingClientRect();if(event.clientX<r.left||event.clientX>r.right||event.clientY<r.top||event.clientY>r.bottom)$('#dialog').close();}});
$('#phone-size').onclick=()=>{app.classList.add('phone');$('#phone-size').classList.add('selected');$('#desktop-size').classList.remove('selected');};
$('#desktop-size').onclick=()=>{app.classList.remove('phone');$('#desktop-size').classList.add('selected');$('#phone-size').classList.remove('selected');};
document.querySelectorAll('[data-tab]').forEach(e=>e.onclick=()=>navigate(e.dataset.tab));
$('#all-boards').onclick=showBoards;$('#open-settings').onclick=showSettings;
matchMedia('(prefers-color-scheme: dark)').addEventListener('change',()=>{if(state.theme==='system')applyTheme('system');});
document.querySelector('.brand').onclick=e=>{e.preventDefault();navigate('browse');};

async function api(path,signal){
  const response=await fetch(`/api/${path}`,{signal});
  if(!response.ok){const error=await response.json().catch(()=>({}));throw new Error(error.error||`Connection failed (${response.status}).`);}
  return response.json();
}
function saveChosen(){localStorage.setItem('chosenBoards', JSON.stringify(state.chosen));}
function saveWatches(){localStorage.setItem('watchedThreads', JSON.stringify(state.watches));}
function shortBoards(){
  const known=new Set(state.boards.map(b=>b.board));
  return state.chosen.filter(id=>!known.size||known.has(id)).map(id=>state.boards.find(b=>b.board===id)).filter(b=>b&&(b.ws_board||state.allowAdult));
}
function sidebar(){
  $('#board-shortcuts').innerHTML=shortBoards().map(b=>`<button class="board-shortcut ${state.board===b.board?'selected':''}" data-board="${b.board}"><b>/${b.board}/</b><span>${escape(b.title)}</span></button>`).join('');
  $('#board-shortcuts').querySelectorAll('[data-board]').forEach(e=>e.onclick=()=>chooseBoard(e.dataset.board));
  document.querySelectorAll('.nav-item').forEach(e=>e.classList.toggle('active',e.dataset.tab===state.tab));
}
function clearMedia(){clearTimeout(viewTimer);mediaGeneration++;if(activePost)threadPositions.set(threadKey(activePost),key(activePost));main.querySelectorAll('video').forEach(v=>{if(v.currentTime>=2&&activePost)recordWatch(activePost,v.currentTime,Number.isFinite(v.duration)?v.duration:0);v.pause();v.removeAttribute('src');v.load();});activePost=null;if(blobUrl){URL.revokeObjectURL(blobUrl);blobUrl=null;}}
function navigate(tab,remember=true){exitClean();if(remember)rememberScroll();requestGeneration++;clearMedia();clearTileUrls();preloader.cancel();state.feed=null;state.threadLoading=false;state.tab=tab;app.classList.remove('feed-mode');sidebar();if(tab==='saved')renderSaved();else renderBrowse();}
async function chooseBoard(id,refresh=false){rememberScroll();state.chosen=addBoard(state.chosen,id);saveChosen();state.board=id;state.archive=false;localStorage.setItem('board',id);const cached=boardSnapshots.get(id);state.threads=cached&&!refresh?cached.threads:[];state.limit=cached?.limit||24;state.loading=!cached||refresh;navigate('browse',false);if(cached&&!refresh)return;const generation=++requestGeneration;
  try{const pages=await api(`${id}/catalog.json`);if(generation!==requestGeneration)return;state.threads=pages.flatMap(p=>p.threads);state.loading=false;renderBrowse();probeArchive(id);}
  catch(e){if(generation!==requestGeneration)return;state.loading=false;renderBrowse(e.message);}
}
function catalogCard(t) {
  const board=t.board||state.board;
  const caption=plain(t.com);
  const title=plain(t.sub)||caption.split('\n')[0].slice(0,100)||`Thread #${t.no}`;
  const files=(t.images||0)+(t.tim?1:0);
  const watch=state.watches.find(item=>item.board===board&&item.thread===t.no);
  const tag=watch&&unseen(watch)?'New replies':board!==state.board?`/${board}/`:!files?'Text thread':'';
  return `<article class="catalog-item ${t.tim?'has-cover':'text-only'}" data-source="${board}">
    <button class="thread-card" data-thread="${t.no}">
      ${t.tim?`<div class="thread-cover"><img src="/media/${board}/${t.tim}s.jpg" alt="" loading="lazy" decoding="async"></div>`:''}
      <div class="thread-title">${tag?`<span class="thread-tag">${escape(tag)}</span>`:''}
        <h3>${escape(title)}</h3>
        ${caption&&caption!==title?`<p>${escape(caption.slice(0,320))}</p>`:''}
      </div>
    </button>
    <div class="catalog-actions">
      <button data-read="${t.no}" aria-label="Read thread, ${t.replies||0} replies">${icon('chat')}${t.replies||0}</button>
      ${files?`<span title="${files} files">${icon(t.ext==='.webm'?'play':'image')}${files}</span>`:''}
      <button data-options="${t.no}" aria-label="Options for thread ${t.no}">${icon('more')}</button>
    </div>
  </article>`;
}

function renderBrowse(error=''){
  const catalog=state.threads.filter(t=>!hiddenThreads.has((t.board||state.board)+'_'+t.no));
  const b=state.boards.find(b=>b.board===state.board);
  const query=boardSnapshots.get(state.board)?.filter||'';
  const modeLabel=listView?'Show gallery':'Show list';
  main.innerHTML=`<header class="page-top board-masthead">
    <div class="board-title"><h1>${escape(b?.title||`/${state.board}/`)}</h1>
      <p>${state.archive?'Archived threads':state.threads.length?`${state.threads.length} active threads`:''}${b?.ws_board?' · SFW':''}</p>
    </div>
    <div class="mast-actions">
      <button class="text-button" id="hidden-threads" ${hiddenThreads.size?'':'hidden'}>Hidden threads</button>
      <button id="topic-toggle" aria-label="Search topics" title="Search topics" aria-expanded="${Boolean(query)}">${icon('search')}</button>
      <button id="view-toggle" aria-label="${modeLabel}" title="${modeLabel}">${icon(listView?'grid':'list')}</button>
      <button id="refresh-board" title="Refresh threads" aria-label="Refresh threads">${icon('refresh')}</button>
    </div>
    </header>
    <div class="board-scroller"><div class="board-row">${shortBoards().map(b=>`<button class="board-chip ${b.board===state.board?'selected':''}" data-board="${b.board}"><strong>/${b.board}/</strong></button>`).join('')}</div>${state.hasArchive&&!state.archive?'<button class="board-chip" id="open-archive">Archive</button>':''}${state.archive?'<button class="board-chip" id="close-archive">Live</button>':''}<button class="board-chip" id="more-boards">${icon('plus')}</button></div>
    <div class="section-heading" ${query?'':'hidden'}><label class="search-field">${icon('search')}<input class="thread-search" id="thread-search" placeholder="${state.archive?'Search the archive…':'Search topics…'}" aria-label="Filter threads"></label>${state.archive?'':'<button class="text-button" id="search-all">Search my boards</button>'}</div>
    ${!state.chosen.length?`<div class="empty-state"><h2>Add a board</h2><p>Your shortcuts are empty. Add the boards you actually read.</p><button class="primary" id="add-board-empty">Find a board</button></div>`:error?`<div class="error-message">${escape(error)} <button class="text-button" id="retry-board">Try again</button></div>`:state.loading?'<div class="loading-state"><span class="spinner"></span>Loading threads…</div>':!catalog.length?'<div class="empty-state"><h2>No threads to show</h2><p>Choose another board or refresh to try again.</p></div>':`<div class="thread-grid ${listView?'reading-list':'gallery'}">${catalog.slice(0,state.limit).map(catalogCard).join('')}</div>${state.limit<catalog.length?'<button id="load-more" class="load-more">Show more threads</button>':''}`}`;
  $('#view-toggle').onclick=()=>{
    rememberScroll();
    listView=!listView;
    localStorage.setItem('catalogView',listView?'list':'gallery');
    renderBrowse();
    $('#view-toggle').focus({preventScroll:true});
  };
  const search=$('#thread-search');
  const toggle=$('#topic-toggle');
  function showSearch(open) {
    main.querySelector('.section-heading').hidden=!open;
    toggle.setAttribute('aria-expanded',String(open));
    toggle.innerHTML=icon(open?'close':'search');
    if(open) search.focus();
    else {
      search.value='';
      search.dispatchEvent(new Event('input'));
      rememberScroll();
      toggle.focus();
    }
  }
  toggle.onclick=()=>showSearch(toggle.getAttribute('aria-expanded')!=='true');
  search.onkeydown=event=>{if(event.key==='Escape')showSearch(false);};
  main.querySelectorAll('[data-board]').forEach(e=>e.onclick=()=>chooseBoard(e.dataset.board));
  $('#more-boards').setAttribute('aria-label','Find a board');$('#more-boards').onclick=showBoards;
  $('#open-archive')?.addEventListener('click',openArchive);$('#close-archive')?.addEventListener('click',()=>{state.archive=false;renderBrowse();});
  $('#add-board-empty')?.addEventListener('click',showBoards);
  $('#search-all')?.addEventListener('click',searchMyBoards);
  $('#hidden-threads').onclick=showHidden;
  main.querySelectorAll('[data-read]').forEach(button=>button.onclick=()=>discussion(button.closest('article').dataset.source, Number(button.dataset.read)));
  main.querySelectorAll('[data-options]').forEach(button=>button.onclick=()=>{
    const id=Number(button.dataset.options);
    const title=button.closest('article').querySelector('h3').textContent;
    const board=button.closest('article').dataset.source;
    const thread=catalog.find(t=>t.no===id&&(t.board||state.board)===board);
    const watched=state.watches.some(item=>item.board===board&&item.thread===id);
    dialog(`<h2>${escape(title)}</h2><div class="dialog-actions"><button class="secondary" data-hide="${id}">Hide thread</button><button class="primary" id="watch-catalog">${watched?'Stop watching':'Watch thread'}</button></div>`);
    $('#watch-catalog').onclick=()=>{
      const replies=thread.replies||0, images=thread.images||0;
      state.watches=watched?state.watches.filter(item=>item.board!==board||item.thread!==id)
        :pinWatch(state.watches,{board,thread:id,title,replies,images,seenReplies:replies,seenImages:images,dead:false,archived:state.archive});
      saveWatches();
      $('#dialog').close();
      toast(watched?'Stopped watching this thread.':'Watching this thread.');
    };
    $('#dialog [data-hide]').onclick=()=>{ $('#dialog').close(); hideThread(id,board); };
  });
  $('#refresh-board').onclick=()=>chooseBoard(state.board,true);$('#retry-board')?.addEventListener('click',()=>chooseBoard(state.board,true));
  $('#load-more')?.addEventListener('click',()=>{rememberScroll();state.limit+=24;const view=boardSnapshots.get(state.board);if(view)view.limit=state.limit;renderBrowse();});
  main.querySelectorAll('[data-thread]').forEach(e=>e.onclick=()=>{
    const id=Number(e.dataset.thread), board=e.closest("article").dataset.source;
    const thread=catalog.find(t=>t.no===id&&(t.board||state.board)===board);
    if(thread && !thread.tim && !thread.images) discussion(board,id);
    else openThread(id,false,thread.board||state.board);
  });
  $('#thread-search').oninput=e=>{const q=e.target.value.toLowerCase();let shown=0;main.querySelectorAll('.catalog-item').forEach(item=>{const card=item.querySelector('.thread-card');const title=card.querySelector('h3');const original=title.dataset.title||title.textContent;title.dataset.title=original;const safe=q.replace(/[.*+?^${}()|[\]\\]/g,'\\$&');title.innerHTML=q?escape(original).replace(new RegExp(safe,'ig'),m=>`<mark class="hit">${m}</mark>`):escape(original);const hit=!q||`${original} ${card.textContent}`.toLowerCase().includes(q);item.hidden=!hit;if(hit)shown++;});$('#topic-empty')?.remove();if(q&&!shown){main.insertAdjacentHTML('beforeend','<div class="empty-state" id="topic-empty"><h2>No matching threads</h2><p>Nothing in this list mentions that.</p><button class="primary" id="clear-topic">Clear search</button></div>');$('#clear-topic').onclick=()=>{$('#thread-search').value='';$('#thread-search').oninput({target:$('#thread-search')});};}};
  if(query) toggle.innerHTML=icon('close');
  $('#thread-search').value=query;$('#thread-search').oninput({target:$('#thread-search')});
  sidebar();restoreScroll();
}
function showBoards(){
  const origin={windowY:window.scrollY,mainY:main.scrollTop};
  const restoreOrigin=()=>{window.scrollTo(0,origin.windowY);main.scrollTop=origin.mainY;};
  dialog(`<h2>Your boards</h2><p>Only these boards stay in the shortcuts. Search to add another, then reorder or remove them.</p><input class="board-search" id="board-search" placeholder="Search boards…" aria-label="Search boards"><label class="adult-option"><input type="checkbox" id="adult-boards" ${state.allowAdult?'checked':''}>Show adult boards (18+)</label><div class="board-results" id="board-results"></div>`);
  const draw=()=>{const q=$('#board-search').value.toLowerCase();const pool=q?state.boards.filter(b=>(b.ws_board||state.allowAdult)&&`${b.board} ${b.title}`.toLowerCase().includes(q)):state.chosen.map(id=>state.boards.find(b=>b.board===id)||{board:id,title:id,ws_board:1}).filter(b=>b.ws_board||state.allowAdult);$('#board-results').innerHTML=pool.map(b=>{const kept=!q&&state.chosen.includes(b.board);return `<div class="board-manage"><button class="board-result" data-id="${b.board}"><b>/${b.board}/</b><span>${escape(b.title)}${b.ws_board?'':' (18+)'}</span></button>${kept?`<button data-up="${b.board}" aria-label="Move /${b.board}/ up">↑</button><button data-down="${b.board}" aria-label="Move /${b.board}/ down">↓</button><button data-remove="${b.board}" aria-label="Remove /${b.board}/">×</button>`:''}</div>`;}).join('')||'<p>No boards match that search.</p>';
    $('#board-results').querySelectorAll('.board-result').forEach(e=>e.onclick=()=>{$('#dialog').close();restoreOrigin();chooseBoard(e.dataset.id);});
    $('#board-results').querySelectorAll('[data-up]').forEach(e=>e.onclick=()=>{state.chosen=moveBoard(state.chosen,e.dataset.up,-1);saveChosen();draw();});
    $('#board-results').querySelectorAll('[data-down]').forEach(e=>e.onclick=()=>{state.chosen=moveBoard(state.chosen,e.dataset.down,1);saveChosen();draw();});
    $('#board-results').querySelectorAll('[data-remove]').forEach(e=>e.onclick=()=>{state.chosen=removeBoard(state.chosen,e.dataset.remove);saveChosen();if(state.board===e.dataset.remove){if(state.chosen.length)chooseBoard(state.chosen[0]);else{state.board='';renderBrowse();}}$('#dialog').close();showBoards();});
  };
  $('#board-search').oninput=draw;$('#adult-boards').onchange=e=>{state.allowAdult=e.target.checked;localStorage.setItem('adult',String(state.allowAdult));draw();};draw();$('#board-search').focus({preventScroll:true});restoreOrigin();
}
async function openArchive(){
  state.archive=true;state.loading=true;renderBrowse();
  try{const body=await api(`${state.board}/archive.json`);state.archiveIds=body.threads||[];state.threads=state.archiveIds.slice(0,40).map(id=>({no:id,sub:`Thread #${id}`,com:'',replies:0,images:0}));state.loading=false;renderBrowse();loadArchiveTitles();}
  catch(e){state.archive=false;state.hasArchive=false;state.loading=false;renderBrowse(e.message);}
}
async function loadArchiveTitles(){
  const board=state.board;const ids=state.archiveIds.slice(0,20);
  for(const id of ids){if(state.board!==board||!state.archive)return;try{const {posts}=await api(`${board}/thread/${id}.json`);const op=posts[0];const title=plain(op.sub)||plain(op.com).slice(0,100)||`Thread #${id}`;const row=state.threads.find(t=>t.no===id);if(row){row.sub=title;row.com=plain(op.com);row.replies=op.replies||0;row.images=op.images||0;row.tim=op.tim;row.tn_w=op.tn_w;row.tn_h=op.tn_h;}if(state.archive&&state.board===board)renderBrowse();}catch{}}
}
async function searchMyBoards(){
  const q=($('#thread-search')?.value||'').trim().toLowerCase();if(!q)return;state.loading=true;renderBrowse();
  const hits=[];for(const id of state.chosen){try{const pages=await api(`${id}/catalog.json`);for(const page of pages)for(const thread of page.threads){const title=`${plain(thread.sub)} ${plain(thread.com)}`.toLowerCase();if(title.includes(q))hits.push({...thread,board:id,com:`/${id}/ ${plain(thread.com)}`});}}catch{}}
  state.threads=hits;state.loading=false;state.limit=Math.max(24,hits.length);renderBrowse();
}
async function probeArchive(id){try{const body=await api(`${id}/archive.json`);state.hasArchive=Array.isArray(body?.threads);}catch{state.hasArchive=false;}if(state.board!==id||state.feed||!state.hasArchive||$('#open-archive'))return;const more=$('#more-boards');if(!more)return;const button=document.createElement('button');button.className='board-chip';button.id='open-archive';button.textContent='Archive';button.onclick=openArchive;more.before(button);}
async function openThread(id,transition=false,board=state.board){
  if(!transition)rememberScroll();clearMedia();const generation=++requestGeneration;
  state.threadLoading=true;
  if(!transition)main.innerHTML='<div class="loading-state"><span class="spinner"></span>Opening the media feed…</div>';
  else $('#feed-stage').insertAdjacentHTML('beforeend','<div class="feed-loading" id="thread-loading"><span class="spinner"></span>Opening thread…</div>');
  try{
    const {posts}=await api(`${board}/thread/${id}.json`);if(generation!==requestGeneration)return;
    const {title,media}=threadMedia(posts,board,id);
    if(!media.length){toast('This thread has no supported media.');if(transition)renderFeed();else renderBrowse();return;}
    state.feed={media,title,posts,offline:false};state.index=resumeIndex(media);lastMove=-Infinity;state.threadLoading=false;renderFeed();
  }catch(e){if(generation!==requestGeneration)return;if(transition){toast(e.message);renderFeed();}else renderBrowse(e.message);}
  finally{if(generation===requestGeneration){state.threadLoading=false;$('#thread-loading')?.remove();}}
}
function threadMedia(posts,board,id){
    const title=plain(posts[0].sub)||plain(posts[0].com).slice(0,100)||`Thread #${id}`;
    const media=posts.filter(p=>p.tim&&!p.filedeleted&&['.jpg','.jpeg','.png','.gif','.webm','.mp4'].includes(p.ext)).map(p=>({...p,board,thread:id,title,caption:plain(p.com),filename:plain(p.filename)||String(p.no)}));
    return {title,media};
}
function rail(action,name,label,extra=''){return `<button class="rail-action ${extra}" data-action="${action}" aria-label="${label}"><span class="circle">${icon(name)}</span><span>${label}</span></button>`;}
function renderFeed(){
  if(!state.feed)return;
  clearMedia();const serial=mediaGeneration;const post=state.feed.media[state.index];activePost=post;const video=['.webm','.mp4'].includes(post.ext);const saved=state.saved.some(s=>s.key===key(post));
  app.classList.add('feed-mode');main.innerHTML=`<section class="feed-shell"><header class="feed-header"><button class="icon-button" id="back-feed" aria-label="Back">${icon('arrow')}</button><div><h2>${escape(state.feed.title)}</h2><p>${post.blob?'Saved on this device':`/${post.board}/ · Thread #${post.thread}`}</p></div><button class="text-button thread-menu" id="thread-actions" aria-label="More options">${icon('more')}</button></header><div class="feed-stage ${state.fill?'fill':''}" id="feed-stage" tabindex="0" aria-label="Media feed. Swipe or use arrow keys to navigate.">
    ${video?`<video id="feed-video" playsinline loop ${state.muted?'muted':''} preload="auto" controlslist="nodownload" aria-label="${escape(post.filename)}"></video>`:'<img id="feed-image" alt="'+escape(post.filename)+'">'}<div class="feed-loading" id="media-loading"><span class="spinner"></span>Loading ${video?'video':'image'}…</div>
    <button id="exit-clean" aria-label="Exit fullscreen">×</button><div class="feed-rail">${video?rail("expand","expand","Expand"):""}${video?rail('volume',state.muted?'mute':'volume',state.muted?'Unmute':'Mute'):''}${rail('save',saved?'check':'download',saved?'Saved':'Save',saved?'saved':'')}${rail('post','chat','Discussion')}</div></div>
    <footer class="feed-caption"><div class="caption-text"><h3>${escape(post.filename)}${escape(post.ext)}</h3><p>${escape(post.caption||`${post.width||post.w||'?'} × ${post.height||post.h||'?'} · ${bytes(post.fsize||post.blob?.size||0)}`)}</p><span class="next-status" id="next-status"></span></div><button class="icon-button" id="media-options" aria-label="Media options">${icon('more')}</button><div class="feed-position"><button id="prev-media" class="icon-button" aria-label="Previous media">${icon('up')}</button><span class="position-label">${state.index+1} / ${state.feed.media.length}</span><button id="next-media" class="icon-button" aria-label="Next media">${icon('down')}</button></div></footer><div class="feed-hint">Scroll or press ↑ ↓ to browse${video?' · Click video to pause':''}</div></section>`;
  $('#back-feed').onclick=()=>navigate(state.tab);$('#prev-media').onclick=()=>move(-1);$('#next-media').onclick=()=>move(1);$('#thread-actions').onclick=threadActions;
  main.querySelector('.feed-header').insertAdjacentHTML('afterend','<div class="thread-navigation"><button class="text-button" id="prev-thread" aria-label="Previous thread">← Previous</button><span class="nav-hint">Threads</span><button class="text-button" id="next-thread" aria-label="Next thread">Next →</button></div>');
  $('#prev-thread').onclick=()=>switchThread(-1);$('#next-thread').onclick=()=>switchThread(1);
  const boardLink=main.querySelector('.feed-header p');boardLink.textContent=`/${post.board}/ / ${post.blob?'Saved on this device':'Thread #'+post.thread}`;boardLink.setAttribute('role','button');boardLink.tabIndex=0;boardLink.setAttribute('aria-label','Choose board');boardLink.onclick=showBoards;boardLink.onkeydown=e=>{if(e.key==='Enter'||e.key===' '){e.preventDefault();showBoards();}};
  if(!state.feed.offline&&!state.feed.history){const batch=document.createElement('button');batch.className='text-button batch-save';batch.setAttribute('aria-label','Save whole thread');batch.title='Save whole thread';batch.innerHTML=icon('download')+'<span>Save thread</span>';batch.onclick=threadActions;$('#thread-actions').before(batch);}
  main.querySelectorAll('[data-action]').forEach(e=>e.onclick=event=>{event.stopPropagation();const action=e.dataset.action;if(action==='save')savePosts([post]);if(action==='volume'){state.muted=!state.muted;const v=$('#feed-video');if(v)v.muted=state.muted;e.innerHTML=`<span class="circle">${icon(state.muted?'mute':'volume')}</span><span>${state.muted?'Unmute':'Mute'}</span>`;e.setAttribute('aria-label',state.muted?'Unmute':'Mute');}if(action==='post')discussion(post.board,post.thread,post.no,state.feed.posts);if(action==='expand')enterClean();});
  $('#media-options').onclick=()=>{
    dialog(`<h2>Media options</h2><div class="dialog-actions"><button class="secondary" id="fit-media" aria-label="${state.fill?'Fit':'Fill'}">${state.fill?'Fit to screen':'Fill screen'}</button><button class="secondary" id="watch-thread">${state.watches.some(item=>item.board===post.board&&item.thread===post.thread)?'Stop watching':'Watch thread'}</button>${post.blob?'<button class="secondary danger" id="remove-media">Delete saved file</button>':''}</div>`);
    $('#fit-media').onclick=()=>{state.fill=!state.fill;$('#feed-stage').classList.toggle('fill',state.fill);$('#dialog').close();};
    $('#watch-thread').onclick=()=>{const exists=state.watches.some(item=>item.board===post.board&&item.thread===post.thread);state.watches=exists?state.watches.filter(item=>!(item.board===post.board&&item.thread===post.thread)):pinWatch(state.watches,{board:post.board,thread:post.thread,title:state.feed.title,replies:state.feed.media.length,images:state.feed.media.length,seenReplies:state.feed.media.length,seenImages:state.feed.media.length,dead:false,archived:false});saveWatches();$('#dialog').close();toast(exists?'Stopped watching this thread.':'Watching this thread.');};
    $('#remove-media')?.addEventListener('click',()=>{ $('#dialog').close(); askDelete(post); });
  };
  $('#exit-clean').onclick=exitClean;
  const stage=$('#feed-stage');stage.onwheel=e=>{if(e.target.closest('.feed-rail'))return;e.preventDefault();clearTimeout(wheelTimer);wheelTimer=setTimeout(()=>{wheelDelta=0;wheelX=0;},120);if(Math.abs(e.deltaX)>Math.abs(e.deltaY)*1.3){wheelX+=e.deltaX;if(Math.abs(wheelX)>65){switchThread(wheelX>0?1:-1);wheelX=0;}}else{wheelDelta+=e.deltaY;if(Math.abs(wheelDelta)>45){move(wheelDelta>0?1:-1);wheelDelta=0;}}};
  let start=null;stage.ontouchstart=e=>{if(!e.target.closest('button'))start={x:e.touches[0].clientX,y:e.touches[0].clientY};};stage.ontouchend=e=>{if(!start)return;const dy=e.changedTouches[0].clientY-start.y,dx=e.changedTouches[0].clientX-start.x;start=null;if(Math.abs(dy)>55&&Math.abs(dy)>Math.abs(dx)*1.3)move(dy<0?1:-1);else if(Math.abs(dx)>65&&Math.abs(dx)>Math.abs(dy)*1.3)switchThread(dx<0?1:-1);};
  const buffered=post.blob||preloader.get(mediaUrl(post));
  const source=buffered?URL.createObjectURL(buffered):mediaUrl(post);if(buffered)blobUrl=source;
  const ready=()=>{if(serial!==mediaGeneration)return;$('#media-loading')?.remove();};
  const fail=()=>{if(serial!==mediaGeneration)return;ready();if(!$('#media-error'))stage.insertAdjacentHTML('beforeend','<div class="media-error" id="media-error">This file couldn’t be loaded. It may have expired, or this browser may not support its codec.<br><button class="secondary" id="retry-media">Retry</button></div>');$('#retry-media').onclick=renderFeed;};
  if(video){const v=$('#feed-video');let lastRecord=0;v.oncanplay=ready;v.onerror=fail;v.onloadedmetadata=()=>{const h=state.history.find(p=>p.key===key(post));if(h?.position>2&&h.position<v.duration-2)v.currentTime=h.position;};v.ontimeupdate=()=>{if(v.currentTime>=2&&performance.now()-lastRecord>5000){lastRecord=performance.now();recordWatch(post,v.currentTime,Number.isFinite(v.duration)?v.duration:0);}};v.onclick=()=>{if(v.paused)v.play().catch(()=>toast('Press play to start this video.'));else v.pause();};v.src=source;v.muted=state.muted;v.play().catch(()=>{ready();toast('Click the video to start playback.');});}
  else{const img=$('#feed-image');img.onload=()=>{ready();viewTimer=setTimeout(()=>{if(serial===mediaGeneration&&!document.hidden)recordWatch(post);},2000);};img.onerror=fail;img.src=source;}
  if(!post.blob){const next=state.feed.media[state.index+1];preloader.next(next&&!next.blob?mediaUrl(next):null,next?.fsize||0,()=>{if(serial===mediaGeneration&&$('#next-status'))$('#next-status').textContent='Next ready';});}
  wireViewer(stage, video, post, serial);
}
function wireViewer(stage, video, post, serial){
  const shell=stage.closest('.feed-shell');
  if(!localStorage.getItem('gestureHint')){shell.insertAdjacentHTML('beforeend','<div class="gesture-hint" id="gesture-hint"><p>Swipe or use the arrow keys for files and threads. Double-click the middle to save. Double-click the sides of a video to skip 10 seconds.</p><button class="primary" id="dismiss-hint">Got it</button></div>');$('#dismiss-hint').onclick=()=>{localStorage.setItem('gestureHint','1');$('#gesture-hint')?.remove();};}
  const auto=document.createElement('button');auto.className='text-button autoplay-toggle';auto.id='autoplay-toggle';auto.textContent=state.autoplay&&!state.holdAutoplay?'Autoplay on':'Autoplay';auto.setAttribute('aria-pressed',String(!!(state.autoplay&&!state.holdAutoplay)));auto.onclick=()=>{state.autoplay=!state.autoplay;state.holdAutoplay=false;localStorage.setItem('autoplay',String(state.autoplay));renderFeed();};
  const gridBtn=document.createElement('button');gridBtn.className='text-button';gridBtn.id='grid-toggle';gridBtn.setAttribute('aria-label','Show grid');gridBtn.textContent='Grid';gridBtn.onclick=()=>showGrid();
  $('#thread-actions').before(gridBtn);$('#thread-actions').before(auto);
  const v=$('#feed-video');
  if(v){v.loop=!(state.autoplay&&!state.holdAutoplay);v.onended=()=>{if(state.autoplay&&!state.holdAutoplay)startCountdown(advanceAuto);};}
  else if(state.autoplay&&!state.holdAutoplay){clearTimeout(viewTimer);viewTimer=setTimeout(()=>{if(serial===mediaGeneration&&state.autoplay&&!state.holdAutoplay)startCountdown(advanceAuto);},2500);}
  stage.ondblclick=e=>{if(e.target.closest('button'))return;const rect=stage.getBoundingClientRect();const x=e.clientX-rect.left;if(v&&x<rect.width/3){v.currentTime=Math.max(0,v.currentTime-10);flash('−10s');}else if(v&&x>rect.width*2/3){v.currentTime=Math.min((v.duration||1e9)-0.1,v.currentTime+10);flash('+10s');}else savePosts([post]);};
  const previousTouch=stage.ontouchend;stage.addEventListener('wheel',()=>{state.holdAutoplay=true;$('#up-next')?.remove();},{passive:true});
}
function flash(text){const node=document.createElement('div');node.className='save-pulse';node.textContent=text;$('#feed-stage')?.append(node);setTimeout(()=>node.remove(),700);}
function startCountdown(done){let left=3;$('#up-next')?.remove();const node=document.createElement('button');node.id='up-next';node.className='up-next';node.textContent=`Up next in ${left}. Tap to cancel.`;$('#feed-stage')?.append(node);node.onclick=()=>{state.holdAutoplay=true;clearInterval(node.timer);node.remove();};node.timer=setInterval(()=>{left--;if(left<=0){clearInterval(node.timer);node.remove();done();}else node.textContent=`Up next in ${left}. Tap to cancel.`;},1000);}
function advanceAuto(){if(!state.feed||state.holdAutoplay)return;if(state.index<state.feed.media.length-1){state.index++;renderFeed();}else if(state.autoplayThreads)switchThread(1);}
function showGrid(){
  const media=state.feed.media;const board=state.feed.media[0].board;
  dialog(`<h2>All files</h2><p>${state.gridPick?state.gridSelected.size+' selected.':'Long-press a thumbnail to select files, then save them together.'}</p><div class="media-grid">${media.map((p,i)=>`<button class="grid-tile ${state.gridSelected.has(key(p))?'selected':''}" data-index="${i}"><img src="${p.blob?URL.createObjectURL(p.blob):`/media/${p.board||board}/${p.tim}s.jpg`}" alt="${escape(p.filename)}">${p.ext==='.webm'||p.ext==='.mp4'?'<span>Video</span>':''}</button>`).join('')}</div><div class="dialog-actions">${state.gridPick?`<button class="primary" id="save-grid">Save selected</button>`:''}<button class="secondary" id="close-grid">Close</button></div>`);
  $('#close-grid').onclick=()=>{$('#dialog').close();state.gridPick=false;state.gridSelected.clear();};
  $('#save-grid')?.addEventListener('click',()=>{const posts=media.filter(p=>state.gridSelected.has(key(p)));savePosts(posts);state.gridPick=false;state.gridSelected.clear();$('#dialog').close();});
  $('#dialog').querySelectorAll('.grid-tile').forEach(tile=>{let timer;tile.onpointerdown=()=>{timer=setTimeout(()=>{state.gridPick=true;state.gridSelected.add(key(media[+tile.dataset.index]));showGrid();},450);};tile.onpointerup=()=>clearTimeout(timer);tile.onclick=()=>{const item=media[+tile.dataset.index];if(state.gridPick){state.gridSelected.has(key(item))?state.gridSelected.delete(key(item)):state.gridSelected.add(key(item));showGrid();}else{state.index=+tile.dataset.index;$('#dialog').close();renderFeed();}};});
}
const quoteStack=[];
function showQuotePreview(rows,id,nested=false){
  if(!nested) quoteStack.length=0;
  if(quoteStack[quoteStack.length-1]!==id) quoteStack.push(id);
  const row=rows.find(item=>item.id===id);const op=rows[0]?.id;const replies=rows.filter(item=>item.quotes.includes(id));
  let node=$('#quote-preview');if(!node){$('#dialog-content').insertAdjacentHTML('beforeend','<aside id="quote-preview" class="quote-preview"></aside>');node=$('#quote-preview');}
  node.innerHTML=`<strong>${id===op?'OP · ':''}>>${id}</strong>${row?.thumb?`<img src="${row.thumb}" alt="">`:''}${row?`<p>${escape(row.body)||'This post has no text.'}</p>`:'<p>This post is unavailable. It may have been deleted.</p>'}${(row?.quotes||[]).map(q=>`<button type="button" data-quote="${q}">${q===op?'>>'+q+' · OP':'>>'+q}</button>`).join('')}${(row?.cross||[]).map(link=>`<em>Cross-thread ${escape(link)}</em>`).join('')}<p>Replies: ${replies.length?replies.map(item=>'>>'+item.id).join(' '):'none'}</p><button type="button" id="back-preview">${quoteStack.length>1?'Back':'Close preview'}</button>`;
  node.querySelectorAll('[data-quote]').forEach(button=>button.onclick=event=>{event.stopPropagation();showQuotePreview(rows,Number(button.dataset.quote),true);});
  $('#back-preview').onclick=()=>{quoteStack.pop();if(!quoteStack.length)node.remove();else showQuotePreview(rows,quoteStack.pop(),true);};
}
function applyTheme(choice){state.theme=choice;localStorage.setItem('theme',choice);const systemDark=matchMedia('(prefers-color-scheme: dark)').matches;const resolved=choice==='system'?(systemDark?'dark':'light'):choice;document.documentElement.dataset.theme=resolved;document.documentElement.style.colorScheme=resolved==='light'?'light':'dark';}
function showSettings(){dialog(`<h2>Settings</h2><p>Appearance</p><div class="theme-options">${['dark','Dark','amoled','Black','light','Light','system','System'].reduce((html,item,i,all)=>i%2?html+`<button data-theme="${all[i-1]}" ${state.theme===all[i-1]?'aria-pressed="true"':''}>${item}</button>`:html,'')}</div><p>Autoplay is off until you turn it on. It advances after a file ends and can continue into the next thread.</p><label class="adult-option"><input type="checkbox" id="autoplay-setting" ${state.autoplay?'checked':''}>Autoplay files</label><label class="adult-option"><input type="checkbox" id="autoplay-threads" ${state.autoplayThreads?'checked':''}>Continue to the next thread</label><div class="dialog-actions"><button class="secondary" id="close-settings">Close</button></div>`);
  $('#dialog').querySelectorAll('[data-theme]').forEach(button=>button.onclick=()=>{applyTheme(button.dataset.theme);showSettings();});
  $('#autoplay-setting').onchange=e=>{state.autoplay=e.target.checked;state.holdAutoplay=false;localStorage.setItem('autoplay',String(state.autoplay));};
  $('#autoplay-threads').onchange=e=>{state.autoplayThreads=e.target.checked;localStorage.setItem('autoplayThreads',String(state.autoplayThreads));};
  $('#close-settings').onclick=()=>$('#dialog').close();
}
function move(delta){if(!state.feed||document.body.classList.contains('clean-video')||$('#dialog').open)return;const now=performance.now();if(now-lastMove<240)return;const index=state.index+delta;if(index<0||index>=state.feed.media.length){toast(index<0?'First item in this feed.':'You’ve reached the end of this thread.');return;}lastMove=now;state.index=index;renderFeed();}
async function switchThread(direction){
  if(!state.feed||document.body.classList.contains('clean-video')||state.threadLoading||$('#dialog').open||performance.now()-lastThreadMove<400)return;
  const post=state.feed.media[state.index];let candidates,next;
  if(state.feed.offline||state.feed.history){const available=groupThreads(state.feed.history?state.history:state.saved);candidates=(state.feed.threadOrder||available.map(g=>g.key)).map(id=>available.find(g=>g.key===id)).filter(g=>g&&g.board===post.board);const at=candidates.findIndex(g=>g.thread===post.thread);next=at>=0?candidates[at+direction]:null;}
  else{candidates=state.threads.filter(t=>(t.tim||t.images>0)&&!hiddenThreads.has(post.board+'_'+t.no));const at=candidates.findIndex(t=>t.no===post.thread);next=at>=0?candidates[at+direction]:null;}
  if(!next){toast(`${direction>0?'Last':'First'} thread on /${post.board}/.`);return;}
  lastThreadMove=performance.now();
  if(state.feed.history)openHistory(next.files,resumeIndex(next.files));
  else if(state.feed.offline)openSaved(next.files,resumeIndex(next.files));
  else await openThread(next.no,true);
}
document.addEventListener('keydown',e=>{if(document.body.classList.contains('clean-video')){if(e.key==='Escape')exitClean();return;}if(e.altKey||e.metaKey||e.ctrlKey||$('#dialog').open||['INPUT','TEXTAREA','SELECT'].includes(document.activeElement.tagName))return;if(e.key==='/'){e.preventDefault();showBoards();return;}if(!state.feed)return;if(e.key==='ArrowDown'||e.key==='ArrowUp'){e.preventDefault();move(e.key==='ArrowDown'?1:-1);}if((e.key==='ArrowLeft'||e.key==='ArrowRight')&&!e.repeat){e.preventDefault();switchThread(e.key==='ArrowRight'?1:-1);}if(e.key===' '&&$('#feed-video')){e.preventDefault();$('#feed-video').click();}if(e.key==='Escape')navigate(state.tab);});
document.addEventListener('visibilitychange',()=>{const video=$('#feed-video');if(!video)return;if(document.hidden)video.pause();else video.play().catch(()=>{});});
const hiddenThreads = new Set(JSON.parse(localStorage.getItem('hiddenThreads') || '[]'));
function persistHidden() {
  localStorage.setItem('hiddenThreads', JSON.stringify([...hiddenThreads]));
  renderBrowse();
}
function hideThread(id,board=state.board) {
  rememberScroll();
  const identity = board + '_' + id;
  hiddenThreads.add(identity);
  persistHidden();
  toast('Thread hidden. ');
  const undo = document.createElement('button');
  undo.textContent = 'Undo';
  undo.onclick = () => { hiddenThreads.delete(identity); persistHidden(); toast('Thread restored.'); };
  $('#toast').append(undo);
}
function showHidden() {
  dialog('<h2>Hidden threads</h2><div id="hidden-list"></div>');
  const list = $('#hidden-list');
  if (!hiddenThreads.size) list.textContent = 'No hidden threads.';
  for (const id of hiddenThreads) {
    const button = document.createElement('button');
    button.className = 'secondary';
    button.textContent = 'Restore /' + id.replace('_','/ #');
    button.onclick = () => { hiddenThreads.delete(id); persistHidden(); showHidden(); };
    list.append(button);
  }
}
function enterClean() {
  document.body.classList.add('clean-video');
  $('#exit-clean').focus({preventScroll:true});
  $('#feed-stage').requestFullscreen?.().catch(()=>{});
}
function exitClean() {
  if (!document.body.classList.contains('clean-video')) return;
  document.body.classList.remove('clean-video');
  if (document.fullscreenElement) document.exitFullscreen().catch(()=>{});
  document.querySelector('[data-action=expand]')?.focus({preventScroll:true});
}
document.addEventListener('fullscreenchange', () => { if (!document.fullscreenElement) exitClean(); });

async function updateThread(folder) {
  dialog('<h2>Update saved thread</h2><div id="thread-update">Checking thread…</div>');
  const panel = $('#thread-update');
  try {
    const {posts} = await api(folder.board+'/thread/'+folder.thread+'.json');
    const {media} = threadMedia(posts,folder.board,folder.thread);
    const excluded = new Set(await stored('getAll',null,'excluded'));
    const saved = new Set(state.saved.map(key));
    const missing = media.filter(post=>!saved.has(key(post)));
    const fresh = missing.filter(post=>!excluded.has(key(post)));
    if (!panel.isConnected || !$('#dialog').open) return;
    const liveKeys = new Set(media.map(key));
    const unavailable = folder.files.filter(p=>!liveKeys.has(key(p))).length;
    panel.innerHTML = '<p>'+folder.files.length+' saved · '+fresh.length+' new · '+unavailable+' unavailable online</p>';
    const restore = document.createElement('input');
    restore.type = 'checkbox';
    if (missing.length > fresh.length) {
      const label = document.createElement('label');
      label.append(restore,' Restore previously deleted files');
      panel.append(label);
    }
    const save = document.createElement('button');
    save.className='primary';
    const selected = () => restore.checked ? missing : fresh;
    const draw = () => {
      save.disabled = !selected().length;
      const n = selected().length;
      save.textContent = n ? 'Download '+n+(n===1?' file':' files') : 'Up to date';
    };
    restore.onchange=draw;
    save.onclick=()=>{savePosts(selected());$('#dialog').close();};
    draw(); panel.append(save);
  } catch (error) { panel.textContent=error.message; }
}
async function discussion(board,thread,focus=null,loaded=null) {
  const video = $('#feed-video');
  if (video && !video.paused) {
    video.pause();
    $('#dialog').addEventListener('close', () => {
      if (video.isConnected && !document.hidden) video.play().catch(()=>{});
    }, {once:true});
  }
  dialog(`<h2>Discussion</h2><p class="dialog-kicker">/${escape(board)}/ · #${Number(thread)}</p><div id="discussion">Loading posts…</div>`);
  const panel=$('#discussion');
  try {
    const posts=loaded || (await api(board+'/thread/'+thread+'.json')).posts;
    if (!panel.isConnected || !$('#dialog').open) return;
    const rows=posts.map(p=>{
      const html=new DOMParser().parseFromString(p.com||'', 'text/html');
      for (const br of html.querySelectorAll('br')) br.replaceWith('\n');
      const quotes=[...html.querySelectorAll('a[href]')].map(a=>/^#p(\d+)$/.exec(a.getAttribute('href'))).filter(Boolean).map(m=>Number(m[1]));
      const cross=[...(p.com||'').matchAll(/boards\.4chan\.org\/([a-z0-9]+)\/thread\/(\d+)/g)].filter(m=>!(m[1]===board&&Number(m[2])===Number(thread))).map(m=>`>>>/${m[1]}/${m[2]}`);
      return {id:p.no,name:plain(p.name)||'Anonymous',body:html.body.textContent,quotes:[...new Set(quotes)],cross:[...new Set(cross)],thumb:p.tim&&!p.filedeleted?`/media/${board}/${p.tim}s.jpg`:''};
    });
    const ids=new Set(rows.map(row=>row.id));
    function draw(full,jump=null) {
      const visible=full?rows:rows.filter(row=>row.id===focus||row.quotes.includes(focus));
      panel.innerHTML='<nav class="discussion-tabs">'+(focus?'<button id="replies-tab">Replies to post</button>':'')+'<button id="full-tab">Full thread</button><button id="refresh-posts">Refresh</button></nav><div class="discussion-list"></div>';
      const list=panel.querySelector('.discussion-list');
      for(const row of visible) {
        const article=document.createElement('article');
        article.id='discussion-'+row.id;
        article.innerHTML='<small>'+escape(row.name)+' · #'+Number(row.id)+(row.id===rows[0]?.id?' · OP':'')+'</small><p>'+escape(row.body)+'</p>';
        const replied=rows.filter(item=>item.quotes.includes(row.id)).map(item=>item.id);
        if(replied.length){const line=document.createElement('p');line.className='reply-line';line.textContent='Replies: '+replied.map(id=>'>>'+id).join(' ');article.append(line);}
        for(const linkText of row.cross||[]){const note=document.createElement('em');note.textContent='Cross-thread '+linkText;article.append(note);}
        for(const quote of row.quotes) {
          const link=document.createElement('button');
          link.textContent='>>'+quote+(quote===rows[0]?.id?' · OP':'');
          link.onmouseenter=()=>showQuotePreview(rows,quote);
          link.onclick=()=>{const y=panel.querySelector('.discussion-list')?.scrollTop||0;draw(true);showQuotePreview(rows,quote);const again=panel.querySelector('.discussion-list');if(again)again.scrollTop=y;};
          article.append(link);
        }
        list.append(article);
      }
      if (!full && !visible.some(row=>row.id!==focus)) list.append('No replies quote this post.');
      if (focus) { $('#replies-tab').onclick=()=>draw(false); $('#replies-tab').setAttribute('aria-pressed',String(!full)); }
      $('#full-tab').onclick=()=>draw(true);
      $('#full-tab').setAttribute('aria-pressed',String(full));
      $('#refresh-posts').onclick=()=>discussion(board,thread,focus);
      if(jump){const target=$('#discussion-'+jump);if(target)target.scrollIntoView({block:'nearest'});}
    }
    draw(!focus);
  } catch(error) { panel.textContent=error.message; }
}
function threadActions(){const offline=state.feed.offline,history=state.feed.history;dialog(`<h2>${offline?'Offline library':history?'Recently watched':'Save this thread'}</h2><p>${offline?'These files play directly from this browser’s storage.':history?'History stores the media you opened and your playback positions. Files marked Offline are saved on this device.':`Save all ${state.feed.media.length} attachments (${bytes(state.feed.media.reduce((n,p)=>n+(p.fsize||0),0))}) inside ChanFlow. Already saved files are skipped. Cancel the queue in Library.`}</p><div class="dialog-actions">${offline||history?'':`<button class="primary" id="save-thread">Save all ${state.feed.media.length} files</button>`}<button class="secondary" id="close-options">Close</button></div>`);$('#close-options').onclick=()=>$('#dialog').close();$('#save-thread')?.addEventListener('click',()=>{savePosts(state.feed.media);$('#dialog').close();});}
function savePosts(posts){const existing=new Set([...state.saved.map(p=>p.key),...state.queue.map(key),...(state.job?[key(state.job.post)]:[])]);const pending=posts.filter(p=>!existing.has(key(p)));state.queue.push(...pending);if(!pending.length){toast('Already saved or queued.');return;}toast(`${pending.length===1?'File':pending.length+' files'} added to your save queue.`);navigator.storage?.persist?.().catch(()=>{});runQueue();}
async function runQueue(){if(state.job||!state.queue.length)return;const post=state.queue.shift();const controller=new AbortController();state.job={post,controller,received:0,total:post.fsize||0};updateDownloadBanner();
  try{
    if((post.fsize||0)>250*1048576)throw new Error('This file exceeds the 250 MB limit.');
    const response=await fetch(mediaUrl(post),{signal:controller.signal});if(!response.ok)throw new Error(response.status===404?'The file expired before it could be saved.':`Download failed (${response.status}).`);
    const total=Number(response.headers.get('content-length')||0);if(total>250*1048576)throw new Error('This file exceeds the 250 MB limit.');state.job.total=total;
    const reader=response.body.getReader(),chunks=[];let received=0,last=0;
    while(true){const {done,value}=await reader.read();if(done)break;received+=value.byteLength;if(received>250*1048576){await reader.cancel();throw new Error('This file exceeds the 250 MB limit.');}chunks.push(value);state.job.received=received;if(performance.now()-last>400){updateDownloadBanner();last=performance.now();}}
    if(!received||(total&&received!==total))throw new Error('The download was incomplete. Try saving it again.');
    const blob=new Blob(chunks,{type:response.headers.get('content-type')||'application/octet-stream'});
    let thumb=null;try{const r=await fetch(thumbnail(post),{signal:controller.signal});if(r.ok)thumb=await r.blob();}catch(e){if(e.name==='AbortError')throw e;}
    await stored('put',{...post,key:key(post),blob,thumb,savedAt:Date.now()});await refreshSaved();toast('Saved inside ChanFlow. Available offline.');
    if(state.feed&&key(state.feed.media[state.index])===key(post)){const e=main.querySelector('[data-action="save"]');if(e){e.classList.add('saved');e.setAttribute('aria-label','Saved');e.innerHTML=`<span class="circle">${icon('check')}</span><span>Saved</span>`;}}
  }catch(e){if(e.name!=='AbortError'){state.failed.push({post,error:e.message});toast(e.name==='QuotaExceededError'?'Storage is full. Delete some saved files and try again.':e.message);}}
  finally{state.job=null;if(state.tab==='saved'&&!state.feed){rememberScroll();renderSaved();}runQueue();updateDownloadBanner();}
}
function updateDownloadBanner(){let banner=$('#download-banner');if(state.tab!=='saved'||state.feed)return;if(!state.job&&!state.queue.length){banner?.remove();return;}if(!banner){main.querySelector('.library-organize')?.insertAdjacentHTML('beforebegin','<div class="download-banner" id="download-banner"></div>');banner=$('#download-banner');}if(!banner)return;const j=state.job;banner.innerHTML=`<span class="spinner"></span><span>${j?`Saving ${escape(j.post.filename).slice(0,35)}… ${j.total?Math.round(j.received*100/j.total)+'%':bytes(j.received)}`:'Queued'}${state.queue.length?` · ${state.queue.length} next`:''}</span><button class="text-button" id="cancel-downloads">Cancel</button>`;$('#cancel-downloads').onclick=()=>{state.queue=[];state.job?.controller.abort();toast('Save queue cancelled. Completed files are kept.');};}
let tileUrls=[];
function clearTileUrls(){tileUrls.forEach(URL.revokeObjectURL);tileUrls=[];}
function libraryThumbnail(p){const saved=state.saved.find(s=>s.key===p.key);const preview=saved?.thumb||(!['.webm','.mp4'].includes(p.ext)?saved?.blob:null);if(!preview)return thumbnail(p);const url=URL.createObjectURL(preview);tileUrls.push(url);return url;}
const renderSaved=createLibrary({updateThread,state,main,$,icon,escape,bytes,groupThreads,threadKey,imageSource:libraryThumbnail,clearTileUrls,rememberScroll,restoreScroll,navigate,openSaved,openHistory,confirmBatchDelete,savePosts,updateDownloadBanner,sidebar,relativeTime,toast,saveWatches,chooseBoard,openThread,unseen,markSeen});
function relativeTime(at){const minutes=Math.floor((Date.now()-at)/60000);if(minutes<1)return'Just now';if(minutes<60)return`${minutes}m ago`;if(minutes<1440)return`${Math.floor(minutes/60)}h ago`;return new Date(at).toLocaleDateString();}
function openHistory(files,index=resumeIndex(files)){rememberScroll();clearMedia();const chosen=files[index];const scoped=state.history.filter(p=>threadKey(p)===threadKey(chosen)).sort((a,b)=>a.no-b.no);const order=state.feed?.history&&state.feed.media[0].board===chosen.board?state.feed.threadOrder:groupThreads(state.history).filter(g=>g.board===chosen.board).map(g=>g.key);state.feed={media:scoped.map(p=>state.saved.find(s=>s.key===p.key)||p),title:chosen.title,offline:false,history:true,threadOrder:order};state.index=Math.max(0,scoped.findIndex(p=>key(p)===key(chosen)));lastMove=-Infinity;renderFeed();}
function confirmBatchDelete(keys,historyOnly=false){if(!keys.length){toast('There is nothing to remove.');return;}const total=state.saved.filter(p=>keys.includes(p.key)).reduce((n,p)=>n+p.blob.size,0);dialog(`<h2>${historyOnly?'Remove from history?':`Delete ${keys.length} saved file${keys.length===1?'':'s'}?`}</h2><p>${historyOnly?'Playback history and resume positions will be removed. Downloaded files stay in your library.':`${bytes(total)} will be removed from this device’s library. This cannot be undone.`}</p><div class="dialog-actions"><button class="secondary" id="cancel-batch">Cancel</button><button class="secondary danger" id="confirm-batch">${historyOnly?'Remove history':`Delete ${keys.length} files`}</button></div>`);$('#cancel-batch').onclick=()=>$('#dialog').close();$('#confirm-batch').onclick=async()=>{try{if(historyOnly){for(const k of keys)await stored('delete',k,'history');await refreshHistory();}else{await deleteSavedKeys(keys);await refreshSaved();}state.selected.clear();state.selecting=false;$('#dialog').close();renderSaved();toast(historyOnly?'History removed.':'Selected files deleted.');}catch{toast('Could not remove these items. Try again.');}};}
function openSaved(files,index=resumeIndex(files)){if(!files.length)return;rememberScroll();clearMedia();requestGeneration++;const chosen=files[index];const scoped=state.saved.filter(p=>threadKey(p)===threadKey(chosen)).sort((a,b)=>a.no-b.no);const order=state.feed?.offline&&state.feed.media[0].board===chosen.board?state.feed.threadOrder:groupThreads(state.saved).filter(g=>g.board===chosen.board).map(g=>g.key);state.libraryThread=threadKey(chosen);state.feed={media:scoped,title:chosen.title,offline:true,threadOrder:order};state.index=Math.max(0,scoped.findIndex(p=>key(p)===key(chosen)));lastMove=-Infinity;renderFeed();}
function askDelete(post){dialog(`<h2>Delete this saved file?</h2><p>${escape(post.filename)}${escape(post.ext)} will be removed from this device’s library.</p><div class="dialog-actions"><button class="secondary" id="keep-file">Keep file</button><button class="secondary danger" id="delete-file">Delete file</button></div>`);$('#keep-file').onclick=()=>$('#dialog').close();$('#delete-file').onclick=async()=>{try{await deleteSavedKeys([key(post)]);await refreshSaved();state.feed.media=state.feed.media.filter(p=>key(p)!==key(post));$('#dialog').close();if(!state.feed.media.length)navigate('saved');else{state.index=Math.min(state.index,state.feed.media.length-1);renderFeed();}toast('File deleted.');}catch(e){toast('Could not delete this file. Try again.');}};}

svgAll();
refreshSaved().catch(()=>toast('Browser storage is unavailable. Saving may not work in private browsing.'));
refreshHistory().catch(()=>{});
if('serviceWorker'in navigator){let refreshing=false;navigator.serviceWorker.addEventListener('controllerchange',()=>{if(!refreshing){refreshing=true;location.reload();}});navigator.serviceWorker.register('/sw.js').catch(()=>{});}
applyTheme(state.theme);
try{state.boards=(await api('boards.json')).boards;if(state.chosen.length)await chooseBoard(state.chosen.includes(state.board)?state.board:state.chosen[0]);else{state.loading=false;renderBrowse();}}
catch(e){state.boards=[{board:'w',title:'Anime/Wallpapers',ws_board:1},{board:'wg',title:'Wallpapers/General',ws_board:1}];state.loading=false;renderBrowse(e.message);}
