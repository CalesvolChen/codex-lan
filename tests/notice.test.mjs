import test from 'node:test';
import assert from 'node:assert/strict';
import {execFileSync} from 'node:child_process';
import {mkdtempSync,readFileSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {fileURLToPath} from 'node:url';

const root=fileURLToPath(new URL('../',import.meta.url));
test('foreground and background notifications are exclusive across transitions',()=>{
 const dir=mkdtempSync(join(tmpdir(),'lan-notice-'));
 try{
  execFileSync('javac',['--release','11','-d',dir,'android/NoticePolicy.java','tests/NoticePolicyTest.java'],{cwd:root});
  execFileSync('java',['-cp',dir,'lan.codex.mobile.NoticePolicyTest']);
 }finally{rmSync(dir,{recursive:true,force:true});}
});
test('in-app banners retain the short packaged PCM sound',()=>{
 const wav=readFileSync(join(root,'android/res/raw/qinglu.wav'));
 assert.equal(wav.toString('ascii',0,4),'RIFF');
 assert.equal(wav.toString('ascii',8,12),'WAVE');
 assert.equal(wav.readUInt16LE(20),1);
 assert.equal(wav.readUInt32LE(40)/wav.readUInt32LE(28),0.6);
 const sound=readFileSync(join(root,'android/NoticeSound.java'),'utf8');
 assert.doesNotMatch(sound,/setSound|createNotificationChannel/);
 assert.match(sound,/setDataSource\(a,sound\(a\)\)/);
});

test('upgrade retires only duplicate channels and both notification senders use original IDs',()=>{
 const watch=readFileSync(join(root,'android/Watch.java'),'utf8');
 const peer=readFileSync(join(root,'android/PeerAlerts.java'),'utf8');
 assert.match(watch,/ACTION_MY_PACKAGE_REPLACED[^\n]+\n\s*channels\(c\)/);
 assert.match(watch,/if\(m.getNotificationChannel\(kind\)==null\)\{\s*NotificationChannel ch=new NotificationChannel\(kind,labels\[i\],/);
 assert.match(watch,/String obsolete=kind\+"_qinglu";\s*if\(m.getNotificationChannel\(obsolete\)!=null\)m.deleteNotificationChannel\(obsolete\)/);
 assert.equal(watch.match(/deleteNotificationChannel/g)?.length,1);
 assert.doesNotMatch(watch+peer,/setSound\(|NoticeSound\.channel/);
 assert.match(watch,/Notification.Builder builder=new Notification.Builder\(this,kind\)/);
 assert.match(peer,/new Notification.Builder\(service,kind\)/);
});
