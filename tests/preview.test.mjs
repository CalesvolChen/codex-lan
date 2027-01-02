import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import os from 'node:os';
import {asset,location,preview} from '../desktop/preview.mjs';
import {guestAllowed} from '../desktop/access.mjs';

test('preview serves project siblings without bypassing protected paths',async t=>{
 const root=fs.realpathSync.native(fs.mkdtempSync(path.join(os.tmpdir(),'preview-')));
 t.after(()=>fs.rmSync(root,{recursive:true,force:true}));
 const file=name=>path.join(root,name);
 fs.mkdirSync(file('site'));
 for(const name of ['site/index.html','site/app.js','site/.env.js','site/credentials.json','outside.js'])
  fs.writeFileSync(file(name),'ok');
 const read=route=>asset(root,'site/index.html',route);
 assert.equal(read('/app.js?t=1').type,'text/javascript');
 fs.linkSync(file('outside.js'),file('site/link.js'));
 for(const path of ['/../outside.js','/%2e%2e/outside.js','/.env.js','/credentials.json','/link.js','//other','/api?file=..%2fother','/@fs/x','/%252eenv','/file.key','/a\\b'])assert.throws(()=>read(path),path);
 assert.throws(()=>asset(root,'../index.html','/app.js'));
 assert.equal(location('/@vite/client').route,'/@vite/client');
 assert.equal(guestAllowed('/preview',0,{}),false);
 assert.equal(guestAllowed('/preview',1,{}),true);
 const call=(port,write=false)=>preview(root,root,{route:'/',port,action:'remember'},'device',write);
 await assert.rejects(call(9336,true));
 await assert.rejects(call(5173,true));
 const reg=file('preview-5173.json');
 fs.writeFileSync(reg,JSON.stringify({folder:root,nonce:'test'}));
 await assert.rejects(call(5173));
 await assert.rejects(call(5173,true));
 assert.equal(fs.existsSync(reg+'.test'),false);
 fs.writeFileSync(reg,JSON.stringify({folder:root+'2',nonce:'test'}));
 await assert.rejects(call(5173,true));
 fs.utimesSync(reg,0,0);
 await assert.rejects(call(5173,true));
});
