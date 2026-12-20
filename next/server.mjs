import http from 'node:http';
import {readFile} from 'node:fs/promises';
import {Readable} from 'node:stream';

const assets = new Map([['/', 'index.html'], ['/ui.css','ui.css'], ['/reader.js','reader.js'], ['/store.js','store.js']]);
const cache = new Map();
let nextRequest = 0;
async function catalog(path) {
  const hit = cache.get(path);
  if (hit && hit.expires > Date.now()) return hit.data;
  const delay = Math.max(0,nextRequest-Date.now());
  nextRequest = Date.now()+delay+1100;
  await new Promise(resolve=>setTimeout(resolve,delay));
  const response = await fetch('https://a.4cdn.org'+path,{redirect:'error',signal:AbortSignal.timeout(18000)});
  if (!response.ok) throw Error('Board unavailable');
  const data = await response.text();
  if (cache.size >= 16) cache.delete(cache.keys().next().value);
  cache.set(path,{data,expires:Date.now()+30000});
  return data;
}
http.createServer(async(req,res)=>{
  const path = req.url;
  res.setHeader('Referrer-Policy','no-referrer');
  res.setHeader('X-Content-Type-Options','nosniff');
  try {
    if (assets.has(path)) {
      const file=assets.get(path);
      const type=file.endsWith('js')?'text/javascript':file.endsWith('css')?'text/css':'text/html';
      res.writeHead(200,{'Content-Type':type+'; charset=utf-8','Cache-Control':'no-store'});
      res.end(await readFile(new URL(file,import.meta.url)));
    } else if (/^\/(?:boards|[a-z0-9]{1,12}\/(?:catalog|archive|thread\/\d+))\.json$/.test(path)) {
      const body=await catalog(path);
      res.writeHead(200,{'Content-Type':'application/json'}).end(body);
    } else if (/^\/[a-z0-9]{1,12}\/\d+s?\.(?:jpg|jpeg|png|gif|webm|mp4)$/.test(path)) {
      const controller=new AbortController();
      res.on('close',()=>controller.abort());
      const headers={};
      if (/^bytes=\d+-\d*$/.test(req.headers.range)) headers.Range=req.headers.range;
      const upstream=await fetch('https://i.4cdn.org'+path,{headers,redirect:'error',signal:AbortSignal.any([controller.signal,AbortSignal.timeout(90000)])});
      for(const name of ['content-type','content-range','content-length','accept-ranges','cache-control']) {
        if(upstream.headers.has(name)) res.setHeader(name,upstream.headers.get(name));
      }
      res.writeHead(upstream.status);
      if(upstream.body) Readable.fromWeb(upstream.body).on('error',()=>res.destroy()).pipe(res);
      else res.end();
    } else res.writeHead(404).end();
  } catch {
    if(res.headersSent) res.destroy();
    else res.writeHead(502).end();
  }
}).listen(4180,'127.0.0.1',()=>console.log('http://127.0.0.1:4180/'));
