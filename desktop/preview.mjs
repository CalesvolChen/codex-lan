import fs from 'node:fs';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {execFileSync} from 'node:child_process';
import {createInterface} from 'node:readline';
import {randomUUID} from 'node:crypto';
import {projectFile,safe} from './library.mjs';

const types={html:'text/html',htm:'text/html',css:'text/css',js:'text/javascript',mjs:'text/javascript',json:'application/json',
 svg:'image/svg+xml',png:'image/png',jpg:'image/jpeg',jpeg:'image/jpeg',gif:'image/gif',webp:'image/webp',ico:'image/x-icon',
 woff:'font/woff',woff2:'font/woff2',ttf:'font/ttf',wasm:'application/wasm',mp4:'video/mp4',mp3:'audio/mpeg',webm:'video/webm',avif:'image/avif'};
const client=fs.readFileSync(new URL('./preview-client.js',import.meta.url));
const deny=()=>{throw Error('preview unavailable')};
function validPort(p){
 if(!Number.isInteger(p)||p<1024||p>65535||[9336,9222,18773,Number(process.env.CODEX_LAN_PORT)].includes(p))deny();
 return p;
}
export function location(raw){
 if(typeof raw!=='string'||raw.length>8192||!/^\/(?!\/)/.test(raw)||/[\\#\x00-\x1f]/.test(raw))deny();
 const name=decodeURIComponent(raw.split('?')[0]).slice(1);
 if(/[%\\]|(?:^|\/)(?:@fs|__open-in-editor|\.{1,2})(?:\/|$)/i.test(name)||name&&!safe(name.replace(/\/$/,'')))deny();
 const url=new URL(raw,'http://localhost');
 for(const [key,value] of url.searchParams){
  if(!/^[a-z0-9._-]{1,128}$/i.test(key)||/[\\/:%\x00-\x1f]/.test(value)||value&&!safe(value))deny();
 }
 return {name,route:url.pathname+url.search};
}
function bytes(type,buf){
 return {type,data:buf.toString('base64')};
}
export function asset(folder,entry,raw){
 if(!/\.html?$/i.test(entry))deny();
 const main=projectFile(folder,entry);
 const {name}=location(raw);
 const type=Object.hasOwn(types,path.extname(name).slice(1).toLowerCase())&&types[path.extname(name).slice(1).toLowerCase()];
 if(!type)deny();
 const file=projectFile(path.dirname(main.path),name);
 if(file.size>16777216)deny();
 return bytes(type,fs.readFileSync(file.path));
}

// Only the local computer can register an already running development server.
// Stop sharing on exit, listener replacement or expired heartbeat.
function owner(port){
 const lines=execFileSync(path.join(process.env.SystemRoot,'System32','netstat.exe'),['-ano','-p','tcp'],{windowsHide:true,timeout:4000,encoding:'utf8'});
 const match=lines.split(/\r?\n/).map(x=>x.trim().split(/\s+/)).find(x=>
  ['127.0.0.1:'+port,'0.0.0.0:'+port].includes(x[1])&&x[2]==='0.0.0.0:0'&&x[3]==='LISTENING');
 if(!match)deny();
 return match[4];
}
const registration=(root,port)=>path.join(root,'preview-'+validPort(port)+'.json');
function pagePath(input){
 const pathOnly=input.split(/[?#]/)[0];
 return location(pathOnly).route;
}
function share(root,port){
 const file=registration(root,port),pid=owner(port),folder=fs.realpathSync.native(process.cwd()),nonce=randomUUID();
 const page=file+'.'+nonce;
 const write=()=>{
  if(owner(port)!==pid)deny();
  fs.writeFileSync(file+'.'+nonce+'.tmp',JSON.stringify({folder,pid,nonce}));
  fs.renameSync(file+'.'+nonce+'.tmp',file);
 };
 write();
 console.log('Sharing project preview on port '+port+'. Press Ctrl+C to stop.');
 if(process.stdin.isTTY){
  console.log('Paste a local URL to share its path, or press Enter to show the last shared page.');
  createInterface({input:process.stdin}).on('line',line=>{
   try{
    if(line){
     const u=new URL(line,'http://127.0.0.1:'+port);
     if(!['127.0.0.1','localhost'].includes(u.hostname)||u.port!==String(port)||u.protocol!=='http:')deny();
     fs.writeFileSync(page,pagePath(u.pathname));
    }
    console.log('http://127.0.0.1:'+port+pagePath(fs.readFileSync(page,'utf8')));
   }catch{console.log('No available page')}
  });
 }
 process.on('exit',()=>{
  try{fs.unlinkSync(page)}catch{}
  try{if(JSON.parse(fs.readFileSync(file)).nonce===nonce)fs.unlinkSync(file)}catch{}});
 setInterval(()=>{try{write()}catch{process.exit(1)}},2000);
}
if(process.argv[1]&&path.resolve(process.argv[1])===fileURLToPath(import.meta.url))
 share(path.join(process.env.LOCALAPPDATA,'CodexLAN','phone'),Number(process.argv[2]));

const sockets=new Map();
function dispose(key){
 const item=sockets.get(key);
 if(item){sockets.delete(key);item.ws.close();item.wake?.()}
}
setInterval(()=>{for(const [key,item] of sockets)if(item.until<Date.now())dispose(key)},5000).unref();
export function disconnectPreview(device){
 for(const [key,item] of sockets)if(item.device===device)dispose(key);
}
async function messages(url,b,device,nonce){
 const key=JSON.stringify([device,b.id,nonce,b.channel]);
 if(typeof b.channel!=='string'||!/^[a-f0-9-]{36}$/.test(b.channel))deny();
 if(b.action==='open'){
  if(sockets.has(key)||[...sockets.values()].filter(x=>x.device===device).length>=12)deny();
  const ws=new WebSocket(url.replace(/^http:/,'ws:'),b.protocols);
  const item={ws,device,queue:[],until:Date.now()+25000};
  sockets.set(key,item);
  const push=event=>{
   if(item.queue.length>=128){dispose(key);return}
   item.queue.push(event);item.wake?.();
  };
  ws.onopen=()=>push({type:'open',protocol:ws.protocol});
  ws.onmessage=e=>typeof e.data==='string'&&e.data.length<=1048576?push({type:'message',data:e.data}):dispose(key);
  ws.onerror=()=>push({type:'error'});
  ws.onclose=()=>push({type:'close'});
  return {};
 }
 const item=sockets.get(key);
 if(!item)deny();
 if(b.action==='close'){dispose(key);return {}}
 if(b.action==='send'&&typeof b.message==='string'){item.ws.send(b.message);return {}}
 if(b.action!=='poll'||item.wake)deny();
 item.until=Date.now()+25000;
 if(!item.queue.length)await new Promise(resolve=>{
  const timer=setTimeout(()=>item.wake?.(),7000);
  item.wake=()=>{clearTimeout(timer);item.wake=null;resolve()};
 });
 if(!sockets.has(key))deny();
 return {events:item.queue.splice(0,8)};
}
export async function preview(root,folder,b,device,write){
 if(!folder)deny();
 const {route}=location(b.route);
 if(!b.port)return asset(folder,b.entry,route);
 const file=registration(root,b.port);
 if(Date.now()-fs.statSync(file).mtimeMs>5500)deny();
 const reg=JSON.parse(fs.readFileSync(file));
 if(reg.folder.toLowerCase()!==folder.toLowerCase())deny();
 const url='http://127.0.0.1:'+b.port+route;
 if(b.action){
  if(!write)deny();
  const page=file+'.'+reg.nonce;
  if(b.action==='remember'){
   fs.writeFileSync(page,pagePath(route));
   return {};
  }
  if(b.action==='resume')return {route:pagePath(fs.readFileSync(page,'utf8'))};
  return messages(url,b,device,reg.nonce);
 }
 if(route==='/__codex_preview.js')return bytes('text/javascript',client);
 // Vite emits a machine-specific /@fs import for its client bootstrap.
 // Map only this runtime module. Never resolve a supplied filesystem URL.
 const runtime=route==='/__codex_vite_runtime.js';
 const source=runtime?'http://127.0.0.1:'+b.port+'/@vite/env':url;
 const headers={Accept:b.stylesheet===true?'text/css,*/*;q=0.1':'*/*'};
 const response=await fetch(source,{headers,redirect:'error',signal:AbortSignal.timeout(12000)});
 if(!response.ok||!response.body)deny();
 let size=0;const chunks=[];
 for await(const chunk of response.body){
  size+=chunk.length;if(size>16777216)deny();
  chunks.push(chunk);
 }
 const type=response.headers.get('content-type')?.split(';')[0]||'application/octet-stream';
 let data=Buffer.concat(chunks);
 if(runtime&&!/^(text|application)\/javascript$/.test(type))deny();
 if(route==='/@vite/client'&&type.includes('javascript')){
  data=Buffer.from(data.toString('utf8').replace(/(import\s*["'])\/@fs\/[^"'\r\n]+\/vite\/dist\/client\/env\.mjs(["'])/g,'$1/__codex_vite_runtime.js$2'));
 }
 if(type==='text/html'&&write){
  const html=data.toString('utf8'),tag='<script src="/__codex_preview.js"></script>';
  const i=html.match(/^\s*<!doctype[^>]*>/i)?.[0].length||0;
  data=Buffer.from(html.slice(0,i)+tag+html.slice(i));
 }
 return bytes(type,data);
}
