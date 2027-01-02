/** The page that the PADD keeps out of sight: it gets a file from the app and answers with the codes. */
import * as pdf from 'pdfjs-dist/legacy/build/pdf.min.mjs'; import * as worker from 'pdfjs-dist/legacy/build/pdf.worker.min.mjs'; import { take } from './take.mjs';
globalThis.pdfjsWorker = worker; // in the page itself: a worker would need an address of its own
const tell = (m) => window.extension.postMessage(JSON.stringify(m));
window.extension.onmessage = async (e) => { const m = JSON.parse(e.data); try { const b = atob(m.data); const bytes = new Uint8Array(b.length); for (let i = 0; i < b.length; i++) bytes[i] = b.charCodeAt(i); tell({ n: m.n, list: await take(bytes, m.lang, pdf) }); } catch (x) { tell({ n: m.n, error: ['link', 'file', 'pdf', 'ship', 'numbers'].includes(x?.message) ? x.message : 'file', why: String(x?.message ?? x).slice(0, 200) }); } };
tell({ ready: true });
