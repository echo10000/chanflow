import {vault,read,write,json,get,MediaPreloader} from './store.js';
const preloader=new MediaPreloader();
const prefs={theme:'system',preload:true,autoplay:false,advance:false,fill:false,gallery:false,adult:false,...read('preferences',{})};
const hidden=read('hidden',{});
const watching=read('watching',{});
const viewed=read('viewed',{});
let playerURL,autoTimer,job,filter='all',oldest=false,muted=true;
document.documentElement.dataset.theme=prefs.theme;
const $=selector=>document.querySelector(selector);
const paths={
 eye:'M2 12Q12 -3 22 12Q12 27 2 12M15 12a3 3 0 1 1-6 0 3 3 0 1 1 6 0',
 settings:'M12 2v3m0 14v3M2 12h3m14 0h3M5 5l2 2m10 10 2 2M5 19l2-2M17 7l2-2M19 12a7 7 0 1 1-14 0 7 7 0 1 1 14 0M14 12a2 2 0 1 1-4 0 2 2 0 1 1 4 0',
 tune:'M3 7h4m4 0h10M3 17h10m4 0h4M7 5h4v4H7zM13 15h4v4h-4z',
 more:'M5 12h1m5 0h1m5 0h1',
 grid:'M3 3h7v7H3z M14 3h7v7h-7z M3 14h7v7H3z M14 14h7v7h-7z',
 save:'M5 4q0-1 1-1h12q1 0 1 1v17l-7-5-7 5z',
 clock:'M21 12a9 9 0 1 1-18 0 9 9 0 1 1 18 0 M12 7v5l4 2',
 keyboard:'M2 5h20v14H2z M6 9h.1M10 9h.1M14 9h.1M18 9h.1M8 15h8',
 refresh:'M20 10a8 8 0 1 0-1 7M20 4v6h-6',
 search:'M17 10a7 7 0 1 1-14 0 7 7 0 1 1 14 0M15 15l6 6',
 left:'M15 5l-7 7 7 7',right:'M9 5l7 7-7 7',
 chat:'M21 11a9 8 0 0 1-9 8H8l-5 3 1-7a9 8 0 1 1 17-4',
 download:'M12 3v12m-5-5 5 5 5-5M4 16v5h16v-5',
 expand:'M4 9V4h5M15 4h5v5M4 15v5h5M15 20h5v-5',
 image:'M3 4h18v16H3z M3 17l6-6 4 4 3-3 5 5 M15 8h.2',
 play:'M7 4l13 8-13 8z'
};
const icon=name=>`<svg aria-hidden="true" viewBox="0 0 24 24"><path d="${paths[name]}"/></svg>`;
document.querySelectorAll('[data-icon]').forEach(el=>el.innerHTML=icon(el.dataset.icon));
const escape=text=>String(text??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const plain=html=>{
  const template=document.createElement('template');
  template.innerHTML=(html||'').replace(/<br\s*\/?>/gi,'\n');
  return template.content.textContent.trim();
};
const video=file=>['.webm','.mp4'].includes(file.ext);
const threadKey=t=>t.board+'_'+t.no;
const fileKey=f=>f.board+'_'+f.no;
const mediaPath=f=>'/'+f.board+'/'+f.tim+f.ext;
const thumb=f=>'/'+f.board+'/'+f.tim+'s.jpg';
const boards=read('boards',{p:'Photography',wsg:'Worksafe GIF',wg:'Wallpapers',g:'Technology',v:'Video Games'});
const positions=read('positions',{});
const recent=read('recent',[]);
const saved=new Map((await vault('getAll')).map(f=>[f.key,f]));
const urls=new Map();
function local(file,preview=false){
  const record=saved.get(fileKey(file));
  if(!record) return preview?thumb(file):mediaPath(file);
  const key=record.key+(preview?'-small':'');
  if(!urls.has(key)) urls.set(key,URL.createObjectURL(preview&&record.cover?record.cover:record.blob));
  return urls.get(key);
}
let board=read('board','p'), page='browse', threads=[], selected, files=[], posts=[], at=0;
let request=0, timer, downloading=false;
const offsets=new Map();
const narrow=matchMedia('(max-width:760px)');
const route=()=>page==='browse'?board:page;
function notify(message){
  $('output').textContent=message;
  clearTimeout(timer);
  timer=setTimeout(()=>$('output').textContent='',3500);
}
function modal(title,html){
  const player=$('#media video');
  if(player&&!player.paused){
    player.pause();
    $('dialog').addEventListener('close',()=>{if(player.isConnected)player.play().catch(()=>{});},{once:true});
  }
  $('dialog h2').textContent=title;
  $('#panel').innerHTML=html;
  $('dialog').showModal();
  $('dialog').scrollTop=0;
}
$('#close').onclick=()=>$('dialog').close();
$('#keys').onclick=()=>modal('Shortcuts','<p>↑ ↓ &nbsp; Previous or next file<br>← → &nbsp; Previous or next thread<br>F &nbsp; Focus mode<br>S &nbsp; Save file<br>Esc &nbsp; Leave focus or return to threads</p>');
function navigation(){
  $('#total').textContent=saved.size||'';
  $('#boards').innerHTML=Object.entries(boards).map(([id,title])=>`<button data-board="${id}" title="${escape(title)}" class="${page==='browse'&&board===id?'active':''}"><code>/${id}/</code>${escape(title)}</button>`).join('');
  document.querySelectorAll('[data-page]').forEach(el=>el.classList.toggle('active',el.dataset.page===page));
  $('#name').textContent=({browse:boards[board],saved:'Downloads',recent:'Recent',watch:'Watching',archive:'Archive',search:'Search'})[page];
  $('#items').classList.toggle('gallery',prefs.gallery);
}
$('#add').onclick=async()=>{
  modal('Find a board','<p>Loading boards…</p>');
  try{
    const data=await json('/boards.json');
    if(!$('dialog').open||$('dialog h2').textContent!=='Find a board')return;
    $('#panel').innerHTML='<label><input placeholder="Search boards" aria-label="Search boards"></label><div id="results"></div>';
    const box=$('#panel input');
    function draw(){
      $('#results').innerHTML=data.boards.filter(b=>(b.ws_board||prefs.adult)&&/^[a-z0-9]+$/.test(b.board)&&(b.board+' '+b.title).toLowerCase().includes(box.value.toLowerCase())).map(b=>`<button data-board="${b.board}"><code>/${b.board}/</code>${escape(b.title)}${b.ws_board?'':' · 18+'}</button>`).join('')||'<p>No boards found.</p>';
    }
    box.oninput=draw;draw();box.focus();
    $('#results').onclick=e=>{
      const el=e.target.closest('button');
      if(!el)return;
      const id=el.dataset.board;
      boards[id]=data.boards.find(b=>b.board===id).title;
      write('boards',boards);$('dialog').close();load('browse',id);
    };
  }catch{$('#panel').textContent='Could not load boards. Try again.';}
};
$('aside').addEventListener('click',event=>{
  const el=event.target.closest('[data-board],[data-page]');
  if(el)load(el.dataset.page||'browse',el.dataset.board||board);
});
function drawList(){
  const query=$('#catalog input').value.trim().toLowerCase();
  $('#items').innerHTML=threads.map((t,index)=>{
    if(![t.title,t.caption,t.no,t.board].join(' ').toLowerCase().includes(query))return '';
    if(!['saved','recent','watch'].includes(page)&&hidden[threadKey(t)])return '';
    if(filter!=='all'&&Boolean(t.seen===t.count)!==(filter==='watched'))return '';
    return `<button class="row ${selected===t?'active':''}" data-row="${index}">
      ${t.tim?`<img loading="lazy" alt="" src="${t.coverUrl||thumb(t)}">`:`<span class="placeholder">${icon('chat')}</span>`}
      <div><strong>${escape(t.title)}</strong><small>${icon('image')}${t.count} ${icon('chat')}${t.replies||0} ${page==='browse'?'':' · /'+t.board+'/'}</small>
      ${t.fresh?'<em>New replies</em>':''}${page==='saved'?`<progress value="${t.seen}" max="${t.count}"></progress>`:''}</div>
    </button>`;
  }).join('')||`<p class="empty">${query?'No matching threads':page==='saved'?'Save a file or thread to see it here.':'No threads to show.'}</p>`;
}
$('#catalog input').oninput=drawList;
$('#items').onclick=e=>{
  const el=e.target.closest('[data-row]');
  if(el)open(threads[el.dataset.row]);
};
function releaseMedia(){
  clearTimeout(autoTimer);
  preloader.cancel();
  const player=$('#media video');
  if(player){player.pause();player.removeAttribute('src');player.load();}
  if(playerURL)URL.revokeObjectURL(playerURL);
  playerURL=null;
}
function clearPlayer(message){
  releaseMedia();
  $('#media').textContent=message;
  $('#title').textContent='';
  $('#info strong').textContent='';
  $('#info span').textContent='';
  $('#strip').replaceChildren();
  $('#read span').textContent='';
  document.querySelectorAll('main button:not(#back):not(#exit)').forEach(el=>el.disabled=true);
}
async function load(destination,id=board){
  offsets.set(route(),$('#items').scrollTop);
  if(page!==destination)filter='all';
  page=destination;board=id;write('board',board);
  const generation=++request;
  selected=null;files=[];posts=[];threads=[];
  document.body.classList.remove('viewing','focus');
  $('#catalog input').value='';
  navigation();clearPlayer('Choose a thread');
  $('#items').innerHTML='<p class="empty">Loading threads…</p>';
  try{
    if(page==='browse'){
      const pages=await json('/'+board+'/catalog.json');
      if(generation!==request)return;
      threads=pages.flatMap(p=>p.threads).map(t=>({
        board,no:t.no,tim:t.tim,caption:plain(t.com),title:plain(t.sub)||plain(t.com).split('\n')[0].slice(0,100)||'#'+t.no,
        count:(t.images||0)+(t.tim?1:0),replies:t.replies
      }));
    }else if(page==='saved'){
      const groups=new Map();
      for(const record of saved.values()){
        const key=threadKey(record.thread);
        if(!groups.has(key))groups.set(key,{...record.thread,coverUrl:local(record,true),tim:record.tim,count:0,seen:0});
        if(viewed[record.key])groups.get(key).seen++;
        groups.get(key).count++;
      }
      threads=[...groups.values()];
    }else if(page==='watch'){
      threads=Object.values(watching);
      for(const id of new Set(threads.map(t=>t.board))){
        const data=await json('/'+id+'/catalog.json').catch(()=>[]);
        if(generation!==request)return;
        const catalog=data.flatMap(p=>p.threads);
        for(const t of threads.filter(t=>t.board===id)){
          const match=catalog.find(row=>row.no===t.no);
          t.fresh=!!match&&match.replies>t.replies;
        }
      }
    }else if(page==='archive'){
      const archive=await json('/'+board+'/archive.json');
      if(generation!==request)return;
      threads=(Array.isArray(archive)?archive:archive.threads||[]).map(no=>({board,no,title:'Thread #'+no,count:0}));
    }else if(page==='search'){
      const query=read('search','');
      for(const id of Object.keys(boards)){
        const data=await json('/'+id+'/catalog.json').catch(()=>[]);
        if(generation!==request)return;
        for(const t of data.flatMap(p=>p.threads)){
          const title=plain(t.sub)||plain(t.com).slice(0,100);
          if((title+' '+plain(t.com)).toLowerCase().includes(query.toLowerCase()))
            threads.push({board:id,no:t.no,title,tim:t.tim,replies:t.replies,count:t.images+(t.tim?1:0)});
        }
      }
    }else threads=[...recent];
    if(oldest)threads.reverse();
    drawList();
    $('#items').scrollTop=offsets.get(route())||0;
    const visible=[...document.querySelectorAll('[data-row]')].map(row=>threads[row.dataset.row]);
    if(!narrow.matches&&visible.length&&page!=='watch'&&page!=='archive'){
      const first=visible.find(t=>threadKey(t)===read('last:'+route(),''))||
        visible.find(t=>board==='p'&&/nocturnal|landscapes|recent photos/i.test(t.title)&&t.count>5)||
        visible.find(t=>t.count>2)||visible[0];
      open(first);
    }
  }catch{if(generation===request)$('#items').innerHTML='<p class="empty">Could not load this board. Use refresh to retry.</p>';}
}
$('#reload').onclick=()=>load(page);
$('#back').onclick=()=>{request++;releaseMedia();document.body.classList.remove('viewing');};
async function open(t){
  const generation=++request;
  selected=t;files=[];posts=[];
  write('last:'+route(),threadKey(t));
  document.body.classList.add('viewing');
  clearPlayer('Opening thread…');
  $('#more').disabled=false;
  document.querySelectorAll('[data-row]').forEach(row=>row.classList.toggle('active',threads[row.dataset.row]===t));
  const row=$('.row.active');
  if(row&&!narrow.matches)row.scrollIntoView({block:'nearest'});
  $('#title').innerHTML=`<h3>${escape(t.title)}</h3><small>/${t.board}/ &nbsp;·&nbsp; #${t.no}</small>`;
  try{
    if(page==='saved'){
      files=[...saved.values()].filter(f=>threadKey(f.thread)===threadKey(t)).sort((a,b)=>a.no-b.no);
      posts=files[0]?.discussion||[];
    }else{
      const result=await json('/'+t.board+'/thread/'+t.no+'.json');
      if(request!==generation)return;
      posts=result.posts.map(p=>({no:p.no,text:plain(p.com)}));
      files=attachments(result.posts,t.board);
      const previous=recent.findIndex(r=>threadKey(r)===threadKey(t));
      if(previous>=0)recent.splice(previous,1);
      recent.unshift(t);recent.length=Math.min(60,recent.length);write('recent',recent);
    }
    if(watching[threadKey(t)]&&page!=='saved'){
      watching[threadKey(t)].replies=Math.max(0,posts.length-1);
      watching[threadKey(t)].fresh=false;
      write('watching',watching);
      drawList();
    }
    $('#read').disabled=false;
    $('#read span').textContent=Math.max(0,posts.length-1);
    if(!files.length){$('#media').textContent='Text-only thread';discussion();return;}
    $('#batch').disabled=false;
    $('#batch').title=$('#batch span').textContent=page==='saved'?'Update thread':'Save thread';
    $('#grid').disabled=false;
    $('#strip').innerHTML=files.map((f,i)=>`<button data-file="${i}" aria-label="File ${i+1}"><img src="${local(f,true)}" alt="" loading="lazy">${video(f)?icon('play'):''}</button>`).join('');
    show(Math.max(0,files.findIndex(f=>f.no===positions[threadKey(t)])));
  }catch{if(request===generation)$('#media').textContent='Thread unavailable. Select another thread or try again.';}
}
function show(index){
  if(!files[index])return;
  releaseMedia();
  at=index;
  const f=files[index];
  positions[threadKey(selected)]=f.no;write('positions',positions);
  const media=document.createElement(video(f)?'video':'img');
  const mark=()=>{
    if(!media.isConnected)return;
    viewed[fileKey(f)]={position:media.currentTime||0,duration:media.duration||0};
    write('viewed',viewed);
    if(page==='saved'){
      selected.seen=files.filter(item=>viewed[fileKey(item)]).length;
      const progress=$('.active progress');
      if(progress)progress.value=selected.seen;
    }
  };
  if(video(f)){
    media.controls=true;media.autoplay=true;media.loop=!prefs.autoplay;media.muted=muted;media.playsInline=true;media.poster=local(f,true);
    media.onvolumechange=()=>{muted=media.muted;};
    media.onloadedmetadata=()=>{
      const position=viewed[fileKey(f)]?.position;
      if(position>1&&position<media.duration-1)media.currentTime=position;
    };
    media.ontimeupdate=()=>{if(media.currentTime>=1&&Math.abs(media.currentTime-(viewed[fileKey(f)]?.position||0))>=1)mark();};
    media.onended=()=>{mark();advance();};
  }
  else media.alt=f.name;
  media.onerror=()=>{
    if(!media.isConnected)return;
    if(!video(f)&&!media.dataset.fallback){
      media.dataset.fallback='true';
      media.src=local(f,true);
      notify('Showing a thumbnail. Full image unavailable.');
    }else $('#media').textContent='This file is unavailable.';
  };
  const cached=!saved.has(fileKey(f))&&preloader.get(mediaPath(f));
  if(cached)playerURL=URL.createObjectURL(cached);
  if(video(f)&&!playerURL&&!saved.has(fileKey(f))&&location.hostname==='appassets.androidplatform.net'){
    get(mediaPath(f)).then(response=>response.blob()).then(blob=>{
      if(!media.isConnected)return;
      playerURL=URL.createObjectURL(blob);
      media.src=playerURL;
    }).catch(()=>media.onerror());
  }else media.src=playerURL||local(f);
  media.style.objectFit=prefs.fill?'cover':'contain';
  $('#media').replaceChildren(media);
  if(!video(f)&&!saved.has(fileKey(f))){
    const preview=new Image();
    preview.alt='';
    preview.src=thumb(f);
    preview.className='preview';
    $('#media').prepend(preview);
    media.onload=()=>preview.remove();
  }
  $('#info strong').textContent=f.name;
  $('#info span').textContent=`${index+1} of ${files.length}    ·    ${f.w} × ${f.h}`;
  if(!video(f))media.addEventListener('load',()=>{
    if(media.isConnected)autoTimer=setTimeout(()=>{mark();if(prefs.autoplay)advance();},prefs.autoplay?6000:1500);
  });
  const next=files[index+1];
  if(prefs.preload&&next&&!saved.has(fileKey(next)))preloader.next(mediaPath(next),next.fsize,()=>{
    if(media.isConnected)$('#info span').textContent+=' · Next ready';
  });
  $('#prev').disabled=!index;$('#next').disabled=index===files.length-1;
  $('#expand').disabled=false;
  $('#save').disabled=false;
  const stored=saved.has(fileKey(f));
  $('#save').classList.toggle('active',stored);
  $('#save').title=stored?'Delete saved file':'Save file';
  $('#save').setAttribute('aria-label',$('#save').title);
  $('#strip .active')?.classList.remove('active');
  const el=$('#strip').children[index];el.classList.add('active');
  el.scrollIntoView({block:'nearest',inline:'nearest'});
}
$('#strip').onclick=e=>{
  const el=e.target.closest('[data-file]');
  if(el)show(Number(el.dataset.file));
};
$('#next').onclick=()=>show(at+1);
$('#prev').onclick=()=>show(at-1);
$('#expand').onclick=$('#exit').onclick=()=>document.body.classList.toggle('focus');
function advance(){
  if(!prefs.autoplay||$('dialog').open||document.hidden)return;
  if(at+1<files.length)show(at+1);
  else if(prefs.advance)changeThread(1);
}
function discussion(replies=false){
  const no=files[at]?.no;
  const direct=posts.filter(p=>new RegExp('>>'+no+'(?![0-9])').test(p.text));
  const list=replies?direct:posts;
  const tabs=no?`<div class="actions"><button id="all-posts">Full thread</button><button id="replies">Replies to file (${direct.length})</button></div>`:'';
  modal('Discussion',tabs+list.map(p=>{
    const text=escape(p.text||'Attachment').replace(/&gt;&gt;(\d+)/g,'<a href="#post-$1" data-post="$1">&gt;&gt;$1</a>');
    return `<article id="post-${p.no}"><small>#${p.no}</small><p>${text}</p></article>`;
  }).join('')+(list.length?'':'<p>No replies here yet.</p>'));
  if(no){
    $('#all-posts').onclick=()=>discussion();
    $('#replies').onclick=()=>discussion(true);
  }
  document.querySelectorAll('[data-post]').forEach(link=>link.onclick=e=>{
    e.preventDefault();
    if(replies)discussion();
    const target=document.getElementById('post-'+link.dataset.post);
    if(target){target.scrollIntoView({block:'center'});target.classList.add('highlight');}
    else link.textContent='Post unavailable';
  });
}
$('#read').onclick=()=>discussion();
async function download(list,thread=selected,discussion=posts){
  if(downloading)return notify('A download is already running.');
  const pending=list.filter(f=>!saved.has(fileKey(f)));
  if(!pending.length)return notify('Already saved');
  const controller=new AbortController();
  job=controller;
  $('#queue').hidden=false;
  downloading=true;
  let done=0,failed=0;
  try{
    for(const file of pending){
      if(controller.signal.aborted)break;
      $('#queue span').textContent=`Saving ${done+failed+1} of ${pending.length}`;
      try{
        const blob=preloader.get(mediaPath(file))||await (await get(mediaPath(file),controller.signal)).blob();
        const cover=await get(thumb(file),controller.signal).then(r=>r.blob()).catch(()=>null);
        if(controller.signal.aborted)break;
        const record={...file,key:fileKey(file),thread,blob,cover,discussion};
        await vault('put',record);
        saved.set(record.key,record);done++;
        if(fileKey(files[at]||{})===record.key){
          $('#save').classList.add('active');
          $('#save').title='Delete saved file';
          $('#save').setAttribute('aria-label',$('#save').title);
        }
        $('#total').textContent=saved.size;
      }catch{if(!controller.signal.aborted)failed++;}
    }
  }finally{downloading=false;job=null;$('#queue').hidden=true;}
  notify(`${controller.signal.aborted?'Cancelled · ':''}${done} saved${failed?' · '+failed+' failed':''}`);
  if(page==='saved')load(page);
}
function remove(list){
  if(downloading)return notify('Wait for the download to finish.');
  modal('Delete downloads?',`<p>Remove ${list.length} saved file(s) from this prototype?</p><button class="primary" id="confirm">Delete</button>`);
  $('#confirm').onclick=async()=>{
    $('dialog').close();
    try{
      await vault('delete',list.map(fileKey));
      for(const f of list){
        saved.delete(fileKey(f));
        for(const key of [fileKey(f),fileKey(f)+'-small']){
          if(urls.has(key))URL.revokeObjectURL(urls.get(key));
          urls.delete(key);
        }
      }
      if(page==='saved')load(page);
      else {navigation();show(at);}
    }catch{notify('Could not delete files.');}
  };
}
$('#save').onclick=()=>{
  const file=files[at];
  if(saved.has(fileKey(file)))remove([file]);else download([file]);
};
$('#cancel').onclick=()=>job?.abort();
$('#batch').onclick=async()=>{
  const thread=selected;
  let available=files,discussion=posts;
  modal('Save thread','<p>Checking available files…</p>');
  const generation=request;
  try{
    const removed=new Set(await vault('removed'));
    if(page==='saved'){
      const data=await json('/'+thread.board+'/thread/'+thread.no+'.json');
      discussion=data.posts.map(p=>({no:p.no,text:plain(p.com)}));
      available=attachments(data.posts,thread.board);
    }
    if(request!==generation||!$('dialog').open||$('dialog h2').textContent!=='Save thread')return;
    const missing=available.filter(f=>!saved.has(fileKey(f)));
    const fresh=missing.filter(f=>!removed.has(fileKey(f)));
    const skipped=missing.length-fresh.length;
    modal(page==='saved'?'Update thread':'Save thread',`<p>${fresh.length} new · ${available.length-missing.length} already saved</p>
      ${skipped?`<label><input type="checkbox" id="restore">Restore ${skipped} deleted files</label>`:''}
      <button class="primary" id="confirm">Save files</button>`);
    const update=()=>{$('#confirm').disabled=!fresh.length&&!$('#restore')?.checked;};
    update();
    $('#restore')?.addEventListener('change',update);
    $('#confirm').onclick=()=>{
      const list=$('#restore')?.checked?missing:fresh;
      $('dialog').close();download(list,thread,discussion);
    };
  }catch{if($('dialog').open&&$('dialog h2').textContent==='Save thread')$('#panel').textContent='The thread is unavailable. Your saved files are still here.';}
};
function changeThread(delta){
  const visible=[...document.querySelectorAll('[data-row]')].map(el=>threads[el.dataset.row]);
  const sameBoard=visible.filter(t=>t.board===selected.board);
  const target=sameBoard[sameBoard.indexOf(selected)+delta];
  if(target)open(target);
}
document.addEventListener('keydown',event=>{
  if($('dialog').open||event.target.matches('input')||event.ctrlKey||event.metaKey)return;
  if(event.key==='Escape'){
    if(document.body.classList.contains('focus'))document.body.classList.remove('focus');
    else if(narrow.matches)$('#back').click();
    return;
  }
  if(document.body.classList.contains('focus')&&event.key!=='f')return;
  if(!files.length||narrow.matches&&!document.body.classList.contains('viewing'))return;
  const action={ArrowUp:()=>show(at-1),ArrowDown:()=>show(at+1),ArrowLeft:()=>changeThread(-1),ArrowRight:()=>changeThread(1),f:()=>$('#expand').click(),s:()=>$('#save').click()}[event.key];
  if(action){event.preventDefault();action();}
});
let start;
$('#media').ontouchstart=e=>{start=e.touches.length===1?e.touches[0]:null;};
$('#media').ontouchend=e=>{
  if(!start||document.body.classList.contains('focus'))return;
  const dx=e.changedTouches[0].clientX-start.clientX,dy=e.changedTouches[0].clientY-start.clientY;
  start=null;
  if(Math.max(Math.abs(dx),Math.abs(dy))<55)return;
  if(Math.abs(dx)>Math.abs(dy))changeThread(dx<0?1:-1);
  else show(at+(dy<0?1:-1));
};
function attachments(rows,id){
  return rows.filter(p=>p.tim&&['.jpg','.jpeg','.png','.webm','.mp4','.gif'].includes(p.ext))
    .map(p=>({no:p.no,board:id,tim:p.tim,ext:p.ext,name:plain(p.filename)+p.ext,w:p.w,h:p.h,fsize:p.fsize}));
}
$('#media').addEventListener('dblclick',event=>{
  if(!files.length||document.body.classList.contains('focus'))return;
  const bounds=$('#media').getBoundingClientRect();
  const x=(event.clientX-bounds.left)/bounds.width;
  const video=$('#media video');
  if(video&&(x<.3||x>.7)){
    video.currentTime=Math.max(0,video.currentTime+(x<.3?-10:10));
  }else download([files[at]]);
});
let wheelTime=0;
$('#stage').addEventListener('wheel',event=>{
  if(!files.length||document.body.classList.contains('focus')||event.ctrlKey)return;
  event.preventDefault();
  const horizontal=Math.abs(event.deltaX)>Math.abs(event.deltaY);
  const amount=horizontal?event.deltaX:event.deltaY;
  if(Math.abs(amount)<12||Date.now()-wheelTime<350)return;
  wheelTime=Date.now();
  if(horizontal)changeThread(Math.sign(amount));else show(at+Math.sign(amount));
},{passive:false});
function persist(){
  write('preferences',prefs);
  document.documentElement.dataset.theme=prefs.theme;
  if(!prefs.preload)preloader.clear();
}
function option(key,label){
  return `<label><input type="checkbox" data-pref="${key}" ${prefs[key]?'checked':''}>${label}</label>`;
}
function settings(){
  modal('Settings',`<label>Appearance<select id="theme">${['system','light','dark','black'].map(mode=>`<option ${mode===prefs.theme?'selected':''}>${mode}</option>`).join('')}</select></label>
    ${option('preload','Preload the next file')}
    ${option('autoplay','Automatically advance files')}
    ${option('advance','Continue to the next thread')}
    ${option('fill','Fill the viewer')}
    ${option('adult','Include adult boards in search')}
    <button id="manage">Manage boards</button>
    <button id="hidden">Hidden threads (${Object.keys(hidden).length})</button>`);
  $('#theme').onchange=e=>{prefs.theme=e.target.value;persist();};
  document.querySelectorAll('[data-pref]').forEach(input=>input.onchange=()=>{
    prefs[input.dataset.pref]=input.checked;persist();
    const media=$('#media img:not(.preview),#media video');
    if(media){
      media.style.objectFit=prefs.fill?'cover':'contain';
      if(media.tagName==='VIDEO')media.loop=!prefs.autoplay;
    }
  });
  $('#manage').onclick=manage;
  $('#hidden').onclick=()=>{
    modal('Hidden threads',Object.entries(hidden).map(([key,title])=>`<button data-restore="${key}">Restore · ${escape(title)}</button>`).join('')||'<p>No hidden threads.</p>');
    document.querySelectorAll('[data-restore]').forEach(button=>button.onclick=()=>{
      delete hidden[button.dataset.restore];write('hidden',hidden);button.remove();drawList();
    });
  };
}
$('#settings').onclick=settings;
function manage(){
  const order=Object.entries(boards);
  modal('Manage boards',order.map(([id,title],index)=>`<div class="actions"><span>/${id}/ ${escape(title)}</span>
    <button data-up="${index}" ${index?'':'disabled'}>↑</button><button data-drop="${index}" ${order.length===1?'disabled':''}>Remove</button></div>`).join(''));
  document.querySelectorAll('[data-up],[data-drop]').forEach(btn=>btn.onclick=()=>{
    if(btn.dataset.up){
      const index=Number(btn.dataset.up);
      order.splice(index-1,0,...order.splice(index,1));
    }else order.splice(Number(btn.dataset.drop),1);
    Object.keys(boards).forEach(id=>delete boards[id]);
    Object.assign(boards,Object.fromEntries(order));write('boards',boards);
    if(!boards[board])load('browse',order[0][0]);else navigation();
    manage();
  });
}
$('#more').onclick=()=>{
  const key=threadKey(selected);
  modal('Thread options',`<button id="watch">${watching[key]?'Stop watching':'Watch thread'}</button>
    ${page==='browse'||page==='search'?'<button id="hide">Hide thread</button>':''}
    ${page==='saved'?'<button id="delete-thread">Delete saved thread</button>':''}`);
  $('#watch').onclick=()=>{
    if(watching[key])delete watching[key];
    else watching[key]={board:selected.board,no:selected.no,title:selected.title,tim:selected.tim,replies:Math.max(0,posts.length-1),count:files.length};
    write('watching',watching);$('dialog').close();
    notify(watching[key]?'Watching thread':'Stopped watching');
    if(page==='watch')load(page);
  };
  $('#hide')?.addEventListener('click',()=>{
    hidden[key]=selected.title;write('hidden',hidden);$('dialog').close();
    drawList();$('#back').click();files=[];clearPlayer('Thread hidden');
    notify('Hidden · Restore in Settings');
  });
  $('#delete-thread')?.addEventListener('click',()=>remove(files));
};
$('#tools').onclick=()=>{
  const query=$('#catalog input').value.trim();
  modal('View and filter',`<button id="layout">${prefs.gallery?'List view':'Gallery view'}</button>
    <button id="reverse">Reverse order</button>
    ${page==='browse'?`<button id="archive">Open /${board}/ archive</button>
    <label><input id="query" placeholder="Search across my boards" value="${escape(query)}"></label><button id="cross">Search my boards</button>`:''}
    ${page==='saved'?`<label>Watch status<select id="filter">${['all','watched','unwatched'].map(value=>`<option ${value===filter?'selected':''}>${value}</option>`).join('')}</select></label><button id="select-folders">Select threads</button>`:''}
    ${page==='recent'?'<button id="clear-recent">Clear history</button>':''}`);
  $('#layout').onclick=()=>{prefs.gallery=!prefs.gallery;persist();navigation();$('dialog').close();};
  $('#reverse').onclick=()=>{oldest=!oldest;threads.reverse();drawList();$('dialog').close();};
  const archiveButton=$('#archive');
  if(archiveButton){
    archiveButton.hidden=true;
    json('/'+board+'/archive.json').then(data=>{
      archiveButton.hidden=!(Array.isArray(data)?data.length:data.threads?.length);
    }).catch(()=>{});
    archiveButton.onclick=()=>{$('dialog').close();load('archive');};
  }
  $('#cross')?.addEventListener('click',()=>{
    const q=$('#query').value.trim();
    if(q){write('search',q);$('dialog').close();load('search');}
  });
  $('#filter')?.addEventListener('change',event=>{filter=event.target.value;drawList();$('dialog').close();});
  $('#select-folders')?.addEventListener('click',()=>{
    modal('Select threads',threads.map((t,i)=>`<label><input type="checkbox" value="${i}">${escape(t.title)}</label>`).join('')+'<button id="delete-selected">Delete selected</button>');
    $('#delete-selected').onclick=()=>{
      const keys=new Set([...document.querySelectorAll('#panel input:checked')].map(input=>threadKey(threads[input.value])));
      if(keys.size)remove([...saved.values()].filter(f=>keys.has(threadKey(f.thread))));
    };
  });
  $('#clear-recent')?.addEventListener('click',()=>{
    modal('Clear history?','<p>Clear viewing history and resume positions?</p><button id="confirm">Clear history</button>');
    $('#confirm').onclick=()=>{
      recent.length=0;write('recent',recent);
      for(const data of [positions,viewed])Object.keys(data).forEach(key=>delete data[key]);
      write('positions',positions);write('viewed',viewed);$('dialog').close();load(page);
    };
  });
};
$('#grid').onclick=()=>{
  modal('All files',`<div class="actions"><button id="pick">Select</button><button id="apply" hidden>${page==='saved'?'Delete':'Save'} selected</button></div>
    <div class="tiles">${files.map((f,i)=>`<button data-tile="${i}" aria-label="Open file ${i+1}"><img loading="lazy" alt="" src="${local(f,true)}"></button>`).join('')}</div>`);
  const chosen=new Set();
  $('#pick').onclick=()=>{$('#apply').hidden=false;$('#pick').textContent='Select all';$('#pick').onclick=()=>{
    document.querySelectorAll('[data-tile]').forEach(btn=>{chosen.add(files[btn.dataset.tile]);btn.classList.add('highlight');});
  };};
  $('.tiles').onclick=event=>{
    const btn=event.target.closest('[data-tile]');
    if(!btn)return;
    const i=Number(btn.dataset.tile);
    if($('#apply').hidden){$('dialog').close();show(i);return;}
    if(chosen.has(files[i]))chosen.delete(files[i]);else chosen.add(files[i]);
    btn.classList.toggle('highlight',chosen.has(files[i]));
  };
  $('#apply').onclick=()=>{
    if(!chosen.size)return;
    $('dialog').close();
    if(page==='saved')remove([...chosen]);else download([...chosen]);
  };
};
window.readerBack=()=>{
  if($('dialog').open)$('dialog').close();
  else if(document.body.classList.contains('focus'))$('#exit').click();
  else if(narrow.matches&&document.body.classList.contains('viewing'))$('#back').click();
  else if(page!=='browse')load('browse');
  else return false;
  return true;
};
load(page);
