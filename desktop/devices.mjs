import {randomUUID,createHash} from 'node:crypto';
import fs from 'node:fs';
const digest=s=>createHash('sha256').update(s).digest('hex');
export function registry(file){
 const path=file('device');
 const old=fs.existsSync(path)?fs.readFileSync(path,'utf8').trim():'';
 let entries=/^[a-f0-9]{64}$/.test(old)?[{id:randomUUID(),name:'原配对设备',hash:old,review:false}]:old?JSON.parse(old):[];
 function save(next){
  if(next.length){
   fs.writeFileSync(path+'.new',JSON.stringify(next),{mode:0o600});
   fs.renameSync(path+'.new',path);
  }else fs.rmSync(path,{force:true});
  entries=next;
  fs.writeFileSync(file('devices.tsv'),entries.map(e=>[e.id,e.name,e.review?'1':'0'].join('\t')).join('\n'));
 }
 if(old)save(entries);
 return {
  has(id){return entries.some(e=>e.id===id)},
  get count(){return entries.length},
  find(token){const hash=digest(token);return entries.find(e=>e.hash===hash)},
  add(token,model,review){
   const name=String(model||'Android').replace(/[^\p{L}\p{N} ._-]/gu,'').trim().slice(0,40)||'Android';
   save([...entries,{id:randomUUID(),hash:digest(token),name,review}]);
  },
  remove(id){save(entries.filter(e=>e.id!==id))},
  role(id,review){save(entries.map(e=>e.id===id?{...e,review}:e))}
 };
}
