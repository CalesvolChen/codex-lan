import {spawn} from 'node:child_process';
import {once} from 'node:events';
import {createInterface} from 'node:readline';
import {mkdtempSync,mkdirSync,readFileSync,writeFileSync,rmSync} from 'node:fs';
import {join} from 'node:path';
import {tmpdir} from 'node:os';
import {peerHost} from '../desktop/peer-invites.mjs';
import {peerSession} from '../desktop/peer-session.mjs';

const check=(condition,label)=>{if(!condition)throw Error(label)};
async function run(){
 const {ids,seeds}=JSON.parse(readFileSync(0,'utf8'));
 const base=mkdtempSync(join(tmpdir(),'two-pcs-'));
 let child,lines,exit;
 async function read(){
  const item=await lines.next();
  check(!item.done,'transport closed');return item.value;
 }
 async function start(){
  child=spawn(process.argv[2],[],{stdio:['pipe','pipe','ignore'],windowsHide:true});
  exit=once(child,'exit');
  lines=createInterface({input:child.stdout})[Symbol.asyncIterator]();
  for(const seed of seeds)child.stdin.write(Buffer.from(seed,'hex'));
  check(await read()==='ready','endpoint admission');
 }
 async function stop(){
  child.stdin.end();const [code]=await exit;check(code===0,'transport shutdown');
 }
 try{
  const hosts=ids.slice(0,2).map((host,index)=>{
   const directory=join(base,String(index));mkdirSync(directory);
   const projects=['shared','private'].map(id=>({id,name:'same name',rootPaths:[join(directory,id)]}));
   for(const p of projects)mkdirSync(p.rootPaths[0]);
   const rows=[],history=new Map();
   const adapter={
    list:()=>rows,history:id=>history.get(id),
    submit({creator,project,text,id}){
     const root=projects.find(p=>p.id===project).rootPaths[0];
     writeFileSync(join(root,'synthetic.txt'),text);
     if(!id){
      id=rows.length?'thread-'+rows.length:'same-thread';
      rows.push({id,project,creator,title:'same title'});history.set(id,[]);
     }
     history.get(id).push(text);
     const row=rows.find(t=>t.id===id);row.turn=String(history.get(id).length);row.activity='done';
     return {id:row.id,turn:row.turn};
    }
   };
   return peerHost({directory,host,projects:()=>projects,adapter});
  });
  async function send(h,c,body){
   child.stdin.write(h+' '+c+' '+JSON.stringify(body)+'\n');
   const frame=await read();
   check(frame.slice(0,64)===ids[c],'transport identity');
   const response=hosts[h].receive(frame.slice(0,64),JSON.parse(frame.slice(65)));
   child.stdin.write(JSON.stringify(response)+'\n');
   return JSON.parse(await read());
  }
  await start();
  console.log('PASS four distinct endpoints online through isolated private relay');
  const mobile=c=>peerSession((host,body)=>send(ids.indexOf(host),c,body));
  const first=mobile(2),second=mobile(3);
  async function pair(h,c,client){
   const peer=ids[c],owner=hosts[h];
   const grant=owner.invite({peer,grants:[{project:'shared',level:2}]});
   const claim={...grant,op:'claim'};
   check((await send(h,c===2?3:2,claim)).status===403,'wrong endpoint');
   check((await client.claim(grant)).status===202,'claim');
   check((await client.collect(ids[h])).status===202,'owner confirmation required');
   const approval=owner.approve(grant.id,peer);
   check(approval.status===200,'accept');
   const response=await client.collect(ids[h]);
   check(response.status===200,'collect');
   check((await send(h,c,claim)).status===403,'replay');
   return approval.device;
  }
  await pair(0,2,first);
  const guest=await pair(1,2,first);
  await pair(0,3,second);
  console.log('PASS first pairing without LAN pairing, owner review, wrong peer and replay');
  for(const h of [0,1]){
   first.select(ids[h]);
   const catalog=await first.request({op:'catalog'});
   check(catalog.projects.length===1&&catalog.projects[0].id==='shared','project scope');
   check((await first.request({op:'create',project:'private',text:'blocked'})).status===403,'hidden project');
   check((await first.request({op:'create',project:'shared',text:'file-'+h})).status===200,'write');
   first.draft('same-thread','draft-'+h);
   await first.refresh(ids[h]);
  }
  second.select(ids[0]);
  check(!(await second.request({op:'list'})).rows.length,'other guest history');
  check((await second.request({op:'history',id:'same-thread'})).status===403,'guessed thread');
  check((await second.request({op:'create',project:'shared',text:'return-edit'})).status===200,'reverse write');
  check((await first.tasks()).rows.length===2,'scoped tasks across both hosts');
  check((await second.tasks()).rows.length===1,'own task only');
  await stop();await start();
  for(const h of [0,1]){
   first.select(ids[h]);
   check(first.draft('same-thread')==='draft-'+h,'draft isolation');
   check((await first.request({op:'history',id:'same-thread'})).messages.join()==='file-'+h,'reconnect');
   check(readFileSync(join(base,String(h),'shared','synthetic.txt'),'utf8')===(h?'file-1':'return-edit'),'file isolation');
  }
  check((await first.request({op:'send',id:'same-thread',turn:'1',text:'follow'})).status===200,'follow up');
  check(!(await first.refresh(ids[0])).length,'misdirected event');
  const events=await first.refresh(ids[1]);
  check(events.length===1&&events[0].host===ids[1]&&!(await first.refresh(ids[1])).length,'event identity');
  console.log('PASS reconnect, isolated projects, identical thread IDs, drafts and scoped events');
  check(hosts[1].change(guest,'shared',1)===200,'downgrade');
  check((await first.request({op:'send',id:'same-thread',turn:'2',text:'blocked'})).status===403,'read only');
  check((await first.request({op:'history',id:'same-thread'})).status===200,'read');
  hosts[1].revoke(guest);
  check((await first.request({op:'catalog'})).status===403,'removed device');
  first.select(ids[0]);
  check((await first.request({op:'catalog'})).status===200,'other host still active');
  await stop();
  console.log('PASS permission downgrade, device revocation and independent host retention');
 }finally{
  if(child&&child.exitCode===null){child.kill();await exit;}
  rmSync(base,{recursive:true,force:true});
 }
}
run().catch(error=>{
 const safe=/^[A-Za-z ,_-]{1,70}$/.test(error.message)?error.message:'invalid fixture state';
 console.error('peer lab failed:',safe);process.exitCode=1;
});
