import {createHash} from 'node:crypto';

// Scope a grant to the selected local project and its original roots.
const stamp=p=>createHash('sha256').update(JSON.stringify([p.id,p.rootPaths])).digest('hex');
export function permissions(registry,projects){
 const keys=new Map(projects.map(p=>[p.id,stamp(p)]));
 const revision=registry.revision+':'+createHash('sha256').update(JSON.stringify([...keys])).digest('hex');
 const devices=registry.guests().map(d=>({...d,grants:d.grants.filter(g=>keys.has(g.project)&&keys.get(g.project)===g.key)}));
 const shared=new Set(devices.flatMap(d=>d.grants.map(g=>g.project)));
 function level(device,id){
  if(device?.role==='admin')return 2;
  return devices.find(d=>d.id===device?.id)?.grants.find(g=>g.project===id)?.level||0;
 }
 function update(body){
  if(body.revision!==revision||!revision.startsWith(registry.revision+':'))return 409;
  if(!Array.isArray(body.changes)||!body.changes.length)return 400;
  const updates=new Map();
  for(const change of body.changes){
   if(!change)return 400;
   const {device,project,level}=change;
   const d=devices.find(d=>d.id===device);
   if(!d||!keys.has(project)||![0,1,2].includes(level))return 400;
   const grants=(updates.get(device)||d.grants).filter(g=>g.project!==project);
   if(level)grants.push({project,key:keys.get(project),level});
   updates.set(device,grants);
  }
  registry.assign(updates);return 200;
 }
 return {level,shared,update,summary:()=>({revision,projects:projects.map(({id,name})=>({id,name})),
  devices:devices.map(({id,name,grants})=>({id,name,grants:grants.map(({project,level})=>({project,level}))}))})};
}

const common=new Set(['/info','/apk','/list','/projects','/watch','/events','/delivery','/find','/machine']);
const reading=new Set(['/history','/text','/tasks','/usage','/stream','/files','/attachments','/turnfiles',
 '/media','/preview','/review','/continuity','/pin','/goal','/modes']);
const developing=new Set(['/create','/send','/receipt','/chunk','/inventory','/dictate','/predict','/answer',
 '/decision','/control','/native','/workbench','/action','/handoff','/reading','/mark','/archive']);
export function guestAllowed(route,level,body){
 if(route==='/selection')return level>=(Object.hasOwn(body,'base')||body.history===true?2:1);
 if(route==='/queue')return level===2&&(!body.op||['add','edit','drop','move','pause','resume'].includes(body.op));
 if(common.has(route))return true;
 if(reading.has(route))return level>=1;
 return level===2&&developing.has(route);
}
