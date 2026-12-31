import {homedir} from 'node:os';
import {join,resolve,dirname,basename} from 'node:path';
import {open,realpath} from 'node:fs/promises';

export async function visualization(message,id,marker,root=join(homedir(),'.codex','visualizations')){
 if(message?.type!=='agentMessage'||typeof marker!=='string'||marker.length>4096||
    !message.text?.split(/\r?\n/).some(line=>line.trim()===marker))return;
 const match=/^\uE200visualize\uE202([^\uE201\r\n]+)\uE201$/u.exec(marker);
 if(!match||!/^[a-f0-9-]{36}$/i.test(id))return;
 const {path}=JSON.parse(match[1]);
 if(typeof path!=='string')return;
 const file=resolve(path), folder=dirname(file);
 const day=dirname(folder),month=dirname(day),year=dirname(month);
 if(basename(folder)!==id||!/^20\d\d\/\d\d\/\d\d$/.test([year,month,day].map(x=>basename(x)).join('/'))||
    dirname(year)!==resolve(root)||!/^[^:<>\\/?*|"]+\.html$/i.test(basename(file)))return;
 if(await realpath(file)!==join(await realpath(root),basename(year),basename(month),basename(day),id,basename(file)))return;
 const handle=await open(file,'r');
 try{
  const stat=await handle.stat();
  if(!stat.isFile()||stat.size>1024*1024||!stat.size||stat.nlink!==1)return;
  return {html:await handle.readFile('utf8')};
 }finally{await handle.close()}
}
