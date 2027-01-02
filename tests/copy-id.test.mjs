import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';

const source = name => readFileSync(new URL('../android/' + name + '.java', import.meta.url), 'utf8');

test('only long pressing a conversation offers its own ID, including archived rows', () => {
  for (const list of ['Library', 'SideList'])
    assert.match(source(list), /setOnLongClickListener.*ws\.longPress\(o\)/);
  const ws = source('Workspace');
  assert.equal(ws.split('复制会话 ID').length, 2);
  assert.match(ws, /void longPress\(JSONObject t\)\{\s*if\(!t.optBoolean\("viewOnly"\)\)manage\(t,true\);/);
  assert.match(ws, /void manage\(JSONObject t\)\{manage\(t,false\);/);
  const menu = ws.slice(ws.indexOf('void manage(JSONObject t,boolean'), ws.indexOf('void rename('));
  assert.match(menu, /String id=t.optString\("id"\);[\s\S]*if\(fromLongPress&&!id.isEmpty\(\)\)m.add\("copy","复制会话 ID",\(\)->a.copyText\(id\)\);\s*if\(archived/);
});
