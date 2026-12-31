import {test} from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {resolve} from 'node:path';
import {reconcile,sourcePaths,topic} from '../desktop/steward/observe.mjs';

test('desktop observations preserve explicit leases and never create tickets or file claims',()=>{
 const db=new DatabaseSync(':memory:');
 db.exec('CREATE TABLE jobs(session TEXT PRIMARY KEY,doc TEXT NOT NULL)');
 const get=id=>JSON.parse(db.prepare('SELECT doc FROM jobs WHERE session=?').get(id).doc);
 const current={session:'a',label:'own',at:10,task:'已有任务',ticket:'private',files:['x'],edited:[],active:true};
 db.prepare('INSERT INTO jobs VALUES(?,?)').run('a',JSON.stringify(current));
 const row={session:'b',task:'网络',at:20,running:true,edited:['src/x.js'],step:'修改文件'};
 const report=reconcile(db,[row,{...row,session:'a'}],20);
 assert.ok(!JSON.stringify(report).includes('private'));
 assert.deepEqual(get('a'),current);
 assert.equal(get('b').ticket,undefined);
 assert.equal(get('b').active,false);
 assert.equal(get('b').status,'桌面运行中');
 assert.deepEqual(get('b').files,[]);
 assert.deepEqual(get('b').edited,row.edited);
 reconcile(db,[],21);
 assert.equal(get('b').status,'桌面未加载');
 db.close();
});
test('observer shares only fixed topics and bounded source paths',()=>{
 const root=resolve('repo');
 assert.equal(topic('私人内容 123456 断线重连'),'网络与重连');
 assert.deepEqual(sourcePaths(root,['../outside.js','secret.py','user data.txt','.local/keys.js','src/Main.java','src/Main.java']),['src/Main.java']);
});
