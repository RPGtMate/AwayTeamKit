const text = (v) => v == null ? '' : Array.isArray(v) ? v.map(text).filter(Boolean).join(', ') : typeof v === 'object' ? '' : String(v);
export const escape = (s) => String(s).replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' })[c]);
export const split = (s) => text(s).split(/[,;](?![^(]*\))/).map((x) => x.trim()).filter(Boolean);
