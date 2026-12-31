import {readFileSync,existsSync} from 'node:fs';
import {fileURLToPath,pathToFileURL} from 'node:url';
import {join} from 'node:path';

const link=fileURLToPath(new URL('../installation.json',import.meta.url));
const root=existsSync(link)?JSON.parse(readFileSync(link,'utf8')).root:fileURLToPath(new URL('../../../',import.meta.url));
const entry=join(root,'desktop','steward','project.mjs');
if(!existsSync(entry))throw Error('找不到 Codex LAN，请从实际仓库运行 node desktop/steward/install-skill.mjs 重新关联。');
await import(pathToFileURL(entry).href);
