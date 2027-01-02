import fs from 'node:fs';
import {join} from 'node:path';
import {randomUUID} from 'node:crypto';

export function projects(db){
 return db('.codex-global-state',d=>{
  const get=k=>JSON.parse(d.prepare('SELECT value FROM settings WHERE key=?').get(k)?.value||'null');
  const order=[...(get('pinned-project-ids')||[]),...(get('project-order')||[])];
  const rank=id=>order.includes(id)?order.indexOf(id):Infinity;
  return Object.values(get('local-projects')||{}).filter(p=>p.name&&p.id&&p.rootPaths?.length&&p.rootPaths.every(r=>typeof r==='string'&&/^[A-Za-z]:[\\/]/.test(r)))
   .sort((a,b)=>rank(a.id)-rank(b.id));
 });
}

export function validMessage({text,files}){
 return typeof text==='string'&&text.length<=32000&&
  (text.trim().length>0||(Array.isArray(files)&&files.length>0&&files.length<=128));
}

export function prepare(root,text,files=[]){
 if(!Array.isArray(files)||files.length>5)throw Error('files');
 const items=[],dir=join(root,'attachments',randomUUID()),uploads=[];
 let total=0;
 for(const f of files){
  if(typeof f?.data!=='string'||typeof f.name!=='string'||f.data.length>11200000)throw Error('file');
  const bytes=Buffer.from(f.data,'base64');
  if(!bytes.length||bytes.toString('base64')!==f.data||(total+=bytes.length)>8388608)throw Error('size');
  const name=f.name.replace(/[^\p{L}\p{N}._ -]/gu,'_').slice(-100).replace(/[. ]+$/,'')||'file';
  const path=join(dir,(uploads.length+1)+'-'+name);
  if(f.image){
   if(!(bytes.subarray(0,8).toString('hex')==='89504e470d0a1a0a'||bytes.subarray(0,3).toString('hex')==='ffd8ff'||(bytes.toString('ascii',0,4)==='RIFF'&&bytes.toString('ascii',8,12)==='WEBP')))throw Error('image');
   items.push({type:'localImage',path});
  }else text+='\n[附件 '+name+']('+path.replaceAll('\\','/')+')';
  uploads.push({bytes,path});
 }
 if(uploads.length){
  fs.mkdirSync(dir,{recursive:true});
  for(const u of uploads)fs.writeFileSync(u.path,u.bytes,{flag:'wx'});
 }
 return {items,text};
}
