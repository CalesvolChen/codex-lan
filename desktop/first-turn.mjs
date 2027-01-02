import {settings,defaultModel} from './workspace.mjs';

export function firstSelection(body){
 if(body.fast!==undefined&&typeof body.fast!=='boolean')throw Error('speed');
 if(!body.model&&(body.effort||body.fast))throw Error('missing model');
 const selected=settings(body.model?body:defaultModel());
 if(!selected.model||!selected.reasoningEffort)throw Error('missing selection');
 return selected;
}

// Serialized into the renderer. startConversation reads the first effort from
// collaborationMode, even when a top-level reasoningEffort is present.
export function firstTurnOptions(id,prompt){
 // The desktop normalizes 'default' to null before strict speed comparison.
 const {model,reasoningEffort,serviceTier=null}=prompt;
 if(!model||!reasoningEffort||![null,'priority'].includes(serviceTier))throw Error('Invalid first turn settings');
 return {
  cwd:id.roots[0],workspaceRoots:id.roots,workspaceKind:id.general?'projectless':'project',
  ...(id.general?{}:{projectAssignment:{projectKind:'local',projectId:id.create}}),
  input:prompt.text?[{type:'text',text:prompt.text,text_elements:[]},...prompt.items]:prompt.items,
  model,reasoningEffort,serviceTier,requireServiceTier:true,useAppServerPermissionDefault:true,
  collaborationMode:{mode:prompt.plan===true?'plan':'default',settings:{model,reasoning_effort:reasoningEffort,developer_instructions:null}}
 };
}

const levels={minimal:'极低',low:'低',medium:'中',high:'高',xhigh:'极高'};
export function mismatch(want,actual){
 if(!want||!actual)return '';
 const changes=[];
 if(want.effort&&actual.effort&&want.effort!==actual.effort)
  changes.push('强度 '+(levels[want.effort]??want.effort)+'→'+(levels[actual.effort]??actual.effort));
 if(typeof want.fast==='boolean'&&typeof actual.fast==='boolean'&&want.fast!==actual.fast)
  changes.push(want.fast?'快速→标准':'标准→快速');
 if(want.model&&actual.model&&want.model!==actual.model)changes.push(want.model+'→'+actual.model);
 return changes.length?'⚠ 首轮不符 · '+changes.join(' · '):'';
}

// Index only create receipts. Reconciliation may have recovered just id/turn,
// so retain the requested selection independently before dispatch.
export function firstTurnChecks(db){
 db.exec('CREATE TABLE IF NOT EXISTS first_choices(request TEXT PRIMARY KEY, choice TEXT NOT NULL)');
 const save=db.prepare('INSERT OR REPLACE INTO first_choices VALUES(?,?)');
 const lookup=db.prepare(`SELECT result,choice FROM sent JOIN delivery_owner ON request=id
  LEFT JOIN first_choices USING(request) WHERE creating=1 AND result IS NOT NULL AND result<>''`);
 const choices=new Map();
 function remember(row){
  try{
   const data=JSON.parse(row.result),want=row.choice?JSON.parse(row.choice):data;
   if(data.id&&data.turn&&want.model)choices.set(data.id,{turn:data.turn,want});
  }catch{} // Ignore malformed legacy receipts.
 }
 for(const row of lookup.iterate())remember(row);
 const one=db.prepare(lookup.sourceSQL+' AND id=?');
 return {
  prepare(request,prompt){
   const choice={model:prompt.model,effort:prompt.reasoningEffort,fast:prompt.serviceTier==='priority'};
   save.run(request,JSON.stringify(choice));
   return choice;
  },
  delivered(request){const row=one.get(request);if(row)remember(row)},
  label(history,id,row,actual,label){
   const entry=choices.get(id);
   if(!entry||entry.turn!==row.turnId)return label;
   const warning=mismatch(entry.want,actual);
   if(!warning||history.prepare("SELECT min(rollout_ordinal) AS pos FROM thread_items WHERE thread_id=? AND turn_id=? AND item_type='userMessage'").get(id,row.turnId).pos!==row.pos)return label;
   return {...label,sender:warning+(label?.sender?' · '+label.sender:'')};
  }
 };
}
