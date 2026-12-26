// Reglas de lo que se puede enseñar. La app aplica las mismas antes de enviar.
export const IDIOMAS = ['en','es','ru','de','az','fr','pt','zh-CN','hi','ar','ja','ko','id','vi','tr'];
export const MAX_FRASES = 200, MAX_LARGO = 80, MAX_BYTES = 32 * 1024;
const HUECO = /\{([a-z]+)\}/g;
const TEXTO = /^[\p{L}\p{M}\p{N} '’¿?¡!,.\-\u200c\u200d]+$/u;

/** Devuelve la frase limpia, o null si no se acepta. */
export function frase(p, accion) {
  if (typeof p !== 'string' || p.length > 200) return null;
  const t = p.normalize('NFC').toLowerCase().replace(/\s+/g, ' ').trim();
  if (!t || [...t].length > MAX_LARGO) return null;
  const huecos = [...t.matchAll(HUECO)].map(m => m[1]);
  const permitidos = accion.huecos || [];
  if (huecos.some(h => !permitidos.includes(h)) || new Set(huecos).size !== huecos.length) return null;
  // sin su hueco obligatorio podría llevar dentro el nombre de una canción o una lista
  if (permitidos.length && !huecos.length) return null;
  const fijo = t.replace(HUECO, ' ').trim();
  if (!/\p{L}{2}|[\u3040-\u30ff\u4e00-\u9fff\uac00-\ud7af]/u.test(fijo) || !TEXTO.test(fijo)) return null;
  if (/\p{N}{4}/u.test(fijo.replace(/[ .\-]/g, ''))) return null; // teléfonos, fechas
  if (/www|https?|\p{L}\.\p{L}/u.test(fijo)) return null; // enlaces
  return t;
}

/** Revisa el envío entero. {ok:false} o {ok:true, codigo, idioma, frases:[{p,a}], fuera} */
export function envio(c, acciones) {
  if (!c || typeof c !== 'object' || Array.isArray(c)) return { ok: false };
  if (typeof c.code !== 'string' || !/^[0-9a-f]{32}$/.test(c.code)) return { ok: false };
  if (!IDIOMAS.includes(c.lang) || !Array.isArray(c.phrases) || c.phrases.length > MAX_FRASES) return { ok: false };
  const vistas = new Map();
  let fuera = 0;
  for (const x of c.phrases) {
    const id = x && typeof x.a === 'string' ? x.a : '';
    const a = Object.hasOwn(acciones, id) ? acciones[id] : null;
    const p = a && !a.confirma && !a.personal ? frase(x.p, a) : null;
    if (p && !vistas.has(p)) vistas.set(p, id); else fuera++;
  }
  return { ok: true, codigo: c.code, idioma: c.lang, frases: [...vistas].map(([p, a]) => ({ p, a })), fuera };
}
