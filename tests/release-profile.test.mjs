import {test} from 'node:test';
import assert from 'node:assert/strict';
import {createHash} from 'node:crypto';
import {join} from 'node:path';
import {tmpdir} from 'node:os';
import {mkdtempSync,mkdirSync,writeFileSync,rmSync} from 'node:fs';
import {verifiedApk} from '../desktop/health.mjs';

const hash=b=>createHash('sha256').update(b).digest('hex').toUpperCase();
test('development PC only offers the exact build after all local tests, in order',t=>{
 const dir=mkdtempSync(join(tmpdir(),'lan-qa-'));
 t.after(()=>rmSync(dir,{recursive:true,force:true}));
 const home=join(dir,'development'), build={version:'2.0.0',code:77};
 const data=Buffer.from('first candidate'), apk=hash(data);
 const verify=()=>verifiedApk(build,dir,home);
 writeFileSync(join(dir,'Codex-LAN.apk'),data);
 writeFileSync(join(dir,'Codex-LAN.sha256'),'2.0.0 77 '+apk);
 assert.deepEqual(verify(),data); // Ordinary user, no development configuration
 mkdirSync(join(home,'acceptance'),{recursive:true});
 assert.deepEqual(verify(),data);
 const policy=join(home,'policy.json');
 writeFileSync(policy,'{');
 assert.equal(verify(),null);
 writeFileSync(policy,JSON.stringify({schema:1,orderedAcceptance:true,acceptedDownloadsOnly:true,publisherRequiresSigning:true}));
 assert.equal(verify(),null);
 const config=JSON.stringify({schema:1,role:'contributor',devices:[
  {id:'a',role:'test'},{id:'b',role:'test'},{id:'c',role:'primary'}]});
 const file=join(home,'profile.json');
 writeFileSync(file,config);
 assert.equal(verify(),null);
 writeFileSync(policy,JSON.stringify({schema:1,orderedAcceptance:true,acceptedDownloadsOnly:false,publisherRequiresSigning:true}));
 assert.deepEqual(verify(),data);
 writeFileSync(policy,JSON.stringify({schema:1,orderedAcceptance:true,acceptedDownloadsOnly:true,publisherRequiresSigning:true}));
 const record={apk,profile:hash(config),version:build.version,code:'77',passed:['a','b']};
 const save=changes=>writeFileSync(join(home,'acceptance',apk+'.json'),JSON.stringify({...record,...changes}));
 for(const change of [{passed:[]},{passed:['a']},{passed:['b','a']},{passed:['a','c']},
                      {code:'88'},{apk:'stale'},{profile:'other'}]){
  save(change);
  assert.equal(verify(),null);
 }
 save({});
 assert.deepEqual(verify(),data);
 writeFileSync(file,config+' ');
 assert.equal(verify(),null);
 writeFileSync(file,'{');
 assert.equal(verify(),null);
});
