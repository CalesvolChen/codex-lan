import test from 'node:test';
import {execFileSync} from 'node:child_process';
import {mkdtempSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';

test('chat column ownership, stale requests and write guards',()=>{
 const out=mkdtempSync(join(tmpdir(),'chat-tabs-'));
 const java=name=>process.env.JAVA_HOME?join(process.env.JAVA_HOME,'bin',name):name;
 try{
  execFileSync(java('javac'),['-encoding','UTF-8','--release','11','-d',out,'android/ChatTabs.java','tests/ChatTabsTest.java']);
  execFileSync(java('java'),['-ea','-cp',out,'lan.codex.mobile.ChatTabsTest']);
 }finally{rmSync(out,{recursive:true,force:true});}
});
