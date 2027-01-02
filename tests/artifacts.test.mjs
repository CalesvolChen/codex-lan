import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {join} from 'node:path';
import {tmpdir} from 'node:os';
import {createHash} from 'node:crypto';
import {DatabaseSync} from 'node:sqlite';
import {transfer,assemble,review,projectFile,part} from '../desktop/library.mjs';
import {media,tasks,toolParts} from '../desktop/workspace.mjs';
import {validMessage} from '../desktop/compose.mjs';

function fixture(t){
 const root=fs.realpathSync.native(fs.mkdtempSync(join(tmpdir(),'artifacts-')));
 t.after(()=>fs.rmSync(root,{recursive:true,force:true}));
 return root;
}
const sha=b=>createHash('sha256').update(b).digest('hex');
test('large manifests, empty files, chunk integrity and resumed offsets',async t=>{
 const root=fixture(t),files=[];
 for(let i=0;i<15;i++){
  const bytes=Buffer.from(i?String(i):''),digest=sha(bytes);
  const meta={name:i+'.txt',size:bytes.length,digest};
  assert.equal(transfer(root,'device',meta).offset,0);
  if(i){
   const b={...meta,offset:0,data:bytes.toString('base64'),check:digest};
   assert.throws(()=>transfer(root,'device',{...b,check:'bad'}));
   assert.equal(transfer(root,'device',b).offset,bytes.length);
   assert.equal(transfer(root,'device',meta).offset,bytes.length);
  }
  files.push(meta);
 }
 assert.ok(validMessage({text:'',files}));
 assert.equal((await assemble(root,'device','',files)).text.split('[附件 ').length,16);
 assert.equal(transfer(root,'device',{digest:sha('large'),size:105*1024*1024}).offset,0);
 assert.throws(()=>transfer(root,'device',{digest:'../other',size:1}));
 fs.writeFileSync(join(root,'empty.bin'),'');
 assert.equal(part(projectFile(root,'empty.bin'),0).data,'');
});
test('directory search continues after 80 results and never exposes protected names',async t=>{
 const root=fixture(t);
 for(let i=0;i<211;i++)fs.writeFileSync(join(root,'test'+i+'.dat'),'');
 for(const name of ['test.env','test.private.png','test.pem','test.key','test.credentials.json']){
  fs.writeFileSync(join(root,name),'secret');
  await assert.rejects(review(root,{op:'preview',path:name,screen:true}));
 }
 const found=[];let cursor;
 do{
  const page=await review(root,{op:'search',query:'test',cursor});
  found.push(...page.rows.map(row=>row.path));cursor=page.cursor;
 }while(cursor);
 assert.equal(new Set(found).size,211);
 assert.equal(found.length,211);
});
test('Markdown links beyond item twenty include only real project files',{skip:process.platform!=='win32'},t=>{
 const cwd=fixture(t);
 fs.writeFileSync(join(cwd,'report.txt'),'x');
 fs.writeFileSync(join(cwd,'.env'),'x');
 const text='[report](report.txt) '.repeat(24)+'[secret](.env)';
 const items=media({type:'agentMessage',text},{cwd,projectFiles:true},cwd);
 assert.equal(items.length,24);
 assert.ok(items.every(item=>item.name==='report.txt'));
});
test('tool result text, structured fields and embedded data are separated from URI links',()=>{
 const db=new DatabaseSync(':memory:');
 try{
  db.exec('CREATE TABLE thread_items(thread_id,rollout_ordinal,item_type,item_json)');
  const m={type:'mcpToolCall',result:{content:[{type:'text',text:'hello'},{type:'image',mimeType:'image/png',data:'YWJj'},{type:'resource_link',uri:'file:///ignored'}],structuredContent:{count:7}}};
  db.prepare('INSERT INTO thread_items VALUES (?,?,?,?)').run('t',1,m.type,JSON.stringify(m));
  const [s]=tasks((_,fn)=>fn(db),{id:'t'}).steps;
  assert.match(s.body,/hello/);assert.match(s.body,/"count": 7/);
  assert.deepEqual(s.assets,[{index:1,name:'tool-2.png',size:3}]);
  assert.equal(toolParts(m)[0].data,'YWJj');
 }finally{db.close()}
});
