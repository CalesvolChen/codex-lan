import test from 'node:test';
import assert from 'node:assert/strict';
import {expandMentions} from '../desktop/mobile.mjs';

test('confirmed skill tags resolve against the active project, literal text stays literal', async()=>{
 const row={type:'skill',name:'grill-with-flow',path:'mock/SKILL.md'};
 const catalog=async(_,__,request)=>{
  assert.equal(request.catalog,'project');
  return {rows:[row]};
 };
 const tag='【技能·grill-with-flow】';
 const r=await expandMentions(tag+' 输入 '+tag,'project',true,catalog);
 assert.deepEqual(r,{text:'$grill-with-flow 输入 $grill-with-flow',items:[row]});
 assert.deepEqual(await expandMentions('$gwf','project',true,catalog),{text:'$gwf',items:[]});
 await assert.rejects(expandMentions(tag,'project',false,catalog));
 for(const rows of [[],[row,row],[{...row,enabled:false}]])
  await assert.rejects(expandMentions(tag,'project',true,async()=>({rows})));
});
