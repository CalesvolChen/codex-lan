import test from 'node:test';
import assert from 'node:assert/strict';
import {mkdtemp, mkdir, writeFile, link, rm} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {media} from '../desktop/workspace.mjs';

test('chat deliverables require explicit assistant links inside the owning visualization folder',{skip:process.platform!=='win32'},async t=>{
 const root=await mkdtemp(join(tmpdir(),'chat-links-'));
 t.after(()=>rm(root,{recursive:true,force:true}));
 const id='00000000-0000-0000-0000-000000000001';
 const dir=join(root,'2026','01','02',id,'nested').replaceAll('\\','/');
 await mkdir(dir,{recursive:true});
 const read=(text,thread=id,type='agentMessage')=>media({type,text,content:[{type:'text',text}]},
  {id:thread,cwd:join(root,'project')},join(root,'phone'),root);
 for(const name of ['demo (2).html','all.ZIP']){
  const file=dir+'/'+name,source='<'+file+'>',body='- [open]('+source+')';
  assert.deepEqual(read(body),[]);
  await writeFile(file,Buffer.alloc(1970847));
  assert.deepEqual(read(body).map(f=>[f.name,f.source,f.size]),[[name,source,1970847]]);
  assert.deepEqual(read(body,id.replace('1','2')),[]);
  assert.deepEqual(read(body,id,'userMessage'),[]);
  assert.deepEqual(read(body.replace('[open]','![open]')),[]);
  assert.deepEqual(read(body.replace('nested/','nested/../nested/')),[]);
  await link(file,file+'.alias');
  assert.deepEqual(read(body),[]);
 }
 for(const name of ['.hidden.html','code.js','notes.md','raw.png']){
  await writeFile(dir+'/'+name,'test');
  assert.deepEqual(read('[open](<'+dir+'/'+name+'>)'),[]);
 }
});
