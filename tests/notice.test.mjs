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
test('both notification paths use a short packaged PCM sound',()=>{
 const wav=readFileSync(join(root,'android/res/raw/qinglu.wav'));
 assert.equal(wav.toString('ascii',0,4),'RIFF');
 assert.equal(wav.toString('ascii',8,12),'WAVE');
 assert.equal(wav.readUInt16LE(20),1);
 assert.equal(wav.readUInt32LE(40)/wav.readUInt32LE(28),0.6);
 const sound=readFileSync(join(root,'android/NoticeSound.java'),'utf8');
 assert.match(sound,/setSound\(sound\(c\),ATTR\)/);
 assert.match(sound,/setDataSource\(a,sound\(a\)\)/);
});
