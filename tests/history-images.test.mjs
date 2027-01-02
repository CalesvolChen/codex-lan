import test from 'node:test';
import assert from 'node:assert/strict';
import {mkdtemp,mkdir,writeFile,link,symlink,rm} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import {join,dirname} from 'node:path';
import {media} from '../desktop/workspace.mjs';
import {projectFile} from '../desktop/library.mjs';

test('historical image links and embeds share the same project boundary',{skip:process.platform!=='win32'},async t=>{
 const root=await mkdtemp(join(tmpdir(),'history-images-'));
 t.after(()=>rm(root,{recursive:true,force:true}));
 const cwd=join(root,'project'),dir='.fusionhub/demo-stills-0102/';
 const png=Buffer.from('89504e470d0a1a0a','hex');
 const put=async(name,data=png)=>{
  const file=join(cwd,name);
  await mkdir(dirname(file),{recursive:true});
  await writeFile(file,data);
  return file.replaceAll('\\','/');
 };
 const read=(text,projectFiles=true,type='agentMessage')=>media({type,text,content:[{type:'text',text}]},
  {cwd,projectFiles},join(root,'phone'));
 const urls=await Promise.all(['all',1,2,3,4,5].map(i=>put(dir+i+'.png')));
 const body=urls.map((url,i)=>(i?'':'!')+'[preview]('+url+')').join('\n\n');
 for(const permission of [true,false]){
  assert.deepEqual(read(body,permission).map(f=>f.source),urls);
  assert.deepEqual(read(body,permission,'userMessage'),[]);
 }
 assert.equal(projectFile(cwd,dir+'1.png').name,'1.png');
 for(const name of ['picture.png','普通项目/效果 01.png','build/ui/test.png','work/test/shot.png',
  '.other-tool/run-17/a.png','nested/.cache/draft/new.png','outputs/a.png']){
  const file=await put(name);
  for(const src of [file,name,'<'+file+'>',encodeURI(file),file.replaceAll('/','\\')]){
   for(const flag of [false,true]){
    const body='![inline]('+src+') [open]('+src+')';
    assert.deepEqual(read(body,flag).map(f=>f.source),[src,src]);
   }
  }
 }
 const other=await put('../project-two/.generator/new.png');
 const text='[open]('+other+')';
 assert.deepEqual(read(text),[]);
 assert.deepEqual(media({type:'agentMessage',text},{cwd:join(root,'project-two')},join(root,'phone')).map(f=>f.source),[other]);
 assert.deepEqual(read('[x](outputs/../picture.png)'),[]);
 assert.deepEqual(read('[x](outputs/'+encodeURIComponent('../picture.png')+')'),[]);
 assert.deepEqual(read('[x]('+await put('outputs/fake.png','no')+')'),[]);
 for(const name of ['.git/stills/a.png','.fusionhub/config/a.png',dir+'.hidden.png',dir+'private.png',
  '.ssh/a.png','.aws/a.png','.env/a.png','outputs/token.png','work/credentials/a.png',
  '.tool/.secrets/preview.png','build/backup-private-key.png','temp/session.png',
  dir+'token-backup.png',dir+'secret/a.png',dir+'a.mp4','../'+dir+'other.png']){
  const file=await put(name);
  assert.deepEqual(read('![x]('+file+') [x]('+file+')'),[],name);
 }
 const doc=await put(dir+'a.txt','hello');
 assert.equal(read('[open]('+doc+')')[0].name,'a.txt');
 const fake=await put(dir+'fake.png','not a picture');
 assert.deepEqual(read('![x]('+fake+')'),[]);
 assert.deepEqual(read(body.replaceAll(dir,dir+'%2e%2e/demo-stills-0102/')),[]);
 await link(urls[0],join(root,'alias'));
 assert.equal(read(body).length,5);
 await symlink(root,join(cwd,'.fusionhub','other-stills'),'junction');
 await writeFile(join(root,'outside.png'),png);
 assert.deepEqual(read('![x](.fusionhub/other-stills/outside.png)'),[]);
});
