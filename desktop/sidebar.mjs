// Executed inside the desktop window. Read project rows only, including
// mounted children of collapsed sections. Never collect conversation text.
export function readSidebar(doc){
 const result=[];
 for(const section of doc.querySelectorAll('aside nav section[data-app-action-sidebar-section]')){
  const list=section.querySelector('[data-sidebar-archive-list]')?.dataset.sidebarArchiveList;
  const container=section.closest('[data-sidebar-project-container-id]')?.dataset.sidebarProjectContainerId;
  const kind=container?.split(':')[0]??list;
  if(!['pinned','custom','projects'].includes(kind))continue;
  const name=section.querySelector('h2 [data-app-action-sidebar-section-toggle] span')?.textContent.trim()
   ||section.querySelector('h2')?.innerText.trim()||section.dataset.appActionSidebarSectionHeading;
  const items=[];
  for(const row of section.querySelectorAll('[data-app-action-sidebar-project-row]')){
   if(row.closest('[data-sidebar-project-kind]')?.dataset.sidebarProjectKind!=='local')continue;
   const d=row.dataset;
   const id=d.sidebarLinkedProjectId||d.appActionSidebarProjectId;
   if(id&&d.appActionSidebarProjectLabel)items.push({id,label:d.appActionSidebarProjectLabel});
  }
  result.push({kind,name,items});
 }
 return result;
}

export function applySidebar(page,sections){
 if(!page.sidebar||!Array.isArray(sections))return;
 const keys=new Set(page.sidebar.map(p=>p.projectKey));
 const layout=new Map();
 for(const [sectionOrder,{kind,name,items}] of sections.entries()){
  for(const [order,{id,label}] of items.entries()){
   if(!keys.has(id))continue;
   const row=layout.get(id)??{project:label};
   if(kind==='pinned')row.pinOrder=order;
   else Object.assign(row,{section:name,sectionOrder,order});
   layout.set(id,row);
  }
 }
 // A hidden or partially mounted navigation pane is not an empty pin list.
 if(!layout.size||!sections.some(s=>s.kind==='projects'||s.kind==='pinned'))return;
 for(const entry of [...page.sidebar,...page.threads]){
  const row=layout.get(entry.projectKey);
  delete entry.pinOrder;
  delete entry.pinOnly;
  if(!row)continue;
  if(row.pinOrder!=null&&!row.section)entry.pinOnly=true;
  Object.assign(entry,row);
 }
}
