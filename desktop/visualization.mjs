import {homedir} from 'node:os';
import {join,resolve,relative,sep,isAbsolute} from 'node:path';
import {open,realpath} from 'node:fs/promises';

export async function visualization(message,id,marker,root=join(homedir(),'.codex','visualizations')){
 if(message?.type!=='agentMessage'||typeof marker!=='string'||marker.length>4096||
    !message.text?.split(/\r?\n/).some(line=>line.trim()===marker))return;
 const match=/^\uE200visualize\uE202([^\uE201\r\n]+)\uE201$/u.exec(marker);
 if(!match||!/^[a-f0-9-]{36}$/i.test(id))return;
 const {path}=JSON.parse(match[1]);
 if(typeof path!=='string'||!isAbsolute(path)||path.split(/[\\/]/).includes('..'))return;
 const file=resolve(path),parts=relative(root,file).split(sep);
 if(parts.length<5||parts[3]!==id||!/^20\d\d\/\d\d\/\d\d$/.test(parts.slice(0,3).join('/'))||
    parts.slice(4).some(x=>x.startsWith('.')||/[<>:"|?*]/.test(x))||!/^.+\.html$/i.test(parts.at(-1)))return;
 if(await realpath(file)!==join(await realpath(root),...parts))return;
 const handle=await open(file,'r');
 try{
  const stat=await handle.stat();
  if(!stat.isFile()||stat.size>1024*1024||!stat.size||stat.nlink!==1)return;
  return {html:await handle.readFile('utf8')};
 }finally{await handle.close()}
}
