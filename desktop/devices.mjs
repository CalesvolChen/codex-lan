import {randomUUID,createHash} from 'node:crypto';
import fs from 'node:fs';
const digest=s=>createHash('sha256').update(s).digest('hex');
const label=value=>typeof value==='string'?Array.from(value.replace(/[\p{Cc}\p{Cf}\p{Zl}\p{Zp}]/gu,' ').replace(/\s+/gu,' ').trim()).slice(0,40).join(''):'';
// Older clients reported Build.MODEL even when a marketing name was available.
const products=new Map([['2410DPN6CC','Xiaomi 15 Pro'],['24091RPADC','Xiaomi Pad 7 Pro']]);
const product=value=>products.get(label(value))||label(value);
function display(e){
 const name=e.alias||e.mobileName||e.systemName||e.name;
 return e.model&&name.toLowerCase()!==e.model.toLowerCase()?name+' · '+e.model:name;
}
export function registry(file){
 const path=file('device');
 const old=fs.existsSync(path)?fs.readFileSync(path,'utf8').trim():'';
 let entries=/^[a-f0-9]{64}$/.test(old)?[{id:randomUUID(),name:'原配对设备',hash:old,review:false}]:old?JSON.parse(old):[];
 // A legacy approval flag is never proof of ownership.
 entries=entries.map(e=>e.role==='admin'||e.role==='guest'?e:{...e,role:'guest',review:false,grants:[]});
 let revision=randomUUID();
 function save(next){
  revision=randomUUID();
  if(next.length){
   fs.writeFileSync(path+'.new',JSON.stringify(next),{mode:0o600});
   fs.renameSync(path+'.new',path);
  }else fs.rmSync(path,{force:true});
  entries=next;
  fs.writeFileSync(file('devices.tsv'),entries.map(e=>[e.id,display(e),e.role==='admin'?'1':'0',e.mobileName||e.systemName||e.name,e.alias||''].join('\t')).join('\n'));
 }
 if(old){
  for(const entry of entries)if(entry.model)entry.model=product(entry.model);
  save(entries);
 }
 return {
  get revision(){return revision},
  byId(id){return entries.find(e=>e.id===id)},
  guests(){return entries.filter(e=>e.role==='guest').map(e=>({id:e.id,name:display(e),grants:e.grants}))},
  profile(id,model,mobileName){
   const e=entries.find(x=>x.id===id);
   const next=product(model)||e.model||'',custom=mobileName===undefined?e.mobileName||'':label(mobileName);
   if(next!==e.model||custom!==e.mobileName){
    Object.assign(e,{model:next,mobileName:custom});save(entries);
   }
   return {mobileName:custom,model:next,systemName:e.systemName||e.name,alias:e.alias||'',display:display(e)};
  },
  assign(changes){
   save(entries.map(e=>changes.has(e.id)&&e.role==='guest'?{...e,grants:changes.get(e.id)}:e));
  },
  has(id){return entries.some(e=>e.id===id)},
  get count(){return entries.length},
  find(token){const hash=digest(token);return entries.find(e=>e.hash===hash)},
  rename(id,value,local=false){
   const entry=entries.find(e=>e.id===id),name=label(value);
   if(!entry||(!local&&!name))return;
   const systemName=local?entry.systemName||entry.name:name,alias=local?name:entry.alias||'';
   if(entry.systemName===systemName&&(entry.alias||'')===alias)return;
   // Preserve the authorization object used by active streams.
   Object.assign(entry,{systemName,alias,name:alias||systemName});
   save(entries);
  },
  add(token,model,review,deviceName){
   const name=label(deviceName)||product(model)||'Android';
   save([...entries,{id:randomUUID(),hash:digest(token),name,systemName:name,model:product(model),review,role:review?'admin':'guest',grants:[]}]);
  },
  remove(id){save(entries.filter(e=>e.id!==id))},
  role(id,review){save(entries.map(e=>e.id===id?{...e,review,role:review?'admin':'guest',grants:[]}:e))}
 };
}
