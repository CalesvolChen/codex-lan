import test from 'node:test';
import assert from 'node:assert/strict';
import {applySidebar,readSidebar} from '../desktop/sidebar.mjs';
import {groups} from '../desktop/overview.mjs';

test('only mounted local project rows supply labels and linked IDs, even when collapsed',()=>{
 const row={dataset:{sidebarLinkedProjectId:'local',appActionSidebarProjectId:'remote',appActionSidebarProjectLabel:'Shown'},
  closest:()=>({dataset:{sidebarProjectKind:'local'}})};
 const section={dataset:{appActionSidebarSectionCollapsed:'true'},
  closest:()=>({dataset:{sidebarProjectContainerId:'custom:example'}}),
  querySelector:q=>q.includes('span')?{textContent:'Group'}:null,
  querySelectorAll:()=>[row,{...row,closest:()=>null}]};
 assert.deepEqual(readSidebar({querySelectorAll:()=>[section]}),[
  {kind:'custom',name:'Group',items:[{id:'local',label:'Shown'}]}]);
});

test('visible membership, labels and order override stale settings for projects and chats',()=>{
 const page={sidebar:['a','b','c','d'].map(projectKey=>({projectKey,pinOrder:9})),
  threads:[{projectKey:'a',id:'chat',pin:true},{projectKey:'b',id:'second'}]};
 const items=ids=>ids.map(id=>({id,label:id.toUpperCase()}));
 applySidebar(page,[{kind:'pinned',items:items(['c','a'])},
  {kind:'custom',name:'Focus',items:items(['d','b'])},{kind:'projects',name:'Projects',items:[]}]);
 assert.deepEqual(page.sidebar.map(p=>p.pinOrder),[1,undefined,0,undefined]);
 assert.equal(page.threads[0].pinOnly,true);
 assert.equal(page.threads[0].pin,true);
 assert.equal(page.threads[0].project,'A');
 assert.equal(page.threads[1].section,'Focus');
 assert.equal(page.threads[1].order,1);
 const before=structuredClone(page);
 applySidebar(page,[]);
 assert.deepEqual(page,before);
 applySidebar(page,[{kind:'projects',name:'Projects',items:items(['c','b','a','d'])}]);
 assert.ok(page.sidebar.every(p=>p.pinOrder===undefined&&!p.pinOnly));
 assert.equal(page.threads[0].order,2);
});

test('saved order alone does not pin removed projects when navigation is hidden',()=>{
 const settings={'local-projects':[{id:'a',name:'Old',chatGptBacking:{projectId:'linked'}},{id:'b',name:'Other'}],
  'unified-sidebar-pinned-order-v1':['codex:project:b'],
  'chatgpt-sidebar-state-v2':{profile:{pinnedProjects:[{project:{id:'linked',name:'New'}}]}}};
 const group=groups((name,fn)=>fn({prepare:()=>({all:()=>[],get:key=>({value:JSON.stringify(settings[key])})})}));
 assert.equal(group({project_id:'a'}).project,'New');
 assert.equal(group({project_id:'a'}).pinOrder,0);
 assert.equal(group({project_id:'b'}).pinOrder,undefined);
});
