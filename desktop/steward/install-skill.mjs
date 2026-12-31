import {homedir} from 'node:os';
import {join,dirname} from 'node:path';
import {fileURLToPath} from 'node:url';
import {mkdirSync,readFileSync,existsSync,writeFileSync,realpathSync,lstatSync} from 'node:fs';

const root=realpathSync.native(fileURLToPath(new URL('../../',import.meta.url)));
const name='codex-lan-steward';
const target=join(process.env.CODEX_HOME||join(homedir(),'.codex'),'skills',name);
const link=join(target,'installation.json');
if(existsSync(target)&&(lstatSync(target).isSymbolicLink()||!existsSync(link)||JSON.parse(readFileSync(link,'utf8')).name!==name))throw Error('同名技能已存在，未覆盖');
const files=['SKILL.md','agents/openai.yaml','scripts/steward.mjs'];
for(const f of files){
 const dest=join(target,f);
 if([dirname(dest),dest].some(x=>existsSync(x)&&lstatSync(x).isSymbolicLink()))throw Error('技能目录存在重定向');
 mkdirSync(dirname(dest),{recursive:true});
 writeFileSync(dest,readFileSync(join(root,'skills',name,f)));
}
writeFileSync(link,JSON.stringify({name,root}));
console.log(target);
