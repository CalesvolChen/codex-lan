import {existsSync,readFileSync,realpathSync} from 'node:fs';
import {createHash} from 'node:crypto';
import {homedir} from 'node:os';
import {join,dirname} from 'node:path';

export const storage=join(homedir(),'.codex-lan','steward');
const key=s=>process.platform==='win32'?s.toLowerCase():s;
export function registration(root){
 return join(storage,'projects',createHash('sha256').update(key(root)).digest('hex')+'.json');
}
export function lookup(cwd){
 if(!cwd)return;
 let dir;
 try{dir=realpathSync.native(cwd)}catch{return}
 while(true){
  const file=registration(dir);
  if(existsSync(file)){
   const record=JSON.parse(readFileSync(file,'utf8'));
   return record.global===true&&key(record.root)===key(dir)?dir:undefined;
  }
  if(dirname(dir)===dir||existsSync(join(dir,'.git')))return;
  dir=dirname(dir);
 }
}
