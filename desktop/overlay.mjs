import {isIPv4} from 'node:net';

export function overlayIp(ip){
 if(!isIPv4(ip))return false;
 const [a,b]=ip.split('.').map(Number);
 return a===10||a===172&&b>=16&&b<=31||a===192&&b===168||a===100&&b>=64&&b<=127;
}

// A second interface is opt-in. Never infer trust from its subnet or gateway.
export function overlayConfig(primary,interfaces,env){
 const addr=env.CODEX_LAN_OVERLAY_IP;
 if(!addr)return null;
 const peers=new Set((env.CODEX_LAN_OVERLAY_PEERS||'').split(',').map(s=>s.trim()));
 if(addr===primary||!overlayIp(addr)||!Object.values(interfaces).flat().some(n=>!n.internal&&n.address===addr)
    ||[...peers].some(ip=>!overlayIp(ip)||ip===addr))throw Error('Invalid overlay address or peer list');
 return {addr,allows:ip=>peers.has(ip)};
}
