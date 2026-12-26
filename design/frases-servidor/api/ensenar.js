// POST {code, lang, phrases:[{p,a}]}: la lista completa que esa persona comparte en ese idioma (sustituye a la anterior).
// DELETE {code}: borra todo lo suyo. No se guarda dirección, teléfono, cuenta, nombre ni hora exacta.
import { createHash } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { put, del } from '@vercel/blob';
import { envio, IDIOMAS, MAX_BYTES } from '../lib/valida.js';

const ACCIONES = JSON.parse(readFileSync(join(process.cwd(), 'public/acciones.json'), 'utf8')).acciones;
const ruta = (code, l) => `v1/${l}/${createHash('sha256').update('dezzy:' + code).digest('hex')}.json`;
const di = (n, o) => Response.json(o, { status: n, headers: { 'Cache-Control': 'no-store' } });

// freno sencillo en memoria: nada de esto se guarda
const visto = new Map();
function frena(ip) {
  const h = Math.floor(Date.now() / 3600000);
  if (visto.size > 5000) visto.clear();
  const v = visto.get(ip);
  const n = v && v.h === h ? v.n + 1 : 1;
  visto.set(ip, { h, n });
  return n > 20;
}

async function cuerpo(req) {
  if (Number(req.headers.get('content-length') || 0) > MAX_BYTES) return null;
  const t = await req.text();
  if (Buffer.byteLength(t) > MAX_BYTES) return null;
  try { return JSON.parse(t); } catch { return null; }
}

export async function POST(req) {
  if (process.env.CERRADO === '1') return di(503, { ok: false });
  if (frena(req.headers.get('x-real-ip') || '?')) return di(429, { ok: false });
  const e = envio(await cuerpo(req), ACCIONES);
  if (!e.ok) return di(400, { ok: false });
  try {
    if (!e.frases.length) await del(ruta(e.codigo, e.idioma));
    else await put(ruta(e.codigo, e.idioma), JSON.stringify({ frases: e.frases }), { access: 'private', addRandomSuffix: false, allowOverwrite: true, contentType: 'application/json' });
  } catch { console.error('almacen: no se pudo guardar'); return di(503, { ok: false }); }
  return di(200, { ok: true, saved: e.frases.length, skipped: e.fuera });
}

export async function DELETE(req) {
  if (frena(req.headers.get('x-real-ip') || '?')) return di(429, { ok: false });
  const c = await cuerpo(req);
  if (!c || typeof c.code !== 'string' || !/^[0-9a-f]{32}$/.test(c.code)) return di(400, { ok: false });
  try { await del(IDIOMAS.map(l => ruta(c.code, l))); } catch { console.error('almacen: no se pudo borrar'); return di(503, { ok: false }); }
  return di(200, { ok: true });
}
