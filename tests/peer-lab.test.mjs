import test from 'node:test';
import assert from 'node:assert/strict';
import {randomBytes} from 'node:crypto';
import {mkdtempSync,rmSync,readFileSync} from 'node:fs';
import {registry} from '../desktop/devices.mjs';
import {permissions} from '../desktop/access.mjs';
import {join} from 'node:path';
import {tmpdir} from 'node:os';
import {peerHost} from '../desktop/peer-invites.mjs';
import {peerSession} from '../desktop/peer-session.mjs';

const key=()=>randomBytes(32).toString('hex');
function lab(t){
 const directory=mkdtempSync(join(tmpdir(),'peer-fixture-'));
 t.after(()=>rmSync(directory,{recursive:true,force:true}));
 const host=key(),peer=key(),other=key();
 const projects=['a','b'].map(id=>({id,name:'same',rootPaths:[join(directory,id)]}));
 const rows=[{id:'old',project:'a',turn:'0'},{id:'private',project:'b',turn:'0'}];
 let now=Date.now()+10000,writes=0,fail=false;
 const adapter={list:()=>rows,history:id=>[id],submit({creator,project,id}){
  writes++;
  if(fail)throw Error('interrupted');
  if(!id){id='t'+writes;rows.push({id,creator,project});}
  const row=rows.find(t=>t.id===id);row.turn=String(writes);return row;
 }};
 const start=()=>peerHost({directory,host,adapter,projects:()=>projects,clock:()=>now});
 let owner=start();
 const send=(b,who=peer)=>owner.receive(who,{host,...b});
 const invite=(options={})=>owner.invite({peer,grants:[{project:'a',level:2}],ttl:1000,...options});
 function pair(options={}){
  const grant=invite(options),who=options.peer??peer;
  assert.equal(send({...grant,op:'claim'},who).status,202);
  const {device,status}=owner.approve(grant.id,who);
  assert.equal(status,200);
  const collect=()=>send({op:'collect',id:grant.id},who);
  const {token}=collect();
  assert.ok(token&&collect().token===token);
  return {device,token,collect,call:b=>send({...b,token},who)};
 }
 return {get owner(){return owner},directory,host,peer,other,send,pair,invite,projects,rows,
  advance:()=>now+=1000,restart:()=>owner=start(),count:()=>writes,interrupt:()=>fail=true};
}

test('revocation invalidates unused and pending invitations and preserves original device files',t=>{
 const l=lab(t),path=name=>join(l.directory,name);
 const original=registry(path),admin=key(),guest=key();
 original.add(admin,'',true,'owner');original.add(guest,'',false,'guest');
 const access=permissions(original,l.projects);
 assert.equal(access.update({revision:access.summary().revision,
  changes:[{device:original.find(guest).id,project:'b',level:2}]}),200);
 const files=()=>['device','devices.tsv'].map(name=>readFileSync(path(name)));
 const before=files();
 const paired=l.pair(),unused=l.invite(),claimed=l.invite();
 assert.equal(paired.call({op:'catalog'}).status,200);
 assert.equal(l.send({...claimed,op:'claim'}).status,202);
 assert.equal(l.owner.revoke(paired.device),true);
 assert.equal(l.send({...unused,op:'claim'}).status,403);
 assert.equal(l.owner.approve(claimed.id,l.peer).status,403);
 l.restart();
 assert.deepEqual(files(),before);
 const after=registry(path);
 assert.ok(after.find(admin)?.role==='admin'&&permissions(after,l.projects).level(after.find(guest),'b')===2);
});

test('task aggregation drops results from a forgotten and re-paired computer',async()=>{
 const a=key(),b=key();
 let session=peerSession(async host=>{
  if(host===b){session.remove(a);session.add(a,key());}
  return {status:200,rows:[{id:'same'}]};
 });
 session.add(a,key());session.add(b,key());
 assert.deepEqual((await session.tasks()).rows.map(r=>r.host),[b]);
});

test('first pairing requires a private invitation, transport identity and local owner decision',t=>{
 const l=lab(t),grant=l.invite(),body={...grant,op:'claim'};
 for(const op of ['pair','approve','invite','catalog','devices','list','discover','grant'])
  assert.equal(l.send({...body,op}).status,403);
 assert.equal(l.send({...body,host:key()}).status,403);
 assert.equal(l.send({...body,peer:l.peer},l.other).status,403);
 assert.equal(l.send(body).status,202);
 assert.equal(l.send(body).status,403);
 assert.equal(l.owner.approve(grant.id,l.other).status,403);
 const [pending]=l.owner.review();
 assert.equal(pending.history,false);
 assert.ok(!('code' in pending));
 l.owner.cancel(grant.id);
 assert.equal(l.owner.approve(grant.id,l.peer).status,403);
 assert.equal(l.send({op:'collect',id:grant.id}).status,403);
});

test('expired, cancelled and interrupted invitations cannot leave an orphan authorization',t=>{
 const l=lab(t);
 for(const step of ['expired','cancelled','restart']){
  const g=l.invite();
  if(step==='expired')l.advance();
  if(step==='cancelled')l.owner.cancel(g.id);
  if(step==='restart')l.restart();
  assert.equal(l.send({...g,op:'claim'}).status,403);
 }
 const first=l.pair();l.advance();
 assert.equal(first.call({op:'catalog'}).status,403);
 const next=l.pair();l.restart();
 assert.equal(next.call({op:'list'}).status,403);
 assert.equal(l.pair().call({op:'catalog'}).status,200);
});

test('root changes invalidate outstanding offers and existing grants',t=>{
 const l=lab(t),g=l.invite();
 assert.equal(l.send({...g,op:'claim'}).status,202);
 l.projects[0].rootPaths=['changed'];
 assert.equal(l.owner.approve(g.id,l.peer).status,409);
 const {call}=l.pair({history:true});
 assert.equal(call({op:'list'}).rows.length,1);
 l.projects[0].rootPaths=['moved'];
 assert.deepEqual(call({op:'catalog'}).projects,[]);
 assert.equal(call({op:'history',id:'old'}).status,403);
 assert.equal(call({op:'create',project:'a',request:key(),text:'test'}).status,403);
});

test('guest sessions survive restart but never inherit admin, private threads or other guests',t=>{
 const l=lab(t),a=l.pair();
 assert.deepEqual(a.call({op:'list'}).rows,[]);
 assert.equal(a.collect().status,403);
 const b=l.pair({peer:l.other});
 assert.equal(b.call({op:'catalog'}).status,200);
 const created=a.call({op:'create',project:'a',text:'change',request:key(),role:'admin'});
 l.restart();
 assert.equal(a.call({op:'history',id:created.id}).status,200);
 assert.equal(b.call({op:'history',id:created.id}).status,403);
 assert.deepEqual(b.call({op:'events'}).rows,[]);
 assert.equal(l.send({op:'list',token:a.token},l.other).status,403);
 for(const op of ['approve','grant','archive','admin','send','history']){
  assert.equal(a.call({op,project:'a',id:'private',turn:'0',text:'denied',request:key()}).status,403);
 }
 assert.equal(a.call({op:'send',id:created.id,turn:created.turn,text:'x',files:['x'],request:key()}).status,403);
 assert.equal(l.count(),1);
 assert.ok(l.owner.revoke(a.device));
 l.restart();
 assert.equal(a.call({op:'list'}).status,403);
 assert.equal(b.call({op:'list'}).status,200);
});

test('history access is explicit and is not inherited on a newly granted project',t=>{
 const l=lab(t),a=l.pair({history:true,grants:[{project:'a',level:1}]});
 assert.equal(a.call({op:'history',id:'old'}).status,200);
 assert.equal(a.call({op:'send',id:'old',turn:'0',text:'x',request:key()}).status,403);
 assert.equal(l.owner.change(a.device,'b',2),200);
 assert.equal(a.call({op:'history',id:'private'}).status,403);
 l.owner.change(a.device,'a',0);l.owner.change(a.device,'a',2);
 assert.equal(a.call({op:'history',id:'old'}).status,403);
});

test('lost receipts, stale turns and uncertain writes do not duplicate dispatch',t=>{
 const l=lab(t),a=l.pair();
 const create={op:'create',project:'a',text:'x',request:key()};
 const created=a.call(create);
 l.restart();
 assert.deepEqual(a.call(create),created);
 assert.equal(a.call({...create,text:'changed'}).status,409);
 const send={op:'send',id:created.id,turn:created.turn,text:'x',request:key()};
 assert.equal(a.call(send).status,200);
 assert.equal(a.call(send).status,200);
 assert.equal(a.call({...send,request:key()}).status,409);
 l.interrupt();
 const uncertain={...create,request:key()};
 assert.throws(()=>a.call(uncertain),/interrupted/);
 l.restart();
 assert.equal(a.call(uncertain).status,409);
 assert.equal(l.count(),3);
 l.owner.change(a.device,'a',0);
 assert.equal(a.call(create).status,403);
});

test('A to B to A drops late replies and old event pages, forgetting clears only one draft',async()=>{
 const pending=[],s=peerSession(()=>new Promise(resolve=>pending.push(resolve)));
 const a=key(),b=key();
 s.add(a,key());s.add(b,key());s.select(a);s.draft('same','A');
 const reply=s.request({op:'list'});
 s.select(b);s.draft('same','B');s.select(a);
 pending.shift()({status:200});assert.equal((await reply).stale,true);
 const past=s.refresh(a),latest=s.refresh(a);
 const page=turn=>({status:200,rows:[{id:'same',turn,activity:'done'}]});
 pending.pop()(page('2'));await latest;
 pending.shift()(page('1'));assert.deepEqual(await past,[]);
 const repeat=s.refresh(a);pending.shift()(page('2'));assert.deepEqual(await repeat,[]);
 s.remove(a);s.add(a,key());s.select(a);assert.equal(s.draft('same'),'');
 s.select(b);assert.equal(s.draft('same'),'B');
});

test('lost activation and write responses recover on the original authenticated host only',async t=>{
 const l=lab(t),other=key();
 let drop='catalog';
 const s=peerSession(async(host,body)=>{
  if(host===other)throw Error('offline');
  const response=l.send(body);
  if(body.op===drop){drop='';throw Error('lost response');}
  return response;
 });
 const grant=l.invite();
 await s.claim(grant);l.owner.approve(grant.id,l.peer);
 await assert.rejects(s.collect(l.host),/lost response/);
 assert.deepEqual(s.computers(),[]);
 assert.equal((await s.collect(l.host)).status,200);
 s.add(other,key());s.select(l.host);
 drop='create';
 const body={op:'create',project:'a',text:'demo'};
 await assert.rejects(s.request(body),/lost response/);
 assert.equal((await s.request(body)).unresolved,true);
 s.select(other);assert.equal((await s.retry()).status,404);
 s.select(l.host);assert.equal((await s.retry()).status,200);
 assert.equal(l.count(),1);
 const tasks=await s.tasks();
 assert.deepEqual(tasks.unavailable,[other]);
 assert.equal(tasks.rows.length,1);
 assert.ok(tasks.rows[0].host===l.host);
});
