import {homedir} from 'node:os';
import {join,dirname} from 'node:path';
import {fileURLToPath} from 'node:url';
import {mkdirSync,readFileSync,existsSync,writeFileSync,realpathSync,lstatSync,renameSync} from 'node:fs';

const root=realpathSync.native(fileURLToPath(new URL('../../',import.meta.url)));
const name='cls';
const target=join(process.env.CODEX_HOME||join(homedir(),'.codex'),'skills',name);
const link=join(target,'installation.json');
const legacy=join(dirname(target),'codex-lan-steward');
const previous=join(legacy,'installation.json');
if(!existsSync(target)&&existsSync(previous)&&!lstatSync(legacy).isSymbolicLink()){
 const old=JSON.parse(readFileSync(previous,'utf8'));
 if(old.name==='codex-lan-steward'&&old.root===root&&!lstatSync(previous).isSymbolicLink()){
  renameSync(legacy,target);
  writeFileSync(link,JSON.stringify({name,root}));
 }
}
if(existsSync(target)&&(lstatSync(target).isSymbolicLink()||!existsSync(link)||JSON.parse(readFileSync(link,'utf8')).name!==name))throw Error('同名技能已存在，未覆盖');
const files=['SKILL.md','agents/openai.yaml','scripts/steward.mjs','scripts/batch.py'];
for(const f of files){
 const dest=join(target,f);
 if([dirname(dest),dest].some(x=>existsSync(x)&&lstatSync(x).isSymbolicLink()))throw Error('技能目录存在重定向');
 mkdirSync(dirname(dest),{recursive:true});
 writeFileSync(dest,readFileSync(join(root,'skills',name,f)));
}
writeFileSync(link,JSON.stringify({name,root}));
console.log(target);
