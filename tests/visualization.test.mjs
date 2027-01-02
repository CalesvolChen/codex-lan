import test from 'node:test';
import assert from 'node:assert/strict';
import {mkdtemp,mkdir,writeFile,rm,link} from 'node:fs/promises';
import {join} from 'node:path';
import {tmpdir} from 'node:os';
import {visualization} from '../desktop/visualization.mjs';

test('visualizations require the original assistant line, thread and a bounded standalone HTML file',async t=>{
 const root=await mkdtemp(join(tmpdir(),'codex-lan-viz-'));
 t.after(()=>rm(root,{recursive:true,force:true}));
 const id='00000000-0000-0000-0000-000000000001';
 const folder=join(root,'2026','01','02',id);
 await mkdir(folder,{recursive:true});
 const file=join(folder,'sample.html');
 const html='<button>测试</button>';
 await writeFile(file,html);
 const marker=path=>'\uE200visualize\uE202'+JSON.stringify({path:path.replaceAll('\\','/')})+'\uE201';
 const text=marker(file);
 const read=(line,body=line,type='agentMessage',thread=id)=>visualization({type,text:body},thread,line,root);
 assert.deepEqual(await read(text,'intro\n\n'+text+'\n'),{html});
 assert.equal(await read(text,'unrelated'),undefined);
 assert.equal(await read(text,text,'userMessage'),undefined);
 assert.equal(await read(text,text,'agentMessage',id.replace('1','2')),undefined);
 assert.equal(await read(marker(join(root,'outside.html'))),undefined);
 assert.equal(await read(marker(join(folder,'sample.txt'))),undefined);
 const nested=join(folder,'views','v2','demo.html');
 await mkdir(join(folder,'views','v2'),{recursive:true});
 await writeFile(nested,html);
 assert.deepEqual(await read(marker(nested)),{html});
 assert.equal(await read(marker(nested).replace('views/','views/../views/')),undefined);
 assert.equal(await read(marker(nested),marker(nested),'agentMessage',id.replace('1','2')),undefined);
 await writeFile(file,Buffer.alloc(1024*1024+1));
 assert.equal(await read(text),undefined);
 await writeFile(file,html);
 await link(file,join(folder,'alias.html'));
 assert.equal(await read(text),undefined);
});

import {media} from '../desktop/workspace.mjs';

test('embedded and linked visualization images require thread ownership', {skip:process.platform!=='win32'},async t=>{
 const root=await mkdtemp(join(tmpdir(),'codex-lan-images-'));
 t.after(()=>rm(root,{recursive:true,force:true}));
 const id='00000000-0000-0000-0000-000000000001';
 const folder=join(root,'2026','01','02',id);
 await mkdir(folder,{recursive:true});
 const file=join(folder,'board 01.png');
 const source='<'+file.replaceAll('\\','/')+'>';
 const text='![board]('+source+')';
 const read=(body=text,thread=id,type='agentMessage')=>media(
  type==='agentMessage'?{type,text:body}:{type,content:[{type:'text',text:body}]},
  {id:thread,cwd:join(root,'project')},join(root,'phone'),root);
 await writeFile(file,'bad');
 assert.deepEqual(read(),[]);
 await writeFile(file,Buffer.from('89504e470d0a1a0a','hex'));
 assert.deepEqual(read().map(f=>[f.name,f.source]),[['board 01.png',source]]);
 assert.deepEqual(read(text.slice(1)).map(f=>f.source),[source]);
 assert.deepEqual(read(text.slice(1),id.replace('1','2')),[]);
 assert.deepEqual(read(text,id.replace('1','2')),[]);
 assert.deepEqual(read(text,id,'userMessage'),[]);
 assert.deepEqual(read(text.replace('board 01.png','sub/../board 01.png')),[]);
 const sub=join(folder,'views','v2');
 await mkdir(sub,{recursive:true});
 const nested=join(sub,'board(2).png').replaceAll('\\','/');
 await writeFile(nested,Buffer.from('89504e470d0a1a0a','hex'));
 const mixed='intro ![one](<'+nested+'> "title") and ![two]('+nested+')';
 assert.deepEqual(read(mixed).map(f=>f.source),['<'+nested+'>',nested]);
 assert.deepEqual(read(mixed,id.replace('1','2')),[]);
 assert.deepEqual(read(mixed,id,'userMessage'),[]);
 assert.deepEqual(read(mixed.replaceAll('views/','views/../views/')),[]);
 await link(file,join(folder,'alias.png'));
 assert.deepEqual(read(),[]);
});
