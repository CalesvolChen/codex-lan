// Runs in the desktop renderer. Never focus the editor or dispatch keyboard events.
export function reflectDraft(id,{draft,previous,observe}){
 const editors=[...document.querySelectorAll('[data-app-shell-active-page="true"] [data-thread-find-composer] [data-codex-composer][contenteditable="true"]')].filter(e=>e.offsetWidth);
 if(editors.length!==1)return {status:'away'};
 const el=editors[0],root=el.parentElement;
 let controller,matched=0;
 const key=Object.keys(root).find(k=>k.startsWith('__reactFiber$'));
 for(let f=root[key],i=0;f&&i<140;f=f.return,i++){
  const p=f.memoizedProps;
  if(p?.conversationId){
   if(p.conversationId!==id||f.alternate?.memoizedProps?.conversationId&&f.alternate.memoizedProps.conversationId!==id)return {status:'away'};
   matched++;
  }
  const c=p?.editor?.composerController;
  if(c?.view?.dom===el)controller=c;
 }
 if(!matched)return {status:'unsupported'};
 if(!controller||typeof controller.getPlainText!=='function'||typeof controller.setText!=='function'||typeof controller.setExternalDraft!=='function')return {status:'unsupported'};
 const c=controller,v=c.view;
 if(v.isDestroyed||!v.editable||v.composing||c.pendingSubmit||c.dictation?.active)return {status:'busy'};
 const plain=()=>{
  let ok=true;
  v.state.doc.descendants(n=>{if(!['paragraph','text','hard_break'].includes(n.type.name)||n.marks.length)ok=false});
  return ok;
 };
 if(!plain())return {status:'blocked'};
 const text=c.getPlainText();
 if(typeof text!=='string'||text.length>32000)return {status:'blocked'};
 // An initial desktop read must never write an old mobile draft into the editor.
 if(observe){
  if(text===draft)return {status:'ok',value:text};
  if(draft!=='')return {status:'blocked'};
  return {status:'edited',value:text};
 }
 if(previous===null&&text!=='')return {status:'blocked'};
 if(previous!==null&&text!==previous){
  if(text===draft)return {status:'ok',value:text};
  if(draft!==previous)return {status:'blocked'};
  return {status:'edited',value:text};
 }
 if(text!==draft)c.setText(draft,'external-draft');
 return {status:'ok',value:c.getPlainText()};
}

// Only an opted-in desktop with a paired reader in this thread can start a link.
export function composerSync({exchange,reflect,allowed,now=Date.now}){
 const links=new Map(),warnings=new Map();
 function warning(id){
  const w=warnings.get(id);
  if(w&&w.until>now())return w.kind;
  warnings.delete(id);return '';
 }
 function warn(id,kind){
  if(warnings.size>=32)warnings.delete(warnings.keys().next().value);
  warnings.set(id,{kind,until:now()+12000});
 }
 let busy=false;
 function opened(id,owner,row){
  const old=links.get(id);
  if(old){
   old.activeUntil=now()+8000;
   if(old.observe&&old.rev===row.rev){old.until=now()+8000;old.owner=owner}
   return;
  }
  if(links.size>=12)return;
  links.set(id,{owner,rev:row.rev,draft:row.draft,previous:null,observe:true,activeUntil:now()+8000,until:now()+8000});
 }
 function changed(id,owner,row){
  const old=links.get(id);
  if(!old&&!row.draft)return;
  if(!old&&links.size>=12)links.delete(links.keys().next().value);
  links.set(id,{owner,rev:row.rev,draft:row.draft,previous:old?.previous??null,activeUntil:now()+8000,until:now()+600000});
 }
 async function tick(periodic=false){
  if(busy||!links.size)return;
  busy=true;
  try{
   for(const [id,s] of [...links]){
    if(links.get(id)!==s)continue;
    // Idle links and conversations not visible on the PC keep the slower cadence.
    if(periodic&&now()<s.next)continue;
    s.next=now()+(now()>s.activeUntil||s.away?950:0);
    if(now()>s.until||!allowed(s.owner,id)||exchange(id,{}).rev!==s.rev){links.delete(id);continue}
    let result;
    try{result=await reflect(id,s)}catch{result={status:'offline'}}
    if(result?.error)result={status:'unsupported'};
    if(['unsupported','offline','blocked'].includes(result.status)){
     warn(id,result.status);s.next=now()+2000;delete s.candidate;
     if(result.status==='blocked'&&links.get(id)===s)links.delete(id);
     continue;
    }
    if(result.status==='ok'||result.status==='edited')warnings.delete(id);
    s.away=result.status==='away';
    const current=links.get(id);
    if(!current)continue;
    if(result.status==='ok'&&typeof result.value==='string'){
     current.previous=result.value;
     if(current===s){current.draft=result.value;delete current.candidate}
     if(current===s&&s.observe&&s.draft){
      s.observe=false;s.until=now()+600000;
     }
     if(current===s&&!s.observe&&!s.draft)links.delete(id);
    }else if(current===s&&result.status==='edited'&&allowed(s.owner,id)){
     if(s.candidate!==result.value){s.candidate=result.value;continue}
     const row=exchange(id,{rev:s.rev,draft:result.value});
     if(!row||row.conflict||!row.draft)links.delete(id);
     else {changed(id,s.owner,row);links.get(id).previous=row.draft}
    }else if(result.status==='away'&&s.previous!==null)links.delete(id);
    else delete s.candidate;
   }
  }finally{busy=false}
 }
 return {changed,opened,tick,warning,unsupported:()=>[...warnings.keys()].some(id=>warning(id)==='unsupported')};
}
